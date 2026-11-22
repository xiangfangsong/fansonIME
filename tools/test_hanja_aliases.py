import unittest
from hanja_aliases import HanjaAliases, inverse_relations


class ReverseAliasesTest(unittest.TestCase):
    def test_simple_words_and_compatibility_normalization(self):
        builder = HanjaAliases(inverse_relations(['国\t國', '汉\t漢', '乐\t樂']))
        self.assertEqual(builder.variants('韓國'), ['韓国'])
        self.assertEqual(builder.variants('漢字'), ['汉字'])
        self.assertEqual(set(builder.variants('樂')), {'乐', '樂'})

    def test_merged_simplified_characters_keep_all_source_relations(self):
        builder = HanjaAliases(inverse_relations(['发\t發 髮']))
        self.assertEqual(builder.variants('發'), ['发'])
        self.assertEqual(builder.variants('髮'), ['发'])

    def test_longest_phrase_including_identity_protects_spelling(self):
        builder = HanjaAliases(inverse_relations(['了\t瞭', '望\t望'], ['瞭望\t瞭望', '了解\t瞭解']))
        self.assertEqual(builder.variants('瞭望'), [])
        self.assertEqual(builder.variants('瞭解'), ['了解'])

    def test_all_alternatives_retained_instead_of_first_only(self):
        builder = HanjaAliases(inverse_relations(['甲\t丙', '乙\t丙', '丁\t戊']))
        self.assertEqual(builder.variants('丙戊'), ['乙丁', '甲丁'])

    def test_overflow_skips_the_entire_alias_set(self):
        builder = HanjaAliases({'丙': ('甲', '乙')}, limit=2)
        self.assertIsNone(builder.variants('丙丙'))

    def test_non_han_and_unchanged_words_do_not_create_aliases(self):
        builder = HanjaAliases(inverse_relations(['abc\t韓', '# comment', 'bad line']))
        self.assertEqual(builder.variants('韓'), [])


if __name__ == '__main__':
    unittest.main()
