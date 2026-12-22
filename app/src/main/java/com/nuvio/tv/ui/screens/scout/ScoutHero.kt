@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.scout

import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.rememberCoroutineScope
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import com.nuvio.tv.ui.scout.ScoutRatingIcon
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Public
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.scout.ScoutPickDetail
import com.nuvio.tv.core.scout.ScoutWhy
import com.nuvio.tv.core.scout.scoutWhy
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import java.util.Locale

private const val BULLET = " • "
internal val LOGO_TALL = 80.dp
internal val LOGO_SMALL = 56.dp

@Composable
internal fun ScoutHeroBlock(
    shown: ScoutShownPick,
    logo: String?,
    compact: Boolean,
    ratingsOn: Boolean,
    rating: ScoutRating?,
    focus: (String) -> Modifier,
    controller: PosterOptionsController,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onRate: () -> Unit,
    kind: String? = null
) {
    val pick = shown.pick
    val scope = rememberCoroutineScope()
    var inLibrary by remember(pick.key) { mutableStateOf(false) }
    LaunchedEffect(pick.key) { inLibrary = controller.isInLibrary(pick.toPreview()) }
    ScoutHeroFit(NuvioTheme.spacing.md) {
        kind?.let { Box(Modifier.layoutId(HERO_KIND)) { ScoutHeroKind(it, Icons.Default.Public) } }
        ScoutHeroLogo(logo, pick.name, if (compact) LOGO_SMALL else LOGO_TALL)
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), modifier = Modifier.focusGroup()) {
            ScoutChip(stringResource(R.string.hero_play), primary = true, onClick = onPlay, modifier = focus("hero_play"), icon = {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
            })
            ScoutChip(stringResource(R.string.scout_details), onClick = onDetails, modifier = focus("hero_details"), icon = {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp))
            })
            ScoutChip(
                stringResource(if (inLibrary) R.string.hero_remove_from_library else R.string.hero_add_to_library),
                onClick = { scope.launch { inLibrary = controller.toggleLibraryOf(pick.toPreview()) } },
                modifier = focus("hero_library"),
                icon = { Icon(if (inLibrary) Icons.Default.Check else Icons.Default.Add, null, Modifier.size(18.dp)) }
            )
            if (ratingsOn) {
                ScoutChip(stringResource(R.string.scout_rate), onClick = onRate, modifier = focus("hero_rate"), icon = { ScoutRatingIcon(rating, 18.dp) })
            }
        }
        Text(
            text = scoutReasonLine(shown),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(.62f)
        )
        pick.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            Text(
                text = overview,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = overview.contentTextDirection()),
                color = NuvioTheme.colors.TextPrimary,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.layoutId(HERO_OVERVIEW).fillMaxWidth(.5f)
            )
        }
        Text(scoutMetaLine(shown), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
    }
}

private const val HERO_KIND = "hero_kind"
private const val HERO_OVERVIEW = "hero_overview"

/** The hero's lines top to bottom. When they are taller than the room above the rows, the list label and then the overview step aside. */
@Composable
private fun ScoutHeroFit(spacing: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val gap = spacing.roundToPx()
        var rows = measurables.map { it.layoutId to it.measure(loose) }
        fun height() = rows.sumOf { it.second.height } + gap * (rows.size - 1).coerceAtLeast(0)
        for (drop in listOf(HERO_KIND, HERO_OVERVIEW)) {
            if (!constraints.hasBoundedHeight || height() <= constraints.maxHeight) break
            rows = rows.filterNot { it.first == drop }
        }
        val width = (rows.maxOfOrNull { it.second.width } ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, height().coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = 0
            rows.forEach { (_, row) ->
                row.placeRelative(0, y)
                y += row.height + gap
            }
        }
    }
}

/** The title's logo, or its name in the theme's headline when it has none. */
@Composable
internal fun ScoutHeroLogo(logo: String?, name: String, height: Dp) {
    var failed by remember(logo) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(.5f).height(height), contentAlignment = Alignment.CenterStart) {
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
            Text(name, style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun scoutMetaLine(shown: ScoutShownPick): String {
    val pick = shown.pick
    val detail: ScoutPickDetail? = shown.detail
    val parts = buildList {
        pick.released?.take(4)?.let(::add)
        detail?.seasons?.let { seasons ->
            add(
                pluralStringResource(
                    if (detail.ended) R.plurals.scout_meta_seasons_finished else R.plurals.scout_meta_seasons,
                    seasons,
                    seasons
                )
            )
        }
        detail?.minutes?.takeIf { it > 0 }?.let { minutes ->
            add(
                if (minutes < 60) stringResource(R.string.scout_meta_minutes, minutes)
                else stringResource(R.string.scout_meta_hours, minutes / 60, minutes % 60)
            )
        }
        detail?.rating?.let(::add)
        pick.rating?.takeIf { it > 0f }?.let { add(String.format(Locale.getDefault(), "%.1f", it)) }
    }
    return parts.joinToString(BULLET)
}

@Composable
internal fun scoutReasonLine(shown: ScoutShownPick): String = shown.reason?.takeIf { it.isNotBlank() } ?: when (val why = scoutWhy(shown.pick, shown.detail, shown.suitsEveryone)) {
    ScoutWhy.SuitsEveryone -> stringResource(R.string.scout_why_everyone)
    is ScoutWhy.Close -> stringResource(R.string.scout_why_close, why.name)
    ScoutWhy.Finished -> stringResource(R.string.scout_why_finished)
    ScoutWhy.Gem -> stringResource(R.string.scout_why_gem)
    ScoutWhy.WellRated -> stringResource(R.string.scout_why_well_rated)
    ScoutWhy.New -> stringResource(R.string.scout_why_new)
}
