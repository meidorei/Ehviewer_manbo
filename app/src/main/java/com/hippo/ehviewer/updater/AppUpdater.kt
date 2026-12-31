package com.hippo.ehviewer.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.hippo.ehviewer.BuildConfig
import com.hippo.ehviewer.R
import com.hippo.util.IoThreadPoolExecutor
import kotlinx.parcelize.Parcelize
import okhttp3.Call
import java.io.File
import java.io.IOException

/** One job shared by the launch and settings screens. Only the foreground host presents its result. */
internal object AppUpdater {
    sealed interface State
    object Idle : State
    object Checking : State
    object Current : State
    class Offer(val release: UpdateRelease) : State
    class Downloading(val percent: Int) : State
    class Ready(val apk: Apk) : State
    class Failed(val message: Int) : State

    @Parcelize
    data class Apk(val version: Int, val size: Long, val sha256: String) : Parcelable {
        fun file(context: Context) = File(directory(context), "update-$version.apk")
    }

    private val main = Handler(Looper.getMainLooper())
    private val status = MutableLiveData<State>(Idle)
    val state: LiveData<State> = status
    private var checkedOnLaunch = false
    private var manual = false
    private var activeDownload: Call? = null

    private fun directory(context: Context) = File(context.cacheDir, "EhViewer/cache/updates")

    fun check(context: Context, userRequested: Boolean) {
        if (!userRequested && checkedOnLaunch) return
        checkedOnLaunch = true
        if (status.value === Checking) {
            if (userRequested) manual = true
            return
        }
        if (status.value !== Idle) return
        manual = userRequested
        status.value = Checking
        val app = context.applicationContext
        IoThreadPoolExecutor.instance.execute {
            val result = try {
                val installed = app.packageManager.getPackageInfo(app.packageName, 0)
                val code = PackageInfoCompat.getLongVersionCode(installed)
                // Leave uninstalled packages available for a verified retry.
                directory(app).listFiles()?.forEach { file ->
                    if (file.name.startsWith("update-")) {
                        val version = file.name.removePrefix("update-").removeSuffix(".apk").toLongOrNull()
                        if (file.name.endsWith(".part") || (version != null && version <= code)) file.delete()
                    }
                }
                UpdateClient.check(code, BuildConfig.BUILD_TYPE)?.let(::Offer) ?: Current
            } catch (_: Exception) {
                Failed(R.string.update_fail)
            }
            main.post { status.value = if (manual || result is Offer) result else Idle }
        }
    }

    fun download(context: Context, release: UpdateRelease) {
        if ((status.value as? Offer)?.release !== release) return
        val app = context.applicationContext
        val apk = Apk(release.version, release.size, release.sha256)
        val call = UpdateClient.newDownload(release)
        activeDownload = call
        status.value = Downloading(0)
        IoThreadPoolExecutor.instance.execute {
            val result = try {
                val dir = directory(app)
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create update cache")
                val file = apk.file(app)
                if (!file.exists() || !isCached(file, apk)) {
                    UpdateClient.download(call, file, release) { percent ->
                        main.post { if (activeDownload === call) status.value = Downloading(percent) }
                    }
                }
                verifyPackage(app, apk)
                Ready(apk)
            } catch (_: UpdateClient.InvalidApk) {
                apk.file(app).delete()
                Failed(R.string.app_update_invalid)
            } catch (_: Exception) {
                Failed(R.string.app_update_download_failed)
            }
            main.post {
                if (activeDownload === call) {
                    activeDownload = null
                    status.value = result
                }
            }
        }
    }

    private fun isCached(file: File, apk: Apk): Boolean = try {
        UpdateClient.verifyCached(file, apk.size, apk.sha256)
        true
    } catch (_: IOException) {
        false
    }

    // Android may recreate the process while the user is granting the installation permission.
    fun resumeInstall(context: Context, apk: Apk) {
        val app = context.applicationContext
        checkedOnLaunch = true
        status.value = Checking
        IoThreadPoolExecutor.instance.execute {
            val result = try {
                UpdateClient.verifyCached(apk.file(app), apk.size, apk.sha256)
                verifyPackage(app, apk)
                Ready(apk)
            } catch (_: Exception) {
                Failed(R.string.app_update_invalid)
            }
            main.post { status.value = result }
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(context: Context, apk: Apk) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val current = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(apk.file(context).absolutePath, flags)
            ?: throw UpdateClient.InvalidApk()
        if (!UpdateRelease.matchesApk(
                current.packageName, PackageInfoCompat.getLongVersionCode(current), signers(current),
                candidate.packageName, PackageInfoCompat.getLongVersionCode(candidate), signers(candidate),
                apk.version
            )) throw UpdateClient.InvalidApk()
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures.orEmpty().map { it.toCharsString() }.toSet()
    }

    fun installFailed() {
        status.value = Failed(R.string.app_update_install_failed)
    }

    fun dismiss() {
        activeDownload?.cancel()
        activeDownload = null
        status.value = Idle
    }
}
