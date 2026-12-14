package com.hippo.ehviewer.client.parser;

import com.hippo.ehviewer.client.data.ArchiverData;
import com.hippo.ehviewer.client.data.HomeDetail;

import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class ArchiveParserTest {
    private static String option(String type, String cost, String size) {
        return "<div><div>Download Cost: <strong>" + cost + "</strong></div>"
                + "<form action='https://example.invalid/" + type + "'>"
                + "<input type='hidden' name='dltype' value='" + type + "'></form>"
                + "<p>Estimated Size: <strong>" + size + "</strong></p></div>";
    }

    @Test public void ehReadsFundsAndRecognizesReorderedColumns() {
        String body = "<div id='db'><h1>A &amp; B</h1><p>Current Funds:</p>"
                + "<p>1,000 GP &nbsp; 12 Credits</p><form id='hathdl_form'></form>"
                + option("res", "Free!", "3 MiB") + option("org", "20 GP", "12 MiB") + "</div>";
        ArchiverData data = ArchiveParser.parseArchiver(body);
        assertEquals("A & B", data.galleryName);
        assertTrue(data.funds.contains("1,000 GP"));
        assertTrue(data.funds.contains("12 Credits"));
        assertEquals("20 GP", data.originalCost);
        assertEquals("12 MiB", data.originalSize);
        assertEquals("https://example.invalid/org", data.originalUrl);
        assertEquals("Free!", data.resampleCost);
        assertEquals("3 MiB", data.resampleSize);
        assertEquals("https://example.invalid/res", data.resampleUrl);
    }

    @Test public void exDoesNotConfusePriceWithFunds() {
        ArchiverData data = ArchiveParser.parseArchiver("<div id='db'><h1>Sample</h1>"
                + option("org", "5 GP", "9 MiB") + "</div>");
        assertEquals("Sample", data.galleryName);
        assertNull(data.funds);
        assertEquals("5 GP", data.originalCost);
        assertEquals("9 MiB", data.originalSize);
        assertNull(data.resampleUrl);
    }

    @Test public void oldArchiveSampleRemainsReadable() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("ArchiveDownloadDialog.html")) {
            assertNotNull(input);
            ArchiverData data = ArchiveParser.parseArchiver(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            assertNotNull(data.galleryName);
            assertEquals("18.46 MiB", data.originalSize);
            assertEquals("2.17 MiB", data.resampleSize);
            assertNotNull(data.originalUrl);
            assertNotNull(data.resampleUrl);
        }
    }

    @Test public void emptyOrSignedOutResponseDoesNotEnableDownloads() {
        for (String html : new String[]{null, "", "<form>Sign in</form>", "<div id='db'>"
                + "<form action=''><input name='dltype' value='org'></form></div>"}) {
            ArchiverData data = ArchiveParser.parseArchiver(html);
            assertNull(data.funds);
            assertNull(data.originalUrl);
            assertNull(data.resampleUrl);
        }
    }

    @Test public void missingGpSourcesCannotLookLikeZeroFunds() {
        HomeDetail home = new HomeDetail();
        assertEquals(-1, home.getTotalGpGained());
        home.setFromArchiveDownloads(10);
        home.setFromGalleryVisits(5);
        home.setFromHentaiAtHome(0);
        assertEquals(-1, home.getTotalGpGained());
        home.setFromTorrentCompletions(7);
        assertEquals(22, home.getTotalGpGained());
    }
}
