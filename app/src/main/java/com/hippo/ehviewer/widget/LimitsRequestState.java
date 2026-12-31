package com.hippo.ehviewer.widget;

import com.hippo.ehviewer.client.data.HomeDetail;

/** Main-thread state shared by the sidebar refresh, GP lookup and quota reset. */
final class LimitsRequestState {
    private HomeDetail detail;
    private boolean loading;

    HomeDetail getDetail() {
        return detail;
    }

    boolean beginRefresh() {
        if (loading) return false;
        loading = true;
        return true;
    }

    boolean canReset() {
        return !loading && detail != null && detail.resetCost() > 0;
    }

    boolean beginReset(HomeDetail quote, long confirmedCost) {
        if (!canReset() || quote != detail || confirmedCost != detail.resetCost()) return false;
        loading = true;
        return true;
    }

    // Failure or cancellation invalidates the quote. A reset may have reached the server.
    void finish(HomeDetail result) {
        detail = result;
        loading = false;
    }
}
