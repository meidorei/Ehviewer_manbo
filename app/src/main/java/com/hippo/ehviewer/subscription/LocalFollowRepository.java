package com.hippo.ehviewer.subscription;

import android.database.Cursor;

import com.hippo.ehviewer.EhDB;

import org.greenrobot.greendao.database.Database;
import org.greenrobot.greendao.database.DatabaseStatement;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.dao.QuickSearch;

/** Device-global local follows. Server Watched tags never enter this repository. */
public final class LocalFollowRepository {
    public static final String SOURCE_FOLLOW = "LOCAL_FOLLOW";
    public static final String SOURCE_BOOKMARK = "QUICK_SEARCH";
    public static final String CHECKPOINT_FOLLOW = "LOCAL_FOLLOW_SYNC";
    public static final String CHECKPOINT_BOOKMARK = "BOOKMARK_SYNC";
    public static final String CHECKPOINT_FOLLOW_OPEN = "LOCAL_FOLLOW_OPEN";
    public static final String CHECKPOINT_BOOKMARK_OPEN = "BOOKMARK_OPEN";
    private static final String SHARED_OPEN_ACCOUNT = "shared";
    static final String FOLLOW_BADGE_SQL =
            "SELECT (SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?)," +
                    "(SELECT CHECKED_AT FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=?)";
    static final String ARTIST_UNREAD_SNAPSHOT_SQL =
            "SELECT rowid,GID FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?";
    static final String RECOUNT_DOWNLOADED_ARTISTS_SQL =
            "UPDATE LOCAL_UPDATE_STATE SET COUNT=(" +
                    "SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY u " +
                    "WHERE u.SOURCE_TYPE=LOCAL_UPDATE_STATE.SOURCE_TYPE " +
                    "AND u.SOURCE_KEY=LOCAL_UPDATE_STATE.SOURCE_KEY AND u.GID<>?) " +
                    "WHERE SOURCE_TYPE=? AND QUERY_SIGNATURE=? AND SOURCE_KEY IN (" +
                    "SELECT SOURCE_KEY FROM LOCAL_UNREAD_GALLERY WHERE " +
                    "SOURCE_TYPE=? AND SOURCE_KEY LIKE 'artist:%' AND GID=?)";
    static final String DELETE_DOWNLOADED_ARTISTS_SQL =
            "DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY LIKE 'artist:%' AND GID=?";
    static final String CLEAR_ENTERED_BATCH_SQL =
            "DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND rowid<=?";
    static final String READ_BOOKMARK_SYNC_BOUNDARY_SQL =
            "SELECT \"CURRENT_TIME\",CURRENT_GIDS FROM FEED_CHECKPOINT " +
                    "WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=? " +
                    "AND \"CURRENT_TIME\">0 ORDER BY UPDATED_AT DESC LIMIT 1";
    public static final String FIXED_CHINESE_SIGNATURE =
            QuerySignatureFactory.create("language:chinese$", true);
    private static final LocalFollowRepository INSTANCE = new LocalFollowRepository();

    private LocalFollowRepository() {}

    public static LocalFollowRepository getInstance() {
        return INSTANCE;
    }

    public List<String> getAll() {
        return getAll(EhDB.getDatabase());
    }

    private List<String> getAll(Database db) {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(
                "SELECT TAG_NAME FROM LOCAL_FOLLOW_TAG ORDER BY TAG_NAME", null)) {
            while (cursor.moveToNext()) result.add(cursor.getString(0));
        }
        return Collections.unmodifiableList(result);
    }

    // A queue ID survives completion and changes on re-enrollment. Resetting the
    // queue is exclusive with scans; older tags without a queue use generation zero.
    private static final String FOLLOW_GENERATIONS_SQL =
            "SELECT f.TAG_NAME,COALESCE(q._id,0) FROM LOCAL_FOLLOW_TAG f " +
                    "LEFT JOIN LOCAL_BASELINE_QUEUE q ON q.SOURCE_TYPE='LOCAL_FOLLOW' AND q.SOURCE_KEY=f.TAG_NAME";

    Map<String, Long> followGenerations() {
        Map<String, Long> result = new LinkedHashMap<>();
        try (Cursor c = EhDB.getDatabase().rawQuery(FOLLOW_GENERATIONS_SQL + " ORDER BY f.TAG_NAME", null)) {
            while (c.moveToNext()) result.put(c.getString(0), c.getLong(1));
        }
        return result;
    }

    private boolean currentEnrollment(Database db, String tag, Long expected) {
        try (Cursor c = db.rawQuery(FOLLOW_GENERATIONS_SQL + " WHERE f.TAG_NAME=?", new String[]{tag})) {
            return c.moveToFirst() && (expected == null || c.getLong(1) == expected);
        }
    }

    public Set<String> getSet() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(getAll()));
    }

    public boolean contains(String rawTag) {
        String tag = SubscriptionRepository.normalizeTagName(rawTag);
        if (tag.isEmpty()) return false;
        try (Cursor cursor = EhDB.getDatabase().rawQuery(
                "SELECT 1 FROM LOCAL_FOLLOW_TAG WHERE TAG_NAME=? LIMIT 1",
                new String[]{tag})) {
            return cursor.moveToFirst();
        }
    }

    public boolean add(String rawTag) {
        String tag = SubscriptionRepository.normalizeTagName(rawTag);
        if (!LocalFollowJson.isValidStandardTag(tag)) return false;
        Database db = EhDB.getDatabase();
        long now = System.currentTimeMillis();
        boolean inserted = false;
        db.beginTransaction();
        try {
            db.execSQL("INSERT INTO LOCAL_FOLLOW_TAG(TAG_NAME,ADDED_AT,LAST_CHECKED_AT) VALUES(?,?,0)",
                    new Object[]{tag, now});
            initializeFollowBaseline(tag, now, LocalBaselineQueue.METHOD_FOLLOW_TAG,
                    batchKey("follow", now));
            db.setTransactionSuccessful();
            inserted = true;
        } catch (RuntimeException duplicate) {
            inserted = false;
        } finally {
            db.endTransaction();
        }
        if (inserted) SubscriptionSnapshot.refreshFromDatabase();
        return inserted;
    }

    public void remove(String rawTag) {
        String tag = SubscriptionRepository.normalizeTagName(rawTag);
        if (tag.isEmpty()) return;
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            deleteFollowData(db, tag);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        SubscriptionSnapshot.refreshFromDatabase();
    }

    static void deleteFollowData(Database db, String tag) {
        db.execSQL("DELETE FROM LOCAL_FOLLOW_TAG WHERE TAG_NAME=?", new Object[]{tag});
        db.execSQL("DELETE FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new Object[]{SOURCE_FOLLOW, tag});
        db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new Object[]{SOURCE_FOLLOW, tag});
        db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE " +
                    "(SOURCE_TYPE LIKE 'LOCAL_FOLLOW%' OR SOURCE_TYPE='SUBSCRIPTION_TAG_SEEN') " +
                    "AND SOURCE_KEY=?",
                new Object[]{tag});
        db.execSQL("DELETE FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new Object[]{SOURCE_FOLLOW, tag});
    }

    public ImportResult importTags(Set<String> incoming, boolean replace) {
        Database db = EhDB.getDatabase();
        Set<String> existing = new LinkedHashSet<>(getAll());
        int before = existing.size();
        Set<String> added = new LinkedHashSet<>(incoming);
        added.removeAll(existing);
        db.beginTransaction();
        try {
            if (replace) {
                for (String old : existing) {
                    if (!incoming.contains(old)) {
                        deleteFollowData(db, old);
                    }
                }
            }
            long now = System.currentTimeMillis();
            String batch = batchKey("follow-import", now);
            for (String tag : added) {
                db.execSQL("INSERT INTO LOCAL_FOLLOW_TAG(TAG_NAME,ADDED_AT,LAST_CHECKED_AT) VALUES(?,?,0)",
                        new Object[]{tag, now});
                initializeFollowBaseline(tag, now, LocalBaselineQueue.METHOD_FOLLOW_GLOBAL,
                        batch);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        SubscriptionSnapshot.refreshFromDatabase();
        int after = getAll().size();
        return new ImportResult(before, after, replace, added.size());
    }

    /**
     * Initializes rows inserted by database restore without touching retained tags.
     * The caller may already own the surrounding database transaction.
     */
    public void initializeImportedFollowTags(Collection<String> tags, long addedAt) {
        if (tags == null || tags.isEmpty()) return;
        String batch = batchKey("follow-restore", addedAt);
        for (String raw : tags) {
            String tag = SubscriptionRepository.normalizeTagName(raw);
            if (!tag.isEmpty()) {
                initializeFollowBaseline(tag, addedAt,
                        LocalBaselineQueue.METHOD_FOLLOW_GLOBAL, batch);
            }
        }
    }

    /** Read the complete follow list and reset its floor in the same transaction. */
    int resetFollowBaselines(long resetAt) {
        return resetFollowBaselines(EhDB.getDatabase(), resetAt);
    }

    int resetFollowBaselines(Database db, long resetAt) {
        db.beginTransaction();
        try {
            List<String> tags = getAll(db);
            if (tags.isEmpty()) return 0;
            FeedBoundary floor = BaselineBoundaryPolicy.provisional(resetAt);
            SubscriptionRepository repository = SubscriptionRepository.getInstance();
            for (String tag : tags) {
                CheckpointKey key = FeedCheckpointKeys.followReset(tag, FIXED_CHINESE_SIGNATURE);
                FeedBoundary previous = repository.readStoredCheckpoint(db, key).current;
                FeedBoundary reset = LocalBaselineResetPolicy.newer(previous, floor);
                repository.establishCheckpoint(db, key, reset);
                advanceFollowOpenBoundary(db, tag, FIXED_CHINESE_SIGNATURE, reset);
                db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                        new Object[]{SOURCE_FOLLOW, tag});
                db.execSQL("INSERT OR IGNORE INTO LOCAL_UPDATE_STATE " +
                                "(SOURCE_TYPE,SOURCE_KEY,QUERY_SIGNATURE) VALUES(?,?,?)",
                        new Object[]{SOURCE_FOLLOW, tag, FIXED_CHINESE_SIGNATURE});
                // Reset is a local read action, not a successful network check.
                db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT=0,COUNT_STATE='EXACT',ERROR='' " +
                                "WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                        new Object[]{SOURCE_FOLLOW, tag});
            }
            db.execSQL("DELETE FROM LOCAL_FOLLOW_SCAN_GAP");
            db.execSQL("DELETE FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=?",
                    new Object[]{SOURCE_FOLLOW});
            db.execSQL("DELETE FROM LOCAL_GLOBAL_CURSOR WHERE JOB_TYPE=?",
                    new Object[]{LocalGlobalCursorStore.TYPE_FOLLOW});
            db.setTransactionSuccessful();
            return tags.size();
        } finally {
            db.endTransaction();
        }
    }

    /** Called only while LocalUpdateService holds the exclusive maintenance gate. */
    int resetBookmarkBaselines(long resetAt) {
        // Keep the existing EhDB -> transaction lock order used by bookmark edits/imports.
        synchronized (EhDB.class) {
            return resetBookmarkBaselines(EhDB.getDatabase(), EhDB.getAllQuickSearch(), resetAt);
        }
    }

    int resetBookmarkBaselines(Database db, List<QuickSearch> bookmarks, long resetAt) {
        if (bookmarks.isEmpty()) return 0;
        FeedBoundary floor = BaselineBoundaryPolicy.provisional(resetAt);
        SubscriptionRepository repository = SubscriptionRepository.getInstance();
        db.beginTransaction();
        try {
            for (QuickSearch bookmark : bookmarks) {
                BookmarkUpdatePolicy.Result policy = BookmarkUpdatePolicy.validate(bookmark);
                CheckpointKey key = FeedCheckpointKeys.bookmarkReset(
                        Long.toString(bookmark.id), policy.signature);
                db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE='BOOKMARK_RESET' " +
                                "AND SOURCE_KEY=? AND QUERY_SIGNATURE<>?",
                        new Object[]{key.sourceKey, key.querySignature});
                FeedBoundary previous = repository.readCheckpoint(db, key).current;
                repository.establishCheckpoint(db, key,
                        LocalBaselineResetPolicy.newer(previous, floor));
            }
            db.execSQL("DELETE FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=?",
                    new Object[]{SOURCE_BOOKMARK});
            db.execSQL("DELETE FROM LOCAL_GLOBAL_CURSOR WHERE JOB_TYPE=?",
                    new Object[]{LocalGlobalCursorStore.TYPE_BOOKMARK});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return bookmarks.size();
    }

    public void initializeBookmark(QuickSearch search, long addedAt) {
        BookmarkUpdatePolicy.Result policy = BookmarkUpdatePolicy.resolve(search);
        if (search == null || search.id == null || policy.signature.isEmpty()) return;
        String key = Long.toString(search.id);
        if (!policy.supported) {
            markError(SOURCE_BOOKMARK, key, policy.signature, policy.error);
            return;
        }
        writeProvisionalState(SOURCE_BOOKMARK, key, policy.signature, addedAt);
        LocalBaselineQueue.enqueue(batchKey("bookmark", addedAt), SOURCE_BOOKMARK, key,
                policy.signature, LocalBaselineQueue.METHOD_BOOKMARK, addedAt);
    }

    private void initializeFollowBaseline(String tag, long addedAt, String method,
                                          String batch) {
        writeProvisionalState(SOURCE_FOLLOW, tag, FIXED_CHINESE_SIGNATURE, addedAt);
        LocalBaselineQueue.enqueue(batch, SOURCE_FOLLOW, tag, FIXED_CHINESE_SIGNATURE,
                method, addedAt);
    }

    private static String batchKey(String prefix, long now) {
        return prefix + '-' + now + '-' + System.nanoTime();
    }

    public TagUpdateState readState(String sourceType, String sourceKey, String signature) {
        return readState(EhDB.getDatabase(), sourceType, sourceKey, signature);
    }

    TagUpdateState readState(Database db, String sourceType, String sourceKey, String signature) {
        if (SOURCE_FOLLOW.equals(sourceType)) {
            try (Cursor cursor = db.rawQuery(FOLLOW_BADGE_SQL,
                    new String[]{sourceType, sourceKey, sourceType, sourceKey, signature})) {
                cursor.moveToFirst();
                return new TagUpdateState(sourceKey, cursor.getInt(0), TagUpdateState.State.EXACT, cursor.getLong(1));
            }
        }
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT,COUNT_STATE,CHECKED_AT FROM LOCAL_UPDATE_STATE " +
                        "WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=?",
                new String[]{sourceType, sourceKey, signature})) {
            if (!cursor.moveToFirst()) {
                return new TagUpdateState(sourceKey, 0, TagUpdateState.State.EXACT, 0);
            }
            return new TagUpdateState(sourceKey, cursor.getInt(0),
                    TagUpdateState.State.valueOf(cursor.getString(1)), cursor.getLong(2));
        }
    }

    /** Match readState's live follow count, including PARTIAL scans, in a single snapshot. */
    public Map<String, TagUpdateState> readFollowStates() {
        Map<String, TagUpdateState> states = new LinkedHashMap<>();
        try (Cursor c = EhDB.getDatabase().rawQuery(
                "SELECT f.TAG_NAME,COALESCE(u.n,0),COALESCE(s.CHECKED_AT,0) FROM LOCAL_FOLLOW_TAG f " +
                        "LEFT JOIN (SELECT SOURCE_KEY,COUNT(*) n FROM LOCAL_UNREAD_GALLERY " +
                        "WHERE SOURCE_TYPE='LOCAL_FOLLOW' GROUP BY SOURCE_KEY) u ON u.SOURCE_KEY=f.TAG_NAME " +
                        "LEFT JOIN LOCAL_UPDATE_STATE s ON s.SOURCE_TYPE='LOCAL_FOLLOW' " +
                        "AND s.SOURCE_KEY=f.TAG_NAME AND s.QUERY_SIGNATURE=? ORDER BY f.TAG_NAME",
                new String[]{FIXED_CHINESE_SIGNATURE})) {
            while (c.moveToNext()) {
                String tag = c.getString(0);
                states.put(tag, new TagUpdateState(tag, c.getInt(1), TagUpdateState.State.EXACT, c.getLong(2)));
            }
        }
        return states;
    }

    public Map<String, TagUpdateState> readBookmarkStates(Map<String, String> signatures) {
        if (signatures.isEmpty()) return Collections.emptyMap();
        Map<String, TagUpdateState> states = new LinkedHashMap<>();
        try (Cursor c = EhDB.getDatabase().rawQuery(
                "SELECT SOURCE_KEY,QUERY_SIGNATURE,COUNT,COUNT_STATE,CHECKED_AT " +
                        "FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=?", new String[]{SOURCE_BOOKMARK})) {
            while (c.moveToNext()) {
                String key = c.getString(0);
                if (c.getString(1).equals(signatures.get(key))) {
                    states.put(key, new TagUpdateState(key, c.getInt(2),
                            TagUpdateState.State.valueOf(c.getString(3)), c.getLong(4)));
                }
            }
        }
        return states;
    }

    public boolean hasIncompleteFollowScan() {
        try (Cursor cursor = EhDB.getDatabase().rawQuery(
                "SELECT 1 FROM LOCAL_FOLLOW_SCAN_GAP LIMIT 1", null)) {
            return cursor.moveToFirst();
        }
    }

    boolean hasFollowGap(CheckpointKey key) {
        try (Cursor c = EhDB.getDatabase().rawQuery(
                "SELECT 1 FROM LOCAL_FOLLOW_SCAN_GAP WHERE ACCOUNT_KEY=? AND TAG_NAME=?",
                new String[]{key.accountKey, key.sourceKey})) {
            return c.moveToFirst();
        }
    }

    private static void setFollowGap(Database db, CheckpointKey key, boolean incomplete) {
        String sql = incomplete ? "INSERT OR IGNORE INTO LOCAL_FOLLOW_SCAN_GAP(ACCOUNT_KEY,TAG_NAME) VALUES(?,?)"
                : "DELETE FROM LOCAL_FOLLOW_SCAN_GAP WHERE ACCOUNT_KEY=? AND TAG_NAME=?";
        db.execSQL(sql, new Object[]{key.accountKey, key.sourceKey});
    }

    public int countCapped(String sourceType) {
        if (SOURCE_FOLLOW.equals(sourceType)) {
            try (Cursor cursor = EhDB.getDatabase().rawQuery(
                    "SELECT COUNT(*) FROM (SELECT SOURCE_KEY FROM LOCAL_UNREAD_GALLERY " +
                            "WHERE SOURCE_TYPE=? GROUP BY SOURCE_KEY HAVING COUNT(*)>CAST(? AS INTEGER))",
                    new String[]{sourceType, Integer.toString(TagUpdateState.DISPLAY_CAP)})) {
                cursor.moveToFirst();
                return cursor.getInt(0);
            }
        }
        try (Cursor cursor = EhDB.getDatabase().rawQuery(
                "SELECT COUNT(*) FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? " +
                        "AND (COUNT_STATE='LOWER_BOUND' OR COUNT>CAST(? AS INTEGER))",
                new String[]{sourceType, Integer.toString(TagUpdateState.DISPLAY_CAP)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    public void writeState(String sourceType, String sourceKey, String signature,
                           int count, TagUpdateState.State state, String error) {
        writeState(EhDB.getDatabase(), sourceType, sourceKey, signature, count, state, error);
    }

    void writeState(Database db, String sourceType, String sourceKey, String signature,
                    int count, TagUpdateState.State state, String error) {
        writeStateAt(db, sourceType, sourceKey, signature, count, state.name(), error,
                System.currentTimeMillis());
    }

    public void writeProvisionalState(String sourceType, String sourceKey, String signature,
                                      long addedAt) {
        writeStateAt(EhDB.getDatabase(), sourceType, sourceKey, signature,
                0, TagUpdateState.State.EXACT.name(), "",
                addedAt);
    }

    private void writeStateAt(Database db, String sourceType, String sourceKey, String signature,
                              int count, String state, String error,
                              long checkedAt) {
        db.execSQL(
                "INSERT OR REPLACE INTO LOCAL_UPDATE_STATE " +
                        "(SOURCE_TYPE,SOURCE_KEY,QUERY_SIGNATURE,COUNT,COUNT_STATE,CHECKED_AT,ERROR) " +
                        "VALUES(?,?,?,?,?,?,?)",
                new Object[]{sourceType, sourceKey, signature, count, state,
                        checkedAt, error == null ? "" : error});
    }

    public void clearState(String sourceType, String sourceKey) {
        clearStateAt(sourceType, sourceKey, Long.MAX_VALUE);
    }

    public void clearStateAt(String sourceType, String sourceKey, long snapshotAt) {
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=? " +
                            "AND DETECTED_AT<=?",
                    new Object[]{sourceType, sourceKey, snapshotAt});
            int remaining = unreadCount(db, sourceType, sourceKey);
            updateOpenedCount(db, sourceType, sourceKey, remaining);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void updateOpenedCount(Database db, String sourceType, String sourceKey, int count) {
        db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT=?,COUNT_STATE=" +
                        "CASE WHEN SOURCE_TYPE='LOCAL_FOLLOW' THEN COUNT_STATE ELSE 'EXACT' END " +
                        "WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new Object[]{count, sourceType, sourceKey});
    }

    /** Called inside the same transaction that saves the new home download. */
    public void clearArtistUnreadForDownload(Database db, long gid) {
        db.execSQL(RECOUNT_DOWNLOADED_ARTISTS_SQL,
                new Object[]{gid, SOURCE_FOLLOW, FIXED_CHINESE_SIGNATURE, SOURCE_FOLLOW, gid});
        db.execSQL(DELETE_DOWNLOADED_ARTISTS_SQL, new Object[]{SOURCE_FOLLOW, gid});
    }

    public long captureUnreadSnapshot(String sourceType, String sourceKey) {
        try (Cursor cursor = EhDB.getDatabase().rawQuery(
                "SELECT COALESCE(MAX(rowid),0) FROM LOCAL_UNREAD_GALLERY " +
                        "WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new String[]{sourceType, sourceKey})) {
            return cursor.moveToFirst() ? cursor.getLong(0) : 0;
        }
    }

    public ArtistUnreadSnapshot captureArtistUnread(String tag, boolean hadUpdateBadge) {
        long lastRowId = 0;
        Set<Long> gids = new LinkedHashSet<>();
        try (Cursor cursor = EhDB.getDatabase().rawQuery(ARTIST_UNREAD_SNAPSHOT_SQL,
                new String[]{SOURCE_FOLLOW, tag})) {
            while (cursor.moveToNext()) {
                lastRowId = Math.max(lastRowId, cursor.getLong(0));
                gids.add(cursor.getLong(1));
            }
        }
        return new ArtistUnreadSnapshot(lastRowId, gids, gids.size(), false, hadUpdateBadge);
    }

    public FeedBoundary readOpenBoundary(String sourceType, String sourceKey,
                                         String signature) {
        String checkpointType = SOURCE_FOLLOW.equals(sourceType)
                ? CHECKPOINT_FOLLOW_OPEN : CHECKPOINT_BOOKMARK_OPEN;
        FeedCheckpoint checkpoint = SubscriptionRepository.getInstance().readCheckpoint(
                new CheckpointKey(SHARED_OPEN_ACCOUNT, checkpointType, sourceKey, signature));
        if (!checkpoint.current.isEmpty()) return checkpoint.current;

        // One-time compatibility with the pre-v11 local-seen namespaces.
        String legacyType = SOURCE_FOLLOW.equals(sourceType)
                ? "SUBSCRIPTION_TAG_SEEN" : "QUICK_SEARCH";
        FeedCheckpoint legacy = SubscriptionRepository.getInstance()
                .readLatestCheckpoint(legacyType, sourceKey);
        return legacy.current;
    }

    /** Keep late opens and older page tops from undoing a manual reset or a newer open. */
    void advanceFollowOpenBoundary(Database db, String sourceKey, String signature,
                                   FeedBoundary pageTop) {
        SubscriptionRepository repository = SubscriptionRepository.getInstance();
        CheckpointKey openKey = new CheckpointKey(SHARED_OPEN_ACCOUNT,
                CHECKPOINT_FOLLOW_OPEN, sourceKey, signature);
        FeedBoundary current = repository.readStoredCheckpoint(db, openKey).current;
        FeedBoundary reset = repository.readStoredCheckpoint(db,
                FeedCheckpointKeys.followReset(sourceKey, signature)).current;
        repository.advanceCheckpoint(db, openKey, LocalBaselineResetPolicy.newer(
                LocalBaselineResetPolicy.newer(pageTop, current), reset));
    }

    /**
     * Clears only unread rows present when the list was entered and records the next-entry
     * marker. The currently displayed page keeps the boundary loaded before this transaction.
     */
    public void completeSuccessfulOpen(String sourceType, String sourceKey, String signature,
                                       FeedBoundary pageTop, long unreadSnapshotRowId) {
        completeSuccessfulOpen(EhDB.getDatabase(), sourceType, sourceKey, signature,
                pageTop, unreadSnapshotRowId);
    }

    void completeSuccessfulOpen(Database db, String sourceType, String sourceKey, String signature,
                                FeedBoundary pageTop, long unreadSnapshotRowId) {
        boolean hasPageTop = pageTop != null && !pageTop.isEmpty();
        if (!hasPageTop && !SOURCE_BOOKMARK.equals(sourceType)) return;
        String checkpointType = SOURCE_FOLLOW.equals(sourceType)
                ? CHECKPOINT_FOLLOW_OPEN : CHECKPOINT_BOOKMARK_OPEN;
        db.beginTransaction();
        try {
            if (SOURCE_FOLLOW.equals(sourceType) && !currentEnrollment(db, sourceKey, null)) return;
            if (SOURCE_BOOKMARK.equals(sourceType) && !currentBookmark(db, sourceKey, signature)) return;
            if (hasPageTop) {
                if (SOURCE_FOLLOW.equals(sourceType)) {
                    advanceFollowOpenBoundary(db, sourceKey, signature, pageTop);
                } else {
                    SubscriptionRepository.getInstance().advanceCheckpoint(db,
                            new CheckpointKey(SHARED_OPEN_ACCOUNT, checkpointType,
                                    sourceKey, signature), pageTop);
                }
            }
            if (SOURCE_BOOKMARK.equals(sourceType)) {
                for (String affected : clearSharedBookmarkGids(db, sourceKey, unreadSnapshotRowId)) {
                    if (sourceKey.equals(affected)) continue;
                    int count = unreadCount(db, SOURCE_BOOKMARK, affected);
                    BookmarkUpdateRow affectedState = readBookmarkUpdateRow(
                            db, affected);
                    FeedBoundary synchronizedTop = affectedState == null
                            ? FeedBoundary.EMPTY
                            : readLatestBookmarkSyncBoundary(
                                    db, affected, affectedState.signature);
                    CheckpointKey openKey = affectedState == null ? null
                            : new CheckpointKey(SHARED_OPEN_ACCOUNT,
                                    CHECKPOINT_BOOKMARK_OPEN, affected,
                                    affectedState.signature);
                    FeedBoundary currentOpen = openKey == null
                            ? FeedBoundary.EMPTY
                            : SubscriptionRepository.getInstance()
                                    .readCheckpoint(db, openKey).current;
                    FeedBoundary boundaryToAdvance =
                            BookmarkUnreadClearPolicy.boundaryToAdvance(
                                    sourceKey, affected,
                                    affectedState == null ? 0 : affectedState.count,
                                    count, affectedState == null
                                            ? TagUpdateState.State.UNKNOWN
                                            : affectedState.state,
                                    currentOpen, synchronizedTop);
                    // Preserve the other bookmark's state, error and checked time. In
                    // particular, a lower-bound state must remain 20+ after shared clearing.
                    db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT=? " +
                                    "WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                            new Object[]{count, SOURCE_BOOKMARK, affected});
                    if (!boundaryToAdvance.isEmpty()) {
                        SubscriptionRepository.getInstance().advanceCheckpoint(
                                db, openKey, boundaryToAdvance);
                    }
                }
            } else {
                db.execSQL(CLEAR_ENTERED_BATCH_SQL,
                        new Object[]{sourceType, sourceKey, unreadSnapshotRowId});
            }
            int remaining = unreadCount(db, sourceType, sourceKey);
            updateOpenedCount(db, sourceType, sourceKey, remaining);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // Materialize only the affected keys. The indexed subquery uses the entry's original snapshot.
    private static List<String> clearSharedBookmarkGids(Database db, String key, long snapshot) {
        if (snapshot <= 0) return Collections.emptyList();
        String where = " WHERE SOURCE_TYPE='QUICK_SEARCH' AND GID IN " +
                "(SELECT GID FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE='QUICK_SEARCH' AND SOURCE_KEY=? AND rowid<=?)";
        List<String> affected = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT DISTINCT SOURCE_KEY FROM LOCAL_UNREAD_GALLERY" + where,
                new String[]{key, Long.toString(snapshot)})) {
            while (c.moveToNext()) affected.add(c.getString(0));
        }
        if (!affected.isEmpty()) {
            Object[] args = {key, snapshot};
            db.execSQL("INSERT OR IGNORE INTO LOCAL_BOOKMARK_READ(SOURCE_KEY,GID) " +
                    "SELECT SOURCE_KEY,GID FROM LOCAL_UNREAD_GALLERY" + where, args);
            db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY" + where, args);
        }
        return affected;
    }

    private static BookmarkUpdateRow readBookmarkUpdateRow(
            Database db, String sourceKey) {
        try (Cursor cursor = db.rawQuery(
                "SELECT QUERY_SIGNATURE,COUNT,COUNT_STATE FROM LOCAL_UPDATE_STATE " +
                        "WHERE SOURCE_TYPE=? AND SOURCE_KEY=? " +
                        "ORDER BY CHECKED_AT DESC LIMIT 1",
                new String[]{SOURCE_BOOKMARK, sourceKey})) {
            if (!cursor.moveToFirst()) return null;
            return new BookmarkUpdateRow(cursor.getString(0), cursor.getInt(1),
                    TagUpdateState.State.valueOf(cursor.getString(2)));
        }
    }

    private static FeedBoundary readLatestBookmarkSyncBoundary(
            Database db, String sourceKey, String signature) {
        try (Cursor cursor = db.rawQuery(
                READ_BOOKMARK_SYNC_BOUNDARY_SQL,
                new String[]{CHECKPOINT_BOOKMARK, sourceKey, signature})) {
            if (!cursor.moveToFirst()) return FeedBoundary.EMPTY;
            return FeedBoundaryCodec.decode(cursor.getLong(0), cursor.getString(1));
        }
    }

    private static int unreadCount(Database db, String sourceType, String sourceKey) {
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                new String[]{sourceType, sourceKey})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    private static final class BookmarkUpdateRow {
        final String signature;
        final int count;
        final TagUpdateState.State state;

        BookmarkUpdateRow(String signature, int count, TagUpdateState.State state) {
            this.signature = signature;
            this.count = count;
            this.state = state;
        }
    }

    /** Called in the insertion transaction. SQLite can otherwise reuse the last deleted rowid. */
    public static long nextBookmarkId(Database db) {
        try (Cursor c = db.rawQuery("SELECT MAX(COALESCE((SELECT MAX(_id) FROM QUICK_SEARCH),0)," +
                "COALESCE((SELECT CAST(META_VALUE AS INTEGER) FROM LOCAL_REFRESH_META " +
                "WHERE META_KEY='bookmark_deleted_id'),0))", null)) {
            c.moveToFirst();
            long last = c.getLong(0);
            if (last == Long.MAX_VALUE) throw new IllegalStateException("Bookmark ID exhausted");
            return last + 1;
        }
    }

    /** Read inside the write transaction, without taking the EhDB monitor or using cached entities. */
    private static boolean currentBookmark(Database db, String key, String signature) {
        try (Cursor c = db.rawQuery("SELECT _id,MODE,CATEGORY,KEYWORD,ADVANCE_SEARCH,MIN_RATING,PAGE_FROM,PAGE_TO " +
                "FROM QUICK_SEARCH WHERE _id=?", new String[]{key})) {
            if (!c.moveToFirst()) return false;
            QuickSearch saved = new QuickSearch(c.getLong(0), null, c.getInt(1), c.getInt(2),
                    c.getString(3), c.getInt(4), c.getInt(5), c.getInt(6), c.getInt(7), 0);
            return BookmarkUpdatePolicy.querySignature(saved).equals(signature);
        }
    }

    public void deleteBookmarkState(Database db, long id) {
        String key = Long.toString(id);
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR REPLACE INTO LOCAL_REFRESH_META(META_KEY,META_VALUE) " +
                    "SELECT 'bookmark_deleted_id', MAX(?,COALESCE((SELECT CAST(META_VALUE AS INTEGER) " +
                    "FROM LOCAL_REFRESH_META WHERE META_KEY='bookmark_deleted_id'),0))", new Object[]{id});
            db.execSQL("DELETE FROM LOCAL_BOOKMARK_READ WHERE SOURCE_KEY=?", new Object[]{key});
            db.execSQL("DELETE FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                    new Object[]{SOURCE_BOOKMARK, key});
            db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                    new Object[]{SOURCE_BOOKMARK, key});
            db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE IN " +
                            "('BOOKMARK_SYNC','BOOKMARK_OPEN','BOOKMARK_RESET','QUICK_SEARCH') AND SOURCE_KEY=?",
                    new Object[]{key});
            db.execSQL("DELETE FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                    new Object[]{SOURCE_BOOKMARK, key});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * A bookmark rename keeps its signature and state. Any query change gets a clean
     * zero baseline and cannot inherit unread GIDs or cursors from the former query.
     */
    public void prepareBookmarkSignature(String sourceKey, String signature) {
        if (sourceKey == null || signature == null || signature.isEmpty()) return;
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            if (currentBookmark(db, sourceKey, signature)) prepareBookmarkSignature(db, sourceKey, signature);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void prepareBookmarkSignature(Database db, String sourceKey, String signature) {
        boolean changed;
        try (Cursor cursor = db.rawQuery(
                "SELECT 1 FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? AND SOURCE_KEY=? " +
                        "AND QUERY_SIGNATURE<>? LIMIT 1",
                new String[]{SOURCE_BOOKMARK, sourceKey, signature})) {
            changed = cursor.moveToFirst();
        }
        if (!changed) {
            try (Cursor cursor = db.rawQuery(
                    "SELECT 1 FROM FEED_CHECKPOINT WHERE SOURCE_TYPE='BOOKMARK_RESET' " +
                            "AND SOURCE_KEY=? AND QUERY_SIGNATURE<>? LIMIT 1",
                    new String[]{sourceKey, signature})) {
                changed = cursor.moveToFirst();
            }
        }
        if (!changed) return;
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM LOCAL_BOOKMARK_READ WHERE SOURCE_KEY=?", new Object[]{sourceKey});
            db.execSQL("DELETE FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE<>?",
                    new Object[]{SOURCE_BOOKMARK, sourceKey, signature});
            db.execSQL("DELETE FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                    new Object[]{SOURCE_BOOKMARK, sourceKey});
            db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?",
                    new Object[]{SOURCE_BOOKMARK, sourceKey});
            db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE=? " +
                            "AND SOURCE_KEY=?",
                    new Object[]{CHECKPOINT_BOOKMARK, sourceKey});
            db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE=? " +
                            "AND SOURCE_KEY=?",
                    new Object[]{CHECKPOINT_BOOKMARK_OPEN, sourceKey});
            db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE='BOOKMARK_RESET' " +
                            "AND SOURCE_KEY=? AND QUERY_SIGNATURE<>?",
                    new Object[]{sourceKey, signature});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Commits discovered rows atomically. An uncovered follow keeps its old scan boundary.
     */
    public TagUpdateState commitPage(String sourceType, String sourceKey, String signature,
                                     CheckpointKey checkpointKey, List<GalleryInfo> galleries,
                                     boolean forceCapped) {
        return commitPage(sourceType, sourceKey, signature, checkpointKey, galleries,
                forceCapped, false);
    }

    public TagUpdateState commitPage(String sourceType, String sourceKey, String signature,
                                     CheckpointKey checkpointKey, List<GalleryInfo> galleries,
                                     boolean forceCapped, boolean boundaryProven) {
        if (galleries == null || galleries.isEmpty()) {
            throw new IllegalArgumentException("empty gallery page");
        }
        GlobalScanPolicy.validatePageOrder(galleries, Long.MAX_VALUE);
        return commitPrepared(sourceType, sourceKey, signature, checkpointKey,
                boundaryOf(galleries), galleries, forceCapped, boundaryProven);
    }

    void commitFollowScan(CheckpointKey key, FollowTagScan scan, FeedBoundary sharedTop) {
        if (scan.covered && sharedTop != null && !sharedTop.isEmpty()) {
            // A quiet tag has now been checked through this shared top, even with zero matches.
            FeedBoundary top = GlobalScanPolicy.fallbackCommitBoundary(boundaryOf(scan.galleries), sharedTop);
            commitGlobalScan(SOURCE_FOLLOW, key.sourceKey, key.querySignature, key, top, scan.galleries);
        } else if (scan.galleries.isEmpty()) {
            finishEmptyFollow(key);
        } else {
            commitPage(SOURCE_FOLLOW, key.sourceKey, key.querySignature, key, scan.galleries, false, scan.covered);
        }
    }

    /**
     * Commits matches found in a shared chronological scan while advancing the item's cursor to
     * the common scan top. The match list may be empty when the old boundary was still covered.
     */
    public TagUpdateState commitGlobalScan(
            String sourceType, String sourceKey, String signature,
            CheckpointKey checkpointKey, FeedBoundary scanTop,
            List<GalleryInfo> matchingGalleries) {
        if (scanTop == null || scanTop.isEmpty()) {
            throw new IllegalArgumentException("empty global scan boundary");
        }
        return commitPrepared(sourceType, sourceKey, signature, checkpointKey, scanTop,
                matchingGalleries == null ? Collections.emptyList() : matchingGalleries,
                false, true);
    }

    TagUpdateState commitBookmarkScan(
            String sourceKey, String signature, CheckpointKey checkpointKey,
            FeedBoundary synchronizedTop, BookmarkScanResult scan) {
        if (scan == null) throw new IllegalArgumentException("null bookmark scan");
        if (scan.top.isEmpty()
                && (synchronizedTop == null || synchronizedTop.isEmpty())) {
            markCheckedWithoutChanges(SOURCE_BOOKMARK, sourceKey, signature);
            return readState(SOURCE_BOOKMARK, sourceKey, signature);
        }
        FeedBoundary commitTop = GlobalScanPolicy.fallbackCommitBoundary(
                scan.top, synchronizedTop);
        return commitPreparedGids(SOURCE_BOOKMARK, sourceKey, signature, checkpointKey,
                commitTop, scan.newGids, false, scan.boundaryProven);
    }

    private TagUpdateState commitPrepared(
            String sourceType, String sourceKey, String signature,
            CheckpointKey checkpointKey, FeedBoundary newest,
            List<GalleryInfo> matchingGalleries, boolean forceCapped,
            boolean boundaryProven) {
        FeedCheckpoint old = SubscriptionRepository.getInstance().readCheckpoint(checkpointKey);
        boolean baseline = old.current.isEmpty();
        boolean reached = GlobalScanPolicy.coversCursor(old.current, matchingGalleries, !boundaryProven);
        List<Long> newGids = collectNewGids(old.current, matchingGalleries);
        boolean capped = !baseline && (forceCapped || !reached);
        return commitDelta(sourceType, sourceKey, signature, checkpointKey,
                newest, newGids, baseline, capped,
                SOURCE_FOLLOW.equals(sourceType)
                        ? matchingGalleries
                        : Collections.emptyList());
    }

    private TagUpdateState commitPreparedGids(
            String sourceType, String sourceKey, String signature,
            CheckpointKey checkpointKey, FeedBoundary newest,
            Collection<Long> newGids, boolean forceCapped,
            boolean boundaryProven) {
        FeedCheckpoint old = SubscriptionRepository.getInstance().readCheckpoint(checkpointKey);
        boolean baseline = old.current.isEmpty();
        boolean capped = !baseline && (forceCapped || !boundaryProven);
        return commitDelta(sourceType, sourceKey, signature, checkpointKey,
                newest, newGids, baseline, capped, Collections.emptyList());
    }

    private TagUpdateState commitDelta(
            String sourceType, String sourceKey, String signature,
            CheckpointKey checkpointKey, FeedBoundary newest,
            Collection<Long> newGids, boolean baseline, boolean capped,
            List<GalleryInfo> followGalleries) {
        Database db = EhDB.getDatabase();
        DatabaseStatement insert = null;
        db.beginTransaction();
        try {
            boolean follow = SOURCE_FOLLOW.equals(sourceType);
            if (follow ? !currentEnrollment(db, sourceKey, checkpointKey.followGeneration)
                    : !currentBookmark(db, sourceKey, signature)) {
                return readState(db, sourceType, sourceKey, signature);
            }
            if (follow) setFollowGap(db, checkpointKey, capped);
            if (!follow || !capped) {
                SubscriptionRepository.getInstance().advanceCheckpoint(db, checkpointKey, newest);
            }
            long detectedAt = System.currentTimeMillis();
            if (!baseline && newGids != null && !newGids.isEmpty()) {
                // An open list clears by rowid. SQLite normally reuses the last deleted rowid.
                // Start above legacy rows and keep the high-water mark even if every row is read.
                long lastRowId;
                try (Cursor cursor = db.rawQuery("SELECT MAX(" +
                        "COALESCE((SELECT MAX(rowid) FROM LOCAL_UNREAD_GALLERY),0)," +
                        "COALESCE((SELECT CAST(META_VALUE AS INTEGER) FROM LOCAL_REFRESH_META " +
                        "WHERE META_KEY='unread_last_rowid'),0))", null)) {
                    cursor.moveToFirst();
                    lastRowId = Math.max(cursor.getLong(0), detectedAt);
                }
                insert = db.compileStatement("INSERT OR IGNORE INTO LOCAL_UNREAD_GALLERY" +
                        "(SOURCE_TYPE,SOURCE_KEY,GID,DETECTED_AT,rowid) VALUES(?,?,?,?,?)");
                for (Long gid : newGids) {
                    if (gid == null) continue;
                    insert.clearBindings();
                    insert.bindString(1, sourceType);
                    insert.bindString(2, sourceKey);
                    insert.bindLong(3, gid);
                    insert.bindLong(4, detectedAt);
                    insert.bindLong(5, ++lastRowId);
                    insert.executeInsert();
                }
                db.execSQL("INSERT OR REPLACE INTO LOCAL_REFRESH_META(META_KEY,META_VALUE) " +
                        "VALUES('unread_last_rowid',?)", new Object[]{lastRowId});
            }
            int count = unreadCount(db, sourceType, sourceKey);
            if (follow) {
                LocalFollowUpdatesRepository.updateMetadata(db, followGalleries);
                // PARTIAL describes the last scan's coverage, never the number of known GIDs.
                writeStateAt(db, sourceType, sourceKey, signature, count,
                        capped ? "PARTIAL" : "EXACT", "", detectedAt);
            } else {
                BookmarkUpdateRow previous = readBookmarkUpdateRow(db, sourceKey);
                capped |= previous != null && signature.equals(previous.signature)
                        && previous.state == TagUpdateState.State.LOWER_BOUND;
                writeState(db, sourceType, sourceKey, signature, count,
                        capped ? TagUpdateState.State.LOWER_BOUND : TagUpdateState.State.EXACT, "");
            }
            if (follow) db.execSQL("UPDATE LOCAL_FOLLOW_TAG SET LAST_CHECKED_AT=? WHERE TAG_NAME=?",
                    new Object[]{detectedAt, sourceKey});
            db.setTransactionSuccessful();
        } finally {
            try {
                if (insert != null) insert.close();
            } finally {
                db.endTransaction();
            }
        }
        return readState(sourceType, sourceKey, signature);
    }

    static List<Long> collectNewGids(FeedBoundary oldBoundary,
                                     List<GalleryInfo> galleries) {
        if (oldBoundary == null || oldBoundary.isEmpty()
                || galleries == null || galleries.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> result = new LinkedHashSet<>();
        for (GalleryInfo gallery : galleries) {
            if (gallery == null || gallery.postedTimestamp <= 0) {
                throw new IllegalArgumentException("gallery timestamp unavailable");
            }
            if (gallery.postedTimestamp < oldBoundary.time) break;
            if (oldBoundary.isNewForUpdate(gallery.postedTimestamp, gallery.gid)) {
                result.add(gallery.gid);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(result));
    }

    public void establishBaseline(String sourceType, String sourceKey, String signature,
                                  CheckpointKey checkpointKey, FeedBoundary boundary) {
        if (boundary == null || boundary.isEmpty()) return;
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            if (SOURCE_FOLLOW.equals(sourceType) && !currentEnrollment(db, sourceKey, checkpointKey.followGeneration)) return;
            if (SOURCE_BOOKMARK.equals(sourceType) && !currentBookmark(db, sourceKey, signature)) return;
            SubscriptionRepository.getInstance().establishCheckpoint(db, checkpointKey, boundary);
            TagUpdateState current = readState(db, sourceType, sourceKey, signature);
            if (current.checkedAt == 0 && !boundary.gids.isEmpty()) {
                writeState(db, sourceType, sourceKey, signature, 0,
                        TagUpdateState.State.EXACT, "");
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void ensureProvisionalCheckpoint(String sourceType, String sourceKey,
                                            String signature, CheckpointKey checkpointKey,
                                            long addedAt) {
        FeedCheckpoint checkpoint = SubscriptionRepository.getInstance()
                .readCheckpoint(checkpointKey);
        if (checkpoint.current.isEmpty()) {
            establishBaseline(sourceType, sourceKey, signature, checkpointKey,
                    BaselineBoundaryPolicy.provisional(addedAt));
        }
    }

    FeedCheckpoint ensureScanStart(String sourceType, String sourceKey, String signature, CheckpointKey key) {
        SubscriptionRepository repository = SubscriptionRepository.getInstance();
        FeedCheckpoint saved = repository.readCheckpoint(key);
        if (!saved.current.isEmpty()) return saved;
        Database db = EhDB.getDatabase();
        long start;
        if (SOURCE_FOLLOW.equals(sourceType)) {
            // The new site can contain galleries that earlier checks on the other site never saw.
            try (Cursor c = db.rawQuery("SELECT ADDED_AT FROM LOCAL_FOLLOW_TAG WHERE TAG_NAME=?", new String[]{sourceKey})) {
                if (!c.moveToFirst()) return saved;
                start = c.getLong(0);
            }
        } else {
            // Wall-clock check time on another host says nothing about this site's coverage.
            // Without an enrollment record, include the oldest known content second in full.
            try (Cursor c = db.rawQuery("SELECT COALESCE(" +
                            "(SELECT ADDED_AT FROM LOCAL_BASELINE_QUEUE WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=?)," +
                            "(SELECT MIN(\"CURRENT_TIME\")*1000-1 FROM FEED_CHECKPOINT WHERE SOURCE_TYPE='BOOKMARK_SYNC' " +
                            "AND SOURCE_KEY=? AND QUERY_SIGNATURE=? AND \"CURRENT_TIME\">0),0)",
                    new String[]{sourceType, sourceKey, signature, sourceKey, signature})) {
                c.moveToFirst();
                start = c.getLong(0);
            }
        }
        if (start <= 0) return saved;
        establishBaseline(sourceType, sourceKey, signature, key, BaselineBoundaryPolicy.provisional(start));
        return repository.readCheckpoint(key);
    }

    void finishEmptyFollow(CheckpointKey key) {
        updateCheckStatus(SOURCE_FOLLOW, key.sourceKey, key.querySignature, "", true, key);
    }

    void markFollowError(CheckpointKey key, String error) {
        updateCheckStatus(SOURCE_FOLLOW, key.sourceKey, key.querySignature, error, false, key);
    }

    public void markError(String sourceType, String sourceKey, String signature, String error) {
        updateCheckStatus(sourceType, sourceKey, signature, error, false, null);
    }

    public void markCheckedWithoutChanges(String sourceType, String sourceKey, String signature) {
        updateCheckStatus(sourceType, sourceKey, signature, "", true, null);
    }

    private void updateCheckStatus(String sourceType, String sourceKey, String signature,
                                   String error, boolean success, CheckpointKey key) {
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            if (SOURCE_FOLLOW.equals(sourceType) && !currentEnrollment(db, sourceKey,
                    key == null ? null : key.followGeneration)) return;
            if (SOURCE_BOOKMARK.equals(sourceType) && !currentBookmark(db, sourceKey, signature)) return;
            db.execSQL("INSERT OR IGNORE INTO LOCAL_UPDATE_STATE(SOURCE_TYPE,SOURCE_KEY,QUERY_SIGNATURE) " +
                    "VALUES(?,?,?)", new Object[]{sourceType, sourceKey, signature});
            if (success && SOURCE_FOLLOW.equals(sourceType)) {
                if (key != null) setFollowGap(db, key, false);
                db.execSQL("UPDATE LOCAL_FOLLOW_TAG SET LAST_CHECKED_AT=? WHERE TAG_NAME=?",
                        new Object[]{System.currentTimeMillis(), sourceKey});
                db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT_STATE='EXACT' " +
                                "WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=?",
                        new Object[]{sourceType, sourceKey, signature});
            }
            db.execSQL("UPDATE LOCAL_UPDATE_STATE SET ERROR=?,CHECKED_AT=" +
                            "CASE WHEN ?=1 THEN ? ELSE CHECKED_AT END " +
                            "WHERE SOURCE_TYPE=? AND SOURCE_KEY=? AND QUERY_SIGNATURE=?",
                    new Object[]{error == null ? "" : error, success ? 1 : 0,
                            System.currentTimeMillis(), sourceType, sourceKey, signature});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public static FeedBoundary boundaryOf(List<GalleryInfo> galleries) {
        if (galleries == null || galleries.isEmpty()) return FeedBoundary.EMPTY;
        long newest = galleries.get(0).postedTimestamp;
        FeedBoundary.Precision precision = galleries.get(0).postedTimestampPrecision;
        Set<Long> gids = new LinkedHashSet<>();
        for (GalleryInfo gallery : galleries) {
            if (FeedMarkerPolicy.minute(gallery.postedTimestamp) != FeedMarkerPolicy.minute(newest)) break;
            if (gallery.postedTimestamp == newest) gids.add(gallery.gid);
            if (gallery.postedTimestampPrecision.ordinal() < precision.ordinal()) {
                precision = gallery.postedTimestampPrecision;
            }
        }
        return newest <= 0 ? FeedBoundary.EMPTY : new FeedBoundary(newest, gids, precision);
    }

    public static final class ImportResult {
        public final int before;
        public final int after;
        public final boolean replaced;
        public final int added;

        ImportResult(int before, int after, boolean replaced, int added) {
            this.before = before;
            this.after = after;
            this.replaced = replaced;
            this.added = added;
        }
    }
}
