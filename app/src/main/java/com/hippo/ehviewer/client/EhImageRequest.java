package com.hippo.ehviewer.client;

import java.util.regex.Pattern;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.Response;

/** Request and response checks shared by gallery previews and the reader. */
public final class EhImageRequest {
    private static final Pattern IPV4 = Pattern.compile("(?:\\d{1,3}\\.){3}\\d{1,3}");

    private EhImageRequest() {}

    private static boolean domain(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    public static boolean isImageHost(String host) {
        // HttpUrl has already canonicalized domain names and IPv6 literals.
        if (domain(host, "hath.network") || domain(host, "ehgt.org")
                || domain(host, EhUrl.DOMAIN_E) || domain(host, EhUrl.DOMAIN_EX)) return true;
        if (host.indexOf(':') >= 0) return true;
        if (!IPV4.matcher(host).matches()) return false;
        for (String part : host.split("\\.")) {
            if (Integer.parseInt(part) > 255) return false;
        }
        return true;
    }

    public static Request preview(String url, String pageUrl) {
        HttpUrl target = HttpUrl.get(url);
        HttpUrl page = pageUrl == null ? null : HttpUrl.parse(pageUrl);
        if (page == null || !isImageHost(target.host())) {
            return new Request.Builder().url(target).build();
        }
        // Use only the site origin. A full /s/ URL contains the page key and can be rejected by H@H.
        String referer = domain(page.host(), EhUrl.DOMAIN_EX) ? EhUrl.HOST_EX : EhUrl.HOST_E;
        return new EhRequestBuilder(target.toString(), referer)
                .removeHeader("Host")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Site", page.host().equals(target.host()) ? "same-origin" : "cross-site")
                .build();
    }

    public static boolean matches(HttpUrl expected, Response response) {
        for (Response hop = response; ; hop = hop.priorResponse()) {
            if (!isImageHost(hop.request().url().host())) return false;
            if (hop.priorResponse() == null) return expected.equals(hop.request().url());
        }
    }

    // Some original files are served by H@H without an image MIME type.
    public static boolean acceptsDownload(MediaType type) {
        return type == null || isImage(type)
                || ("application".equals(type.type()) && "octet-stream".equals(type.subtype()));
    }

    public static boolean isImage(MediaType type) {
        return type != null && "image".equalsIgnoreCase(type.type());
    }
}
