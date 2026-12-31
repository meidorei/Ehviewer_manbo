package com.hippo.ehviewer.widget;

import static org.junit.Assert.*;

import com.hippo.ehviewer.client.data.HomeDetail;

import org.junit.Test;

public class LimitsRequestStateTest {
    private final LimitsRequestState state = new LimitsRequestState();

    private HomeDetail load(long cost) {
        HomeDetail result = new HomeDetail();
        result.setResetCost(cost);
        assertTrue(state.beginRefresh());
        state.finish(result);
        return result;
    }

    @Test public void absentUnknownAndZeroPricesNeverSubmit() {
        assertFalse(state.canReset());
        assertTrue(new HomeDetail().resetCost() < 0);
        for (long price : new long[]{-1, 0}) {
            HomeDetail detail = load(price);
            assertFalse(state.canReset());
            assertFalse(state.beginReset(detail, price));
        }
    }

    @Test public void confirmationIsBoundToOneQuoteAndAmount() {
        HomeDetail first = load(23);
        assertTrue(state.canReset());
        assertFalse(state.beginReset(first, 24));
        assertTrue(state.beginRefresh());
        assertFalse(state.beginReset(first, 23));
        HomeDetail next = new HomeDetail();
        next.setResetCost(23);
        state.finish(next);
        assertFalse(state.beginReset(first, 23));
        assertTrue(state.beginReset(next, 23));
    }

    @Test public void duplicateClicksAndRefreshCannotOverlapWithReset() {
        HomeDetail quote = load(120);
        assertTrue(state.beginReset(quote, 120));
        assertFalse(state.canReset());
        assertFalse(state.beginReset(quote, 120));
        assertFalse(state.beginRefresh());
        state.finish(null);
        assertFalse(state.beginReset(quote, 120));
        assertFalse(state.canReset());
        assertTrue(state.beginReset(load(90), 90));
    }
}
