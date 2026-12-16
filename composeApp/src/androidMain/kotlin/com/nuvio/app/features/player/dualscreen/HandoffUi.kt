package com.nuvio.app.features.player.dualscreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.thorlink.HandoffState

/**
 * A vertical swipe that sends the movie (up, towards the TV) or takes it back (down, towards you).
 * Fires once per drag past about 64 dp, with a haptic tick; short drags do nothing.
 */
internal fun Modifier.handoffSwipe(up: Boolean, enabled: Boolean = true, onSwipe: () -> Unit): Modifier =
    if (!enabled) this else composed {
        val threshold = with(LocalDensity.current) { 64.dp.toPx() }
        val haptic = LocalHapticFeedback.current
        val latest by rememberUpdatedState(onSwipe)
        var travelled by remember { mutableFloatStateOf(0f) }
        pointerInput(up) {
            detectVerticalDragGestures(
                onDragStart = { travelled = 0f },
                onDragCancel = { travelled = 0f },
                onDragEnd = {
                    if ((up && travelled < -threshold) || (!up && travelled > threshold)) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latest()
                    }
                    travelled = 0f
                },
            ) { change, dy ->
                travelled += dy
                change.consume()
            }
        }
    }

/** "Watch here": takes the movie back from the TV, from where it is. Shown on the cast remote. */
@Composable
internal fun WatchHereChip(look: CastLook) {
    val handoff by ThorHandoff.state.collectAsState()
    val canTake = handoff is HandoffState.OnTv || handoff is HandoffState.Detached
    if (!canTake) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(look.accent.copy(alpha = 0.16f))
            .clickable { ThorCast.stopCasting(continueOnThor = true) }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = look.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Watch here", color = look.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private enum class HandoffPhase { Throw, Catch, Move }

/**
 * The top screen while a movie changes hands: its poster travels between a TV and the Thor (up when
 * sending, down when taking it back), so you see where it's going while the other side gets ready.
 */
@Composable
internal fun HandoffOverlay(state: DualScreenPlayerState, look: CastLook) {
    val handoff by ThorHandoff.state.collectAsState()
    val cast by ThorCast.ui.collectAsState()
    val phase = when (handoff) {
        is HandoffState.Sending -> HandoffPhase.Throw
        is HandoffState.TakingBack -> HandoffPhase.Catch
        is HandoffState.Moving -> HandoffPhase.Move
        else -> null
    }
    var shown by remember { mutableStateOf(HandoffPhase.Throw) }
    if (phase != null) shown = phase
    val tvName = when (val h = handoff) {
        is HandoffState.Moving -> ThorCast.ui.value.devices.firstOrNull { it.id == h.to }?.name
        else -> null
    } ?: cast.deviceName ?: "the TV"

    AnimatedVisibility(visible = phase != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(450))) {
        val motion = rememberInfiniteTransition(label = "handoff")
        val t by motion.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_300, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "travel",
        )
        val towardTv = shown != HandoffPhase.Catch
        // 0 = at the Thor (bottom), 1 = at the TV (top).
        val at = if (towardTv) t else 1f - t
        val glow by motion.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "glow")
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(
                    Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = look.accent.copy(alpha = if (towardTv) glow else 0.55f),
                    modifier = Modifier.size(52.dp),
                )
                Box(Modifier.height(150.dp).width(120.dp), contentAlignment = Alignment.TopCenter) {
                    val y = (1f - at) * 92f
                    val scale = 0.62f + (1f - at) * 0.38f
                    AsyncImage(
                        model = state.posterUrl ?: state.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .offset(y = y.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = 0.35f + 0.65f * (1f - kotlin.math.abs(at - 0.5f) * 0.9f)
                            }
                            .size(width = 62.dp, height = 92.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(look.surface),
                    )
                }
                Icon(
                    Icons.Rounded.VideogameAsset,
                    contentDescription = null,
                    tint = look.accent.copy(alpha = if (towardTv) 0.55f else glow),
                    modifier = Modifier.size(46.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    when (shown) {
                        HandoffPhase.Throw -> "Sending to $tvName…"
                        HandoffPhase.Catch -> "Bringing it back from $tvName…"
                        HandoffPhase.Move -> "Moving to $tvName…"
                    },
                    color = look.text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when (shown) {
                        HandoffPhase.Throw -> "The Thor lets go once the TV is playing"
                        HandoffPhase.Catch -> "The TV pauses now and stops once this plays"
                        HandoffPhase.Move -> "The first TV stops once the new one plays"
                    },
                    color = look.muted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
