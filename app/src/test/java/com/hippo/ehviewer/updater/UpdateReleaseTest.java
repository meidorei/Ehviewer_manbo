package com.hippo.ehviewer.updater;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.util.Set;

public class UpdateReleaseTest {
    static final String SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String ASSET = """
            {"name":"EhViewer-manbo-v178-debug.apk","state":"uploaded","size":3,
             "digest":"sha256:%s",
             "browser_download_url":"https://github.com/meidorei/Ehviewer_manbo/releases/download/v178/EhViewer-manbo-v178-debug.apk"}
            """.formatted(SHA).trim();
    static final String JSON = """
            {"tag_name":"v178","draft":false,"prerelease":false,"body":" Changes ",
             "assets":[{"name":"other.apk"},%s]}
            """.formatted(ASSET);

    @Test
    public void selectsOnlyMatchingUniversalAsset() throws IOException {
        UpdateRelease release = UpdateRelease.parse(JSON, 177, "debug");
        assertEquals(178, release.version);
        assertEquals("Changes", release.notes);
        assertEquals(SHA, release.sha256);
        assertEquals(3, release.size);
        assertEquals(UpdateRelease.RELEASES + "/download/v178/EhViewer-manbo-v178-debug.apk", release.url);
    }

    @Test
    public void comparesNumericCodeAgainstInstalledVersionOnly() throws IOException {
        assertNull(UpdateRelease.parse(JSON, 178, "debug"));
        assertNull(UpdateRelease.parse(JSON, 179, "debug"));
        assertNotNull(UpdateRelease.parse(JSON.replace("178", "1000"), 999, "debug"));
        assertNotNull(UpdateRelease.parse(JSON, 177, "debug"));
    }

    private static void reject(String metadata) {
        try {
            UpdateRelease.parse(metadata, 177, "debug");
            fail("Malformed or ambiguous release accepted");
        } catch (IOException expected) {
            // A manual check must not misreport bad metadata as already up to date.
        }
    }

    @Test
    public void rejectsIncompleteResponsesAndTheLegacyManifest() {
        reject("null");
        reject("[{}]");
        reject("{\"tag_name\":\"v178\",");
        reject("{\"version\":\"178\",\"versionCode\":178}");
        reject(JSON.replace("\"assets\"", "\"other\""));
    }

    @Test
    public void rejectsDraftsPrereleasesAndUnusableVersionNumbers() {
        reject("{}");
        reject(JSON.replace("\"draft\":false", "\"draft\":true"));
        reject(JSON.replace("\"prerelease\":false", "\"prerelease\":true"));
        for (String tag : new String[]{"v178-beta", "v178.1", "v0178", "v2147483648", "v-1", "v"}) {
            reject(JSON.replace("v178", tag));
        }
    }

    @Test
    public void rejectsWrongChannelMissingOrAmbiguousAssets() {
        reject(JSON.replace("debug.apk", "release.apk"));
        reject(JSON.replace("uploaded", "starter"));
        reject(JSON.replace(ASSET, "{}"));
        reject(JSON.replace(ASSET, ASSET + "," + ASSET));
        reject(JSON.replace("/download/v178", "/download/v177"));
        reject(JSON.replace("https://", "http://"));
        reject(JSON.replace("github.com", "github.com.example.org"));
        reject(JSON.replace("meidorei/", "other/"));
    }

    @Test
    public void requiresBoundedSizeAndCompleteDigest() {
        reject(JSON.replace("\"size\":3", "\"size\":0"));
        reject(JSON.replace("\"size\":3", "\"size\":3.5"));
        reject(JSON.replace("\"size\":3", "\"size\":\"3\""));
        reject(JSON.replace("\"size\":3", "\"size\":268435457"));
        reject(JSON.replace("digest", "missing"));
        reject(JSON.replace(SHA, "1234"));
        reject(JSON.replace("sha256:", "sha1:"));
    }

    @Test
    public void requiresExactPackageNewerCodeAndTheEntireSignerSet() {
        Set<String> installed = Set.of("a", "b");
        assertTrue(UpdateRelease.matchesApk("app", 177, installed, "app", 178, Set.of("b", "a"), 178));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "other", 178, installed, 178));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "app", 177, installed, 177));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "app", 176, installed, 176));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "app", 179, installed, 178));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "app", 178, Set.of("b"), 178));
        assertFalse(UpdateRelease.matchesApk("app", 177, installed, "app", 178, Set.of("c", "b"), 178));
        assertFalse(UpdateRelease.matchesApk("app", 177, Set.of(), "app", 178, Set.of(), 178));
    }
}
