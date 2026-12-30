@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.discover.discoverRatingLabelRes
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.ui.screens.home.rememberHeroAccent
import com.nuvio.tv.ui.screens.home.heroRateMotion
import com.nuvio.tv.ui.screens.home.HeroArtLabel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.discover.DiscoverRateChip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverPickDetail
import com.nuvio.tv.core.discover.DiscoverWhy
import com.nuvio.tv.core.discover.discoverWhy
import com.nuvio.tv.domain.model.DiscoverMixes
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import com.nuvio.tv.ui.discover.DiscoverRatingIcon
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import java.util.Locale
import kotlinx.coroutines.launch

private const val BULLET = " • "
internal val LOGO_TALL = 80.dp
internal val LOGO_SMALL = 56.dp

/** The title the page is about: its logo, the facts, why it was picked, and what can be done with it. */
@Composable
internal fun DiscoverHeroBlock(
    shown: DiscoverShownPick,
    logo: String?,
    compact: Boolean,
    ratingsOn: Boolean,
    rating: DiscoverRating?,
    focus: (String) -> Modifier,
    controller: PosterOptionsController,
    onOpen: () -> Unit,
    onRate: (DiscoverRating?) -> Unit,
    kind: String? = null
) {
    val pick = shown.pick
    val preview = remember(pick.key) { pick.toPreview() }
    val scope = rememberCoroutineScope()
    var inLibrary by remember(pick.key) { mutableStateOf(false) }
    var choosingChannel by remember(pick.key) { mutableStateOf(false) }
    LaunchedEffect(pick.key) { inLibrary = controller.isInLibrary(preview) }
    // A phone held sideways has the least height: its lines stand closer, or the buttons' names touch the tabs under them.
    val low = com.nuvio.tv.mobile.rememberSidewaysPhone()
    DiscoverHeroFit(if (low) NuvioTheme.spacing.xs else NuvioTheme.spacing.sm) {
        val art = pick.backdrop ?: pick.poster
        kind?.let { DiscoverArtLabel(it, art, Modifier.layoutId(HERO_KIND).fillMaxWidth(com.nuvio.tv.mobile.discoverWidth(.5f))) }
        DiscoverHeroLogo(logo, pick.name, if (compact) LOGO_SMALL else LOGO_TALL)
        Text(discoverMetaLine(shown), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
        val reasonPlace = Modifier.layoutId(HERO_REASON).fillMaxWidth(com.nuvio.tv.mobile.discoverWidth(.44f))
        val said = shown.reason?.takeIf { it.isNotBlank() }
        // A whole sentence stays one; Discover's own few words are a label, as the home carousel names its catalog.
        if (said != null) Text(
            text = said,
            style = MaterialTheme.typography.titleSmall,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = reasonPlace
        ) else DiscoverArtLabel(discoverWhyLabel(shown), art, reasonPlace)
        pick.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            Text(
                text = overview,
                style = discoverReadingStyle().copy(textDirection = overview.contentTextDirection()),
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.layoutId(HERO_OVERVIEW).fillMaxWidth(com.nuvio.tv.mobile.discoverWidth(.44f))
            )
        }
        DiscoverHeroActions {
            DiscoverCircle(stringResource(R.string.hero_play), onOpen, focus(DISCOVER_FOCUS_PLAY)) { DiscoverCircleIcon(Icons.Default.PlayArrow) }
            DiscoverCircle(
                label = stringResource(if (inLibrary) R.string.cd_in_library else R.string.nav_library),
                onClick = { scope.launch { inLibrary = controller.toggleLibraryOf(preview) } },
                modifier = focus("hero_library")
            ) { DiscoverCircleIcon(if (inLibrary) Icons.Default.Check else Icons.Default.Add) }
            if (ratingsOn) key(pick.key) {
                if (com.nuvio.tv.mobile.rememberIsCompact()) DiscoverHeroRateMenu(rating, onRate, focus("hero_rate"))
                else DiscoverHeroRate(rating, onRate, focus("hero_rate"))
            }
            // A channel plays episodes, so a film has nothing to add to one.
            if (DiscoverMixes.available && DiscoverMixes.canHold(preview.apiType)) {
                MenuButton({ choosingChannel = true }) { place, open ->
                    DiscoverCircle(stringResource(R.string.discover_mixes_add), open, focus("hero_channel"), place = place) { DiscoverCircleIcon(Icons.Default.Shuffle) }
                }
                if (choosingChannel) DiscoverAddToMixDialog(preview, onDismiss = { choosingChannel = false }, onDone = { choosingChannel = false })
            }
        }
    }
}

/** Rate on a phone or an upright tablet, where its three choices don't fit in the row of buttons: they drop down from it. */
@Composable
private fun DiscoverHeroRateMenu(rating: DiscoverRating?, onRate: (DiscoverRating?) -> Unit, button: Modifier) {
    var open by remember { mutableStateOf(false) }
    MenuButton({ open = true }) { place, press ->
        DiscoverCircle(stringResource(R.string.discover_rate), press, button, place = place) { DiscoverRatingIcon(rating, ICON) }
    }
    if (open) NuvioMenuDialog(title = stringResource(R.string.discover_rate), onDismiss = { open = false }) {
        DiscoverRating.entries.forEach { choice ->
            NuvioMenuRow(
                stringResource(discoverRatingLabelRes(choice)),
                onClick = {
                    onRate(choice.takeIf { it != rating })
                    open = false
                },
                value = "✓".takeIf { choice == rating },
                // As wide as Love's two thumbs, so the names line up.
                leading = { Box(Modifier.width(ICON * 1.32f)) { DiscoverRatingIcon(choice, ICON) } }
            )
        }
    }
}

/** Rate, which opens out into its three choices as it does on the home carousel. Leaving them or Back closes it again. */
@Composable
private fun DiscoverHeroRate(rating: DiscoverRating?, onRate: (DiscoverRating?) -> Unit, button: Modifier) {
    var open by remember { mutableStateOf(false) }
    val circle = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    fun close() {
        open = false
        scope.launch { circle.requestFocusAfterFrames() }
    }
    AnimatedContent(
        targetState = open,
        transitionSpec = { heroRateMotion(clip = false) },
        contentAlignment = Alignment.TopStart,
        label = "discoverRate" // theme-check: ok: animation debug label, not shown
    ) { choices ->
        if (choices) {
            BackHandler(enabled = open) { close() }
            LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
            // Moving between the choices drops the focus for a moment, so it only counts as left once that has settled.
            var inside by remember { mutableStateOf(false) }
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(inside) {
                if (inside) entered = true
                else if (entered) open = false
            }
            Row(
                modifier = Modifier.height(CIRCLE).onFocusChanged { inside = it.hasFocus },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                DiscoverRating.entries.forEach { choice ->
                    DiscoverRateChip(
                        rating = choice,
                        selected = choice == rating,
                        onClick = {
                            onRate(if (choice == rating) null else choice)
                            close()
                        },
                        focusRequester = first.takeIf { choice == (rating ?: DiscoverRating.LIKE) }
                    )
                }
            }
        } else DiscoverCircle(stringResource(R.string.discover_rate), { open = true }, button.focusRequester(circle)) { DiscoverRatingIcon(rating, ICON) }
    }
}

/** The row of round buttons under a hero. Up from the first strip of tiles always comes to its first one. */
@Composable
internal fun DiscoverHeroActions(buttons: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.padding(top = if (com.nuvio.tv.mobile.rememberSidewaysPhone()) NuvioTheme.spacing.none else NuvioTheme.spacing.xs).discoverRowBounds(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl),
        content = buttons
    )
}

@Composable
internal fun DiscoverCircleIcon(icon: ImageVector) = Icon(icon, null, Modifier.size(ICON))

/** A few words over or under a name, as the home carousel labels its catalog: spaced capitals in the colour of [picture]. */
@Composable
internal fun DiscoverArtLabel(text: String, picture: String?, modifier: Modifier = Modifier) {
    val accent by rememberHeroAccent(picture?.let { sizedHomeArtworkUrl(it, DISCOVER_BACKDROP_WIDTH) })
    HeroArtLabel(text, { accent }, modifier)
}

internal const val DISCOVER_FOCUS_PLAY = "hero_play"
internal const val HERO_KIND = "hero_kind"
internal const val HERO_REASON = "hero_reason"
internal const val HERO_OVERVIEW = "hero_overview"
internal const val HERO_LOGO = "hero_logo"
/** The smallest a short page makes the title's logo. */
internal val LOGO_LEAST = 28.dp
private val ICON = 20.dp

/** The hero's lines top to bottom. When they are taller than the room above the rows, the overview, the reason and then the list label step aside, and then the logo gets smaller. */
@Composable
internal fun DiscoverHeroFit(spacing: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val gap = spacing.roundToPx()
        // The logo is measured last: on a short page it takes what the other lines leave, down to [LOGO_LEAST].
        val logo = measurables.firstOrNull { it.layoutId == HERO_LOGO }
        val logoFull = logo?.maxIntrinsicHeight(loose.maxWidth) ?: 0
        var rows = measurables.map { it.layoutId to if (it === logo) null else it.measure(loose) }
        fun others() = rows.sumOf { it.second?.height ?: 0 } + gap * (rows.size - 1).coerceAtLeast(0)
        fun height() = others() + logoFull
        for (drop in listOf(HERO_OVERVIEW, HERO_REASON, HERO_KIND)) {
            if (!constraints.hasBoundedHeight || height() <= constraints.maxHeight) break
            rows = rows.filterNot { it.first == drop }
        }
        val logoRoom = if (constraints.hasBoundedHeight) (constraints.maxHeight - others()).coerceIn(minOf(LOGO_LEAST.roundToPx(), logoFull), logoFull) else logoFull
        val placed = rows.mapNotNull { (_, row) -> row ?: logo?.measure(loose.copy(maxHeight = logoRoom)) }
        val height = placed.sumOf { it.height } + gap * (placed.size - 1).coerceAtLeast(0)
        val width = (placed.maxOfOrNull { it.width } ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = 0
            placed.forEach { row ->
                row.placeRelative(0, y)
                y += row.height + gap
            }
        }
    }
}

/** The title's logo, or its name in the theme's headline when it has none. */
@Composable
internal fun DiscoverHeroLogo(logo: String?, name: String, height: Dp) {
    var failed by remember(logo) { mutableStateOf(false) }
    Box(Modifier.layoutId(HERO_LOGO).fillMaxWidth(com.nuvio.tv.mobile.discoverWidth(.5f)).height(height), contentAlignment = Alignment.CenterStart) {
        if (!logo.isNullOrBlank() && !failed) {
            AsyncImage(
                model = logo,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { failed = true },
                modifier = Modifier.fillMaxHeight()
            )
        } else {
            val low = com.nuvio.tv.mobile.rememberSidewaysPhone()
            Text(name, style = if (low) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary, maxLines = if (low) 1 else 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun discoverMetaLine(shown: DiscoverShownPick): String {
    val pick = shown.pick
    val detail: DiscoverPickDetail? = shown.detail
    val parts = buildList {
        pick.released?.take(4)?.let(::add)
        detail?.seasons?.let { seasons ->
            add(
                pluralStringResource(
                    if (detail.ended) R.plurals.discover_meta_seasons_finished else R.plurals.discover_meta_seasons,
                    seasons,
                    seasons
                )
            )
        }
        detail?.minutes?.takeIf { it > 0 }?.let { minutes ->
            add(
                if (minutes < 60) stringResource(R.string.discover_meta_minutes, minutes)
                else stringResource(R.string.discover_meta_hours, minutes / 60, minutes % 60)
            )
        }
        detail?.rating?.let(::add)
        pick.rating?.takeIf { it > 0f }?.let { add(String.format(Locale.getDefault(), "%.1f", it)) }
    }
    return parts.joinToString(BULLET)
}

@Composable
private fun discoverWhyLabel(shown: DiscoverShownPick): String = when (val why = discoverWhy(shown.pick, shown.detail, shown.suitsEveryone)) {
    DiscoverWhy.SuitsEveryone -> stringResource(R.string.discover_why_everyone)
    is DiscoverWhy.Close -> stringResource(R.string.discover_why_close, why.name)
    DiscoverWhy.Finished -> stringResource(R.string.discover_why_finished)
    DiscoverWhy.Gem -> stringResource(R.string.discover_why_gem)
    DiscoverWhy.WellRated -> stringResource(R.string.discover_why_well_rated)
    DiscoverWhy.New -> stringResource(R.string.discover_why_new)
}.removeSuffix(".")
