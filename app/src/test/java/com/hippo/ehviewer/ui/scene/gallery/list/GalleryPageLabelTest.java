package com.hippo.ehviewer.ui.scene.gallery.list;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GalleryPageLabelTest {
    @Test public void keepsTheExistingUnreadConventionAndConvertsLocalIndexes() {
        assertEquals("0/12P", GalleryPageLabel.progressText(0, 12));
        assertEquals("2/12P", GalleryPageLabel.progressText(1, 12));
        assertEquals("12/12P", GalleryPageLabel.progressText(11, 12));
    }

    @Test public void outOfRangeCacheFallsBackToCurrentPageCount() {
        assertEquals("12P", GalleryPageLabel.progressText(-1, 12));
        assertEquals("12P", GalleryPageLabel.progressText(12, 12));
        assertEquals("12P", GalleryPageLabel.progressText(Integer.MAX_VALUE, 12));
    }
}
