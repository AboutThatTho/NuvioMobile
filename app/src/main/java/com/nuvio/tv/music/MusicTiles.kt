package com.nuvio.tv.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import android.widget.Toast
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * Music's tiles from the redesign (docs/MUSIC_REDESIGN.md, "Screens"): tall art-tinted cards, the two-column compact
 * list, mix tiles and the page header. Each tint is the cover's own colour ([MusicArtColors]): one gradient, no blur.
 */

private val TallCardWidth = 176.dp
private val TallCardHeight = 262.dp

/** A large page title with a line under it (New, Search, Radio). */
@Composable
internal fun MusicPageHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 26.dp)) {
        Text(
            text = title,
            style = NuvioTheme.textStyles.display,
            color = MusicLook.text,
            maxLines = 1
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, style = NuvioTheme.textStyles.body, color = MusicLook.textSecondary, maxLines = 1)
        }
    }
}

/** The cover's colour if already known, and the setter to hand [MusicArtwork]'s onArtColor so it's sampled on load. */
@Composable
internal fun rememberArtTint(url: String?): Pair<Color?, (Color) -> Unit> {
    var tint by remember(url) { mutableStateOf(MusicArtColors.cached(url)) }
    return tint to { color: Color -> tint = color }
}

/** A tall portrait card: the cover on top, its colour running down behind the title (Revived's Top Picks). */
@Composable
internal fun MusicTallCard(item: ShelfItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val (art, onArt) = rememberArtTint(item.thumbnailUrl)
    val tint = art ?: MusicLook.surfaceRaised
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(140))
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .width(TallCardWidth)
            .height(TallCardHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(lerp(tint, MusicLook.background, 0.35f), lerp(tint, MusicLook.background, 0.8f))))
            .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        MusicArtwork(
            url = item.thumbnailUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            cornerRadius = 12.dp,
            onArtColor = onArt
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = item.title,
            style = NuvioTheme.textStyles.cardTitle,
            fontWeight = FontWeight.Bold,
            color = MusicLook.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val subtitle = item.subtitle.withoutMusicServiceBrand()
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = NuvioTheme.textStyles.metadata,
                color = MusicLook.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A titled row of [MusicTallCard]s. */
@Composable
internal fun MusicTallCardRow(title: String, subtitle: String?, items: List<ShelfItem>, onClick: (Int) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        val first = remember { FocusRequester() }
        LazyRow(
            modifier = Modifier.musicRowEntry(first),
            contentPadding = PaddingValues(horizontal = 27.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(items, key = { index, item -> "${item.videoId ?: item.browseId ?: item.title}#$index" }) { index, item ->
                MusicTallCard(item = item, modifier = Modifier.musicFirstTile(first, index), onClick = { onClick(index) })
            }
        }
    }
}

/** One line of the compact list: small cover, title, subtitle. Hold OK ([onLongClick]) opens the song's menu. */
@Composable
internal fun MusicCompactRow(
    item: ShelfItem,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) MusicLook.surfaceFocused else MusicLook.surface)
            .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MusicArtwork(
            url = item.thumbnailUrl,
            modifier = Modifier.size(if (item.isVideo) 64.dp else 44.dp, 44.dp),
            cornerRadius = 7.dp,
            iconSize = 18.dp,
            artworkPx = 120
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = NuvioTheme.textStyles.bodyCompact,
                fontWeight = FontWeight.SemiBold,
                color = MusicLook.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = item.subtitle.withoutMusicServiceBrand()
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = NuvioTheme.textStyles.metadata,
                    color = MusicLook.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A titled two-column compact list (Revived's Recents and Trending), at most [rows] lines of two. */
@Composable
internal fun MusicCompactGrid(
    title: String,
    subtitle: String?,
    items: List<ShelfItem>,
    onClick: (Int) -> Unit,
    rows: Int = 4
) {
    if (items.isEmpty()) return
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    menuIndex?.let { index ->
        items.getOrNull(index)?.let { item ->
            MusicSongMenu(item = item, onPlay = { onClick(index) }, onDismiss = { menuIndex = null })
        }
    }
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.take(rows * 2).chunked(2).forEachIndexed { rowIndex, pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEachIndexed { column, item ->
                        val index = rowIndex * 2 + column
                        MusicCompactRow(
                            item = item,
                            modifier = Modifier.weight(1f),
                            onLongClick = if (item.videoId != null) ({ menuIndex = index }) else null,
                            onClick = { onClick(index) }
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** A large mix tile (Revived's Radio): name and artists on the cover's colour, the cover at the right. */
@Composable
internal fun MusicMixTile(
    title: String,
    subtitle: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val (art, onArt) = rememberArtTint(imageUrl)
    val tint = art ?: MusicLook.accent
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(140))
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .height(132.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(lerp(tint, MusicLook.background, 0.4f), lerp(tint, MusicLook.background, 0.75f))))
            .then(if (focused) Modifier.border(NuvioTheme.focusRing.border(2.dp), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(
                text = title,
                style = NuvioTheme.textStyles.sectionTitle,
                color = MusicLook.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = NuvioTheme.textStyles.metadata,
                    color = MusicLook.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(Modifier.fillMaxHeight().aspectRatio(1f)) {
            MusicArtwork(url = imageUrl, modifier = Modifier.matchParentSize(), cornerRadius = 12.dp, onArtColor = onArt)
        }
    }
}

/** Hold OK on a song in a compact list: Play, or Add to Queue (Nuvio's menu). */
@Composable
internal fun MusicSongMenu(item: ShelfItem, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    NuvioMenuDialog(
        title = item.title,
        subtitle = item.subtitle.withoutMusicServiceBrand().takeIf { it.isNotBlank() },
        onDismiss = onDismiss
    ) {
        NuvioMenuRow(label = stringResource(R.string.music_action_play), onClick = {
            onDismiss()
            onPlay()
        })
        NuvioMenuRow(label = stringResource(R.string.music_menu_add_to_queue), onClick = {
            val result = item.videoId?.let { id ->
                MusicPlayer.enqueue(
                    Song(
                        videoId = id,
                        title = item.title,
                        artist = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        isVideo = item.isVideo
                    )
                )
            }
            val message = when (result) {
                QueueAddResult.ADDED, QueueAddResult.STARTED -> R.string.music_menu_queued
                QueueAddResult.ALREADY_QUEUED -> R.string.music_menu_already_queued
                QueueAddResult.INVALID, null -> null
            }
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onDismiss()
        })
    }
}
