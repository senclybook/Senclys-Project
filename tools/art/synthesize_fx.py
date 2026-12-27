"""Original mono workshop cues. Only exporting Ogg needs FFmpeg with libvorbis."""
import argparse
from array import array
from math import cos, exp, expm1, sin, sqrt, tau
from pathlib import Path
from random import Random
import shutil
import subprocess
import sys

RATE = 44100


def _contact(at, weight, size):
    """Short inharmonic contact, a damped mounting plate and a little spring bounce."""
    return (
        (at, .61 * weight, .25, 4.8, -950 / size, 2630 / size),
        (at + .2, .83 * weight, .37, 8, 844 / size, 821 / size),
        (at + .3, .41 * weight, .36, 5, 1525 / size, 1493 / size),
        (at + .6, .34 * weight, .41, 7, -550 / size, 1750 / size),
        (at + 1.1, .74 * weight, 1.4, 15, 314 / size, 260 / size),
        (at + 1.8, .18 * weight, .51, 19, 1251 / size, 1220 / size),
        (at + 5.1, .31 * weight, .29, 3.8, -910 / size, 2310 / size),
    )


# Per cue: length (ms), peak ceiling, energy (dB for 1 second), layers.
# Layers: offset (ms), gain, attack/decay (ms), start/end Hz, optional glide time (ms).
# Negative start denotes a filtered noise band. Running cues are single events, not loops.
_CUES = {
    # MachineFx plays the clamp at 1.55x. Leave enough travel between catch and release.
    "assemble": (319, .216, -37, (
        *_contact(0, .72, 1.75),
        (4, .56, 2, 31, 185, 148),
        (10, .28, 16, 54, -178, 716),
        (37, .12, 19, 33, -346, 1256),
        *_contact(122, 1, 1.44),
        (126, .65, 2, 32, 204, 168),
        *_contact(149, .36, 1.70),
    )),
    # Two distinct descending strikes on the rising edge of the jam signal.
    "jam": (253, .33, -32, (
        *_contact(0, .68, 1.03),
        (0, 1, 1.2, 22, 423, 342, 15),
        *_contact(106, .72, 1.35),
        (107, .91, 1.1, 25, 321, 248, 17),
    )),
    # The HUD reuses one sweep at .92x and 1.32x.
    "scan": (380, .16, -32, (
        (0, .85, 12, 84, 552, 825, 114),
        (0, .21, 6, 69, -314, 922),
        (12, .26, 19, 81, -689, 1450),
        (32, .17, 14, 51, 819, 977, 100),
    )),
    # A soft exhaust plume with room to die away before the next 16-tick pulse.
    "jet": (635, .224, -32, (
        (0, .75, 30, 167, -88, 426),
        (8, .49, 36, 163, -380, 1390),
        (17, .17, 48, 144, -1180, 2520),
        (0, .45, 14, 85, 112, 176, 52),
    )),
    # Seat the conductor, then snap the spring into the socket.
    "wire": (180, .29, -35, (
        *_contact(0, .59, 1.24),
        *_contact(35, 1, .95),
        (38, .21, .45, 11, 971, 852),
        (52, .18, .49, 5, -820, 1710),
    )),
    "pump": (361, .20, -34, (
        *_contact(0, .29, 1.47),
        (6, 1, 10, 68, 151, 90, 41),
        (24, .25, 13, 66, -155, 620),
        (59, .29, 7, 38, 219, 382, 43),
        *_contact(132, .22, 1.65),
        (139, .28, 3, 23, 310, 186, 12),
        (167, .13, 4, 25, -341, 771),
    )),
    # Clutch closes, the flywheel settles near 96 Hz, then exhaust recedes.
    "generator": (588, .24, -29, (
        *_contact(0, .63, 1.44),
        (21, 1, 20, 163, 72, 101, 85),
        (25, .51, 27, 140, 144, 202, 85),
        (27, .52, 14, 108, -116, 587),
        (56, .19, 31, 91, -342, 958),
        (82, .27, 3, 29, 163, 86, 13),
        (139, .14, 3, 33, -177, 631),
    )),
    # A rumbling roller, then uneven fractures. At most one completed batch per column/sec.
    "crusher_work": (261, .152, -39, (
        (0, .76, 3, 58, 132, 81, 23),
        (0, .52, 3, 33, -218, 835),
        (11, .39, .4, 7, -643, 1780),
        (37, .28, 1, 10, -537, 1421),
        (62, .19, .6, 8, -653, 1582),
        (96, .56, 2, 25, -312, 1294),
        (99, .58, 3, 31, 178, 98, 19),
        (112, .24, .5, 6, -850, 1520),
        (139, .18, 1, 9, -513, 1489),
    )),
    # Gentle latch and a short settling field, without a repeating pitched bell.
    "matrix_work": (244, .118, -38, (
        *_contact(0, .42, 1.01),
        (2, .74, 9, 48, 419, 367, 32),
        (21, .30, 15, 36, -482, 1152),
        (52, .31, 6, 29, 239, 204, 13),
        (56, .13, 3, 19, 1140, 862, 11),
        *_contact(59, .17, 1.15),
    )),
    # UtilityFeedback gives a section one rotor pulse per 100 ticks, including ignition.
    "generator_work": (534, .103, -37, (
        (0, .89, 33, 155, 93, 98, 120),
        (0, .46, 31, 131, 186, 196, 120),
        (8, .47, 27, 122, -106, 469),
        (65, .22, 21, 93, -258, 712),
        (139, .25, 26, 58, 186, 178, 34),
    )),
}
NAMES = tuple(_CUES)


def _filter(samples, hz, high_pass=False):
    """Two-pole Butterworth section with unity passband gain."""
    angle = tau * hz / RATE
    c, alpha = cos(angle), sin(angle) / sqrt(2)
    sign = -1 if high_pass else 1
    b = (1 - sign * c) / (2 * (1 + alpha))
    a1, a2 = -2 * c / (1 + alpha), (1 - alpha) / (1 + alpha)
    x1 = x2 = y1 = y2 = 0.
    for x in samples:
        y = b * (x + sign * 2 * x1 + x2) - a1 * y1 - a2 * y2
        yield y
        x1, x2, y1, y2 = x, x1, y, y1


def _noise(rng, count, low, high):
    # Pre-roll filters before the attack so even a short click has a settled spectrum.
    warm = RATE // 40
    source = (rng.random() - .5 for _ in range(count + warm))
    band = list(_filter(_filter(source, low, True), high))[warm:]
    gain = sqrt(count / sum(x * x for x in band))
    return (x * gain for x in band)


def _glide(count, start, end, glide=26):
    # Integrate a decaying frequency offset to keep the rotor phase continuous.
    for i in range(count):
        t = i / RATE
        yield sin(tau * (end * t + (end - start) * glide / 1000 * expm1(-t * 1000 / glide)))


def _pcm(name):
    length, peak, energy, layers = _CUES[name]
    mix = [0.] * round(RATE * length / 1000)
    rng = Random(name)
    for offset, gain, attack, decay, start, end, *glide in layers:
        first = round(RATE * offset / 1000)
        count = len(mix) - first
        wave = _noise(rng, count, -start, end) if start < 0 else _glide(count, start, end, *glide)
        for i, sample in enumerate(wave):
            ms = 1000 * i / RATE
            mix[first + i] += gain * sample * -expm1(-ms / attack) * exp(-ms / decay)
    if name == "generator_work":
        # Small pressure variations on the flywheel, with no hard retriggers.
        for i, sample in enumerate(mix):
            angle = tau * i / RATE
            mix[i] = sample * (1 + .26 * sin(17.8 * angle) + .12 * sin(36.4 * angle))
    mix = list(_filter(_filter(mix, 48, True), 2540))
    # Fade both ends to eliminate clicks introduced by cutting a layer mid-cycle.
    for i in range(RATE // 1000):
        mix[i] *= sin(tau * i / (4 * (RATE // 1000))) ** 2
    for i in range(RATE // 40):
        mix[-1 - i] *= sin(tau * i / (4 * (RATE // 40))) ** 2
    volume = min(peak / max(map(abs, mix)), 10 ** (energy / 20) * sqrt(RATE / sum(x * x for x in mix)))
    data = array("f", (x * volume for x in mix))
    if sys.byteorder != "little":
        data.byteswap()
    return data.tobytes()


def generate(destination):
    """Write only sounds/*.ogg under a staging assets/sencly directory."""
    root = Path(destination).resolve()
    out = root / "sounds"
    tracked = Path(__file__).resolve().parents[2] / "src/main/resources"
    if root.is_relative_to(tracked) or out.resolve() != out:
        raise ValueError("Use an isolated assets/sencly directory")
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("Exporting the workshop sounds requires FFmpeg with libvorbis on PATH")
    # Encode into memory first. FFmpeg never opens a path in the resource tree.
    encoded = {}
    for serial, name in enumerate(NAMES, 1):
        path = out / (name + ".ogg")
        if path.is_symlink() or path.exists() and (not path.is_file() or path.stat().st_nlink != 1):
            raise ValueError(f"Refusing to overwrite a redirected or shared output: {path}")
        args = [ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error",
                "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
                "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "6",
                "-flags:a", "+bitexact", "-fflags", "+bitexact",
                "-serial_offset", str(serial), "-f", "ogg", "pipe:1"]
        encoded[path] = subprocess.run(args, input=_pcm(name), stdout=subprocess.PIPE, check=True).stdout
    out.mkdir(parents=True, exist_ok=True)
    for path, data in encoded.items():
        path.write_bytes(data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path, help="Staging directory, e.g. .build/fx/assets/sencly")
    generate(parser.parse_args().destination)
