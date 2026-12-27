package com.nuvio.tv.youtube

import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.findActivity
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.launch

/** What a sheet's own parts need of it. */
internal class RisingSheet(
    column: ColumnScope,
    /** Slides it down, then closes it. */
    val close: () -> Unit,
    /** For its top: dragged down, it takes the sheet with it. */
    val handle: Modifier,
    /** Round its list: pulled down past the first line, the list takes the sheet with it. */
    val pullsSheet: Modifier
) : ColumnScope by column

/**
 * A sheet that rises from the bottom of an upright phone, as the YouTube app's comments do, and is pulled down to close.
 * It fills the room under an upright video; over a Short it leaves the top of it in sight. Held sideways it slides in
 * at the right instead, beside the video, which makes room for it ([nuTubeSideRoom]).
 */
@Composable
internal fun BoxScope.NuTubeRisingSheet(onClose: () -> Unit, content: @Composable RisingSheet.() -> Unit) {
    com.nuvio.tv.mobile.MobileFillsPage()
    KeyboardMovesOnlyTheSheet()
    val scope = rememberCoroutineScope()
    val down = remember { Animatable(1f) }
    val keyboard = LocalSoftwareKeyboardController.current
    val close: () -> Unit = {
        keyboard?.hide()
        scope.launch { down.animateTo(1f, tween(SHEET_MS)); onClose() }
    }
    LaunchedEffect(Unit) { down.animateTo(0f, tween(SHEET_MS)) }
    BackHandler { close() }

    BoxWithConstraints(Modifier.matchParentSize()) {
        val window = LocalWindowInfo.current.containerSize.height
        val beside = isSideways()
        val overAll = !beside && constraints.maxHeight > window * 0.85f
        val sheetPx = constraints.maxHeight * if (overAll) OVER_SHORT else 1f
        if (overAll) Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = 1f - down.value }.background(Color.Black.copy(alpha = 0.5f)) // theme-check: ok: dims the video behind
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = close)
        )
        val pull: (Float) -> Unit = { by -> scope.launch { down.snapTo((down.value + by / sheetPx).coerceIn(0f, 1f)) } }
        val letGo: (Float) -> Unit = { speed ->
            if (down.value > CLOSE_FROM || (speed > CLOSE_SPEED && down.value > 0f)) close() else scope.launch { down.animateTo(0f, tween(SHEET_MS)) }
        }
        // Pulled down past the first line, the list takes the sheet with it.
        val pullWithList = remember(sheetPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (down.value <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    pull(available.y)
                    return Offset(0f, available.y)
                }
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    pull(available.y)
                    return Offset(0f, available.y)
                }
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (down.value <= 0f) return Velocity.Zero
                    letGo(available.y)
                    return available
                }
            }
        }
        Column(
            Modifier.align(if (beside) Alignment.CenterEnd else Alignment.BottomCenter)
                .then(if (beside) Modifier.width(besideWidth()) else Modifier.fillMaxWidth())
                .height(if (overAll) maxHeight * OVER_SHORT else maxHeight)
                .graphicsLayer {
                    if (beside) translationX = down.value * size.width else translationY = down.value * size.height
                    shape = if (beside) RectangleShape else SHEET_SHAPE
                    clip = true
                }
                .background(CommentsBackground)
                // Touches between the lines stay here. Not a button: a screen reader would read all the lines as its name.
                .pointerInput(Unit) { detectTapGestures { keyboard?.hide() } }
                .imePadding().navigationBarsPadding()
        ) {
            // Sideways there is nothing to pull down: the X and Back close it.
            val handle = if (beside) Modifier else Modifier.draggable(rememberDraggableState(pull), Orientation.Vertical, onDragStopped = { letGo(it) })
            RisingSheet(this, close, handle, if (beside) Modifier else Modifier.nestedScroll(pullWithList)).content()
        }
    }
}

/** The top of a sheet: the bar to pull it by, its [title] with [count] beside it, and the X. */
@Composable
internal fun SheetTitle(title: String, count: String?, onClose: () -> Unit, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    if (!isSideways()) Box(
        Modifier.align(Alignment.CenterHorizontally).padding(top = NuvioTheme.spacing.md).size(width = 36.dp, height = 4.dp)
            .background(NuvioTheme.colors.TextTertiary, CircleShape)
    )
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Text(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = NuvioTheme.colors.TextPrimary, modifier = Modifier.spokenHeading()
        )
        Text(count.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextSecondary)
        Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClose), Alignment.Center) {
            Icon(Icons.Default.Close, stringResource(R.string.action_close), tint = NuvioTheme.colors.TextPrimary)
        }
    }
}

/** How the screen is now. Not MobileMode's view, which a player keeps as it was when it opened. */
@Composable
private fun isSideways(): Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/** The sheet's width beside a video: never more than half the screen. */
@Composable
private fun besideWidth(): Dp = minOf(440.dp, LocalConfiguration.current.screenWidthDp.dp / 2)

/** On a phone or tablet held sideways: the room nuTube's open side panel takes, so the video stands whole beside it. */
@Composable
internal fun nuTubeSideRoom(state: PlayerUiState): Dp = when {
    !state.showYouTubePanel || !rememberIsPhoneDevice() || !isSideways() -> 0.dp
    state.youTubePanelStartWithComments -> besideWidth()
    state.youTubePanelStartWithPlaylists || state.youTubePanelStartWithDescription -> PANEL_WIDTH
    else -> 0.dp
}

/** The sheet makes room for the keyboard itself; Android would push the whole window up as well. */
@Composable
private fun KeyboardMovesOnlyTheSheet() {
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(window) {
        val before = window.attributes.softInputMode
        // Before Android 11 the keyboard's height is only told to a window that makes room for it.
        window.setSoftInputMode(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        onDispose { window.setSoftInputMode(before) }
    }
}

private val SHEET_SHAPE = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) // theme-check: ok: a sheet, round at the top only
private const val SHEET_MS = 240
/** How much of a Short its comments cover. */
private const val OVER_SHORT = 0.72f
/** Pulled down so far of its own height, or let go this fast (pixels a second), the sheet closes. */
private const val CLOSE_FROM = 0.25f
private const val CLOSE_SPEED = 1_200f
