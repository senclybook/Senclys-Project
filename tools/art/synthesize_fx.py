"""Rebuild Sencly one-shots from scratch. Requires NumPy, SciPy, ffmpeg with libvorbis."""
from pathlib import Path
import subprocess
import numpy as np
from scipy.signal import butter, sosfilt

RATE = 44100
OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/sencly/sounds"


def render(name, duration, peak, layers):
    t = np.arange(round(RATE * duration)) / RATE
    mix = np.zeros_like(t)
    rng = np.random.default_rng(int.from_bytes(name.encode(), 'little'))
    for delay, amplitude, attack, decay, start, end in layers:
        x = np.maximum(0, t - delay)
        if start < 0:  # band-limited air or impact
            filt = butter(2, [-start, end], 'bandpass', fs=RATE, output='sos')
            tone = sosfilt(filt, rng.standard_normal(len(x)))
            tone /= tone.std()
        else:  # linear chirp
            tone = np.sin(2 * np.pi * x * (start + .5 * (end-start)*x/(duration-delay)))
        mix += amplitude * tone * (-np.expm1(-x/attack)) * np.exp(-x/decay)
    mix *= np.clip((duration-t)/.025, 0, 1)
    mix *= peak / np.abs(mix).max()
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'f32le', '-ar', str(RATE),
                    '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '5',
                    '-fflags', '+bitexact', str(OUT / (name + '.ogg'))],
                   input=mix.astype('<f4').tobytes(), check=True)


if __name__ == '__main__':
    OUT.mkdir(exist_ok=True, parents=True)
    # Delay, gain, attack, decay (seconds), start/end Hz. Negative start selects noise.
    render('jam', .21, .36, [
        (0, 1, .0008, .015, 390, 240), (0, .43, .0004, .009, -680, 2800),
        (.093, .8, .001, .018, 308, 190), (.093, .3, .0005, .011, -530, 2150)])
    render('scan', .42, .22, [
        (0, 1, .014, .105, 640, 1360), (.082, .4, .012, .085, 970, 1600),
        (0, .078, .02, .094, -800, 2500)])
    render('jet', .36, .30, [
        (0, .56, .015, .096, -170, 1460), (.012, .22, .042, .095, -1550, 5000),
        (0, .67, .023, .071, 165, 362)])
    render('wire', .19, .39, [
        (0, .65, .0004, .009, -1180, 5400), (0, 1, .001, .022, 709, 700),
        (.009, .52, .001, .031, 1720, 1700), (.009, .6, .001, .019, 352, 312)])
    render('pump', .27, .21, [
        (0, 1, .012, .062, 130, 74), (.04, .38, .012, .049, 255, 490),
        (.008, .19, .016, .062, -230, 720)])
    render('generator', .39, .26, [
        (0, .43, .002, .022, -310, 1420), (.009, 1, .017, .103, 84, 157),
        (.015, .55, .035, .098, 168, 314), (.04, .18, .05, .083, -340, 940)])
    # Low-gain running cues: dry double crunch, paired lab tones, low motor burble.
    render('crusher_work', .205, .14, [
        (0, .69, .002, .032, -360, 1550), (0, .70, .004, .038, 108, 77),
        (.070, .64, .004, .032, -580, 2010), (.077, .39, .005, .022, 175, 93)])
    render('matrix_work', .245, .115, [
        (0, .73, .013, .051, 414, 418), (0, .09, .009, .037, 830, 836),
        (.061, .66, .013, .051, 620, 624), (.064, .16, .010, .038, 1242, 1248)])
    render('generator_work', .290, .125, [
        (0, .83, .023, .104, 79, 92), (0, .46, .020, .073, 157, 184),
        (.041, .42, .013, .070, -121, 482), (.101, .33, .014, .051, 160, 142)])
