package com.hippo.ehviewer.client;

import org.junit.Test;

import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;

import static org.junit.Assert.*;

public class EhImageRequestTest {
    private static final String SHEET = "https://a.hath.network/c/sheet.webp";

    private static Response response(String url, Response prior) {
        return new Response.Builder().request(new Request.Builder().url(url).build())
                .code(200).protocol(Protocol.HTTP_1_1).message("OK").priorResponse(prior).build();
    }

    @Test public void sheetUsesCorrectSiteOriginWithoutPageSecrets() {
        for (String site : new String[]{EhUrl.HOST_E, EhUrl.HOST_EX}) {
            Request request = EhImageRequest.preview(SHEET, site + "s/0000000000/1-1");
            assertEquals(site, request.header("Referer"));
            assertEquals("image", request.header("Sec-Fetch-Dest"));
            assertEquals("no-cors", request.header("Sec-Fetch-Mode"));
            assertEquals("cross-site", request.header("Sec-Fetch-Site"));
            assertNotNull(request.header("User-Agent"));
            assertNull(request.header("Host"));
        }
    }

    @Test public void unrelatedImagesDoNotReceiveEhHeaders() {
        assertNull(EhImageRequest.preview("https://example.invalid/photo", null).header("Referer"));
        assertNull(EhImageRequest.preview("https://a.hath.network.example.invalid/c/x",
                EhUrl.HOST_EX).header("Referer"));
    }

    @Test public void permitsKnownHostsAndLiteralAddresses() {
        Response first = response(SHEET, null);
        assertTrue(EhImageRequest.matches(first.request().url(), first));
        for (String host : new String[]{"ehgt.org", "a.ehgt.org", "e-hentai.org", "exhentai.org",
                "hath.network", "192.0.2.1", "[2001:db8::1]"}) {
            assertTrue(host, EhImageRequest.matches(first.request().url(),
                    response("https://" + host + "/image", first)));
        }
    }

    @Test public void rejectsUnexpectedStartIntermediateOrFinalHost() {
        Response first = response(SHEET, null);
        Response foreign = response("https://nothath.network/x", first);
        assertFalse(EhImageRequest.matches(first.request().url(), foreign));
        assertFalse(EhImageRequest.matches(first.request().url(), response(SHEET, foreign)));
        assertFalse(EhImageRequest.matches(first.request().url(), response(SHEET + "other", null)));
        assertFalse(EhImageRequest.isImageHost("999.1.2.3"));
    }

    @Test public void rejectsNonImagesBeforeCaching() {
        assertFalse(EhImageRequest.isImage(null));
        assertTrue(EhImageRequest.isImage(MediaType.parse("image/webp")));
        assertFalse(EhImageRequest.acceptsDownload(MediaType.parse("text/html; charset=utf-8")));
        assertTrue(EhImageRequest.acceptsDownload(MediaType.parse("application/octet-stream")));
    }
}
