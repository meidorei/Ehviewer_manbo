package com.hippo.ehviewer.subscription;

import com.hippo.ehviewer.client.data.GalleryInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A direct tag query may publish its first page, or finish a previously uncovered interval. */
final class FollowTagScan {
    final List<GalleryInfo> galleries = new ArrayList<>();
    boolean covered;

    static boolean matchesChineseFeed(String tag) {
        return !tag.startsWith("language:") || tag.equals("language:chinese");
    }

    static List<String> chineseFeedTags(List<String> tags) {
        List<String> eligible = new ArrayList<>();
        for (String tag : tags) {
            if (matchesChineseFeed(tag)) eligible.add(tag);
        }
        return eligible;
    }

    /** A host switch discards this query's pages and restarts against the new site's checkpoint. */
    static FollowTagScan read(String url, FeedBoundary previous, boolean fillGap,
                              UnifiedGlobalScan.PageSource source, UnifiedGlobalScan.StopCheck stop) throws Throwable {
        FollowTagScan result = new FollowTagScan();
        Set<String> visited = new HashSet<>();
        long oldest = Long.MAX_VALUE;
        FeedBoundary target = previous;
        while (url != null) {
            stop.check();
            visited.add(url);
            UnifiedGlobalScan.Page page = source.fetch(url);
            stop.check();
            if (page.hostChanged) return null;
            if (page.next != null && visited.contains(page.next)) throw new IllegalStateException("追更分页地址重复");
            oldest = GlobalScanPolicy.validatePageOrder(page.items, oldest);
            result.galleries.addAll(page.items);
            if (target.isEmpty()) target = LocalFollowRepository.boundaryOf(page.items);
            result.covered = GlobalScanPolicy.coversCursor(target, page.items, page.next != null);
            if (result.covered || (!fillGap && !previous.isEmpty() && !result.galleries.isEmpty())) break;
            url = page.next;
        }
        return result;
    }
}
