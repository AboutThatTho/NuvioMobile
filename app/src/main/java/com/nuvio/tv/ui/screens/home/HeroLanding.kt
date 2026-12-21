package com.nuvio.tv.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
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
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.livetv.home.LiveTvHomeDrawer
import com.nuvio.tv.ui.util.tryRequestFocus

/** How much of the screen's bottom the rows keep while the hero covers the page: its text stays clear of that. */
internal const val HERO_PEEK_FRACTION = 0.24f

/** How far (of the screen height) the rows are pushed down while the hero shows; the hero moves the same distance. */
private const val ROWS_SHIFT_FRACTION = 0.31f
private const val SLIDE_MS = 450

/**
 * Focus hand-off between the landing hero and the rows under it. Up from the first row (or from the Live TV
 * row above it) comes back here: see ModernHomeContent's key handler and LiveTvHomeRow.
 */
object HeroLanding {
    internal val requester = FocusRequester()

    @Volatile
    internal var attached = false

    /** True while the hero is on screen: Modern skips its own background and hero picture so the hero shows behind the rows. */
    internal var covering by androidx.compose.runtime.mutableStateOf(false)

    /** Moves the highlight onto the hero. True when it took it. */
    fun focusHero(): Boolean = (attached && requester.tryRequestFocus()).also { if (it) LiveTvHomeDrawer.close() }
}

/**
 * Modern Home with a full-screen hero on top (Settings › Layout › Full Hero Carousel). Home lands on the hero; only the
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
    // The last page change was the remote's: the carousel then waits longer before it moves on by itself.
    var pagedByHand by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // The rows' own way in, straight to the row Home was left on (never the Live TV row above it).
    val rowsRequester = LocalContentFocusRequester.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val nextKey = if (rtl) Key.DirectionLeft else Key.DirectionRight
    val menuKey = if (rtl) Key.DirectionRight else Key.DirectionLeft
    val openSideMenu = LocalOpenSidebar.current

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

    // Follows the animation without recomposing this every frame.
    LaunchedEffect(active) {
        androidx.compose.runtime.snapshotFlow { active && progress < 1f }.collect { HeroLanding.covering = it }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HeroLanding.covering = false } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (active) Modifier.background(com.nuvio.tv.ui.theme.NuvioTheme.colors.Background) else Modifier)
            .onPreviewKeyEvent { event ->
                // Keys before the hero has loaded are the person using the rows: don't take Home over later.
                if (event.type == KeyEventType.KeyDown && !active) landing = false
                false
            }
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxSize()
                    .graphicsLayer {
                        // Moves with the rows, as one page. Fading each part by itself saves a full-screen buffer.
                        translationY = -progress * size.height * ROWS_SHIFT_FRACTION
                        alpha = 1f - progress
                        compositingStrategy = CompositingStrategy.ModulateAlpha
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
                        when {
                            event.type == KeyEventType.KeyUp && event.key.isSelectKey() -> {
                                slides.getOrNull(slideIndex)?.let { onOpen(it.itemId, it.apiType) }
                                true
                            }
                            event.type != KeyEventType.KeyDown -> false
                            // One way only: on, and round again. The other way opens the side menu from every title, asked for
                            // outright: a focus search could land on a card of a row scrolled sideways underneath.
                            event.key == nextKey -> { slideIndex = (slideIndex + 1) % slides.size; pagedByHand = true; true }
                            event.key == menuKey -> { openSideMenu(); true }
                            event.key == Key.DirectionDown -> {
                                downIntent = true
                                if (!rowsRequester.tryRequestFocus() && !focusManager.moveFocus(FocusDirection.Down)) downIntent = false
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
                    onAdvance = { slideIndex = (slideIndex + 1) % slides.size; pagedByHand = false },
                    pagedByHand = pagedByHand,
                    visible = showLanding,
                    focused = heroFocused
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (active) (1f - progress) * ROWS_SHIFT_FRACTION * size.height else 0f
                }
                .onFocusChanged {
                    rowsFocused = it.hasFocus
                    if (it.hasFocus && downIntent) landing = false
                }
        ) {
            content()
        }

    }
}

private fun Key.isSelectKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter

/** Skips a Modern Home layer while the full hero shows behind the rows (HeroLanding.covering). */
internal fun Modifier.hiddenUnderHeroLanding(): Modifier = drawWithContent { if (!HeroLanding.covering) drawContent() }
