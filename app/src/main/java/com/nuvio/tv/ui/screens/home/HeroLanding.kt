package com.nuvio.tv.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.nuvio.tv.ui.screens.detail.upgradeTmdbImageUrl
import com.nuvio.tv.ui.theme.NuvioSpacing
import com.nuvio.tv.ui.util.tryRequestFocus

/** The share of the screen's bottom kept for the first row until it has been measured: about one landscape card row. */
private const val HERO_PEEK_FALLBACK = 0.31f

/** Under the first row, so its cards don't touch the screen's edge. */
private val PEEK_BOTTOM_MARGIN = NuvioSpacing.tokens.lg

/**
 * How much of the first row shows under the hero: all of it, whatever its card style and size. Measured by
 * ModernHomeRowsList, whose rows fill a fixed height at the bottom of the screen.
 */
internal class HeroPeek {
    private var rowPx by mutableIntStateOf(0)
    private var viewportPx by mutableIntStateOf(0)

    /** How far the page is scrolled past the hero: 0 = the hero, 1 = the rows (and always 1 without a hero). */
    var scrolled by mutableStateOf<() -> Float>({ 1f })

    fun measured(rowPx: Int, viewportPx: Int) {
        this.rowPx = rowPx
        this.viewportPx = viewportPx
    }

    /** The bottom of the screen the rows keep while the hero shows: its text stays clear of that. */
    fun heightPx(screenPx: Float, marginPx: Float): Float =
        if (rowPx == 0) screenPx * HERO_PEEK_FALLBACK else minOf(rowPx + marginPx, viewportPx.toFloat())

    /** How far the rows are pushed down while the hero shows; the hero moves the same distance. */
    fun shiftPx(screenPx: Float, marginPx: Float): Float =
        if (rowPx == 0) screenPx * HERO_PEEK_FALLBACK else viewportPx - heightPx(screenPx, marginPx)

    /** Where the rows are now, below their own place. */
    fun rowsOffsetPx(screenPx: Float, marginPx: Float): Float = (1f - scrolled()) * shiftPx(screenPx, marginPx)
}

/** Set on the Home page under the full-screen hero only (collections reuse its rows). */
internal val LocalHeroPeek = staticCompositionLocalOf<HeroPeek?> { null }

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
    fun focusHero(): Boolean = (attached && requester.tryRequestFocus()).also { if (it) LiveTvHomeDrawer.close() }
}

/**
 * Modern Home with a full-screen hero on top (Settings › Layout › Full Hero Carousel). Home lands on the hero; only the
 * first row shows at the bottom. Down slides the rows up over the hero, Up from the first row slides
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

    val peek = viewModel.peek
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

    // Read while drawing, so the page follows the animation without recomposing every frame.
    LaunchedEffect(active) { peek.scrolled = if (active) ({ progress }) else ({ 1f }) }
    val onScreen by remember { derivedStateOf { progress < 1f } }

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
                        // Scrolls with the rows, as one page: always solid, never fading in or out by itself.
                        translationY = -progress * peek.shiftPx(size.height, PEEK_BOTTOM_MARGIN.toPx())
                        alpha = if (progress < 1f) 1f else 0f // scrolled past: not drawn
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
                                slides.getOrNull(slideIndex)?.let {
                                    // The page that opens shows this while it loads; left alone it is the first row's picture.
                                    HeroBackdropState.update(upgradeTmdbImageUrl(it.backdropUrl))
                                    onOpen(it.itemId, it.apiType)
                                }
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
                    textBottomPx = { screenPx -> peek.heightPx(screenPx, PEEK_BOTTOM_MARGIN.toPx()) },
                    index = slideIndex.coerceIn(0, slides.lastIndex),
                    onAdvance = { slideIndex = (slideIndex + 1) % slides.size; pagedByHand = false },
                    pagedByHand = pagedByHand,
                    visible = showLanding || onScreen,
                    focused = heroFocused
                )
                // Blends the picture's bottom edge into the page as it scrolls up.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .fillMaxHeight(0.3f)
                        .graphicsLayer { alpha = (progress * 4f).coerceAtMost(1f) }
                        .background(Brush.verticalGradient(listOf(Color.Transparent, com.nuvio.tv.ui.theme.NuvioTheme.colors.Background)))
                )
            }
            // Covers the hero, all of it, as the rows' own hero comes in over it.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (progress < 1f) rowsHeroAlphaAt(progress) else 0f }
                    .background(com.nuvio.tv.ui.theme.NuvioTheme.colors.Background)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = peek.rowsOffsetPx(size.height, PEEK_BOTTOM_MARGIN.toPx()) }
                .onFocusChanged {
                    rowsFocused = it.hasFocus
                    if (it.hasFocus && downIntent) landing = false
                }
        ) {
            CompositionLocalProvider(LocalHeroPeek provides peek) { content() }
        }

    }
}

private fun Key.isSelectKey(): Boolean =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter

/**
 * How much of Modern Home's own hero picture shows with the page scrolled by [progress] ([HeroPeek.scrolled]): none
 * while the full hero does, and quickly in once the page has nearly scrolled past it.
 */
internal fun rowsHeroAlphaAt(progress: Float): Float = ((progress - 0.6f) / 0.4f).coerceIn(0f, 1f)

/** Fades Modern Home's own hero in and out over the full one, in place: only the rows scroll. */
internal fun Modifier.hiddenUnderHeroLanding(peek: HeroPeek?): Modifier = if (peek == null) this else graphicsLayer {
    alpha = rowsHeroAlphaAt(peek.scrolled())
    translationY = -peek.rowsOffsetPx(size.height, PEEK_BOTTOM_MARGIN.toPx())
    compositingStrategy = CompositingStrategy.ModulateAlpha // each part by itself: saves a full-screen buffer
}
