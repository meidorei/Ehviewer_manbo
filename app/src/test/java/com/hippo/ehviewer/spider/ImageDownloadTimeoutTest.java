package com.hippo.ehviewer.spider;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.junit.Assert.*;

public class ImageDownloadTimeoutTest {
    private final OkHttpClient base = new OkHttpClient.Builder()
            .readTimeout(250, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build();

    @Test public void storedZeroInheritsClientAndInvalidValuesUseDefault() {
        assertSame(base, ImageDownloadTimeout.clientFor(base, 0));
        assertEquals(10, ImageDownloadTimeout.validatedSeconds(-1));
        assertEquals(10, ImageDownloadTimeout.validatedSeconds(Integer.MAX_VALUE));
        assertEquals(300, ImageDownloadTimeout.validatedSeconds(300));
        assertEquals(250, base.readTimeoutMillis());
    }

    @Test public void appliesIdleTimeoutWithoutChangingTheSharedClient() {
        OkHttpClient redirects = base.newBuilder().callTimeout(20, TimeUnit.SECONDS).build();
        OkHttpClient image = ImageDownloadTimeout.clientFor(redirects, 10);
        assertEquals(10000, image.connectTimeoutMillis());
        assertEquals(10000, image.readTimeoutMillis());
        assertEquals(10000, image.writeTimeoutMillis());
        assertEquals(0, image.callTimeoutMillis());
        assertEquals(20000, redirects.callTimeoutMillis());
        assertEquals(250, redirects.readTimeoutMillis());
        assertSame(image, ImageDownloadTimeout.clientFor(image, 10));
    }

    @Test public void slowContinuousResponseCanOutlastTheConfiguredTimeout() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ServerSocket server = listen()) {
            Future<Void> served = worker.submit(() -> {
                try (Socket peer = server.accept()) {
                    readRequest(peer);
                    OutputStream out = beginBody(peer, 6);
                    for (int i = 0; i < 6; i++) {
                        out.write('a');
                        out.flush();
                        if (i < 5) Thread.sleep(300);
                    }
                }
                return null;
            });
            assertEquals("aaaaaa", fetch(ImageDownloadTimeout.clientFor(base, 1), server));
            served.get(5, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
            base.connectionPool().evictAll();
        }
    }

    @Test public void reusedConnectionUsesEachRequestsIdleDeadline() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ServerSocket server = listen()) {
            Future<Void> served = worker.submit(() -> {
                // All three requests must use the same accepted HTTP/1.1 socket.
                try (Socket peer = server.accept()) {
                    readRequest(peer);
                    beginBody(peer, 1).write('a');
                    readRequest(peer);
                    OutputStream second = beginBody(peer, 1);
                    Thread.sleep(650);
                    second.write('b');
                    second.flush();
                    readRequest(peer);
                    beginBody(peer, 1);
                    Thread.sleep(650);
                    // If the prior request's 2 s timeout leaked, the last response would succeed.
                    try {
                        peer.getOutputStream().write('c');
                    } catch (IOException closedAfterTimeout) {
                        // The client closed the socket after its 250 ms deadline.
                    }
                }
                return null;
            });
            assertEquals("a", fetch(base, server));
            assertEquals("b", fetch(ImageDownloadTimeout.clientFor(base, 2), server));
            assertThrows(SocketTimeoutException.class, () -> fetch(ImageDownloadTimeout.clientFor(base, 0), server));
            served.get(5, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
            base.connectionPool().evictAll();
        }
    }

    private static ServerSocket listen() throws IOException {
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(5000);
        return server;
    }

    private static void readRequest(Socket peer) throws IOException {
        peer.setSoTimeout(5000);
        BufferedReader reader = new BufferedReader(new InputStreamReader(peer.getInputStream(), StandardCharsets.US_ASCII));
        String line;
        do {
            line = reader.readLine();
            if (line == null) throw new IOException("Client disconnected before completing request headers");
        } while (!line.isEmpty());
    }

    private static OutputStream beginBody(Socket peer, int length) throws IOException {
        OutputStream out = peer.getOutputStream();
        String headers = "HTTP/1.1 200 OK\r\nContent-Length: " + length + "\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return out;
    }

    private static String fetch(OkHttpClient client, ServerSocket server) throws IOException {
        Request request = new Request.Builder().url("http://127.0.0.1:" + server.getLocalPort() + "/image").build();
        try (Response response = client.newCall(request).execute()) {
            return response.body().string();
        }
    }
}
