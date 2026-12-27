"""Mixes the sounds of the shop from single hits of a real drum kit. See README.md next to this file.

    python3 -I mix.py <folder with the hits as wav> <folder for the results>
"""

import sys
from pathlib import Path

import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfilt, sosfiltfilt

RATE = 44100
HITS, RESULTS = Path(sys.argv[1]), Path(sys.argv[2])
chance = np.random.default_rng(21)


def load(name):
    rate, samples = wavfile.read(HITS / f"{name.replace('/', '__')}.wav")
    assert rate == RATE
    return samples.astype(float) if samples.ndim == 2 else np.repeat(samples[:, None], 2, 1).astype(float)


def onset(samples):
    loud = np.abs(samples).max(1)
    return int(np.argmax(loud > 0.12 * loud.max()))


def layered(*mics):
    """The same hit from several microphones, cut just before the stick lands."""
    loaded = [(load(name), level) for name, level in mics]
    start = max(0, min(onset(samples) for samples, _ in loaded) - 90)
    length = max(len(samples) for samples, _ in loaded) - start
    mixed = np.zeros((length, 2))
    for samples, level in loaded:
        part = samples[start:]
        mixed[: len(part)] += level * part
    mixed[:60] *= np.linspace(0, 1, 60)[:, None]
    return mixed


def faded(samples, seconds, fade):
    samples = samples[: int(seconds * RATE)].copy()
    n = min(len(samples), int(fade * RATE))
    samples[-n:] *= (0.5 + 0.5 * np.cos(np.linspace(0, np.pi, n)))[:, None]
    return samples


def level(hits, peak):
    """Together, so that softer ones stay softer among themselves."""
    top = max(np.abs(hit).max() for hit in hits)
    return [hit * peak / top for hit in hits]


def kick(layer):
    hits = [
        layered((f"kick_24__kick__kick__k_vl{layer}_rr{i}", 1), (f"kick_24__kick__oh__k_vl{layer}_rr{i}", 0.5))
        for i in (1, 2, 3)
    ]
    return level([faded(hit, 0.6, 0.35) for hit in hits], 1)


def snare(layer):
    hits = [
        layered(
            (f"snare_14__center__top__sn_center_vl{layer}_rr{i}", 1),
            (f"snare_14__center__oh__sn_center_vl{layer}_rr{i}", 0.9),
        )
        for i in (1, 2)
    ]
    return level([faded(hit, 0.45, 0.3) for hit in hits], 1)


def hat(layer):
    hits = [layered((f"hihat_14__cl__oh__ht_cl_vl{layer}_rr{i}", 1)) for i in (1, 2, 3, 4)]
    return level([faded(hit, 0.3, 0.15) for hit in hits], 1)


BEATS_PER_MINUTE = 75
STEP = 60 / BEATS_PER_MINUTE / 4
BARS = 8
SWING = 0.28 * STEP
# Loudness from 1 to 9 for each sixteenth note.
KICK = ["8......5..7.....", "8..3...5..6....."]
SNARE = ["....7..2.1..7.1.", "....7..1.2..7..2"]
HAT = ["5.3.6.3.5.3.6.32", "5.3.6.3.5.326.3."]
# The start again after the end, and the end again before the start. Whatever a decoder adds or cuts
# at the edges, the loop between them stays whole.
MARGIN = 0.25


def beat():
    length = round(BARS * 16 * STEP * RATE)
    mix = np.zeros((length + 2 * RATE, 2))
    drums = {
        "kick": (KICK, kick(3), kick(6), 0.42, 0.0),
        "snare": (SNARE, snare(2), snare(6), 0.42, 0.014),
        "hat": (HAT, hat(2), hat(4), 0.36, 0.0),
    }
    for pattern, soft, loud, volume, late in drums.values():
        turn = 0
        for bar in range(BARS):
            for step, sign in enumerate(pattern[bar % 2]):
                if sign == ".":
                    continue
                force = int(sign) / 9
                hits = loud if force > 0.5 else soft
                hit = hits[turn % len(hits)]
                turn += 1
                # The very first stroke is exact, because the loop starts there.
                loose = 0 if bar == step == 0 else chance.normal(0, 0.003)
                at = (bar * 16 + step) * STEP + (SWING if step % 2 else 0) + late + loose
                i = max(0, round(at * RATE))
                mix[i : i + len(hit)] += hit * volume * force * chance.uniform(0.93, 1.07)
    whole = mix[:length]
    whole[: 2 * RATE] += mix[length:]

    # Filtered and evened out as a circle, so that nothing changes at the seam.
    circle = np.concatenate([whole, whole, whole])
    circle = sosfilt(butter(2, 40, "highpass", fs=RATE, output="sos"), circle, axis=0)
    circle = sosfilt(butter(1, 7000, "lowpass", fs=RATE, output="sos"), circle, axis=0)
    loudness = np.sqrt(
        np.maximum(sosfiltfilt(butter(1, 6, fs=RATE, output="sos"), (circle**2).mean(1)), 1e-9)
    )
    threshold = np.percentile(loudness, 60)
    circle *= (np.maximum(loudness / threshold, 1) ** -0.45)[:, None]
    whole = circle[length : 2 * length]
    whole = np.tanh(1.6 * whole / np.abs(whole).max()) / np.tanh(1.6)
    margin = round(MARGIN * RATE)
    return 0.8 * np.concatenate([whole[-margin:], whole, whole[:margin]])


def lid():
    """Wood and padding: the bass drum, played slower, with the knock of a soft snare for small speakers."""
    hit = kick(6)[0]
    slower = np.arange(0, len(hit) - 1, 0.72)
    slow = np.stack([np.interp(slower, np.arange(len(hit)), hit[:, c]) for c in (0, 1)], 1)
    knock = sosfilt(butter(2, 900, "lowpass", fs=RATE, output="sos"), snare(2)[0], axis=0)
    knock = faded(knock, 0.2, 0.15)
    slow[: len(knock)] += 0.8 * knock / np.abs(knock).max()
    return faded(slow, 0.7, 0.4)


def latch():
    """Two catches: short strokes on the closed hi-hat, played faster."""
    out = np.zeros((int(0.3 * RATE), 2))
    for at, hit in zip((0, 0.045, 0.1, 0.145), hat(4)):
        faster = np.arange(0, len(hit) - 1, 1.35)
        fast = np.stack([np.interp(faster, np.arange(len(hit)), hit[:, c]) for c in (0, 1)], 1)
        part = faded(fast, 0.05, 0.035) * (1 if at in (0, 0.1) else 0.55)
        i = int(at * RATE)
        out[i : i + len(part)] += part
    return out


def picked_up():
    """A crash of 17 inches, struck softly with a mallet and a brush."""
    mallet = layered(("crash_17__mallet__oh__cr_m_vl2_rr1", 1))
    brush = layered(("crash_17__brush__oh__cr_b_vl2_rr1", 1))
    mallet, brush = level([mallet], 1)[0], level([brush], 0.6)[0]
    n = min(len(mallet), len(brush))
    return faded(mallet[:n] + brush[:n], 1.8, 1.5)


def put_back():
    """The same crash, silenced by the padding at once."""
    crash = level([layered(("crash_17__brush__oh__cr_b_vl2_rr2", 1))], 0.7)[0]
    crash = faded(crash, 0.22, 0.2)
    out = np.zeros((int(0.5 * RATE), 2))
    out[: len(crash)] += crash
    soft = faded(kick(3)[1], 0.35, 0.3) * 0.7
    i = int(0.03 * RATE)
    out[i : i + len(soft)] += soft
    return out


for name, make in {"beat": beat, "lid": lid, "latch": latch, "pick-up": picked_up, "put-back": put_back}.items():
    sound = make()
    if name != "beat":
        sound = 0.8 * sound / np.abs(sound).max()
    wavfile.write(RESULTS / f"{name}.wav", RATE, (sound * 32767).astype(np.int16))
