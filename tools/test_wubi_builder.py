import unittest
import hashlib
import json
import tempfile
from pathlib import Path
from wubi_builder import character_codes, phrase_code, supplement


class EncodingTest(unittest.TestCase):
    def test_full_forms_and_first_level_stem(self):
        codes, uncertain = character_codes([('a', '甲', 1, 'lh'), ('l', '乙', 1, ''), ('lh', '乙', 1, ''), ('lhnh', '乙', 1, '')], {})
        self.assertEqual(codes, {'甲': 'lh', '乙': 'lhnh'})
        self.assertFalse(uncertain)

    def test_ambiguous_forms_require_review(self):
        rows = [('abcd', '甲', 1, ''), ('efgh', '甲', 1, '')]
        self.assertNotIn('甲', character_codes(rows, {})[0])
        self.assertEqual(character_codes(rows, {'甲': 'abcd'})[0]['甲'], 'abcd')
        with self.assertRaises(ValueError):
            character_codes(rows, {'甲': 'xxxx'})

    def test_phrase_formulas_and_last_character(self):
        codes = dict(zip('甲乙丙丁戊', ['abcd', 'efgh', 'ijkl', 'mnop', 'qrst']))
        self.assertEqual(phrase_code('甲乙', codes), 'abef')
        self.assertEqual(phrase_code('甲乙丙', codes), 'aeij')
        self.assertEqual(phrase_code('甲乙丙丁戊', codes), 'aeiq')


class SupplementTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name)
        (self.root / 'tools').mkdir()
        (self.root / 'third_party').mkdir()
        self.lock = {'sources': {}}
        self.config = {'schema': 1, 'sources': [], 'character_codes': {}}
        self.base = [('abcd', '甲', 100, ''), ('efgh', '乙', 100, ''), ('ijkl', '丙', 100, ''),
                     ('mnop', '丁', 100, ''), ('qrst', '丁', 100, ''), ('abef', '甲乙', 1000, '')]

    def add_source(self, name, lines):
        payload = lines.encode('utf-8')
        (self.root / 'third_party' / name).write_bytes(payload)
        self.lock['sources'][name] = {'sha256': hashlib.sha256(payload).hexdigest()}
        self.config['sources'].append({'id': name, 'path': name, 'format': 'wanxiang', 'max_words': 10, 'max_characters': 8})
        (self.root / 'tools/wubi_sources.json').write_text(json.dumps(self.config), encoding='utf-8')

    def test_calibration_existing_rows_and_ambiguous_words(self):
        self.add_source('one.tsv', '甲乙\ta b\t10\n甲丙\ta c\t20\n甲丙\ta d\t25\n甲丁\ta d\t30\n')
        rows, audit = supplement(self.root, self.lock, self.base)
        self.assertEqual(rows[:len(self.base)], self.base)
        self.assertEqual(rows[len(self.base):], [('abij', '甲丙', 2500, '')])
        self.assertEqual(audit['sources'][0]['skipped'], {'ambiguous_or_missing_code': 1, 'already_present': 1})
        self.assertEqual(audit['sources'][0]['weight_scale'], 100)

    def test_multiple_sources_merge_same_word_and_reproduce(self):
        self.add_source('one.tsv', '甲乙\ta b\t10\n甲丙\ta c\t20\n')
        self.add_source('two.tsv', '甲乙\ta b\t10\n甲丙\ta c\t30\n')
        rows, audit = supplement(self.root, self.lock, self.base)
        self.assertEqual(rows[len(self.base):], [('abij', '甲丙', 3000, '')])
        self.assertEqual(audit['added_entries'], 1)
        self.assertEqual((rows, audit), supplement(self.root, self.lock, self.base))

    def test_changed_source_hash_rejected_before_encoding(self):
        self.add_source('one.tsv', '甲乙\ta b\t10\n')
        (self.root / 'third_party/one.tsv').write_bytes(b'changed synthetic source')
        with self.assertRaises(AssertionError):
            supplement(self.root, self.lock, self.base)

    def test_frequency_limit_is_applied_before_encoding(self):
        self.add_source('one.tsv', '甲丙\ta c\t20\n甲乙\ta b\t10\n')
        self.config['sources'][0]['max_words'] = 1
        (self.root / 'tools/wubi_sources.json').write_text(json.dumps(self.config), encoding='utf-8')
        rows, audit = supplement(self.root, self.lock, self.base)
        self.assertEqual(audit['sources'][0]['selected_words'], 1)
        self.assertEqual(rows[len(self.base):], [('abij', '甲丙', 20, '')])

    def test_place_names_preserve_existing_entries_and_first_exact_candidate(self):
        self.base.append(('efij', '乙丁', 0, ''))
        self.add_source('common.tsv', '甲丙\ta c\t20\n')
        self.config['place_names'] = 'tools/places.txt'
        (self.root / 'tools/places.txt').write_text('# Synthetic\n甲乙 甲丙 乙丙\n', encoding='utf-8')
        (self.root / 'tools/wubi_sources.json').write_text(json.dumps(self.config), encoding='utf-8')
        rows, audit = supplement(self.root, self.lock, self.base)
        self.assertEqual(rows, self.base + [('abij', '甲丙', 20, ''), ('efij', '乙丙', -1, '')])
        self.assertEqual(audit['place_names']['already_present'], 2)
        self.assertEqual(audit['place_names']['lost_four_code_unique'], ['efij'])
        self.assertEqual(audit['changed_first_candidates'], {})


if __name__ == '__main__':
    unittest.main()
