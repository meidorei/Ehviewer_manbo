package com.hippo.ehviewer.subscription;

import android.database.sqlite.SQLiteDatabase;

import org.greenrobot.greendao.database.Database;

/** Incremental schema owned by the follow-update feature. */
public final class SubscriptionSchema {
    static final String CREATE_FOLLOW_UPDATES_TABLE =
            "CREATE TABLE IF NOT EXISTS LOCAL_FOLLOW_UPDATES (" +
                    "GID INTEGER PRIMARY KEY NOT NULL," +
                    "FIRST_SEEN_AT INTEGER NOT NULL," +
                    "READ_AT INTEGER NOT NULL DEFAULT 0," +
                    "GALLERY_JSON TEXT NOT NULL," +
                    "MATCHED_TAGS_JSON TEXT NOT NULL)";
    static final String CREATE_FOLLOW_UPDATES_INDEX =
            "CREATE INDEX IF NOT EXISTS IDX_LOCAL_FOLLOW_UPDATES_ORDER " +
                    "ON LOCAL_FOLLOW_UPDATES(FIRST_SEEN_AT DESC,GID DESC)";
    static final String FOLLOW_GID_INDEX =
            "CREATE INDEX IF NOT EXISTS IDX_LOCAL_UNREAD_GID ON LOCAL_UNREAD_GALLERY(SOURCE_TYPE,GID,SOURCE_KEY)";
    static final String FOLLOW_INSERT_TRIGGER =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_FOLLOW_UNREAD_INSERT AFTER INSERT ON LOCAL_UNREAD_GALLERY " +
                    "WHEN NEW.SOURCE_TYPE='LOCAL_FOLLOW' BEGIN " +
                    "INSERT OR IGNORE INTO LOCAL_FOLLOW_UPDATES " +
                    "(GID,FIRST_SEEN_AT,GALLERY_JSON,MATCHED_TAGS_JSON) VALUES(NEW.GID,NEW.DETECTED_AT,'','[]'); END";
    static final String FOLLOW_DELETE_TRIGGER =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_FOLLOW_UNREAD_DELETE AFTER DELETE ON LOCAL_UNREAD_GALLERY " +
                    "WHEN OLD.SOURCE_TYPE='LOCAL_FOLLOW' BEGIN " +
                    "DELETE FROM LOCAL_FOLLOW_UPDATES WHERE GID=OLD.GID AND NOT EXISTS " +
                    "(SELECT 1 FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=OLD.SOURCE_TYPE AND GID=OLD.GID); END";
    static final String DROP_ORPHAN_HISTORY =
            "DELETE FROM LOCAL_FOLLOW_UPDATES WHERE NOT EXISTS (SELECT 1 FROM LOCAL_UNREAD_GALLERY " +
                    "WHERE SOURCE_TYPE='LOCAL_FOLLOW' AND GID=LOCAL_FOLLOW_UPDATES.GID)";
    static final String RESTORE_MISSING_CARDS =
            "INSERT OR IGNORE INTO LOCAL_FOLLOW_UPDATES(GID,FIRST_SEEN_AT,GALLERY_JSON,MATCHED_TAGS_JSON) " +
                    "SELECT GID,MIN(DETECTED_AT),'','[]' FROM LOCAL_UNREAD_GALLERY " +
                    "WHERE SOURCE_TYPE='LOCAL_FOLLOW' GROUP BY GID";
    static final String RECOUNT_FOLLOWS =
            "UPDATE LOCAL_UPDATE_STATE SET COUNT=(SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY u " +
                    "WHERE u.SOURCE_TYPE='LOCAL_FOLLOW' AND u.SOURCE_KEY=LOCAL_UPDATE_STATE.SOURCE_KEY),COUNT_STATE='EXACT' " +
                    "WHERE SOURCE_TYPE='LOCAL_FOLLOW'";

    private static final String CREATE_BOOKMARK_READ =
            "CREATE TABLE IF NOT EXISTS LOCAL_BOOKMARK_READ (SOURCE_KEY TEXT NOT NULL,GID INTEGER NOT NULL," +
                    "PRIMARY KEY(SOURCE_KEY,GID)) WITHOUT ROWID";
    private static final String SKIP_READ_BOOKMARK =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_BOOKMARK_SKIP_READ BEFORE INSERT ON LOCAL_UNREAD_GALLERY " +
                    "WHEN NEW.SOURCE_TYPE='QUICK_SEARCH' AND EXISTS " +
                    "(SELECT 1 FROM LOCAL_BOOKMARK_READ WHERE SOURCE_KEY=NEW.SOURCE_KEY AND GID=NEW.GID) " +
                    "BEGIN SELECT RAISE(IGNORE); END";
    private static final String CREATE_FOLLOW_READ =
            "CREATE TABLE IF NOT EXISTS LOCAL_FOLLOW_READ (TAG_NAME TEXT NOT NULL,GID INTEGER NOT NULL," +
                    "PRIMARY KEY(TAG_NAME,GID)) WITHOUT ROWID";
    private static final String CREATE_FOLLOW_GAP =
            "CREATE TABLE IF NOT EXISTS LOCAL_FOLLOW_SCAN_GAP (ACCOUNT_KEY TEXT NOT NULL,TAG_NAME TEXT NOT NULL," +
                    "PRIMARY KEY(ACCOUNT_KEY,TAG_NAME)) WITHOUT ROWID";
    private static final String REMEMBER_FOLLOW_READ =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_FOLLOW_REMEMBER_READ AFTER DELETE ON LOCAL_UNREAD_GALLERY " +
                    "WHEN OLD.SOURCE_TYPE='LOCAL_FOLLOW' AND EXISTS " +
                    "(SELECT 1 FROM LOCAL_FOLLOW_TAG WHERE TAG_NAME=OLD.SOURCE_KEY) BEGIN " +
                    "INSERT OR IGNORE INTO LOCAL_FOLLOW_READ VALUES(OLD.SOURCE_KEY,OLD.GID); END";
    private static final String SKIP_READ_FOLLOW =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_FOLLOW_SKIP_READ BEFORE INSERT ON LOCAL_UNREAD_GALLERY " +
                    "WHEN NEW.SOURCE_TYPE='LOCAL_FOLLOW' AND EXISTS " +
                    "(SELECT 1 FROM LOCAL_FOLLOW_READ WHERE TAG_NAME=NEW.SOURCE_KEY AND GID=NEW.GID) " +
                    "BEGIN SELECT RAISE(IGNORE); END";
    private static final String REMOVE_FOLLOW_TRACKING =
            "CREATE TRIGGER IF NOT EXISTS LOCAL_FOLLOW_FORGET AFTER DELETE ON LOCAL_FOLLOW_TAG BEGIN " +
                    "DELETE FROM LOCAL_FOLLOW_READ WHERE TAG_NAME=OLD.TAG_NAME; " +
                    "DELETE FROM LOCAL_FOLLOW_SCAN_GAP WHERE TAG_NAME=OLD.TAG_NAME; END";

    private static final String[] SQL = {
            CREATE_FOLLOW_UPDATES_TABLE,
            CREATE_FOLLOW_UPDATES_INDEX,
            "CREATE TABLE IF NOT EXISTS \"LOCAL_FOLLOW_TAG\" (" +
                    "\"TAG_NAME\" TEXT PRIMARY KEY NOT NULL," +
                    "\"ADDED_AT\" INTEGER NOT NULL," +
                    "\"LAST_CHECKED_AT\" INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE IF NOT EXISTS \"SUBSCRIPTION_TAG_CACHE\" (" +
                    "\"_id\" INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "\"ACCOUNT_KEY\" TEXT NOT NULL," +
                    "\"TAG_NAME\" TEXT NOT NULL," +
                    "\"SERVER_TAG_ID\" TEXT NOT NULL DEFAULT ''," +
                    "\"WATCHED\" INTEGER NOT NULL," +
                    "\"HIDDEN\" INTEGER NOT NULL," +
                    "\"COLOR\" TEXT NOT NULL DEFAULT ''," +
                    "\"WEIGHT\" INTEGER NOT NULL DEFAULT 0," +
                    "\"FIRST_SEEN_AT\" INTEGER NOT NULL," +
                    "\"SYNCED_AT\" INTEGER NOT NULL," +
                    "UNIQUE(\"ACCOUNT_KEY\",\"TAG_NAME\"))",
            "CREATE INDEX IF NOT EXISTS \"IDX_SUBSCRIPTION_TAG_ACCOUNT\" ON " +
                    "\"SUBSCRIPTION_TAG_CACHE\" (\"ACCOUNT_KEY\")",
            "CREATE TABLE IF NOT EXISTS \"FEED_CHECKPOINT\" (" +
                    "\"_id\" INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "\"ACCOUNT_KEY\" TEXT NOT NULL," +
                    "\"SOURCE_TYPE\" TEXT NOT NULL," +
                    "\"SOURCE_KEY\" TEXT NOT NULL," +
                    "\"QUERY_SIGNATURE\" TEXT NOT NULL," +
                    "\"PREVIOUS_TIME\" INTEGER NOT NULL DEFAULT 0," +
                    "\"CURRENT_TIME\" INTEGER NOT NULL DEFAULT 0," +
                    "\"PREVIOUS_GIDS\" TEXT NOT NULL DEFAULT ''," +
                    "\"CURRENT_GIDS\" TEXT NOT NULL DEFAULT ''," +
                    "\"UPDATED_AT\" INTEGER NOT NULL," +
                    "UNIQUE(\"ACCOUNT_KEY\",\"SOURCE_TYPE\",\"SOURCE_KEY\",\"QUERY_SIGNATURE\"))",
            "CREATE TABLE IF NOT EXISTS \"SUBSCRIPTION_TAG_UPDATE_STATE\" (" +
                    "\"_id\" INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "\"ACCOUNT_KEY\" TEXT NOT NULL," +
                    "\"TAG_NAME\" TEXT NOT NULL," +
                    "\"QUERY_SIGNATURE\" TEXT NOT NULL," +
                    "\"COUNT\" INTEGER NOT NULL DEFAULT 0," +
                    "\"COUNT_STATE\" TEXT NOT NULL," +
                    "\"CHECKED_AT\" INTEGER NOT NULL," +
                    "UNIQUE(\"ACCOUNT_KEY\",\"TAG_NAME\",\"QUERY_SIGNATURE\"))",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_UPDATE_STATE\" (" +
                    "\"SOURCE_TYPE\" TEXT NOT NULL," +
                    "\"SOURCE_KEY\" TEXT NOT NULL," +
                    "\"QUERY_SIGNATURE\" TEXT NOT NULL," +
                    "\"COUNT\" INTEGER NOT NULL DEFAULT 0," +
                    "\"COUNT_STATE\" TEXT NOT NULL DEFAULT 'EXACT'," +
                    "\"CHECKED_AT\" INTEGER NOT NULL DEFAULT 0," +
                    "\"ERROR\" TEXT NOT NULL DEFAULT ''," +
                    "PRIMARY KEY(\"SOURCE_TYPE\",\"SOURCE_KEY\",\"QUERY_SIGNATURE\"))",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_UNREAD_GALLERY\" (" +
                    "\"SOURCE_TYPE\" TEXT NOT NULL," +
                    "\"SOURCE_KEY\" TEXT NOT NULL," +
                    "\"GID\" INTEGER NOT NULL," +
                    "\"DETECTED_AT\" INTEGER NOT NULL DEFAULT 0," +
                    "PRIMARY KEY(\"SOURCE_TYPE\",\"SOURCE_KEY\",\"GID\"))",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_GLOBAL_CURSOR\" (" +
                    "\"ACCOUNT_KEY\" TEXT NOT NULL," +
                    "\"JOB_TYPE\" TEXT NOT NULL," +
                    "\"QUERY_SIGNATURE\" TEXT NOT NULL," +
                    "\"CURRENT_TIME\" INTEGER NOT NULL DEFAULT 0," +
                    "\"CURRENT_GIDS\" TEXT NOT NULL DEFAULT ''," +
                    "\"UPDATED_AT\" INTEGER NOT NULL DEFAULT 0," +
                    "PRIMARY KEY(\"ACCOUNT_KEY\",\"JOB_TYPE\",\"QUERY_SIGNATURE\"))",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_REFRESH_JOB\" (" +
                    "\"_id\" INTEGER PRIMARY KEY CHECK(\"_id\"=1)," +
                    "\"JOB_TYPE\" TEXT NOT NULL," +
                    "\"METHOD\" TEXT NOT NULL," +
                    "\"STATUS\" TEXT NOT NULL," +
                    "\"PHASE\" TEXT NOT NULL DEFAULT 'PREPARING'," +
                    "\"REQUEST_INTERVAL_MS\" INTEGER NOT NULL DEFAULT 3200," +
                    "\"CURRENT_INDEX\" INTEGER NOT NULL DEFAULT 0," +
                    "\"TOTAL\" INTEGER NOT NULL DEFAULT 0," +
                    "\"PAGES\" INTEGER NOT NULL DEFAULT 0," +
                    "\"GALLERIES\" INTEGER NOT NULL DEFAULT 0," +
                    "\"CURRENT_KEY\" TEXT NOT NULL DEFAULT ''," +
                    "\"SOURCE_HOST\" TEXT NOT NULL DEFAULT ''," +
                    "\"FAILURES\" TEXT NOT NULL DEFAULT ''," +
                    "\"STARTED_AT\" INTEGER NOT NULL DEFAULT 0," +
                    "\"UPDATED_AT\" INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_REFRESH_META\" (" +
                    "\"META_KEY\" TEXT PRIMARY KEY NOT NULL," +
                    "\"META_VALUE\" TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS \"LOCAL_BASELINE_QUEUE\" (" +
                    "\"_id\" INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "\"BATCH_KEY\" TEXT NOT NULL," +
                    "\"SOURCE_TYPE\" TEXT NOT NULL," +
                    "\"SOURCE_KEY\" TEXT NOT NULL," +
                    "\"QUERY_SIGNATURE\" TEXT NOT NULL," +
                    "\"METHOD\" TEXT NOT NULL," +
                    "\"ADDED_AT\" INTEGER NOT NULL," +
                    "\"STATUS\" TEXT NOT NULL DEFAULT 'PENDING'," +
                    "\"ERROR\" TEXT NOT NULL DEFAULT ''," +
                    "UNIQUE(\"SOURCE_TYPE\",\"SOURCE_KEY\"))",
            "CREATE INDEX IF NOT EXISTS \"IDX_LOCAL_BASELINE_PENDING\" ON " +
                    "\"LOCAL_BASELINE_QUEUE\" (\"STATUS\",\"_id\")",
            FOLLOW_GID_INDEX, FOLLOW_INSERT_TRIGGER, FOLLOW_DELETE_TRIGGER,
            CREATE_BOOKMARK_READ, SKIP_READ_BOOKMARK,
            CREATE_FOLLOW_READ, CREATE_FOLLOW_GAP, REMEMBER_FOLLOW_READ, SKIP_READ_FOLLOW, REMOVE_FOLLOW_TRACKING
    };

    private static final String[] DROP_SQL = {
            "DROP TRIGGER IF EXISTS LOCAL_BOOKMARK_SKIP_READ",
            "DROP TABLE IF EXISTS LOCAL_BOOKMARK_READ",
            "DROP TRIGGER IF EXISTS LOCAL_FOLLOW_FORGET",
            "DROP TRIGGER IF EXISTS LOCAL_FOLLOW_REMEMBER_READ",
            "DROP TRIGGER IF EXISTS LOCAL_FOLLOW_SKIP_READ",
            "DROP TABLE IF EXISTS LOCAL_FOLLOW_READ",
            "DROP TABLE IF EXISTS LOCAL_FOLLOW_SCAN_GAP",
            "DROP TABLE IF EXISTS LOCAL_FOLLOW_UPDATES",
            "DROP TABLE IF EXISTS \"LOCAL_BASELINE_QUEUE\"",
            "DROP TABLE IF EXISTS \"LOCAL_REFRESH_META\"",
            "DROP TABLE IF EXISTS \"LOCAL_REFRESH_JOB\"",
            "DROP TABLE IF EXISTS \"LOCAL_GLOBAL_CURSOR\"",
            "DROP TABLE IF EXISTS \"LOCAL_UNREAD_GALLERY\"",
            "DROP TABLE IF EXISTS \"LOCAL_UPDATE_STATE\"",
            "DROP TABLE IF EXISTS \"SUBSCRIPTION_TAG_UPDATE_STATE\"",
            "DROP TABLE IF EXISTS \"FEED_CHECKPOINT\"",
            "DROP TABLE IF EXISTS \"SUBSCRIPTION_TAG_CACHE\"",
            "DROP TABLE IF EXISTS \"LOCAL_FOLLOW_TAG\""
    };

    private SubscriptionSchema() {}

    public static void createTables(Database db) {
        for (String sql : SQL) db.execSQL(sql);
    }

    public static void createTables(SQLiteDatabase db) {
        for (String sql : SQL) db.execSQL(sql);
    }

    public static void upgradeToV11(SQLiteDatabase db) {
        createTables(db);
        if (!hasColumn(db, "LOCAL_UNREAD_GALLERY", "DETECTED_AT")) {
            db.execSQL("ALTER TABLE \"LOCAL_UNREAD_GALLERY\" ADD COLUMN " +
                    "\"DETECTED_AT\" INTEGER NOT NULL DEFAULT 0");
        }
        if (!hasColumn(db, "LOCAL_REFRESH_JOB", "PHASE")) {
            db.execSQL("ALTER TABLE \"LOCAL_REFRESH_JOB\" ADD COLUMN " +
                    "\"PHASE\" TEXT NOT NULL DEFAULT 'PREPARING'");
        }
        if (!hasColumn(db, "LOCAL_REFRESH_JOB", "REQUEST_INTERVAL_MS")) {
            db.execSQL("ALTER TABLE \"LOCAL_REFRESH_JOB\" ADD COLUMN " +
                    "\"REQUEST_INTERVAL_MS\" INTEGER NOT NULL DEFAULT 3200");
        }
    }

    public static void upgradeToV15(SQLiteDatabase db) {
        // History starts empty: legacy unread rows have neither tokens nor gallery snapshots.
        db.execSQL(CREATE_FOLLOW_UPDATES_TABLE);
        db.execSQL(CREATE_FOLLOW_UPDATES_INDEX);
    }

    public static void upgradeToV16(SQLiteDatabase db) {
        // importDB also upgrades external backups without SQLiteOpenHelper's transaction.
        db.beginTransaction();
        try {
            db.execSQL(FOLLOW_GID_INDEX);
            db.execSQL(DROP_ORPHAN_HISTORY);
            db.execSQL(RESTORE_MISSING_CARDS);
            db.execSQL(RECOUNT_FOLLOWS);
            db.execSQL(FOLLOW_INSERT_TRIGGER);
            db.execSQL(FOLLOW_DELETE_TRIGGER);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public static void upgradeToV17(SQLiteDatabase db) {
        upgradeToV17(new org.greenrobot.greendao.database.StandardDatabase(db));
    }

    static void upgradeToV17(Database db) {
        db.beginTransaction();
        try {
            db.execSQL(CREATE_FOLLOW_READ);
            db.execSQL(CREATE_FOLLOW_GAP);
            db.execSQL(REMEMBER_FOLLOW_READ);
            db.execSQL(SKIP_READ_FOLLOW);
            db.execSQL(REMOVE_FOLLOW_TRACKING);
            // A removed tag could previously be recreated by a scan that was in flight.
            String orphan = " AND SOURCE_KEY NOT IN (SELECT TAG_NAME FROM LOCAL_FOLLOW_TAG)";
            db.execSQL("DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE='LOCAL_FOLLOW'" + orphan);
            db.execSQL("DELETE FROM LOCAL_UPDATE_STATE WHERE SOURCE_TYPE='LOCAL_FOLLOW'" + orphan);
            db.execSQL("DELETE FROM FEED_CHECKPOINT WHERE SOURCE_TYPE LIKE 'LOCAL_FOLLOW%'" + orphan);

            // v16 saved PARTIAL globally and advanced the last writer's checkpoint.
            db.execSQL("INSERT OR IGNORE INTO LOCAL_FOLLOW_SCAN_GAP " +
                    "SELECT f.ACCOUNT_KEY,f.SOURCE_KEY FROM FEED_CHECKPOINT f JOIN LOCAL_UPDATE_STATE s " +
                    "ON s.SOURCE_TYPE='LOCAL_FOLLOW' AND s.SOURCE_KEY=f.SOURCE_KEY " +
                    "AND s.QUERY_SIGNATURE=f.QUERY_SIGNATURE AND s.COUNT_STATE='PARTIAL' " +
                    "WHERE f.SOURCE_TYPE='LOCAL_FOLLOW_SYNC' AND f._id=(SELECT p._id FROM FEED_CHECKPOINT p " +
                    "WHERE p.SOURCE_TYPE=f.SOURCE_TYPE AND p.SOURCE_KEY=f.SOURCE_KEY AND " +
                    "p.QUERY_SIGNATURE=f.QUERY_SIGNATURE ORDER BY p.UPDATED_AT DESC,p._id DESC LIMIT 1)");
            String usablePrevious = "PREVIOUS_TIME>0 AND PREVIOUS_TIME<=\"CURRENT_TIME\"";
            db.execSQL("UPDATE FEED_CHECKPOINT SET \"CURRENT_TIME\"=CASE WHEN " + usablePrevious +
                    " THEN PREVIOUS_TIME ELSE MIN(\"CURRENT_TIME\",(SELECT ADDED_AT/1000+1 FROM LOCAL_FOLLOW_TAG " +
                    "WHERE TAG_NAME=SOURCE_KEY)) END,CURRENT_GIDS=CASE WHEN " + usablePrevious +
                    " THEN PREVIOUS_GIDS ELSE '' END WHERE SOURCE_TYPE='LOCAL_FOLLOW_SYNC' AND EXISTS " +
                    "(SELECT 1 FROM LOCAL_FOLLOW_SCAN_GAP g WHERE g.TAG_NAME=SOURCE_KEY " +
                    "AND g.ACCOUNT_KEY=FEED_CHECKPOINT.ACCOUNT_KEY)");
            // The Chinese feed cannot establish coverage for another language. Recover from
            // enrollment when that legacy checkpoint has no trustworthy query-specific frontier.
            db.execSQL("UPDATE FEED_CHECKPOINT SET \"CURRENT_TIME\"=(SELECT ADDED_AT/1000+1 FROM LOCAL_FOLLOW_TAG " +
                    "WHERE TAG_NAME=SOURCE_KEY),CURRENT_GIDS='',PREVIOUS_TIME=0,PREVIOUS_GIDS='' " +
                    "WHERE SOURCE_TYPE='LOCAL_FOLLOW_SYNC' AND SOURCE_KEY LIKE 'language:%' " +
                    "AND SOURCE_KEY<>'language:chinese'");
            // COUNT held the raw relationship count even when v16 persisted the display cap.
            db.execSQL("UPDATE LOCAL_UPDATE_STATE SET COUNT_STATE='EXACT' WHERE SOURCE_TYPE='QUICK_SEARCH' " +
                    "AND COUNT_STATE='LOWER_BOUND' AND COUNT=(SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY u " +
                    "WHERE u.SOURCE_TYPE=LOCAL_UPDATE_STATE.SOURCE_TYPE AND u.SOURCE_KEY=LOCAL_UPDATE_STATE.SOURCE_KEY) " +
                    "AND EXISTS (SELECT 1 FROM FEED_CHECKPOINT f WHERE f.SOURCE_TYPE='BOOKMARK_SYNC' " +
                    "AND f.SOURCE_KEY=LOCAL_UPDATE_STATE.SOURCE_KEY AND f.QUERY_SIGNATURE=LOCAL_UPDATE_STATE.QUERY_SIGNATURE)");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public static void upgradeToV18(SQLiteDatabase db) {
        upgradeToV18(new org.greenrobot.greendao.database.StandardDatabase(db));
    }

    static void upgradeToV18(Database db) {
        db.beginTransaction();
        try {
            db.execSQL(CREATE_BOOKMARK_READ);
            db.execSQL(SKIP_READ_BOOKMARK);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static boolean hasColumn(SQLiteDatabase db, String table, String column) {
        try (android.database.Cursor cursor = db.rawQuery(
                "PRAGMA table_info(\"" + table + "\")", null)) {
            int nameIndex = cursor.getColumnIndex("name");
            while (cursor.moveToNext()) {
                if (column.equalsIgnoreCase(cursor.getString(nameIndex))) return true;
            }
        }
        return false;
    }

    public static void dropTables(Database db) {
        for (String sql : DROP_SQL) db.execSQL(sql);
    }
}
