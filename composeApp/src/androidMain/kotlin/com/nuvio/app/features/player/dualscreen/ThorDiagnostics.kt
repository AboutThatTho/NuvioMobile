package com.nuvio.app.features.player.dualscreen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.dub.DubEngine
import com.nuvio.app.features.dub.DubModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors

/**
 * A report of what the Thor features are doing (AI dub, casting, Who's on screen, the players),
 * with the app's own recent log, to read on the bottom screen or share. Web addresses are cut
 * down to their host, so no sign-in links or tokens end up in it.
 */
internal object ThorDiagnostics {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "thor-diagnostics").apply { isDaemon = true } }
    private var appContext: Context? = null

    private val mutableOpen = MutableStateFlow(false)
    val open: StateFlow<Boolean> = mutableOpen.asStateFlow()
    private val mutableText = MutableStateFlow("")
    val text: StateFlow<String> = mutableText.asStateFlow()

    private val tags = listOf(
        "AuthRepository", "DeviceLink", "Supabase", "Auth", "NuvioDub", "NuvioThorCast", "NuvioOnScreen", "NuvioAiUpscale", "NuvioRadio", "NuvioPia",
        "sherpa", "AndroidRuntime", "ExoPlayerImpl", "MediaCodecAudioRenderer", "DefaultAudioSink", "mpv", "tflite", "Nsd",
    )

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    fun show() {
        mutableOpen.value = true
        refresh()
    }

    fun close() {
        mutableOpen.value = false
    }

    fun refresh() {
        val context = appContext ?: return
        mutableText.value = "Collecting…"
        worker.execute { mutableText.value = runCatching { build(context) }.getOrElse { "Couldn't collect: $it" } }
    }

    fun share() {
        val context = appContext ?: return
        val body = text.value
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Nuvio Thor diagnostics")
            .putExtra(Intent.EXTRA_TEXT, body)
        context.startActivity(Intent.createChooser(send, "Share diagnostics").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun copy() {
        val context = appContext ?: return
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?.setPrimaryClip(ClipData.newPlainText("Nuvio Thor diagnostics", text.value))
    }

    private fun build(context: Context): String = buildString {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        appendLine("Nuvio Thor ${info?.versionName ?: "?"} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        val player = DualScreenBridge.state.value
        appendLine(
            "Player: " + if (player == null) "closed" else listOf(
                if (player.onLibmpv) "libmpv" else "ExoPlayer",
                player.title,
                "at ${player.positionMs / 1000}s",
                if (player.isPlaying) "playing" else "paused",
                "audio=${player.audioLanguage ?: "?"}",
                "source=${hostOf(player.castUrl)}",
                if (player.liveChannelKey != null) "live" else null,
            ).filterNotNull().joinToString(" · "),
        )
        val dub = DubEngine.status.value
        appendLine("AI dub: ${if (DubEngine.enabled.value) "on" else "off"} · ${dub.phase} · ${dub.message} · heard ${dub.heard} · dubbed ${dub.lines} · late ${dub.late} · ${dub.msPerLine}ms/line · ${dub.script ?: "-"} · ${dub.output ?: "-"}")
        val folder = DubModels.dir(context)
        appendLine("Dub models: " + DubModels.all.joinToString(" ") { model ->
            val size = File(folder, model.name).length()
            val part = File(folder, model.name + ".part").length()
            when {
                size == model.bytes -> "${model.name.take(14)}✓"
                part > 0 -> "${model.name.take(14)}…${part * 100 / model.bytes}%"
                else -> "${model.name.take(14)}✗"
            }
        })
        val cast = ThorCast.ui.value
        appendLine("Cast: TVs=${cast.devices.joinToString { "${it.name}(${it.model ?: "?"})" }.ifBlank { "none found" }} · connecting=${cast.connecting} · casting=${cast.casting} · tv=${cast.deviceName ?: "-"} · ${cast.message ?: ""}")
        val server = runCatching { com.nuvio.app.core.network.ServerConfigurationRepository.active.value }.getOrNull()
        appendLine(
            "Account: server=${hostOf(server?.backendUrl)} custom=${server?.isCustom} key=${if (com.nuvio.app.core.network.SupabaseConfig.ANON_KEY.isBlank()) "missing" else "present"} · " +
                "state=${runCatching { com.nuvio.app.core.auth.AuthRepository.state.value::class.simpleName }.getOrNull()} · " +
                "error=${runCatching { com.nuvio.app.core.auth.AuthRepository.error.value }.getOrNull() ?: "-"}",
        )
        appendLine("Who's on screen: ${if (DualScreenSettings.isOn(DualScreenSettings.Feature.OnScreenCast)) "on" else "off"} · ${OnScreenCast.status.value.ifBlank { "-" }} · cast photos ${player?.cast?.count { !it.photoUrl.isNullOrBlank() } ?: 0} · matched ${OnScreenCast.people.value.joinToString { it.name }.ifBlank { "nobody" }}")
        appendLine()
        appendLine("Recent log:")
        val log = runCatching {
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=${Process.myPid()}", "-t", "6000"))
            process.inputStream.bufferedReader().use { it.readLines() }
        }.getOrElse { listOf("(log unavailable: $it)") }
        log.filter { line -> tags.any { line.contains(it, ignoreCase = true) } || line.contains(" E/") || line.contains(" F/") }
            .takeLast(220)
            .forEach { appendLine(redact(it)) }
    }

    private fun hostOf(url: String?): String = url?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() } ?: "-"

    private fun redact(line: String): String =
        line.replace(Regex("https?://([^/\\s:]+)[^\\s\"')]*")) { "<${it.groupValues[1]}>" }
}

/** The report on the bottom screen: read, refresh, copy or share it. */
@Composable
internal fun ThorDiagnosticsOverlay() {
    val open by ThorDiagnostics.open.collectAsState()
    if (!open) return
    val text by ThorDiagnostics.text.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2080A0D))
            .clickable(enabled = false) {}
            .padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Text("Diagnostics", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(top = 6.dp))
            listOf(
                "Refresh" to { ThorDiagnostics.refresh() },
                "Copy" to { ThorDiagnostics.copy() },
                "Share" to { ThorDiagnostics.share() },
                "Close" to { ThorDiagnostics.close() },
            ).forEach { (label, action) ->
                Text(
                    label,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)).clickable { action() }.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(8.dp),
        ) {
            Text(text, color = Color(0xFFB8C4CC), fontSize = 9.sp, fontFamily = FontFamily.Monospace, lineHeight = 11.sp)
        }
    }
}
