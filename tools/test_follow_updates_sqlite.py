"""Run production follow-history and unread snapshot SQL against host SQLite.

This validates SQL and upgrade wiring, not Android SQLiteDatabase execution.
"""
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import re
import sqlite3
import tempfile
from threading import Event
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/hippo/ehviewer'
SCHEMA = (JAVA / 'subscription/SubscriptionSchema.java').read_text(encoding='utf-8')
REPOSITORY = (JAVA / 'subscription/LocalFollowUpdatesRepository.java').read_text(encoding='utf-8')
LOCAL_FOLLOW = (JAVA / 'subscription/LocalFollowRepository.java').read_text(encoding='utf-8')


def constant(source, name):
    match = re.search(r'\bString\s+' + name + r'\s*=\s*(.*?);\s*\n', source, re.S)
    if not match:
        raise AssertionError(f'Missing production SQL constant: {name}')
    return ''.join(json.loads(part) for part in re.findall(r'"(?:\\.|[^"\\])*"', match[1]))


FOLLOW = 'LOCAL_FOLLOW'
BOOKMARK = 'QUICK_SEARCH'


class FollowUpdatesSqliteTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.addCleanup(self.db.close)
        self.db.execute(constant(SCHEMA, 'CREATE_FOLLOW_UPDATES_TABLE'))
        self.db.execute(constant(SCHEMA, 'CREATE_FOLLOW_UPDATES_INDEX'))
        self.db.executescript("""
            CREATE TABLE LOCAL_UNREAD_GALLERY(SOURCE_TYPE TEXT, SOURCE_KEY TEXT, GID INTEGER,
                DETECTED_AT INTEGER, PRIMARY KEY(SOURCE_TYPE,SOURCE_KEY,GID));
            CREATE TABLE LOCAL_UPDATE_STATE(SOURCE_TYPE TEXT, SOURCE_KEY TEXT, QUERY_SIGNATURE TEXT,
                COUNT INTEGER, COUNT_STATE TEXT, CHECKED_AT INTEGER, ERROR TEXT);
        """)

    def upgrade(self):
        # Run the same ordered statements as the v15-to-v16 upgrade.
        body = SCHEMA.split('void upgradeToV16(SQLiteDatabase db)', 1)[1].split('}', 1)[0]
        with self.db:
            for name in re.findall(r'db.execSQL\((\w+)\)', body):
                self.db.execute(constant(SCHEMA, name))

    def add(self, tag, gid, when, source=FOLLOW):
        self.db.execute('INSERT OR IGNORE INTO LOCAL_UNREAD_GALLERY VALUES (?,?,?,?)',
                        (source, tag, gid, when))

    def state(self, tag, count, mode='EXACT', source=FOLLOW):
        self.db.execute('INSERT INTO LOCAL_UPDATE_STATE VALUES(?,?,?,?,?,123,?)',
                        (source, tag, 'query', count, mode, ''))

    def page(self, limit=50):
        return self.db.execute(constant(REPOSITORY, 'LIST_SQL'), (limit,)).fetchall()

    def metadata(self, gid, title):
        self.db.execute(constant(REPOSITORY, 'SAVE_METADATA_SQL'), (title, gid))

    def open_tag(self, tag, batch):
        self.db.execute(constant(LOCAL_FOLLOW, 'CLEAR_ENTERED_BATCH_SQL'), (FOLLOW, tag, batch))

    def open_detail(self, gid):
        with self.db:
            self.db.execute(constant(REPOSITORY, 'RECOUNT_GID_SQL'), (gid, gid))
            self.db.execute(constant(REPOSITORY, 'READ_GID_SQL'), (gid,))

    def clear(self):
        with self.db:
            self.db.execute(constant(REPOSITORY, 'CLEAR_UNREAD_SQL'), (FOLLOW,))
            self.db.execute(constant(REPOSITORY, 'CLEAR_COUNTS_SQL'), (FOLLOW,))

    def test_existing_relations_win_over_old_read_state_and_historical_tags(self):
        self.add('artist:a', 42, 20)
        self.add('artist:b', 43, 25)
        self.add('artist:a', 99, 23, BOOKMARK)
        self.state('artist:a', 20, 'LOWER_BOUND')
        self.state('artist:a', 7, 'LOWER_BOUND', BOOKMARK)
        self.db.executemany('INSERT INTO LOCAL_FOLLOW_UPDATES VALUES(?,?,?,?,?)', [
            (42, 10, 18, 'existing', '["artist:a","artist:gone"]'), (99, 12, 0, 'orphan', '[]')])
        self.upgrade()
        self.upgrade()
        self.assertEqual([(43, '', 'artist:b'), (42, 'existing', 'artist:a')], self.page())
        self.assertEqual([(1, 'EXACT', 123), (7, 'LOWER_BOUND', 123)], self.db.execute(
            'SELECT COUNT,COUNT_STATE,CHECKED_AT FROM LOCAL_UPDATE_STATE ORDER BY SOURCE_TYPE').fetchall())
        self.metadata(43, 'recovered')
        self.metadata(99, 'must not resurrect')
        self.assertEqual([(43, 'recovered', 'artist:b'), (42, 'existing', 'artist:a')], self.page())

    def test_failed_migration_retries_without_losing_existing_data(self):
        self.add('artist:a', 42, 3)
        self.state('artist:a', 20, 'LOWER_BOUND')
        self.db.execute("INSERT INTO LOCAL_FOLLOW_UPDATES VALUES(99,10,0,'old','[]')")
        self.db.execute("""CREATE TRIGGER fail_migration BEFORE UPDATE ON LOCAL_UPDATE_STATE
                           BEGIN SELECT RAISE(ABORT, 'injected'); END""")
        self.db.commit()
        with self.assertRaises(sqlite3.IntegrityError):
            self.upgrade()
        self.assertEqual([(99,)], self.db.execute('SELECT GID FROM LOCAL_FOLLOW_UPDATES').fetchall())
        self.db.execute('DROP TRIGGER fail_migration')
        self.upgrade()
        self.assertEqual([(42, '', 'artist:a')], self.page())

    def test_author_open_only_clears_entered_batch_and_preserves_coauthor(self):
        self.upgrade()
        self.add('artist:a', 42, 1)
        self.add('artist:b', 42, 2)
        self.add('artist:a', 43, 3)
        self.add('artist:a', 42, 4, BOOKMARK)
        snapshot = self.db.execute(constant(LOCAL_FOLLOW, 'ARTIST_UNREAD_SNAPSHOT_SQL'),
                                   (FOLLOW, 'artist:a')).fetchall()
        self.assertEqual({42, 43}, {gid for _, gid in snapshot})
        self.add('artist:a', 44, 5)
        self.open_tag('artist:a', max(row for row, _ in snapshot))
        self.assertEqual([(44, '', 'artist:a'), (42, '', 'artist:b')], self.page())
        self.open_tag('artist:b', 100)
        self.assertEqual([(44, '', 'artist:a')], self.page())
        self.assertEqual(1, self.db.execute('SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY '
                                            'WHERE SOURCE_TYPE=?', (BOOKMARK,)).fetchone()[0])

    def test_open_detail_decrements_all_and_only_still_unread_follows(self):
        self.upgrade()
        self.add('artist:a', 42, 1)
        self.add('group:b', 42, 2)
        self.add('group:b', 43, 3)
        self.add('group:b', 42, 4, BOOKMARK)
        self.state('artist:a', 1)
        self.state('group:b', 2, 'PARTIAL')
        self.state('group:b', 1, source=BOOKMARK)
        self.open_detail(42)
        self.open_detail(42)
        self.metadata(42, 'old scan page')
        self.assertEqual([(43, '', 'group:b')], self.page())
        self.assertEqual([(0, 'EXACT'), (1, 'PARTIAL'), (1, 'EXACT')], self.db.execute(
            'SELECT COUNT,COUNT_STATE FROM LOCAL_UPDATE_STATE ORDER BY SOURCE_TYPE,SOURCE_KEY').fetchall())

    def test_download_clears_only_artists_and_badge_counts_actual_rows_even_when_partial(self):
        self.upgrade()
        self.state('artist:a', 99, 'PARTIAL')
        self.state('group:b', 1)
        self.add('artist:a', 42, 5, BOOKMARK)
        for gid in range(22, 43):
            self.add('artist:a', gid, gid)
        self.add('group:b', 42, 5)
        def badge(tag):
            return self.db.execute(constant(LOCAL_FOLLOW, 'FOLLOW_BADGE_SQL'),
                                   (FOLLOW, tag, FOLLOW, tag, 'query')).fetchone()[0]
        self.assertEqual(21, badge('artist:a'))
        with self.db:
            self.db.execute(constant(LOCAL_FOLLOW, 'RECOUNT_DOWNLOADED_ARTISTS_SQL'),
                            (42, FOLLOW, 'query', FOLLOW, 42))
            self.db.execute(constant(LOCAL_FOLLOW, 'DELETE_DOWNLOADED_ARTISTS_SQL'), (FOLLOW, 42))
        self.assertEqual(20, badge('artist:a'))
        self.assertEqual(1, badge('group:b'))
        self.assertEqual([(42, '', 'group:b')], [row for row in self.page() if row[0] == 42])
        self.assertEqual(1, self.db.execute("SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY "
                                            "WHERE SOURCE_TYPE=?", (BOOKMARK,)).fetchone()[0])

    def test_missing_legacy_state_still_has_a_badge_and_gid_card(self):
        self.add('artist:a', 42, 10)
        self.upgrade()
        count, checked = self.db.execute(constant(LOCAL_FOLLOW, 'FOLLOW_BADGE_SQL'),
                                         (FOLLOW, 'artist:a', FOLLOW, 'artist:a', 'query')).fetchone()
        self.assertEqual((1, None), (count, checked))
        self.assertEqual([(42, '', 'artist:a')], self.page())

    def test_more_than_one_thousand_and_twenty_one_and_stable_paging(self):
        self.upgrade()
        for gid in range(1, 1102):
            self.add('artist:a', gid, gid // 8)
            self.add('artist:a', gid, gid // 8)
        self.add('artist:b', 1101, 5000)
        page = self.page()
        self.assertEqual([(1101, '', 'artist:a'), (1101, '', 'artist:b')], page[:2])
        self.assertEqual(50, len({row[0] for row in page}))
        full = self.page(2000)
        self.assertEqual(list(range(1101, 0, -1)), list(dict.fromkeys(row[0] for row in full)))
        self.assertEqual(1100, self.db.execute(constant(REPOSITORY, 'ANCHOR_POSITION_SQL'), (1,)).fetchone()[0])
        self.open_detail(1101)
        self.assertEqual(1100, len(self.page(2000)))

    def test_clear_empty_residual_count_and_subsequent_scan(self):
        self.upgrade()
        self.state('artist:a', 20, 'LOWER_BOUND')
        self.add('artist:a', 1, 1, BOOKMARK)
        self.clear()
        self.assertEqual((0, 'EXACT'), self.db.execute('SELECT COUNT,COUNT_STATE FROM LOCAL_UPDATE_STATE').fetchone())
        self.add('artist:a', 2, 2)
        self.clear()
        self.metadata(2, 'old')
        self.assertEqual([], self.page())
        self.add('artist:a', 3, 3)
        self.metadata(3, 'new')
        self.assertEqual([(3, 'new', 'artist:a')], self.page())

    def test_late_author_clear_waits_for_scan_and_keeps_new_batch(self):
        self.upgrade()
        self.add('artist:a', 41, 1)
        self.db.commit()
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'synthetic.db'
            scan = sqlite3.connect(path)
            try:
                self.db.backup(scan)
                batch, = scan.execute('SELECT MAX(rowid) FROM LOCAL_UNREAD_GALLERY').fetchone()
                scan.execute('BEGIN IMMEDIATE')
                scan.execute('INSERT INTO LOCAL_UNREAD_GALLERY VALUES(?,?,?,?)',
                             (FOLLOW, 'artist:a', 42, 2))
                started = Event()

                def finish_author_open():
                    other = sqlite3.connect(path)
                    try:
                        with other:
                            started.set()
                            other.execute(constant(LOCAL_FOLLOW, 'CLEAR_ENTERED_BATCH_SQL'),
                                          (FOLLOW, 'artist:a', batch))
                    finally:
                        other.close()

                with ThreadPoolExecutor(max_workers=1) as pool:
                    pending = pool.submit(finish_author_open)
                    self.assertTrue(started.wait(timeout=5))
                    scan.commit()
                    pending.result(timeout=5)
                self.assertEqual([(42, '', 'artist:a')], scan.execute(
                    constant(REPOSITORY, 'LIST_SQL'), (50,)).fetchall())
                self.assertEqual(1, scan.execute(constant(LOCAL_FOLLOW, 'FOLLOW_BADGE_SQL'),
                                 (FOLLOW, 'artist:a', FOLLOW, 'artist:a', 'query')).fetchone()[0])
            finally:
                scan.close()

    def test_scan_failure_rolls_back_relations_metadata_and_checkpoint(self):
        self.upgrade()
        self.db.execute('CREATE TABLE FEED_CHECKPOINT(TOP INTEGER)')
        self.db.execute('INSERT INTO FEED_CHECKPOINT VALUES(1)')
        self.db.commit()
        with self.assertRaises(sqlite3.OperationalError), self.db:
            self.add('artist:a', 2, 2)
            self.metadata(2, 'new')
            self.db.execute('UPDATE FEED_CHECKPOINT SET TOP=2')
            self.db.execute('INSERT INTO missing_table VALUES(1)')
        self.assertEqual([], self.page())
        self.assertEqual(1, self.db.execute('SELECT TOP FROM FEED_CHECKPOINT').fetchone()[0])

    def test_failed_clear_is_atomic_including_trigger_cleanup(self):
        self.upgrade()
        self.add('artist:a', 1, 1)
        self.metadata(1, 'preserved')
        self.state('artist:a', 1)
        self.db.commit()
        self.db.execute("""CREATE TRIGGER fail_count BEFORE UPDATE ON LOCAL_UPDATE_STATE
                        BEGIN SELECT RAISE(ABORT,'injected'); END""")
        with self.assertRaises(sqlite3.IntegrityError):
            self.clear()
        self.assertEqual([(1, 'preserved', 'artist:a')], self.page())

    def test_app_and_import_use_migration_and_only_full_detail_marks_read(self):
        ehdb = (JAVA / 'EhDB.java').read_text(encoding='utf-8')
        self.assertRegex(ehdb, r'case 15:[^\n]*\n\s*SubscriptionSchema.upgradeToV16\(db\)')
        self.assertGreaterEqual(ehdb.count('upgradeDB(db, oldVersion)'), 2)
        self.assertNotIn('LOCAL_FOLLOW_UPDATES', ehdb)
        scene = (JAVA / 'ui/scene/gallery/detail/GalleryDetailScene.java').read_text(encoding='utf-8')
        callback = scene.split('private void markFollowUpdateReadIfVisible()', 1)[1].split('public void', 1)[0]
        self.assertIn('!isResumed() || mGalleryDetail == null', callback)
        self.assertIn('markReadIfExists(gid)', callback)


if __name__ == '__main__':
    unittest.main(verbosity=2)
