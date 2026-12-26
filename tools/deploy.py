"""Back up and update the known PCL profile. The default action only previews changes."""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

import build as b
from qa import harness
import release_check


PRESERVE = {"config/ftbquests/quests/lang/en_us.snbt"}
ADDITIONS = {"config/ftbquests/quests/chapters/routes.snbt"}
BACKUPS = b.CACHE / "pcl-backups"


def digest(data):
    return None if data is None else hashlib.sha256(data).hexdigest()


@dataclass(frozen=True)
class Change:
    name: str
    before: bytes | None
    after: bytes | None


def options(raw):
    """Only resolve the exact collision of two old defaults. Preserve every other byte."""
    old = b"key_key.sencly_stellaris.pulse_drive:key.keyboard.g"
    conflict = b"key_key.oritech.augment_screen:key.keyboard.g"
    lines = raw.splitlines()
    if lines.count(old) != 1 or lines.count(conflict) != 1 or raw.count(old) != 1:
        return raw
    if any(row.startswith(b"key_") and row.split(b":")[1:2] == [b"key.keyboard.z"] for row in lines):
        return raw
    return raw.replace(old, old[:-1] + b"z")


def profile():
    root = (b.GAME / "versions" / b.VERSION).absolute()
    if root.resolve(strict=True) != root or not (root / (b.VERSION + ".json")).is_file():
        raise ValueError(f"Unexpected PCL directory {root}")
    return root


def checked_path(root, name):
    allowed = {"options.txt", *(k for k, _ in release_check.release_files())}
    if name in PRESERVE or name not in allowed or "\\" in name or ":" in name:
        raise ValueError(f"Unmanaged file {name}")
    file = root / name
    if name in ADDITIONS and not file.exists() and not file.is_symlink() and file.parent.resolve(strict=True) == file.parent:
        return file
    if (file.resolve(strict=True) != file or not file.is_file()
            or not file.is_relative_to(root) or file.stat().st_nlink != 1):
        raise ValueError(f"Not a regular instance file: {file}")
    return file


def compatible(key, current, baseline):
    if current == baseline:
        return True
    if not key.endswith(".jar"):
        return current.replace(b"\r\n", b"\n") == baseline.replace(b"\r\n", b"\n")
    # A locally compiled baseline can have different member timestamps.
    from io import BytesIO
    with ZipFile(BytesIO(current)) as a, ZipFile(BytesIO(baseline)) as bzip:
        if sorted(a.namelist()) != sorted(bzip.namelist()) or len(a.namelist()) != len(set(a.namelist())):
            return False
        return all(a.read(entry) == bzip.read(entry) for entry in a.namelist())


def plan(root, expected):
    for mod in b.LOCK.values():
        file = root / "mods" / mod["file"]
        if not file.is_file() or b.digest(file) != mod["sha256"]:
            raise ValueError(f"Installed dependency differs: {file}")
    result = []
    base = harness.archive()
    with ZipFile(base / "source.zip") as source:
        for member, staged in release_check.release_files():
            if member in PRESERVE:
                continue
            target = checked_path(root, member)
            old = target.read_bytes() if target.exists() else None
            new = staged.read_bytes()
            if digest(new) != expected[member]:
                raise ValueError(f"Unverified change: {member}")
            if old == new:
                continue
            if member in ADDITIONS:
                if old is not None:
                    raise ValueError(f"New chapter conflicts with local changes: {member}")
                result.append(Change(member, None, new))
                continue
            prior = ((base / member).read_bytes() if member.startswith("mods/") else source.read("pack/" + member))
            if not compatible(member, old, prior):
                raise ValueError(f"Local changes, left intact: {member}")
            if member.endswith(".jar") or not compatible(member, old, new):
                result.append(Change(member, old, new))
    if (root / "options.txt").is_file():
        original = checked_path(root, "options.txt").read_bytes()
        updated = options(original)
        if original != updated:
            result.append(Change("options.txt", original, updated))
    return result


def backup(root, changes):
    BACKUPS.mkdir(exist_ok=True, parents=True)
    with tempfile.NamedTemporaryFile(dir=BACKUPS, prefix="before-", suffix=".zip", delete=False) as f:
        path = Path(f.name)
    detail = {"target": str(root), "files": {c.name: [digest(c.before), digest(c.after)] for c in changes}}
    with ZipFile(path, "w", compression=ZIP_DEFLATED) as z:
        z.writestr("manifest.json", json.dumps(detail, ensure_ascii=False, indent=2))
        for c in changes:
            if c.before is not None:
                z.writestr("files/" + c.name, c.before)
    with ZipFile(path) as z:
        if z.testzip() or any(z.read("files/" + c.name) != c.before for c in changes if c.before is not None):
            raise IOError("Damaged backup")
    return path


def read_member(root, name):
    path = checked_path(root, name)
    return path.read_bytes() if path.exists() else None


def restore_plan(root, path):
    if path.resolve(strict=True).parent != BACKUPS.resolve() or path.suffix.lower() != ".zip":
        raise ValueError("Use a backup from .build/pcl-backups")
    tasks = []
    with ZipFile(path) as z:
        detail = json.loads(z.read("manifest.json"))
        if detail["target"] != str(root):
            raise ValueError("Backup belongs to another instance")
        for name, (before, after) in detail["files"].items():
            data = read_member(root, name)
            if digest(data) == before:
                continue
            goal = z.read("files/" + name) if before else None
            if digest(data) != after or digest(goal) != before or (goal is None and name not in ADDITIONS):
                raise ValueError(f"Changed since update, left intact: {name}")
            tasks.append(Change(name, data, goal))
    return tasks


def replace(root, task):
    path = checked_path(root, task.name)
    if read_member(root, task.name) != task.before:
        raise ValueError(f"File changed during update: {path}")
    if task.after is None:
        if task.name not in ADDITIONS or task.before is None:
            raise ValueError(task.name)
        path.unlink()
        return
    with tempfile.NamedTemporaryFile(dir=path.parent, prefix=".sencly-", suffix=".tmp", delete=False) as fp:
        pending = Path(fp.name)
        fp.write(task.after)
        fp.flush()
        os.fsync(fp.fileno())
    try:
        if pending.read_bytes() != task.after or read_member(root, task.name) != task.before:
            raise IOError(f"Stage verification failed: {path}")
        if task.before is None:
            # Windows rename is exclusive. On POSIX link first for the same guarantee.
            if os.name == "nt":
                os.rename(pending, path)
            else:
                os.link(pending, path)
        else:
            os.replace(pending, path)
    finally:
        pending.unlink(missing_ok=True)


def write_all(root, changes):
    done = []
    try:
        for task in changes:
            replace(root, task)
            done.append(task)
        for task in changes:
            if read_member(root, task.name) != task.after:
                raise IOError(f"Update verification failed for {task.name}")
    except BaseException as cause:
        failures = []
        for task in reversed(done):
            try:
                replace(root, Change(task.name, task.after, task.before))
            except Exception as exc:
                failures.append(str(exc))
        if failures:
            raise RuntimeError(f"Partial rollback, keep the backup: {failures}") from cause
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--candidate", type=Path, help="QA evidence directory")
    action.add_argument("--restore", type=Path, help="Local backup ZIP")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true", help="Preview only (default)")
    mode.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    target = profile()
    if args.restore:
        changes = restore_plan(target, args.restore)
    else:
        report = release_check.verify(args.candidate, complete=args.apply)
        changes = plan(target, report["release"]["files"])
    print(f"{len(changes)} changes in {target}")
    for task in changes:
        print(task.name, digest(task.after) or "(remove added chapter)")
    if changes and args.apply:
        archive = backup(target, changes)
        print("Backup", archive, flush=True)
        write_all(target, changes)
        print("Re-read and verified", len(changes), "files")


if __name__ == "__main__":
    main()
