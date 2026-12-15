"""Regenerate original 16px logistics markings (Pillow); no third-party assets."""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/sencly/textures/block"


def panel(name, brushed, ink, markings, check):
    im = Image.new("RGB", (16, 16), brushed)
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 15, 15), outline="#5c6870")
    d.line((0, 15, 15, 15), fill="#141b20")
    d.rectangle((2, 2, 13, 13), fill=ink, outline="#10171a")
    for p in [(1, 1), (14, 1), (1, 14), (14, 14)]:
        d.point(p, fill="#b2b7ad")
    markings(d)
    file = OUT / (name + ".png")
    if check:
        with Image.open(file) as prior:
            if prior.mode != im.mode or prior.size != im.size or prior.tobytes() != im.tobytes():
                raise SystemExit("Out of date: " + str(file))
    else:
        im.save(file)


def junction(d):
    # Symmetric three-way glyph. No arrowheads: ports may send or receive.
    d.line((8, 4, 8, 11), width=2, fill="#67c4be")
    d.line((4, 8, 11, 8), width=2, fill="#67c4be")
    for x, y in [(8, 4), (4, 8), (11, 8), (8, 11)]:
        d.rectangle((x-1, y-1, x+1, y+1), fill="#709e98")
    d.rectangle((7, 7, 9, 9), fill="#caf2db")


def filter_mark(d):
    # Mesh and item sample, deliberately not a routing arrow.
    for x in [4, 6, 8, 10, 12]:
        d.line((x, 6, x, 10), fill="#ac7957")
    for y in [6, 8, 10]:
        d.line((4, y, 12, y), fill="#ac7957")
    d.rectangle((7, 3, 9, 5), fill="#ffe0a0")
    d.line((6, 12, 10, 12), fill="#ddaa6d")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    panel("junction_readout", "#4a555b", "#202e31", junction, args.check)
    panel("sorter_readout", "#535049", "#2c211d", filter_mark, args.check)
