@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.nuvio.tv.ui.screens.discover

import androidx.compose.foundation.layout.heightIn
import com.nuvio.tv.ui.components.NuvioMenuRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.nuvio.tv.ui.components.skinControlRing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.core.discover.DISCOVER_TASTE_MIN_TITLES
import com.nuvio.tv.core.discover.DiscoverSlices
import com.nuvio.tv.core.discover.DiscoverTasteBar
import com.nuvio.tv.core.discover.DiscoverTastePerson
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.discover.DiscoverRateChip
import com.nuvio.tv.ui.discover.DiscoverRatingIcon
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.mobile.mobileScrollX
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Locale

private val PHONE_CHART_WIDTH = 290.dp
private val NAMES_WIDEST = 160.dp
private val CHART_GAP = 40.dp
private val CHART_BODY = 112.dp
private val CHART_LINE = 26.dp
private val LEARN_BUTTON = 150.dp
private const val SOFTER_BAR = .55f
private const val DECADE_SLOTS = 6
private val FACE_NAME_ROOM = 52.dp
private val FACE_SMALLEST = 72.dp
private const val BACKDROP_WIDTH = 500
private const val POSTER_IMAGE_WIDTH = 342

private fun genreRes(key: String): Int? = DiscoverSlices.byId("genre_$key")?.titleRes?.takeIf { it != 0 }

@Composable
private fun genreName(key: String): String? = genreRes(key)?.let { stringResource(it) }

@Composable
private fun countryName(code: String): String = remember(code) { Locale("", code).displayCountry }

@Composable
private fun decadeName(key: String): String = stringResource(R.string.discover_slice_decade, key)

private const val TASTE_LINES = 3

internal const val DISCOVER_ROW_TITLES = "titles"
internal const val DISCOVER_ROW_DIRECTORS = "directors"
internal const val DISCOVER_ROW_ACTORS = "actors"
private const val DISCOVER_ROW_LEARN = "learn"

/** The upper part of the Your taste tab: the headline and three charts, straight on the picture. */
@Composable
internal fun DiscoverTasteHero(
    state: DiscoverTasteState,
    focus: (String) -> Modifier,
    chosenGenre: String?,
    onGenre: (String?) -> Unit,
    onOpenSlice: (String) -> Unit,
    onLeaveOut: (Int) -> Unit
) {
    val summary = state.summary
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        when {
            state.working -> Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                Text(stringResource(R.string.discover_taste_working, state.done, state.total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary)
                Text(stringResource(R.string.discover_taste_working_sub), style = discoverReadingStyle(), color = NuvioTheme.colors.TextSecondary)
                DiscoverTrack(state.done.toFloat() / state.total.coerceAtLeast(1), Modifier.fillMaxWidth(.4f))
            }
            state.titlesUsed < DISCOVER_TASTE_MIN_TITLES -> Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                Text(stringResource(R.string.discover_taste_new), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary)
                Text(stringResource(R.string.discover_taste_new_sub), style = discoverReadingStyle(), color = NuvioTheme.colors.TextSecondary)
            }
        }
        if (summary.isEmpty) return@Column
        DiscoverTasteHead(state)
        // A TV shares its width between the three; a phone scrolls sideways through them.
        val phone = com.nuvio.tv.mobile.rememberIsPhoneDevice()
        Row(
            modifier = Modifier.fillMaxWidth().mobileRowScroll().offset(x = -NuvioTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(CHART_GAP)
        ) {
            val chart = if (phone) Modifier.width(PHONE_CHART_WIDTH) else Modifier.weight(1f)
            val genres = summary.genres.mapNotNull { bar -> genreName(bar.key)?.let { bar to it } }.take(TASTE_LINES)
            DiscoverChart(stringResource(R.string.discover_taste_genres), chart) {
                val names = nameColumn(genres.map { it.second })
                DiscoverChartLines(genres.size) {
                    genres.forEachIndexed { index, (bar, name) ->
                        Box {
                            DiscoverGenreRow(name, names, bar.share, index == 0, onClick = { onGenre(bar.key) }, modifier = focus("taste_genre_${bar.key}"))
                            if (chosenGenre == bar.key) DiscoverGenreDropDown(name, onDismiss = { onGenre(null) }, onShow = { onOpenSlice("genre_${bar.key}") }, onLeaveOut = { bar.key.toIntOrNull()?.let(onLeaveOut) })
                        }
                    }
                }
            }
            DiscoverChart(stringResource(R.string.discover_taste_decades), chart) {
                DiscoverDecades(summary.decades)
            }
            val countries = summary.countries.take(TASTE_LINES)
            DiscoverChart(stringResource(R.string.discover_taste_from), chart) {
                val names = nameColumn(countries.map { countryName(it.key) })
                DiscoverChartLines(countries.size) {
                    countries.forEachIndexed { index, bar ->
                        DiscoverBarLine(countryName(bar.key), names, bar.share, index == 0, Modifier.padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs))
                    }
                }
            }
        }
    }
}

/** What pressing a genre offers, below it. */
@Composable
private fun DiscoverGenreDropDown(name: String, onDismiss: () -> Unit, onShow: () -> Unit, onLeaveOut: () -> Unit) {
    val first = remember { FocusRequester() }
    DiscoverDropDown(onDismiss) {
        NuvioMenuRow(stringResource(R.string.discover_genre_show, name), onClick = { onDismiss(); onShow() }, modifier = Modifier.focusRequester(first))
        NuvioMenuRow(stringResource(R.string.discover_genre_leave_out, name), onClick = { onDismiss(); onLeaveOut() })
    }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
}

/** Room for the longest of a chart's names, so every name is whole and the bars start close beside them, in line. */
@Composable
private fun nameColumn(names: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val density = LocalDensity.current
    return remember(names, style, density) {
        with(density) { (names.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0).toDp() + 1.dp }.coerceAtMost(NAMES_WIDEST)
    }
}

/** Same title line and same body height for every chart, however much each one has to show. */
@Composable
private fun DiscoverChart(title: String, modifier: Modifier, body: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xs))
        Box(Modifier.fillMaxWidth().height(CHART_BODY)) { body() }
    }
}

/** First line at the top of the chart, last line at the bottom, with empty slots kept when there are fewer. */
@Composable
private fun DiscoverChartLines(filled: Int, lines: @Composable () -> Unit) {
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) FocusDirection.Left else FocusDirection.Right
    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { onExit = { if (requestedFocusDirection == towardsEnd) cancelFocusChange() } }
            .focusGroup(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        lines()
        repeat((TASTE_LINES - filled).coerceAtLeast(0)) { Spacer(Modifier.height(CHART_LINE)) }
    }
}

/** The lower part of the Your taste tab: what shapes the picks, as titles, directors or actors. */
@Composable
internal fun DiscoverTasteBottom(
    state: DiscoverTasteState,
    viewModel: DiscoverTasteViewModel,
    height: Dp,
    slot: Dp,
    focus: (String) -> Modifier,
    onOpenTitle: (String, String) -> Unit,
    onOpenPerson: (Int, String, Boolean) -> Unit,
    onThumbs: () -> Unit,
    onStartFresh: () -> Unit
) {
    val settings = state.profile.settings
    val showNudge = settings.ratingsEnabled && state.nudge != null
    val rowShown by viewModel.rowShown.collectAsState()
    val row = (rowShown?.takeIf { it.profileId == state.profile.profileId }?.row ?: state.profile.settings.tasteRow).let { chosen ->
        when {
            chosen == DISCOVER_ROW_LEARN && !showNudge -> DISCOVER_ROW_TITLES
            chosen == DISCOVER_ROW_TITLES && state.shaping.isEmpty() -> DISCOVER_ROW_DIRECTORS
            else -> chosen
        }
    }
    val showOnRest: (String) -> Unit = { wanted -> if (row != wanted) viewModel.showRow(wanted) }
    Column(Modifier.padding(top = NuvioTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        // On a line of its own: beside the words it left no room for Start Fresh at the end.
        Text(stringResource(R.string.discover_taste_shaping_short), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.Secondary, maxLines = 1, modifier = Modifier.padding(horizontal = DiscoverFocusRoom))
        Row(Modifier.fillMaxWidth().mobileScrollX().padding(horizontal = DiscoverFocusRoom), verticalAlignment = Alignment.CenterVertically) {
            DiscoverWord(stringResource(R.string.discover_taste_titles), { showOnRest(DISCOVER_ROW_TITLES) }, focus("taste_row_titles"), on = row == DISCOVER_ROW_TITLES, onFocused = { showOnRest(DISCOVER_ROW_TITLES) })
            DiscoverWord(stringResource(R.string.discover_taste_directors), { showOnRest(DISCOVER_ROW_DIRECTORS) }, focus("taste_row_directors"), on = row == DISCOVER_ROW_DIRECTORS, onFocused = { showOnRest(DISCOVER_ROW_DIRECTORS) })
            DiscoverWord(stringResource(R.string.discover_taste_actors), { showOnRest(DISCOVER_ROW_ACTORS) }, focus("taste_row_actors"), on = row == DISCOVER_ROW_ACTORS, onFocused = { showOnRest(DISCOVER_ROW_ACTORS) })
            if (showNudge) {
                DiscoverWord(stringResource(R.string.discover_taste_learn), { showOnRest(DISCOVER_ROW_LEARN) }, focus("taste_row_learn"), on = row == DISCOVER_ROW_LEARN, onFocused = { showOnRest(DISCOVER_ROW_LEARN) })
            }
            Spacer(Modifier.weight(1f))
            if (settings.ratingsEnabled && state.thumbs > 0) {
                DiscoverWord(stringResource(R.string.discover_taste_thumbs, state.thumbs), onThumbs, focus("taste_thumbs"))
            }
            if (state.thumbs > 0) {
                DiscoverWord(stringResource(R.string.discover_taste_start_fresh), onStartFresh, focus("taste_fresh"))
            }
        }
        val faces = (height - FACE_NAME_ROOM).coerceAtLeast(FACE_SMALLEST)
        // One height for all four, so the words above stay where they are as the row under them changes.
        Box(Modifier.heightIn(min = height + NuvioTheme.spacing.sm)) {
            when (row) {
                DISCOVER_ROW_DIRECTORS -> DiscoverFaceRow(state.summary.directors, faces, slot, focus, onOpenPerson)
                DISCOVER_ROW_ACTORS -> DiscoverFaceRow(state.summary.actors, faces, slot, focus, onOpenPerson)
                DISCOVER_ROW_LEARN -> state.nudge?.let { pick ->
                    Box(Modifier.padding(horizontal = DiscoverFocusRoom).padding(top = NuvioTheme.spacing.xs)) {
                        DiscoverLearn(pick, height, onRate = { viewModel.rate(pick, it) }, onSkip = { viewModel.skip(pick) }, focus = null)
                    }
                }
                else -> LazyRow(
                    modifier = Modifier.discoverRowBounds(),
                    contentPadding = PaddingValues(horizontal = DiscoverFocusRoom, vertical = NuvioTheme.spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
                ) {
                    items(state.shaping, key = { it.id }) { title ->
                        DiscoverPosterTile(title, slot, onClick = { onOpenTitle(title.id, title.type) }, modifier = focus("taste_title_${title.id}"))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverPosterTile(title: DiscoverShapingTitle, width: Dp, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Card(
        onClick = onClick,
        modifier = modifier
            .size(width = width, height = width * 1.5f),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(containerColor = NuvioTheme.colors.BackgroundCard, focusedContainerColor = NuvioTheme.colors.BackgroundCard),
        border = CardDefaults.border(
            focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
        )
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = title.poster?.let { sizedHomeArtworkUrl(it, POSTER_IMAGE_WIDTH) },
                contentDescription = title.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            title.rating?.let { thumb ->
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(NuvioTheme.spacing.xs)
                        .background(NuvioTheme.colors.Background.copy(alpha = .72f), RoundedCornerShape(NuvioTheme.radii.full))
                        .padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs)
                ) { DiscoverRatingIcon(thumb, 14.dp) }
            }
        }
    }
}

@Composable
private fun DiscoverFaceRow(people: List<DiscoverTastePerson>, size: Dp, slot: Dp, focus: (String) -> Modifier, onOpen: (Int, String, Boolean) -> Unit) {
    LazyRow(
        modifier = Modifier.discoverRowBounds(),
        contentPadding = PaddingValues(horizontal = DiscoverFocusRoom, vertical = NuvioTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        items(people, key = { it.id }) { person ->
            DiscoverFace(person, size, slot, onClick = { onOpen(person.id, person.name, person.crew) }, modifier = focus("taste_person_${person.id}"))
        }
    }
}

/** The question before starting over. */
@Composable
internal fun DiscoverTasteDialogs(
    viewModel: DiscoverTasteViewModel,
    thumbs: Int,
    confirmFresh: Boolean,
    onCloseFresh: () -> Unit,
    onFresh: () -> Unit
) {
    if (confirmFresh) {
        val cancel = remember { FocusRequester() }
        NuvioDialog(
            onDismiss = onCloseFresh,
            title = stringResource(R.string.discover_fresh_title),
            subtitle = pluralStringResource(R.plurals.discover_fresh_body, thumbs, thumbs)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                DiscoverChip(stringResource(R.string.discover_cancel), onClick = onCloseFresh, modifier = Modifier.weight(1f).focusRequester(cancel))
                DiscoverChip(
                    stringResource(R.string.discover_taste_start_fresh),
                    onClick = {
                        onCloseFresh()
                        viewModel.startFresh()
                        onFresh()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        LaunchedEffect(Unit) { cancel.requestFocusAfterFrames() }
    }
}

@Composable
private fun DiscoverTasteHead(state: DiscoverTasteState) {
    val summary = state.summary
    val genres = summary.genres.mapNotNull { genreName(it.key) }.take(2)
    val decades = summary.topDecades.map { decadeName(it) }
    val headline = buildString {
        if (genres.size >= 2) append(stringResource(R.string.discover_taste_headline_two, genres[0], genres[1]))
        else if (genres.size == 1) append(stringResource(R.string.discover_taste_headline_one, genres[0]))
        if (genres.isNotEmpty()) {
            if (decades.size >= 2) append(stringResource(R.string.discover_taste_headline_decades, decades[0], decades[1]))
            else if (decades.size == 1) append(stringResource(R.string.discover_taste_headline_decade, decades[0]))
        }
    }
    val latelyGenre = summary.latelyGenre?.let { genreName(it.toString()) }
    val latelyCountry = summary.latelyCountry?.let { countryName(it) }
    val lately = when {
        latelyGenre != null && latelyCountry != null -> stringResource(R.string.discover_taste_lately_both, latelyGenre, latelyCountry)
        latelyGenre != null -> stringResource(R.string.discover_taste_lately_genre, latelyGenre)
        latelyCountry != null -> stringResource(R.string.discover_taste_lately_country, latelyCountry)
        else -> null
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (headline.isNotBlank()) {
            Text(headline, style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (lately != null) {
            Text(lately, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.mobileScrollX(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)) {
            DiscoverStat(state.watchedCount, stringResource(R.string.discover_taste_stat_watched))
            DiscoverStat(state.loved, stringResource(R.string.discover_taste_stat_loved))
            DiscoverStat(state.liked, stringResource(R.string.discover_taste_stat_liked))
            DiscoverStat(state.notForMe, stringResource(R.string.discover_taste_stat_no))
        }
    }
}

@Composable
private fun DiscoverStat(value: Int, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.alignByBaseline())
        Text(label, style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextSecondary, modifier = Modifier.alignByBaseline())
    }
}

@Composable
private fun DiscoverGenreRow(name: String, names: Dp, share: Float, strongest: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(NuvioTheme.radii.sm)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth(),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = NuvioTheme.colors.Secondary.copy(alpha = .2f)),
        border = CardDefaults.border(
            focusedBorder = Border(skinControlRing(NuvioTheme.spacing.xxs), shape = shape)
        )
    ) {
        DiscoverBarLine(name, names, share, strongest, Modifier.padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xxs))
    }
}

@Composable
private fun DiscoverBarLine(name: String, names: Dp, share: Float, strongest: Boolean, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Text(name, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(names))
        DiscoverTrack(share, Modifier.weight(1f), strongest)
    }
}

/** Six places, newest on the right, so the bars keep their width however many decades there are. */
@Composable
private fun DiscoverDecades(decades: List<DiscoverTasteBar>) {
    val shown = decades.takeLast(DECADE_SLOTS)
    val peak = shown.maxOfOrNull { it.share } ?: 1f
    val gap = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    Column(Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.xs)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = gap, verticalAlignment = Alignment.Bottom) {
            repeat(DECADE_SLOTS - shown.size) { Spacer(Modifier.weight(1f)) }
            shown.forEach { bar ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight((bar.share / peak.coerceAtLeast(.01f)).coerceIn(.04f, 1f))
                        .alpha(if (bar.share == peak) 1f else SOFTER_BAR)
                        .background(NuvioTheme.colors.Secondary, RoundedCornerShape(topStart = NuvioTheme.radii.xs, topEnd = NuvioTheme.radii.xs))
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(NuvioTheme.spacing.hairline).background(NuvioTheme.colors.TextPrimary.copy(alpha = .22f)))
        Row(Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.xxs), horizontalArrangement = gap) {
            repeat(DECADE_SLOTS - shown.size) { Spacer(Modifier.weight(1f)) }
            shown.forEach { bar ->
                Text(decadeName(bar.key), style = MaterialTheme.typography.labelSmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Clip, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DiscoverFace(person: DiscoverTastePerson, size: Dp, slot: Dp, onClick: () -> Unit, modifier: Modifier) {
    val facePlaceholder = "#%06X".format(NuvioTheme.colors.BackgroundElevated.toArgb() and 0xFFFFFF)
    Column(Modifier.width(slot), horizontalAlignment = Alignment.CenterHorizontally) {
        Card(
            onClick = onClick,
            modifier = modifier.size(size),
            shape = CardDefaults.shape(CircleShape),
            scale = CardDefaults.scale(focusedScale = 1f),
            colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = CardDefaults.border(focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = CircleShape))
        ) {
            ProfileAvatarCircle(name = person.name, colorHex = facePlaceholder, size = size, avatarImageUrl = person.photo)
        }
        Spacer(Modifier.height(NuvioTheme.spacing.xxs))
        Text(person.name, style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DiscoverLearn(
    pick: DiscoverPick,
    height: Dp,
    onRate: (DiscoverRating) -> Unit,
    onSkip: () -> Unit,
    focus: FocusRequester?
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    val gap = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    if (com.nuvio.tv.mobile.rememberIsMobileView()) {
        Column(Modifier.fillMaxWidth().clip(shape).discoverPanel(shape).padding(NuvioTheme.spacing.md), verticalArrangement = gap) {
            Text(stringResource(R.string.discover_taste_seen, pick.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary)
            Text(stringResource(R.string.discover_taste_learn_sub), style = discoverReadingStyle(), color = NuvioTheme.colors.TextSecondary)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
                listOf(DiscoverRating.NOT_FOR_ME, DiscoverRating.LIKE, DiscoverRating.LOVE).forEach { rating ->
                    DiscoverRateChip(rating = rating, selected = false, onClick = { onRate(rating) }, modifier = Modifier, focusRequester = null)
                }
                DiscoverChip(stringResource(R.string.discover_taste_not_seen), onClick = onSkip)
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(height).clip(shape).discoverPanel(shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = (pick.backdrop ?: pick.poster)?.let { sizedHomeArtworkUrl(it, BACKDROP_WIDTH) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(height * 16f / 9f).fillMaxHeight()
        )
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = NuvioTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            Text(stringResource(R.string.discover_taste_seen, pick.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.discover_taste_learn_sub), style = discoverReadingStyle(), color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val button = Modifier.width(LEARN_BUTTON)
        val rate: @Composable (DiscoverRating) -> Unit = { rating ->
            DiscoverRateChip(
                rating = rating,
                selected = false,
                onClick = { onRate(rating) },
                modifier = button,
                focusRequester = focus.takeIf { rating == DiscoverRating.LIKE }
            )
        }
        Column(Modifier.padding(end = NuvioTheme.spacing.lg), verticalArrangement = gap) {
            Row(horizontalArrangement = gap) {
                rate(DiscoverRating.NOT_FOR_ME)
                rate(DiscoverRating.LIKE)
            }
            Row(horizontalArrangement = gap) {
                rate(DiscoverRating.LOVE)
                DiscoverChip(stringResource(R.string.discover_taste_not_seen), onClick = onSkip, modifier = button)
            }
        }
    }
}

@Composable
private fun DiscoverTrack(share: Float, modifier: Modifier, strongest: Boolean = true) {
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    Box(modifier.height(NuvioTheme.spacing.sm).background(NuvioTheme.colors.TextPrimary.copy(alpha = .12f), shape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).alpha(if (strongest) 1f else SOFTER_BAR).background(NuvioTheme.colors.Secondary, shape))
    }
}
