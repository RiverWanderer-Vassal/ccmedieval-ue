# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
"""Convert the scenarios of the Commands & Colors: Medieval VASSAL module (2.2.0 and its extensions) into CCM UE
scenario text files.

python3 -I ccm_to_ue.py DEC_DIR OUT_DIR

DEC_DIR holds the decoded saves (<module>__<file>.txt, from decode_vsav.py). Writes <out>/<code>.txt,
<out>/<code>.notes.txt and <out>/catalogue.tsv. Only the standard 13 x 11 board is converted; EPIC-board saves and
empty templates are listed as skipped. Anything the converter cannot encode is written as a '# TODO' line.

Conventions worked out from the module (CCMedieval 2.2.0, sideways HexGrid dx=115.5 dy=133.5 x0=30 y0=-103):
- row r (1 = top) at y = 145 + 115.5 (r-1); odd rows 13 hexes from x = 96, even rows 12 hexes from x = 162.75, 133.5 apart.
- the War Council, victory and special rules are in the save's NOTES text.
- leader names are the leader block's label; 'Inspired Action Top/Bottom' level - 1 = tokens.
"""
import sys, os, re, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import vpieces

COLS, ROWS = 13, 11
Y0, DY, XO, XE, DX = 145.0, 115.5, 96.0, 162.75, 133.5

def centre(c, r): return ((XO if r % 2 else XE) + DX * (c - 1), Y0 + DY * (r - 1))
def nearest(x, y):
    best = None
    for r in range(1, ROWS + 1):
        for c in range(1, (COLS if r % 2 else COLS - 1) + 1):
            hx, hy = centre(c, r); d = math.hypot(hx - x, hy - y)
            if best is None or d < best[0]: best = (d, c, r)
    return best[1], best[2], best[0]

ARMY_WORDS = ['Byzantine', 'Sassanid', 'Saracen', 'Crusader', 'Saxon', 'Viking', 'Lancaster', 'Lancastrian', 'Yorkist']
UNIT = [  # (piece-name suffix, kind, flags) - longest first
    ('Turcopole Light Bow Cavalry', 'TLBC', []), ('Templar Heavy Knight Cavalry', 'THKC', []), ('Hospitaler Heavy Knight Cavalry', 'HHKC', []),
    ('Hospitaller Heavy Knight Cavalry', 'HHKC', []), ('Heavy Templar Knight Infantry', 'TK', []), ('Heavy Hospitaler Knight Infantry', 'HK', []),
    ('Heavy Knight Infantry', 'K', []), ('Heavy Knight Cavalry', 'HKC', []), ('Super Heavy Bow Cavalry', 'SHC', ['bow']),
    ('Super Heavy Cavalry', 'SHC', []), ('Medium Crossbow Infantry', 'MXB', []), ('Medium CrossBow Cavalry', 'MXBC', []),
    ('Medium Crossbow Cavalry', 'MXBC', []), ('Medium Bow Cavalry', 'MC', ['bow']), ('Heavy Bow Cavalry', 'HC', ['bow']),
    ('Light Bow Cavalry', 'LBC', []), ('Light Cavalry', 'LC', []), ('Medium Cavalry', 'MC', []), ('Heavy Cavalry', 'HC', []),
    ('Relic Auxilia Infantry', 'A', ['relic']), ('Relic Heavy Infantry', 'H', ['relic']),
    ('Auxilia Bow Infantry', 'AB', []), ('Auxilia Infantry', 'A', []), ('Warrior Infantry', 'W', []), ('Medium Immortal Infantry', 'M', ['immortal']),
    ('Artillery', 'ART', []), ('Hand Gunners', 'LHG', []), ('Medium Sassanid', 'M', []), ('Medium Infantry', 'M', []), ('Heavy Infantry', 'H', []), ('Light Bows', 'LB', []), ('Elephant', 'EL', []),
]
TERRAIN = {'Hill': 'HILL', 'Forest': 'FOREST', 'Broken Ground': 'BROKEN', 'Marsh': 'MARSH', 'Camp': 'CAMP',
           'River': 'RIVER', 'River Bend': 'RIVER', 'Fordable River': 'FORDABLE_RIVER', 'Fordable River Bend': 'FORDABLE_RIVER',
           'River Bridge': 'BRIDGE', 'River Bend Bridge': 'BRIDGE', 'City Walls': 'CITY_WALL', 'City Walls Corner': 'CITY_WALL',
           'City Gate': 'CITY_GATE', 'City Gate Corner': 'CITY_GATE'}
MARKERS = {'TreacheryA': 'A', 'TreacheryB': 'B', 'TreacheryC': 'C', 'Ambush/Morale': 'AMBUSH', 'Lancastrian Marker': 'LANCASTRIAN',
           'Yorkist Marker': 'YORKIST', 'Royalty Marker': 'ROYAL'}
TILED = {'River', 'River Bend', 'Fordable River', 'Fordable River Bend', 'River Bridge', 'River Bend Bridge',
         'City Walls', 'City Walls Corner', 'City Gate', 'City Gate Corner'}

def notes_of(text):
    for c in text.split('\x1b'):
        if c.startswith('NOTES\t'): return c[6:].replace('\\', '').replace('|', '\n')
    return ''

def parse_notes(n):
    out = {'armies': [], 'banners': None, 'rules': [], 'background': ''}
    lines = [l.strip() for l in n.split('\n')]
    sec = None; cur = None; bg = []
    for l in lines:
        low = l.lower()
        if low.startswith('war council') and len(l) < 20: sec = 'wc'; continue
        if low.startswith('victory') and (len(l) < 30 or re.match(r'^victory\s*:?\s*\d+\s*banners?', low)):
            sec = 'vic'; m = re.search(r'(\d+)\s*(?:victory\s+)?banners?', l, re.I)
            if m: out['banners'] = int(m.group(1))
            continue
        if low.startswith('special rule') and len(l) < 25: sec = 'rules'; continue
        if low.startswith('historical background') and len(l) < 25: sec = 'bg'; continue
        if sec == 'bg' or sec is None:
            if l: bg.append(l)
            continue
        if sec == 'vic':
            m = re.search(r'(\d+)\s*(?:victory\s+)?banners?', l, re.I)
            if m and out['banners'] is None: out['banners'] = int(m.group(1))
            elif l and not m: out['rules'].append(l.lstrip('•·-* ').strip()) if l.startswith(('•', '-', '*')) else None
            continue
        if sec == 'wc':
            m = re.match(r'^(.*?)\s*\(\s*use\s+(\w+)\s+blocks?[^)]*\)', l, re.I) or re.match(r'^(\w+)\s*\((red|white)\)\s*army', l, re.I)
            if m or (re.search(r'\barmy\b', l, re.I) and not l.startswith('•')):
                cur = {'name': (m.group(1) if m else l).strip(), 'colour': (m.group(2).lower() if m else None), 'leaders': [], 'cards': None, 'tokens': None, 'first': False}
                out['armies'].append(cur); continue
            if cur is None or not l: continue
            b = l.lstrip('•·-* ').strip()
            mm = re.match(r'leaders?\s*:\s*(.*)', b, re.I)
            if mm: cur['leaders'] += [x.strip() for x in re.split(r',| and ', mm.group(1)) if x.strip()]; continue
            mm = re.search(r'(\d+)\s*command\s*cards?', b, re.I)
            if mm: cur['cards'] = int(mm.group(1)); continue
            mm = re.search(r'(\d+)\s*inspired', b, re.I)
            if mm: cur['tokens'] = int(mm.group(1)); continue
            if re.search(r'move\s*first', b, re.I): cur['first'] = True; continue
        if sec == 'rules' and l:
            b = l.lstrip('•·-* ').strip()
            if l.startswith(('•', '·', '-', '*')) or not out['rules']: out['rules'].append(b)
            else: out['rules'][-1] += ' ' + b
    out['background'] = ' '.join(bg)
    return out

def army_sheet(name, colour):
    n = (name or '').lower()
    if 'crusader' in n or 'frank' in n and 'crusad' in n: return 'CRUSADER'
    if 'fatimid' in n: return 'FATIMID'
    if 'ayyubid' in n: return 'AYYUBID'
    if 'turk' in n or 'seljuq' in n or 'artuqid' in n: return 'TURK'
    if 'viking' in n or 'dane' in n or 'norse' in n: return 'VIKING'
    if 'saxon' in n or 'wessex' in n or 'english' in n or 'mercian' in n: return 'SAXON'
    if 'byzantine' in n or 'roman' in n: return 'BYZ'
    if 'vandal' in n: return 'BYZ'   # FAQ 2022: Vandals use the Byzantine sheet
    if 'sassanid' in n or 'persian' in n or 'hun' in n: return 'SAS'
    if 'lancastrian' in n or 'yorkist' in n: return 'CRUSADER'   # Wars of the Roses: both sides use the Crusader sheet
    return 'BYZ' if colour == 'purple' else 'SAS'

CORE = {'001': ('Utus River', '447 AD'), '002': ('Catalaunian Fields (Roman Left)', '451 AD'), '003': ('Catalaunian Fields (Roman Right)', '451 AD'),
        '004': ('Thannuris', '528 AD'), '005': ('Melebasa', '528 AD'), '006': ('Dara', '530 AD'), '007': ('Satala', '530 AD'),
        '008': ('Callinicum (Phase 1)', '531 AD'), '009': ('Callinicum (Phase 2)', '531 AD'), '010': ('Decimum (Phase 1)', '533 AD'),
        '011': ('Decimum (Phase 2)', '533 AD'), '012': ('Decimum (Final Phase)', '533 AD'), '013': ('Tricamarum', '533 AD'),
        '014': ('Lazic War (Petra Mountain Passes)', '548 AD'), '015': ('Lazic War (Phasis River)', '549 AD'), '016': ('Lazic War (River Hippis)', '550 AD'),
        '017': ('Lazic War (Onoguris)', '555 AD'), '018': ('Solachon (Main Battle)', '586 AD'), '019': ("Solachon (Kardarigan's Stand)", '586 AD')}
# Wars of the Roses (MarkMcG's extension, commandsandcolors.net): names and dates as the scenario pages title them
WOTR = {'WOTR01': ('First Battle of St Albans', '22 May 1455'), 'WOTR02': ('Battle of Blore Heath', '23 September 1459'),
        'WOTR03': ('Battle of Northampton', '10 July 1460'), 'WOTR04': ('Battle of Wakefield', '30 December 1460'),
        'WOTR05': ("Battle of Mortimer's Cross", '2 February 1461'), 'WOTR06': ('The Second Battle of St Albans', '17 February 1461'),
        'WOTR07': ('The Battle of Towton', '29 March 1461'), 'WOTR08': ('The Battle of Hedgeley Moor', '25 April 1464'),
        'WOTR09': ('Battle of Hexham', '15 May 1464'), 'WOTR10': ('Battle of Edgcote Moor', '24 July 1469'),
        'WOTR11': ('The Battle of Losecoat Field', '12 March 1470'), 'WOTR12': ('The Battle of Barnet', '14 April 1471'),
        'WOTR13': ('The Battle of Tewkesbury', '4 May 1471'), 'WOTR14': ('The Siege of London', '12-15 May 1471'),
        'WOTR15': ('The Battle of Bosworth Field', '22 August 1485'), 'WOTR16': ('The Battle of Stoke Field', '16 June 1487')}
def name_date(code, fname):
    if code in CORE: return CORE[code]
    if code in WOTR: return WOTR[code]
    t = re.sub(r'^(C?\d{3}|[A-Z]{2,4}\d{2})\s*[-–]?\s*', '', fname).strip()
    m = re.match(r'^(.*?)\s*-\s*(\d{1,2}\s+\w+\s+\d{3,4}|\w+\s+\d{3,4}|\d{3,4})\s*(\(.*\))?\s*$', t)
    if m: return ((m.group(1) + (' ' + m.group(3) if m.group(3) else '')).strip(), m.group(2))
    m = re.match(r'^(.*?)\s*\(\s*((?:\w+\s+)*\d{3,4}\s*(?:AD)?)\s*\)\s*$', t)
    if m: return (m.group(1).strip(), m.group(2).strip())
    m = re.match(r'^(.*?)\s+((?:c)?\d{3,4}\s*AD|\d{3,4})$', t)
    if m: return (m.group(1).strip(), m.group(2).strip())
    return (t.replace('_', ' '), '')
def code_of(mod, fname):
    m = re.match(r'^C(\d{3})\b', fname)
    if m: return m.group(1)
    if re.match(r'^\d{3}$', fname): return fname
    m = re.match(r'^([A-Z]{2,4}\d{2})\b', fname)
    if m: return m.group(1)
    m = re.match(r'^WotR(\d{2})\b', fname)
    if m: return 'WOTR' + m.group(1)
    return re.sub(r'[^A-Za-z0-9]+', '_', fname).strip('_')[:40]

COLLECTION = {'CCMedieval-2.2.0': None, 'CCMedieval_Byzantine_Battles_unofficial-2.2.0': 'Community: Byzantine Battles',
              'CCMedieval_Gothic-War_unofficial-2.2.0': 'Community: Gothic War', 'CCMedieval_Norse-Invasions_unofficial-2.2.0': 'Community: Norse Invasions of England',
              'Fan_scenarios-2.2.0': 'Community scenarios', 'Wars_of_the_Roses_unofficial': 'Community: Wars of the Roses', 'CCMedieval_Epic_Map_unofficial-2.2.0': 'Community: EPIC'}

def convert(path):
    base = os.path.basename(path)[:-4]
    mod, fname = base.split('__', 1)
    if 'epic' in fname.lower() or mod.startswith('CCMedieval_Epic'):
        return {'code': code_of(mod, fname), 'file': base, 'collection': COLLECTION.get(mod) or 'Core Game', 'skip': 'EPIC board', 'todo': []}, None
    text = open(path, encoding='utf-8', errors='replace').read()
    pcs = list(vpieces.pieces(text))
    notes = notes_of(text); info = parse_notes(notes)
    code = code_of(mod, fname)
    coll = COLLECTION.get(mod)
    if coll is None: coll = 'Expansion #1: The Crusades' if re.match(r'^C\d{3}', fname) else 'Core Game'
    res = {'code': code, 'file': base, 'collection': coll, 'skip': None, 'todo': []}
    main = [p for p in pcs if p['map'] == 'Main Map' and p['x'] is not None]
    if 'epic' in fname.lower() or mod.startswith('CCMedieval_Epic'): res['skip'] = 'EPIC board'; return res, None
    units = [p for p in main if any(p['name'].startswith(a + ' ') for a in ARMY_WORDS) and not p['name'].endswith((' Banner', ' Side'))]
    if not units: res['skip'] = 'no units (template)'; return res, None
    # sides: the side label at the top of the map names the top army's block set
    top_set = bot_set = None
    for p in main:
        if p['name'] in ('Red Side Tournament', 'White Side Tournament'):
            col = 'red' if p['name'].startswith('Red') else 'white'
            if p['y'] < 700: top_set = col
            else: bot_set = col
        if p['name'] in ('Purple Side', 'Tan Side'):
            (top_set if False else None)
            if p['y'] < 700: top_set = 'purple' if p['name'].startswith('Purple') else 'tan'
            else: bot_set = 'purple' if p['name'].startswith('Purple') else 'tan'
    tokens = {}
    for p in main:
        if p['name'] in ('Inspired Action Top', 'Inspired Action Bottom'):
            for t, st in p['traits']:
                if t.startswith('emb2;') and 'number-white' in t:
                    try: tokens['TOP' if 'Top' in p['name'] else 'BOTTOM'] = max(0, int(st.split(';')[0]) - 1)
                    except ValueError: pass
    banners_track = None
    for p in main:
        if p['name'] == 'Victory Track 1':
            for t, st in p['traits']:
                if t.startswith('emb2;') and 'victr' in t:
                    try: banners_track = int(st.split(';')[0]) + 4
                    except ValueError: pass
    scen_name, dt = name_date(code, fname)
    lines = ['code: ' + code, 'collection: ' + coll, 'name: ' + scen_name] + (['date: ' + dt] if dt else [])
    if not coll.startswith(('Core', 'Expansion')): lines.append('official: no')
    title = re.sub(r'^(C?\d{3}|[A-Z]{2,4}\d{2})\s*[-–]?\s*', '', fname).strip()
    if re.match(r'^\d{3}$', fname): title = None
    # name/date from the module chooser are not in the save; the notes' first line or the rule book index give them
    armies = info['armies']
    # match armies to top/bottom by block colour, else by order (top first)
    side_of = {}
    for a in armies:
        if a['colour'] in ('purple', 'tan', 'red', 'white'):
            col = a['colour'] if a['colour'] in ('red', 'white') and top_set in ('red', 'white') else 'purple' if a['colour'] in ('purple', 'red', 'white') else 'tan'
            if col == top_set: side_of['TOP'] = a
            elif col == bot_set: side_of['BOTTOM'] = a
    for a in armies:
        if a in side_of.values(): continue
        for s in ('TOP', 'BOTTOM'):
            if s not in side_of: side_of[s] = a; break
    # positions
    occupied = {}
    unit_lines, leader_lines, terr, tiles, labels, owners_needed, warnings = [], [], {}, [], [], [], []
    leaders_seen = []
    def hexof(p):
        c, r, d = nearest(p['x'], p['y'])
        return (c, r) if d <= 45 else None
    sides_by_set = {'purple': None, 'tan': None, 'red': None, 'white': None}
    if top_set: sides_by_set[top_set] = 'TOP'
    if bot_set: sides_by_set[bot_set] = 'BOTTOM'
    def side_of_piece(p):
        img = p['img']; nm = p['name']
        # Norse invasions extension: the Saxons are tan and the Vikings purple (VIK01-04, 08-14 had them the wrong way round)
        col = 'purple' if nm.startswith(('Byzantine', 'Crusader', 'Viking')) else 'red' if nm.startswith('Lancaster') else 'white' if nm.startswith('Yorkist') else 'tan'
        s = sides_by_set.get(col)
        if s is None: s = 'BOTTOM' if col == 'purple' else 'TOP'
        return s
    reserves = []
    for p in main:
        nm = p['name']
        if nm in TERRAIN:
            h = hexof(p)
            if not h: continue
            terr[h] = TERRAIN[nm]
            if nm in TILED:
                k = 0
                for t, st in p['traits']:
                    if t.startswith('rotate;'):
                        try: k = int(st.split(';')[0]) if st else 0
                        except ValueError: k = 0
                tiles.append((h, p['img'][:-4], k))
            if TERRAIN[nm] in ('CAMP', 'CITY_GATE'): owners_needed.append(h)
            continue
        if nm == 'Label':
            h = hexof(p)
            txt = ''
            for t, st in p['traits']:
                if t.startswith('label;') and st: txt = st
            if h and txt: labels.append((h, txt))
            continue
        if nm in MARKERS:   # Wars of the Roses unit markers: treachery groups, ambush/morale, the Lancastrian (Scots) marker, royalty
            h = hexof(p)
            if h: res.setdefault('marks', []).append((h, MARKERS[nm]))
            continue
        if nm == 'Relic':
            h = hexof(p)
            if h: res.setdefault('relics', []).append(h)
            continue
    for p in main:
        nm = p['name']
        if not any(nm.startswith(a + ' ') for a in ARMY_WORDS) or nm.endswith((' Banner', ' Side')): continue
        side = side_of_piece(p)
        h = hexof(p)
        rest = nm.split(' ', 1)[1]
        if rest.lower().startswith(('leader', 'king')):
            name = ''
            for t, st in p['traits']:
                if t.startswith('label;') and st and not st.startswith('$'): name = st
            if not h:
                if 0 < p['x'] < 1800 and 0 < p['y'] < 1600:
                    reserves.append(('leader', side, name or 'Leader', p['img']))
                    leader_lines.append('leader: %s %s off reserve=%s art=%s' % (side, (name or '-').replace(' ', '_'), side, p['img'][:-4]))
                continue
            leader_lines.append('leader: %s %s %d,%d art=%s' % (side, (name or '-').replace(' ', '_'), h[0], h[1], p['img'][:-4]))
            leaders_seen.append(name)
            continue
        kind = None; flags = []
        for suf, k, fl in UNIT:
            if rest == suf: kind = k; flags = fl; break
        if not kind:
            warnings.append('unknown piece ' + nm); continue
        if not h:
            if 0 < p['x'] < 1800 and 0 < p['y'] < 1600:
                reserves.append(('unit', side, kind, p['img']))
                unit_lines.append('unit: %s %s off reserve=%s art=%s%s' % (side, kind, side, p['img'][:-4], ' bow' if 'bow' in flags else ''))
            continue
        if h in occupied: warnings.append('two units at %d,%d' % h)
        occupied[h] = side
        extra = ''
        if 'bow' in flags: extra += ' bow'
        if 'relic' in flags: extra += ' relic'
        if 'immortal' in flags: extra += ' blocks=5 special=Immortals'
        unit_lines.append('unit: %s %s %d,%d art=%s%s' % (side, kind, h[0], h[1], p['img'][:-4], extra))
    for h, mk in res.get('marks', []):
        for i, l in enumerate(unit_lines):
            if (' %d,%d ' % h) in l: unit_lines[i] = l + ' mark=' + mk
        for i, l in enumerate(leader_lines):
            if (' %d,%d ' % h) in l and mk == 'ROYAL': leader_lines[i] = l + ' royal'
    for h in res.get('relics', []):
        for i, l in enumerate(unit_lines):
            if (' %d,%d ' % h) in l and ' relic' not in l: unit_lines[i] = l + ' relic'
    # header
    head = []
    for s in ('TOP', 'BOTTOM'):
        a = side_of.get(s)
        if not a:
            head.append('side: %s %s cards=5 tokens=%d sheet=%s' % (s, 'Purple' if (top_set if s == 'TOP' else bot_set) == 'purple' else 'Tan', tokens.get(s, 0), 'BYZ'))
            res['todo'].append('no War Council for the %s army in the notes' % s.lower()); continue
        nm = re.sub(r'\s+army$', '', a['name'], flags=re.I).strip() or s
        sheet = army_sheet(a['name'], top_set if s == 'TOP' else bot_set)
        cards = a['cards'] or 5
        if not a['cards']: res['todo'].append('cards for %s not found in the notes' % nm)
        tk = a['tokens'] if a['tokens'] is not None else tokens.get(s, 0)
        colour = (top_set if s == 'TOP' else bot_set) or ''
        com = (a['leaders'][0] if a['leaders'] else '').replace(' ', '_')
        head.append('side: %s %s cards=%d tokens=%d%s%s colour=%s sheet=%s' % (s, nm.replace(' ', '_'), cards, tk, ' first' if a['first'] else '',
                    (' commander=' + com) if com else '', colour, sheet))
    banners = info['banners'] or banners_track
    if not info['banners']: res['todo'].append('victory banners not in the notes (track says %s)' % banners_track)
    lines += ['board: 13 11'] + head + ['banners: %d' % (banners or 6)]
    byt = {}
    for h, t in terr.items(): byt.setdefault(t, []).append(h)
    for t, hs in byt.items(): lines.append('terrain: %s %s' % (t, ' '.join('%d,%d' % h for h in sorted(hs, key=lambda x: (x[1], x[0])))))
    for h, img, k in tiles: lines.append('tile: %d,%d %s %d' % (h[0], h[1], img, k))
    # owners of camps and gates: the side whose half of the battlefield they are in, else the nearest units' side
    for h in owners_needed:
        gate = terr.get(h) == 'CITY_GATE'
        if not gate and h[1] <= 5: o = 'TOP'
        elif not gate and h[1] >= 7: o = 'BOTTOM'
        else:   # a gate belongs to the city's side: the nearest units
            best = None
            for uh, s in occupied.items():
                d = abs(uh[0] - h[0]) + abs(uh[1] - h[1])
                if best is None or d < best[0]: best = (d, s)
            o = best[1] if best else 'BOTTOM'
        lines.append('owner: %s %d,%d' % (o, h[0], h[1]))
    for h, txt in labels: lines.append('label: %d,%d %s' % (h[0], h[1], txt))
    lines += unit_lines + leader_lines
    # special rules: encode what is recognised
    opts = set()
    if 'Wars of the Roses' in coll:   # DrOrpheus's notes: Expansion #1 rules, both sides on the Crusader sheet, the era's own rules
        opts.update(['CRUSADES', 'WOTR', 'INTERPENETRATE:TOP', 'INTERPENETRATE:BOTTOM'])
    if coll.startswith('Expansion #1') or any((side_of.get(s) or {}).get('name', '').lower().find('crusader') >= 0 for s in side_of):
        opts.add('CRUSADES')
        for s in ('TOP', 'BOTTOM'):
            sh = head[0 if s == 'TOP' else 1]
            if 'sheet=CRUSADER' in sh: opts.add('INTERPENETRATE:' + s)
            if 'sheet=TURK' in sh or 'sheet=AYYUBID' in sh or 'sheet=FATIMID' in sh:
                opts.add('INTERPENETRATE:' + s); opts.add('INTERPENETRATE_ROLL:' + s)
                if 'sheet=FATIMID' not in sh: opts.add('FEIGN:' + s)
    for i, r in enumerate(info['rules']):
        lines.append('rule: ' + r)
        enc = encode_rule(r, side_of, opts, terr, lines)
        if not enc: res['todo'].append('rule %d: %s' % (i + 1, r))
    if reserves: res['todo'].append('pieces beside the battlefield (reserves?): ' + ', '.join('%s %s' % (x[1], x[2]) for x in reserves))
    for w in warnings: res['todo'].append(w)
    for sd in ('TOP', 'BOTTOM'):
        if not any((' %s ' % sd) in l for l in unit_lines): res['todo'].append('no %s units in the saved setup (the save holds only one army)' % sd)
    if any(' EL ' in l for l in unit_lines): res['todo'].append('elephants: no rules in the GMT books')
    if any(' MXBC ' in l for l in unit_lines): res['todo'].append('Medium Crossbow Cavalry: fire range and rules to confirm')
    if opts: lines.append('option: ' + ' '.join(sorted(opts)))
    # hand-made encodings: tools/scen/manual/<code>.txt adds lines and says which TODOs they resolve
    man = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'manual', code + '.txt')
    if os.path.exists(man):
        for ml in open(man, encoding='utf-8'):
            ml = ml.rstrip('\n')
            if not ml.strip() or ml.startswith('#'): continue
            if ml.startswith('resolves:'):
                for w in ml.split()[1:]:
                    if w == 'cards': res['todo'] = [t for t in res['todo'] if not t.startswith('cards for')]
                    elif w == 'reserves': res['todo'] = [t for t in res['todo'] if not t.startswith('pieces beside')]
                    elif w == 'all': res['todo'] = []
                    else: res['todo'] = [t for t in res['todo'] if not t.startswith('rule %s:' % w)]
                continue
            if ml.startswith('todo:'):   # a gap still open after the hand encoding (keeps the battle off the ready list)
                res['todo'].append(ml[5:].strip()); continue
            if ml.startswith('drop:'):   # remove generated lines starting with this text
                pre = ml[5:].strip(); lines[:] = [l for l in lines if not l.startswith(pre)]; continue
            lines.append(ml)
    for t in res['todo']: lines.append('# TODO ' + t)
    res['armies'] = [side_of.get('TOP', {}).get('name', ''), side_of.get('BOTTOM', {}).get('name', '')]
    res['banners'] = banners
    res['units'] = (sum(1 for l in unit_lines if ' TOP ' in l), sum(1 for l in unit_lines if ' BOTTOM ' in l))
    res['title'] = scen_name; res['date'] = dt
    return res, (lines, notes, info)

SIDE_WORDS = lambda a: [w.lower() for w in re.findall(r'[A-Za-z]+', a.get('name', '')) if w.lower() not in ('army', 'the')]
NUM = {'one': 1, 'two': 2, 'three': 3, 'four': 4, 'five': 5, 'six': 6, 'seven': 7, 'eight': 8, 'nine': 9, 'ten': 10}
def side_named(text, side_of):
    for s, a in side_of.items():
        if a and any(re.search(r'\b' + re.escape(w) + r'\b', text) for w in SIDE_WORDS(a)): return s
    return None
def hill_groups(terr):
    hills = {h for h, t in terr.items() if t == 'HILL'}; seen = set(); groups = []
    def nb(h):
        c, r = h; x = 2 * c - 1 if r % 2 else 2 * c
        for dx, dy in ((-2, 0), (2, 0), (-1, -1), (1, -1), (-1, 1), (1, 1)):
            nx, nr = x + dx, r + dy
            yield ((nx + 1) // 2 if nr % 2 else nx // 2, nr)
    for h in hills:
        if h in seen: continue
        g = []; q = [h]; seen.add(h)
        while q:
            x = q.pop(); g.append(x)
            for n in nb(x):
                if n in hills and n not in seen: seen.add(n); q.append(n)
        groups.append(sorted(g, key=lambda z: (z[1], z[0])))
    return groups
def encode_rule(r, side_of, opts, terr=None, lines=None):
    low = r.lower()
    if low.strip(' .') == 'none': return True
    if re.search(r'impassable except at (the )?(fords?|bridges?)', low): return True
    if re.search(r'\b(river|stream)s? (is|are) fordable\.?$', low) or re.search(r'entire [\w\s]*river is fordable', low):
        opts.add('FORDABLE_RIVERS'); return True
    m = re.search(r'the (\w+) player gains 1 victory banner for each gate that is stormed and opened', low)
    if m:
        s = side_named(m.group(1), side_of)
        if s: opts.add('GATE_BANNERS:' + s); return True
    m = re.search(r'if an? (\w+(?: \w+)?) unit occupies an? (\w+(?: \w+)?) camp hex at the start of the', low)
    if m and 'victory banner' in low and 'remove' in low and 'all four' not in low:
        s = side_named(m.group(1), side_of)
        if s: opts.add('CAMP_RAID:' + s); return True
    m = re.search(r'group of (\w+) hill hexes.*?worth (\w+) victory banners?', low)
    if m and terr is not None:
        n = NUM.get(m.group(1), int(m.group(1)) if m.group(1).isdigit() else 0); b = NUM.get(m.group(2), int(m.group(2)) if m.group(2).isdigit() else 1)
        gs = [g for g in hill_groups(terr) if len(g) == n]
        if len(gs) == 1:
            lines.append('hold: %d %s' % (b, ' '.join('%d,%d' % h for h in gs[0]))); return True
    if 'fatimid army may not feign retreat' in low and 'being turkish' not in low: return True
    # bows: the module's pieces already carry them (Bow Cavalry pieces)
    if re.search(r'(are|is) (not )?armed with bows', low) or 'bow marker' in low or 'bow and non-bow' in low: return True
    if re.search(r'^the [\w\s]+ (river|stream)s? (is|are) impassable\.?$', low) or low in ('the river is impassable.', 'rivers are impassable.'): return True
    m = re.search(r'retreat\s*(?:&|and)\s*panic rules? (?:is|are) (?:in )?effect for (?:all )?(?:the )?(.*?)(?: army| units|\.|$)', low)
    if m:
        s = side_named(m.group(1), side_of)
        if s: opts.add(('PANIC_FOOT:' if 'infantry' in m.group(1) else 'PANIC:') + s); return True
    if re.search(r'the relic rule is in effect for the crusader player\.?$', low): return True
    return False

def main():
    dec, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    cat = []
    for f in sorted(os.listdir(dec)):
        if not f.endswith('.txt'): continue
        res, conv = convert(os.path.join(dec, f))
        if conv:
            lines, notes, info = conv
            code = res['code']
            open(os.path.join(out, code + '.txt'), 'w').write('\n'.join(lines) + '\n')
            open(os.path.join(out, code + '.notes.txt'), 'w').write(notes.strip() + '\n')
        cat.append(res)
    with open(os.path.join(out, 'catalogue.raw.json'), 'w') as fh: json.dump(cat, fh, indent=1, ensure_ascii=False)
    with open(os.path.join(out, 'catalogue.tsv'), 'w') as fh:
        fh.write('code\tcollection\tname\tdate\ttop\tbottom\tbanners\tunits_top\tunits_bottom\ttodo\tskipped\twarnings\n')
        seen = set()
        for c in cat:
            if c['code'] in seen: continue
            seen.add(c['code'])
            if c['skip']: fh.write('%s\t%s\t\t\t\t\t\t\t\t\t%s\t\n' % (c['code'], c['collection'], c['skip'])); continue
            a = c.get('armies', ['', '']); u = c.get('units', (0, 0))
            fh.write('\t'.join([c['code'], c['collection'], c.get('title') or '', c.get('date') or '', re.sub(r'\s+army$', '', a[0], flags=re.I), re.sub(r'\s+army$', '', a[1], flags=re.I),
                     str(c.get('banners') or ''), str(u[0]), str(u[1]), str(len(c['todo'])), '', '']) + '\n')
    done = [c for c in cat if not c['skip']]
    print('converted', len(done), 'skipped', len(cat) - len(done), 'ready', sum(1 for c in done if not c['todo']))
    for c in cat:
        print(c['code'], '|', c['collection'], '|', c['skip'] or '', '|', len(c['todo']), '|', '; '.join(c['todo'])[:300])

if __name__ == '__main__':
    main()
