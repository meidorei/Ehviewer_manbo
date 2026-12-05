package com.hippo.ehviewer.ui.scene.download.part;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class MyPageChangeListenerTest implements MyPageChangeListener.PageChangeCallback {
    private final List<String> events = new ArrayList<>();
    private final MyPageChangeListener listener = new MyPageChangeListener(this);

    @Override public void onPageChanged(int page) { events.add("page " + page); }
    @Override public void onPageSizeChanged(int count) { events.add("size " + count); }

    @Test public void initializationEchoAndDuplicateEventsDoNotRefresh() {
        listener.sync(2, 50);
        listener.onPerPageCountChanged(50);
        listener.onPageSelectedChanged(2, 1, 11, 501);
        listener.onPageSelectedChanged(3, 2, 11, 501);
        listener.onPageSelectedChanged(3, 3, 11, 501);
        listener.onPerPageCountChanged(100);
        listener.onPerPageCountChanged(100);
        assertEquals(Arrays.asList("page 3", "size 100"), events);
    }

    @Test public void firstRealPageAfterRebindIsHandledEvenWithoutAnEcho() {
        listener.sync(11, 50);
        listener.sync(6, 100);
        listener.onPageSelectedChanged(5, 6, 6, 501);
        assertEquals(Arrays.asList("page 5"), events);
    }
}
