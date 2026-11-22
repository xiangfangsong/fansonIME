"""Build the pinned BSD-3-Clause Hanja dictionary offline; no native library."""
import gzip
import hashlib
import json
import shutil
import sqlite3
from pathlib import Path
from hanja_aliases import HanjaAliases, inverse_relations, MAX_ALIASES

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
source_lines = []
for name in ['STCharacters.txt', 'STPhrases.txt']:
    payload = (ROOT / 'third_party' / name).read_bytes()
    assert hashlib.sha256(payload).hexdigest() == lock['sources'][name]['sha256'], name
    source_lines.append(payload.decode('utf-8-sig').splitlines())
builder = HanjaAliases(inverse_relations(*source_lines))
aliases = {}
overflow = []
for text in sorted({text for _, text in rows}):
    variants = builder.variants(text)
    if variants is None:
        overflow.append(text)
    else:
        aliases[text] = variants
reverse_rows = [(alias, text, reading, rank) for (reading, text), (rank, _) in sorted(rows.items()) for alias in aliases.get(text, [])]
path = ASSETS / 'hanja.db'
temporary = path.with_suffix('.tmp')
if temporary.exists():
    temporary.unlink()
with sqlite3.connect(temporary) as db:
    db.executescript('''PRAGMA user_version=2;
        CREATE TABLE entries(reading TEXT NOT NULL,text TEXT NOT NULL,rank INTEGER NOT NULL,comment TEXT NOT NULL,PRIMARY KEY(reading,text));
        CREATE INDEX entries_rank ON entries(reading,rank,text);
        CREATE INDEX entries_reverse ON entries(text,rank,reading);
        CREATE TABLE reverse_aliases(alias TEXT NOT NULL,text TEXT NOT NULL,reading TEXT NOT NULL,rank INTEGER NOT NULL,PRIMARY KEY(alias,text,reading));
        CREATE INDEX reverse_aliases_rank ON reverse_aliases(alias,rank,reading,text);''')
    db.executemany('INSERT INTO entries VALUES(?,?,?,?)', [(key, text, rank, comment) for (key, text), (rank, comment) in sorted(rows.items())])
    db.executemany('INSERT INTO reverse_aliases VALUES(?,?,?,?)', reverse_rows)
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
db.close()
temporary.replace(path)
info_path = ASSETS / 'data_info.json'
info = json.loads(info_path.read_text(encoding='utf-8'))
info['hanja'] = {'entries': len(rows), 'readings': len({key for key, _ in rows}), 'max_syllables': 16,
                 'schema': 2, 'reverse_alias_entries': len(reverse_rows), 'reverse_alias_limit': MAX_ALIASES,
                 'reverse_alias_overflow_words': len(overflow)}
info['assets']['hanja.db'] = hashlib.sha256(path.read_bytes()).hexdigest()
info['revisions']['libhangul/libhangul'] = lock['revisions']['libhangul/libhangul']
info_path.write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
shutil.copyfile(ROOT / 'third_party/hanja/LIBHANGUL-HANJA-LICENSE.txt', ASSETS / 'licenses/LIBHANGUL-HANJA-LICENSE.txt')
shutil.copyfile(ROOT / 'third_party/hanja/NOTICE.txt', ASSETS / 'licenses/HANJA-NOTICE.txt')
(ROOT / 'third_party/hanja/reverse-coverage.json').write_text(json.dumps({
    'alias_entries': len(reverse_rows), 'alias_texts': len({row[0] for row in reverse_rows}),
    'limit_per_source_word': MAX_ALIASES, 'overflow_words': overflow,
    'sources': {name: lock['sources'][name]['sha256'] for name in ['STCharacters.txt', 'STPhrases.txt']}
}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')
print(json.dumps(info['hanja']))
