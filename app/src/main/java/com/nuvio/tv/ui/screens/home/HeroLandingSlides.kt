package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.screens.ambient.AmbientSlide
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How long a title shows; longer after the remote paged to it. */
private const val AUTO_ADVANCE_MS = 9_000L
private const val AFTER_PAGING_MS = 12_000L

/** The next picture is fetched once the current one's own loading and fade are out of the way. */
private const val PREFETCH_AFTER_MS = 1_500L

/** The old text is gone before the new one rises into its place. */
private const val TEXT_OUT_MS = 140
private const val TEXT_IN_MS = 420
private val TEXT_RISE = 12.dp

private val START_PADDING = 52.dp
private val LOGO_MAX_WIDTH = 440.dp
private val LOGO_MAX_HEIGHT = 86.dp

/**
 * The full-screen hero: the moving artwork (HeroLandingArt.kt) and, low on the left, the title's logo, one line about
 * it, and a Play pill with the catalog's name over the page dots beside it. The layout follows Vesper Home. Focus lives
 * on the Box around it (HeroLanding.kt), which also opens the title on OK.
 */
@Composable
internal fun HeroLandingSlides(
    slides: List<AmbientSlide>,
    /** How much of the screen's bottom (its height in px given) the row under the hero takes. */
    textBottomPx: Density.(Float) -> Float,
    index: Int,
    onAdvance: () -> Unit,
    pagedByHand: Boolean,
    visible: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val slide = slides[index]
    val performance by PerformanceMode.active.collectAsState()
    val light = performance || PerformanceMode.smallBox || MemoryBudget.isLowRamTier
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // Behind another page or another app nothing moves and nothing is fetched.
    val running = visible && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var pictureColor by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(index, slides, running) {
        if (!running || slides.size < 2) return@LaunchedEffect
        delay(PREFETCH_AFTER_MS)
        val next = slides[(index + 1) % slides.size]
        context.imageLoader.enqueue(heroPictureRequest(context, next, light))
        next.logoUrl?.let { context.imageLoader.enqueue(ImageRequest.Builder(context).data(it).build()) }
    }
    LaunchedEffect(index, slides.size, running, focused) {
        if (!running || !focused || slides.size < 2) return@LaunchedEffect
        delay(if (pagedByHand) AFTER_PAGING_MS else AUTO_ADVANCE_MS)
        onAdvance()
    }

    val accent by animateColorAsState(
        targetValue = pictureColor ?: NuvioTheme.colors.TextPrimary,
        animationSpec = tween(TEXT_IN_MS),
        label = "heroLandingAccent" // theme-check: ok: animation debug label, not shown
    )
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        HeroLandingArt(slide = slide, visible = running, light = light, moving = !performance, context = context, onAccent = { pictureColor = it })
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, -textBottomPx(constraints.maxHeight.toFloat()).roundToInt()) }
                .padding(start = START_PADDING, bottom = NuvioTheme.spacing.xxxl)
        ) {
            val rise = with(LocalDensity.current) { TEXT_RISE.roundToPx() }
            AnimatedContent(
                targetState = slide,
                contentKey = { it.id },
                contentAlignment = Alignment.BottomStart,
                transitionSpec = {
                    (fadeIn(tween(TEXT_IN_MS, delayMillis = TEXT_OUT_MS)) +
                        slideInVertically(tween(TEXT_IN_MS, delayMillis = TEXT_OUT_MS)) { rise }) togetherWith
                        fadeOut(tween(TEXT_OUT_MS)) using null
                },
                label = "heroLandingText" // theme-check: ok: animation debug label, not shown
            ) { HeroLandingText(it) }
            Spacer(Modifier.height(NuvioTheme.spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                HeroLandingPlayPill(focused)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HeroLandingCatalog(slide.catalogName, accent = { accent })
                    HeroLandingDots(count = slides.size, selected = index, accent = { accent })
                }
            }
        }
    }
}

/** The catalog the title is from, over the page dots. It changes with the rest of the text, only when it's another one. */
@Composable
private fun HeroLandingCatalog(name: String?, accent: () -> Color) {
    AnimatedContent(
        targetState = name,
        transitionSpec = { fadeIn(tween(TEXT_IN_MS, delayMillis = TEXT_OUT_MS)) togetherWith fadeOut(tween(TEXT_OUT_MS)) using null },
        label = "heroLandingCatalog" // theme-check: ok: animation debug label, not shown
    ) {
        if (it != null) Text(
            text = it.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.18.em).onArt(),
            color = accent(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = LOGO_MAX_WIDTH)
        )
    }
}

@Composable
private fun HeroLandingText(slide: AmbientSlide) {
    var logoFailed by remember(slide.logoUrl) { mutableStateOf(false) }
    val showLogo = !slide.logoUrl.isNullOrBlank() && !logoFailed
    val type = localizedContentType(slide.apiType)
    val meta = remember(slide, type) { heroMetaLine(type, slide) }

    Column(horizontalAlignment = Alignment.Start) {
        if (showLogo) {
            AsyncImage(
                model = slide.logoUrl,
                contentDescription = slide.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                onError = { logoFailed = true },
                // A fixed height: the lines around it don't move when the logo arrives.
                modifier = Modifier.height(LOGO_MAX_HEIGHT).widthIn(max = LOGO_MAX_WIDTH)
            )
        } else {
            Text(
                text = slide.title,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em).onArt(),
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = LOGO_MAX_WIDTH)
            )
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(NuvioTheme.spacing.sm))
            Text(
                text = meta,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal).onArt(),
                color = NuvioTheme.colors.TextPrimary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 560.dp)
            )
        }
    }
}

/** "Movie  •  1982  •  ★ 7.9  •  Sci-Fi  •  Drama", spaced as the standby screen's genres, leaving out what isn't known. */
internal fun heroMetaLine(type: String, slide: AmbientSlide): String = (listOfNotNull(
    type.takeIf { it.isNotBlank() },
    slide.year,
    slide.rating?.let { "★ $it" }
) + slide.genres.take(2).filter { it.isNotBlank() }).joinToString("  •  ")

/** A soft shadow, so text stays readable where the art behind it is bright. */
@Composable
private fun TextStyle.onArt(): TextStyle =
    copy(shadow = Shadow(NuvioTheme.colors.Background.copy(alpha = 0.6f), offset = Offset(0f, 2f), blurRadius = 8f))

/** Looks like a button; the hero itself takes the focus and the OK press, so this only shows it: solid and ringed with the focus, glass without. */
@Composable
private fun HeroLandingPlayPill(focused: Boolean) {
    val fill by animateColorAsState(
        NuvioTheme.colors.TextPrimary.copy(alpha = if (focused) 1f else 0.16f),
        label = "heroLandingPlay" // theme-check: ok: animation debug label, not shown
    )
    val content = if (focused) NuvioTheme.colors.Background else NuvioTheme.colors.TextPrimary
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(fill)
            .border(if (focused) NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), CircleShape)
            .padding(start = 14.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Image(
            painter = rememberRawSvgPainter(rawIconRes = R.raw.ic_player_play),
            contentDescription = null,
            colorFilter = ColorFilter.tint(content),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = stringResource(R.string.hero_play),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = content
        )
    }
}

/** The page dots; the current one is wider and in the picture's colour. */
@Composable
private fun HeroLandingDots(count: Int, selected: Int, accent: () -> Color) {
    if (count < 2) return
    val description = stringResource(R.string.hero_landing_page_indicator, selected + 1, count)
    Row(
        modifier = Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { dot ->
            val width by animateDpAsState(
                if (dot == selected) 16.dp else 5.dp,
                label = "heroLandingDot" // theme-check: ok: animation debug label, not shown
            )
            Box(
                Modifier
                    .width(width)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(if (dot == selected) accent() else NuvioTheme.colors.TextPrimary.copy(alpha = 0.45f))
            )
        }
    }
}
