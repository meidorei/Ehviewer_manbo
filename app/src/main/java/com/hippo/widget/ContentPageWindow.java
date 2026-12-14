package com.hippo.widget;

import com.hippo.lib.yorozuya.collect.IntList;

/** A page divider is the exclusive end position of one loaded page, including empty pages. */
final class ContentPageWindow {
    final int start;
    final int end;
    final int pages;
    final IntList dividers;

    ContentPageWindow(int start, int end, int pages, IntList dividers, int size) {
        // Older snapshots could append a divider without advancing end for cursor-based lists.
        if (valid(start, end, dividers, size)) {
            this.start = start;
            this.dividers = dividers;
        } else {
            // Individual page boundaries cannot be recovered. Keep the loaded items together.
            this.start = start >= 0 && start < Integer.MAX_VALUE ? start : 0;
            this.dividers = new IntList(1);
            this.dividers.add(size);
        }
        this.end = this.start + this.dividers.size();
        this.pages = pageCount(pages, this.end);
    }

    static int pageCount(int pages, int end) {
        return pages < 0 ? -1 : Math.max(pages, end);
    }

    private static boolean valid(int start, int end, IntList dividers, int size) {
        if (start < 0 || end < start || dividers == null || dividers.size() < end - start
                || dividers.size() > Integer.MAX_VALUE - start) return false;
        int last = 0;
        for (int i = 0; i < dividers.size(); i++) {
            int position = dividers.get(i);
            if (position < last || position > size) return false;
            last = position;
        }
        return last == size;
    }

    static IntList snapshot(IntList dividers) {
        IntList copy = new IntList(dividers.size());
        for (int i = 0; i < dividers.size(); i++) copy.add(dividers.get(i));
        return copy;
    }
}
