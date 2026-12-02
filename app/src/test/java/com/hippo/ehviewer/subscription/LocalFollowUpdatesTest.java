package com.hippo.ehviewer.subscription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hippo.ehviewer.client.data.GalleryInfo;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class LocalFollowUpdatesTest {
    @Test public void gallerySnapshotPreservesDisplayAndNavigationData() {
        GalleryInfo gallery = gallery(42, 1700000000L);
        gallery.token = "ab123";
        gallery.title = "中文, \"标题\"\n下一行";
        gallery.titleJpn = "原題";
        gallery.thumb = "https://example.invalid/cover.jpg";
        gallery.category = 8;
        gallery.posted = "2026-11-10";
        gallery.uploader = "uploader";
        gallery.rating = 4.5f;
        gallery.rated = true;
        gallery.simpleLanguage = "ZH";
        gallery.pages = 72;
        gallery.thumbWidth = 120;
        gallery.thumbHeight = 180;

        GalleryInfo restored = LocalFollowUpdateCodec.decodeGallery(
                LocalFollowUpdateCodec.encodeGallery(gallery));
        assertEquals(gallery.gid, restored.gid);
        assertEquals(gallery.token, restored.token);
        assertEquals(gallery.title, restored.title);
        assertEquals(gallery.titleJpn, restored.titleJpn);
        assertEquals(gallery.thumb, restored.thumb);
        assertEquals(gallery.category, restored.category);
        assertEquals(gallery.posted, restored.posted);
        assertEquals(gallery.postedTimestamp, restored.postedTimestamp);
        assertEquals(gallery.uploader, restored.uploader);
        assertEquals(gallery.rating, restored.rating, 0);
        assertEquals(gallery.rated, restored.rated);
        assertEquals(gallery.simpleLanguage, restored.simpleLanguage);
        assertEquals(gallery.pages, restored.pages);
        assertEquals(gallery.thumbWidth, restored.thumbWidth);
        assertEquals(gallery.thumbHeight, restored.thumbHeight);
        assertEquals(-2, restored.favoriteSlot);
    }

    @Test public void optionalSnapshotFieldsRemainOptional() {
        GalleryInfo restored = LocalFollowUpdateCodec.decodeGallery(
                LocalFollowUpdateCodec.encodeGallery(gallery(42, 123)));
        assertNull(restored.titleJpn);
        assertNull(restored.simpleLanguage);
        assertFalse(restored.rated);
    }

    @Test public void snapshotsUseExactScanDeltaIncludingNewGidInBoundarySecond() {
        GalleryInfo newer = gallery(80, 101);
        GalleryInfo sameSecondNew = gallery(61, 100);
        List<GalleryInfo> input = Arrays.asList(newer, gallery(60, 100),
                sameSecondNew, gallery(61, 100), gallery(10, 99));
        List<Long> delta = LocalFollowRepository.collectNewGids(
                new FeedBoundary(100, Collections.singleton(60L)), input);
        assertEquals(Arrays.asList(80L, 61L), delta);
    }

    @Test public void scanAfterClearRetainsCheckpointAndOnlyNewGalleriesEnterHistory() {
        GalleryInfo previous = gallery(42, 100);
        GalleryInfo added = gallery(43, 101);
        FeedBoundary checkpoint = new FeedBoundary(100, Collections.singleton(42L));
        List<GalleryInfo> page = Arrays.asList(added, previous);
        List<Long> delta = LocalFollowRepository.collectNewGids(checkpoint, page);
        assertEquals(Collections.singletonList(43L), delta);
    }

    @Test public void baselineNeverProducesHistory() {
        List<GalleryInfo> input = Collections.singletonList(gallery(42, 100));
        assertTrue(LocalFollowRepository.collectNewGids(FeedBoundary.EMPTY, input).isEmpty());
    }

    @Test public void scanIncludesEveryNewGidBeyondTwentyOne() {
        List<GalleryInfo> input = new ArrayList<>();
        for (long gid = 80; gid >= 30; gid--) input.add(gallery(gid, 100));
        List<Long> delta = LocalFollowRepository.collectNewGids(
                new FeedBoundary(99, Collections.singleton(1L)), input);
        assertEquals(51, delta.size());
    }

    private static GalleryInfo gallery(long gid, long posted) {
        GalleryInfo gallery = new GalleryInfo();
        gallery.gid = gid;
        gallery.token = "token" + gid;
        gallery.postedTimestamp = posted;
        return gallery;
    }
}
