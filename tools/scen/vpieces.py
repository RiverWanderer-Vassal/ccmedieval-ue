# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
"""Decode VASSAL 3.x saved-game commands into pieces: traits (type,state) outermost first.
python3 -I vpieces.py decoded.txt > pieces.jsonl"""
import sys, json

def split(s, d):
    if d not in s: return [s[1:-1] if len(s) > 1 and s[0] == "'" and s[-1] == "'" else s]
    out = []; cur = []; i = 0; n = len(s)
    while i < n:
        ch = s[i]
        if ch == '\\' and i + 1 < n and s[i + 1] == d:
            cur.append(d); i += 2; continue
        if ch == d:
            out.append(''.join(cur)); cur = []; i += 1; continue
        cur.append(ch); i += 1
    out.append(''.join(cur))
    return [t[1:-1] if len(t) > 1 and t[0] == "'" and t[-1] == "'" else t for t in out]

def chain(s):
    """type or state of a decorated piece -> list of trait strings, outermost first"""
    out = []
    while True:
        p = split(s, '\t')
        if len(p) == 1: out.append(p[0]); return out
        out.append(p[0]); s = '\t'.join(p[1:]) if len(p) > 2 else p[1]
        # the inner part is one token: rejoin is only needed if inner held unescaped tabs (should not happen)

def pieces(text):
    for c in text.split('\x1b'):
        if not c.startswith('+/'): continue
        f = split(c, '/')
        if len(f) < 4: continue
        pid, typ, st = f[1], f[2], '/'.join(f[3:]) if len(f) > 4 else f[3]
        ts, ss = chain(typ), chain(st)
        basic = ts[-1]; bst = ss[-1] if ss else ''
        bp = split(basic, ';'); bs = split(bst, ';')
        name = bp[4] if len(bp) > 4 else ''; img = bp[3] if len(bp) > 3 else ''
        mp = bs[0] if bs else ''; x = int(bs[1]) if len(bs) > 2 and bs[1].lstrip('-').isdigit() else None
        y = int(bs[2]) if len(bs) > 2 and bs[2].lstrip('-').isdigit() else None
        yield {'id': pid, 'name': name, 'img': img, 'map': mp, 'x': x, 'y': y,
               'traits': list(zip(ts[:-1], ss[:-1] + [''] * (len(ts) - len(ss))))}

if __name__ == '__main__':
    for p in pieces(open(sys.argv[1]).read()):
        print(json.dumps(p, ensure_ascii=False))
