package com.hippo.ehviewer.client.data;

import com.hippo.ehviewer.client.parser.GalleryDetailParser;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class GalleryDetailPreviewSetTest {
    private static String tile(int page, String offset, boolean label) {
        return "<a href='https://exhentai.org/s/0000000000/1-" + page + "'>"
                + (label ? "<div>" : "")
                + "<div title='Page " + page + ": sample' style='width:200px;height:292px;"
                + "background:transparent url(https://a.hath.network/c/sheet.webp) "
                + offset + " no-repeat'></div>" + (label ? "</div>" : "") + "</a>";
    }

    @Test public void sheetSpansRowsAndWorksWithMixedLabels() {
        StringBuilder html = new StringBuilder("<div class='gt200'>");
        for (int i = 0; i < 42; i++) {
            String offset = "-" + (i % 20 * 200) + "px " + (i < 20 ? "0" : "-" + (i / 20 * 292) + "px");
            html.append(tile(i + 1, offset, i % 2 == 0));
        }
        PreviewSet set = GalleryDetailParser.parsePreviewSet(html + "</div>");
        assertTrue(set instanceof NormalPreviewSet);
        assertEquals(42, set.size());
        for (int i = 0; i < set.size(); i++) {
            GalleryPreview preview = set.getGalleryPreview(1, i);
            assertEquals(i, preview.position);
            assertEquals(i % 20 * 200, preview.offsetX);
            assertEquals(i / 20 * 292, preview.offsetY);
            assertEquals(200, preview.clipWidth);
            assertEquals(292, preview.clipHeight);
            assertEquals(set.getGalleryPreview(1, 0).imageKey, preview.imageKey);
            assertTrue(preview.pageUrl.endsWith("/1-" + (i + 1)));
        }
    }

    @Test public void singleImageAndSingleAxisPreviews() {
        PreviewSet set = GalleryDetailParser.parsePreviewSet("<div class='gt100'>"
                + tile(1, "", false) + tile(2, "-200px", false) + tile(3, "0 -292px", true) + "</div>");
        assertEquals(3, set.size());
        assertEquals(0, set.getGalleryPreview(1, 0).offsetX);
        assertEquals(200, set.getGalleryPreview(1, 1).offsetX);
        assertEquals(292, set.getGalleryPreview(1, 2).offsetY);
    }

    @Test public void oldGallerySampleKeepsIndependentPreviews() throws Exception {
        try (InputStream input = GalleryDetailParser.class.getResourceAsStream("GalleryDetail.html")) {
            assertNotNull(input);
            PreviewSet set = GalleryDetailParser.parsePreviewSet(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            assertEquals(20, set.size());
            assertTrue(set instanceof NormalPreviewSet);
            for (int i = 0; i < set.size(); i++) {
                GalleryPreview preview = set.getGalleryPreview(0, i);
                assertEquals(i, preview.position);
                assertEquals(0, preview.offsetX);
                assertEquals(0, preview.offsetY);
                assertTrue(preview.clipWidth > 0 && preview.clipHeight > 0);
                if (i > 0) assertNotEquals(set.getGalleryPreview(0, 0).imageKey, preview.imageKey);
            }
        }
    }
}
