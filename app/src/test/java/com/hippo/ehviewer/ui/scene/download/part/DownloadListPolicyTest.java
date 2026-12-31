package com.hippo.ehviewer.ui.scene.download.part;

import static org.junit.Assert.*;
import com.hippo.ehviewer.dao.DownloadInfo;
import com.hippo.ehviewer.reader.ReadingQueueSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class DownloadListPolicyTest {
    private ReadingQueueSnapshot.Progress watched(int page, int total) {
        return ReadingQueueSnapshot.from(Arrays.asList(
                new ReadingQueueSnapshot.Entry(1L, page, total))).get(1L);
    }

    @Test public void resumePositionUsesOneBasedPagesAndHidesInvalidHeaders() {
        assertEquals("1/12", DownloadListPolicy.resumeText(0, 12, null));
        assertEquals("12/12", DownloadListPolicy.resumeText(11, 12, null));
        assertNull(DownloadListPolicy.resumeText(-1, 12, null));
        assertNull(DownloadListPolicy.resumeText(0, 0, null));
        assertNull(DownloadListPolicy.resumeText(12, 12, null));
    }

    @Test public void onlyAnExactWatchedProgressMatchHidesTheResumePosition() {
        assertNull(DownloadListPolicy.resumeText(5, 12, watched(6, 12)));
        assertEquals("1/12", DownloadListPolicy.resumeText(0, 12, watched(6, 12)));
        assertEquals("6/14", DownloadListPolicy.resumeText(5, 14, watched(6, 12)));
        assertEquals("6/12", DownloadListPolicy.resumeText(5, 12, watched(0, 0)));
    }

    private DownloadInfo info(long gid) {
        return new DownloadInfo(gid);
    }

    @Test public void pageOffsetsCannotSelectAnotherDownloadOrPartOfTheLastPage() {
        List<DownloadInfo> source = new ArrayList<>();
        for (long gid = 1; gid <= 501; gid++) source.add(info(gid));
        int second = DownloadPaginationPolicy.positionInList(1, 501, 50, 1, true);
        int nextPage = DownloadPaginationPolicy.positionInList(1, 501, 50, 2, true);
        int pastEnd = DownloadPaginationPolicy.positionInList(1, 501, 50, 11, true);
        assertEquals(source.get(1), DownloadListPolicy.resolveSelection(
                source, Arrays.asList(second), new long[]{2}).get(0));
        assertTrue(DownloadListPolicy.resolveSelection(
                source, Arrays.asList(nextPage), new long[]{2}).isEmpty());
        assertTrue(DownloadListPolicy.resolveSelection(
                source, Arrays.asList(500, pastEnd), new long[]{501, 2}).isEmpty());
    }

    @Test public void selectionMustMatchEveryStableIdAndKeepsDisplayOrder() {
        List<DownloadInfo> source = Arrays.asList(info(9), info(3), info(7));
        List<Integer> indices = Arrays.asList(0, 1);
        assertEquals(source.subList(0, 2),
                DownloadListPolicy.resolveSelection(source, indices, new long[]{3, 9}));
        assertTrue(DownloadListPolicy.resolveSelection(source, indices, new long[]{3}).isEmpty());
        assertTrue(DownloadListPolicy.resolveSelection(source, indices, new long[]{3, 7}).isEmpty());
        assertTrue(DownloadListPolicy.resolveSelection(
                source, Arrays.asList(0, 0), new long[]{9, 9}).isEmpty());
        assertTrue(DownloadListPolicy.resolveSelection(
                source, Arrays.asList(0, 3), new long[]{7, 9}).isEmpty());
    }

    @Test public void fixedSizeFilteredListRetainsOrderAndDoesNotMutateSource() {
        DownloadInfo first = info(3), second = info(1), third = info(2);
        List<DownloadInfo> source = Arrays.asList(first, second, third);
        List<DownloadInfo> retained = DownloadListPolicy.retainAvailable(source, gid -> gid != 1);
        assertEquals(Arrays.asList(first, third), retained);
        assertEquals(3, source.size());
        retained.clear();
        assertEquals(3, source.size());
    }

    @Test public void delayedSearchResultCannotRestoreDeletedGids() {
        List<DownloadInfo> source = Arrays.asList(info(3), info(1), info(2));
        Set<Long> available = new HashSet<>(Arrays.asList(1L, 2L, 3L));
        available.remove(1L);
        available.remove(3L);
        List<DownloadInfo> retained = DownloadListPolicy.retainAvailable(source, available::contains);
        assertEquals(1, retained.size());
        assertEquals(2, retained.get(0).gid);
    }

    @Test public void nullAndDeletedOnlyResultsAreEmpty() {
        assertTrue(DownloadListPolicy.retainAvailable(null, gid -> true).isEmpty());
        assertTrue(DownloadListPolicy.retainAvailable(
                Arrays.asList(null, info(1)), gid -> false).isEmpty());
    }
}
