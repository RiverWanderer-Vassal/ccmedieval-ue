# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
"""Decode a VASSAL .vsav (zip with an obfuscated 'savedGame') to plain text: python3 decode_vsav.py in.vsav out.txt"""
import sys, zipfile, lzma
z = zipfile.ZipFile(sys.argv[1]); data = z.read('savedGame')
if data.startswith(b'\xfd7zXZ'): data = lzma.decompress(data)   # Vassal 3.8 saves are xz-compressed
raw = data.decode('latin-1')
if raw.startswith('!VCSK'):
    key = int(raw[5:7], 16); body = raw[7:]
    out = bytes(int(body[i:i + 2], 16) ^ key for i in range(0, len(body) - 1, 2)).decode('utf-8', 'replace')
else:   # 3.8 xz saves hold the commands as plain text
    assert raw.startswith('begin_save'), raw[:10]
    out = data.decode('utf-8', 'replace')
open(sys.argv[2], 'w').write(out)
print(len(out))
