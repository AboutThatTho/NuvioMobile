package com.nuvio.tv.ui.screens.player

import androidx.compose.ui.focus.focusProperties
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import androidx.compose.runtime.mutableStateMapOf
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.party.ConfirmDialog
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.domain.model.StreamBadge
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Shadow
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.PlaylistAdd

/** How far above the controls the dark fade behind them starts. */
private val CONTROLS_FADE_LEAD = 96.dp

@Composable
internal fun PlayerControlsOverlay(
    uiState: PlayerUiState,
    playerBadges: List<StreamBadge>,
    viewModel: PlayerViewModel,
    playPauseFocusRequester: FocusRequester,
    progressBarFocusRequester: FocusRequester,
    youtubeActionsFocusRequester: FocusRequester,
    streamInfoFocusRequester: FocusRequester,
    progressBarUpFocusRequester: FocusRequester? = null,
    onPlayPause: () -> Unit,
    onPlayNextEpisode: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onShowChaptersPanel: () -> Unit,
    onShowEpisodesPanel: () -> Unit,
    onShowSourcesPanel: () -> Unit,
    onShowPartyPanel: (() -> Unit)?,
    partyActive: Boolean,
    onShowAudioDialog: () -> Unit,
    onShowSubtitleDialog: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onShowSpeedDialog: () -> Unit,
    onShowDiscTitles: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onShowZoomDialog: () -> Unit,
    onShowYouTubeRecommendations: () -> Unit,
    showYouTubeButton: Boolean,
    youtubeLive: Boolean,
    youtubeSubscribed: Boolean,
    onYouTubeSubscribe: (() -> Unit)?,
    youtubeLiked: Boolean,
    youtubeDisliked: Boolean,
    onYouTubeLike: (() -> Unit)?,
    onYouTubeDislike: (() -> Unit)?,
    onYouTubeComments: (() -> Unit)?,
    onYouTubeSavePlaylist: (() -> Unit)?,
    onYouTubeDownload: (() -> Unit)?,
    onYouTubeChannel: (() -> Unit)?,
    onYouTubeHideChannel: (() -> Unit)?,
    youtubeChannelHidden: Boolean = false,
    youtubeChannelImage: String?,
    youtubeChannelName: String?,
    youtubeSubscribers: String? = null,
    youtubeViewCount: String? = null,
    youtubePublishedDate: String? = null,
    youtubeLikeCount: String? = null,
    youtubeDislikeCount: String? = null,
    onYouTubeChat: (() -> Unit)?,
    youtubeChatOn: Boolean,
    onYouTubeLoop: (() -> Unit)?,
    /** Leaves the player with the video carrying on: as sound alone, or in the small window. */
    onYouTubeCarryOn: ((com.nuvio.tv.youtube.OneTubeBackground.CarryOn) -> Unit)?,
    youtubeRepeat: com.nuvio.tv.youtube.NuTubeRepeat,
    /** nuTube's quality menu (null while a live stream is on). */
    onYouTubeQuality: (() -> Unit)? = null,
    onYouTubePrevious: (() -> Unit)?,
    onYouTubeNext: (() -> Unit)?,
    onSwitchPlayerEngine: () -> Unit,
    onReportPlaybackIssue: () -> Unit,
    onToggleMoreActions: () -> Unit,
    onOpenInExternalPlayer: (() -> Unit)?,
    onShowStreamInfo: () -> Unit,
    onResetHideTimer: () -> Unit,
    onHideControls: () -> Unit,
    onBack: () -> Unit,
    reportCodeVisible: Boolean,
    skipButtonVisible: Boolean = false,
    subtitleReportingActive: Boolean = true,
    onSubtitleClearanceChanged: (Float) -> Unit = {},
    onSubtitleTitleBoundsChanged: (Float, Float) -> Unit = { _, _ -> }
) {
    var showMarkDeadLinkConfirm by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val clearanceOffsetPx = with(density) { (NuvioTheme.spacing.xl - SUBTITLE_CONTROLS_GAP).toPx() }
    val subtitleGapPx = with(density) { SUBTITLE_CONTROLS_GAP.toPx() }
    val latestClearanceCallback by rememberUpdatedState(onSubtitleClearanceChanged)
    val latestTitleBoundsCallback by rememberUpdatedState(onSubtitleTitleBoundsChanged)
    val titleRights = remember { mutableStateMapOf<String, Float>() }
    var progressBarClearancePx by remember { mutableFloatStateOf(0f) }
    val titleRightPx = titleRights.values.maxOrNull() ?: 0f
    var controlsClearancePx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(subtitleReportingActive, controlsClearancePx) {
        if (subtitleReportingActive && controlsClearancePx > 0f) latestClearanceCallback(controlsClearancePx)
    }
    LaunchedEffect(subtitleReportingActive, progressBarClearancePx, titleRightPx) {
        if (subtitleReportingActive) latestTitleBoundsCallback(progressBarClearancePx, titleRightPx)
    }
    val customPlayPainter = rememberRawSvgPainter(R.raw.ic_player_play)
    val customPausePainter = rememberRawSvgPainter(R.raw.ic_player_pause)
    val customSubtitlePainter = rememberRawSvgPainter(R.raw.ic_player_subtitles)
    val customAudioPainter = rememberRawSvgPainter(R.raw.ic_player_audio_filled)
    val customSourcePainter = rememberRawSvgPainter(R.raw.ic_player_source)
    val customAspectPainter = rememberRawSvgPainter(R.raw.ic_player_aspect_ratio)
    val customEpisodesPainter = rememberRawSvgPainter(R.raw.ic_player_episodes)
    var showEngineSwitchConfirm by remember { mutableStateOf(false) }
    val isLivePlayback = uiState.isLive || youtubeLive
    val topGradientBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.7f),
                Color.Transparent
            )
        )
    }
    // White text over video: a soft dark shadow behind it, on top of the fade.
    val overlayShadow = remember { Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 2f), blurRadius = 8f) }
    val progressUpTarget = if (showYouTubeButton) {
        // OneTube: its action row sits above the seek bar; Up always reaches it.
        youtubeActionsFocusRequester
    } else if (isLivePlayback) {
        progressBarUpFocusRequester ?: playPauseFocusRequester
    } else {
        progressBarFocusRequester
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Top gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .align(Alignment.TopCenter)
                .background(topGradientBrush)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                // The fade from the bottom reaches above the title however tall the controls are, and is already dark
                // behind it: on a bright picture the title and channel couldn't be read.
                .drawWithCache {
                    val top = -CONTROLS_FADE_LEAD.toPx()
                    val fade = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.3f to Color.Black.copy(alpha = 0.5f),
                        1f to Color.Black.copy(alpha = 0.85f), // theme-check: ok: dark scrim over video
                        startY = top,
                        endY = size.height
                    )
                    onDrawBehind { drawRect(fade, topLeft = Offset(0f, top), size = size.copy(height = size.height - top)) }
                }
                .onGloballyPositioned { coordinates ->
                    val rootHeight = coordinates.findRootCoordinates().size.height
                    val top = coordinates.boundsInRoot().top
                    if (rootHeight > 0) {
                        controlsClearancePx = (rootHeight - top - clearanceOffsetPx).coerceAtLeast(0f)
                    }
                }
                .then(
                    if (com.nuvio.tv.youtube.LocalNuTubeUpright.current) Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm) // Fork: the small upright video
                    else Modifier.padding(horizontal = NuvioTheme.spacing.xxl, vertical = NuvioTheme.spacing.xl)
                )
        ) {
            val skipIntroVisible = uiState.activeSkipInterval != null

            AnimatedVisibility(
                // Fork: the upright nuTube video shows its title under it (NuTubeUpright.kt), not over it
                visible = !skipIntroVisible && !com.nuvio.tv.youtube.LocalNuTubeUpright.current,
                enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.fast))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val displayName = if (uiState.currentSeason != null && uiState.currentEpisode != null) {
                        uiState.contentName ?: uiState.title
                    } else {
                        uiState.title
                    }

                    youtubeChannelName?.takeIf { it.isNotBlank() }?.let { channelName ->
                        Text(
                            text = youtubeSubscribers?.let { com.nuvio.tv.youtube.subscriberCountOnly(it) }?.let { androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.nutube_channel_subscribers, channelName, it) } ?: channelName,
                            style = MaterialTheme.typography.titleSmall.copy(shadow = overlayShadow),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    Text(
                        text = displayName,
                        modifier = Modifier.reportRightEdge("name", titleRights),
                        style = MaterialTheme.typography.headlineMedium.copy(shadow = overlayShadow),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (showYouTubeButton) {
                        val videoMeta = buildList {
                            youtubeViewCount?.takeIf { it.isNotBlank() }?.let(::add)
                            youtubePublishedDate?.takeIf { it.isNotBlank() }?.let(::add)
                            youtubeLikeCount?.takeIf { it.isNotBlank() }?.let { add("$it likes") }
                            youtubeDislikeCount?.takeIf { it.isNotBlank() }?.let { add("$it dislikes") }
                        }
                        if (videoMeta.isNotEmpty()) {
                            Text(
                                text = videoMeta.joinToString("  •  "),
                                modifier = Modifier.reportRightEdge("videoMeta", titleRights),
                                style = MaterialTheme.typography.bodySmall.copy(shadow = overlayShadow),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (uiState.currentSeason != null && uiState.currentEpisode != null) {
                        val seasonEpisodeCode = stringResource(
                            R.string.season_episode_format,
                            uiState.currentSeason,
                            uiState.currentEpisode
                        )
                        val appContext = LocalContext.current
                        val localizedEpisodeTitle = uiState.currentEpisodeTitle
                            ?.takeIf { it.isNotBlank() }
                            ?.localizeEpisodeTitle(appContext)
                        val episodeInfo = if (localizedEpisodeTitle != null) {
                            "$seasonEpisodeCode • $localizedEpisodeTitle"
                        } else {
                            seasonEpisodeCode
                        }
                        Text(
                            text = episodeInfo,
                            modifier = Modifier.reportRightEdge("episode", titleRights),
                            style = MaterialTheme.typography.titleMedium.copy(
                                shadow = overlayShadow,
                                textDirection = (localizedEpisodeTitle ?: seasonEpisodeCode).contentTextDirection()
                            ),
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (playerBadges.isNotEmpty()) {
                        PlayerBadges(
                            badges = playerBadges,
                            modifier = Modifier
                                .padding(vertical = NuvioTheme.spacing.xs)
                                .reportRightEdge("badges", titleRights)
                        )
                    }

                    if (!uiState.releaseYear.isNullOrBlank()) {
                        Text(
                            text = uiState.releaseYear.orEmpty(),
                            modifier = Modifier.reportRightEdge("year", titleRights),
                            style = MaterialTheme.typography.bodyMedium.copy(shadow = overlayShadow),
                            color = Color.White.copy(alpha = 0.68f)
                        )
                    }
                }
            }

            if (!com.nuvio.tv.youtube.LocalNuTubeUpright.current) Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

            // OneTube: Down from its action row goes to the seek bar, or to Play on a live stream.
            val youtubeDown = if (isLivePlayback) playPauseFocusRequester else progressBarFocusRequester
            val underVideo = com.nuvio.tv.youtube.LocalNuTubeUpright.current // Phone: the page under an upright video has these buttons
            // YouTube actions, above the seek bar.
            if (showYouTubeButton) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalControlLabelAbove provides true) {
                    Row(
                        modifier = Modifier.fillMaxWidth().mobileRowScroll(), // Phone: the buttons past the edge scroll into view
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Order (owner, Dec 17): playlist previous/next, channel, like, dislike, comments, find similar, then the rest.
                        onYouTubePrevious?.let { previous ->
                            ControlButton(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.onetube_label_previous), onClick = previous, downFocusRequester = youtubeDown, onFocused = onResetHideTimer)
                        }
                        onYouTubeNext?.let { next ->
                            ControlButton(Icons.Default.SkipNext, contentDescription = stringResource(R.string.onetube_label_next), onClick = next, downFocusRequester = youtubeDown, onFocused = onResetHideTimer)
                        }
                        if (!underVideo) onYouTubeChannel?.let { channel ->
                            ControlButton(
                                icon = Icons.Default.AccountCircle,
                                avatarUrl = youtubeChannelImage,
                                contentDescription = stringResource(R.string.onetube_label_channel),
                                onClick = channel,
                                // Hold OK hides the channel from the OneTube page (it moved here from the side menu).
                                onLongClick = onYouTubeHideChannel,
                                downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        if (!underVideo) onYouTubeLike?.let { like ->
                            ControlButton(
                                icon = Icons.Default.ThumbUp,
                                contentDescription = if (youtubeLiked) stringResource(R.string.onetube_label_unlike) else stringResource(R.string.onetube_label_like),
                                onClick = like,
                                focusRequester = youtubeActionsFocusRequester,
                                downFocusRequester = youtubeDown,
                                onFocused = onResetHideTimer,
                                contentColor = if (youtubeLiked) NuvioTheme.colors.Secondary else Color.White
                            )
                        }
                        if (!underVideo) onYouTubeDislike?.let { dislike ->
                            ControlButton(
                                icon = Icons.Default.ThumbDown,
                                contentDescription = if (youtubeDisliked) stringResource(R.string.onetube_label_undislike) else stringResource(R.string.onetube_label_dislike),
                                onClick = dislike,
                                downFocusRequester = youtubeDown,
                                onFocused = onResetHideTimer,
                                contentColor = if (youtubeDisliked) NuvioTheme.colors.Secondary else Color.White
                            )
                        }
                        if (!underVideo) onYouTubeComments?.let { comments ->
                            ControlButton(
                                icon = Icons.Default.Forum,
                                contentDescription = stringResource(R.string.onetube_label_comments),
                                onClick = comments,
                                downFocusRequester = youtubeDown,
                                onFocused = onResetHideTimer
                            )
                        }
                        if (!underVideo && YouTubePageScrollUi.ENABLED) {
                            ControlButton(
                                Icons.Default.Explore, contentDescription = stringResource(R.string.onetube_label_related),
                                onClick = onShowYouTubeRecommendations,
                                downFocusRequester = youtubeDown,
                                onFocused = onResetHideTimer
                            )
                        }
                        if (!underVideo) onYouTubeSubscribe?.let { subscribe ->
                            ControlButton(
                                icon = if (youtubeSubscribed) Icons.Default.NotificationsActive else Icons.Default.PersonAdd,
                                contentDescription = if (youtubeSubscribed) stringResource(R.string.onetube_label_subscribed) else stringResource(R.string.onetube_label_subscribe),
                                onClick = subscribe, downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        if (!isLivePlayback) onYouTubeDownload?.let { download ->
                            ControlButton(
                                icon = Icons.Default.Download,
                                contentDescription = stringResource(R.string.nutube_download),
                                onClick = download, downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        // Quality and speed sit with the YouTube actions, as SmartTube shows them.
                        onYouTubeQuality?.let { quality ->
                            ControlButton(
                                icon = Icons.Default.HighQuality,
                                contentDescription = stringResource(R.string.onetube_quality),
                                onClick = quality, downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        if (!isLivePlayback) {
                            ControlButton(
                                icon = Icons.Default.Speed,
                                contentDescription = stringResource(R.string.cd_playback_speed),
                                onClick = onShowSpeedDialog, downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        // Background audio and picture-in-picture, chosen for this video as in SmartTube.
                        if (!isLivePlayback) onYouTubeCarryOn?.let { carryOn ->
                            ControlButton(
                                icon = Icons.Default.Headphones,
                                contentDescription = stringResource(R.string.onetube_label_background_audio),
                                onClick = { carryOn(com.nuvio.tv.youtube.OneTubeBackground.CarryOn.AUDIO) },
                                downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                            ControlButton(
                                icon = Icons.Default.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.pip_title),
                                onClick = { carryOn(com.nuvio.tv.youtube.OneTubeBackground.CarryOn.WINDOW) },
                                downFocusRequester = youtubeDown, onFocused = onResetHideTimer
                            )
                        }
                        onYouTubeLoop?.let { loop ->
                            // Steps through Play Next, Repeat This Video and Stop After This Video, as SmartTube's does.
                            ControlButton(
                                icon = when (youtubeRepeat) {
                                    com.nuvio.tv.youtube.NuTubeRepeat.NEXT -> Icons.Default.Repeat
                                    com.nuvio.tv.youtube.NuTubeRepeat.ONE -> Icons.Default.RepeatOne
                                    com.nuvio.tv.youtube.NuTubeRepeat.STOP -> Icons.Default.StopCircle
                                },
                                contentDescription = stringResource(
                                    when (youtubeRepeat) {
                                        com.nuvio.tv.youtube.NuTubeRepeat.NEXT -> R.string.onetube_repeat_next
                                        com.nuvio.tv.youtube.NuTubeRepeat.ONE -> R.string.onetube_repeat_one
                                        com.nuvio.tv.youtube.NuTubeRepeat.STOP -> R.string.onetube_repeat_stop
                                    }
                                ),
                                onClick = loop, downFocusRequester = youtubeDown, onFocused = onResetHideTimer,
                                contentColor = if (youtubeRepeat == com.nuvio.tv.youtube.NuTubeRepeat.NEXT) Color.White else NuvioTheme.colors.Secondary
                            )
                        }
                        onYouTubeChat?.let { chat ->
                            ControlButton(
                                icon = Icons.Default.Forum,
                                contentDescription = if (youtubeChatOn) stringResource(R.string.onetube_label_chat_hide) else stringResource(R.string.onetube_label_chat_show),
                                onClick = chat, downFocusRequester = youtubeDown, onFocused = onResetHideTimer,
                                contentColor = if (youtubeChatOn) NuvioTheme.colors.Secondary else Color.White
                            )
                        }
                        // Hide this channel was hold-OK only; now a visible control too.
                        onYouTubeHideChannel?.let { hide ->
                            ControlButton(
                                // Crossed-out eye while hidden; open eye when shown. Press again to toggle.
                                icon = if (youtubeChannelHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (youtubeChannelHidden) stringResource(R.string.onetube_label_channel_show) else stringResource(R.string.onetube_label_channel_hide),
                                onClick = hide,
                                downFocusRequester = youtubeDown,
                                onFocused = onResetHideTimer
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
            }

            if (!isLivePlayback) {
                // Progress bar — always LTR regardless of locale
                DisposableEffect(Unit) {
                    onDispose { progressBarClearancePx = 0f }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    // Column: the host stacks the chapter title above the bar.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                val rootHeight = coordinates.findRootCoordinates().size.height
                                if (rootHeight > 0) {
                                    progressBarClearancePx =
                                        (rootHeight - coordinates.boundsInRoot().top + subtitleGapPx).coerceAtLeast(0f)
                                }
                            }
                    ) {
                        PlayerControlsProgressBarHost(
                            viewModel = viewModel,
                            chapters = uiState.chapters,
                            showChapterTitle = uiState.showChapterTitle,
                            focusRequester = progressBarFocusRequester,
                            upFocusRequester = if (showYouTubeButton) youtubeActionsFocusRequester else progressBarUpFocusRequester,
                            downFocusRequester = playPauseFocusRequester,
                            onUpKey = if (showYouTubeButton) null else onHideControls,
                            onFocused = onResetHideTimer,
                            onClick = onPlayPause
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (underVideo) NuvioTheme.spacing.xs else NuvioTheme.spacing.lg)) // Little room upright
            } else {
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))
            }

            // Control buttons row — always LTR regardless of locale
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    // Phone: with More open the buttons ran under the time and off the screen; they scroll instead
                    modifier = Modifier.then(if (rememberIsPhoneDevice()) Modifier.weight(1f, fill = false) else Modifier).mobileRowScroll(),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasEpisodeContext = uiState.currentSeason != null && uiState.currentEpisode != null
                    val hasSubtitleControl = uiState.subtitleTracks.isNotEmpty() || uiState.addonSubtitles.isNotEmpty()
                    val hasAudioControl = uiState.audioTracks.isNotEmpty()
                    val showNextEpisodeButton = uiState.nextEpisode?.hasAired == true &&
                        (uiState.postPlayMode as? PostPlayMode.AutoPlay)?.let {
                            !it.searching && it.countdownSec == null
                        } != false

                    val canPause = uiState.isPlaying || uiState.isExoBufferingWithPlayIntent
                    ControlButton(
                        icon = if (canPause) Icons.Default.Pause else Icons.Default.PlayArrow,
                        iconPainter = if (canPause) customPausePainter else customPlayPainter,
                        contentDescription = if (canPause) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                        onClick = onPlayPause,
                        focusRequester = playPauseFocusRequester,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )

                    if (showNextEpisodeButton) {
                        ControlButton(
                            icon = Icons.Default.SkipNext,
                            contentDescription = stringResource(R.string.next_episode_label),
                            onClick = onPlayNextEpisode,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasSubtitleControl) {
                        ControlButton(
                            icon = Icons.Default.ClosedCaption,
                            iconPainter = customSubtitlePainter,
                            contentDescription = stringResource(R.string.cd_subtitles),
                            onClick = onShowSubtitleDialog,
                            onLongClick = onToggleSubtitles,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasAudioControl) {
                        ControlButton(
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            iconPainter = customAudioPainter,
                            contentDescription = stringResource(R.string.cd_audio_tracks),
                            onClick = onShowAudioDialog,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (uiState.chapters.isNotEmpty() && !isLivePlayback) {
                        ControlButton(
                            icon = Icons.AutoMirrored.Filled.Toc,
                            contentDescription = stringResource(R.string.player_chapters),
                            onClick = onShowChaptersPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (!showYouTubeButton) // OneTube: a YouTube video has no other sources
                    ControlButton(
                        icon = Icons.Default.SwapHoriz,
                        iconPainter = customSourcePainter,
                        contentDescription = stringResource(R.string.cd_sources),
                        onClick = onShowSourcesPanel,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )

                    // In the main row: a disc's extras are easy to miss behind the more-actions button.
                    if (uiState.discTitles.size > 1 && uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER) {
                        ControlButton(
                            icon = Icons.Default.Album,
                            contentDescription = stringResource(R.string.player_disc_titles),
                            onClick = onShowDiscTitles,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasEpisodeContext) {
                        ControlButton(
                            icon = Icons.AutoMirrored.Filled.List,
                            iconPainter = customEpisodesPainter,
                            contentDescription = stringResource(R.string.cd_episodes),
                            onClick = onShowEpisodesPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (onShowPartyPanel != null) {
                        ControlButton(
                            icon = Icons.Rounded.Groups,
                            contentDescription = stringResource(R.string.party_title),
                            onClick = onShowPartyPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer,
                            contentColor = if (partyActive) NuvioTheme.colors.Secondary else Color.White
                        )
                    }

                    val moreDialogRtl = isRtlLayout()
                    AnimatedVisibility(
                        visible = uiState.showMoreDialog,
                        modifier = Modifier.focusProperties { if (!uiState.showMoreDialog) canFocus = false },
                        enter = slideInHorizontally(
                            animationSpec = tween(NuvioMotion.tokens.durations.fast),
                            initialOffsetX = { (it / 2).towardEnd(moreDialogRtl) }
                        ) + fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                        exit = slideOutHorizontally(
                            animationSpec = tween(160),
                            targetOffsetX = { (it / 2).towardEnd(moreDialogRtl) }
                        ) + fadeOut(animationSpec = tween(160))
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!showYouTubeButton) ControlButton( // nuTube shows Speed with its own buttons
                                icon = Icons.Default.Speed,
                                contentDescription = stringResource(R.string.cd_playback_speed),
                                onClick = {
                                    onShowSpeedDialog()
                                },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            ControlButton(
                                icon = Icons.Default.AspectRatio,
                                iconPainter = customAspectPainter,
                                contentDescription = stringResource(R.string.cd_aspect_ratio),
                                onClick = {
                                    onToggleAspectRatio()
                                },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            if (showYouTubeButton && !com.nuvio.tv.youtube.LocalNuTubeUpright.current) onYouTubeSavePlaylist?.let { savePlaylist ->
                                ControlButton(
                                    icon = Icons.Default.PlaylistAdd,
                                    contentDescription = stringResource(R.string.onetube_save_to_playlist),
                                    onClick = savePlaylist,
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                            // Manual zoom (width, height, position) on top of the aspect mode.
                            ControlButton(
                                icon = Icons.Default.ZoomIn,
                                contentDescription = stringResource(R.string.player_zoom_title),
                                onClick = onShowZoomDialog,
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            if (!showYouTubeButton) ControlButton( // nuTube plays on one engine: nothing to switch
                                icon = Icons.Default.SwapHoriz,
                                contentDescription = stringResource(R.string.cd_switch_player_engine),
                                onClick = { showEngineSwitchConfirm = true },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            onOpenInExternalPlayer?.let { openInExternalPlayer ->
                                ControlButton(
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.cd_open_external_player),
                                    onClick = openInExternalPlayer,
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                            ControlButton(
                                icon = Icons.Default.Info,
                                contentDescription = stringResource(R.string.cd_stream_info),
                                onClick = {
                                    onShowStreamInfo()
                                },
                                focusRequester = streamInfoFocusRequester,
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            if (!uiState.isServerStream && uiState.currentStreamUrl != null) {
                                ControlButton(
                                    icon = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.player_mark_link_not_working),
                                    // Asks first, so a stray press can't drop a working link.
                                    onClick = { showMarkDeadLinkConfirm = true },
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                            if (uiState.playbackIssueReportsEnabled) {
                                ReportControlButton(
                                    reportId = uiState.playbackIssueReportId,
                                    showReportId = reportCodeVisible,
                                    onClick = onReportPlaybackIssue,
                                    enabled = uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sending &&
                                        uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sent,
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                        }
                    }

                    ControlButton(
                        icon = if (uiState.showMoreDialog) {
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft
                        } else {
                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                        contentDescription = if (uiState.showMoreDialog) stringResource(R.string.cd_close_more_actions) else stringResource(R.string.cd_more_actions),
                        onClick = onToggleMoreActions,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )
                }

                // Right side - Time display only
                PlayerControlsTimeTextHost(viewModel = viewModel)
            }
            }
        }
    }

    if (showEngineSwitchConfirm) {
        val targetEngine = if (uiState.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER) {
            R.string.playback_engine_exoplayer
        } else {
            R.string.playback_engine_mvplayer
        }
        ConfirmDialog(
            title = stringResource(R.string.player_engine_switch_title, stringResource(targetEngine)),
            message = stringResource(R.string.player_engine_switch_message),
            confirmLabel = stringResource(R.string.action_switch),
            onConfirm = {
                showEngineSwitchConfirm = false
                onSwitchPlayerEngine()
            },
            onDismiss = { showEngineSwitchConfirm = false }
        )
    }

    if (showMarkDeadLinkConfirm) {
        com.nuvio.tv.ui.screens.party.ConfirmDialog(
            title = stringResource(R.string.player_mark_dead_title),
            message = stringResource(R.string.player_mark_dead_message),
            confirmLabel = stringResource(R.string.player_mark_dead_confirm),
            onConfirm = {
                showMarkDeadLinkConfirm = false
                viewModel.onEvent(PlayerEvent.OnCurrentLinkMarkedNotWorking)
            },
            onDismiss = { showMarkDeadLinkConfirm = false }
        )
    }
}
