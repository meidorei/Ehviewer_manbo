package com.hippo.ehviewer.spider;

import java.net.SocketTimeoutException;

/** Retry budget for one page. Reusing the URL does not consume another page request. */
final class ImageDownloadRetry {
    enum Action { RETRY_SAME, RELOAD_SOURCE, FAIL }

    private int retries;
    private boolean reloaded;

    Action next(String skipHathKey, boolean timeout) {
        if (reloaded) return Action.FAIL;
        if (!timeout && retries < 2) {
            retries++;
            return Action.RETRY_SAME;
        }
        if (skipHathKey == null || skipHathKey.isEmpty()) return Action.FAIL;
        reloaded = true;
        return Action.RELOAD_SOURCE;
    }

    static boolean isTimeout(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException) return true;
        }
        return false;
    }
}
