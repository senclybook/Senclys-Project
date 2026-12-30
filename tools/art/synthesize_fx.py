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
# Original diegetic effects. Peak ceiling, integrated energy (dB / 1 second),
# body length and noise bands (high-pass, low-pass). No sampled material.
_FLIGHT = {
    "ship_ignition":    (.50, -20, 1370, (43, 248), (470, 1850)),
    "ship_pulse":       (.40, -19, 2000, (48, 310), (510, 1960)),
    "ship_warp_charge": (.42, -22,  695, (82, 420), (410, 2700)),
    "ship_warp_boom":   (.60, -19, 1680, (33, 190), (305, 1380)),
    "ship_reentry":     (.52, -19, 2450, (38, 188), (165, 1270)),
    "ship_stow":        (.49, -24,  810, (94, 370), (640, 2890)),
    "laser_beam":       (.32, -31,  175, (180, 510), (940, 3380)),
    "multiblock_form":  (.34, -26,  965, (150, 620), (880, 2460)),
    "ui_click":         (.23, -38,   78, (240, 820), (1320, 3870)),
    "tech_complete":    (.33, -26, 1060, (240, 620), (990, 2980)),
    "elevator_hum":     (.36, -24, 2400, (42, 220),  (420, 1850)),
    "singularity_pulse":(.38, -24, 2200, (36, 195),  (580, 2420)),
    "star_reactor_hum": (.37, -23, 2400, (48, 250),  (390, 1920)),
    "matrix_slot":      (.32, -30,  460, (260, 840), (1240, 3420)),
    "belt_loop":        (.24, -31, 1600, (95, 420),  (780, 2650)),
}
NAMES = (*_CUES, *_FLIGHT)


def _ramp(x):
    x = min(1., max(0., x))
    return x*x*(3-2*x)


def _hit(t, attack, decay):
    return 0. if t <= 0 else -expm1(-t / attack) * exp(-t / decay)


def _jet_sample(name, t, span, low, high):
    a = tau*t
    if name == "ship_ignition":
        # Shaft speeds are phase integrals of two independent start-up curves.
        rotor = tau*(102*t + 21*expm1(-3.26*t))
        fan = tau*(348*t + 95*expm1(-2.73*t))
        valve = _hit(t, .002, .06) * (.38*high + .6*sin(a*189))
        air = .16*high*_hit(t-.06, .07, .32)
        body = _ramp((t-.08)/.68) * (.59*sin(rotor) + .26*sin(2*rotor+.3) + .32*low)
        return (valve + air + body + _hit(t, .12, .84)*(.29*sin(fan) + .07*sin(2*fan))) * _ramp((span-t)/.57)
    if name == "ship_pulse":
        # Periodic, free-running coils. Each oscillator and LFO closes in exactly 2 s.
        drive = 74*a + .12*sin(3*a) + .21*sin(5.5*a)
        flow = .54*sin(drive) + .28*sin(2*drive) + .14*sin(3*drive+.08*sin(41*a))
        flow += .08*sin(302*a + 1.7*sin(4.5*a)) + .38*low + .053*high
        return flow * (.8 + .094*sin(8*a) + .051*sin(15.5*a) + .034*sin(32*a))
    if name == "ship_warp_charge":
        u = t/span
        coil = tau*(68*t + 78*t*u + 120*t*u**3)
        overtone = 1.51*coil + .43*sin(tau*(9*t + 27*t*t))
        field = .48*sin(coil) + .21*sin(overtone) + .18*sin(2*coil) + .13*sin(3.02*coil)
        return (.36*low + .12*high*u + field) * _ramp(u/.85) * _ramp((1-u)/.14)
    if name == "ship_warp_boom":
        shock = tau*(45*t - 4.3*expm1(-32*t))
        reflection = _hit(t-.092,.007,.29) * (.39*low + .31*sin(59*a) + .062*high)
        rumble = _hit(t, .006, .36)*(.90*sin(shock) + .41*sin(1.97*shock) + .27*low)
        return rumble + reflection + .24*high*_hit(t,.002,.07) + .11*sin(171*a+.8*sin(2*a))*_hit(t,.02,.28)
    if name == "ship_reentry":
        # Turbulent pressure swells against the plates, then a tail of thinner air.
        air = .76 + .15*sin(a*3.42) + .09*sin(a*7.4+.5*sin(a*1.37))
        heat = _ramp(t/.58) * _ramp((span-t)/1.37)
        load = .58*low + .23*high*air + .19*sin(51*a+.73*sin(12*a)) + .09*sin(102*a)
        return heat*(air*load + .06*sin(332*a-159*t*t)) + .12*high*_hit(t-.11,.24,.63)
    if name == "ship_stow":
        ram = _hit(t, .029, .34) * _ramp((.53-t)/.18)
        wave = ram*(.26*high + .31*low + .32*sin(a*(218-108*t)) + .10*sin(a*(438-222*t)))
        for dt, strength in ((t-.018,.45),(t-.397,1.),(t-.474,.57)):
            if dt > 0:
                latch = tau*(112*dt-.95*expm1(-121*dt))
                wave += strength*(_hit(dt,.0016,.062)*(.67*sin(latch)+.34*sin(2.7*latch)+.43*low)
                                  + .46*high*_hit(dt,.0014,.016))
        return wave
    if name == "laser_beam":
        beam = tau*(668*t - 2.2*expm1(-178*t))
        buzz = sin(beam + .45*sin(136*a)) + .28*sin(beam*2) + .34*sin(334*a)
        return (.41*buzz + .13*high) * _hit(t,.003,.069) * (.82+.18*sin(43*a)) + .29*low*_hit(t,.002,.052)
    if name == "ui_click":
        return _hit(t,.0013,.013)*(.66*sin(a*(1300-4800*t)) + .32*sin(724*a) + .14*high) + .4*low*_hit(t,.001,.008)
    if name == "elevator_hum":
        # Deep resonant magnetic tether hum with subtle harmonic shimmer and climber glide.
        env = _ramp(t/.38) * _ramp((span-t)/.48)
        glide = tau*(62*t + 1.4*sin(0.9*a))
        coil = .54*sin(glide) + .26*sin(2*glide + .25) + .14*sin(3*glide) + .09*sin(248*a + .4*sin(2.5*a))
        return env * (coil + .22*low + .07*high*(.65 + .35*sin(1.8*a)))
    if name == "singularity_pulse":
        # Gravitational lens sub-harmonic pulse with crystalline orbital overtone.
        env = _ramp(t/.28) * _ramp((span-t)/.56)
        lfo = .66 + .34*sin(1.35*a - 1.2)
        sub = .58*sin(46*a + .22*sin(2.7*a)) + .30*sin(92*a) + .14*sin(138.4*a)
        glass = (.15*sin(442*a + .3*sin(3.1*a)) + .09*sin(663*a)) * _hit(t-.08, .18, .92)
        return env * (lfo*(sub + .24*low) + glass + .05*high)
    if name == "star_reactor_hum":
        # Controlled magnetic plasma containment thrum with steady harmonic corona.
        env = _ramp(t/.32) * _ramp((span-t)/.44)
        plasma = .50*sin(78*a + .18*sin(6.5*a)) + .28*sin(156*a + .14*sin(11*a)) + .16*sin(234.5*a)
        corona = .08*sin(468*a + .35*sin(9*a)) + .26*low + .10*high*(.75 + .25*sin(5.2*a))
        return env * (plasma + corona)
    if name == "matrix_slot":
        # Crisp crystalline optical-lock chime when a matrix snaps into research/production.
        tick = _hit(t, .0014, .016) * (.48*sin(a*(1480 - 3200*t)) + .30*high + .25*low)
        chime = (_hit(t-.012, .005, .14) * (.56*sin(659.3*a) + .36*sin(987.8*a) + .20*sin(1318.5*a))
                 + _hit(t-.055, .006, .18) * (.42*sin(880.0*a) + .22*sin(1760.0*a)))
        return tick + chime
    if name == "belt_loop":
        # Gentle, unobtrusive mechanical conveyor roller whir for dense automated floors.
        env = _ramp(t/.24) * _ramp((span-t)/.28)
        rollers = (.36*low + .22*high) * (.78 + .22*sin(9.5*a))
        servo = .24*sin(118*a + .12*sin(19*a)) + .12*sin(236*a)
        return env * (rollers + servo)
    # A single struck resonator with different partials for a structure lock and a lab receipt.
    lab = name == "tech_complete"
    modes = ((493.9, .64), (740.8, .46), (987.9, .31), (1244.5, .24)) if lab else (
             (293.7, .74), (440.5, .52), (587.3, .33), (879.5, .17))
    ring = sum(amp*sin(freq*a + .12*sin(2.6*a))*_hit(t,.006 if i<2 else .028,.25-.019*i)
               for i,(freq,amp) in enumerate(modes))
    return ring + (.36*low + .21*high)*_hit(t,.002,.038)


def _flight_pcm(name):
    ceiling, energy, ms, lo, hi = _FLIGHT[name]
    count = round(ms*RATE/1000)
    rng = Random("farstar/"+name)
    mix = [_jet_sample(name, i/RATE, ms/1000, x, y)
           for i, (x, y) in enumerate(zip(_noise(rng, count, *lo), _noise(rng, count, *hi)))]
    mix = list(_filter(_filter(mix, 31, True), 3600))
    # Soft edges even at a loop wrap. The pulse envelope itself follows the throttle in ShipAudio.
    attack = round(.002 * RATE)
    tail = attack if name == "ship_pulse" else min(round(.065 * RATE), count//4)
    for i in range(attack):
        mix[i] *= _ramp(i/attack)
    for i in range(tail):
        mix[-1-i] *= _ramp(i/tail)
    gain = min(ceiling/max(map(abs,mix)), 10**(energy/20)*sqrt(RATE/sum(x*x for x in mix)))
    data = array("f", (x*gain for x in mix))
    if sys.byteorder != "little":
        data.byteswap()
    return data.tobytes()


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
    if name in _FLIGHT:
        return _flight_pcm(name)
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
