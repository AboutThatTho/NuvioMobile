package com.nuvio.tv.core.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.FileProvider
import com.nuvio.tv.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches Nuvio Launcher Icons ([IconPackManager.DEFAULT_PACK]) and hands it to the system's installer, which asks the
 * user to confirm. It carries on when the menu it was started from closes. Only a file signed with our own key is used.
 */
@Singleton
class OwnPackDownload @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    sealed interface Status {
        data object Idle : Status
        data class Downloading(val percent: Int) : Status
        data object Failed : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    /** False in the Play Store version, which may not install apps. */
    val available: Boolean get() = BuildConfig.FEATURE_IN_APP_UPDATES_ENABLED

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val file get() = File(context.cacheDir, "icon_pack/nuvio-launcher-icons.apk")

    /** Starts the download; does nothing while one is running. */
    fun start() {
        val now = _status.value
        if (!available || now is Status.Downloading || !_status.compareAndSet(now, Status.Downloading(0))) return
        scope.launch {
            _status.value = runCatching {
                fetch()
                check(isOurs()) { "The file is not our icon pack" }
                install()
                Status.Idle
            }.getOrElse {
                Log.w("OwnPackDownload", "Icon pack download failed", it)
                file.delete()
                Status.Failed
            }
        }
    }

    /** The pack is installed: the downloaded file is no longer needed. */
    fun clear() {
        if (_status.value !is Status.Downloading) file.delete()
    }

    private fun fetch() {
        file.parentFile?.mkdirs()
        okHttpClient.newCall(Request.Builder().url(URL).build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = checkNotNull(response.body)
            val total = body.contentLength()
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) _status.value = Status.Downloading((done * 100 / total).toInt())
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION") // The newer signing details are missing for files on Android 9 and older
    private fun isOurs(): Boolean {
        val info = context.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) ?: return false
        val signers = info.signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }
        return info.packageName == IconPackManager.DEFAULT_PACK && signers == listOf(SIGNER_SHA256)
    }

    private fun install() {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private companion object {
        /** A release of its own on the launcher's GitHub, with a fixed tag. Mark it a pre-release: the updater asks for the latest. */
        const val URL = "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/download/launcher-icons/nuvio-launcher-icons.apk"
        const val SIGNER_SHA256 = "e80391f8ca7ab7113bb1d7ff18c4faa91533968ae83b9cb8e1a28682cf545b6a"
    }
}
