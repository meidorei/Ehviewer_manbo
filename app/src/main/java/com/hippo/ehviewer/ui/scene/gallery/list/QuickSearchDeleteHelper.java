package com.hippo.ehviewer.ui.scene.gallery.list;

import com.hippo.ehviewer.EhDB;
import com.hippo.ehviewer.dao.QuickSearch;

/** Keeps every quick-search deletion entry point on the same cleanup path. */
final class QuickSearchDeleteHelper {
    private QuickSearchDeleteHelper() {}

    static void delete(QuickSearch quickSearch) {
        if (quickSearch != null) EhDB.deleteQuickSearch(quickSearch);
    }
}
