"""Shared word IDs, Wubi and phonetic indexes. No runtime transliteration."""
import hashlib
import sqlite3
import unicodedata
from collections import Counter
from functools import lru_cache
from wubi_builder import character_codes, phrase_code

INITIAL = dict(zip('b p m f d t n l g k h j q x zh ch sh r z c s'.split(), 'ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙ'))
FINAL = dict(zip('a o e ai ei ao ou an en ang eng er i u v'.split(), 'ㄚㄛㄜㄞㄟㄠㄡㄢㄣㄤㄥㄦㄧㄨㄩ'))
FINAL.update(dict(ia='ㄧㄚ', io='ㄧㄛ', ie='ㄧㄝ', iao='ㄧㄠ', iu='ㄧㄡ', ian='ㄧㄢ',
                  **{'in': 'ㄧㄣ'}, iang='ㄧㄤ', ing='ㄧㄥ', iong='ㄩㄥ', ua='ㄨㄚ', uo='ㄨㄛ',
                  uai='ㄨㄞ', ui='ㄨㄟ', uan='ㄨㄢ', un='ㄨㄣ', uang='ㄨㄤ', ong='ㄨㄥ',
                  ve='ㄩㄝ', van='ㄩㄢ', vn='ㄩㄣ'))
ZERO = dict(yi='i', ya='ia', yo='io', ye='ie', yao='iao', you='iu', yan='ian', yin='in',
            yang='iang', ying='ing', yong='iong', yu='v', yue='ve', yuan='van', yun='vn',
            wu='u', wa='ua', wo='uo', wai='uai', wei='ui', wan='uan', wen='un', wang='uang', weng='ong')


@lru_cache(None)
def syllable(raw):
    decomposed = unicodedata.normalize('NFD', raw.lower())
    tone = next((str(i) for i, mark in enumerate('\u0304\u0301\u030c\u0300', 1) if mark in decomposed), '5')
    plain = ''.join(c for c in decomposed.replace('u\u0308', 'v') if 'a' <= c <= 'z')
    initial = next((p for p in (plain[:2], plain[:1]) if p in INITIAL), '')
    final = ZERO.get(plain, plain[len(initial):])
    if initial in ('zh','ch','sh','r','z','c','s') and final == 'i':
        return INITIAL[initial], tone
    if initial in ('j','q','x') and final.startswith('u') or initial in ('n','l') and final == 'ue':
        final = 'v' + final[1:]
    if 'ê' in raw:
        return 'ㄝ', tone
    if final not in FINAL:
        return '', tone
    return INITIAL.get(initial, '') + FINAL[final], tone


def encode(reading):
    parts = [syllable(p) for p in reading.split()]
    if not parts or not all(k for k, _ in parts):
        return None
    return ''.join(k for k, _ in parts), ''.join('0' * (len(k)-1) + tone for k, tone in parts)


def merge_words(root, wubi, entries, tones, readings, normalize):
    regional = (root / 'tools/chinese_regional.txt').read_bytes()
    region = set()
    def add(word, reading, origin):
        parts = reading.split()
        if len(word) != len(parts) or not encode(reading):
            return False
        syllables = ' '.join(map(normalize, parts))
        k = (syllables.replace(' ', ''), word, syllables)
        entries.setdefault(k, (1, origin))
        tones[k].setdefault(reading, 1)
        return True
    for line in regional.decode().splitlines():
        if not line or line.startswith('#'):
            continue
        word, reading = line.split(' ', 1)
        assert add(word, reading, 'regional'), line
        region.add(word)
    old = {word for _, word, _, _ in wubi}
    known = {k[1] for k in entries}
    chars = {}
    for key, values in tones.items():
        if len(key[1]) == 1:
            chars.setdefault(key[1], set()).update(values)
    unique = {c: next(iter(v)) for c,v in chars.items() if len(v) == 1}
    for line in (root / 'third_party/pronunciation/pinyin-data/pinyin.txt').read_text(encoding='utf8').splitlines():
        if line.startswith('U+'):
            point, values = line.split('#', 1)[0].split(':', 1)
            word = chr(int(point[2:], 16))
            if word in old and word not in known:
                for reading in values.strip().split(','):
                    add(word, reading, 'character')
    for word in sorted(old - known):
        if not 2 <= len(word) <= 8:
            continue
        if word in readings:
            add(word, readings[word], 'phrase')
        elif all(c in unique for c in word):
            add(word, ' '.join(unique[c] for c in word), 'unambiguous')
    codes, _ = character_codes(wubi, {})
    sizes = Counter(k for k, *_ in wubi)
    added = 0
    for word in sorted(known - old):
        if len(word) < 2:
            continue
        needed = word if len(word) <= 3 else word[:3] + word[-1]
        if all(c in codes for c in needed):
            code = phrase_code(word, codes)
            if sizes[code] < 200:
                wubi.append((code, word, -1, ''))
                sizes[code] += 1
                added += 1
    final = {word for _, word, _, _ in wubi}
    phonetic = {k[1] for k in entries}
    return dict(regional_words=len(region), regional_sha256=hashlib.sha256(regional).hexdigest(),
                regional_missing_wubi=sorted(region - final), wubi_added=added,
                phonetic_added=len(phonetic - known), wubi_only=len(final - phonetic),
                phonetic_only=len(phonetic - final), common=len(phonetic & final))


def build(path, entries, tones, wubi, prefixes, audit):
    words = sorted({k[1] for k in entries} | {row[1] for row in wubi})
    ids = {s:i for i,s in enumerate(words, 1)}
    temp = path.with_suffix('.tmp')
    if temp.exists():
        temp.unlink()
    db = sqlite3.connect(temp)
    try:
        db.executescript("""
        PRAGMA user_version=2;
        CREATE TABLE words(id INTEGER PRIMARY KEY,text TEXT NOT NULL);
        CREATE TABLE wubi(code TEXT,weight INTEGER,id INTEGER,stem TEXT,PRIMARY KEY(code,weight DESC,id)) WITHOUT ROWID;
        CREATE VIEW entries AS SELECT code,text,weight,stem FROM wubi JOIN words USING(id);
        CREATE TABLE phonetic(code TEXT,weight INTEGER,id INTEGER,syllables TEXT,source TEXT,
                              PRIMARY KEY(code,weight DESC,id,syllables)) WITHOUT ROWID;
        CREATE VIEW pinyin AS SELECT code,text,syllables,weight,source FROM phonetic JOIN words USING(id);
        CREATE TABLE short_prefix(prefix TEXT,weight INTEGER,id INTEGER,code TEXT,syllables TEXT,
                                  PRIMARY KEY(prefix,weight DESC,id,code)) WITHOUT ROWID;
        CREATE VIEW completions AS SELECT prefix,code,text,syllables,weight FROM short_prefix JOIN words USING(id);
        CREATE TABLE zhuyin(symbols TEXT,weight INTEGER,id INTEGER,marks TEXT,
                            PRIMARY KEY(symbols,weight DESC,id,marks)) WITHOUT ROWID;
        """)
        db.executemany('INSERT INTO words VALUES(?,?)', enumerate(words,1))
        db.executemany('INSERT INTO wubi VALUES(?,?,?,?)',
                       ((c,w,ids[t],s) for c,t,w,s in wubi))
        db.executemany('INSERT INTO phonetic VALUES(?,?,?,?,?)',
                       ((c,w,ids[t],s,o) for (c,t,s),(w,o) in sorted(entries.items())))
        db.executemany('INSERT INTO short_prefix VALUES(?,?,?,?,?)',
                       ((p,w,ids[t],c,s) for p,c,t,s,w in prefixes))
        def rows():
            for key in sorted(tones):
                if key not in entries:
                    continue
                weight = entries[key][0]
                for reading in sorted(tones[key]):
                    encoded = encode(reading)
                    if encoded:
                        yield encoded[0], min(weight, tones[key][reading]), ids[key[1]], encoded[1]
        db.executemany('INSERT OR IGNORE INTO zhuyin VALUES(?,?,?,?)', rows())
        audit.update(words=len(words), zhuyin_rows=db.execute('SELECT count(*) FROM zhuyin').fetchone()[0],
                     zhuyin_words=db.execute('SELECT count(DISTINCT id) FROM zhuyin').fetchone()[0])
        db.commit()
        db.execute('VACUUM')
        assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    finally:
        db.close()
    temp.replace(path)
