package com.hippo.ehviewer.spider;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/** Idle read timeout for image bytes. A stored zero uses the shared client's default. */
public final class ImageDownloadTimeout {
    public static final int DEFAULT_SECONDS = 10;

    private ImageDownloadTimeout() {}

    public static int validatedSeconds(int seconds) {
        return seconds >= 0 && TimeUnit.SECONDS.toMillis(seconds) <= Integer.MAX_VALUE
                ? seconds : DEFAULT_SECONDS;
    }

    static OkHttpClient clientFor(OkHttpClient client, int seconds) {
        int timeout = validatedSeconds(seconds);
        if (timeout == 0 || client.readTimeoutMillis() == TimeUnit.SECONDS.toMillis(timeout)) {
            return client;
        }
        return client.newBuilder().readTimeout(timeout, TimeUnit.SECONDS).build();
    }
}
