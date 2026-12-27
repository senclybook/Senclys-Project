"""Exercise Windows QA budgets without launching a game or collecting unrelated processes."""
import csv
import ctypes as ct
from contextlib import redirect_stderr, redirect_stdout
import io
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import Mock, patch
from qa import vm_usage as vm


class MemoryTest(unittest.TestCase):
    def setUp(self):
        base = Path(__file__).resolve().parents[1] / ".build"
        base.mkdir(exist_ok=True)
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory(dir=base)))
        self.enterContext(patch.dict(os.environ))
        for key in ("SENCLY_QA_COMPACT", "SENCLY_QA_RESERVE_MIB"):
            os.environ.pop(key, None)
        self.enterContext(redirect_stdout(io.StringIO()))
        self.warnings = self.enterContext(redirect_stderr(io.StringIO()))
        vm._warn.cache_clear()
        self.addCleanup(vm._warn.cache_clear)

    def test_auto_selects_per_launch_using_ram_and_commit(self):
        with patch.object(vm, "available", side_effect=[(9500, 8000), (9000, 4800), (2200, 5500)]):
            self.assertIn("-Xmx2560M", vm.jvm_args(0))
            self.assertIn("-Xmx1792M", vm.jvm_args(1))
            self.assertIn("-Xmx1472M", vm.jvm_args())
        for setting, server in [("0", 3456), ("1", 2048), ("lean", 1472)]:
            with patch.dict(os.environ, SENCLY_QA_COMPACT=setting), patch.object(vm, "available", return_value=(900, 500)):
                self.assertIn(f"-Xmx{server}M", vm.jvm_args())
        self.assertEqual(len(self.warnings.getvalue().splitlines()), 1)

    def test_only_explicit_reserve_interrupts_launch_and_running_fleet(self):
        vm.guard((350, 50), 384)
        with patch.dict(os.environ, SENCLY_QA_RESERVE_MIB="500"):
            vm.guard((5000, 660), 160)
            with patch.object(vm, "available", return_value=(5000, 659)), self.assertRaises(RuntimeError):
                vm.jvm_args()
            with patch.object(vm, "available", return_value=(5000, 499)), self.assertRaises(RuntimeError):
                vm.record(self.root, {}, "soak")
            vm.guard(None)

    def test_non_windows_and_unavailable_counters(self):
        with patch.object(vm, "_WINDOWS", False), patch.object(vm, "_api") as api:
            vm.record(self.root, {}, "mission")
            self.assertEqual(vm.jvm_args(), ["-Xms384M", "-Xmx3456M", "-XX:ActiveProcessorCount=5"])
            api.assert_not_called()
            self.assertFalse((self.root / "vm.csv").exists())
        with patch.object(vm, "_WINDOWS", True), patch.object(vm, "_api", side_effect=OSError):
            self.assertIsNone(vm.available())
            self.assertIsNone(vm.available())
            self.assertEqual(len(self.warnings.getvalue().splitlines()), 1)

    def test_record_uses_only_its_children_and_retains_other_columns_on_error(self):
        self.assertEqual(ct.sizeof(vm._MemoryStatus), 64)
        self.assertEqual(ct.sizeof(vm._ProcessMemory), 8 + 9 * ct.sizeof(ct.c_size_t))
        def read(handle, pointer, length):
            info = ct.cast(pointer, ct.POINTER(vm._ProcessMemory)).contents
            self.assertEqual(length, info.size)
            info.rss = handle * 1024**2 + 1
            info.private = (handle + 42) * 1024**2
            return handle != 2
        children = {self.root / name: Mock(_handle=i, poll=Mock(return_value=None))
                    for i, name in enumerate(("helm", "wing", "fleet", "foreign"), 1)}
        with patch.object(vm, "available", return_value=(5300, 8210)), patch.object(vm, "_api", return_value=read):
            vm.record(self.root, children, "一,二")
            children[self.root / "helm"].poll.return_value = 0
            children[self.root / "fleet"].poll.side_effect = [None, 0]
            vm.record(self.root, children, "shutdown")
        with (self.root / "vm.csv").open(encoding="utf8", newline="") as stream:
            header, first, last = csv.reader(stream)
        self.assertEqual(tuple(header), vm._FIELDS)
        self.assertEqual(first[1:], ["一,二", "5300", "8210", "43", "1", "", "", "45", "3"])
        self.assertEqual(last[4:], [""] * 6)
        self.assertEqual(len(self.warnings.getvalue().splitlines()), 1)
        children[self.root / "foreign"].poll.assert_not_called()

    def test_write_failure_remains_diagnostic(self):
        output = self.root / "vm.csv"
        output.mkdir()
        with patch.object(vm, "available", return_value=(5400, 5200)):
            vm.record(self.root, {}, "fail")
            output.rmdir()
            vm.record(self.root, {}, "recover")
        self.assertIn("recover", output.read_text("utf-8"))

    @unittest.skipUnless(sys.platform == "win32", "Windows native memory accounting")
    def test_native_counters_on_isolated_child(self):
        self.assertIsNotNone(vm.available())
        proc = subprocess.Popen([sys.executable, "-B", "-c", "input()"], stdin=subprocess.PIPE, cwd=self.root,
                                creationflags=subprocess.CREATE_NO_WINDOW)
        try:
            private, rss = vm._process(proc)
            self.assertIsInstance(private, int)
            self.assertIsInstance(rss, int)
        finally:
            proc.communicate(b"done\n", timeout=15)


if __name__ == "__main__":
    unittest.main()
