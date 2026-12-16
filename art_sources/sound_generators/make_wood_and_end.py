"""
Scaccomatto: the default piece set's move, capture and check sounds (wooden), and the
game-over sound every set shares. Everything is made from scratch here (sine waves and
noise), nothing recorded or copied. Run:  python3 make_wood_and_end.py <output folder>
"""
import sys, wave
import numpy as np
from scipy.signal import butter, sosfilt

SR = 44100
OUT = (sys.argv[1] if len(sys.argv) > 1 else '.').rstrip('/') + '/'


def bp(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo, hi], btype='band', fs=SR, output='sos'), x)


def lp(x, f, order=2):
    return sosfilt(butter(order, f, btype='low', fs=SR, output='sos'), x)


def hp(x, f, order=2):
    return sosfilt(butter(order, f, btype='high', fs=SR, output='sos'), x)


def place(dst, src, at):
    i = int(at * SR)
    n = min(len(src), len(dst) - i)
    if n > 0:
        dst[i:i + n] += src[:n]


def knock(pitch=1.0, hard=1.0, dur=0.16, seed=1):
    """A wooden piece set down on a wooden board.

    The board: a low, round thump (felt more than heard). The piece: a handful of wood
    resonances between ~500 Hz and ~2.5 kHz that ring for a few hundredths of a second,
    the lower ones longest -- that's what makes it sound like wood and not plastic.
    The contact: a very short burst of filtered noise for the 'click' at the front.
    """
    r = np.random.default_rng(seed)
    t = np.arange(int(SR * dur)) / SR
    y = np.zeros_like(t)
    # board body: ~150 Hz, gone in ~25 ms, pitch drops a touch as it settles
    f_body = 150 * pitch * (1 + 0.25 * np.exp(-t / 0.006))
    y += 0.9 * np.sin(2 * np.pi * np.cumsum(f_body) / SR) * np.exp(-t / 0.022)
    # wood modes: inharmonic, the main one around 700-800 Hz
    modes = [(1.00, 1.00, 0.030), (1.58, 0.70, 0.022), (2.27, 0.50, 0.016),
             (2.95, 0.35, 0.012), (3.71, 0.22, 0.009), (4.60, 0.12, 0.007)]
    base = 740 * pitch * r.uniform(0.97, 1.03)
    for m, a, tau in modes:
        f = base * m * r.uniform(0.985, 1.015)
        y += a * 0.55 * np.sin(2 * np.pi * f * t + r.uniform(0, 6.28)) * np.exp(-t / tau)
    # contact click: 2-3 ms of noise, mostly 1.5-5 kHz
    n = r.normal(0, 1, len(t)) * np.exp(-t / (0.0016 + 0.0008 * hard))
    y += 1.1 * hard * bp(n, 1500, 5200)
    # a little extra 'wood' colour: noise through the main resonance
    n2 = r.normal(0, 1, len(t)) * np.exp(-t / 0.012)
    y += 0.35 * bp(n2, base * 0.8, base * 1.6)
    y *= np.minimum(1, t / 0.0004)          # no click from a hard start
    return lp(y, 7000)


def mallet(freq, amp=1.0, dur=0.7, tau=0.22, seed=5):
    """A short, bright marimba-like note: woody attack, clean tone, quick fade."""
    r = np.random.default_rng(seed)
    t = np.arange(int(SR * dur)) / SR
    y = np.zeros_like(t)
    for m, a, d in [(1, 1.0, 1.0), (3.93, 0.28, 0.35), (9.2, 0.08, 0.15), (2.0, 0.12, 0.6)]:
        y += a * np.sin(2 * np.pi * freq * m * t) * np.exp(-t / (tau * d))
    n = r.normal(0, 1, len(t)) * np.exp(-t / 0.0025)
    y += 0.5 * bp(n, 2000, 7000)             # the stick hitting the bar
    y *= np.minimum(1, t / 0.0015)
    return amp * y


def save(name, y, peak=0.5):
    y = y / np.max(np.abs(y)) * peak
    n = int(0.006 * SR)
    y[-n:] *= np.linspace(1, 0, n)
    d = (y * 32767).astype(np.int16)
    w = wave.open(OUT + name, 'wb')
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
    w.writeframes(d.tobytes()); w.close()


def silence(sec):
    return np.zeros(int(SR * sec))


# move: one clean knock
b = silence(0.16); place(b, knock(seed=11), 0); save('move-self.wav', b, 0.5)

# capture: the piece knocks the other one off (a quick, brighter clack), then lands
b = silence(0.24)
place(b, 0.75 * knock(pitch=1.35, hard=1.6, dur=0.08, seed=21), 0)
place(b, knock(pitch=0.95, hard=1.2, seed=22), 0.045)
save('capture.wav', b, 0.55)

# check: a firm knock, then a short, higher wooden rap -- "look out"
b = silence(0.30)
place(b, knock(pitch=1.0, hard=1.3, seed=31), 0)
place(b, 0.8 * knock(pitch=1.9, hard=1.8, dur=0.10, seed=32), 0.075)
save('move-check.wav', b, 0.55)

# game over: crisp and final. A sharp wooden clack, then two bright mallet notes a
# fifth apart landing almost together (a little 'ta-dah', low note first).
b = silence(0.95)
place(b, 0.9 * knock(pitch=1.6, hard=2.0, dur=0.09, seed=41), 0)
place(b, mallet(659.25, amp=0.9, tau=0.20, seed=42), 0.035)     # E5
place(b, mallet(987.77, amp=1.0, tau=0.26, seed=43), 0.075)     # B5
place(b, mallet(1318.5, amp=0.35, tau=0.16, seed=44), 0.075)    # E6, just a shine on top
save('game-end.wav', b, 0.5)

print('made: move-self, capture, move-check, game-end in', OUT)

# ── the check sound for the other two piece sets, in their own feel ──
# Classic pieces (assets/sounds/wood/): deeper, heavier wood -- a low knock and a firm rap.
import os
os.makedirs(OUT + 'wood', exist_ok=True)
os.makedirs(OUT + 'soft', exist_ok=True)
b = silence(0.32)
place(b, knock(pitch=0.82, hard=1.2, dur=0.18, seed=51), 0)
place(b, 0.8 * knock(pitch=1.5, hard=1.6, dur=0.11, seed=52), 0.08)
save('wood/move-check.wav', b, 0.55)
# Minimal pieces (assets/sounds/soft/): the same idea, but muffled and rounder.
b = silence(0.30)
place(b, lp(knock(pitch=1.0, hard=0.6, seed=61), 2600), 0)
place(b, 0.75 * lp(knock(pitch=1.7, hard=0.7, dur=0.10, seed=62), 3200), 0.08)
save('soft/move-check.wav', b, 0.5)
print('made: wood/move-check, soft/move-check')
