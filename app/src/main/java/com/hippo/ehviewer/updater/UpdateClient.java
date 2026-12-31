package com.hippo.ehviewer.updater;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.ByteString;

final class UpdateClient {
    // Use platform TLS and hostname checks, with no gallery cookies, DNS overrides or interceptors.
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followSslRedirects(false)
            .readTimeout(30, TimeUnit.SECONDS)
            .addNetworkInterceptor(chain -> {
                if (!allows(chain.request().url())) throw new IOException("Unexpected update host");
                return chain.proceed(chain.request());
            })
            .build();

    private static final int MAX_JSON = 1024 * 1024;

    static boolean allows(HttpUrl url) {
        String host = url.host();
        return url.isHttps() && url.port() == 443 && url.username().isEmpty() && url.password().isEmpty()
                && ("api.github.com".equals(host) || "github.com".equals(host)
                || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host));
    }

    static UpdateRelease check(long installedCode, String buildType) throws IOException {
        Request request = new Request.Builder().url(UpdateRelease.LATEST)
                .header("Accept", "application/vnd.github+json").build();
        Call call = CLIENT.newCall(request);
        call.timeout().timeout(20, TimeUnit.SECONDS);
        try (Response response = call.execute()) {
            ResponseBody body = response.body();
            if (response.code() != 200 || body == null || body.source().request(MAX_JSON + 1)) {
                throw new IOException("Invalid release response");
            }
            return UpdateRelease.parse(body.string(), installedCode, buildType);
        }
    }

    static Call newDownload(UpdateRelease release) {
        return CLIENT.newCall(new Request.Builder().url(release.url).build());
    }

    interface Progress {
        void onProgress(int percent);
    }

    static final class InvalidApk extends IOException {}

    static void download(Call call, File destination, UpdateRelease release, Progress progress)
            throws IOException {
        File temp = File.createTempFile("update-", ".part", destination.getParentFile());
        try {
            try (Response response = call.execute(); OutputStream out = new FileOutputStream(temp)) {
                ResponseBody body = response.body();
                if (response.code() != 200 || body == null) throw new IOException("APK download failed");
                if (body.contentLength() >= 0 && body.contentLength() != release.size) throw new InvalidApk();
                verify(body.byteStream(), out, release.size, release.sha256, progress);
            }
            if (call.isCanceled() || !temp.renameTo(destination)) throw new IOException("APK not saved");
        } finally {
            temp.delete();
        }
    }

    static void verifyCached(File file, long size, String sha256) throws IOException {
        if (file.length() != size) throw new InvalidApk();
        try (InputStream input = new FileInputStream(file)) {
            verify(input, null, size, sha256, null);
        }
    }

    static void verify(InputStream input, OutputStream out, long size, String sha256, Progress progress)
            throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        int percent = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > size) throw new InvalidApk();
            digest.update(buffer, 0, count);
            if (out != null) out.write(buffer, 0, count);
            int current = (int) (100 * total / size);
            if (current != percent && progress != null) progress.onProgress(current);
            percent = current;
        }
        if (total != size || !sha256.equals(ByteString.of(digest.digest()).hex())) throw new InvalidApk();
    }
}
