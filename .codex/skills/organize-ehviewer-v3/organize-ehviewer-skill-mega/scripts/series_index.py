"""In-memory lookup only. No candidate is a grouping decision."""
from collections import defaultdict
import re
import unicodedata


FIELDS = ('titles', 'authors', 'circles')
PREFIX = re.compile(r'^(?:\((?:c\d+|comic\s*\d+|コミティア\s*\d+|例大祭\s*\d+)\)|\[([^\]]+)\])\s*', re.I)
TAG = re.compile(r'english|chinese|japanese|korean|digital|uncensored|translated|raw|dlsite|'
                 r'en|cn|zh|jp|中文|日文|无修正|無修正|[简繁簡]体中文|.*(?:汉化|漢化|翻译|翻譯|scanlation).*', re.I)
NUMBER = r'[0-9]+(?:\.[0-9]+)?'
CHAPTER = re.compile(
    r'(?:\s*[-~:·|,]?\s*(?:第\s*)?' + NUMBER + r'(?:\s*[-~–]\s*' + NUMBER + r')?\s*[话話章卷巻集篇回]'
    r'|\s*[-~:·|,]?\s*(?:前編|後編|前篇|后篇|後篇|番外篇?|后日谈|後日談)'
    r'|(?:^|[\s._:~–-]+)(?:(?:ch(?:apter)?|vol(?:ume)?|part|ep(?:isode)?|no)\.?\s*|#\s*)?'
    + NUMBER + r'(?:\s*[-~–]\s*' + NUMBER + r')?|\s*#' + NUMBER + r')\s*$', re.I)


def key(text):
    text = unicodedata.normalize('NFKC', text).casefold()
    # Fold katakana and common romanization macrons for lookup only.
    text = text.translate(str.maketrans('āēīōū', 'aeiou'))
    return ''.join(chr(ord(c) - 96) if 'ァ' <= c <= 'ヶ' else c for c in text if c.isalnum())


def fields(text):
    """Typical [circle (artist)] or [artist] prefix. Unknown credits stay tentative."""
    text = unicodedata.normalize('NFKC', text or '').replace('【', '[').replace('】', ']')
    text = ' '.join(text.split())
    author = circle = ''
    while True:
        prefix = PREFIX.match(text)
        if not prefix:
            break
        text = text[prefix.end():]
        credit = (prefix[1] or '').strip()
        if credit and not author and not TAG.fullmatch(credit):
            pair = re.fullmatch(r'(.+?)\s*\(([^()]+)\)', credit)
            if pair:
                circle, author = pair.groups()
            else:
                author = credit
    text = re.sub(r'(?:\s*\[[^\]]*\])+\s*$', '', text)
    suffix = re.search(r'\(([^()]+)\)$', text)
    if suffix and TAG.fullmatch(suffix[1]):
        text = text[:suffix.start()].strip()
    # Only a search stem. Never turn these numbers into chapters or sort keys.
    stem = CHAPTER.sub('', text).strip()
    return key(stem or text), key(author), key(circle)


class Aliases:
    """One canonical key per connected set of attested title variants."""
    def __init__(self):
        self.parents = {}

    def find(self, name):
        path = []
        while name in self.parents:
            path.append(name)
            name = self.parents[name]
        for other in path:
            self.parents[other] = name
        return name

    def link(self, names):
        if names:
            root = self.find(names[0])
            for other in names[1:]:
                alias = self.find(other)
                if alias != root:
                    self.parents[alias] = root


class SeriesIndex:
    def __init__(self, items, aliases=None):
        self.by_gid = {r['gid']: r for r in items}
        self.aliases = {f: Aliases() for f in FIELDS}
        self.postings = {f: defaultdict(list) for f in FIELDS}
        self.keys = {}
        self.original = {}
        if aliases is None:
            aliases = {}
        if not isinstance(aliases, dict) or not aliases.keys() <= set(FIELDS):
            raise ValueError('aliases must map titles, authors or circles to name lists')
        for field, groups in aliases.items():
            if not isinstance(groups, list):
                raise ValueError('alias groups must be a list')
            for group in groups:
                if not isinstance(group, list) or len(group) < 2 or not all(isinstance(s, str) and key(s) for s in group):
                    raise ValueError('each alias group needs at least two names')
                self.aliases[field].link([key(s) for s in group])

        for gid, row in self.by_gid.items():
            forms = [fields(part) for field in ('title', 'titleJpn')
                     for part in re.split(r'\s+[|｜]\s+', row.get(field) or '', maxsplit=1)]
            names = {f: list(dict.fromkeys(filter(None, pair))) for f, pair in zip(FIELDS, zip(*forms))}
            # Two titles of one GID are a useful bridge. Do not infer that
            # different credits are the same person just because they co-occur.
            self.aliases['titles'].link(names['titles'])
            self.original[gid] = names
        for gid, names in self.original.items():
            self.keys[gid] = {}
            for field, values in names.items():
                keys = list(dict.fromkeys(self.aliases[field].find(v) for v in values))
                self.keys[gid][field] = keys
                for k in keys:
                    self.postings[field][k].append(gid)

    def related(self, gid):
        keys = self.keys[gid]['titles']
        return self.postings['titles'][keys[0]] if keys else ()

    def hint(self, gid):
        bucket = self.related(gid)
        if len(bucket) < 2:
            return {}
        # Never enumerate a large bucket once per member.
        hint = dict(relatedCount=len(bucket)-1, sampleGids=[g for g in bucket[:4] if g != gid][:3])
        if len(bucket) > 40:
            hint['broadMatch'] = True
        return hint

    def summaries(self):
        return [dict(self.by_gid[ids[0]], **self.hint(ids[0]))
                for ids in self.postings['titles'].values() if len(ids) > 1]

    def lookup(self, field, term):
        name = fields(term)[0] if field == 'titles' else key(term)
        if not name:
            raise ValueError('empty index key')
        ids = self.postings[field].get(self.aliases[field].find(name), ())
        return [self.by_gid[g] for g in ids]

    def candidates(self, gid):
        if gid not in self.by_gid:
            raise ValueError('unknown GID')
        result = []
        for other in self.related(gid):
            if other == gid:
                continue
            overlap = set(self.original[gid]['titles']).intersection(self.original[other]['titles'])
            reasons = ['title' if overlap else 'alias']
            for field, label in [('authors', 'author'), ('circles', 'circle')]:
                a, b = self.keys[gid][field], self.keys[other][field]
                if a and b:
                    reasons.append(label if set(a).intersection(b) else label + 'Conflict')
            result.append(dict(self.by_gid[other], reasons=reasons))
        return result
