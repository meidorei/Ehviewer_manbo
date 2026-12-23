"""Synthetic fixtures only. No access to a device or any existing library."""
from pathlib import Path
import json
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import organize as o
import private_files as private
from series_index import SeriesIndex


def library():
    return [
        dict(gid=1, title='(C101) [Studio (Aoi)] Ｂｌｕｅ Ｇａｒｄｅｎ Vol. ２ [Digital]'),
        dict(gid=2, title='[Studio (Aoi)] Blue Garden Ch. 1 (English)', titleJpn='[庭園 (あおい)] 青い庭 第１話'),
        dict(gid=3, title='[庭園 (アオイ)] 青い庭 第3巻 [中文]'),
        dict(gid=4, title='[Studio (Bob)] Blue Garden #5'),
        dict(gid=5, title='[Studio (Aoi)] Same author, different story 📚'),
        dict(gid=6, title='[青] 蓝色庭院 第0话 [汉化]'),
        dict(gid=7, title='[Aoi] Aoi Niwa 4 | 青い庭 第4話')
    ]


class IndexTest(unittest.TestCase):
    def test_bilingual_candidates_and_conflicts_are_only_hints(self):
        records = library()
        index = SeriesIndex(records)
        self.assertEqual([1, 2, 3, 4, 7], [r['gid'] for r in index.lookup('titles', '青い庭')])
        self.assertEqual([1, 2, 5, 7], [r['gid'] for r in index.lookup('authors', 'AOI')])
        self.assertEqual([1, 2, 4, 5], [r['gid'] for r in index.lookup('circles', 'Ｓｔｕｄｉｏ')])
        candidates = {r['gid']: r['reasons'] for r in index.candidates(1)}
        self.assertEqual(['title', 'author', 'circle'], candidates[2])
        self.assertIn('alias', candidates[3])
        self.assertIn('authorConflict', candidates[4])
        self.assertNotIn(5, candidates)
        self.assertNotIn(6, candidates)
        self.assertEqual(1, len(index.summaries()))
        self.assertEqual(4, index.hint(1)['relatedCount'])
        self.assertEqual(library(), records)
        self.assertEqual(list(range(1, 8)), o.build(records, {'series': []})['gidOrder'])

    def test_explicit_aliases_and_credits(self):
        aliases = dict(titles=[['青い庭', '蓝色庭院']], authors=[['あおい', 'Aoi', '青']],
                       circles=[['Studio', '庭園']])
        index = SeriesIndex(library(), aliases)
        results = {r['gid']: r['reasons'] for r in index.candidates(1)}
        self.assertEqual(['alias', 'author', 'circle'], results[3])
        self.assertEqual(['alias', 'author'], results[6])
        self.assertEqual(6, len(index.lookup('titles', '蓝色庭院')))
        for bad in ({'titles': ['wrong']}, {'authors': [['x', '']]}, {'other': []}):
            with self.assertRaises(ValueError):
                SeriesIndex(library(), bad)
        with self.assertRaisesRegex(ValueError, 'unknown GID'):
            index.candidates(10)

    def test_large_bucket_is_bounded_and_preview_has_one_static_page(self):
        rows = o.normalize([dict(gid=i, title=f'[Creator] One story {i}') for i in range(1, 5001)])
        index = SeriesIndex(rows)
        self.assertEqual(1, len(index.summaries()))
        self.assertEqual(4999, index.hint(10)['relatedCount'])
        self.assertTrue(index.hint(10)['broadMatch'])
        self.assertEqual(3, len(index.hint(10)['sampleGids']))
        page = o.bounded_page(index.candidates(5), 5000, 0, 40, 1000)
        self.assertEqual(4999, page['matchedCount'])
        self.assertLessEqual(len(o.canonical(page))+2, 1000)
        self.assertNotIn(5, [r['gid'] for r in page['items']])
        plan = o.build(rows, {'series': []})
        html = o.review_html(plan)
        self.assertEqual(50, html.count('<article>'))
        embedded = html.split('<script id="data" type="application/json">')[1].split('</script>')[0]
        self.assertEqual(plan, json.loads(embedded))


class ReviewTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        self.run_dir = self.folder / 'run'
        self.catalog = self.run_dir / 'catalog.json'
        self.progress = self.run_dir / private.PROGRESS
        o.write(self.folder / 'input.json', library())
        self.call('catalog', '--json', self.folder/'input.json', '--out', self.run_dir)
        self.review = ('titles', '--catalog', self.catalog, '--progress', '--limit', 3)
        self.preview = ('build', '--catalog', self.catalog, '--groups', self.progress, '--out', self.folder/'preview')

    def call(self, *args):
        with patch.object(sys, 'argv', ['organize', *map(str, args)]):
            return o.run(o.parse_args())

    def test_resume_exactly_once_and_full_build(self):
        first = self.call(*self.review)
        self.assertEqual(first, self.call(*self.review))
        self.assertEqual(0, o.read(self.progress)['reviewedCount'])
        self.assertEqual(4, first['items'][0]['relatedCount'])
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            self.call(*self.preview)
        groups = self.folder/'groups.json'
        o.write(groups, dict(series=[dict(name='Test', members=[dict(gid=1, order=2), dict(gid=2, order=1)])],
                             questions=['Check other editions']))
        second = self.call(*self.review, '--reviewed', first['batchId'], '--groups', groups)
        self.assertEqual(3, second['offset'])
        self.assertEqual(second, self.call(*self.review))
        with self.assertRaisesRegex(ValueError, 'batchId'):
            self.call(*self.review, '--reviewed', first['batchId'])
        last = self.call(*self.review, '--reviewed', second['batchId'])
        self.assertIsNone(last['nextOffset'])
        self.assertIsNotNone(last['batchId'])
        self.assertEqual(6, o.read(self.progress)['reviewedCount'])
        done = self.call(*self.review, '--reviewed', last['batchId'])
        self.assertIsNone(done['batchId'])
        self.assertEqual([], done['items'])
        self.assertEqual(['Check other editions'], o.read(self.progress)['questions'])
        self.call(*self.preview)
        plan = o.read(self.folder/'preview/order.json')
        self.assertEqual([2, 1, 3, 4, 5, 6, 7], plan['gidOrder'])
        self.assertFalse(plan['confirmed'])

    def test_failed_decision_or_replace_keeps_checkpoint(self):
        first = self.call(*self.review)
        decision = self.folder/'bad.json'
        o.write(decision, dict(series=[dict(name='Bad', members=[1, 1])]))
        args = (*self.review, '--reviewed', first['batchId'])
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            self.call(*args, '--groups', decision)
        with patch('private_files.os.replace', side_effect=OSError('interrupted')):
            with self.assertRaisesRegex(OSError, 'interrupted'):
                self.call(*args)
        self.assertEqual(first, self.call(*self.review))
        self.assertEqual([], list(self.run_dir.glob('*.tmp')))
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            self.call('cleanup', '--dir', self.run_dir, '--finish')
        self.assertTrue(self.progress.exists())

    def test_small_updates_survive_resume_and_validate_across_batches(self):
        state = dict(series=[], questions=['pending'])
        a = dict(name='A', members=[1, 2])
        b = dict(name='B', members=[3, 4])
        for update in (a, b, dict(name='A', members=[1, 2, 5])):
            o.save_decisions(state, library(), dict(updateSeries=[update]))
        self.assertEqual([[1, 2, 5], [3, 4]], [s['members'] for s in state['series']])
        self.assertEqual(['pending'], state['questions'])
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            o.save_decisions(state, library(), dict(updateSeries=[dict(name='B', members=[5])]))
        self.assertEqual(b, state['series'][1])

    def test_long_titles_can_resume_with_a_larger_page_budget(self):
        catalog = self.folder/'long'/'catalog.json'
        o.write(catalog, [dict(gid=1, title='short'), dict(gid=2, title='長' * 1500)])
        args = ('titles', '--catalog', catalog, '--progress')
        first = self.call(*args, '--max-chars', '1000')
        with self.assertRaisesRegex(ValueError, 'GID 2'):
            self.call(*args, '--max-chars', '1000', '--reviewed', first['batchId'])
        second = self.call(*args, '--max-chars', '3000')
        self.assertEqual(1, second['offset'])
        self.assertEqual('長' * 1500, second['items'][0]['title'])

    def test_scope_order_and_corruption(self):
        self.call(*self.review)
        alias = self.folder/'aliases.json'
        o.write(alias, {'authors': [['Aoi', '青']]})
        for args in (('--query', 'x'), ('--previous', self.catalog), ('--aliases', alias), ('--offset', '3')):
            with self.assertRaises(ValueError):
                self.call(*self.review, *args)
        original = self.catalog.read_bytes()
        rows = o.read(self.catalog)['items']
        rows[0]['originalPosition'], rows[1]['originalPosition'] = 2, 1
        self.catalog.write_text(o.canonical(rows), encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'order changed'):
            self.call(*self.review)
        self.catalog.write_bytes(original)
        state = o.read(self.progress)
        state['reviewedCount'] = 200
        self.progress.write_text(o.canonical(state), encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'damaged'):
            self.call(*self.review)

    def test_filtered_completion_does_not_mean_full_review(self):
        args = (*self.review, '--query', 'different story')
        page = self.call(*args)
        self.assertEqual(1, page['matchedCount'])
        self.call(*args, '--reviewed', page['batchId'])
        with self.assertRaisesRegex(ValueError, 'filtered'):
            self.call(*self.preview)

    def test_cleanup_scope_and_modified_file(self):
        done = self.call('titles', '--catalog', self.catalog, '--progress')
        self.call('titles', '--catalog', self.catalog, '--progress', '--reviewed', done['batchId'])
        self.call(*self.preview)
        for name in ['backup.db', 'sorted.db', 'eh.db-wal', 'confirmed.json', 'notes.txt']:
            (self.run_dir/name).write_bytes(b'keep')
        dry = self.call('cleanup', '--dir', self.run_dir)
        self.assertFalse(dry['removed'])
        self.assertTrue(self.catalog.exists())
        self.call('cleanup', '--dir', self.run_dir, '--finish')
        self.assertEqual({'backup.db', 'sorted.db', 'eh.db-wal', 'confirmed.json', 'notes.txt'},
                         {p.name for p in self.run_dir.iterdir()})
        self.assertTrue((self.folder/'input.json').exists())
        preview = self.folder / 'preview'
        (preview/'review.html').write_bytes(b'modified')
        with self.assertRaisesRegex(ValueError, 'modified'):
            self.call('cleanup', '--dir', preview, '--finish')
        self.assertTrue((preview/'order.json').exists())
        (preview/private.MANIFEST).write_text(json.dumps(dict(format='ehviewer-generated-v1',
                                                             files={'../input.json': ''})))
        with self.assertRaisesRegex(ValueError, 'unrecognized'):
            self.call('cleanup', '--dir', preview, '--finish')
        self.assertTrue((self.folder/'input.json').exists())

    def test_cli_utf8_and_bounded_lookup(self):
        def cli(*args, data=None):
            result = subprocess.run([sys.executable, '-B', o.__file__, *map(str, args)],
                                    capture_output=True, input=data, timeout=20)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertLessEqual(len(result.stdout.decode('utf-8')), 6000)
            return json.loads(result.stdout)
        candidates = cli('candidates', '--catalog', self.catalog, '--gid', 1, '--limit', 2)
        self.assertEqual(4, candidates['matchedCount'])
        self.assertEqual(2, candidates['nextOffset'])
        self.assertEqual(1, cli('candidates', '--catalog', self.catalog)['matchedCount'])
        args = ['titles', '--catalog', self.catalog, '--progress']
        first = cli(*args)
        self.assertIn('📚', first['items'][4]['title'])
        final = cli(*args, '--reviewed', first['batchId'], '--groups', '-',
                    data=o.canonical(dict(series=[], questions=['合成疑点'])).encode('utf-8'))
        self.assertIsNone(final['batchId'])
        self.assertEqual(['合成疑点'], o.read(self.progress)['questions'])


class PrivacyTest(unittest.TestCase):
    def test_failed_generation_cleans_only_new_partial_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp)
            (p/'review.html').write_bytes(b'original')
            with self.assertRaises(FileExistsError):
                private.write_outputs(p, {'order.json': 'temporary', 'review.html': 'new'})
            self.assertEqual(b'original', (p/'review.html').read_bytes())
            self.assertFalse((p/'order.json').exists())
            self.assertFalse((p/private.MANIFEST).exists())

    def test_git_paths_require_both_checks_before_writing(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root/'.git').mkdir()
            name = '.private/ehviewer-organize/20260101-120000/run/catalog.json'
            with self.assertRaisesRegex(ValueError, 'private'):
                private.check_paths(root/'public/catalog.json')
            def success(stdout):
                return subprocess.CompletedProcess([], 0, stdout=stdout)
            for ignored, tracked in [(b'', b''), (name.encode()+b'\0', b'file\0')]:
                with patch('private_files.subprocess.run', side_effect=[success(ignored), success(tracked)]):
                    with self.assertRaisesRegex(ValueError, 'untracked'):
                        private.check_paths(root/name)
            self.assertFalse((root/name).exists())


if __name__ == '__main__':
    unittest.main()
