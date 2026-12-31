package com.hippo.ehviewer.widget

import android.animation.Animator
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.github.ybq.android.spinkit.SpinKitView
import com.hippo.ehviewer.EhApplication
import com.hippo.ehviewer.R
import com.hippo.ehviewer.Settings
import com.hippo.ehviewer.client.EhClient
import com.hippo.ehviewer.client.EhRequest
import com.hippo.ehviewer.client.data.HomeDetail

class LimitsCountView : FrameLayout {
    private val context: Context
    private var refreshIcon: ImageView? = null
    private var refreshing: SpinKitView? = null
    private var limitsCount: TextView? = null

    private var fromGallery: TextView? = null
    private var fromTorrent: TextView? = null
    private var fromDownload: TextView? = null
    private var fromHentai: TextView? = null

    //    private TextView currentPower;
    private var resetLimits: TextView? = null

    private val requests = LimitsRequestState()
    private var resetDialog: AlertDialog? = null
    private var expandAfterLoad = false
    private var pendingGpCallback: GpCallback? = null

    fun interface GpCallback {
        fun onLoaded(gp: Long)
    }

    fun loadTotalGp(callback: GpCallback) {
        if (!Settings.isLogin() || !Settings.getShowEhLimits() || refreshIcon == null) return
        val gp = requests.detail?.totalGpGained ?: -1L
        if (gp >= 0) {
            callback.onLoaded(gp)
        } else {
            // Reuse an in-flight sidebar request without expanding the drawer.
            pendingGpCallback = callback
            onLoadData(refreshIcon!!)
        }
    }

    fun removeGpCallback(callback: GpCallback) {
        if (pendingGpCallback === callback) pendingGpCallback = null
    }

    private var onViewNeedGone: OnViewNeedGone? = null
    private var onViewNeedVisible: OnViewNeedVisible? = null

    var gone: Boolean = true

    private var animating = false

    private var index = 4

    private val rows: MutableList<TextView?> = ArrayList()

    constructor(context: Context) : super(context) {
        this.context = context
        init(context)
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        this.context = context
        init(context)
    }

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(
        context,
        attrs,
        defStyleAttr
    ) {
        this.context = context
        init(context)
    }

    constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyleAttr: Int,
        defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes) {
        this.context = context
        init(context)
    }

    private fun init(context: Context) {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.limits_count_main, this)
        val login = Settings.isLogin() && Settings.getShowEhLimits()
        if (!login) {
            this.visibility = GONE
            return
        }

        refreshIcon = findViewById(R.id.refresh_icon)
        refreshing = findViewById(R.id.refreshing)
        limitsCount = findViewById(R.id.limits_count)
        fromGallery = findViewById(R.id.from_gallery)
        fromTorrent = findViewById(R.id.from_torrent)
        fromDownload = findViewById(R.id.from_download)
        fromHentai = findViewById(R.id.from_hentai)
        //        currentPower = findViewById(R.id.current_power);
        resetLimits = findViewById(R.id.reset_limits)


        rows.add(fromGallery)
        rows.add(fromTorrent)
        rows.add(fromDownload)
        rows.add(fromHentai)
        //        rows.add(currentPower);
        rows.add(resetLimits)

        setOnClickListener { toggleDetails() }

        resetLimits!!.setOnClickListener { confirmReset() }
        limitsCount!!.setOnClickListener { toggleDetails() }
        refreshIcon!!.setOnClickListener { view: View -> this.onLoadData(view) }

        if (onViewNeedGone == null) {
            onViewNeedGone = OnViewNeedGone()
        }
        if (onViewNeedVisible == null) {
            onViewNeedVisible = OnViewNeedVisible()
        }
    }

    private fun confirmReset() {
        val quote = requests.detail ?: return
        if (resetDialog != null || !requests.canReset() || gone || animating ||
            !Settings.isLogin() || !Settings.getShowEhLimits()) return
        val cost = quote.resetCost()
        resetDialog = AlertDialog.Builder(context)
            .setTitle(R.string.limit_reset_title)
            .setMessage(context.getString(R.string.limit_reset_confirm, cost))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.limit_reset_title) { dialog, _ ->
                if (dialog === resetDialog && isAttachedToWindow &&
                    Settings.isLogin() && Settings.getShowEhLimits() &&
                    requests.beginReset(quote, cost)) {
                    executeRequest(EhClient.METHOD_RESET_LIMIT)
                }
            }
            .setOnDismissListener { if (it === resetDialog) resetDialog = null }
            .show()
    }

    override fun onDetachedFromWindow() {
        expandAfterLoad = false
        resetDialog?.dismiss()
        resetDialog = null
        super.onDetachedFromWindow()
    }

    fun onLoadData(view: View, checkData: Boolean) {
        if (!Settings.isLogin()) {
            return
        }
        if (!Settings.getShowEhLimits()) {
            this.visibility = GONE
            return
        } else {
            this.visibility = VISIBLE
        }
        if (checkData && requests.detail != null) {
            return
        }
        if (refreshIcon == null || refreshing == null) {
            return
        }
        onLoadData(view)
    }

    private fun onLoadData(view: View) {
        // A tap during the automatic drawer refresh should reuse it and still expand the rows.
        if (view === this) expandAfterLoad = true
        if (!requests.beginRefresh()) return
        resetDialog?.dismiss()
        executeRequest(EhClient.METHOD_GET_HOME)
    }

    private fun executeRequest(method: Int) {
        resetLimits!!.isEnabled = false
        refreshIcon!!.visibility = GONE
        refreshing!!.visibility = VISIBLE
        val request = EhRequest()
            .setMethod(method)
            .setCallback(LimitsCountDataListener())
        EhApplication.getEhClient(context).execute(request)
    }

    private fun toggleDetails() {
        if (animating) return
        when {
            !gone -> hide()
            requests.detail == null -> onLoadData(this)
            else -> show()
        }
    }

    private fun showNext() {
        rows[index]!!.visibility = VISIBLE
        rows[index]!!.animate().translationZ(-50f).alpha(1f).setDuration(100)
            .setListener(onViewNeedVisible)
    }

    private fun removeNext() {
        rows[index]!!.animate().translationZ(0f).alpha(0f).setDuration(100)
            .setListener(onViewNeedGone)
    }

    private fun bindingData(detail: HomeDetail) {
        fromGallery!!.text =
            resources.getString(R.string.from_gallery_visits, detail.fromGalleryVisits)
        fromTorrent!!.text =
            resources.getString(
                R.string.from_torrent_completions,
                detail.fromTorrentCompletions
            )
        fromDownload!!.text =
            resources.getString(R.string.from_archive_download, detail.fromArchiveDownloads)
        fromHentai!!.text =
            resources.getString(R.string.from_hentai_home, detail.fromHentaiAtHome)
    }

    fun hide() {
        expandAfterLoad = false
        if (animating || gone) {
            return
        }
        animating = true
        removeNext()
    }

    fun show() {
        if (animating || !gone) {
            return
        }
        animating = true
        showNext()
    }

    private inner class OnViewNeedVisible : Animator.AnimatorListener {
        override fun onAnimationStart(animation: Animator) {
        }

        override fun onAnimationEnd(animation: Animator) {
            if (index == 0) {
                gone = false
                animating = false
                return
            }
            index--
            showNext()
        }

        override fun onAnimationCancel(animation: Animator) {
        }

        override fun onAnimationRepeat(animation: Animator) {
        }
    }

    private inner class OnViewNeedGone : Animator.AnimatorListener {
        override fun onAnimationStart(animation: Animator) {
        }

        override fun onAnimationEnd(animation: Animator) {
//            fromGallery.setVisibility(GONE);
            rows[index]!!.visibility = GONE
            if (index == rows.size - 1) {
                animating = false
                gone = true
                return
            }
            index++
            removeNext()
        }

        override fun onAnimationCancel(animation: Animator) {
        }

        override fun onAnimationRepeat(animation: Animator) {
        }
    }

    private inner class LimitsCountDataListener : EhClient.Callback<HomeDetail> {
        override fun onSuccess(result: HomeDetail) {
            limitsCount!!.text = result.getImageLimits(context)
            val callback = pendingGpCallback
            val expand = expandAfterLoad
            finishLoading(result)
            bindingData(result)
            val gp = result.totalGpGained
            if (gp >= 0 && Settings.isLogin() && Settings.getShowEhLimits()) {
                callback?.onLoaded(gp)
            }
            if (expand && gone) show()
        }

        private fun finishLoading(result: HomeDetail? = null) {
            requests.finish(result)
            expandAfterLoad = false
            pendingGpCallback = null
            refreshIcon?.visibility = VISIBLE
            refreshing?.visibility = GONE
            resetLimits?.isEnabled = requests.canReset()
            resetLimits?.text = when {
                result == null || result.resetCost() < 0 -> resources.getString(R.string.limit_reset_unknown)
                result.resetCost() == 0L -> resources.getString(R.string.limit_unneed_reset)
                else -> resources.getString(R.string.reset_cost, result.resetCost())
            }
        }

        override fun onFailure(e: Exception) = finishLoading()

        override fun onCancel() = finishLoading()
    }
}
