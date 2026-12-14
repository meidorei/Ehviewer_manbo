package com.hippo.ehviewer.spider;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/** Per-operation limits. Active transfers can outlast the configured idle interval. */
public final class ImageDownloadTimeout {
    public static final int DEFAULT_SECONDS = 10;

    private ImageDownloadTimeout() {}

    public static int validatedSeconds(int seconds) {
        return seconds >= 0 && TimeUnit.SECONDS.toMillis(seconds) <= Integer.MAX_VALUE
                ? seconds : DEFAULT_SECONDS;
    }

    static OkHttpClient clientFor(OkHttpClient client, int seconds) {
        int timeout = validatedSeconds(seconds);
        long millis = TimeUnit.SECONDS.toMillis(timeout);
        if (timeout == 0 || (client.readTimeoutMillis() == millis && client.connectTimeoutMillis() == millis
                && client.writeTimeoutMillis() == millis && client.callTimeoutMillis() == 0)) {
            return client;
        }
        return client.newBuilder()
                .connectTimeout(timeout, TimeUnit.SECONDS)
                .readTimeout(timeout, TimeUnit.SECONDS)
                .writeTimeout(timeout, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.SECONDS)
                .build();
    }
}
