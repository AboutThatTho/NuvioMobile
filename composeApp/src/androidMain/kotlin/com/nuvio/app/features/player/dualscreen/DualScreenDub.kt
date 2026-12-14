package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.dub.DubEngine
import com.nuvio.app.features.dub.DubModels

private val DubMuted = Color(0xFF9AA1A8)
private val DubSurface = Color(0xFF15181C)

/** A small "DUB" pill while English lines are playing. */
@Composable
internal fun AiDubBadge(accent: Color) {
    val status by DubEngine.status.collectAsState()
    val on by DubEngine.enabled.collectAsState()
    if (!on || status.phase != DubEngine.Phase.Dubbing) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "AI English dub is on", tint = accent, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text("DUB", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** Under the controls while AI dub is on: what it's doing, and the latest English line. */
@Composable
internal fun AiDubStrip(
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
    accent: Color,
    tap: (() -> Unit) -> Unit,
) {
    val on by DubEngine.enabled.collectAsState()
    val status by DubEngine.status.collectAsState()
    if (!on) return
    Spacer(Modifier.height(8.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (status.phase == DubEngine.Phase.Dubbing) accent.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.RecordVoiceOver,
                contentDescription = null,
                tint = if (status.phase == DubEngine.Phase.Dubbing) accent else DubMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "AI dub · " + when (status.phase) {
                    DubEngine.Phase.Downloading -> "Downloading voices ${percent(status.downloadedBytes, status.totalBytes)}%"
                    DubEngine.Phase.Dubbing -> status.message + if (status.voices > 0) " · ${status.voices} voice${if (status.voices == 1) "" else "s"}" else ""
                    else -> status.message.ifBlank { "On" }
                },
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val action: Pair<String, () -> Unit>? = when (status.phase) {
                DubEngine.Phase.NeedsExoPlayer -> if (state.onLibmpv) "Switch" to { actions?.switchToExoPlayer(); Unit } else null
                DubEngine.Phase.NeedsModels, DubEngine.Phase.Error -> "Download" to { DubEngine.startDownload() }
                DubEngine.Phase.Downloading -> "Pause" to { DubEngine.cancelDownload() }
                else -> DubEngine.quality.value.label to { DubEngine.cycleQuality() }
            }
            action?.let { (label, run) ->
                Text(
                    label,
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { tap(run) }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (status.phase == DubEngine.Phase.Downloading) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(
                    Modifier
                        .fillMaxWidth((status.downloadedBytes.toFloat() / status.totalBytes.coerceAtLeast(1)).coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(accent),
                )
            }
        }
        // What it's doing, for tuning and for telling what went wrong.
        if (status.heard > 0 || status.output != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                listOfNotNull(
                    "Heard ${status.heard}",
                    "Dubbed ${status.lines}",
                    "Too late ${status.late}".takeIf { status.late > 0 },
                    (String.format(java.util.Locale.US, "%.1f s/line", status.msPerLine / 1000f)).takeIf { status.msPerLine > 0 },
                    status.script,
                    status.output,
                ).joinToString(" · "),
                color = DubMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        status.lastLine?.takeIf { status.phase == DubEngine.Phase.Dubbing || status.phase == DubEngine.Phase.CatchingUp }?.let { line ->
            Spacer(Modifier.height(4.dp))
            Text("“$line”", color = DubMuted, fontSize = 11.sp, fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun percent(done: Long, total: Long): Int = if (total <= 0) 0 else (done * 100 / total).toInt()

/** The first time: what AI dub does, what it downloads and what it costs. */
@Composable
internal fun AiDubIntro(accent: Color) {
    val showing by DubEngine.intro.collectAsState()
    if (!showing) return
    val megabytes = DubModels.totalBytes / 1_000_000L
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(DubSurface)
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("AI English dub (beta)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Hear Japanese (or any language) in English, in the characters' own voices. Everything runs on the Thor, free: " +
                    "it listens ahead, translates each line, copies each voice and its emotion, and swaps the original voice for the English one, keeping the music and effects.",
                color = Color.White,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "• Downloads about $megabytes MB of voice models once (use Wi-Fi).\n" +
                    "• Uses a lot of battery and the Thor will run warm while dubbing.\n" +
                    "• The first English lines take about half a minute; until then you hear the original.\n" +
                    "• When the video has English subtitles, they become the script (best for anime); otherwise it translates by ear.\n" +
                    "• Works with either player, on shows and movies (not live channels).\n" +
                    "• Opening and ending songs stay in the original.",
                color = DubMuted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Not now",
                    color = Color.White,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                        .clickable { DubEngine.dismissIntro() }.padding(vertical = 12.dp),
                )
                Text(
                    if (DubEngine.modelsReady()) "Turn on" else "Download & turn on",
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(accent)
                        .clickable { DubEngine.acceptIntro() }.padding(vertical = 12.dp),
                )
            }
        }
    }
}
