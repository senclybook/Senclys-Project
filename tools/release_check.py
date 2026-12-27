"""Bind acceptance and delivery to the exact compiled pack, including KubeJS and the quest book."""
import hashlib
import json
from pathlib import Path

import build as b

CHECKS = ("build", "python", "java", "industry", "story", "art", "probes", "runtime", "resume", "upgrade",
          "opening", "clients", "metrics")


def inputs():
    files = [b.ROOT / "mods.lock.json", b.ROOT / "tools/art/Art.java", b.ROOT / "tools/build.py"]
    for folder in (b.PACK, *(b.ROOT / mod.rel_root / "src/main" for mod in b.MODULES)):
        files.extend(p for p in folder.rglob("*") if p.is_file())
    data = hashlib.sha256()
    for p in sorted(files):
        data.update(p.relative_to(b.ROOT).as_posix().encode("utf8") + b"\0")
        data.update(bytes.fromhex(b.digest(p)))
    return data.hexdigest()


def release_files():
    yield from ((f"mods/{jar}", b.STAGE / "mods" / jar) for jar in b.MODULE_BY_JAR)
    for directory, ext in [("config/ftbquests/quests", "*.snbt"), ("kubejs", "*.js")]:
        for path in sorted((b.PACK / directory).rglob(ext)):
            yield path.relative_to(b.PACK).as_posix(), path


def signature():
    for jar in b.MODULE_BY_JAR:
        b.validate_module(b.STAGE / "mods" / jar)
    files = {name: b.digest(p) for name, p in release_files()}
    for name, digest in files.items():
        if b.digest(b.STAGE / name) != digest:
            raise ValueError(f"Staging differs from pack: {name}")
        if name.startswith("mods/") and b.digest(b.ROOT / "dist" / Path(name).name) != digest:
            raise ValueError(f"Distribution differs from staging: {name}")
    return {"source": inputs(), "files": files}


def report_path(folder):
    """Only accept evidence stored directly in the named run, even when resuming it."""
    path = Path(folder).absolute()
    if path.name == "summary.json":
        path = path.parent
    proof = path / "summary.json"
    if (path.parent != b.CACHE.resolve() or not path.name.startswith("qa-")
            or path.is_symlink() or path.resolve() != path
            or proof.is_symlink() or proof.resolve() != proof
            or proof.exists() and (not proof.is_file() or proof.stat().st_nlink != 1)):
        raise ValueError("Use a QA result directory under .build")
    return proof


def verify(folder, complete=True):
    report = json.loads(report_path(folder).read_text("utf-8"))
    if report.get("mode") != "candidate" or report.get("seconds") != 1800 or report.get("locale") != "zh_cn":
        raise ValueError("Only a full Chinese candidate run can be used")
    checks = report["checks"]
    if complete:
        for k in CHECKS:
            if checks.get(k, {}).get("state") != "通过":
                raise ValueError(f"Incomplete candidate: {k}")
    sig = signature()
    if report.get("release") != sig:
        raise ValueError("Sources, JARs, scripts or quests changed since verification")
    if checks["build"].get("detail") != {name: sig["files"]["mods/" + name] for name in b.MODULE_BY_JAR}:
        raise ValueError("Candidate build does not match the staged JARs")
    return report
