package com.hippo.ehviewer.spider;

import com.hippo.beerbelly.SimpleDiskCache;
import com.hippo.io.AbortableOutputStreamPipe;
import com.hippo.streampipe.InputStreamPipe;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.SocketTimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;

public class ImageTransferTest {
    private static final byte[] DATA = {(byte) 0xff, (byte) 0xd8, 1, (byte) 0xff, (byte) 0xd9};
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private SimpleDiskCache cache;

    @After public void closeTestCache() throws Exception {
        if (cache == null) return;
        // SimpleDiskCache has no public close. Release its journal before Windows removes the fixture.
        Field field = SimpleDiskCache.class.getDeclaredField("mDiskLruCache");
        field.setAccessible(true);
        ((Closeable) field.get(cache)).close();
    }

    @Test public void timeoutAbortsOnlyNewCacheWriteAndAllowsRetry() throws Exception {
        cache = new SimpleDiskCache(folder.newFolder(), 1024 * 1024);
        ImageTransfer.Destination destination = () -> cache.getOutputStreamPipe("page");
        assertTrue(ImageTransfer.write(new ByteArrayInputStream(DATA), DATA.length, destination, (n, count) -> {}));
        InputStream stalled = new InputStream() {
            private int reads;
            @Override public int read() throws IOException {
                if (reads++ == 0) return 255;
                throw new SocketTimeoutException();
            }
        };
        assertThrows(SocketTimeoutException.class, () -> ImageTransfer.write(stalled, DATA.length,
                destination, (n, count) -> {}));
        InputStreamPipe old = cache.getInputStreamPipe("page");
        assertNotNull(old);
        old.obtain();
        try {
            assertArrayEquals(DATA, old.open().readAllBytes());
        } finally {
            old.close();
            old.release();
        }
        assertTrue(ImageTransfer.write(new ByteArrayInputStream(DATA), -1, destination, (n, count) -> {}));
    }

    @Test public void partialAndPlainTextResponsesAreNotCommitted() {
        for (byte[] data : new byte[][]{{(byte) 0xff}, {65, 66, 67}}) {
            Sink sink = new Sink();
            assertThrows(IOException.class, () -> ImageTransfer.write(new ByteArrayInputStream(data),
                    3L, () -> sink, (n, count) -> {}));
            assertTrue(sink.aborted);
            assertTrue(sink.released);
            assertFalse(sink.closed);
        }
    }

    @Test public void neverOpensOutputForEmptyResponse() {
        assertThrows(IOException.class, () -> ImageTransfer.write(new ByteArrayInputStream(new byte[0]),
                0, () -> { throw new AssertionError(); }, (n, count) -> {}));
    }

    @Test public void storageErrorStopsWithoutNetworkRetry() throws Exception {
        Sink sink = new Sink();
        sink.output = new OutputStream() {
            @Override public void write(int b) throws IOException { throw new IOException("Full"); }
        };
        assertFalse(ImageTransfer.write(new ByteArrayInputStream(DATA), -1, () -> sink, (n, count) -> {}));
        assertTrue(sink.aborted);
        assertTrue(sink.released);
        assertFalse(sink.closed);
    }

    @Test public void interruptionAtEndDoesNotPublishPartialPage() throws Exception {
        Sink sink = new Sink();
        try {
            assertFalse(ImageTransfer.write(new ByteArrayInputStream(DATA), -1, () -> sink,
                    (n, count) -> Thread.currentThread().interrupt()));
            assertTrue(sink.aborted);
            assertTrue(sink.released);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test public void completeTransferReportsByteProgressAndCommits() throws Exception {
        Sink sink = new Sink();
        AtomicLong bytes = new AtomicLong();
        assertTrue(ImageTransfer.write(new ByteArrayInputStream(DATA), -1, () -> sink,
                (n, count) -> assertEquals(n, bytes.addAndGet(count))));
        assertEquals(DATA.length, bytes.get());
        assertTrue(sink.closed);
        assertTrue(sink.released);
        assertFalse(sink.aborted);
    }

    private static class Sink implements AbortableOutputStreamPipe {
        OutputStream output = new ByteArrayOutputStream();
        boolean closed;
        boolean aborted;
        boolean released;

        @Override public void obtain() {}
        @Override public OutputStream open() { return output; }
        @Override public void close() { closed = true; }
        @Override public void abort() { aborted = true; }
        @Override public void release() { released = true; }
    }
}
