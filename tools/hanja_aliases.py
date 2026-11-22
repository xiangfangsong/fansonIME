"""Build Hanja reverse aliases from pinned OpenCC relations, never runtime text."""
import unicodedata
from collections import defaultdict

MAX_ALIASES = 64


def han(text):
    return bool(text) and all(0x3400 <= ord(c) <= 0x4dbf or 0x4e00 <= ord(c) <= 0x9fff or
                              0xf900 <= ord(c) <= 0xfaff or 0x20000 <= ord(c) <= 0x323af for c in text)


def inverse_relations(*sources):
    relations = defaultdict(set)
    for lines in sources:
        for line in lines:
            if not line or line.startswith('#') or '\t' not in line:
                continue
            simple, values = line.split('\t', 1)
            if not han(simple):
                continue
            for traditional in values.split():
                if han(traditional):
                    relations[traditional].add(simple)
    return {key: tuple(sorted(values)) for key, values in relations.items()}


class HanjaAliases:
    def __init__(self, relations, limit=MAX_ALIASES):
        self.relations = relations
        self.max_length = max(map(len, relations), default=1)
        self.limit = limit

    def variants(self, text):
        """Return canonical-normalized and simplified aliases, or None on overflow.

        Longest phrase relations protect contextual spellings, including identity
        mappings. All alternatives at that boundary are kept; no first-only path.
        """
        normalized = unicodedata.normalize('NFC', text)
        variants = {''}
        offset = 0
        while offset < len(normalized):
            for length in range(min(self.max_length, len(normalized) - offset), 0, -1):
                alternatives = self.relations.get(normalized[offset:offset + length])
                if alternatives:
                    break
            else:
                length, alternatives = 1, (normalized[offset],)
            next_variants = set()
            for prefix in variants:
                for alternative in alternatives:
                    next_variants.add(prefix + alternative)
                    if len(next_variants) > self.limit:
                        return None
            variants = next_variants
            offset += length
        variants.add(normalized)
        variants.discard(text)
        if len(variants) > self.limit:
            return None
        return sorted(value for value in variants if len(value) <= 16 and han(value))
