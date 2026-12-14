package com.hippo.ehviewer.client.parser;

import com.hippo.ehviewer.client.exception.ParseException;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class GalleryMultiPageViewerParserTest {
    @Test public void preservesPageIndexesAndIgnoresInvalidKeys() throws Exception {
        String html = "<script>var imagelist = [\n{\"k\":\"0000000001\", \"n\":\"a;b\"},"
                + "null,{}, {\"k\":1234567890}, {\"k\":\"not-a-key!\"}, {\"k\":\"0000000006\"}];</script>";
        assertEquals(Arrays.asList("0000000001", null, null, null, null, "0000000006"),
                GalleryMultiPageViewerParser.parsePToken(html));
    }

    @Test public void acceptsSpacingAndEmptyLists() throws Exception {
        assertEquals(List.of(), GalleryMultiPageViewerParser.parsePToken("const imagelist=[] ;"));
        assertEquals(List.of("0000000000"),
                GalleryMultiPageViewerParser.parsePToken("let imagelist = [{\"k\":\"0000000000\"}];"));
    }

    @Test public void malformedOrLoginPagesCannotSupplyTokens() {
        for (String body : new String[]{"Sign in", "var imagelist = [!", "var imagelist = [broken];"}) {
            assertThrows(ParseException.class, () -> GalleryMultiPageViewerParser.parsePToken(body));
        }
    }
}
