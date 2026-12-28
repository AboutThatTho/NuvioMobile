package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvChoice
import com.nuvio.tv.core.tvlink.OnTvPerson
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.screens.player.formatTime
import com.nuvio.tv.ui.theme.NuvioTheme

private enum class FilmPart(val label: Int) {
    CAST(R.string.pause_cast_label), CHAPTERS(R.string.player_chapters), SUBTITLES(R.string.subtitle_dialog_title), AUDIO(R.string.audio_dialog_title)
}

/** The film or episode on the TV: who is in it (a tap opens their page here), its chapters, and its subtitles and sound, changed without a menu over the picture. */
@Composable
internal fun ColumnScope.TvFilmPage(tv: PhoneTvState, send: (PhoneSays) -> Unit, onOpenPerson: (Int, String) -> Unit) {
    val film = tv.now.film ?: return
    val parts = listOfNotNull(
        FilmPart.CAST.takeIf { film.cast.isNotEmpty() }, FilmPart.CHAPTERS.takeIf { film.chapters.isNotEmpty() },
        FilmPart.SUBTITLES.takeIf { film.subtitles.isNotEmpty() }, FilmPart.AUDIO.takeIf { film.audio.isNotEmpty() }
    )
    var picked by remember { mutableStateOf<FilmPart?>(null) }
    val part = picked?.takeIf { it in parts } ?: parts.firstOrNull() ?: return
    TvPageParts(
        head = {
            TvTitle(tv.now.title, tv.now.detail, Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg))
            TvTransport(tv, send)
        }
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs), Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) { parts.forEach { NuvioSubTab(stringResource(it.label), it == part, { picked = it }, lift = false) } }
        val at = rememberTvPosition(tv)
        val chapter = film.chapters.indexOfLast { it.startMs <= at }
        key(part) {
            LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(if (part == FilmPart.CHAPTERS) chapter.coerceAtLeast(0) else 0), PaddingValues(vertical = NuvioTheme.spacing.xs)) {
                when (part) {
                    FilmPart.CAST -> items(film.cast) { Person(it, onOpenPerson) }
                    FilmPart.CHAPTERS -> itemsIndexed(film.chapters) { index, one ->
                        Choice(one.title, formatTime(one.startMs), on = index == chapter) { send(PhoneSays.Seek(one.startMs)) }
                    }
                    FilmPart.SUBTITLES -> choices(film.subtitles) { send(PhoneSays.Choose(audio = false, it)) }
                    FilmPart.AUDIO -> choices(film.audio) { send(PhoneSays.Choose(audio = true, it)) }
                }
            }
        }
    }
}

@Composable
private fun Person(who: OnTvPerson, onOpen: (Int, String) -> Unit) = Row(
    Modifier.fillMaxWidth().then(who.id?.let { id -> Modifier.clickable(role = Role.Button) { onOpen(id, who.name) } } ?: Modifier)
        .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
) {
    Box(Modifier.size(56.dp).clip(CircleShape).background(NuvioTheme.colors.SurfaceVariant), Alignment.Center) {
        Icon(Icons.Default.Person, null, tint = NuvioTheme.colors.TextTertiary)
        if (!who.photo.isNullOrBlank()) AsyncImage(who.photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    TvTitle(who.name, who.character.orEmpty(), Modifier.weight(1f))
}

private fun LazyListScope.choices(all: List<OnTvChoice>, onChoose: (String) -> Unit) = itemsIndexed(all) { index, one ->
    if (one.group.isNotEmpty() && one.group != all.getOrNull(index - 1)?.group) {
        NuvioSectionHeading(one.group, Modifier.padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg, top = NuvioTheme.spacing.md), small = true)
    }
    Choice(one.name, one.about, one.on) { onChoose(one.id) }
}

/** A line to choose, with a tick while it is the one [on] the TV. */
@Composable
private fun Choice(name: String, about: String, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
) {
    TvTitle(name, about, Modifier.weight(1f))
    if (on) Icon(Icons.Default.Check, null, tint = NuvioTheme.colors.Secondary)
}
