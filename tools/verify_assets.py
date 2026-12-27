"""Offline integrity and privacy checks. Does not contact any connected phone."""
import hashlib
import gzip
import json
import sqlite3
import xml.etree.ElementTree as ET
from pathlib import Path
from prepare_handwriting_data import check_handwriting_assets

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
info = json.loads((ASSETS / "data_info.json").read_text(encoding="utf-8"))
for name, expected in info["assets"].items():
    assert hashlib.sha256((ASSETS / name).read_bytes()).hexdigest() == expected, name
handwriting_glyphs = check_handwriting_assets(info)
with sqlite3.connect(f"file:{(ASSETS / 'wubi_reverse.db').as_posix()}?mode=ro", uri=True) as reverse:
    reverse.execute("ATTACH DATABASE ? AS original", (f"file:{(ASSETS / 'chinese.db').as_posix()}?mode=ro",))
    assert not reverse.execute("""SELECT 1 FROM original.entries e LEFT JOIN reverse r ON r.text=e.text
        WHERE r.text IS NULL OR instr(' '||r.codes||' ', ' '||e.code||' ')=0 LIMIT 1""").fetchone()
    assert reverse.execute("SELECT codes,stem FROM reverse WHERE text='你'").fetchone() == ('wq wqi wqiy', 'wqiy')
    assert reverse.execute("SELECT stem FROM reverse WHERE text='好'").fetchone() == ('vbg',)
    assert reverse.execute("SELECT codes FROM reverse WHERE text='微信'").fetchone()[0].split().count('tmwy') == 1
db = sqlite3.connect(f"file:{(ASSETS / 'chinese.db').as_posix()}?mode=ro", uri=True)
assert db.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
assert db.execute("SELECT count(*) FROM entries").fetchone()[0] == info["wubi_entries"]
assert db.execute("SELECT max(weight) FROM entries").fetchone()[0] > 2**31
for code, text in {"a": "工", "b": "了", "c": "以", "d": "在", "e": "有", "f": "地", "g": "一", "h": "上", "i": "不", "j": "是", "k": "中", "l": "国", "m": "同", "n": "民", "o": "为", "p": "这", "q": "我", "r": "的", "s": "要", "t": "和", "u": "产", "v": "发", "w": "人", "x": "经", "y": "主"}.items():
    assert db.execute("SELECT text FROM entries WHERE code=? ORDER BY weight DESC,text LIMIT 1", (code,)).fetchone()[0] == text, code
assert not db.execute("SELECT code FROM entries WHERE length(code)>4 OR code GLOB '*[^a-y]*' LIMIT 1").fetchall()
db.close()
wubi_audit = json.loads((ROOT / 'third_party/wubi/coverage.json').read_text(encoding='utf-8'))
assert wubi_audit['base_entries'] + wubi_audit['added_entries'] + info['chinese']['wubi_added'] == info['wubi_entries']
assert hashlib.sha256((ROOT / 'tools/wubi_sources.json').read_bytes()).hexdigest() == info['wubi_supplement']['source_config_sha256'] == wubi_audit['source_config_sha256']
assert all(len(code) == 4 for code in wubi_audit['changed_first_candidates'])
place_names_path = json.loads((ROOT / 'tools/wubi_sources.json').read_text(encoding='utf-8'))['place_names']
place_names = (ROOT / place_names_path).read_bytes()
place_report = wubi_audit['place_names']
assert hashlib.sha256(place_names).hexdigest() == place_report['sha256']
assert place_report['selected_words'] == place_report['added_entries'] + place_report['already_present']
with sqlite3.connect(f"file:{(ASSETS / 'chinese.db').as_posix()}?mode=ro", uri=True) as wubi:
    # The runtime exact query returns at most 200 rows. Vocabulary growth must
    # not silently make full-code entries unreachable behind that boundary.
    assert not wubi.execute('SELECT code FROM entries WHERE length(code)=4 GROUP BY code HAVING count(*)>200 LIMIT 1').fetchall(), 'Four-key vocabulary exceeds the runtime candidate limit'
    for code, text in {'tmwy': '微信', 'mprd': '迪拜', 'fwpg': '支付宝', 'ymqr': '高铁', 'watc': '人工智能'}.items():
        assert wubi.execute('SELECT 1 FROM entries WHERE code=? AND text=?', (code, text)).fetchone(), code
    assert wubi.execute("SELECT text FROM entries WHERE code='tmwy' ORDER BY weight DESC,text LIMIT 1").fetchone()[0] == '微信'
    names = {name for line in place_names.decode('utf-8').splitlines()
             for name in line.partition('#')[0].split()}
    assert len(names) == place_report['selected_words']
    assert names <= {text for (text,) in wubi.execute('SELECT DISTINCT text FROM entries')}
    for code, first, second in [('rajf', '撒野', '拱墅'), ('wtsy', '叙述', '余杭')]:
        assert wubi.execute('SELECT text FROM entries WHERE code=? ORDER BY weight DESC,text LIMIT 2',
                            (code,)).fetchall() == [(first,), (second,)]
    # Every original row is retained, including its exact weight and stem.
    in_data = False
    for line in (ROOT / 'third_party/wubi86.dict.yaml').read_text(encoding='utf-8-sig').splitlines():
        if line.strip() == '...':
            in_data = True
            continue
        if not in_data or not line or line.startswith('#'):
            continue
        fields = line.split('\t')
        if len(fields) < 2 or not 1 <= len(fields[1]) <= 4 or any(c not in 'abcdefghijklmnopqrstuvwxy' for c in fields[1]):
            continue
        text, code = fields[:2]
        weight = int(fields[2]) if len(fields) > 2 and fields[2].isdigit() else 0
        stem = fields[3] if len(fields) > 3 else ''
        assert wubi.execute('SELECT weight,stem FROM entries WHERE code=? AND text=?', (code, text)).fetchone() == (weight, stem)
with sqlite3.connect(f"file:{(ASSETS / 'hanja.db').as_posix()}?mode=ro", uri=True) as hanja:
    assert hanja.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    assert hanja.execute('SELECT count(*) FROM entries').fetchone()[0] == info['hanja']['entries']
    for reading, text in [('한국', '韓國'), ('한자', '漢字')]:
        assert hanja.execute('SELECT 1 FROM entries WHERE reading=? AND text=?', (reading, text)).fetchone()
    assert hanja.execute("SELECT text FROM entries WHERE reading='가' ORDER BY rank,text LIMIT 2").fetchall() == [('可',), ('家',)]
    assert hanja.execute('PRAGMA user_version').fetchone()[0] == info['hanja']['schema'] == 2
    assert hanja.execute('SELECT count(*) FROM reverse_aliases').fetchone()[0] == info['hanja']['reverse_alias_entries']
    for text, reading in [('韩国', '한국'), ('汉字', '한자'), ('中国', '중국'), ('银行', '은행')]:
        assert hanja.execute('SELECT 1 FROM reverse_aliases WHERE alias=? AND reading=?', (text, reading)).fetchone(), text
    assert {'간', '건'} <= {r[0] for r in hanja.execute("SELECT reading FROM entries WHERE text='干' UNION SELECT reading FROM reverse_aliases WHERE alias='干'")}
    for query, name in [('SELECT reading FROM entries WHERE text=? ORDER BY rank,reading', 'entries_reverse'),
                        ('SELECT reading FROM reverse_aliases WHERE alias=? ORDER BY rank,reading,text', 'reverse_aliases_rank')]:
        plan = ' '.join(str(row) for row in hanja.execute('EXPLAIN QUERY PLAN ' + query, ('韓國',)))
        assert 'SEARCH' in plan and name in plan and 'TEMP B-TREE' not in plan, plan
    audit = json.loads((ROOT / 'third_party/hanja/reverse-coverage.json').read_text(encoding='utf-8'))
    assert audit['alias_entries'] == info['hanja']['reverse_alias_entries']
    assert len(audit['overflow_words']) == info['hanja']['reverse_alias_overflow_words']
for source, target in [('hanja/NOTICE.txt', 'HANJA-NOTICE.txt'), ('hanja/LIBHANGUL-HANJA-LICENSE.txt', 'LIBHANGUL-HANJA-LICENSE.txt'), ('wubi/NOTICE.txt', 'WUBI-SUPPLEMENT-NOTICE.txt')]:
    assert (ROOT / 'third_party' / source).read_bytes() == (ASSETS / 'licenses' / target).read_bytes()
readings_db = sqlite3.connect(f"file:{(ASSETS / 'pronunciation.db').as_posix()}?mode=ro", uri=True)
assert readings_db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
assert readings_db.execute('SELECT count(*) FROM readings').fetchone()[0] == info['pronunciation']['characters'] + info['pronunciation']['phrases']
readings = lambda text: readings_db.execute('SELECT pronunciations FROM readings WHERE text=?', (text,)).fetchone()[0].split('\n')
assert {'zhòng', 'chóng'} <= set(readings('重'))
assert {'háng', 'xíng'} <= set(readings('行'))
assert readings('银行') == ['yín háng']
assert readings('重庆') == ['chóng qìng']
assert readings('銀行') == ['yín háng']
assert readings('重慶') == ['chóng qìng']
assert readings('𠮟') == ['chì']
readings_db.close()
lock = json.loads((ROOT / 'resources.lock.json').read_text(encoding='utf-8'))
for name, entry in lock['sources'].items():
    data = (ROOT / 'third_party' / name).read_bytes()
    assert hashlib.sha256(data).hexdigest() == entry['sha256'], name
    if entry.get('compression') == 'gzip':
        assert hashlib.sha256(gzip.decompress(data)).hexdigest() == entry['original_sha256'], name
with sqlite3.connect(f"file:{(ASSETS / 'chinese.db').as_posix()}?mode=ro", uri=True) as pinyin:
    assert pinyin.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    assert pinyin.execute('SELECT count(*) FROM pinyin').fetchone()[0] == info['pinyin']['entries']
    assert pinyin.execute('SELECT count(DISTINCT text) FROM pinyin WHERE length(text)=1').fetchone()[0] == info['pinyin']['characters']
    assert pinyin.execute('SELECT count(*) FROM completions').fetchone()[0] == info['pinyin']['completion_rows']
    for code, text in {'ni': '你', 'weixin': '微信', 'zhifubao': '支付宝', 'xiaochengxu': '小程序', 'erweima': '二维码', 'nver': '女儿'}.items():
        assert pinyin.execute('SELECT text FROM pinyin WHERE code=? ORDER BY weight DESC,text,syllables LIMIT 1', (code,)).fetchone()[0] == text, code
    assert pinyin.execute("SELECT count(DISTINCT text) FROM pinyin WHERE source='thuocl'").fetchone()[0] == info['pinyin']['thuocl_supplemented_words']
    assert info['pinyin']['canonical_entries'] + info['pinyin']['spelling_alias_entries'] == info['pinyin']['entries']
    assert not pinyin.execute("SELECT 1 FROM pinyin WHERE code GLOB '*[^a-z]*' OR length(text)>8 LIMIT 1").fetchall()
    shared = info["chinese"]
    regional = (ROOT / "tools/chinese_regional.txt").read_bytes()
    assert hashlib.sha256(regional).hexdigest() == shared["regional_sha256"]
    assert pinyin.execute("SELECT count(*) FROM words").fetchone()[0] == shared["words"]
    assert pinyin.execute("SELECT count(*) FROM zhuyin").fetchone()[0] == shared["zhuyin_rows"]
    assert not pinyin.execute("SELECT 1 FROM zhuyin WHERE length(symbols)<>length(marks) OR marks GLOB '*[^0-5]*' OR marks LIKE '%0' LIMIT 1").fetchone()
    from chinese_index import encode
    for reading, expected in [
        ('zhù yīn', ('ㄓㄨㄧㄣ', '0401')),
        ('yuè', ('ㄩㄝ', '04')),
        ('lǜ', ('ㄌㄩ', '04')),
        ('shī zi', ('ㄕㄗ', '15')),
        ('liú shuǐ', ('ㄌㄧㄡㄕㄨㄟ', '002003')),
        ('jié yùn', ('ㄐㄧㄝㄩㄣ', '00204')),
        ('tái wān', ('ㄊㄞㄨㄢ', '0201')),
    ]:
        assert encode(reading) == expected, reading
    assert not pinyin.execute("SELECT text FROM words GROUP BY text HAVING count(*)>1 LIMIT 1").fetchone()
    for table in ('wubi', 'phonetic', 'zhuyin', 'short_prefix'):
        assert not pinyin.execute(f"SELECT 1 FROM {table} LEFT JOIN words USING(id) WHERE text IS NULL LIMIT 1").fetchone()
    assert pinyin.execute("SELECT count(DISTINCT id) FROM zhuyin").fetchone()[0] == shared["zhuyin_words"]
    assert pinyin.execute("SELECT count(*) FROM (SELECT id FROM wubi INTERSECT SELECT id FROM phonetic)").fetchone()[0] == shared["common"]
    for line in regional.decode().splitlines():
        if line.startswith('#') or not line:
            continue
        word, reading = line.split(' ', 1)
        symbols, marks = encode(reading)
        assert pinyin.execute("SELECT 1 FROM zhuyin JOIN words USING(id) WHERE symbols=? AND marks=? AND text=?", (symbols,marks,word)).fetchone(), word
    words = {line.split()[0] for line in regional.decode().splitlines() if line and not line.startswith('#')}
    assert len(words) == shared["regional_words"]
    for table in ('entries','pinyin'):
        assert words <= {r[0] for r in pinyin.execute("SELECT text FROM " + table)}
    for symbols,marks,word in [('ㄇㄚ','?3','马'),('ㄇㄚ','?1','妈'),('ㄋㄧㄏㄠ','?3?3','你好'),('ㄓㄨㄥㄍㄨㄛ','??1??2','中国')]:
        assert pinyin.execute("SELECT text FROM zhuyin JOIN words USING(id) WHERE symbols=? AND marks GLOB ? ORDER BY weight DESC,id LIMIT 1",(symbols,marks)).fetchone()[0] == word
for source_name, packaged in [('wanxiang/LICENSE', 'PINYIN-CC-BY-4.0.txt'), ('wanxiang/LICENSE-SCOPE.md', 'PINYIN-LICENSE-SCOPE.md'),
                              ('wanxiang/NOTICE.md', 'PINYIN-UPSTREAM-NOTICE.md'), ('thuocl/LICENSE', 'THUOCL-MIT.txt'), ('NOTICE.txt', 'PINYIN-NOTICE.txt')]:
    assert (ROOT / 'third_party/pinyin' / source_name).read_bytes() == (ASSETS / 'licenses' / packaged).read_bytes(), packaged
words = (ASSETS / 'english.txt').read_text(encoding='utf-8').splitlines()
roots = json.loads((ASSETS / 'wubi_roots.json').read_text(encoding='utf-8'))
assert set(roots['keys']) == set('abcdefghijklmnopqrstuvwxy')
assert all(roots['keys'][key] for key in roots['keys'])
assert sum(map(len, roots['keys'].values())) == info['wubi_root_forms'] == 262
original_roots = json.loads((ROOT / 'third_party/wubi_roots/keys.json').read_text(encoding='utf-8'))
corrections = json.loads((ROOT / 'tools/wubi_root_corrections.json').read_text(encoding='utf-8'))
assert set(corrections['keys']) == set('blop')
assert roots['local_corrections'] == corrections
assert roots['sources'] == original_roots['sources']
for key, values in original_roots['keys'].items():
    assert roots['keys'][key] == corrections['keys'].get(key, values), key
assert {'田', '力', '車'} <= set(roots['keys']['l'])
assert '火' in roots['keys']['o'] and '耳' in roots['keys']['b']
assert '\ue000' in roots['keys']['p']
assert not {'礻', '衤'} & set(roots['keys']['p'])
assert all('{' not in values and '}' not in values for values in roots['keys'].values())
assert (ASSETS / 'fonts/fanson_wubi_roots.ttf').stat().st_size < 200000
assert len(words) == info['english_words'] and len(set(words)) == len(words)
assert all(word.isascii() and word.isalpha() and word.islower() for word in words)
assert {'apple', 'application', 'apply'} <= set(words)
mapping = dict(line.split('\t') for line in (ASSETS / 'traditional.tsv').read_text(encoding='utf-8').splitlines())
assert len(mapping) == info['traditional_mappings']
assert {'發', '髮'} <= set(mapping['发'].split())
assert mapping['头发'] == '頭髮' and mapping['发展'] == '發展'
emoji = json.loads((ASSETS / "emoji.json").read_text(encoding="utf-8"))
assert len(emoji) == info["emoji_sequences"]
assert len({entry["text"] for entry in emoji}) == len(emoji)
for value in ["😀", "👍🏽", "👨‍👩‍👧‍👦", "🇨🇳", "❤️"]:
    assert any(entry["text"] == value for entry in emoji), value
assert any("笑" in entry["keywords"] for entry in emoji)
manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
ns = "{http://schemas.android.com/apk/res/android}"
permissions = {node.attrib[ns + "name"] for node in manifest.findall("uses-permission")}
assert permissions == {"android.permission.VIBRATE", "android.permission.RECORD_AUDIO"}, permissions
assert manifest.find("application").attrib[ns + "allowBackup"] == "false"
for service in manifest.findall("application/service"):
    assert service.attrib[ns + "permission"] == "android.permission.BIND_INPUT_METHOD"
for mode in ET.parse(ROOT / "app/src/main/res/xml/data_extraction_rules.xml").getroot():
    domains = {node.attrib["domain"] for node in mode.findall("exclude")}
    assert {"root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref"} <= domains
print(f"PASS: {info['wubi_entries']} Wubi entries; {info['pinyin']['entries']} Pinyin index entries; 25 abbreviated-code preferences; {handwriting_glyphs} handwriting glyphs; {len(emoji)} emoji sequences; checksums; licenses; privacy manifest; backup exclusions")
