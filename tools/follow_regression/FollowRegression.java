package com.hippo.ehviewer.subscription;

import com.hippo.ehviewer.EhDB;
import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.client.data.ListUrlBuilder;
import java.util.*;

/** Replays the seven v173 failures with the production repositories, SQL and paging policies. */
public final class FollowRegression {
    private static final String FOLLOW = LocalFollowRepository.SOURCE_FOLLOW;
    private static final String BOOKMARK = LocalFollowRepository.SOURCE_BOOKMARK;
    private static final String SIG = LocalFollowRepository.FIXED_CHINESE_SIGNATURE;
    private final LocalFollowRepository local = LocalFollowRepository.getInstance();
    private final LocalFollowUpdatesRepository updates = LocalFollowUpdatesRepository.getInstance();
    private final SubscriptionRepository sync = SubscriptionRepository.getInstance();
    private final SqliteFixture db;

    private FollowRegression(SqliteFixture database) {
        db = database;
        EhDB.database = db;
        SubscriptionSchema.createTables(db);
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private void enroll(String tag, long addedAt) {
        db.execSQL("INSERT INTO LOCAL_FOLLOW_TAG(TAG_NAME,ADDED_AT) VALUES(?,?)", new Object[]{tag, addedAt});
        LocalBaselineQueue.enqueue("batch", FOLLOW, tag, SIG, LocalBaselineQueue.METHOD_FOLLOW_TAG, addedAt);
        local.writeProvisionalState(FOLLOW, tag, SIG, addedAt);
    }

    private CheckpointKey follow(String tag, String site) {
        return new CheckpointKey(site, LocalFollowRepository.CHECKPOINT_FOLLOW, tag, SIG, local.followGenerations().get(tag));
    }

    private static CheckpointKey bookmark(String id) {
        return new CheckpointKey("ex", LocalFollowRepository.CHECKPOINT_BOOKMARK, id, SIG);
    }

    private static FeedBoundary top(long time, long gid) { return new FeedBoundary(time, Set.of(gid)); }

    private static GalleryInfo gallery(long gid, long time) {
        GalleryInfo result = new GalleryInfo();
        result.gid = gid;
        result.postedTimestamp = time;
        result.postedTimestampPrecision = FeedBoundary.Precision.SECOND;
        return result;
    }

    private void page(CheckpointKey key, List<GalleryInfo> items, boolean covered) {
        local.commitPage(FOLLOW, key.sourceKey, SIG, key, items, false, covered);
    }

    private long count(String type, String key) {
        return db.scalar("SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=? AND SOURCE_KEY=?", type, key);
    }

    private static UnifiedGlobalScan.Page result(String next, GalleryInfo... items) {
        return new UnifiedGlobalScan.Page(Arrays.asList(items), next, false);
    }

    private void partialAndBackfill() throws Throwable {
        String tag = "artist:partial";
        enroll(tag, 90_000);
        CheckpointKey key = follow(tag, "ex");
        sync.establishCheckpoint(key, top(100, 1));
        var pages = Map.of("p1", result("p2", gallery(4, 300), gallery(3, 290)),
                "p2", result(null, gallery(2, 200), gallery(1, 100)));
        FollowTagScan first = FollowTagScan.read("p1", sync.readCheckpoint(key).current, false, pages::get, () -> {});
        page(key, first.galleries, first.covered);
        equal(2L, count(FOLLOW, tag));
        equal(100L, sync.readCheckpoint(key).current.time);
        equal(true, local.hasFollowGap(key));
        // Finishing the other site does not acknowledge this one's gap.
        local.finishEmptyFollow(follow(tag, "e"));
        equal(true, local.hasIncompleteFollowScan());
        FollowTagScan full = FollowTagScan.read("p1", sync.readCheckpoint(key).current,
                local.hasFollowGap(key), pages::get, () -> {});
        page(key, full.galleries, full.covered);
        equal(3L, count(FOLLOW, tag));
        equal(300L, sync.readCheckpoint(key).current.time);
        equal(false, local.hasIncompleteFollowScan());
        // Reproduce the global submission with the missing row also in its result.
        var next = List.of(gallery(7, 600), gallery(6, 590));
        page(key, next, false);
        updates.clearAllUpdates();
        equal(true, local.hasFollowGap(key));
        local.commitGlobalScan(FOLLOW, tag, SIG, key, top(600, 7),
                List.of(next.get(0), next.get(1), gallery(5, 400), gallery(4, 300)));
        equal(1L, count(FOLLOW, tag));
        equal(Set.of(5L), local.captureArtistUnread(tag, true).gids());
        equal(false, local.hasFollowGap(key));
    }

    private void bookmarkBadge() {
        var all = new ArrayList<GalleryInfo>();
        for (int i = 21; i > 0; i--) all.add(gallery(i + 1, 100 + i));
        for (String id : List.of("51", "52")) {
            sync.establishCheckpoint(bookmark(id), top(100, 1));
            local.commitGlobalScan(BOOKMARK, id, SIG, bookmark(id), top(121, 22), all);
            equal("20+", local.readState(BOOKMARK, id, SIG).displayCount());
            equal(21L, count(BOOKMARK, id));
        }
        local.completeSuccessfulOpen(BOOKMARK, "51", SIG, top(121, 22), local.captureUnreadSnapshot(BOOKMARK, "51"));
        equal(0L, count(BOOKMARK, "52"));
        equal("0", local.readState(BOOKMARK, "52", SIG).displayCount());
        local.commitGlobalScan(BOOKMARK, "52", SIG, bookmark("52"), top(122, 23), List.of(gallery(23, 122)));
        equal("1", local.readState(BOOKMARK, "52", SIG).displayCount());
    }

    private void languageScope() {
        String tag = "language:japanese";
        enroll(tag, 99_000);
        CheckpointKey key = follow(tag, "ex");
        sync.establishCheckpoint(key, top(100, 1));
        ListUrlBuilder query = new ListUrlBuilder();
        query.set(tag);
        equal(tag, query.getEffectiveKeyword(true));
        equal("l:chinese", new ListUrlBuilder().getEffectiveKeyword(true));
        equal(false, FollowTagScan.matchesChineseFeed(tag));
        equal(true, FollowTagScan.matchesChineseFeed("language:chinese"));
        var imported = new LocalBaselineQueue.Item(1, "batch", FOLLOW, tag, SIG,
                LocalBaselineQueue.METHOD_FOLLOW_GLOBAL, 99_000, "PENDING", "");
        equal(LocalBaselineQueue.METHOD_FOLLOW_TAG, imported.method);
        var shared = new UnifiedGlobalScan(FollowTagScan.chineseFeedTags(List.of("artist:other", tag)),
                Map.of(), top(100, 1), FeedBoundary.EMPTY);
        shared.addPage(List.of(gallery(11, 300), gallery(1, 90)), false);
        equal(300L, shared.top.time);
        equal(Set.of("artist:other"), shared.follows.keySet());
        equal(100L, sync.readCheckpoint(key).current.time);
        page(key, List.of(gallery(19, 200), gallery(1, 100)), true);
        equal(1L, count(FOLLOW, tag));
        equal(200L, sync.readCheckpoint(key).current.time);
    }

    private void monotonicContentBoundary() {
        String tag = "artist:progress";
        enroll(tag, 100_000);
        CheckpointKey key = follow(tag, "ex");
        local.ensureScanStart(FOLLOW, tag, SIG, key);
        equal(101L, sync.readCheckpoint(key).current.time);
        var data = List.of(gallery(3, 150), gallery(2, 90), gallery(1, 80));
        page(key, data, true);
        local.establishBaseline(FOLLOW, tag, SIG, key, BaselineBoundaryPolicy.newestAtOrBefore(data, 100_000));
        equal(150L, sync.readCheckpoint(key).current.time);
        updates.clearAllUpdates();
        page(key, data, true);
        equal(0L, count(FOLLOW, tag));
        page(key, List.of(gallery(1, 80)), true);
        equal(150L, sync.readCheckpoint(key).current.time);
        page(key, List.of(gallery(4, 150), data.get(0), data.get(1)), true);
        equal(Set.of(3L, 4L), sync.readCheckpoint(key).current.gids);
        equal(Set.of(4L), local.captureArtistUnread(tag, true).gids());
        CheckpointKey pending = follow(tag, "e");
        local.ensureScanStart(FOLLOW, tag, SIG, pending);
        local.establishBaseline(FOLLOW, tag, SIG, pending, top(90, 2));
        equal(90L, sync.readCheckpoint(pending).current.time);
    }

    private void openTimeIndependent() {
        long now = System.currentTimeMillis() / 1000;
        for (boolean open : List.of(false, true)) {
            String tag = open ? "artist:open" : "artist:control";
            enroll(tag, (now - 4000) * 1000);
            sync.establishCheckpoint(follow(tag, "ex"), top(now - 4000, 1));
            long checkedAt = (now - 3600) * 1000;
            db.execSQL("UPDATE LOCAL_UPDATE_STATE SET CHECKED_AT=? WHERE SOURCE_KEY=?", new Object[]{checkedAt, tag});
            if (open) local.completeSuccessfulOpen(FOLLOW, tag, SIG, top(now - 4000, 1), 0);
            equal(checkedAt, local.readState(FOLLOW, tag, SIG).checkedAt);
            CheckpointKey other = follow(tag, "e");
            local.ensureScanStart(FOLLOW, tag, SIG, other);
            page(other, List.of(gallery(2, now - 1200), gallery(1, now - 4000)), true);
            equal(1L, count(FOLLOW, tag));
        }
        local.writeProvisionalState(BOOKMARK, "71", SIG, 50_000);
        local.completeSuccessfulOpen(BOOKMARK, "71", SIG, FeedBoundary.EMPTY, 0);
        equal(50_000L, local.readState(BOOKMARK, "71", SIG).checkedAt);
    }

    private void clearAcrossHosts() {
        String tag = "artist:both";
        enroll(tag, 90_000);
        CheckpointKey ex = follow(tag, "ex"), e = follow(tag, "e");
        sync.establishCheckpoint(ex, top(100, 1));
        sync.establishCheckpoint(e, top(100, 1));
        page(ex, List.of(gallery(9, 200), gallery(1, 100)), true);
        updates.clearAllUpdates();
        equal(0L, count(FOLLOW, tag));
        page(e, List.of(gallery(9, 200), gallery(10, 180), gallery(1, 100)), true);
        equal(Set.of(10L), local.captureArtistUnread(tag, true).gids());
    }

    private void removalDuringCommit() {
        String tag = "artist:removed";
        for (boolean readd : List.of(false, true)) {
            enroll(tag, 100_000);
            CheckpointKey original = follow(tag, "ex");
            sync.establishCheckpoint(original, top(100, 1));
            db.beforeBegin = () -> {
                db.beginTransaction();
                try {
                    LocalFollowRepository.deleteFollowData(db, tag);
                    if (readd) enroll(tag, 100_000); // identical name and millisecond, different enrollment
                    db.setTransactionSuccessful();
                } finally { db.endTransaction(); }
            };
            page(original, List.of(gallery(999, 200), gallery(1, 100)), true);
            local.markFollowError(original, "late request");
            local.establishBaseline(FOLLOW, tag, SIG, original, top(200, 999));
            equal(readd, local.contains(tag));
            equal(0L, count(FOLLOW, tag));
            equal(0, updates.listUpdates(100).size());
            equal(0L, sync.readCheckpoint(original).current.time);
            if (readd) equal(false, Objects.equals(original.followGeneration, follow(tag, "ex").followGeneration));
        }
    }

    private void pagingFailureAndReset() throws Throwable {
        var first = result("p2", gallery(3, 300), gallery(2, 200));
        FollowTagScan switched = FollowTagScan.read("p1", top(100, 1), true, url -> url.equals("p1")
                ? first : new UnifiedGlobalScan.Page(List.of(), null, true), () -> {});
        equal(null, switched);
        try {
            FollowTagScan.read("p1", top(100, 1), true, url -> first, () -> {});
            throw new AssertionError("Repeated page accepted");
        } catch (IllegalStateException expected) { equal("追更分页地址重复", expected.getMessage()); }
        String a = "artist:a", b = "artist:b";
        for (String tag : List.of(a,b)) {
            enroll(tag, 90_000);
            CheckpointKey key = follow(tag, "ex");
            sync.establishCheckpoint(key, top(100, 1));
            page(key, List.of(gallery(444, 200), gallery(1, 100)), true);
        }
        local.completeSuccessfulOpen(FOLLOW, a, SIG, top(200,444), local.captureUnreadSnapshot(FOLLOW,a));
        equal(0L, count(FOLLOW,a));
        equal(List.of(b), updates.listUpdates(100).get(0).matchedTags);
        long checked = local.readState(FOLLOW, b, SIG).checkedAt;
        equal(2, local.resetFollowBaselines(db, 300_500));
        equal(checked, local.readState(FOLLOW, b, SIG).checkedAt);
        equal(301L, local.readOpenBoundary(FOLLOW, b, SIG).time);
        CheckpointKey e = follow(b, "e");
        page(e, List.of(gallery(447,301), gallery(446,300), gallery(444,200)), true);
        equal(Set.of(447L), local.captureArtistUnread(b,true).gids());
    }

    private void migration() {
        for (String trigger : List.of("LOCAL_FOLLOW_FORGET","LOCAL_FOLLOW_REMEMBER_READ","LOCAL_FOLLOW_SKIP_READ")) {
            db.execSQL("DROP TRIGGER " + trigger);
        }
        db.execSQL("DROP TABLE LOCAL_FOLLOW_SCAN_GAP");
        db.execSQL("DROP TABLE LOCAL_FOLLOW_READ");
        String tag = "artist:upgrade";
        enroll(tag, 90_000);
        CheckpointKey key = follow(tag,"ex");
        sync.establishCheckpoint(key,top(100,1));
        sync.advanceCheckpoint(key,top(300,4));
        db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT_STATE='PARTIAL' WHERE SOURCE_KEY=?",new Object[]{tag});
        db.execSQL("INSERT INTO LOCAL_UNREAD_GALLERY VALUES('LOCAL_FOLLOW',?,4,9)",new Object[]{tag});
        db.execSQL("INSERT INTO LOCAL_UNREAD_GALLERY VALUES('LOCAL_FOLLOW','artist:gone',8,9)");
        String missingPrevious = "artist:first-partial";
        enroll(missingPrevious, 80_000);
        CheckpointKey first = follow(missingPrevious, "ex");
        sync.establishCheckpoint(first, top(300, 4));
        db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT_STATE='PARTIAL' WHERE SOURCE_KEY=?",
                new Object[]{missingPrevious});
        sync.establishCheckpoint(bookmark("51"),top(121,22));
        local.writeState(BOOKMARK,"51",SIG,0,TagUpdateState.State.LOWER_BOUND,"");
        db.execSQL("CREATE TRIGGER inject_upgrade_failure BEFORE DELETE ON LOCAL_UNREAD_GALLERY " +
                "WHEN OLD.SOURCE_KEY='artist:gone' BEGIN SELECT RAISE(ABORT,'migration rollback'); END");
        try {
            SubscriptionSchema.upgradeToV17(db);
            throw new AssertionError("Failed migration was committed");
        } catch (IllegalStateException expected) {
            equal(true, expected.getMessage().contains("migration rollback"));
        }
        equal(0L,db.scalar("SELECT COUNT(*) FROM sqlite_master WHERE name='LOCAL_FOLLOW_READ'"));
        equal(1L,count(FOLLOW,"artist:gone"));
        db.execSQL("DROP TRIGGER inject_upgrade_failure");
        SubscriptionSchema.upgradeToV17(db);
        SubscriptionSchema.upgradeToV17(db);
        equal(0L,count(FOLLOW,"artist:gone"));
        equal(1L,count(FOLLOW,tag));
        equal(true,local.hasFollowGap(key));
        equal(100L,sync.readCheckpoint(key).current.time);
        equal(81L, sync.readCheckpoint(first).current.time);
        equal(true, sync.readCheckpoint(first).current.gids.isEmpty());
        equal("0",local.readState(BOOKMARK,"51",SIG).displayCount());
    }

    @FunctionalInterface private interface Scenario { void run(FollowRegression test) throws Throwable; }

    public static void main(String[] args) throws Throwable {
        Map<String,Scenario> scenarios = new LinkedHashMap<>();
        scenarios.put("partial page, backfill and clear", FollowRegression::partialAndBackfill);
        scenarios.put("shared bookmark counts above 20", FollowRegression::bookmarkBadge);
        scenarios.put("non-Chinese follows and imported baselines", FollowRegression::languageScope);
        scenarios.put("late baseline and older page top", FollowRegression::monotonicContentBoundary);
        scenarios.put("open time and first visit to another site", FollowRegression::openTimeIndependent);
        scenarios.put("clear on EX, revisit from E", FollowRegression::clearAcrossHosts);
        scenarios.put("unsubscribe during commit, including re-enrollment", FollowRegression::removalDuringCommit);
        scenarios.put("pagination failure, coauthors and manual reset", FollowRegression::pagingFailureAndReset);
        scenarios.put("v16 migration, rollback and retry", FollowRegression::migration);
        for (var entry : scenarios.entrySet()) {
            try (SqliteFixture db = new SqliteFixture(args[0], args[1])) {
                entry.getValue().run(new FollowRegression(db));
                System.out.println("PASS " + entry.getKey());
            }
        }
        System.out.println("Passed " + scenarios.size() + " scenarios");
    }
}
