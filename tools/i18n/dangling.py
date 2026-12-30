#!/usr/bin/env python3
"""Build check: no text may end in a space unless something is meant to follow it on screen.
A text that ends "later in " was cut off where core joined in a word (0.0.119); this stops the next one.
Keys meant to end in a space are listed in MEANT. Exit 1 on any other."""
import glob, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import i18nlib as L

MEANT = {'list.sep', 'ui.browser.versus', 'ui.rulesNote.prefix',
         'ui.askNb.context', 'ui.askNb.contextNone', 'ui.askNb.contextOver'}

bad = []
for p in sorted(glob.glob(os.path.join(L.ROOT, 'engine', 'src', 'ccmue', 'i18n', 'ccmue_*.properties'))):
    for k, v in L.props(p).items():
        if k in MEANT or v == v.rstrip(' '): continue
        bad.append('%s: %s ends in a space: ...%s' % (os.path.basename(p), k, v[-40:]))
for b in bad: print(b)
if bad:
    print('texts: %d end in a space (cut off?). Fix them, or add the key to MEANT in tools/i18n/dangling.py if a word is meant to follow.' % len(bad))
    sys.exit(1)
print('texts: none end in a dangling space')
