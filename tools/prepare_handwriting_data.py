"""Build the offline handwriting assets from the checked-in, licensed sources."""
import argparse
import gzip
import hashlib
import json
import math
import struct
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'third_party/handwriting'
ASSETS = ROOT / 'app/src/main/assets'
MEDIANS = SOURCE / 'graphics-medians.jsonl.gz'
INFO = ASSETS / 'data_info.json'
NOTICE = ('Make Me a Hanzi graphics.txt derivative, Arphic Public License. '
          'FansonIME 2026-12-12: extracted stroke medians and converted them to recognition samples. '
          'Source and modifications: https://gitee.com/xiangfangsong/fanson-ime/tree/main/third_party/handwriting')
SAMPLES = 5


def digest(data):
    return hashlib.sha256(data).hexdigest()


def load_sources():
    return json.loads((SOURCE / 'sources.json').read_text(encoding='utf-8'))


def extract_medians(original, lock):
    data = original.read_bytes()
    assert digest(data) == lock['graphics_sha256'], 'Unrecognized graphics.txt'
    git_blob = b'blob ' + str(len(data)).encode('ascii') + b'\0' + data
    assert hashlib.sha1(git_blob).hexdigest() == lock['graphics_git_blob'], 'Git blob mismatch'
    glyphs = [json.loads(line) for line in data.splitlines() if line]
    lines = [json.dumps({'notice': NOTICE})]
    lines.extend(json.dumps([record['character'], record['medians']], ensure_ascii=False, separators=(',', ':'))
                 for record in glyphs)
    return ('\n'.join(lines) + '\n').encode('utf-8')


def sample(points):
    distances = [0.0]
    for (x, y), (next_x, next_y) in zip(points, points[1:]):
        distances.append(distances[-1] + math.hypot(next_x - x, next_y - y))
    end = 0
    for i in range(SAMPLES):
        target = distances[-1] * i / (SAMPLES - 1)
        while end < len(points) - 1 and distances[end] < target:
            end += 1
        start = max(0, end - 1)
        delta = distances[end] - distances[start]
        fraction = (target - distances[start]) / delta if delta else 0
        yield tuple(a + (b - a) * fraction for a, b in zip(points[start], points[end]))


def encode_glyphs(glyphs):
    points = [point for _, strokes in glyphs for stroke in strokes for point in stroke]
    left, bottom = map(min, zip(*points))
    right, top = map(max, zip(*points))
    scale = 255 / max(right - left, top - bottom)
    notice = NOTICE.encode('ascii')
    data = bytearray(b'FIM1' + struct.pack('>H', len(notice)) + notice + struct.pack('>I', len(glyphs)))
    for character, strokes in glyphs:
        assert len(character) == 1 and 1 <= len(strokes) <= 48 and all(strokes)
        data.extend(struct.pack('>IB', ord(character), len(strokes)))
        for stroke in strokes:
            for x, y in sample(stroke):
                data.extend((round((x - left) * scale), round((top - y) * scale)))
    return data


def encode_scripts(lock):
    rows = []
    for name, path in [('SIMPLIFIED', SOURCE / 'TSCharacters.txt'),
                       ('TRADITIONAL', SOURCE.parent / 'STCharacters.txt')]:
        data = path.read_bytes()
        assert digest(data) == lock['opencc_sha256'][path.name], path.name
        for line in data.decode('utf-8').splitlines():
            line = line.partition('#')[0].strip()
            if not line:
                continue
            source, alternatives = line.split('\t', 1)
            values = list(dict.fromkeys(text for text in alternatives.split() if len(text) == 1))
            if len(source) == 1 and values:
                rows.append(f'{name}\t{source}\t{" ".join(values)}\n')
    return ''.join(rows).encode('utf-8')


def read_glyphs(lock):
    records = gzip.decompress(MEDIANS.read_bytes())
    assert digest(records) == lock['medians_sha256'], 'Handwriting source hash mismatch'
    notice, *rows = records.decode('utf-8').splitlines()
    assert json.loads(notice) == {'notice': NOTICE}
    glyphs = sorted(json.loads(row) for row in rows)
    assert len({item[0] for item in glyphs}) == len(glyphs)
    return glyphs


def check_handwriting_assets(info):
    lock = load_sources()
    glyphs = read_glyphs(lock)
    assert len(glyphs) == info['handwriting']['glyphs']
    assert info['handwriting']['revision'] == lock['revision']
    assert (ASSETS / 'handwriting-scripts.tsv').read_bytes() == encode_scripts(lock)
    license_text = (SOURCE / 'ARPHICPL.txt').read_bytes()
    assert digest(license_text) == lock['license_file_sha256']
    assert (ASSETS / 'licenses/HANDWRITING-ARPHICPL.txt').read_bytes() == license_text
    assert (ASSETS / 'licenses/HANDWRITING-NOTICE.txt').read_bytes() == (SOURCE / 'NOTICE.txt').read_bytes()
    return len(glyphs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--import-graphics', type=Path, help='Recreate the vendored medians from the pinned upstream graphics.txt.')
    args = parser.parse_args()
    lock = load_sources()
    if args.import_graphics:
        records = extract_medians(args.import_graphics, lock)
        assert digest(records) == lock['medians_sha256']
        MEDIANS.write_bytes(gzip.compress(records, mtime=0))
    glyphs = read_glyphs(lock)
    files = {'handwriting.bin': encode_glyphs(glyphs), 'handwriting-scripts.tsv': encode_scripts(lock)}
    for name in ('ARPHICPL.txt', 'NOTICE.txt'):
        files[f'licenses/HANDWRITING-{name}'] = (SOURCE / name).read_bytes()
    info = json.loads(INFO.read_text(encoding='utf-8'))
    for name, data in files.items():
        (ASSETS / name).write_bytes(data)
        info['assets'][name] = digest(data)
    info['handwriting'] = {'revision': lock['revision'], 'glyphs': len(glyphs)}
    INFO.write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'{len(glyphs)} handwriting glyphs, {len(files["handwriting.bin"])} bytes of samples')


if __name__ == '__main__':
    main()
