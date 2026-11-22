"""Build the pinned BSD-3-Clause Hanja dictionary offline; no native library."""
import gzip
import hashlib
import json
import shutil
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
lock = json.loads((ROOT / 'resources.lock.json').read_text(encoding='utf-8'))
record = lock['sources']['hanja/hanja.txt.gz']
raw = (ROOT / 'third_party/hanja/hanja.txt.gz').read_bytes()
assert hashlib.sha256(raw).hexdigest() == record['sha256']
raw = gzip.decompress(raw)
assert hashlib.sha256(raw).hexdigest() == record['original_sha256']
rows = {}
for rank, line in enumerate(raw.decode('utf-8-sig').splitlines()):
    if line.startswith('#'):
        continue
    fields = line.split(':', 2)
    if len(fields) != 3:
        continue
    key, text, comment = fields
    # Explicit scope: modern syllables, bounded targets, actual Hanja outputs.
    # Mixed Hangul/Hanja expressions and jamo symbol conversions are excluded.
    if not 1 <= len(key) <= 16 or not all('\uac00' <= c <= '\ud7a3' for c in key):
        continue
    if not text or not all('\u3400' <= c <= '\u9fff' or '\uf900' <= c <= '\ufaff' or 0x20000 <= ord(c) <= 0x323af for c in text):
        continue
    rows.setdefault((key, text), (rank, comment))
path = ASSETS / 'hanja.db'
temporary = path.with_suffix('.tmp')
if temporary.exists():
    temporary.unlink()
with sqlite3.connect(temporary) as db:
    db.executescript('''PRAGMA user_version=1;
        CREATE TABLE entries(reading TEXT NOT NULL,text TEXT NOT NULL,rank INTEGER NOT NULL,comment TEXT NOT NULL,PRIMARY KEY(reading,text));
        CREATE INDEX entries_rank ON entries(reading,rank,text);''')
    db.executemany('INSERT INTO entries VALUES(?,?,?,?)', [(key, text, rank, comment) for (key, text), (rank, comment) in sorted(rows.items())])
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
db.close()
temporary.replace(path)
info_path = ASSETS / 'data_info.json'
info = json.loads(info_path.read_text(encoding='utf-8'))
info['hanja'] = {'entries': len(rows), 'readings': len({key for key, _ in rows}), 'max_syllables': 16}
info['assets']['hanja.db'] = hashlib.sha256(path.read_bytes()).hexdigest()
info['revisions']['libhangul/libhangul'] = lock['revisions']['libhangul/libhangul']
info_path.write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
shutil.copyfile(ROOT / 'third_party/hanja/LIBHANGUL-HANJA-LICENSE.txt', ASSETS / 'licenses/LIBHANGUL-HANJA-LICENSE.txt')
shutil.copyfile(ROOT / 'third_party/hanja/NOTICE.txt', ASSETS / 'licenses/HANJA-NOTICE.txt')
print(json.dumps(info['hanja']))
