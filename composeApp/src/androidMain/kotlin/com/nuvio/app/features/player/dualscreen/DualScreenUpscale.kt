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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.player.AiUpscale

private val UpscaleMuted = Color(0xFF9AA1A8)
private val UpscaleSurface = Color(0xFF15181C)

/** A small "AI" pill, shown whenever upscaling is actually running. Tap to change the mode. */
@Composable
internal fun AiUpscaleBadge(accent: Color, onTap: () -> Unit = { AiUpscale.cycleMode() }) {
    val status by AiUpscale.status.collectAsState()
    if (!status.active) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(50))
            .clickable(onClick = onTap)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Upscale is on", tint = accent, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text("AI", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * What AI Upscale is doing right now, under the controls, while it's switched on:
 * "AI Upscale · 720p → 1080p · FSRCNNX · Fast · about 9% battery an hour".
 */
@Composable
internal fun AiUpscaleStrip(
    state: DualScreenPlayerState,
    actions: DualScreenPlayerActions?,
    accent: Color,
    tap: (() -> Unit) -> Unit,
) {
    val mode by AiUpscale.mode.collectAsState()
    val status by AiUpscale.status.collectAsState()
    if (mode == AiUpscale.Mode.Off) return
    val line = when {
        status.active -> listOfNotNull(status.scale, status.model).joinToString(" · ")
        status.needsLibmpv -> "Works with the libmpv player"
        else -> status.note ?: "Ready · starts when a video needs it"
    }
    val extra = when {
        status.active && status.note != null -> status.note
        status.active && status.batteryPerHour != null -> "Using about ${status.batteryPerHour}% battery an hour"
        status.active -> "Uses more battery while it's on"
        else -> null
    }
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (status.active) accent.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = if (status.active) accent else UpscaleMuted,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                (if (status.active) "AI Upscale on · " else "AI Upscale · ") + line,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            extra?.let { Text(it, color = UpscaleMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (status.needsLibmpv && state.canSwitchToLibmpv) {
            Text(
                "Switch",
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { tap { actions?.switchToLibmpv() } }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        } else {
            Text(
                mode.label,
                color = accent,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { tap { AiUpscale.cycleMode() } }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** The one-time note when AI Upscale is first switched on: it costs battery, and how we keep that down. */
@Composable
internal fun AiUpscaleNotice(accent: Color) {
    val showing by AiUpscale.notice.collectAsState()
    if (!showing) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(UpscaleSurface)
                .clickable(enabled = false) {}
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("AI Upscale", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "This uses the Thor's graphics chip to sharpen videos below 1080p, so it uses more battery " +
                        "and the Thor may run warmer.",
                    color = Color.White,
                    fontSize = 14.sp,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "To keep that down, it only runs when a video needs it, gets lighter when the Thor is warm, " +
                    "the battery is low or Battery Saver is on, and turns off below 15%. " +
                    "You'll see an AI badge on this screen whenever it's working.",
                color = UpscaleMuted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Not now",
                    color = Color.White,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { AiUpscale.declineNotice() }
                        .padding(vertical = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    "Turn on",
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent)
                        .clickable { AiUpscale.acceptNotice() }
                        .padding(vertical = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
