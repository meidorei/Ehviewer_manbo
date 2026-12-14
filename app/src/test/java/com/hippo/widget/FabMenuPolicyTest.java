package com.hippo.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FabMenuPolicyTest {
    private final FabMenuPolicy menu = new FabMenuPolicy();

    private void available(int... indices) {
        for (int i = 0; i < 9; i++) menu.setAvailable(i, false);
        for (int i : indices) menu.setAvailable(i, true);
    }

    private void downloadHeight(int height, int direct) {
        int slots = menu.layout(height - 70 - 56 - 24, 40, 16);
        assertEquals(direct < 7, menu.hasOverflow());
        assertTrue(direct + (menu.hasOverflow() ? 1 : 0) <= Math.max(1, slots));
        for (int i = 0; i < 7; i++) {
            assertEquals(i < direct, menu.isDirect(i));
            assertEquals(i >= direct, menu.isInOverflow(i));
        }
    }

    @Test public void downloadActionsStayReachableAcrossWindowResizes() {
        available(0, 1, 2, 3, 4, 5, 6);
        downloadHeight(640, 7);
        downloadHeight(534, 7);
        downloadHeight(533, 5);
        downloadHeight(480, 5);
        downloadHeight(360, 2);
        downloadHeight(320, 2);
        downloadHeight(198, 0);
        downloadHeight(160, 0);
        downloadHeight(640, 7);
    }

    @Test public void noVerticalSlotMeansMoreFitsBesideThePrimaryButton() {
        available(0, 1, 2);
        assertEquals(0, menu.layout(-100, 40, 16));
        assertTrue(menu.hasOverflow());
        assertEquals(0, menu.layout(47, 40, 16));
        assertEquals(1, menu.layout(48, 40, 16));
        assertEquals(1, menu.layout(144, 120, 48));
    }

    @Test public void favoritesSwitchesModesWithoutResurrectingHiddenActions() {
        available(0, 1, 5, 6, 7);
        menu.layout(160, 40, 16);
        assertTrue(menu.isDirect(0));
        assertTrue(menu.isInOverflow(5));
        assertFalse(menu.isInOverflow(3));
        available(2, 3, 4, 8);
        menu.layout(160, 40, 16);
        assertTrue(menu.isDirect(2));
        assertTrue(menu.isDirect(3));
        assertTrue(menu.isInOverflow(4));
        assertTrue(menu.isInOverflow(8));
        assertFalse(menu.isDirect(0));
        assertFalse(menu.isInOverflow(5));
        available(0, 1, 5, 6, 7);
        menu.layout(400, 40, 16);
        assertFalse(menu.hasOverflow());
        assertFalse(menu.isDirect(8));
        assertTrue(menu.isDirect(7));
    }

    @Test public void removingHomeResetAlsoRemovesItFromOverflow() {
        available(0, 1, 2, 3, 4);
        menu.layout(216, 40, 16);
        assertTrue(menu.isInOverflow(4));
        menu.setAvailable(4, false);
        assertFalse(menu.isInOverflow(4));
        menu.layout(216, 40, 16);
        assertFalse(menu.hasOverflow());
        assertFalse(menu.isDirect(4));
        assertTrue(menu.isDirect(3));
    }
}
