package com.hippo.ehviewer.ui.scene.download.part;

import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.reader.ReadingQueueSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Display rules for the download list. */
public final class DownloadListPolicy {
    public interface Availability {
        boolean isAvailable(long gid);
    }

    private DownloadListPolicy() {}

    /** Resolve the entire selection in display order, or reject it if any stable ID changed. */
    static <T extends GalleryInfo> List<T> resolveSelection(List<T> source,
            List<Integer> indices, long[] checkedIds) {
        if (indices.size() != checkedIds.length) return Collections.emptyList();
        Set<Long> remaining = new HashSet<>();
        for (long id : checkedIds) remaining.add(id);
        List<T> result = new ArrayList<>(indices.size());
        for (int index : indices) {
            if (index < 0 || index >= source.size()) return Collections.emptyList();
            T item = source.get(index);
            if (item == null || !remaining.remove(item.gid)) return Collections.emptyList();
            result.add(item);
        }
        return result;
    }

    // Resetting the resume position does not change the last page shown in the reading queue.
    static String resumeText(int startPage, int pages, ReadingQueueSnapshot.Progress watched) {
        if (startPage < 0 || startPage >= pages) return null;
        int current = startPage + 1;
        if (watched != null && current == watched.currentPage && pages == watched.totalPages) {
            return null;
        }
        return current + "/" + pages;
    }

    public static <T extends GalleryInfo> List<T> retainAvailable(List<T> source,
            Availability available) {
        List<T> result = new ArrayList<>();
        if (source != null) {
            for (T info : source) {
                if (info != null && available.isAvailable(info.gid)) {
                    result.add(info);
                }
            }
        }
        return result;
    }
}
