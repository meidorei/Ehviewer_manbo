package com.hippo.ehviewer.updater;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.parser.Feature;

import java.io.IOException;
import java.util.Set;
import java.util.regex.Pattern;

/** A published universal APK for the installed build type. */
public final class UpdateRelease {
    static final String REPOSITORY = "meidorei/Ehviewer_manbo";
    static final String LATEST = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    public static final String RELEASES = "https://github.com/" + REPOSITORY + "/releases";
    private static final Pattern TAG = Pattern.compile("v[1-9][0-9]{0,9}");
    private static final Pattern DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");
    private static final long MAX_SIZE = 256L * 1024 * 1024;

    public final int version;
    public final String notes;
    public final String url;
    public final long size;
    public final String sha256;

    private UpdateRelease(int version, String notes, String url, long size, String sha256) {
        this.version = version;
        this.notes = notes;
        this.url = url;
        this.size = size;
        this.sha256 = sha256;
    }

    // A null result means the installed version is current. Invalid metadata is a check failure.
    static UpdateRelease parse(String json, long installedCode, String buildType) throws IOException {
        Object data;
        try {
            data = JSON.parse(json, Feature.DisableSpecialKeyDetect);
        } catch (JSONException e) {
            throw new IOException("Invalid release response", e);
        }
        if (!(data instanceof JSONObject release) || !Boolean.FALSE.equals(release.get("draft"))
                || !Boolean.FALSE.equals(release.get("prerelease"))) {
            throw new IOException("Not a published release");
        }
        String tag = release.getString("tag_name");
        if (tag == null || !TAG.matcher(tag).matches()) throw new IOException("Invalid release tag");
        long code = Long.parseLong(tag.substring(1));
        if (code > Integer.MAX_VALUE) throw new IOException("Invalid version code");
        if (code <= installedCode) return null;

        String name = "EhViewer-manbo-" + tag + "-" + buildType + ".apk";
        String url = RELEASES + "/download/" + tag + "/" + name;
        if (!(release.get("assets") instanceof JSONArray assets)) throw new IOException("Missing assets");
        JSONObject match = null;
        for (Object value : assets) {
            if (!(value instanceof JSONObject asset) || !name.equals(asset.get("name"))) continue;
            if (match != null) throw new IOException("Ambiguous APK");
            match = asset;
        }
        if (match == null || !"uploaded".equals(match.get("state"))
                || !url.equals(match.get("browser_download_url"))) {
            throw new IOException("Missing or invalid APK");
        }
        Object bytes = match.get("size");
        if (!(bytes instanceof Integer || bytes instanceof Long)) throw new IOException("Invalid APK size");
        long size = ((Number) bytes).longValue();
        if (size <= 0 || size > MAX_SIZE || !(match.get("digest") instanceof String digest)
                || !DIGEST.matcher(digest).matches()) {
            throw new IOException("Invalid APK metadata");
        }
        String notes = release.get("body") instanceof String body ? body.trim() : "";
        return new UpdateRelease((int) code, notes, url, size,
                digest.substring("sha256:".length()));
    }

    static boolean matchesApk(String installedPackage, long installedCode, Set<String> installedSigners,
                              String apkPackage, long apkCode, Set<String> apkSigners, int expectedCode) {
        return installedPackage.equals(apkPackage) && apkCode == expectedCode && apkCode > installedCode
                && !installedSigners.isEmpty() && installedSigners.equals(apkSigners);
    }
}
