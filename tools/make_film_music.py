# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
"""The battle films' music for Commands & Colors: Medieval: tunes of the period, all centuries out of copyright, played
on real recorded instruments from the VS Chamber Orchestra Community Edition (VSCO-2 CE, by Sam Gossner and Simon
Dalzell, released CC0 1.0: no rights reserved, so a film can go on YouTube; github.com/sgossner/VSCO-2-CE). Mark's film
standard (core "Battle films"): period tunes in the public domain, real instruments, never chiptune.

The medieval band, as near as the library comes: sackbuts (its old trombone), natural trumpet, shawms (oboes), the
bombarde's drone (bassoon), recorder (flute without vibrato), the fiddle (solo violin), a bowed drone (cello and viola
sections), harp, tabor and nakers (tenor drum, hand drum, small kettledrums), tambourine and finger cymbals.

The tunes (notes as transcribed on English Wikipedia, which gives them in its articles; the melodies themselves are
medieval and free of copyright; MUSIC-SOURCES.md lists each with the article revision):
  lhomme_arme    L'homme armé, the armed man: 15th-century Burgundian song, the best-known soldiers' tune of the
                 Middle Ages (set by Dufay, Ockeghem, Josquin). Sackbuts and trumpet over the drone, shawms, tabor.
  dies_irae      Dies irae, the 13th-century sequence (Gregorian, Dorian mode). Low strings and bassoon in organum
                 (the tune in parallel fifths, as 9th to 12th-century singers sang it), the hand drum, then the brass.
  ce_fut_en_mai  Ce fut en mai, by the trouvère Moniot d'Arras (13th century). Recorder and fiddle over harp and
                 drone, tambourine and finger cymbals: the camp's music, for the tour and the turns told in brief.
  end            The battle's end: the last cadence of L'homme armé on sackbuts and trumpet, nakers and drone.

  python3 -I tools/make_film_music.py <VSCO-2-CE folder> art [piece ...] [--keep]
      writes art/film_intro_<piece>.wav for every piece (or those named), art/film_end.wav and art/film_call.wav; --keep lists the samples used

Mono, 16-bit, 44.1 kHz. Each intro plays its tune through (about 35 to 45 seconds, long enough for the titles and a
battlefield tour) and fades over its last INTRO_FADE seconds.
"""
import os, re, sys, wave, subprocess, glob
import numpy as np

SR = 44100
INTRO_S, INTRO_FADE = 45.0, 3.0
rng = np.random.default_rng(1346)
LIB = None
USED = set()


# ---------------------------------------------------------------- reading the library (as CCN's make_film_music.py)
_cache = {}
def level(x):
    """A sample's loudness: the RMS of its loudest half second."""
    n = int(0.5 * SR); 
    if len(x) <= n: return float(np.sqrt(np.mean(x ** 2))) + 1e-9
    e = np.convolve(x ** 2, np.ones(2048) / 2048, 'valid'); i = int(np.argmax(e))
    a = max(0, min(len(x) - n, i - n // 4)); return float(np.sqrt(np.mean(x[a:a + n] ** 2))) + 1e-9


_levels = {}
def evened(path, loud):
    """A sample brought to one level for all the library (its players were recorded at very different gains), its
    loudness layer kept in a gentler measure: loud 0..1."""
    x = load(path)
    if path not in _levels: _levels[path] = level(x)
    return x * (0.1 * (0.35 + 0.65 * loud)) / _levels[path]


def load(path):
    """A sample as mono float at SR (ffmpeg reads every format the library uses)."""
    if path in _cache: return _cache[path]
    USED.add(path)
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'], capture_output=True, check=True).stdout
    x = np.frombuffer(raw, dtype='<f4').astype(np.float64)
    _cache[path] = x
    return x


NOTE = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
def midi_of(name):
    m = re.match(r'([A-G])([#b]?)(-?\d)$', name)
    k = NOTE[m.group(1)] + (1 if m.group(2) == '#' else -1 if m.group(2) == 'b' else 0)
    return k + 12 * (int(m.group(3)) + 1)


def hz(m): return 440.0 * 2 ** ((m - 69) / 12)


def note(name): return hz(midi_of(name))


def f0(x, fmin=35, fmax=2200):
    """The sample's pitch: autocorrelation over a steady stretch (after the attack)."""
    a = int(0.15 * SR); seg = x[a:a + int(0.5 * SR)]
    if len(seg) < 4096: seg = x[:8192]
    seg = seg - seg.mean(); n = len(seg)
    N = 1 << (2 * n - 1).bit_length(); F = np.fft.rfft(seg, N); ac = np.fft.irfft(F * np.conj(F))[:n]
    lo, hi = int(SR / fmax), int(SR / fmin)
    if hi >= n: hi = n - 1
    lag = lo + int(np.argmax(ac[lo:hi])); return SR / lag


def drum_pitch(x):
    """A kettledrum's note: the strongest partial between 60 and 250 Hz once the stick's noise has gone."""
    seg = x[int(0.08 * SR):int(0.9 * SR)]; F = np.abs(np.fft.rfft(seg * np.hanning(len(seg)))); f = np.fft.rfftfreq(len(seg), 1 / SR)
    k = (f > 60) & (f < 250); return float(f[k][np.argmax(F[k])])


class Instrument:
    """One articulation of an instrument: its samples by pitch, loudness layer and take. The names' octave is checked
    against the samples' own pitch (some libraries name middle C C3)."""
    def __init__(self, folder, pattern=r'_([A-G][#b]?-?\d)_'):
        files = sorted(glob.glob(os.path.join(LIB, folder, '*.wav')))
        if not files: raise SystemExit('no samples in ' + os.path.join(LIB, folder))
        self.s = []
        for p in files:
            m = re.search(pattern, os.path.basename(p))
            if not m: continue
            v = re.search(r'_v(\d+)', os.path.basename(p)); v = int(v.group(1)) if v else 1
            self.s.append((midi_of(m.group(1)), v, p))
        shifts = []
        for mi, v, p in self.s[::max(1, len(self.s) // 6)]:
            d = f0(load(p)); shifts.append(round(np.log2(d / hz(mi))))
        self.oct = int(np.median(shifts)) if shifts else 0
        self.layers = sorted({v for _, v, _ in self.s})
        self.n = 0

    def play(self, freq, d=None, vel=0.7, rel=0.12, att=0.0):
        """The note at freq for d seconds (None: the sample's own length), the loudness layer by vel (0..1)."""
        want = 69 + 12 * np.log2(freq / 440.0)
        layer = self.layers[min(len(self.layers) - 1, int(vel * len(self.layers)))]
        cands = [c for c in self.s if c[1] == layer] or self.s
        best = min(cands, key=lambda c: (abs(c[0] + 12 * self.oct - want), self.n % 2 if True else 0))
        self.n += 1
        x = evened(best[2], (self.layers.index(best[1]) + 1) / len(self.layers))
        ratio = freq / hz(best[0] + 12 * self.oct)
        if abs(ratio - 1) > 1e-4:   # retuned by resampling (a few semitones at most)
            idx = np.arange(0, len(x) - 1, ratio); x = np.interp(idx, np.arange(len(x)), x)
        if d is not None:
            n = int((d + rel) * SR)
            if len(x) > n: x = x[:n].copy(); r = int(rel * SR); x[-r:] *= np.linspace(1, 0, r) ** 2
        if att > 0: a = min(len(x), int(att * SR)); x = x.copy(); x[:a] *= np.linspace(0, 1, a)
        return x


class Hits:
    """Unpitched strokes in loudness layers and takes (the side drum, bass drum, cymbals, triangle)."""
    def __init__(self, pattern):
        files = sorted(glob.glob(os.path.join(LIB, pattern)))
        if not files: raise SystemExit('no samples for ' + pattern)
        self.by = {}
        for p in files:
            v = re.search(r'_(?:v|)(\d+|ff|fff|mf|mp|pp)(?:_|\.)', os.path.basename(p))
            k = v.group(1) if v else '1'
            k = {'pp': 1, 'mp': 3, 'mf': 5, 'ff': 7, 'fff': 9}.get(k, k); k = int(k)
            self.by.setdefault(k, []).append(p)
        self.keys = sorted(self.by); self.n = 0; self.g = 1.0

    def hit(self, vel=0.7):
        k = self.keys[min(len(self.keys) - 1, int(vel * len(self.keys)))]
        ps = self.by[k]; self.n += 1
        return evened(ps[self.n % len(ps)], (self.keys.index(k) + 1) / len(self.keys)) * self.g


# ---------------------------------------------------------------- playing
def put(mix, x, at, g=1.0):
    i = int(at * SR)
    if i >= len(mix): return
    if i < 0: x = x[-i:]; i = 0
    j = min(len(mix), i + len(x)); mix[i:j] += x[:j - i] * g


def section(m, inst, freq, at, d, vel=0.7, players=2, g=1.0, att=0.0):
    """A section: the players a little apart in tuning and time, as a band is."""
    for k in range(players):
        put(m, inst.play(freq * 2 ** (rng.normal(0, 4) / 1200), d, vel, att=att), at + abs(rng.normal(0, 0.012)) * (k > 0), g / players ** 0.5)


def tune(m, inst, seq, at, beat, vel=0.7, players=2, g=1.0, legato=1.0, shift=1.0, accent=None):
    """seq: (note, beats) pairs; '-' a rest; 'a+b' a chord."""
    for nm, b in seq:
        if nm != '-':
            for one in nm.split('+'):
                section(m, inst, note(one) * shift, at, b * beat * legato, vel, players, g)
        at += b * beat
    return at




def timp(m, at, freq, vel=0.8, g=1.0):
    fr, p = min(TIMP, key=lambda t: abs(np.log2(t[0] / freq)))
    x = load(p)
    if p not in _levels: _levels[p] = level(x)
    x = x * 0.25 / _levels[p]; ratio = freq / fr
    x = np.interp(np.arange(0, len(x) - 1, ratio), np.arange(len(x)), x)
    put(m, x, at, g * vel)


def timp_roll(m, at, d, freq, vel=0.6, g=1.0, swell=True):
    t = 0.0
    while t < d:
        k = t / d; put(m, np.zeros(1), 0)
        timp(m, at + t, freq, (0.3 + 0.7 * k if swell else 1) * vel, g * 0.45)
        t += 0.075 + rng.normal(0, 0.004)


# ---------------------------------------------------------------- the hall
def reverb(x, secs=1.8, mix=0.22):
    """A hall's reflections (filtered decaying noise), the dry band in front."""
    n = int(secs * SR); t = np.arange(n) / SR
    ir = rng.standard_normal(n) * np.exp(-6.9 * t / secs)
    F = np.fft.rfft(ir); f = np.fft.rfftfreq(n, 1 / SR); F *= 1 / (1 + (f / 5000) ** 2); ir = np.fft.irfft(F, n)
    ir[:int(0.012 * SR)] = 0; ir /= np.sqrt(np.sum(ir ** 2))
    N = 1 << (len(x) + n - 1).bit_length()
    wet = np.fft.irfft(np.fft.rfft(x, N) * np.fft.rfft(ir, N), N)[:len(x)]
    return x * (1 - mix) + wet * mix * 0.9


def finish(m, fade=INTRO_FADE, rv=(1.8, 0.22)):
    m = reverb(m, *rv)
    n = int(fade * SR); m[-n:] *= np.linspace(1, 0, n) ** 1.5
    return m / (np.max(np.abs(m)) + 1e-9) * 0.89


def blank(d=INTRO_S): return np.zeros(int(d * SR))



def setup():
    global SACK, TPT, SHAWM, BOMB, REC, FID, CELLO, VIOLA, HARP, TABOR, HAND, TAMB, FING, TIMP
    SACK = Instrument('Brass/OldTrombone/Sustain'); TPT = Instrument('Brass/Trumpet/sus')
    SHAWM = Instrument('Woodwinds/Oboe/Sus'); BOMB = Instrument('Woodwinds/Bassoon/sus')
    REC = Instrument('Woodwinds/Flute/susNV'); FID = Instrument('Strings/Solo Violin/Arco Vib')
    CELLO = Instrument('Strings/Cello Section/susvib'); VIOLA = Instrument('Strings/Viola Section/susvib')
    HARP = Instrument('Strings/Harp')
    TABOR = Hits('VSCO 1 Percussion/drums/tenor/tenor_lower/tenor_*.wav'); HAND = Hits('VSCO 1 Percussion/drums/other/ethnic/giant/hand/EthnicLargeHand_hit_*.wav')
    TAMB = Hits('Percussion/Tamb1-Hit_*.wav'); FING = Hits('VSCO 1 Percussion/varMetal/various/Fing_Cymb.wav')
    TABOR.g, HAND.g, TAMB.g, FING.g = 1.5, 1.6, 0.7, 0.5
    TIMP = []
    for p in sorted(glob.glob(os.path.join(LIB, 'Percussion/Timpani/Timpani*_Hit_v3_rr1_Sum.wav'))):
        TIMP.append((drum_pitch(load(p)), p))


def tabor(m, at, vel=0.6, g=1.0): put(m, TABOR.hit(vel), at + rng.normal(0, 0.004), g)
def hand(m, at, vel=0.6, g=1.0): put(m, HAND.hit(vel), at + rng.normal(0, 0.004), g)
def tamb(m, at, vel=0.5, g=1.0): put(m, TAMB.hit(vel), at + rng.normal(0, 0.004), g)
def fing(m, at, vel=0.5, g=1.0): put(m, FING.hit(vel), at, g)
def drone(m, inst, notes, at, d, vel=0.5, g=0.4):
    """A held drone (the bourdon), renewed every few seconds so the samples never run out."""
    t = 0.0
    while t < d:
        seg = min(4.0, d - t)
        for nm in notes: put(m, inst.play(note(nm) * 2 ** (rng.normal(0, 3) / 1200), seg + 0.3, vel, rel=0.5, att=0.35), at + t, g)
        t += seg


def transpose(seq, k):
    """A tune moved k semitones (a rest stays a rest)."""
    names = ['C', 'C#', 'D', 'Eb', 'E', 'F', 'F#', 'G', 'Ab', 'A', 'Bb', 'B']
    def one(nm):
        if nm == '-': return nm
        mi = midi_of(nm) + k; return names[mi % 12] + str(mi // 12 - 1)
    return [('+'.join(one(x) for x in n.split('+')), b) for n, b in seq]
def length(seq): return sum(b for _, b in seq)


# ---------------------------------------------------------------- the tunes, in beats (a quarter note one beat)
# L'homme armé (3/4, the mode on G): A, B (the middle strain, "On a fait partout crier"), A again
HOMME_A = [('G4', 2), ('G4', 1), ('C5', 2), ('C5', 1), ('Bb4', 1), ('A4', 2), ('G4', 3), ('D5', 1), ('D5', 1), ('G4', 1),
           ('-', 1), ('D5', 1), ('D5', 1), ('D5', 1), ('C5', 2), ('Bb4', 1), ('A4', 2), ('G4', 3), ('D5', 1), ('D5', 1), ('D5', 1), ('G4', 3)]
HOMME_B = [('G5', 2), ('G5', 1), ('F5', 2), ('F5', 1), ('G5', 2), ('G5', 1), ('D5', 3), ('G5', 2), ('G5', 1), ('F5', 2), ('F5', 1),
           ('G5', 2), ('G5', 1), ('D5', 2), ('G5', 1), ('A5', 2), ('G5', 1), ('F5', 1), ('E5', 2), ('D5', 3), ('-', 3)]
HOMME_A2 = HOMME_A[:-4] + [('G4', 3)]   # the last strain as written: it ends on "doibt on doubter" without the repeat
# Dies irae (Dorian on D, unmeasured chant: a breath held at each line's end)
DIES = [('F3', 1), ('E3', 1), ('F3', 1), ('D3', 1), ('E3', 1), ('C3', 1), ('D3', 1), ('D3', 2),
        ('F3', 1), ('F3', .5), ('G3', .5), ('F3', .5), ('E3', .5), ('D3', .5), ('C3', .5), ('E3', 1), ('F3', 1), ('E3', 1), ('D3', 2),
        ('A2', 1), ('C3', .5), ('D3', .5), ('D3', 1), ('D3', .5), ('C3', .5), ('E3', 1), ('F3', 1), ('E3', 1), ('D3', 2)]
# Ce fut en mai (3/4, F), four strains, the upbeat first
MAI = [('F4', 1),
       ('G4', 1), ('A4', 1), ('Bb4', 1), ('C5', 2), ('F5', 1), ('E5', 1), ('D5', 1), ('E5', 1), ('C5', 2), ('C5', 1),
       ('Bb4', 1), ('A4', 1), ('G4', 1), ('A4', 1), ('Bb4', 1), ('C5', 1), ('A4', 3), ('A4', 2), ('F4', 1),
       ('G4', 1), ('A4', 1), ('Bb4', 1), ('C5', 2), ('F5', 1), ('E5', 1), ('D5', 1), ('E5', 1), ('C5', 2), ('C5', 1),
       ('Bb4', 1), ('A4', 1), ('G4', 1), ('A4', 1), ('G4', 1), ('E4', 1), ('F4', 3), ('F4', 2), ('A4', 1),
       ('C5', 1), ('Bb4', 1), ('A4', 1), ('G4', 2), ('A4', 1), ('Bb4', 1), ('A4', 1), ('G4', 1), ('F4', 2), ('G4', 1),
       ('A4', 1), ('G4', 1), ('F4', 1), ('E4', 2), ('F4', 1), ('G4', 3), ('G4', 2), ('A4', 1),
       ('C5', 1), ('Bb4', 1), ('A4', 1), ('G4', 2), ('A4', 1), ('Bb4', 1), ('A4', 1), ('G4', 1), ('F4', 2), ('G4', 1),
       ('A4', 2), ('G4', 1), ('A4', 1), ('G4', 1), ('E4', 1), ('F4', 3), ('F4', 2)]


# ---------------------------------------------------------------- the pieces
def lhomme_arme():
    """The armed man: the nakers and tabor set the step, the shawms play the first strain over the drone, sackbuts and
    trumpet take it up, the middle strain loud on all, the first strain again, the last chord held."""
    beat = 0.36; bar = 3 * beat
    total = 2 * bar + (length(HOMME_A) + length(HOMME_A) + length(HOMME_B) + length(HOMME_A2)) * beat + 4
    m = np.zeros(int(total * SR))
    timp(m, 0.0, note('G2'), 0.9); timp(m, bar, note('D3'), 0.7); timp(m, bar + 2 * beat, note('D3'), 0.6)
    t0 = 2 * bar; end_tunes = total - 4
    for b in range(int((end_tunes - t0) / bar) + 1):   # the tabor in three: strong, rest, light
        at = t0 + b * bar; tabor(m, at, 0.7); tabor(m, at + 2 * beat, 0.35)
        if b % 4 == 3: tabor(m, at + 2.5 * beat, 0.3)
    drone(m, BOMB, ['G2', 'D3'], t0, end_tunes - t0, 0.55, 0.45)
    at = t0
    at = tune(m, SHAWM, HOMME_A, at, beat, 0.65, 2, 0.6, legato=0.92)                     # the shawms alone
    a2 = tune(m, SACK, transpose(HOMME_A, -12), at, beat, 0.7, 2, 0.75, legato=0.9)       # the sackbuts take it
    tune(m, SHAWM, HOMME_A, at, beat, 0.6, 2, 0.4, legato=0.92)
    tune(m, TPT, HOMME_A, at, beat, 0.55, 1, 0.3, legato=0.85)
    at = a2
    b2 = tune(m, TPT, HOMME_B, at, beat, 0.85, 2, 0.6, legato=0.88, shift=0.5)            # the middle strain: everyone
    tune(m, SHAWM, HOMME_B, at, beat, 0.8, 2, 0.5, legato=0.9, shift=0.5)
    tune(m, SACK, transpose(HOMME_B, -24), at, beat, 0.8, 2, 0.7, legato=0.88)
    for k in range(0, int(length(HOMME_B)), 3): timp(m, at + k * beat, note('G2') if (k // 3) % 2 == 0 else note('D3'), 0.6)
    at = b2
    fin = tune(m, SACK, transpose(HOMME_A2, -12), at, beat, 0.8, 2, 0.75, legato=0.9)
    tune(m, SHAWM, HOMME_A2, at, beat, 0.7, 2, 0.5, legato=0.92); tune(m, TPT, HOMME_A2, at, beat, 0.7, 1, 0.35, legato=0.85)
    # the last chord: G with its fifth, held, the nakers rolling under it
    for inst, nm, g in ((SACK, 'G2', 0.8), (SACK, 'D3', 0.6), (TPT, 'G4', 0.4), (SHAWM, 'D5', 0.3), (CELLO, 'G2', 0.4)):
        section(m, inst, note(nm), fin - 3 * beat, 3 * beat + 3.0, 0.75, 2, g)
    timp_roll(m, fin - 3 * beat, 2.2, note('G2'), 0.7); timp(m, fin - 3 * beat + 2.2, note('G2'), 1.0)
    return finish(m, fade=2.5, rv=(2.2, 0.26))


def dies_irae():
    """The day of wrath: the hand drum slow under a bowed drone on D, the chant in the low strings and bombarde in
    organum (the tune with its fifth below), a second time an octave up with the sackbuts, and once more with all,
    the last line slowed."""
    beat = 0.62
    total = 2.0 + 3 * length(DIES) * beat + 3 * 1.2 + 5
    m = np.zeros(int(total * SR))
    drone(m, CELLO, ['D2', 'A2'], 0.0, total - 3.0, 0.45, 0.4)
    hand(m, 0.0, 0.8); hand(m, 1.0, 0.5)
    at = 2.0
    for rnd in range(3):
        start = at
        mel = transpose(DIES, 12 * (rnd > 0))
        at = tune(m, VIOLA if rnd == 0 else SACK, mel, at, beat, 0.55 + 0.12 * rnd, 2, 0.7, legato=0.97)
        tune(m, BOMB, transpose(mel, -7), start, beat, 0.5 + 0.1 * rnd, 2, 0.45, legato=0.97)   # organum: the fifth below
        if rnd == 2:
            tune(m, SHAWM, transpose(mel, 12), start, beat, 0.6, 2, 0.35, legato=0.95)
            tune(m, TPT, transpose(mel, 12), start, beat, 0.5, 1, 0.25, legato=0.9)
        for k in range(int(length(DIES))):   # the drum on every second note, heavier at each line's end
            if k % 2 == 0: hand(m, start + k * beat, 0.35 + 0.1 * rnd)
        timp(m, start, note('D3'), 0.5 + 0.15 * rnd)
        fing(m, at - 0.2, 0.5)
        at += 1.2
    for inst, nm, g in ((SACK, 'D3', 0.6), (SACK, 'A3', 0.45), (CELLO, 'D2', 0.5), (BOMB, 'D2', 0.4), (SHAWM, 'D5', 0.25)):
        section(m, inst, note(nm), at - 1.2, 4.5, 0.6, 2, g)
    timp_roll(m, at - 1.2, 2.5, note('D3'), 0.6); timp(m, at + 1.3, note('D3'), 0.9)
    return finish(m, fade=3.0, rv=(3.0, 0.34))


def ce_fut_en_mai():
    """May-time: the harp's bourdon and the drone, the recorder with the tune, the fiddle joining at the second
    strain and taking the tune itself the second time through, the tambourine on the beat."""
    beat = 0.40; bar = 3 * beat
    total = 2 * length(MAI) * beat + 2 * bar + 3
    m = np.zeros(int(total * SR))
    drone(m, VIOLA, ['F3', 'C4'], 0.0, total - 2.5, 0.35, 0.25)
    t0 = bar
    nbar = int((total - 3 - t0) / bar)
    for b in range(nbar):   # the harp on the bar, the tambourine on the beat, a finger cymbal each eight bars
        at = t0 + b * bar
        for nm, dt in (('F2', 0), ('C3', beat), ('F3', 2 * beat)): put(m, HARP.play(note(nm), None, 0.5), at + dt, 0.55)
        tamb(m, at, 0.6); tamb(m, at + beat, 0.3); tamb(m, at + 2 * beat, 0.35)
        if b % 8 == 0: fing(m, at, 0.5)
    at = t0 + 2 * beat   # the upbeat
    half = len(MAI) // 2
    a1 = tune(m, REC, MAI, at, beat, 0.6, 1, 0.75, legato=0.9)
    tune(m, FID, MAI[half:], at + length(MAI[:half]) * beat, beat, 0.45, 1, 0.35, legato=0.95, shift=1)
    a2 = tune(m, FID, MAI, a1, beat, 0.6, 1, 0.65, legato=0.95)
    tune(m, REC, MAI, a1, beat, 0.4, 1, 0.3, legato=0.9, shift=2)   # the recorder an octave above, softly
    section(m, HARP, note('F3'), a2, None, 0.6, 1, 0.6); section(m, REC, note('F4'), a2 - 2 * beat, 2.5, 0.5, 1, 0.5)
    return finish(m, fade=2.0, rv=(1.6, 0.22))


def ending():
    """The battle's end: L'homme armé's last cadence, slow, on sackbuts and trumpet over the drone, the nakers' roll."""
    m = np.zeros(int(6.0 * SR)); beat = 0.55
    timp_roll(m, 0.0, 1.0, note('G2'), 0.7)
    cad = [('D5', 1), ('D5', 1), ('D5', 1), ('G4', 4)]
    tune(m, TPT, cad, 1.0, beat, 0.85, 2, 0.6, legato=0.95); tune(m, SACK, transpose(cad, -12), 1.0, beat, 0.85, 2, 0.75, legato=0.95)
    tune(m, SACK, [('Bb3', 1), ('A3', 1), ('F#3', 1), ('D3', 4)], 1.0, beat, 0.8, 2, 0.5, legato=0.95)
    tune(m, BOMB, [('G2', 3), ('G2', 4)], 1.0, beat, 0.7, 2, 0.5)
    timp(m, 1.0 + 3 * beat, note('G2'), 1.0); tabor(m, 1.0 + 3 * beat, 0.9)
    return finish(m, fade=1.2, rv=(2.4, 0.3))


def call():
    """A lucky roll's call (the film's callout "A lucky roll!"): a short heraldic call on two trumpets and a sackbut,
    L'homme armé's leap of a fourth answered by the fifth, over a tabor stroke."""
    m = np.zeros(int(2.6 * SR)); beat = 0.2
    c = [('G4', 1), ('G4', 1), ('C5', 2), ('G4', 1), ('D5', 4)]
    tune(m, TPT, c, 0.05, beat, 0.9, 2, 0.7, legato=0.9); tune(m, SACK, transpose(c, -12), 0.05, beat, 0.8, 1, 0.45, legato=0.9)
    tabor(m, 0.05, 0.8); tabor(m, 0.05 + 5 * beat, 0.9); timp(m, 0.05 + 5 * beat, note('G2'), 0.8, 0.7)
    return finish(m, fade=0.5, rv=(1.6, 0.24))


PIECES = [('lhomme_arme', lhomme_arme), ('dies_irae', dies_irae), ('ce_fut_en_mai', ce_fut_en_mai)]


def write(path, x):
    v = (np.clip(x, -1, 1) * 32767).astype('<i2')
    with wave.open(path, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(v.tobytes())


if __name__ == '__main__':
    keep = '--keep' in sys.argv; args = [a for a in sys.argv[1:] if a != '--keep']
    if len(args) < 2: raise SystemExit(__doc__)
    LIB, out, only = args[0], args[1], args[2:]
    os.makedirs(out, exist_ok=True)
    setup()
    for name, fn in PIECES + [('end', ending), ('call', call)]:
        if only and name not in only: continue
        p = os.path.join(out, ('film_' if name in ('end', 'call') else 'film_intro_') + name + '.wav')
        x = fn(); write(p, x); print('wrote', p, '%.1f s' % (len(x) / SR))
    if keep:
        for p in sorted(USED): print('USED', os.path.relpath(p, LIB))
