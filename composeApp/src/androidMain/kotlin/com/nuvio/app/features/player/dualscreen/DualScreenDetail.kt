package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/**
 * The title's page on the second screen while its trailer plays full screen on the main one:
 * artwork, logo, details and the Play button, with controls for the trailer.
 */
@Composable
internal fun DualScreenDetailCard(
    state: DualScreenDetailState,
    actions: DualScreenDetailActions?,
) {
    val accent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val tap: (() -> Unit) -> Unit = { action ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }
    val autoTrailers by DualScreenAppBridge.autoTrailers.collectAsState()

    Box(modifier = Modifier.fillMaxSize().background(DualBackground)) {
        state.backgroundUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to DualBackground.copy(alpha = 0.45f),
                            0.55f to DualBackground.copy(alpha = 0.85f),
                            1f to DualBackground,
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Now playing the trailer", color = DualMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    text = if (autoTrailers) "Auto trailers: On" else "Auto trailers: Off",
                    color = DualMuted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(DualSurface.copy(alpha = 0.8f))
                        .clickable { tap { DualScreenSettings.setAutoTrailers(!autoTrailers) } }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (!state.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = state.logoUrl,
                    contentDescription = state.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxWidth(0.7f).height(64.dp),
                )
            } else {
                Text(state.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (state.facts.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(state.facts.joinToString("  ·  "), color = DualMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                state.overview?.let { overview ->
                    Text(
                        text = overview,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            TrailerProgress(state = state, accent = accent)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color.White)
                        .clickable { tap { actions?.play() } },
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(state.playLabel, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Text("A", color = Color.Black.copy(alpha = 0.45f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                CircleAction(
                    icon = if (state.trailerPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    description = if (state.trailerPlaying) "Pause trailer" else "Resume trailer",
                    badge = "X",
                ) { tap { actions?.toggleTrailer() } }
                CircleAction(icon = Icons.Rounded.Close, description = "Close trailer", badge = "B") {
                    tap { actions?.closeTrailer() }
                }
            }
        }
    }
}

@Composable
private fun TrailerProgress(state: DualScreenDetailState, accent: Color) {
    val fraction = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.15f)),
    ) {
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(fraction).background(accent))
    }
}

@Composable
private fun CircleAction(
    icon: ImageVector,
    description: String,
    badge: String,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(DualSurface)
                .clickable(onClick = onClick),
        ) {
            Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Text(badge, color = DualFaint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Light from the main screen spilling onto this one: soft pools of the colors along the main
 * screen's bottom edge, brightest at the hinge and fading down.
 */
internal fun Modifier.ambilightGlow(colors: AmbiColors?): Modifier =
    if (colors == null) {
        this
    } else {
        drawWithContent {
            drawContent()
            val count = colors.edge.size.coerceAtLeast(1)
            // 4D lighting: the glow swells on a hit.
            val swell = 1f + colors.pulse * 0.7f
            val reach = size.height * 0.6f * (1f + colors.pulse * 0.25f)
            colors.edge.forEachIndexed { index, value ->
                val color = Color(value)
                if (color == Color.Black) return@forEachIndexed
                val center = Offset((index + 0.5f) * size.width / count, -reach * 0.2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = (0.6f * swell).coerceAtMost(1f)), color.copy(alpha = 0.18f * swell), Color.Transparent),
                        center = center,
                        radius = reach,
                    ),
                    radius = reach,
                    center = center,
                    blendMode = BlendMode.Screen,
                )
            }
            // A faint wash down the sides from the left and right of the picture.
            listOf(0f to colors.left, size.width to colors.right).forEach { (x, value) ->
                val color = Color(value)
                if (color == Color.Black) return@forEach
                val center = Offset(x, size.height * 0.15f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = 0.3f), Color.Transparent),
                        center = center,
                        radius = size.width * 0.45f,
                    ),
                    radius = size.width * 0.45f,
                    center = center,
                    blendMode = BlendMode.Screen,
                )
            }
        }
    }
