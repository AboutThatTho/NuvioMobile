package com.nuvio.tv.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.ui.util.tryRequestFocus

/** How much of the screen's bottom the rows keep while the hero covers the page. */
private const val PEEK_FRACTION = 0.2f

/** Modern's rows area is 0.49 (landscape cards) or 0.52 of the screen; the rows sit at the top of it. */
private const val ROWS_AREA_FRACTION = 0.5f
private const val SLIDE_MS = 450

/**
 * Focus hand-off between the landing hero and the rows under it. Up from the first row (or from the Live TV
 * row above it) comes back here: see ModernHomeContent's key handler and LiveTvHomeRow.
 */
object HeroLanding {
    internal val requester = FocusRequester()

    @Volatile
    internal var attached = false

    /** Moves the highlight onto the hero. True when it took it. */
    fun focusHero(): Boolean = attached && requester.tryRequestFocus()
}

/**
 * Modern Home with a full-screen hero on top (Settings › Layout › Hero Landing). Home lands on the hero; only the
 * top of the first row shows at the bottom. Down slides the rows up over the hero, Up from the first row slides
 * them back down. Up from the hero reaches the top bar (the gear).
 *
 * The rows are the normal Modern Home, drawn underneath and pushed down while the hero shows, so everything
 * about them (rows, focus, Live TV above Continue Watching, the hero with its description, full-screen or to
 * the side as the person set it) stays as it was. Coming back from a title lands where Home was left.
 */
@Composable
internal fun HeroLandingHost(
    onOpen: (itemId: String, apiType: String) -> Unit,
    scrollToTopTrigger: Int,
    modifier: Modifier = Modifier,
    viewModel: HeroLandingViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val enabledSetting by viewModel.enabled.collectAsStateWithLifecycle()
    val allSlides by viewModel.slides.collectAsStateWithLifecycle()
    val enabled = enabledSetting && !com.nuvio.tv.mobile.rememberIsMobileView()
    val slides = if (enabled) allSlides else emptyList()
    val active = slides.isNotEmpty()

    var landing by remember { mutableStateOf(viewModel.landing) }
    var rowsFocused by remember { mutableStateOf(false) }
    var heroFocused by remember { mutableStateOf(false) }
    // Down on the hero asked for the rows. Any other way into them while the hero shows is handed back.
    var downIntent by remember { mutableStateOf(false) }
    var slideIndex by remember { mutableIntStateOf(viewModel.slideIndex) }
    androidx.compose.runtime.SideEffect {
        viewModel.landing = landing
        viewModel.slideIndex = slideIndex
    }
    val focusManager = LocalFocusManager.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(enabled) { if (enabled) viewModel.refreshIfStale() }

    // The hero is showing (or about to) and the highlight is in the rows, or nowhere yet (Home's own start-up
    // put it in the rows, the sidebar gave it back to them): the hero takes it.
    LaunchedEffect(active, rowsFocused, landing, downIntent) {
        if (!active || !landing || downIntent) return@LaunchedEffect
        repeat(3) {
            withFrameNanos { }
            if (HeroLanding.focusHero()) return@LaunchedEffect
        }
    }
    // The Home button: back to the hero.
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0 && active) {
            landing = true
            downIntent = false
            withFrameNanos { }
            HeroLanding.focusHero()
        }
    }

    // Registered before the rows so Home's own Back (row start, then top) still comes first.
    BackHandler(enabled = active && !landing && rowsFocused) { HeroLanding.focusHero() }

    val showLanding = active && landing
    val progress by animateFloatAsState(
        targetValue = if (showLanding) 0f else 1f,
        animationSpec = tween(SLIDE_MS),
        label = "heroLanding" // theme-check: ok: animation debug label, not shown
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // Keys before the hero has loaded are the person using the rows: don't take Home over later.
                if (event.type == KeyEventType.KeyDown && !active) landing = false
                false
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (active) (1f - progress) * (ROWS_AREA_FRACTION - PEEK_FRACTION) * size.height else 0f
                }
                .onFocusChanged {
                    rowsFocused = it.hasFocus
                    if (it.hasFocus && downIntent) landing = false
                }
        ) {
            content()
        }

        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .fillMaxHeight(1f - PEEK_FRACTION)
                    .graphicsLayer {
                        translationY = -progress * size.height
                        alpha = 1f - progress
                    }
                    .focusRequester(HeroLanding.requester)
                    .onFocusChanged {
                        heroFocused = it.hasFocus
                        if (it.hasFocus) {
                            landing = true
                            downIntent = false
                        }
                    }
                    .upToHomeTopBar() // Up reaches the launcher's top bar (HomeTopBarHeader.kt)
                    .onPreviewKeyEvent { event ->
                        val previous = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                        val next = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                        when {
                            event.type == KeyEventType.KeyUp && event.key.isSelectKey() -> {
                                slides.getOrNull(slideIndex)?.let { onOpen(it.itemId, it.apiType) }
                                true
                            }
                            event.type != KeyEventType.KeyDown -> false
                            event.key == previous && slideIndex > 0 -> { slideIndex -= 1; true }
                            event.key == next && slideIndex < slides.lastIndex -> { slideIndex += 1; true }
                            event.key == Key.DirectionDown -> {
                                downIntent = true
                                if (!focusManager.moveFocus(FocusDirection.Down)) downIntent = false
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable()
            ) {
                androidx.compose.runtime.DisposableEffect(Unit) {
                    HeroLanding.attached = true
                    onDispose { HeroLanding.attached = false }
                }
                HeroLandingSlides(
                    slides = slides,
                    index = slideIndex.coerceIn(0, slides.lastIndex),
                    onIndexChange = { slideIndex = it },
                    advancing = showLanding,
                    focused = heroFocused
                )
            }
        }
    }
}

private fun Key.isSelectKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter
