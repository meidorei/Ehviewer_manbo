package com.hippo.ehviewer.updater;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class UpdateClientTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void acceptsOnlyHttpsGitHubHostsIncludingAssetRedirects() {
        assertTrue(UpdateClient.allows(HttpUrl.get(UpdateRelease.LATEST)));
        assertTrue(UpdateClient.allows(HttpUrl.get(UpdateRelease.RELEASES)));
        assertTrue(UpdateClient.allows(HttpUrl.get("https://release-assets.githubusercontent.com/test")));
        assertFalse(UpdateClient.allows(HttpUrl.get("https://github.com.example.org/test")));
        assertFalse(UpdateClient.allows(HttpUrl.get("https://github.com:8000/test")));
        assertFalse(UpdateClient.allows(HttpUrl.get("https://user@github.com/test")));
        assertFalse(UpdateClient.allows(HttpUrl.get("http://github.com/test")));
    }

    // App interceptor supplies synthetic bytes, without a DNS lookup or real network connection.
    private static Call response(int status, String content) {
        return new OkHttpClient.Builder().addInterceptor(chain ->
                new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(status).message("synthetic")
                        .body(ResponseBody.create(null, content.getBytes(StandardCharsets.UTF_8)))
                        .build()).build().newCall(new Request.Builder().url(UpdateRelease.RELEASES).build());
    }

    private static UpdateRelease release() throws IOException {
        return UpdateRelease.parse(UpdateReleaseTest.JSON, 177, "debug");
    }

    @Test
    public void publishesOnlyVerifiedBytesAndReportsProgress() throws IOException {
        File apk = new File(folder.getRoot(), "update.apk");
        List<Integer> progress = new ArrayList<>();
        UpdateClient.download(response(200, "abc"), apk, release(), progress::add);
        assertEquals("abc", Files.readString(apk.toPath()));
        assertEquals(List.of(100), progress);
        assertEquals(1, folder.getRoot().list().length);
        UpdateClient.verifyCached(apk, 3, UpdateReleaseTest.SHA);
        Files.writeString(apk.toPath(), "abd");
        try {
            UpdateClient.verifyCached(apk, 3, UpdateReleaseTest.SHA);
            fail("Corrupt cached APK accepted");
        } catch (UpdateClient.InvalidApk expected) {
            assertTrue(apk.exists());
        }
    }

    @Test
    public void incompleteExtraOrCorruptBytesFailEvenWithoutContentLength() throws IOException {
        for (String value : new String[]{"", "ab", "abcd", "abd"}) {
            try {
                UpdateClient.verify(new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8)),
                        null, 3, UpdateReleaseTest.SHA, null);
                fail("Invalid APK accepted");
            } catch (UpdateClient.InvalidApk expected) {
                // Rejected before committing a file.
            }
        }
    }

    @Test
    public void failedTransferDoesNotReplaceExistingApkOrLeavePartFiles() throws IOException {
        File apk = new File(folder.getRoot(), "update.apk");
        Files.writeString(apk.toPath(), "existing");
        for (Call call : List.of(response(404, "abc"), response(206, "abc"),
                response(200, "ab"), response(200, "xyz"))) {
            try {
                UpdateClient.download(call, apk, release(), null);
                fail("Unexpectedly published APK");
            } catch (IOException expected) {
                assertEquals("existing", Files.readString(apk.toPath()));
                assertEquals(1, folder.getRoot().list().length);
            }
        }
    }

    @Test
    public void cancellingEvenAtLastBytePreventsInstallAndRemovesPartialFile() throws IOException {
        File apk = new File(folder.getRoot(), "update.apk");
        Call call = response(200, "abc");
        try {
            UpdateClient.download(call, apk, release(), percent -> call.cancel());
            fail("Cancelled APK published");
        } catch (IOException expected) {
            assertTrue(call.isCanceled());
            assertFalse(apk.exists());
            assertEquals(0, folder.getRoot().list().length);
        }
    }
}
