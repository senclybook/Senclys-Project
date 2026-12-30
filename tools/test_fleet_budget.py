"""Offline checks for the two graphical QA clients and the dedicated server."""
from contextlib import redirect_stdout
import importlib.util
import io
import os
from pathlib import Path
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

from qa import vm_usage as vm


class FleetTest(unittest.TestCase):
    def setUp(self):
        tools = Path(__file__).resolve().parent
        base = tools.parent / ".build"
        base.mkdir(exist_ok=True)
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory(prefix="qa-", dir=base))).resolve()
        self.enterContext(patch.dict(os.environ, SENCLY_QA_COMPACT="lean", SENCLY_QA_MAPPED_HEAP="clients",
                                     SENCLY_QA_RESERVE_MIB="0", SENCLY_QA_START_WAIT="0"))
        self.enterContext(redirect_stdout(io.StringIO()))
        self.memory = self.enterContext(patch.object(vm, "available", return_value=(8000, 9000)))
        self.disk = SimpleNamespace(free=4416 * 1024**2)
        self.enterContext(patch.object(vm.shutil, "disk_usage", return_value=self.disk))
        build = SimpleNamespace(CACHE=base, STAGE=base / "stage", JDK=self.root, GAME=self.root, LIB=self.root)
        spec = importlib.util.spec_from_file_location("fleet_harness", tools / "qa/harness.py")
        self.h = importlib.util.module_from_spec(spec)
        with patch.dict(sys.modules, build=build, candidate_data=SimpleNamespace()), patch.object(sys, "path", sys.path.copy()):
            spec.loader.exec_module(self.h)

    def role(self, name, phase="fleet", root=None):
        dst = (root or self.root) / name
        dst.mkdir(parents=True)
        (dst / ".sencly-qa").write_text(phase, encoding="utf8")
        return dst

    def test_server_uses_regular_heap_and_local_logs(self):
        self.assertEqual(vm.heap_args(self.role("fleet"), "fleet"), [])
        args = vm.jvm_args(phase="fleet")
        self.assertTrue({"-Xms384M", "-Xmx1472M", "-XX:+UseG1GC"}.issubset(args))
        self.assertIn("file=exceptions.log:", " ".join(args))
        self.assertNotIn("AllocateHeapAt", " ".join(args))
        self.assertEqual(vm.jvm_args(phase="upgrade"), vm.jvm_args())

    def test_mapping_requires_explicit_pair(self):
        dst = self.role("helm")
        self.memory.return_value = (2000, 9000)  # auto would also choose lean
        for profile, flag in (("lean", ""), ("lean", "1"), ("auto", "clients"), ("compact", "clients")):
            with self.subTest(profile=profile, flag=flag), patch.dict(
                    os.environ, SENCLY_QA_COMPACT=profile, SENCLY_QA_MAPPED_HEAP=flag):
                self.assertEqual(vm.heap_args(dst, "fleet"), [])
                self.assertEqual(vm.jvm_args(0, phase="fleet"), vm.jvm_args(0))
        self.assertFalse((dst / "heap").exists())

    def test_isolation_and_disk_margin(self):
        dst = self.role("helm")
        foreign = self.root / "other-worktree" / ".build" / self.root.name
        for invalid in (self.role("other"), self.role("wing", "opening"), self.role("helm", root=self.root / "stage"),
                        self.role("helm", root=foreign)):
            with self.assertRaises(ValueError):
                vm.heap_args(invalid, "fleet")
        with patch.object(Path, "resolve", return_value=self.root), self.assertRaises(ValueError):
            vm.heap_args(dst, "fleet")
        self.disk.free -= 1
        with self.assertRaisesRegex(RuntimeError, "4416"):
            vm.heap_args(dst, "fleet")
        self.assertFalse((dst / "heap").exists())
        cache = self.enterContext(tempfile.TemporaryDirectory(prefix="worlds-", dir=self.root.parent))
        wing = self.role("wing", root=self.h.trial_root(self.root, cache))
        self.disk.free = 3200 * 1024**2
        self.assertIn(f"-XX:AllocateHeapAt={wing / 'heap'}", vm.heap_args(wing, "fleet"))
        with self.assertRaises(FileExistsError):
            vm.heap_args(wing, "fleet")

    def test_client_arguments_and_opening_isolation(self):
        original = self.root / "fake.jar"
        original.touch()
        b = self.h.b
        b.profile = lambda: (dict(mainClass="Mock", assets="test", arguments={"game": [], "jvm": []}), original)
        b.libraries = lambda profile: []
        b.install_pack_files = Mock(side_effect=lambda dst, options: (dst / "config").mkdir())
        with patch.object(self.h, "launch") as launch:
            for name, actor, heap, width, height in (("helm", 0, 1216, 1120, 684), ("wing", 1, 1152, 1440, 900),
                                                    ("opening", 0, 1216, 1120, 684)):
                fleet = name != "opening"
                dst = self.role(name, "fleet" if fleet else "opening")
                self.h.client(dst, actor, 1, actor == 0)
                args = launch.call_args.args[1]
                self.assertEqual(launch.call_args.kwargs, {"background": True} if fleet else {})
                self.assertIn(f"-Xmx{heap}M", args)
                self.assertIn("-XX:+UseSerialGC", args)
                for flag in (f"-Dsencly.window.width={width}", f"-Dsencly.window.height={height}",
                             f"-XX:AllocateHeapAt={dst / 'heap'}", "-Dsencly.qa.lean=true"):
                    self.assertEqual(flag in args, fleet)
                self.assertEqual("mipmapLevels:0" in b.install_pack_files.call_args.args[1], fleet)
                for cfg in ("fml.toml", "sodium-options.json", "iris.properties"):
                    self.assertEqual((dst / "config" / cfg).exists(), fleet)
        with patch.object(self.h, "launch", lambda dst, command: command):
            self.assertIn("-Dsencly.qa=patrol", self.h.client(self.role("patrol", "patrol"), 0, 0, False))

    def test_windows_nonactivating_startup(self):
        proc = self.h.subprocess
        with (patch.object(sys, "platform", "win32"), patch.object(proc, "Popen") as popen,
              patch.object(proc, "STARTUPINFO", return_value=SimpleNamespace(dwFlags=0), create=True),
              patch.object(proc, "STARTF_USESHOWWINDOW", 1, create=True)):
            self.h.launch(self.root, [], background=True)
            startup = popen.call_args.kwargs["startupinfo"]
            self.assertEqual((startup.dwFlags, startup.wShowWindow), (1, 7))
            self.h.launch(self.root, [])
            self.assertIsNone(popen.call_args.kwargs["startupinfo"])

    def test_wait_rechecks_children_and_commit(self):
        poll = Mock()
        vm.wait_for_headroom(2, poll)
        self.memory.assert_not_called()
        os.environ.update(SENCLY_QA_RESERVE_MIB="500", SENCLY_QA_START_WAIT="30")
        self.memory.side_effect = [(8000, 2500), (8000, 2719), (8000, 2720)]
        vm.wait_for_headroom(2, poll)
        self.assertEqual(poll.call_count, 2)
        self.memory.side_effect = None
        self.memory.return_value = (8000, 2719)
        with patch.object(vm.time, "monotonic", side_effect=[0, 0, 31]), self.assertRaisesRegex(RuntimeError, "reserve"):
            vm.wait_for_headroom(2, poll)
        poll.side_effect = RuntimeError("client exited")
        with self.assertRaisesRegex(RuntimeError, "client exited"):
            vm.wait_for_headroom(2, poll)
        self.memory.return_value = (8000, 499)
        with self.assertRaisesRegex(RuntimeError, "reserve"):
            vm.wait_for_headroom(2, poll)

    def test_final_save_must_follow_shutdown_without_exceptions(self):
        dst = self.role("fleet")
        (dst / "SERVER-PASS").write_text("OK", encoding="utf8")
        process = Mock()
        process.wait.return_value = 0
        start = "[Server thread/INFO]: Stopping server\n"
        saved = "[Server thread/INFO]: ThreadedAnvilChunkStorage: All dimensions are saved\n"
        log = dst / "console.log"
        log.write_text(saved + start + saved, encoding="utf8")
        self.assertEqual(self.h.verdict(dst, process), "OK")
        for lines in (saved, start, saved + start, start + saved + start, start + "Exception stopping the server\n" + saved,
                      start + saved + "java.lang.IllegalStateException: failure",
                      start + saved + "[Server thread/ERROR]: bad save",
                      'Exception in thread "Netty Server IO #1"\n' + start + saved,
                      "java.lang.NoClassDefFoundError: foo\n" + start + saved):
            log.write_text(lines, encoding="utf8")
            with self.subTest(lines=lines), self.assertRaises(RuntimeError):
                self.h.verdict(dst, process)
        client = self.role("helm")
        log = client / "console.log"
        log.write_text("Ready", encoding="utf8")
        self.h.check_console(client)
        log.write_text("KubeJS with 12 failed recipes", encoding="utf8")
        with self.assertRaisesRegex(RuntimeError, "KubeJS"):
            self.h.check_console(client)


if __name__ == "__main__":
    unittest.main()
