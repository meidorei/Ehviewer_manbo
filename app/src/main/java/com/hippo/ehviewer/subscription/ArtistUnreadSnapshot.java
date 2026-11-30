package com.hippo.ehviewer.subscription;

import com.hippo.ehviewer.client.data.GalleryInfo;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The artist's unread batch as it was when the list was opened. */
public record ArtistUnreadSnapshot(long lastRowId, Set<Long> gids, int count,
                                   boolean lowerBound, boolean hadUpdateBadge) {
    public ArtistUnreadSnapshot {
        gids = Collections.unmodifiableSet(new LinkedHashSet<>(gids));
    }

    /** Use the time boundary only when neither the stored batch nor the entry badge showed updates. */
    public boolean usesUnreadMarker() {
        return !gids.isEmpty() || count > 0 || lowerBound || hadUpdateBadge;
    }

    public FeedBoundary displayBoundary(FeedBoundary savedBoundary) {
        return usesUnreadMarker() ? FeedBoundary.EMPTY : savedBoundary;
    }

    public boolean hasUnmatchedUpdates(List<GalleryInfo> galleries) {
        if (gids.isEmpty()) return usesUnreadMarker();
        if (count > gids.size()) return true;
        Set<Long> unmatched = new HashSet<>(gids);
        for (GalleryInfo gallery : galleries) {
            unmatched.remove(gallery.gid);
        }
        return !unmatched.isEmpty();
    }

    public int lastMatch(List<GalleryInfo> galleries) {
        if (!gids.isEmpty()) {
            for (int i = galleries.size() - 1; i >= 0; i--) {
                if (gids.contains(galleries.get(i).gid)) return i;
            }
        }
        return -1;
    }
}
