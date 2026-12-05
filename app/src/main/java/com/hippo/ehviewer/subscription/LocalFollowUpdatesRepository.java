package com.hippo.ehviewer.subscription;

import android.database.Cursor;

import com.hippo.ehviewer.EhDB;
import com.hippo.ehviewer.client.data.GalleryInfo;

import org.greenrobot.greendao.database.Database;

import java.util.ArrayList;
import java.util.List;

/** A card exists while at least one local follow still owns an unread relationship. */
public final class LocalFollowUpdatesRepository {
    public static final int PAGE_SIZE = 50;
    private static final LocalFollowUpdatesRepository INSTANCE = new LocalFollowUpdatesRepository();

    static final String LIST_SQL =
            "SELECT page.GID,page.GALLERY_JSON,u.SOURCE_KEY FROM " +
                    "(SELECT GID,GALLERY_JSON,FIRST_SEEN_AT FROM LOCAL_FOLLOW_UPDATES " +
                    "ORDER BY FIRST_SEEN_AT DESC,GID DESC LIMIT ?) page " +
                    "JOIN LOCAL_UNREAD_GALLERY u ON u.SOURCE_TYPE='LOCAL_FOLLOW' AND u.GID=page.GID " +
                    "ORDER BY page.FIRST_SEEN_AT DESC,page.GID DESC,u.SOURCE_KEY";
    static final String ANCHOR_POSITION_SQL =
            "SELECT COUNT(*) FROM LOCAL_FOLLOW_UPDATES p JOIN LOCAL_FOLLOW_UPDATES anchor " +
                    "ON anchor.GID=? WHERE p.FIRST_SEEN_AT>anchor.FIRST_SEEN_AT OR " +
                    "(p.FIRST_SEEN_AT=anchor.FIRST_SEEN_AT AND p.GID>anchor.GID)";
    static final String SAVE_METADATA_SQL =
            "UPDATE LOCAL_FOLLOW_UPDATES SET GALLERY_JSON=? WHERE GID=?";
    static final String READ_GID_SQL =
            "DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE='LOCAL_FOLLOW' AND GID=?";
    static final String RECOUNT_GID_SQL =
            "UPDATE LOCAL_UPDATE_STATE SET COUNT=(SELECT COUNT(*) FROM LOCAL_UNREAD_GALLERY u " +
                    "WHERE u.SOURCE_TYPE='LOCAL_FOLLOW' AND u.SOURCE_KEY=LOCAL_UPDATE_STATE.SOURCE_KEY AND u.GID<>?) " +
                    "WHERE SOURCE_TYPE='LOCAL_FOLLOW' AND SOURCE_KEY IN " +
                    "(SELECT SOURCE_KEY FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE='LOCAL_FOLLOW' AND GID=?)";
    static final String CLEAR_UNREAD_SQL = "DELETE FROM LOCAL_UNREAD_GALLERY WHERE SOURCE_TYPE=?";
    static final String CLEAR_COUNTS_SQL =
            "UPDATE LOCAL_UPDATE_STATE SET COUNT=0,COUNT_STATE=" +
                    "CASE WHEN COUNT_STATE='PARTIAL' THEN 'PARTIAL' ELSE 'EXACT' END WHERE SOURCE_TYPE=?";

    private LocalFollowUpdatesRepository() {}

    public static LocalFollowUpdatesRepository getInstance() { return INSTANCE; }

    public static final class Entry {
        public final GalleryInfo gallery;
        public final List<String> matchedTags = new ArrayList<>();

        private Entry(long gid, String snapshot) {
            gallery = snapshot.isEmpty() ? new GalleryInfo() : LocalFollowUpdateCodec.decodeGallery(snapshot);
            gallery.gid = gid;
        }
    }

    public List<Entry> listUpdates(int limit) {
        List<Entry> entries = new ArrayList<>();
        try (Cursor cursor = EhDB.getDatabase().rawQuery(LIST_SQL, new String[]{Integer.toString(limit)})) {
            Entry entry = null;
            while (cursor.moveToNext()) {
                long gid = cursor.getLong(0);
                if (entry == null || entry.gallery.gid != gid) {
                    entry = new Entry(gid, cursor.getString(1));
                    entries.add(entry);
                }
                entry.matchedTags.add(cursor.getString(2));
            }
        }
        return entries;
    }

    public int anchorPosition(long gid) {
        try (Cursor cursor = EhDB.getDatabase().rawQuery(ANCHOR_POSITION_SQL,
                new String[]{Long.toString(gid)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    public void clearAllUpdates() {
        Database db = EhDB.getDatabase();
        Object[] follow = {LocalFollowRepository.SOURCE_FOLLOW};
        db.beginTransaction();
        try {
            db.execSQL(CLEAR_UNREAD_SQL, follow);
            db.execSQL(CLEAR_COUNTS_SQL, follow);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** All detail entry points share this idempotent write after successful display. */
    public void markReadIfExists(long gid) {
        if (gid <= 0) return;
        Database db = EhDB.getDatabase();
        db.beginTransaction();
        try {
            db.execSQL(RECOUNT_GID_SQL, new Object[]{gid, gid});
            db.execSQL(READ_GID_SQL, new Object[]{gid});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    static void updateMetadata(Database db, List<GalleryInfo> galleries) {
        for (GalleryInfo gallery : galleries) {
            db.execSQL(SAVE_METADATA_SQL, new Object[]{LocalFollowUpdateCodec.encodeGallery(gallery), gallery.gid});
        }
    }
}
