package com.hippo.ehviewer.ui.scene.download.part;

import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.reader.ReadingQueueSnapshot;

import java.util.ArrayList;
import java.util.List;

/** Display rules for the download list. */
public final class DownloadListPolicy {
    public interface Availability {
        boolean isAvailable(long gid);
    }

    private DownloadListPolicy() {}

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
