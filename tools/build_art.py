# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
"""Build the module's art folder from the CCMedieval 2.2.0 module and its extensions (GMT's art and the module
authors' work, used under GMT's VASSAL permission).

python3 -I tools/build_art.py <unpacked vmod dir> [<unpacked extension dir> ...] <out dir (art/)>

Every image is copied as it is (no resizing or re-encoding). The module's MP3 sounds are decoded to WAV (Java Sound
plays no MP3); the audio is unchanged. art/ is git-ignored: GMT's art is never stored in git.
"""
import os, re, shutil, subprocess, sys

srcs, out = sys.argv[1:-1], sys.argv[-1]
here = os.path.dirname(os.path.abspath(__file__))
scen = os.path.join(here, '..', 'engine', 'src', 'ccmue', 'scenarios')
os.makedirs(out, exist_ok=True)
images = [os.path.join(s, 'images') for s in srcs]

def find(f):
    for d in images:
        p = os.path.join(d, f)
        if os.path.exists(p): return p
    return None

# Every image of the module and its extensions, as it is (Mark, 18 Nov 2026: nothing of the VASSAL modules' art is left
# out unless better art replaces it): units, leaders, board, tiles, cards, Inspired Action cards and tokens, the battle
# markers, strength numbers, victory track and the rest. The first source wins a name both have.
want = set()
for d in images:
    if os.path.isdir(d):
        for f in os.listdir(d):
            if f.lower().endswith(('.png', '.jpg', '.jpeg', '.gif')): want.add(f)
for f in os.listdir(scen):
    if not f.endswith('.txt') or f.endswith('.notes.txt'): continue
    for line in open(os.path.join(scen, f), encoding='utf-8'):
        if line.startswith(('unit:', 'leader:')):
            for a in re.findall(r'\bart=(\S+)', line): want.add(a + '.png')
        m = re.match(r'tile:\s+\S+\s+(\S+)', line)
        if m: want.add(m.group(1) + '.png')
missing = []
for f in sorted(want):
    p = find(f)
    if p: shutil.copy2(p, os.path.join(out, f))
    else: missing.append(f)
snd = os.path.join(srcs[0], 'sounds')
for f in ('flip', 'roll_dice', 'shuffle', 'move_foot', 'End_of_turn_bell'):
    src = os.path.join(snd, f + '.mp3')
    if os.path.exists(src):
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', src, os.path.join(out, f + '.wav')], check=True)
print('%d files in %s' % (len(os.listdir(out)), out))
if missing: print('missing:', missing)
