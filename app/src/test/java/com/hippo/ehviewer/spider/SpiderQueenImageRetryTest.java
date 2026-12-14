package com.hippo.ehviewer.spider;

import org.junit.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;

import static com.hippo.ehviewer.spider.ImageDownloadRetry.Action.*;
import static org.junit.Assert.*;

public class SpiderQueenImageRetryTest {
    @Test public void retryTwiceThenReloadOnlyOnce() {
        ImageDownloadRetry retry = new ImageDownloadRetry();
        assertEquals(RETRY_SAME, retry.next("nl", false));
        assertEquals(RETRY_SAME, retry.next("nl", false));
        assertEquals(RELOAD_SOURCE, retry.next("nl", false));
        assertEquals(FAIL, retry.next("new", false));
        assertEquals(FAIL, retry.next("new", true));
    }

    @Test public void timeoutChangesSourceImmediately() {
        ImageDownloadRetry retry = new ImageDownloadRetry();
        assertEquals(RELOAD_SOURCE, retry.next("nl", true));
        assertEquals(FAIL, retry.next("nl", true));
        assertTrue(ImageDownloadRetry.isTimeout(new IOException(new SocketTimeoutException())));
        assertFalse(ImageDownloadRetry.isTimeout(new IOException()));
    }

    @Test public void noChangeOfSourceWithoutAKey() {
        for (String key : new String[]{null, ""}) {
            assertEquals(FAIL, new ImageDownloadRetry().next(key, true));
            ImageDownloadRetry retry = new ImageDownloadRetry();
            assertEquals(RETRY_SAME, retry.next(key, false));
            assertEquals(RETRY_SAME, retry.next(key, false));
            assertEquals(FAIL, retry.next(key, false));
        }
    }
}
