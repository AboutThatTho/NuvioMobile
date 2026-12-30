package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.Mui
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.spokenTap
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.LocalGlassButtons
import com.nuvio.tv.ui.components.NuvioButtonLook
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.nuvioRowLook
import com.nuvio.tv.ui.screens.player.playbackSpeedLabel

/* The Shorts screen's buttons and its More menu (ShortsPlayer.kt has the screen). */

/** The least room the row of buttons gets at the bottom of an upright phone. */
internal val SHORTS_BUTTONS_ROOM = 88.dp

@Composable
internal fun ShortsSubscribe(about: YtVideoInfo?, spot: ShortsSpot, onPress: (ShortsSpot) -> Unit) {
    val subscribed = about?.subscribed == true
    ShortsButton(
        icon = if (subscribed) null else Icons.Default.Add,
        label = stringResource(if (subscribed) R.string.nutube_subscribed else R.string.nutube_subscribe),
        onPress = { onPress(ShortsSpot.SUBSCRIBE) }, focused = spot == ShortsSpot.SUBSCRIBE
    )
}

/** Like, Comments, Download and More. Without [all], Download is in the More menu instead. */
@Composable
internal fun ShortsButtons(videoId: String, about: YtVideoInfo?, spot: ShortsSpot, all: Boolean, onPress: (ShortsSpot) -> Unit) {
    val liked = about?.liked == true
    ShortsButton(
        icon = if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
        label = about?.likeCount?.takeIf { it.isNotBlank() } ?: stringResource(R.string.nutube_like),
        onPress = { onPress(ShortsSpot.LIKE) }, focused = spot == ShortsSpot.LIKE,
        on = liked,
        iconOnly = about?.likeCount.isNullOrBlank()
    )
    ShortsButton(
        icon = Icons.AutoMirrored.Filled.Comment,
        label = stringResource(R.string.nutube_comments),
        onPress = { onPress(ShortsSpot.COMMENTS) }, focused = spot == ShortsSpot.COMMENTS,
        iconOnly = true
    )
    if (all) {
        val saved = rememberVideoDownloaded(videoId)
        ShortsButton(
            icon = if (saved) Icons.Default.DownloadDone else Icons.Default.Download,
            label = stringResource(if (saved) R.string.nutube_downloaded else R.string.nutube_download),
            onPress = { onPress(ShortsSpot.DOWNLOAD) }, focused = spot == ShortsSpot.DOWNLOAD,
            on = saved,
            iconOnly = true
        )
    }
    ShortsButton(
        icon = Icons.Default.MoreVert,
        label = stringResource(R.string.nutube_video_actions),
        onPress = { onPress(ShortsSpot.MORE) }, focused = spot == ShortsSpot.MORE,
        iconOnly = true
    )
}

/** What More opens: the rest of what can be done with a Short. */
@Composable
internal fun ShortsMoreMenu(
    title: String,
    downloaded: Boolean,
    info: YtVideoInfo?,
    channelHidden: Boolean,
    speed: Float,
    onDownload: (() -> Unit)?,
    onSpeed: () -> Unit,
    onPlaylists: () -> Unit,
    onDislike: () -> Unit,
    onDescription: () -> Unit,
    onHideChannel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    NuvioMenuDialog(title = title, onDismiss = onDismiss, suppressFirstKeyUp = false) {
        if (onDownload != null) {
            NuvioMenuRow(stringResource(if (downloaded) R.string.nutube_downloaded else R.string.nutube_download), onClick = onDownload)
        }
        NuvioMenuRow(stringResource(R.string.nutube_save_to_playlist), onClick = onPlaylists, enabled = info != null)
        NuvioMenuRow(
            stringResource(if (info?.disliked == true) R.string.nutube_label_undislike else R.string.nutube_label_dislike),
            onClick = onDislike, enabled = info != null,
        )
        NuvioMenuRow(stringResource(R.string.iptv_bar_description), onClick = onDescription, enabled = info != null)
        NuvioMenuRow(stringResource(R.string.player_speed_title), onClick = onSpeed, value = playbackSpeedLabel(speed))
        if (info?.channelId != null && !channelHidden) NuvioMenuRow(stringResource(R.string.nutube_block_channel), onClick = onHideChannel)
        if (info != null && rememberIsPhoneDevice()) {
            NuvioMenuRow(stringResource(R.string.nutube_share), onClick = { onDismiss(); context.shareLink("https://youtu.be/${info.videoId}", info.title) })
        }
    }
}

/** The Short's channel, its picture and name: OK or a tap opens it. */
@Composable
internal fun ShortsChannel(name: String, picture: String?, focused: Boolean, upright: Boolean, onOpen: (() -> Unit)?) {
    Row(
        // The highlight has room round it; the picture still starts in line with the title.
        Modifier.offset(x = -CHANNEL_ROOM)
            .nuvioRowLook(focused, CircleShape)
            .then(if (onOpen == null) Modifier else Modifier.mobileTap(onClick = onOpen).spokenTap(Role.Button, onTap = onOpen))
            .padding(horizontal = CHANNEL_ROOM, vertical = CHANNEL_ROOM / 2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (picture != null) {
            AsyncImage(
                model = picture, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(if (upright) 34.dp else 44.dp).clip(CircleShape).background(NuTubeColors.OnImage.copy(alpha = 0.1f))
            )
            Spacer(Modifier.width(10.dp))
        }
        LiveText(name, size = (if (upright) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge).fontSize, weight = FontWeight.SemiBold, color = Mui.Text)
    }
}

private val CHANNEL_ROOM = 8.dp

/** How far the Short is: a thin line. */
@Composable
internal fun ShortsProgress(progress: () -> Float, modifier: Modifier) =
    Box(modifier.fillMaxWidth().height(3.dp).background(NuTubeColors.OnImage.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress()).background(NuTubeColors.OnImage))
    }

/** How far up an upright phone's progress line is: a little over the buttons, which are in the middle of their [room]. */
internal fun shortsProgressUp(room: Dp): Dp = minOf(room, room / 2 + PROGRESS_OVER_BUTTONS)

/** Half a button, and the space between it and the line. */
private val PROGRESS_OVER_BUTTONS = 36.dp

/** A Shorts button over the video: the shared button, drawn only, as the page moves the highlight. Its name unless [iconOnly]. */
@Composable
internal fun ShortsButton(icon: ImageVector?, label: String, onPress: () -> Unit, focused: Boolean, on: Boolean = false, iconOnly: Boolean = false) =
    CompositionLocalProvider(LocalGlassButtons provides true) {
        NuvioButtonLook(
            label.takeUnless { iconOnly }, focused,
            Modifier.mobileTap(onClick = onPress).spokenTap(Role.Button, onTap = onPress),
            icon = icon, iconTint = if (on) Mui.Live else null, spoken = label.takeIf { iconOnly }
        )
    }
