package com.nuvio.tv.ui.screens.cast

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.util.firstGraphemeOrNull
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PersonDetail
import com.nuvio.tv.mobile.PHONE_EDGE
import com.nuvio.tv.mobile.PhonePosterCells
import com.nuvio.tv.mobile.TABLET_DP
import com.nuvio.tv.mobile.phonePosterCell
import com.nuvio.tv.mobile.phonePosterGaps
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LocalLandscapePosterMode
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.NuvioTabRow
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.fittedTo
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.spokenHeading

private val PHOTO = 112.dp
private val PHOTO_TABLET = 176.dp
private const val STORY_LINES = 5

/**
 * A person's page on a phone or tablet, either way up: one page that scrolls, with the whole name, the facts and the life
 * story at the top and every film and show in a grid under them. The TV's page is [CastDetailScreen]'s own.
 * [person] null: still loading, with only [name] known.
 */
@Composable
internal fun CastDetailTouch(
    name: String,
    person: PersonDetail?,
    storyOpen: Boolean,
    onStoryOpen: (Boolean) -> Unit,
    posterStyle: PosterCardStyle,
    shimmer: Brush,
    onItemClick: (MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit,
    isItemWatched: (MetaPreview) -> Boolean
) {
    val upright = rememberIsMobileView()
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    val edge = if (upright && !tablet) PHONE_EDGE else NuvioTheme.spacing.xxxl
    val gap = NuvioTheme.spacing.md
    val credits = remember(person) { person?.let(::PersonCredits) }
    var filter by rememberSaveable { mutableStateOf(FilmographyFilter.ALL) }
    val shown = credits?.of(filter).orEmpty()
    val landscape = LocalLandscapePosterMode.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val style = if (upright) posterStyle else posterStyle.fittedTo(maxWidth - edge * 2, gap, landscape)
        val card = if (landscape) style.landscapeWidth else style.width
        LazyVerticalGrid(
            columns = if (upright) PhonePosterCells(phonePosterCell(landscape), card) else GridCells.Adaptive(card),
            state = rememberLazyGridState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = edge, end = edge, top = if (upright) NuvioTheme.spacing.sm else NuvioTheme.spacing.xxl, bottom = NuvioTheme.spacing.xxl),
            horizontalArrangement = phonePosterGaps(gap),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            item(key = "person", span = { GridItemSpan(maxLineSpan) }) {
                PersonTop(name, person, if (tablet) PHOTO_TABLET else PHOTO, beside = !upright || tablet, storyOpen, onStoryOpen, shimmer)
            }
            if (credits == null) {
                items(LOADING_CARDS) { Box(Modifier.width(card).aspectRatio(style.width / style.height).clip(RoundedCornerShape(style.cornerRadius)).background(shimmer)) }
            } else if (credits.all.isNotEmpty()) {
                item(key = "filmography", span = { GridItemSpan(maxLineSpan) }) {
                    Filmography(shown.size, filter.takeIf { credits.filters }) { filter = it }
                }
                items(shown, key = { it.id + it.name }) { item ->
                    GridContentCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = { onItemLongPress(item) },
                        isWatched = isItemWatched(item),
                        posterCardStyle = style,
                        showLabel = true
                    )
                }
            }
        }
    }
}

/** The photo, the whole name, the facts and the life story: the story [beside] the photo where there is room, else under it. */
@Composable
private fun PersonTop(
    name: String, person: PersonDetail?, photo: androidx.compose.ui.unit.Dp, beside: Boolean,
    storyOpen: Boolean, onStoryOpen: (Boolean) -> Unit, shimmer: Brush
) {
    val story: @Composable () -> Unit = {
        if (person == null) StoryLoading(shimmer)
        else person.biography?.takeIf { it.isNotBlank() }?.let { LifeStory(it, storyOpen, onStoryOpen) }
    }
    Column {
        Row(verticalAlignment = if (beside) Alignment.Top else Alignment.CenterVertically) {
            Box(
                Modifier.width(photo).aspectRatio(2f / 3f).skinCard(RoundedCornerShape(NuvioTheme.radii.xl), NuvioTheme.colors.SurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (person == null) Box(Modifier.fillMaxSize().background(shimmer))
                else if (person.profilePhoto.isNullOrBlank()) Text(
                    person.name.firstGraphemeOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.displayMedium, color = NuvioTheme.colors.TextTertiary
                )
                else AsyncImage(person.profilePhoto, contentDescription = person.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(if (beside) NuvioTheme.spacing.xl else NuvioTheme.spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = (if (beside) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium).copy(textDirection = name.contentTextDirection()),
                    fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.spokenHeading()
                )
                person?.let { personFacts(it) }?.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, modifier = Modifier.padding(top = NuvioTheme.spacing.sm))
                }
                if (beside) { Spacer(Modifier.height(NuvioTheme.spacing.lg)); story() }
            }
        }
        if (!beside) { Spacer(Modifier.height(NuvioTheme.spacing.lg)); story() }
    }
}

/** The life story, short until it is tapped. */
@Composable
private fun LifeStory(text: String, open: Boolean, onOpen: (Boolean) -> Unit) {
    var longer by remember(text) { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text, style = style.copy(textDirection = text.contentTextDirection()), color = NuvioTheme.colors.TextSecondary,
            maxLines = if (open) Int.MAX_VALUE else STORY_LINES, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) longer = it.hasVisualOverflow }
        )
        if (open || longer) {
            Spacer(Modifier.height(NuvioTheme.spacing.sm))
            NuvioTab(stringResource(if (open) R.string.cast_detail_show_less else R.string.hero_synopsis_read_more), selected = false, onClick = { onOpen(!open) })
        }
    }
}

@Composable
private fun StoryLoading(shimmer: Brush) = Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
    listOf(1f, 0.9f, 0.6f).forEach { Box(Modifier.fillMaxWidth(it).height(NuvioTheme.spacing.lg).clip(RoundedCornerShape(NuvioTheme.radii.xs)).background(shimmer)) }
}

@Composable
private fun Filmography(count: Int, filter: FilmographyFilter?, onFilter: (FilmographyFilter) -> Unit) {
    Column(Modifier.padding(top = NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.cast_detail_filmography), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = NuvioTheme.colors.TextPrimary, modifier = Modifier.spokenHeading()
            )
            Spacer(Modifier.width(NuvioTheme.spacing.md))
            Text("$count", style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextTertiary)
        }
        if (filter != null) NuvioTabRow { FilmographyFilter.entries.forEach { NuvioTab(stringResource(it.title), it == filter, { onFilter(it) }) } }
    }
}

private const val LOADING_CARDS = 12
