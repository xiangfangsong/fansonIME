"""Generate a lazy, read-only reverse index from the verified bundled Wubi rows."""
import hashlib
import json
import sqlite3
from collections import defaultdict
from pathlib import Path
from wubi_builder import character_codes

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'


def build(info):
    source = ASSETS / 'chinese.db'
    if hashlib.sha256(source.read_bytes()).hexdigest() != info['assets']['chinese.db']:
        raise ValueError('Chinese dictionary checksum mismatch')
    with sqlite3.connect(f'file:{source.as_posix()}?mode=ro', uri=True) as db:
        rows = db.execute("SELECT code,text,weight,stem FROM entries").fetchall()
    config = json.loads((ROOT / 'tools/wubi_sources.json').read_text(encoding='utf-8'))
    stems, _ = character_codes(rows, config['character_codes'])
    codes = defaultdict(set)
    for code, text, _, _ in rows:
        codes[text].add(code)
    path = ASSETS / 'wubi_reverse.db'
    temp = path.with_suffix('.tmp')
    temp.unlink(missing_ok=True)
    db = sqlite3.connect(temp)
    try:
        db.execute("CREATE TABLE reverse(text TEXT PRIMARY KEY,codes TEXT NOT NULL,stem TEXT) WITHOUT ROWID")
        db.executemany("INSERT INTO reverse VALUES(?,?,?)", (
            (text, ' '.join(sorted(codes[text], key=lambda c: (len(c), c))), stems.get(text))
            for text in sorted(codes)))
        db.commit()
        db.execute("VACUUM")
    finally:
        db.close()
    temp.replace(path)
    info['assets'][path.name] = hashlib.sha256(path.read_bytes()).hexdigest()


if __name__ == '__main__':
    metadata = ASSETS / 'data_info.json'
    info = json.loads(metadata.read_text(encoding='utf-8'))
    build(info)
    metadata.write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')
