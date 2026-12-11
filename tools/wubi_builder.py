"""Build-time Wubi overlays. No runtime dependency or personal data access.

Original Rime rows remain unchanged. Each configured source is independently
locked and bounded; reports make missing/ambiguous encoding reviewable.
"""
import gzip
import hashlib
import json
import re
import statistics
from collections import Counter, defaultdict


def phrase_code(text, codes):
    if len(text) == 2:
        return codes[text[0]][:2] + codes[text[1]][:2]
    if len(text) == 3:
        return codes[text[0]][:1] + codes[text[1]][:1] + codes[text[2]][:2]
    return ''.join(codes[c][0] for c in text[:3] + text[-1])


def character_codes(rows, overrides):
    choices = defaultdict(set)
    for code, text, _, stem in rows:
        if len(text) == 1:
            choices[text].add(stem or code)
    result, ambiguous = {}, {}
    for text, values in choices.items():
        # Longest forms supersede their own abbreviated prefixes. Distinct
        # full forms with different first two keys need explicit review.
        full = {c for c in values if not any(other != c and other.startswith(c) for other in values)}
        prefixes = {c[:2] for c in full}
        if len(prefixes) == 1 and min(map(len, full)) >= 2:
            result[text] = sorted(full, key=lambda c: (-len(c), c))[0]
        else:
            ambiguous[text] = sorted(full)
    for text, code in overrides.items():
        if len(text) != 1 or not re.fullmatch('[a-y]{2,4}', code):
            raise ValueError('Invalid reviewed character code')
        if code not in choices.get(text, set()):
            raise ValueError('Reviewed code must exist in the pinned base table')
        result[text] = code
        ambiguous.pop(text, None)
    return result, ambiguous


def add_place_names(path, rows, codes):
    raw = path.read_bytes()
    names = [name for line in raw.decode('utf-8').splitlines()
             for name in line.partition('#')[0].split()]
    if len(set(names)) != len(names):
        raise ValueError('Duplicate place name in ' + path.name)
    existing = {text for _, text, _, _ in rows}
    weights = defaultdict(list)
    for code, _, weight, _ in rows:
        weights[code].append(weight)
    additions = []
    for name in names:
        if not re.fullmatch(r'[\u3400-\u9fff]{2,8}', name):
            raise ValueError(f'Invalid place name: {name}')
        if name in existing:
            continue
        needed = name if len(name) <= 3 else name[:3] + name[-1]
        if any(char not in codes for char in needed):
            raise ValueError(f'Missing or ambiguous Wubi character code for place name: {name}')
        code = phrase_code(name, codes)
        assert re.fullmatch('[a-y]{4}', code)
        # Fit names near the front without moving an existing first exact
        # candidate, even when it has weight 0.
        ranked = sorted(weights[code], reverse=True)
        weight = 500
        if len(ranked) > 1:
            weight = max(weight, ranked[1] + 1)
        if ranked:
            weight = min(weight, ranked[0] - 1)
        additions.append((code, name, weight, ''))
    counts = Counter(code for code, _, _, _ in rows)
    report = {'selected_words': len(names), 'added_entries': len(additions),
              'already_present': len(names) - len(additions),
              'lost_four_code_unique': sorted({code for code, _, _, _ in additions if counts[code] == 1}),
              'sha256': hashlib.sha256(raw).hexdigest()}
    return sorted(additions), report


def supplement(root, lock, base):
    config_path = root / 'tools/wubi_sources.json'
    config = json.loads(config_path.read_text(encoding='utf-8'))
    assert config['schema'] == 1
    codes, ambiguous = character_codes(base, config['character_codes'])
    existing = {text for _, text, _, _ in base}
    old_weights = {text: weight for _, text, weight, _ in base if len(text) > 1}
    additions, reports = {}, []
    assert len({spec['id'] for spec in config['sources']}) == len(config['sources'])
    for spec in config['sources']:
        path = spec['path']
        raw = (root / 'third_party' / path).read_bytes()
        record = lock['sources'][path]
        assert hashlib.sha256(raw).hexdigest() == record['sha256'], path
        if path.endswith('.gz'):
            raw = gzip.decompress(raw)
            assert hashlib.sha256(raw).hexdigest() == record['original_sha256'], path
        if spec['format'] != 'wanxiang':
            raise ValueError('Unsupported source format')
        words = {}
        for line in raw.decode('utf-8-sig').splitlines():
            fields = line.split('\t')
            if len(fields) != 3 or not fields[2].isdigit():
                continue
            text, _, weight = fields
            if 2 <= len(text) <= spec['max_characters'] and all('\u3400' <= c <= '\u9fff' or 0x20000 <= ord(c) <= 0x323af for c in text):
                words[text] = max(int(weight), words.get(text, 0))
        selected = sorted(words, key=lambda text: (-words[text], text))[:spec['max_words']]
        ratios = [old_weights[t] / words[t] for t in selected if t in old_weights and old_weights[t] > 0 and words[t] > 0]
        scale = statistics.median(ratios) if ratios else 1.0
        skipped = Counter()
        missing = Counter()
        accepted = 0
        for text in selected:
            if text in existing:
                skipped['already_present'] += 1
                continue
            needed = text if len(text) <= 3 else text[:3] + text[-1]
            absent = [c for c in needed if c not in codes]
            if absent:
                skipped['ambiguous_or_missing_code'] += 1
                missing.update(absent)
                continue
            code = phrase_code(text, codes)
            assert re.fullmatch('[a-y]{4}', code)
            # Cross-source values are calibrated from shared words, not compared
            # directly. Keep old weights and source identities byte-for-byte.
            weight = max(1, min(2**63 - 1, round(words[text] * scale)))
            key = (code, text)
            if key not in additions or additions[key] < weight:
                additions[key] = weight
            accepted += 1
        reports.append({'id': spec['id'], 'selected_words': len(selected), 'accepted_words': accepted,
                        'weight_scale': scale, 'calibration_words': len(ratios), 'skipped': dict(skipped),
                        'unencoded_characters': dict(sorted(missing.items()))})
    rows = base + [(code, text, weight, '') for (code, text), weight in sorted(additions.items())]
    place_report = None
    if 'place_names' in config:
        places, place_report = add_place_names(root / config['place_names'], rows, codes)
        rows += places

    def groups(values):
        result = defaultdict(list)
        for code, text, weight, _ in values:
            result[code].append((weight, text))
        return result
    old, new = groups(base), groups(rows)
    first = lambda values: sorted(values, key=lambda row: (-row[0], row[1]))[0][1]
    changed = {code: {'before': first(old[code]), 'after': first(new[code])} for code in sorted(old) if first(old[code]) != first(new[code])}
    lost_unique = [code for code in sorted(old) if len(code) == 4 and len(old[code]) == 1 and len(new[code]) > 1]
    assert all(len(code) == 4 for code in changed)
    audit = {'base_entries': len(base), 'added_entries': len(rows) - len(base), 'entries': len(rows),
             'sources': reports, 'ambiguous_character_codes': ambiguous,
             'changed_first_candidates': changed, 'lost_four_code_unique': lost_unique,
             'source_config_sha256': hashlib.sha256(config_path.read_bytes()).hexdigest()}
    if place_report is not None:
        audit['place_names'] = place_report
    return rows, audit
