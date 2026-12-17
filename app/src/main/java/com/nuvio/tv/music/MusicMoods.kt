package com.nuvio.tv.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Mood tiles fetch their cover two at a time; the repository caches the shelves. */
private val moodCoverGate = Semaphore(2)

private const val MOOD_COLUMNS = 4

/** Moods & moments and Genres as tiles (Revived's Search page, docs/MUSIC_REDESIGN.md). */
@Composable
internal fun MusicMoodBrowser(
    sections: List<MoodGenreSection>,
    onMoodClick: (MoodGenre) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        itemsIndexed(sections, key = { index, section -> "${section.title}#$index" }) { _, section ->
            Column {
                MusicSectionHeader(title = section.title)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    section.items.chunked(MOOD_COLUMNS).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            row.forEach { mood ->
                                MusicMoodTile(mood = mood, modifier = Modifier.weight(1f), onClick = { onMoodClick(mood) })
                            }
                            repeat(MOOD_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** A mood or genre: YouTube's stripe colour (pulled toward the background so the title reads), its cover faint behind. */
@Composable
internal fun MusicMoodTile(mood: MoodGenre, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var coverUrl by remember(mood.browseId, mood.params) {
        mutableStateOf(mood.thumbnailUrl ?: MusicMoodCovers.get(context, mood.browseId, mood.params))
    }
    LaunchedEffect(mood.browseId, mood.params) {
        if (coverUrl != null) return@LaunchedEffect
        val url = withContext(Dispatchers.IO) {
            moodCoverGate.withPermit {
                runCatching { YtMusicRepository.moodGenreArtwork(mood.browseId, mood.params).getOrNull() }.getOrNull()
            }
        }
        if (url != null) {
            coverUrl = url
            MusicMoodCovers.put(context, mood.browseId, mood.params, url)
        }
    }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(140))
    val base = mood.stripeColor?.let { androidx.compose.ui.graphics.Color(it) } ?: MusicLook.accent
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier
            .height(96.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(Brush.linearGradient(listOf(lerp(base, MusicLook.background, 0.46f), lerp(base, MusicLook.background, 0.66f))))
            .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), shape) else Modifier)
            .clickable(onClick = onClick)
    ) {
        coverUrl?.let { url ->
            // Bottom right, faint: the colour carries the tile, the cover only hints at it.
            MusicArtwork(
                url = url,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
                    .size(64.dp)
                    .graphicsLayer { alpha = 0.55f },
                cornerRadius = 10.dp,
                artworkPx = 160
            )
        }
        Text(
            text = mood.title,
            style = NuvioTheme.textStyles.sectionTitle,
            color = MusicLook.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp, end = if (coverUrl != null) 84.dp else 16.dp)
        )
    }
}

/** One mood's shelves, with a back button (Back leaves too, handled by the Music screen). */
@Composable
internal fun MusicMoodScreen(
    state: MusicExploreState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val mood = state.selected ?: return
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(mood.browseId) { runCatching { backFocus.requestFocus() } }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "mood-header") {
            Row(
                Modifier.padding(horizontal = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                var focused by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .size(40.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .clip(CircleShape)
                        .background(if (focused) MusicLook.surfaceFocused else MusicLook.surfaceRaised)
                        .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), CircleShape) else Modifier)
                        .focusRequester(backFocus)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.music_p2_back),
                        tint = MusicLook.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = mood.title,
                    style = NuvioTheme.textStyles.display,
                    color = MusicLook.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
        when {
            state.selectedLoading -> item(key = "mood-loading") {
                MusicLoading(Modifier.fillMaxWidth().height(220.dp))
            }
            state.selectedError != null -> item(key = "mood-error") {
                MusicErrorState(message = state.selectedError, onRetry = onRetry, modifier = Modifier.height(260.dp))
            }
            else -> itemsIndexed(state.selectedShelves, key = { index, shelf -> "${shelf.title}#$index" }) { _, shelf ->
                MusicShelfRow(shelf = shelf, onItemClick = { _, index -> onShelfItemClick(shelf, index) })
            }
        }
    }
}
