package com.hippo.widget;

import com.hippo.lib.yorozuya.collect.IntList;
import org.junit.Test;

import static org.junit.Assert.*;

public class ContentPageWindowTest {
    private static IntList ends(int... positions) {
        IntList list = new IntList(positions.length);
        for (int position : positions) list.add(position);
        return list;
    }

    @Test public void cursorWindowAdvancesWithoutInventingTotalPageCount() {
        ContentPageWindow window = new ContentPageWindow(0, 1, -1, ends(20, 40, 47), 47);
        assertEquals(3, window.end);
        assertEquals(-1, window.pages);
        assertEquals(40, window.dividers.get(1));
    }

    @Test public void validEmptyPagesAndNonzeroStartSurvive() {
        ContentPageWindow window = new ContentPageWindow(4, 6, 6, ends(5, 5, 7), 7);
        assertEquals(4, window.start);
        assertEquals(7, window.end);
        assertEquals(7, window.pages);
        assertEquals(5, window.dividers.get(1));
    }

    @Test public void missingOrUnsafeBoundsKeepLoadedDataAsOnePage() {
        for (IntList dividers : new IntList[]{null, ends(), ends(7), ends(6, 4, 7), ends(3, 8), ends(3, 6)}) {
            ContentPageWindow window = new ContentPageWindow(2, 4, 8, dividers, 7);
            assertEquals(2, window.start);
            assertEquals(3, window.end);
            assertEquals(8, window.pages);
            assertEquals(1, window.dividers.size());
            assertEquals(7, window.dividers.get(0));
        }
    }

    @Test public void negativeJumpSentinelIsNotAPage() {
        ContentPageWindow window = new ContentPageWindow(-996, -995, -1, ends(10), 10);
        assertEquals(0, window.start);
        assertEquals(1, window.end);
        assertEquals(-1, window.pages);
    }

    @Test public void stateBeforeFirstResponseRemainsEmpty() {
        ContentPageWindow window = new ContentPageWindow(0, 0, 0, ends(), 0);
        assertEquals(0, window.pages);
        assertEquals(0, window.end);
        assertTrue(window.dividers.isEmpty());
    }

    @Test public void savedDividersDoNotAliasLiveList() {
        IntList original = ends(4, 12);
        IntList copy = ContentPageWindow.snapshot(original);
        original.clear();
        original.add(7);
        assertEquals(2, copy.size());
        assertEquals(4, copy.get(0));
        assertEquals(12, copy.get(1));
    }
}
