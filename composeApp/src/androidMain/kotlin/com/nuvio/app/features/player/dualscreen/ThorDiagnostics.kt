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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.sync.SyncManager
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.profiles.ProfileRepository
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class DiagnosticsAddonRow(
    val url: String = "",
    @SerialName("profile_id") val profileId: Int = 0,
    val enabled: Boolean = true,
)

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
    /** Which screen shows the report: the top screen (from Settings) or the bottom one. */
    private val mutableOnTop = MutableStateFlow(false)
    val onTop: StateFlow<Boolean> = mutableOnTop.asStateFlow()
    private val mutableText = MutableStateFlow("")
    val text: StateFlow<String> = mutableText.asStateFlow()

    private val tags = listOf(
        "AuthRepository", "DeviceLink", "Supabase", "Auth", "NuvioDub", "NuvioThorCast", "NuvioOnScreen", "NuvioAiUpscale", "NuvioRadio", "NuvioPia",
        "AddonRepository", "SyncManager", "ProfileRepository", "StreamsRepository", "StreamsRepo", "StreamSearch", "PluginRepository", "NuvioPia", "NuvioPiaAuto", "NuvioLights", "NuvioTuyaRead",
        "sherpa", "AndroidRuntime", "ExoPlayerImpl", "MediaCodecAudioRenderer", "DefaultAudioSink", "mpv", "tflite", "Nsd",
    )

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    fun show(onTop: Boolean = false, context: Context? = null) {
        context?.let(::attach)
        mutableOnTop.value = onTop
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

    /** Pulls add-ons, plugins and settings from the account again, then refreshes the report. */
    fun syncAccount() {
        mutableText.value = "Syncing your account…"
        runCatching { SyncManager.pullAllForProfile(ProfileRepository.activeProfileId) }
        worker.execute {
            Thread.sleep(8000)
            val context = appContext ?: return@execute
            mutableText.value = runCatching { build(context) }.getOrElse { "Couldn't collect: $it" }
        }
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
        run {
            // Thor Link 2.0: with the movie on the TV, the Thor's player should be closed (0 players here).
            val handoff = ThorHandoff.state.value
            val players = if (DualScreenBridge.state.value != null) 1 else 0
            appendLine(
                "Thor Link: protocol ${if (ThorLink.isOpen()) ThorLink.tvProtocol else 0} · caps=${ThorLink.tvCaps.joinToString(",").ifBlank { "-" }} · " +
                    "movie=${handoff::class.simpleName} · players on this Thor=$players" +
                    if (handoff is com.nuvio.thorlink.HandoffState.OnTv && players > 0) " (should be 0)" else "",
            )
        }
        val server = runCatching { com.nuvio.app.core.network.ServerConfigurationRepository.active.value }.getOrNull()
        appendLine(
            "Account: server=${hostOf(server?.backendUrl)} custom=${server?.isCustom} key=${if (com.nuvio.app.core.network.SupabaseConfig.ANON_KEY.isBlank()) "missing" else "present"} · " +
                "state=${runCatching { com.nuvio.app.core.auth.AuthRepository.state.value::class.simpleName }.getOrNull()} · " +
                "error=${runCatching { com.nuvio.app.core.auth.AuthRepository.error.value }.getOrNull() ?: "-"}",
        )
        val tmdbOwn = runCatching { com.nuvio.app.features.tmdb.TmdbSettingsRepository.snapshot().apiKey.isNotBlank() }.getOrDefault(false)
        val tmdbBuilt = com.nuvio.app.features.tmdb.TmdbConfig.API_KEY.isNotBlank()
        appendLine("TMDB key: " + when {
            tmdbOwn -> "your own (Settings)"
            tmdbBuilt -> "built in"
            else -> "MISSING: Discover collections and cast photos can't load. Add yours in Settings > TMDB."
        })
        appendLine(runCatching { com.nuvio.app.core.lights.SmartLights.describe() }.getOrDefault("Room lights: ?"))
        appendLine(runCatching { CastSubtitles.describe() }.getOrDefault("Cast subtitles: ?"))
        appendLine(runCatching { ThorCast.describeLink() }.getOrDefault("Thor Link: ?"))
        appendAddons()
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

    private fun StringBuilder.appendAddons() {
        val profiles = runCatching { ProfileRepository.state.value }.getOrNull()
        val active = profiles?.activeProfile
        appendLine(
            "Profile: active=${ProfileRepository.activeProfileId}" +
                (active?.let { " \"${it.name}\" usesPrimaryAddons=${it.usesPrimaryAddons}" } ?: " (no profile object)") +
                " · profiles=" + (profiles?.profiles?.joinToString { "${it.profileIndex}:${it.name}${if (it.usesPrimaryAddons) "(primary add-ons)" else ""}" }?.ifBlank { "none" } ?: "?"),
        )
        val local = AddonRepository.uiState.value.addons
        appendLine("Add-ons on this device: ${local.size}")
        local.forEach { addon ->
            val manifest = addon.manifest
            val state = when {
                !addon.enabled -> "disabled"
                addon.isRefreshing -> "loading"
                manifest == null -> "FAILED: ${addon.errorMessage ?: "no manifest"}"
                else -> "ok"
            }
            val streams = manifest?.resources?.any { it.name == "stream" }
            appendLine(
                "  · ${addon.displayTitle} <${hostOf(addon.manifestUrl)}> $state" +
                    (if (manifest != null) " · streams=${if (streams == true) "yes" else "no"} · types=${manifest.types.joinToString("/")}" +
                        " · ids=${(manifest.idPrefixes + manifest.resources.flatMap { it.idPrefixes }).distinct().joinToString("/").ifBlank { "any" }}" else ""),
            )
        }
        val server = runCatching {
            runBlocking {
                withTimeout(10_000) {
                    SupabaseProvider.client.postgrest.from("addons")
                        .select(Columns.list("url", "profile_id", "enabled"))
                        .decodeList<DiagnosticsAddonRow>()
                }
            }
        }
        server.onSuccess { rows ->
            val byProfile = rows.groupBy { it.profileId }.toSortedMap()
            appendLine(
                "Add-ons on your account: ${rows.size} · " +
                    byProfile.entries.joinToString(" · ") { (profile, list) -> "profile $profile: ${list.size} (${list.count { it.enabled }} on)" }.ifBlank { "none" },
            )
            byProfile.forEach { (profile, list) ->
                appendLine("  profile $profile: " + list.joinToString(", ") { hostOf(it.url) })
            }
        }.onFailure { appendLine("Add-ons on your account: couldn't read (${it::class.simpleName}: ${it.message?.take(160)})") }
    }

    private fun hostOf(url: String?): String = url?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() } ?: "-"

    private fun redact(line: String): String =
        line.replace(Regex("https?://([^/\\s:]+)[^\\s\"')]*")) { "<${it.groupValues[1]}>" }
}

/** The report on the bottom screen: read, refresh, copy or share it. */
@Composable
internal fun ThorDiagnosticsOverlay(top: Boolean = false) {
    val open by ThorDiagnostics.open.collectAsState()
    val onTop by ThorDiagnostics.onTop.collectAsState()
    if (!open || onTop != top) return
    if (top) androidx.activity.compose.BackHandler { ThorDiagnostics.close() }
    val text by ThorDiagnostics.text.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (top) Modifier.background(Color(0xF2080A0D)).windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
            .background(Color(0xF2080A0D))
            .clickable(enabled = false) {}
            .padding(12.dp),
    ) {
        Text("Diagnostics", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            listOf(
                "Refresh" to { ThorDiagnostics.refresh() },
                "Sync account" to { ThorDiagnostics.syncAccount() },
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
            Text(text, color = Color(0xFFB8C4CC), fontSize = if (top) 11.sp else 9.sp, fontFamily = FontFamily.Monospace, lineHeight = if (top) 14.sp else 11.sp)
        }
    }
}
