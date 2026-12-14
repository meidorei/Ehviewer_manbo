package com.hippo.ehviewer.ui.scene.gallery.list;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.hippo.ehviewer.R;
import com.hippo.ehviewer.Settings;
import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.spider.SpiderQueen;
import com.hippo.lib.yorozuya.SimpleHandler;

import java.util.concurrent.ExecutorService;

/** Page count and optional local progress shared by the gallery and favorites lists. */
final class GalleryPageLabel {
    private GalleryPageLabel() {}

    static void clear(@Nullable TextView view) {
        if (view == null) return;
        view.setTag(R.id.pages, null);
        view.setText(null);
        view.setVisibility(View.GONE);
    }

    static void bind(@Nullable TextView view, @Nullable GalleryInfo gallery, ExecutorService executor) {
        if (view == null) return; // Grid cards don't have a page label.
        if (gallery == null || gallery.pages <= 0 || !Settings.getShowGalleryPages()) {
            clear(view);
            return;
        }
        int pages = gallery.pages;
        boolean showProgress = Settings.getShowReadProgress();
        // Reserve the full fraction so an asynchronous result doesn't move the row below it.
        int minWidth = showProgress ? (int) Math.ceil(view.getPaint().measureText(pages + "/" + pages + "P")) : 0;
        if (view.getMinWidth() != minWidth) view.setMinWidth(minWidth);
        view.setVisibility(View.VISIBLE);
        view.setText(pages + "P");
        // Distinguish even two consecutive binds of the same gallery after a settings change.
        Object request = showProgress ? new Object() : null;
        view.setTag(R.id.pages, request);
        if (request == null) return;

        Context context = view.getContext().getApplicationContext();
        executor.submit(() -> {
            int start = SpiderQueen.findStartPage(context, gallery);
            SimpleHandler.getInstance().post(() -> {
                if (view.getTag(R.id.pages) == request) {
                    view.setText(progressText(start, pages));
                }
            });
        });
    }

    static String progressText(int start, int pages) {
        if (start < 0 || start >= pages) return pages + "P";
        return (start > 0 ? start + 1 : 0) + "/" + pages + "P";
    }
}
