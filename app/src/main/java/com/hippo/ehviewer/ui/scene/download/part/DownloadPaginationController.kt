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
package com.hippo.ehviewer.ui.scene.download.part

import android.annotation.SuppressLint
import android.view.View
import androidx.activity.result.ActivityResult
import androidx.recyclerview.widget.RecyclerView
import com.hippo.ehviewer.callBack.SpiderInfoReadCallBack
import com.hippo.ehviewer.client.data.GalleryInfo
import com.hippo.ehviewer.dao.DownloadInfo
import com.hippo.ehviewer.spider.SpiderInfo
import com.hippo.ehviewer.sync.DownloadSpiderInfoExecutor
import com.hippo.ehviewer.ui.scene.download.DownloadsScene
import com.hippo.ehviewer.ui.scene.download.part.MyPageChangeListener.PageChangeCallback
import com.hippo.ehviewer.widget.MyEasyRecyclerView
import com.sxj.paginationlib.PaginationIndicator

/**
 * 下载列表分页与阅读进度。
 */
class DownloadPaginationController(private val mHost: Host) {
    interface Host {
        val list: MutableList<DownloadInfo>?

        val notifyAdapter: RecyclerView.Adapter<*>?

        val recyclerView: MyEasyRecyclerView?
    }

    @JvmField
    var indexPage: Int = 1
    var isCanPagination: Boolean = true
    @JvmField
    val paginationSize: Int = 500
    @JvmField
    val perPageCountChoices: IntArray = intArrayOf(50, 100, 200, 300, 500)

    @JvmField
    var pageSize: Int = perPageCountChoices.first()
    private var paginationIndicator: PaginationIndicator? = null
    private val pageChangeListener = MyPageChangeListener(object : PageChangeCallback {
        override fun onPageChanged(newIndexPage: Int) {
            onUserPageChange(newIndexPage, pageSize)
        }

        override fun onPageSizeChanged(newPageSize: Int) {
            onUserPageChange(indexPage, newPageSize)
        }
    })

    val spiderInfoMap: MutableMap<Long?, SpiderInfo?> = HashMap<Long?, SpiderInfo?>()

    private var spiderInfoRequestInFlight = false
    private var spiderInfoRefreshPending = false

    fun bindIndicator(indicator: PaginationIndicator?) {
        paginationIndicator?.setListener(null)
        paginationIndicator = indicator
    }

    private fun setPage(page: Int, count: Int) {
        if (page == indexPage && count == pageSize) return
        // EasyRecyclerView resolves checked positions against the current adapter on exit.
        mHost.recyclerView?.outOfCustomChoiceMode()
        indexPage = page
        pageSize = count
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun onUserPageChange(page: Int, count: Int) {
        setPage(page, count)
        mHost.notifyAdapter?.notifyDataSetChanged()
        mHost.recyclerView?.scrollToPosition(0)
        queryUnreadSpiderInfo()
    }

    fun positionInList(position: Int): Int = DownloadPaginationPolicy.positionInList(
        position, mHost.list?.size ?: 0, pageSize, indexPage, isCanPagination
    )

    fun listIndexInPage(position: Int): Int = DownloadPaginationPolicy.indexInPage(
        position, mHost.list?.size ?: 0, pageSize, indexPage, isCanPagination
    )

    private fun normalizePage(requestedPage: Int = indexPage) {
        val count = pageSize.coerceAtLeast(1)
        val page = DownloadPaginationPolicy.clampPage(
            mHost.list?.size ?: 0, count, requestedPage, isCanPagination
        )
        setPage(page, count)
        pageChangeListener.sync(indexPage, pageSize)
    }

    fun updatePaginationIndicator() {
        normalizePage()
        val indicator = paginationIndicator ?: return
        val size = mHost.list?.size ?: 0
        if (!DownloadPaginationPolicy.isPaged(size, isCanPagination)) {
            indicator.setListener(null)
            indicator.visibility = View.GONE
            return
        }
        indicator.visibility = View.VISIBLE
        indicator.setListener(pageChangeListener)
        indicator.initPaginationIndicator(pageSize, perPageCountChoices, size, indexPage)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun updateReadProcess(result: ActivityResult) {
        if (result.resultCode == DownloadsScene.LOCAL_GALLERY_INFO_CHANGE) {
            val data = result.data
            if (data != null) {
                val info = data.getParcelableExtra<GalleryInfo?>("info")

                // Check if this is an imported archive - skip SpiderInfo processing
                var isImportedArchive = false
                if (info is DownloadInfo) {
                    isImportedArchive = info.archiveUri != null &&
                            info.archiveUri.startsWith("content://")
                }

                if (!isImportedArchive && info != null) {
                    // Only process SpiderInfo for regular downloads, not imported archives
                    spiderInfoMap.remove(info.gid)
                    val spiderInfo = SpiderInfo.getSpiderInfo(info)
                    if (spiderInfo != null) {
                        spiderInfoMap[info.gid] = spiderInfo
                    }
                    trimSpiderInfoMapToCurrentPage()
                }

                //                mSpiderInfoMap.remove(info.gid);
//                SpiderInfo spiderInfo = getSpiderInfo(info);
                var position = -1
                val list = mHost.list
                val adapter = mHost.notifyAdapter
                if (list == null || adapter == null || info == null) {
                    return
                }
                for (i in list.indices) {
                    if (list[i].gid == info.gid) {
                        position = listIndexInPage(i)
                        break
                    }
                }
                if (position >= 0) {
                    adapter.notifyItemChanged(position)
                } else {
                    adapter.notifyDataSetChanged()
                }
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun resetReadingProgressInUi() {
        for (spiderInfo in spiderInfoMap.values) {
            if (spiderInfo != null) {
                spiderInfo.startPage = 0
            }
        }
        val adapter = mHost.notifyAdapter
        adapter?.notifyDataSetChanged()
    }

    val currentPageList: MutableList<DownloadInfo>
        get() {
            val list = mHost.list ?: return mutableListOf()
            val from = DownloadPaginationPolicy.pageStart(
                list.size, pageSize, indexPage, isCanPagination
            )
            val count = DownloadPaginationPolicy.itemCount(
                list.size, pageSize, indexPage, isCanPagination
            )
            return ArrayList(list.subList(from, from + count))
        }

    fun trimSpiderInfoMapToCurrentPage() {
        val pageList = this.currentPageList
        val keep: MutableSet<Long?> = HashSet<Long?>(pageList.size)
        for (info in pageList) {
            keep.add(info.gid)
        }
        spiderInfoMap.keys.retainAll(keep)
    }

    fun queryUnreadSpiderInfo() {
        val list = mHost.list ?: return
        trimSpiderInfoMapToCurrentPage()
        val pageList = this.currentPageList
        val requestList: MutableList<DownloadInfo> = ArrayList<DownloadInfo>()
        for (i in pageList.indices) {
            val info = pageList[i]
            if (!spiderInfoMap.containsKey(info.gid) || spiderInfoMap[info.gid] == null) {
                requestList.add(info)
            }
        }
        if (requestList.isEmpty()) {
            return
        }
        fetchSpiderInfo(requestList)
    }

    fun fetchSpiderInfo(infos: MutableList<DownloadInfo>) {
        if (spiderInfoRequestInFlight) {
            spiderInfoRefreshPending = true
            return
        }
        spiderInfoRequestInFlight = true
        val executor = DownloadSpiderInfoExecutor(ArrayList(infos)) { resultMap ->
            spiderInfoRequestInFlight = false
            if (resultMap != null) spiderInfoResultCallBack(resultMap)
            if (spiderInfoRefreshPending) {
                spiderInfoRefreshPending = false
                queryUnreadSpiderInfo()
            }
        }
        executor.execute()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun spiderInfoResultCallBack(resultMap: MutableMap<Long?, SpiderInfo?>) {
        val available = mHost.list?.map { it.gid }?.toSet() ?: emptySet()
        for ((gid, info) in resultMap) {
            if (gid in available) spiderInfoMap[gid] = info
        }
        trimSpiderInfoMapToCurrentPage()
        val adapter = mHost.notifyAdapter
        if (adapter != null) {
            adapter.notifyDataSetChanged()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun initPage(position: Int) {
        val list = mHost.list ?: return
        if (position !in list.indices) return
        val previousPage = indexPage
        normalizePage(position / pageSize.coerceAtLeast(1) + 1)
        if (indexPage != previousPage) {
            paginationIndicator?.skip2Pos(indexPage)
            mHost.notifyAdapter?.notifyDataSetChanged()
            queryUnreadSpiderInfo()
        }
        mHost.recyclerView?.scrollToPosition(listIndexInPage(position))
    }
}
