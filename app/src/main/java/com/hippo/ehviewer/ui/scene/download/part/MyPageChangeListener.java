/*
 * Copyright 2016 Hippo Seven
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.hippo.ehviewer.ui.scene.download.part;

import com.sxj.paginationlib.PaginationIndicator;

/** The indicator replays the current page and count during initialization. */
final class MyPageChangeListener implements PaginationIndicator.OnChangedListener {
    private final PageChangeCallback callback;
    private int indexPage;
    private int pageSize;

    MyPageChangeListener(PageChangeCallback callback) {
        this.callback = callback;
    }

    void sync(int indexPage, int pageSize) {
        this.indexPage = indexPage;
        this.pageSize = pageSize;
    }

    @Override
    public void onPageSelectedChanged(int currentPagePos, int lastPagePos, int totalPageCount, int total) {
        if (indexPage != currentPagePos) {
            indexPage = currentPagePos;
            callback.onPageChanged(indexPage);
        }
    }

    @Override
    public void onPerPageCountChanged(int count) {
        if (pageSize != count) {
            pageSize = count;
            callback.onPageSizeChanged(count);
        }
    }

    interface PageChangeCallback {
        void onPageChanged(int page);
        void onPageSizeChanged(int count);
    }
}
