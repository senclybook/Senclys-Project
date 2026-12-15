"""Recreate the workshop texture pass, or verify it without touching the checkout."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / "tools/art"
TEXTURES = Path("src/main/resources/assets/sencly/textures/block")
ELECTRIC = ("coal_generator", "thermal_generator", "wind_turbine", "energy_exchanger")
GROUPS = ("crusher_detail", "processing_detail", "utility_detail", "logistics_readouts", "matrix_lab_detail", "working_overlays")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Regenerate the tracked art in this checkout")
    args = parser.parse_args()
    commands = (["java", str(ART / "PowerArt.java"), mode] for mode in ("--coal-only", "--electric-machines"))
    if args.write:
        for cmd in commands:
            subprocess.run(cmd, cwd=ROOT, check=True)
    else:
        with tempfile.TemporaryDirectory() as tmp:
            for cmd in commands:
                subprocess.run(cmd, cwd=tmp, check=True)
            for name in ELECTRIC:
                for part in (name, name + "_top"):
                    rel = TEXTURES / (part + ".png")
                    if (Path(tmp) / rel).read_bytes() != (ROOT / rel).read_bytes():
                        raise SystemExit(f"Out of date: {rel}")
    for group in GROUPS:
        cmd = [sys.executable, "-B", str(ART / (group + ".py"))]
        if not args.write:
            cmd.append("--check")
        subprocess.run(cmd, cwd=ROOT, check=True)
    print("Workshop materials, utility readouts and work animations verified.")


if __name__ == "__main__":
    main()
