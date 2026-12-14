package com.hippo.ehviewer.client;

import org.junit.Test;

import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class TimedDnsTest {
    @Test public void passesResultsAndOriginalLookupErrorsThrough() throws Exception {
        List<InetAddress> addresses = Collections.singletonList(InetAddress.getLoopbackAddress());
        assertSame(addresses, TimedDns.lookup(host -> addresses, "example.invalid", 1000));
        UnknownHostException original = new UnknownHostException();
        assertSame(original, assertThrows(UnknownHostException.class,
                () -> TimedDns.lookup(host -> { throw original; }, "example.invalid", 1000)));
    }

    @Test(timeout = 4000) public void timesOutStalledLookupAndCancelsWork() throws Exception {
        CountDownLatch cancelled = new CountDownLatch(1);
        UnknownHostException failure = assertThrows(UnknownHostException.class,
                () -> TimedDns.lookup(host -> {
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException e) {
                        cancelled.countDown();
                    }
                    return Collections.emptyList();
                }, "example.invalid", 250));
        assertTrue(failure.getCause() instanceof SocketTimeoutException);
        assertTrue(cancelled.await(1, TimeUnit.SECONDS));
    }

    @Test public void interruptionIsPreserved() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(UnknownHostException.class, () -> TimedDns.lookup(host -> {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                return Collections.emptyList();
            }, "example.invalid", 1000));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
