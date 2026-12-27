"""Install just the approved client artwork in an exact, closed 55ed56b PCL instance."""
from __future__ import annotations

import argparse
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
import re
from tempfile import TemporaryDirectory
import uuid
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[4]
OUT = ROOT / "dist/workshop/main"
BACKUPS = ROOT / ".build/pcl-backups"
PROFILE = "天书工程 · Sencly‘s Project 0.3.0"
TARGET = Path(os.getenv("SENCLY_MC", "D:/.minecraft")) / "versions" / PROFILE
REV = "55ed56b5d61d4175d428a2187b618452dc4b0dc9"
PATCH = "Sencly-Main-Art-1.21.1.zip"
PACK = "Sencly-Industry-1.21.1.zip"
VIEW = "mods/sencly-docks-white-orange.jar"
RESOURCE = "resourcepacks/" + PACK
KEY = "file/" + PACK
MODS = ("sencly-core-0.3.0.jar", "sencly-arrival-0.3.0.jar",
        "sencly-stellaris-0.1.0.jar", "sencly-outpost-0.3.0.jar")
ENTRY = re.compile(rb"(?m)^resourcePacks:([^\r\n]*)")


def check(ok, message):
    if not ok:
        raise ValueError(message)


def digest(data):
    return sha256(data).hexdigest()


def regular(path, *, exists=True):
    check(path.absolute() == path.resolve() and not path.is_symlink(), "Unexpected link " + str(path))
    if exists or path.exists():
        check(path.is_file() and path.stat().st_nlink == 1, "Unexpected file " + str(path))
    return path


def pinned():
    lock = json.loads(regular(Path(__file__).with_name("parts") / "revision.json").read_bytes())
    check(lock["revision"] == REV and set(lock["modules"]) == set(MODS), "Unexpected artwork revision")
    return lock


def rollback_files(target, lock):
    # Local checksums suffice for a rollback even after dist or the album has been cleaned.
    validate(target, lock["modules"])
    files = {}
    for name in (VIEW, RESOURCE):
        blob = regular(target / name).read_bytes()
        check(digest(blob) == lock["outputs"][Path(name).name], "Local artwork changed: " + name)
        files[name] = blob
    return files


def published():
    lock = pinned()
    proof = json.loads(regular(OUT / "checks.json").read_bytes())
    data = regular(OUT / PATCH).read_bytes()
    check(proof["main"] == REV and proof["modules"] == lock["modules"]
          and lock["outputs"][PATCH] == digest(data)
          and proof["packages"][PATCH] == digest(data) == proof["art"]["patch"]
          and len(proof["screenshots"]) == 34
          and "Validated 8 tools across 64 item display contexts" in proof["checks"]
          and any(s.endswith("Four distinct relay meshes.") for s in proof["checks"])
          and any(s.startswith("Frontier display: 200000 FE and redstone stop") for s in proof["checks"]),
          "Unverified main art session")
    with ZipFile(BytesIO(data)) as z:
        check(sorted(z.namelist()) == sorted([VIEW, RESOURCE]) and not z.testzip(), "Unexpected overlay")
        files = {key: z.read(key) for key in (VIEW, RESOURCE)}
    check(digest(files[VIEW]) == proof["art"]["viewer"] and digest(files[RESOURCE]) == proof["art"]["resources"],
          "Mismatched overlay")
    with ZipFile(BytesIO(files[VIEW])) as jar:
        check(jar.testzip() is None and all(x.startswith("plan/senclydocks/") for x in jar.namelist()
              if x.endswith(".class")), "Unexpected client code")
    with ZipFile(BytesIO(files[RESOURCE])) as pack:
        check(pack.testzip() is None and all(x == "pack.mcmeta" or (x.startswith(("assets/sencly/",
              "assets/sencly_outpost/")) and x.endswith((".json", ".png", ".png.mcmeta")))
              for x in pack.namelist()), "Unexpected resource")
    return files, proof["modules"]


def validate(target, modules):
    check(target.name == PROFILE and target.parent.name == "versions" and target.resolve() == target
          and target.is_dir(), "Select the original Sencly 0.3.0 profile")
    for child in ("mods", "resourcepacks"):
        path = target / child
        check(path.is_dir() and path.resolve() == path and not path.is_symlink(), "Missing " + child)
    for name in MODS:
        check(digest(regular(target / "mods" / name).read_bytes()) == modules[name],
              "Main module differs from 55ed56b: " + name)
    return regular(target / "options.txt").read_bytes()


def options(blob):
    entries = list(ENTRY.finditer(blob))
    check(len(entries) == 1, "Expected one resource pack setting")
    setting = entries[0].group(1)
    packlist = json.loads(setting)
    check(isinstance(packlist, list) and all(isinstance(x,str) for x in packlist), "Invalid pack option")
    return packlist


def replace(source, order):
    encoded = json.dumps(order, ensure_ascii=False, separators=(",", ":")).encode()
    return ENTRY.sub(lambda _: b"resourcePacks:" + encoded, source)


def enabled(blob):
    current = options(blob)
    check(KEY not in current, "Existing activation is inconsistent")
    return replace(blob, [*(current or ["vanilla", "mod_resources"]), KEY])


def deactivate(current, before):
    after = enabled(before)
    if current == after:
        return before
    found = options(current)
    if KEY not in found:
        return current
    check(found.count(KEY) == 1, "Multiple local activations")
    # Preserve later changes to unrelated preferences or other selected packs.
    if found == options(after):
        return ENTRY.sub(lambda _: ENTRY.search(before)[0], current)
    return replace(current, [k for k in found if k != KEY])


def installed(target, files, settings):
    return options(settings).count(KEY) == 1 and all(
        regular(target / key, exists=False).is_file() and (target / key).read_bytes() == blob
        for key, blob in files.items())


def add_once(source, dest):
    regular(dest, exists=False)
    check(not dest.exists(), "Existing local files preserved")
    if os.name == "nt":
        source.rename(dest)
    else:
        os.link(source, dest)
        source.unlink()


def backup(before, files):
    check(BACKUPS.absolute() == BACKUPS.resolve(), "Unexpected backup path")
    BACKUPS.mkdir(parents=True, exist_ok=True)
    path = BACKUPS / ("white-orange-" + uuid.uuid4().hex + ".zip")
    info = dict(profile=PROFILE, revision=REV, options=digest(before),
                added={key:digest(data) for key,data in files.items()})
    with ZipFile(path, "x", compression=ZIP_DEFLATED) as z:
        z.writestr("options.txt", before)
        z.writestr("art.json",json.dumps(info,ensure_ascii=False))
    check(read_backup(path,files) == before, "Failed to write backup")
    return path


def read_backup(path, files):
    check(path.parent == BACKUPS and re.fullmatch(r"white-orange-[0-9a-f]{32}\.zip", path.name),
          "Unexpected art backup")
    with ZipFile(regular(path)) as z:
        check(sorted(z.namelist()) == ["art.json", "options.txt"], "Invalid backup")
        info = json.loads(z.read("art.json"))
        data = z.read("options.txt")
    # The previous release used the same two client files. The original
    # settings and both file digests must still match the archived record.
    known = (REV, "f6a220cd8adc06d29555a49962b231f768ac3928")
    check(any(info == dict(profile=PROFILE, revision=rev, options=digest(data),
                           added={key:digest(blob) for key,blob in files.items()}) for rev in known),
          "Unrelated art backup")
    return data


def change(target, files, modules, *, apply=False, restore=None):
    before = validate(target, modules)
    if restore:
        after = deactivate(before, read_backup(restore, files))
        check(all(regular(target / k).read_bytes() == v for k,v in files.items()), "Local artwork changed")
    else:
        if installed(target, files, before):
            return None
        after = enabled(before)
        for key in files:
            check(not regular(target / key, exists=False).exists(), "Existing artwork preserved: " + key)
    if not apply:
        return None
    saved = None if restore else backup(before, files)
    swapped = []
    with TemporaryDirectory(dir=target, prefix=".sencly-front-") as tmp:
        opt = Path(tmp) / "options.txt"
        opt.write_bytes(after)
        check(opt.read_bytes() == after, "Incomplete settings")
        try:
            for key,data in files.items():
                local, draft = target / key, Path(tmp) / Path(key).name
                if restore:
                    check(regular(local).read_bytes() == data, "Local change " + key)
                    add_once(local, draft)
                else:
                    draft.write_bytes(data)
                    check(draft.read_bytes() == data, "Incomplete " + key)
                    add_once(draft, local)
                swapped.append((local, draft, data))
            check(validate(target,modules)==before, "Game settings changed, closing installer")
            if after != before:
                opt.replace(target / "options.txt")
        except BaseException:
            for local, draft, data in reversed(swapped):
                if restore and not local.exists():
                    add_once(draft, local)
                elif not restore and regular(local).read_bytes() == data:
                    add_once(local, draft)
            raise
    current = validate(target,modules)
    check(current == after and ((not any((target / k).exists() for k in files)) if restore
          else installed(target,files,current)), "Post-install verification failed")
    return saved


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--apply", action="store_true")
    modes.add_argument("--check", action="store_true")
    modes.add_argument("--restore", type=Path)
    opt = parser.parse_args()
    if opt.restore:
        lock = pinned()
        files, modules = rollback_files(TARGET, lock), lock["modules"]
    else:
        files, modules = published()
    if opt.check:
        check(installed(TARGET, files, validate(TARGET, modules)), "Not active or local changes")
        print("Verified main artwork and four unchanged modules", TARGET)
        return
    backup_path = change(TARGET, files, modules, apply=opt.apply or opt.restore is not None,
                         restore=opt.restore.absolute() if opt.restore else None)
    if backup_path:
        print("Artwork added. Local backup:", backup_path)
    elif opt.restore:
        print("Restored", TARGET)
    elif opt.apply:
        print("Already installed", TARGET)
    else:
        print("Preview, compatible main profile", TARGET, *files, sep="\n")


if __name__ == "__main__":
    main()

