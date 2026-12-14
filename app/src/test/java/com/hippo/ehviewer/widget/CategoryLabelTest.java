package com.hippo.ehviewer.widget;

import static org.junit.Assert.assertEquals;

import com.hippo.ehviewer.client.EhUtils;

import org.junit.Test;

public class CategoryLabelTest {
    @Test public void picksContrastingTextOnTheActualCategoryColors() {
        int[] light = { EhUtils.BG_COLOR_DOUJINSHI, EhUtils.BG_COLOR_MANGA,
                EhUtils.BG_COLOR_ARTIST_CG, EhUtils.BG_COLOR_GAME_CG,
                EhUtils.BG_COLOR_WESTERN, EhUtils.BG_COLOR_NON_H,
                EhUtils.BG_COLOR_ASIAN_PORN, EhUtils.BG_COLOR_MISC };
        for (int background : light) {
            assertEquals(0xff000000, CategoryLabel.foreground(background));
        }
        assertEquals(0xffffffff, CategoryLabel.foreground(EhUtils.BG_COLOR_IMAGE_SET));
        assertEquals(0xffffffff, CategoryLabel.foreground(EhUtils.BG_COLOR_COSPLAY));
    }

    @Test public void handlesUnknownBlackAndColorsAroundTheCrossover() {
        assertEquals(0xffffffff, CategoryLabel.foreground(0xff000000));
        assertEquals(0xffffffff, CategoryLabel.foreground(0xff757575));
        assertEquals(0xff000000, CategoryLabel.foreground(0xff767676));
        assertEquals(0xff000000, CategoryLabel.foreground(0xffffffff));
    }
}
