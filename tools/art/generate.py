"""Rebuild tracked workshop assets in isolation, checking the checkout unless --write is given."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct
import subprocess
import tempfile

import factory_models
import hulls
import logistics_readouts
import processing_detail
import starship
import synthesize_fx
import working_overlays
import workcell_models


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RESOURCES = ROOT / "src/main/resources"


def java():
    for folder in (ROOT / ".build/JAVA21", Path(os.environ.get("JAVA_HOME", "."))):
        for exe in ("java", "java.exe"):
            binary = folder / "bin" / exe
            if binary.is_file():
                return binary.resolve()
    binary = shutil.which("java")
    if binary:
        return Path(binary)
    raise SystemExit("Cannot find JDK 21. Set JAVA_HOME.")


# Some build hosts only have a JDK and Python. Bind the exporter source (LF
# normalized) and the ordered set of Ogg bytes to a single reviewed digest.
# A changed cue OR exporter always requires fresh synthesis, never a silent skip.
AUDIO_FINGERPRINT = "2b3e594f604d4ff033463658350d9a8d785e0f2f6790f5be2449086cb4b42d35"


def sound_fingerprint(root):
    digest = hashlib.sha256((HERE / "synthesize_fx.py").read_bytes().replace(b"\r\n", b"\n"))
    for name in synthesize_fx.NAMES:
        cue = root / "sounds" / (name+".ogg")
        if not cue.is_file():
            return None
        digest.update(cue.read_bytes())
    return digest.hexdigest()


def audio(destination, export):
    tracked = RESOURCES / "assets/sencly"
    if not export and not shutil.which("ffmpeg") and sound_fingerprint(tracked) == AUDIO_FINGERPRINT:
        # Without an encoder a read-only check can still verify all published bytes.
        (destination / "sounds").mkdir(exist_ok=True)
        for name in synthesize_fx.NAMES:
            path = Path("sounds") / (name+".ogg")
            shutil.copyfile(tracked / path, destination / path)
    else:
        synthesize_fx.generate(destination)
        actual = sound_fingerprint(destination)
        if actual != AUDIO_FINGERPRINT:
            raise ValueError("Audio export changed. Review cues and libvorbis version, then update "
                             f"AUDIO_FINGERPRINT in generate.py to {actual}")
    registry = {n: {"subtitle": "subtitles.sencly."+n, "sounds": ["sencly:"+n]}
                for n in synthesize_fx.NAMES}
    (destination / "sounds.json").write_text(json.dumps(registry, indent=2)+"\n", encoding="utf-8")


def render(output, proof=None, export=False):
    for source in ("Art", "PowerArt", "WarehouseArt", "ProductArt", "FactorySurfaces"):
        args = ["--textures-only"] if source == "Art" else []
        if source == "ProductArt" and proof:
            args.append(proof)
        subprocess.run([java(), "-Dfile.encoding=UTF-8", "-Djava.awt.headless=true",
                        HERE / (source + ".java"), output, *args], cwd=output, check=True)
    destination = output / "assets/sencly"
    for track in ("track", "timed_track", "magnetic_track"):
        meta = destination / "textures/block" / (track + ".png.mcmeta")
        data = {"animation": {"frametime": 1, "interpolate": track == "track"}}
        fmt = {"separators": (",", ":")} if track == "track" else {"indent": 2}
        meta.write_text(json.dumps(data, **fmt)+"\n", encoding="utf-8")
    factory_models.generate(destination)
    hulls.generate(destination)
    starship.generate(destination)
    workcell_models.generate()
    processing_detail.generate()
    logistics_readouts.generate()
    working_overlays.generate()
    audio(destination, export)
    validate(destination)


def validate(root):
    """Audit staged models and animations before touching the checkout."""
    for path in root.glob("textures/**/*.png"):
        w, h = struct.unpack(">II", path.read_bytes()[16:24])
        if h == w or path.is_relative_to(root / "textures/models/armor"):
            continue
        meta = path.with_suffix(".png.mcmeta")
        if not w or h % w or not meta.exists():
            raise ValueError(f"Invalid animation strip {path.name} ({w}x{h})")
        animation = json.loads(meta.read_text(encoding="utf-8"))["animation"]
        if animation.get("frametime", 1) < 1:
            raise ValueError(f"Invalid frame time: {path.name}")
    bound, elements = set(), {}
    for path in root.glob("models/block/*.json"):
        model = json.loads(path.read_text(encoding="utf-8"))
        elements[path.stem] = model.get("elements", [])
        textures = model["textures"]
        bound.update(textures.values())
        for target in textures.values():
            if target.startswith("sencly:"):
                ref = "textures/" + target.split(":")[1] + ".png"
                if not (root / ref).exists() and not (RESOURCES / "assets/sencly" / ref).exists():
                    raise ValueError((path.name, "missing texture", ref))
        for box in model.get("elements", []):
            for face in box["faces"].values():
                if face["texture"].removeprefix("#") not in textures:
                    raise ValueError((path.name, "missing material", face))
                if not all(0 <= x <= 16 for x in face.get("uv", [])):
                    raise ValueError((path.name, "invalid UV", face))
            data = box.get("neoforge_data")
            if data and (box.get("shade", True) or data["ambient_occlusion"] or
                         not 0 < data["block_light"] == data["sky_light"] <= 15):
                raise ValueError((path.name, "invalid emitted light"))
    for tile in (root / "textures/block/workshop").glob("*.png"):
        if factory_models.textured(tile.stem) not in bound:
            raise ValueError(f"Unbound workshop texture: {tile.name}")
    # Every orientation has exactly one live instrument. Catches a missing
    # rotation/working condition and an accidentally emissive standby or fault layer.
    for name in (*factory_models.LINES, *workcell_models.DEVICES, "crusher", "coal_generator"):
        state = json.loads((root / "blockstates" / (name+".json")).read_text(encoding="utf-8"))
        active, layers = [], []
        for entry in state["multipart"]:
            variant = entry["apply"]["model"].removeprefix("sencly:block/")
            if variant not in elements:
                raise ValueError((name, "missing layer", variant))
            parts = elements[variant]
            when = entry.get("when", {})
            # Rotation is shared by every layer. Check solids once in local
            # coordinates, including all combinations of clamps and indicators.
            if when.get("facing") in (None, "north"):
                for prior, label, boxes in layers:
                    if any(when[k] != prior[k] for k in when.keys() & prior.keys()):
                        continue
                    for a in boxes:
                        for b in parts:
                            if all(a["from"][i] < b["to"][i] and b["from"][i] < a["to"][i]
                                   for i in range(3)):
                                raise ValueError((name, "overlapping layers", label, variant))
                layers.append((when, variant, parts))
            if when.get("working") == "true":
                active.append(when.get("facing"))
                if not any(p.get("neoforge_data", {}).get("block_light") == 15 for p in parts):
                    raise ValueError((name, "missing live lamp"))
            elif when.get("working") == "false":
                if name in workcell_models.DEVICES and any(
                        p["from"][2] < 1.375 and p["from"][1] < 12.5 and p["to"][1] > 6.5
                        and p["from"][0] < 11.5 and p["to"][0] > 4.5 for p in parts):
                    raise ValueError((name, "warning covers the workcell engraving"))
                if any(p.get("neoforge_data", {}).get("block_light") == 15 for p in parts):
                    raise ValueError((name, "live lamp on standby"))
        expected = [None] if name == "coal_generator" else list(factory_models.FACES)
        if len(active) != len(expected) or set(active) != set(expected):
            raise ValueError((name, "incorrect live orientations", active))


def content(path):
    if not path.exists():
        return None
    data = path.read_bytes()
    return data.replace(b"\r\n", b"\n") if path.suffix in {".json", ".mcmeta"} else data


def unused_workcells():
    """Only complete dial sets owned by workcell_models are eligible for explicit pruning."""
    root = RESOURCES / "assets/sencly"
    names = (root / "lang/zh_cn.json").read_text("utf8")
    for path in sorted((root / "models/block").glob("dial_*_running.json")):
        key = path.stem[5:-8]
        if not key or not key.replace("_", "").isalnum() or key in workcell_models.DEVICES:
            continue
        if f'"block.sencly.{key}"' in names or (RESOURCES / f"data/sencly/loot_table/blocks/{key}.json").exists():
            continue
        state = root / f"blockstates/{key}.json"
        if not state.is_file() or "sencly:block/workcell_waiting" not in state.read_text("utf8"):
            continue
        files = [path, state, root / f"models/block/{key}.json", root / f"models/item/{key}.json",
                 root / f"textures/block/dial_{key}.png", root / f"textures/block/{path.stem}.png",
                 root / f"textures/block/{path.stem}.png.mcmeta"]
        if any(not f.is_file() or f.is_symlink() or not f.resolve().is_relative_to(root.resolve()) for f in files):
            raise ValueError(f"Unexpected dial set: {key}")
        yield from files


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--write", action="store_true", help="Apply updates in src/main/resources")
    cli.add_argument("--sheet", type=Path, help="Optional contact sheet for stock items")
    cli.add_argument("--prune-workcells", action="store_true", help="Remove complete, unused machine dial sets with --write")
    args = cli.parse_args()
    stale = list(unused_workcells())
    if stale and not (args.write and args.prune_workcells):
        raise SystemExit(f"{len(stale)} unused workcell assets. Inspect before running --write --prune-workcells.")
    with tempfile.TemporaryDirectory(prefix="sencly-factory-") as folder:
        staging = Path(folder)
        render(staging, args.sheet.resolve() if args.sheet else None, export=args.write)
        files = sorted(f.relative_to(staging) for f in staging.rglob("*") if f.is_file())
        changed = [path for path in files if content(staging / path) != content(RESOURCES / path)]
        for path in changed:
            target = path.relative_to("assets/sencly")
            # The freight trunk is a static structural block in the original tower kit.
            if target.as_posix() in {"industrial/shells.bin", "models/block/freight_trunk.json"}:
                continue
            if ((target.parts[0] not in {"textures", "models", "blockstates", "sounds"}
                 and target.as_posix() != "sounds.json") or target.name == "refiner.json"
                    or target.name.lower().startswith("freight")):
                raise ValueError(f"Unexpected output from workshop generators: {target}")
        if changed and not args.write:
            raise SystemExit("Outdated generated resources. Run python -B tools/art/generate.py --write\n"
                             + "\n".join(map(str, changed)))
        for path in changed:
            target = RESOURCES / path
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(staging / path, target)
        for path in stale:
            path.unlink()
        print(f"Workshop assets: {len(files)} generated, {len(changed)} updates.")


if __name__ == "__main__":
    main()
