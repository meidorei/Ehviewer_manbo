package com.hippo.ehviewer.ui.dialog

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Observer
import com.hippo.app.ProgressDialog
import com.hippo.content.FileProvider
import com.hippo.ehviewer.BuildConfig
import com.hippo.ehviewer.R
import com.hippo.ehviewer.ui.SettingsActivity
import com.hippo.ehviewer.updater.AppUpdater
import com.hippo.ehviewer.updater.UpdateRelease

/** A viewless host so rotation and the permission result use the same flow on both screens. */
class UpdateDialog : Fragment() {
    companion object {
        private const val TAG = "app-update"
        private const val PENDING_APK = "pending-apk"
        private const val SUPPORT_URL =
            "https://github.com/xiaojieonly/Ehviewer_CN_SXJ/blob/BiLi_PC_Gamer/feedauthor/support.md"

        @JvmStatic
        fun check(activity: FragmentActivity, manual: Boolean) {
            val manager = activity.supportFragmentManager
            if (activity.isFinishing || activity.isDestroyed || manager.isStateSaved) return
            if (manager.findFragmentByTag(TAG) == null) {
                manager.beginTransaction().add(UpdateDialog(), TAG).commitNow()
            }
            AppUpdater.check(activity, manual)
            if (manual && AppUpdater.state.value === AppUpdater.Checking) {
                Toast.makeText(activity, R.string.local_update_checking, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var dialog: AlertDialog? = null
    private var pending: AppUpdater.Apk? = null
    private val observer = Observer<AppUpdater.State> { render(it) }
    private val permission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val apk = pending ?: return@registerForActivityResult
        pending = null
        if (canInstall()) {
            AppUpdater.resumeInstall(requireContext(), apk)
        } else {
            toast(R.string.app_update_permission_denied)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pending = savedInstanceState?.getParcelable(PENDING_APK)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(PENDING_APK, pending)
    }

    override fun onResume() {
        super.onResume()
        AppUpdater.state.observe(this, observer)
    }

    override fun onPause() {
        AppUpdater.state.removeObserver(observer)
        closeDialog()
        super.onPause()
    }

    private fun closeDialog() {
        dialog?.dismiss()
        dialog = null
    }

    private fun render(state: AppUpdater.State) {
        val host = activity ?: return
        if (!isResumed || host.isFinishing || host.isDestroyed) return
        if (state !is AppUpdater.Downloading) closeDialog()
        when (state) {
            AppUpdater.Idle, AppUpdater.Checking -> Unit
            AppUpdater.Current -> {
                AppUpdater.dismiss()
                toast(R.string.update_to_date)
            }
            is AppUpdater.Offer -> {
                val release = state.release
                val notes = release.notes.replace("**", "").replace("## ", "").replace("`", "")
                val message = getString(R.string.update_plain, "v${release.version}",
                    Formatter.formatFileSize(host, release.size), notes).trimEnd()
                val prompt = builder().setTitle("EhViewer manbo · ${getString(R.string.new_version)}")
                    .setMessage(message)
                    .setPositiveButton(R.string.app_update_install) { _, _ ->
                        closeDialog()
                        AppUpdater.download(host, release)
                    }
                if (host is SettingsActivity) {
                    prompt.setNeutralButton(R.string.update_dialog_sponsor) { _, _ -> openPage(SUPPORT_URL) }
                }
                dialog = prompt.show()
            }
            is AppUpdater.Ready -> install(state.apk)
            is AppUpdater.Failed -> showFailure(state.message)
            is AppUpdater.Downloading -> {
                val progress = dialog as? ProgressDialog ?: ProgressDialog(host).apply {
                    setTitle(R.string.download_state_downloading)
                    setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
                    setMax(100)
                    setProgressNumberFormat(null)
                    setButton(AlertDialog.BUTTON_NEGATIVE, getString(R.string.cancel)) { _, _ ->
                        AppUpdater.dismiss()
                    }
                    setOnCancelListener { AppUpdater.dismiss() }
                    show()
                    dialog = this
                }
                progress.setProgress(state.percent)
            }
        }
    }

    private fun builder() = AlertDialog.Builder(requireContext())
        .setNegativeButton(R.string.cancel) { _, _ -> AppUpdater.dismiss() }
        .setOnCancelListener { AppUpdater.dismiss() }

    private fun canInstall() = try {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            requireContext().packageManager.canRequestPackageInstalls()
    } catch (_: SecurityException) {
        false
    }

    private fun install(apk: AppUpdater.Apk) {
        val host = requireActivity()
        if (!canInstall()) {
            dialog = builder()
                .setMessage(R.string.app_update_permission)
                .setPositiveButton(R.string.settings) { _, _ ->
                    pending = apk
                    AppUpdater.dismiss()
                    try {
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${host.packageName}")))
                    } catch (_: RuntimeException) {
                        pending = null
                        AppUpdater.installFailed()
                    }
                }.show()
            return
        }
        try {
            val file = apk.file(host)
            if (!file.isFile) {
                AppUpdater.installFailed()
                return
            }
            val uri = FileProvider.getUriForFile(host, BuildConfig.FILE_PROVIDER_AUTHORITY, file)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            AppUpdater.dismiss()
        } catch (_: RuntimeException) {
            AppUpdater.installFailed()
        }
    }

    private fun showFailure(message: Int) {
        dialog = builder().setMessage(message)
            .setPositiveButton(R.string.try_again) { _, _ ->
                AppUpdater.dismiss()
                check(requireActivity(), true)
            }
            .setNeutralButton(R.string.settings_about_latest_release) { _, _ ->
                AppUpdater.dismiss()
                openPage(UpdateRelease.RELEASES)
            }.show()
    }

    private fun openPage(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: RuntimeException) {
            AppUpdater.dismiss()
            toast(R.string.error_cannot_parse_the_url)
        }
    }

    private fun toast(message: Int) = Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
}
