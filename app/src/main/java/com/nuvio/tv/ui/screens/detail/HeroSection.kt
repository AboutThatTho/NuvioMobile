package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.ui.components.nuvioTileRing
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.components.skinControlShape
import com.nuvio.tv.mobile.MOBILE_DETAIL_NAME_ROOM
import com.nuvio.tv.mobile.MobileDetailHero
import com.nuvio.tv.mobile.mobileActions
import com.nuvio.tv.mobile.mobileDetailPictureHeight
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.core.util.formatRuntimeMinutes
import com.nuvio.tv.ui.theme.NuvioMotion

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.isSeriesWithWatchableEpisodes
import com.nuvio.tv.domain.model.isWatchedAsOneItem
import com.nuvio.tv.ui.components.ImdbRatingSourceLabel
import com.nuvio.tv.ui.components.MDBListRatingsRow
import com.nuvio.tv.ui.components.SynopsisDescription
import com.nuvio.tv.ui.components.ButtonNameLine
import com.nuvio.tv.ui.components.ButtonNames
import com.nuvio.tv.ui.components.LocalButtonNames
import com.nuvio.tv.ui.components.showsName
import androidx.compose.runtime.CompositionLocalProvider
import com.nuvio.tv.ui.components.artwork.artworkContainerColor
import com.nuvio.tv.ui.components.artwork.artworkGlass
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.painter.Painter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.ui.util.keepLtr
import com.nuvio.tv.ui.util.localizedGenreLabel
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import com.nuvio.tv.ui.components.DarkLogos
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.spokenMore
import java.util.Locale

private const val MAX_VISIBLE_HERO_GENRES = 6
/** Room for the first button's focus ring and growth inside the scrolling row. */
private val ACTION_ROW_FOCUS_ROOM = 12.dp

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroContentSection(
    meta: Meta,
    sourceLine: SourceLine? = null,
    nextEpisode: Video?,
    nextToWatch: NextToWatch?,
    onPlayClick: () -> Unit,
    isPlayEnabled: Boolean = true,
    onPlayLongPress: (() -> Unit)? = null,
    /** Opens the full source list, for when Play picks a source by itself. */
    onSourcesClick: (() -> Unit)? = null,
    onDownloadMovie: (() -> Unit)? = null,
    isInLibrary: Boolean,
    onToggleLibrary: () -> Unit,
    onLibraryLongPress: () -> Unit,
    isMovieWatched: Boolean,
    isMovieWatchedPending: Boolean,
    onToggleMovieWatched: () -> Unit,
    ratingState: TrackingRatingState = TrackingRatingState(),
    onRateClick: () -> Unit = {},
    /** The id the page was opened with, which Discover may have kept the rating under. */
    openedWithId: String? = null,
    trailerAvailable: Boolean = false,
    onTrailerClick: () -> Unit = {},
    showRandomEpisodeButton: Boolean = false,
    episodeShuffle: com.nuvio.tv.domain.model.EpisodeShuffleSettings = com.nuvio.tv.domain.model.EpisodeShuffleSettings(),
    onRandomEpisodeClick: () -> Unit = {},
    /** With other orders to pick from, the Shuffle button is Playback Order and opens a menu of them, Shuffle included. */
    playbackOrders: PlaybackOrders = PlaybackOrders(),
    onPlaybackOrder: (com.nuvio.tv.domain.model.EpisodeOrder?) -> Unit = {},
    hideLogoDuringTrailer: Boolean = false,
    mdbListRatings: MDBListRatings? = null,
    mdbListRatingOrder: List<String> = com.nuvio.tv.domain.model.MDBListSettings.DEFAULT_RATING_ORDER,
    hideMetaInfoImdb: Boolean = false,
    tmdbRating: Float? = null,
    showFullReleaseDate: Boolean = true,
    isTrailerPlaying: Boolean = false,
    playButtonFocusRequester: FocusRequester? = null,
    restorePlayFocusToken: Int = 0,
    onHeroActionFocused: () -> Unit = {},
    onPlayFocusRestored: () -> Unit = {},
    onShowFullDescription: () -> Unit = {},
    onTruncationChanged: (Boolean) -> Unit = {}
) {
    val hasOrders = playbackOrders.orders.isNotEmpty()
    var choosingOrder by remember { mutableStateOf(false) }
    if (choosingOrder) PlaybackOrderMenu(playbackOrders, episodeShuffle.enabled, onPlaybackOrder, onRandomEpisodeClick) { choosingOrder = false }
    val context = LocalContext.current
    val isSeriesApi = remember(meta.apiType) {
        meta.apiType.equals("series", ignoreCase = true) || meta.apiType.equals("tv", ignoreCase = true)
    }
    val canToggleWatched = remember(meta) {
        meta.isWatchedAsOneItem() || meta.isSeriesWithWatchableEpisodes()
    }
    val logoModel =remember(context, meta.logo) {
        meta.logo?.let { logo ->
            ImageRequest.Builder(context)
                .data(logo)
                .crossfade(true)
                .build()
        }
    }
    var logoLoadFailed by remember(meta.logo) { mutableStateOf(DarkLogos.known(meta.logo)) }
    val shouldShowLogo =
        !meta.logo.isNullOrBlank() &&
            !logoLoadFailed
    val libraryAddPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.library_add_plus)
    val trailerPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.trailer_play_button)
    val strCreator = stringResource(R.string.hero_creator)
    val strDirector = stringResource(R.string.hero_director)
    val strWriter = stringResource(R.string.hero_writer)
    val creditLine = remember(meta.director, meta.writer, isSeriesApi) {
        val directorLine = meta.director.takeIf { it.isNotEmpty() }?.joinToString(", ")
        val writerLine = meta.writer.takeIf { it.isNotEmpty() }?.joinToString(", ")
        when {
            !directorLine.isNullOrBlank() -> {
                if (isSeriesApi) strCreator.format(directorLine) else strDirector.format(directorLine)
            }
            !writerLine.isNullOrBlank() -> strWriter.format(writerLine)
            else -> null
        }
    }

    // When the logo is hidden for the trailer it stays in layout (so nothing jumps) and the
    // whole block slides down and fades together. Leaving the trailer snaps back instantly.
    val hideForTrailer = isTrailerPlaying && hideLogoDuringTrailer
    val hideSlideOffset by animateDpAsState(
        targetValue = if (hideForTrailer) 140.dp else 0.dp,
        animationSpec = if (hideForTrailer) tween(600) else snap(),
        label = "heroHideSlide" // theme-check: ok: animation debug label
    )
    val logoHideAlpha by animateFloatAsState(
        targetValue = if (hideForTrailer) 0f else 1f,
        animationSpec = if (hideForTrailer) tween(NuvioMotion.tokens.durations.overlay) else snap(),
        label = "logoHideAlpha" // theme-check: ok: animation debug label
    )
    // Animate logo properties for trailer mode
    val logoHeight by animateDpAsState(
        targetValue = if (isTrailerPlaying && !hideLogoDuringTrailer) 60.dp else 100.dp,
        animationSpec = tween(600),
        label = "logoHeight"
    )
    val logoBottomPadding by animateDpAsState(
        targetValue = if (isTrailerPlaying && !hideLogoDuringTrailer) NuvioTheme.spacing.xl else NuvioTheme.spacing.lg,
        animationSpec = tween(600),
        label = "logoPadding"
    )
    val logoMaxWidth by animateFloatAsState(
        targetValue = if (isTrailerPlaying && !hideLogoDuringTrailer) 0.25f else 0.4f,
        animationSpec = tween(600),
        label = "logoWidth"
    )
    // During a trailer the hero fills the screen so the logo sits at the bottom
    // on screens taller than the hero (lower-density TV boxes).
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val mobileHero = com.nuvio.tv.mobile.rememberIsMobileView() // Fork
    val mobilePicture = mobileDetailPictureHeight()
    // A phone's hero starts at the foot of the picture and is as tall as what's in it.
    val mobileTop by animateDpAsState(
        targetValue = if (mobileHero && !isTrailerPlaying) mobilePicture - MOBILE_DETAIL_NAME_ROOM else 0.dp,
        animationSpec = tween(600),
        label = "heroMobileTop" // theme-check: ok: animation debug label
    )
    val heroHeight by animateDpAsState(
        targetValue = if (isTrailerPlaying) maxOf(540.dp, screenHeight) else if (mobileHero) mobilePicture else 540.dp,
        animationSpec = tween(600),
        label = "heroHeight"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (mobileHero) Modifier.heightIn(min = heroHeight).padding(top = mobileTop) else Modifier.height(heroHeight)),
        verticalArrangement = Arrangement.Bottom
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = hideSlideOffset.toPx() }
                .animateContentSize(
                    animationSpec = tween(600)
                )
                .padding(start = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp), end = com.nuvio.tv.mobile.mobileDp(NuvioTheme.spacing.xxxl, 16.dp), bottom = NuvioTheme.spacing.lg),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = if (mobileHero) Alignment.CenterHorizontally else Alignment.Start // Logo and genres centred on a phone
        ) {
            // Logo/Title — always visible during trailer, animates size
            if (shouldShowLogo) {
                AsyncImage(
                    model = logoModel,
                    contentDescription = meta.name,
                    onError = { logoLoadFailed = true },
                    onSuccess = { if (DarkLogos.check(meta.logo, it.result.image)) logoLoadFailed = true },
                    modifier = Modifier
                        .height(logoHeight)
                        .fillMaxWidth(if (mobileHero) 0.7f else logoMaxWidth)
                        .padding(bottom = logoBottomPadding)
                        .graphicsLayer { alpha = logoHideAlpha },
                    contentScale = ContentScale.Fit,
                    alignment = if (mobileHero) Alignment.Center else Alignment.CenterStart
                )
            } else {
                // Text title hides entirely during trailer
                AnimatedVisibility(
                    visible = !isTrailerPlaying,
                    enter = fadeIn(tween(NuvioMotion.tokens.durations.overlay)),
                    exit = fadeOut(tween(NuvioMotion.tokens.durations.overlay))
                ) {
                    Text(
                        text = meta.name,
                        style = MaterialTheme.typography.displayMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        textAlign = if (mobileHero) androidx.compose.ui.text.style.TextAlign.Center else null,
                        modifier = Modifier.spokenHeading().padding(bottom = NuvioTheme.spacing.sm)
                    )
                }
            }

            // Everything below the logo fades out during trailer
            AnimatedVisibility(
                visible = isTrailerPlaying && !hideLogoDuringTrailer,
                enter = fadeIn(tween(600)),
                exit = fadeOut(tween(300))
            ) {
                Text(
                    text = stringResource(R.string.hero_press_back_trailer),
                    style = MaterialTheme.typography.labelMedium.copy(shadow = com.nuvio.tv.ui.screens.player.OverPicture),
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.sm)
                )
            }

            // Everything below the logo fades out during trailer
            AnimatedVisibility(
                visible = !isTrailerPlaying,
                enter = EnterTransition.None,
                exit = ExitTransition.None
            ) {
                val actionsAlpha by transition.animateFloat(
                    transitionSpec = { tween(NuvioMotion.tokens.durations.overlay) },
                    label = "heroActionsAlpha" // theme-check: ok: animation debug label
                ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
                val shown = Modifier.graphicsLayer {
                    alpha = actionsAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                if (mobileHero) MobileDetailHero(
                    meta = meta, facts = remember(meta, showFullReleaseDate) { heroFacts(context, meta, showFullReleaseDate) },
                    ratings = mdbListRatings ?: MDBListRatings(imdb = meta.imdbRating?.toDouble().takeIf { !hideMetaInfoImdb }, tmdb = tmdbRating?.toDouble()), ratingOrder = mdbListRatingOrder,
                    actions = mobileActions(
                        meta, openedWithId, isInLibrary, onToggleLibrary, onLibraryLongPress, canToggleWatched, isMovieWatched, isMovieWatchedPending, onToggleMovieWatched,
                        ratingState, onRateClick, onTrailerClick.takeIf { trailerAvailable }, onDownloadMovie, (if (hasOrders) ({ choosingOrder = true }) else onRandomEpisodeClick).takeIf { showRandomEpisodeButton }, episodeShuffle.enabled,
                        orders = playbackOrders, onSources = onSourcesClick
                    ),
                    sourceLine = sourceLine, onShowFullDescription = onShowFullDescription, onTruncationChanged = onTruncationChanged, modifier = shown
                ) {
                    PlayButton(
                        modifier = Modifier.fillMaxWidth(), text = if (isPlayEnabled) nextToWatch?.displayText else stringResource(R.string.playback_unavailable), enabled = isPlayEnabled,
                        onClick = onPlayClick, onLongPress = onPlayLongPress, focusRequester = playButtonFocusRequester, restoreFocusToken = restorePlayFocusToken,
                        onFocusRestored = { onHeroActionFocused(); onPlayFocusRestored() }
                    )
                } else Column(modifier = shown) {
                    val actionScroll = rememberScrollState()
                    val names = remember { ButtonNames() }
                    CompositionLocalProvider(LocalButtonNames provides names) { Row(
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        // A long Play or many buttons can run past the screen's edge.
                        modifier = Modifier
                            .offset(x = -ACTION_ROW_FOCUS_ROOM)
                            .rowEdgeFade(actionScroll, ACTION_ROW_FOCUS_ROOM)
                            .horizontalScroll(actionScroll)
                            .padding(horizontal = ACTION_ROW_FOCUS_ROOM)
                    ) {
                        PlayButton(
                            text = if (isPlayEnabled) nextToWatch?.displayText else stringResource(R.string.playback_unavailable),
                            enabled = isPlayEnabled,
                            onClick = onPlayClick,
                            onLongPress = onPlayLongPress,
                            focusRequester = playButtonFocusRequester,
                            restoreFocusToken = restorePlayFocusToken,
                            onFocusRestored = {
                                onHeroActionFocused()
                                onPlayFocusRestored()
                            }
                        )

                        onSourcesClick?.let {
                            ActionIconButton(
                                icon = Icons.AutoMirrored.Filled.List,
                                contentDescription = stringResource(R.string.cd_sources),
                                onClick = it,
                                onFocused = onHeroActionFocused
                            )
                        }

                        onDownloadMovie?.let {
                            ActionIconButton(
                                icon = Icons.Default.GetApp,
                                contentDescription = stringResource(R.string.home_action_download_movie),
                                onClick = it,
                                onFocused = onHeroActionFocused
                            )
                        }

                        ActionIconButton(
                            icon = if (isInLibrary) Icons.Default.Bookmark else null,
                            painter = if (!isInLibrary) {
                                libraryAddPainter
                            } else {
                                null
                            },
                            contentDescription = if (isInLibrary) stringResource(R.string.hero_remove_from_library) else stringResource(R.string.hero_add_to_library),
                            onClick = onToggleLibrary,
                            onLongPress = onLibraryLongPress,
                            onFocused = onHeroActionFocused
                        )

                        // The bell puts it on your Calendar (new episodes on Home).
                        com.nuvio.tv.livetv.calendar.rememberCalendarBell(meta)?.let { bell ->
                            ActionIconButton(
                                icon = if (bell.on) Icons.Default.NotificationsActive
                                else Icons.Default.NotificationsNone,
                                contentDescription = if (bell.on) stringResource(R.string.iptv_calendar_menu_bell_off) else stringResource(R.string.detail_ring_bell_long),
                                name = stringResource(if (bell.on) R.string.iptv_calendar_menu_bell_off else R.string.iptv_bar_bell),
                                onClick = bell.toggle,
                                selected = bell.on,
                                selectedContainerColor = Color.White,
                                selectedContentColor = Color.Black,
                                onFocused = onHeroActionFocused
                            )
                        }

                        if (canToggleWatched) {
                            ActionIconButton(
                                icon = if (isMovieWatched) {
                                    Icons.Default.Visibility
                                } else {
                                    Icons.Default.VisibilityOff
                                },
                                contentDescription = if (isMovieWatched) {
                                    stringResource(R.string.hero_mark_unwatched)
                                } else {
                                    stringResource(R.string.hero_mark_watched)
                                },
                                onClick = onToggleMovieWatched,
                                enabled = !isMovieWatchedPending,
                                selected = isMovieWatched,
                                toggleable = true,
                                selectedContainerColor = Color.White,
                                selectedContentColor = Color.Black,
                                onFocused = onHeroActionFocused
                            )
                        }

                        // One Rate button: a score out of 10, on the tracker that keeps the ratings or else in Nuvio. Discover's thumb follows it.
                        val kept = rememberDetailRate(DiscoverTitle(meta.id, meta.apiType, meta.name, meta.poster), openedWithId)
                        ratingState.orKept(kept)?.let { state ->
                            RatingActionButton(
                                rating = state.rating,
                                thumb = kept?.rating,
                                onClick = onRateClick,
                                onFocused = onHeroActionFocused
                            )
                        }

                        if (trailerAvailable) {
                            ActionIconButtonPainter(
                                painter = trailerPainter,
                                contentDescription = stringResource(R.string.hero_play_trailer),
                                onClick = onTrailerClick,
                                onFocused = onHeroActionFocused
                            )
                        }

                        if (showRandomEpisodeButton) {
                            if (hasOrders) MenuButton({ choosingOrder = true }) { place, open ->
                                ActionIconButton(
                                    modifier = place,
                                    icon = Icons.Default.FormatListNumbered,
                                    contentDescription = stringResource(R.string.playback_order_title),
                                    onClick = open,
                                    selected = episodeShuffle.enabled || playbackOrders.chosenId != null,
                                    onFocused = onHeroActionFocused
                                )
                            } else ActionIconButton(
                                icon = Icons.Default.Casino,
                                contentDescription = stringResource(
                                    if (episodeShuffle.enabled) R.string.shuffle_stop else R.string.random_episode_title
                                ),
                                onClick = onRandomEpisodeClick,
                                selected = episodeShuffle.enabled,
                                onFocused = onHeroActionFocused
                            )
                        }
                    } }

                    ButtonNameLine(names, Modifier.padding(vertical = NuvioTheme.spacing.sm))

                    // When the next episode airs (and Record, when it's in your guide).
                    com.nuvio.tv.livetv.calendar.CalendarNextLine(meta = meta, onFocused = onHeroActionFocused)

                    // Director/Writer line above description
                    if (!creditLine.isNullOrBlank()) {
                        Text(
                            text = creditLine,
                            style = MaterialTheme.typography.labelLarge.copy(
                                textDirection = creditLine.contentTextDirection()
                            ),
                            color = NuvioTheme.extendedColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.6f)
                        )
                        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
                    }

                    if (mdbListRatings?.isEmpty() == false) {
                        MDBListRatingsRow(ratings = mdbListRatings, order = mdbListRatingOrder)
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // Search before Play's pick (Arc's source line), above the description.
                    sourceLine?.let { SourceLineRow(it) }

                    meta.description?.let { description ->
                        SynopsisDescription(
                            description = description,
                            onShowFullDescription = onShowFullDescription,
                            upFocusRequester = playButtonFocusRequester,
                            onFocused = onHeroActionFocused,
                            onTruncationChanged = onTruncationChanged,
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .padding(bottom = NuvioTheme.spacing.md)
                        )
                    }

                    MetaInfoRow(
                        meta = meta,
                        hideImdbRating = hideMetaInfoImdb,
                        showFullReleaseDate = showFullReleaseDate,
                        tmdbRating = tmdbRating
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun PlayButton(
    text: String?,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    restoreFocusToken: Int = 0,
    onFocusRestored: () -> Unit = {}
) {
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()
    val playFallbackLabel = stringResource(R.string.hero_play)

    LaunchedEffect(restoreFocusToken) {
        if (restoreFocusToken > 0 && focusRequester != null) {
            focusRequester.requestFocusAfterFrames()
        }
    }
    val playPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.ic_player_play)

    Button(
        enabled = enabled,
        onClick = {
            if (longPressTriggered) {
                longPressTriggered = false
            } else {
                onClick()
            }
        },
        modifier = modifier
            .mobileTap(onClick = { if (enabled) onClick() }, onLongPress = onLongPress) // A finger tap in the mobile view
            .spokenMore(onLongPress)
            .then(if (enabled) Modifier else Modifier.artworkGlass(tint = Color.Transparent))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused) {
                    onFocusRestored()
                }
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0 && isSelectKey(native.keyCode)) {
                    longPressTriggered = false
                }
                if (enabled && onLongPress != null && native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        longPressTriggered = true
                        if (native.repeatCount == 0) onLongPress()
                        return@onPreviewKeyEvent true
                    }
                }
                if (enabled && onLongPress != null &&
                    longPressKeyTracker.handle(native, ::isSelectKey) {
                        longPressTriggered = true
                        onLongPress()
                    }
                ) {
                    if (native.action == AndroidKeyEvent.ACTION_UP) {
                        longPressTriggered = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (native.action == AndroidKeyEvent.ACTION_UP && longPressTriggered) {
                    if (isSelectOrMenuKey(native.keyCode)) {
                        longPressTriggered = false
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .focusProperties { up = FocusRequester.Cancel }
            .then(
                if (text == null) {
                    Modifier.semantics { this.contentDescription = playFallbackLabel }
                } else {
                    Modifier
                }
            ),
        colors = ButtonDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.White,
            focusedContainerColor = androidx.compose.ui.graphics.Color.White,
            contentColor = androidx.compose.ui.graphics.Color.Black,
            focusedContentColor = androidx.compose.ui.graphics.Color.Black
        ),
        shape = ButtonDefaults.shape(
            shape = skinControlShape()
        ),
        border = ButtonDefaults.border(
            focusedBorder = nuvioTileRing(skinControlShape())
        ),
        scale = ButtonDefaults.scale(focusedScale = if (com.nuvio.tv.mobile.rememberIsMobileView()) 1f else NuvioTheme.skin.parts.buttonLift), // No grow past the screen on a phone
        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xl, vertical = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (com.nuvio.tv.mobile.rememberIsMobileView()) Arrangement.spacedBy(NuvioTheme.spacing.sm, Alignment.CenterHorizontally) else Arrangement.spacedBy(NuvioTheme.spacing.sm),
            modifier = (if (com.nuvio.tv.mobile.rememberIsMobileView()) Modifier.fillMaxWidth() else Modifier).animateContentSize(
                animationSpec = tween(
                    durationMillis = NuvioMotion.tokens.durations.fast,
                    easing = NuvioMotion.tokens.easings.standard
                )
            )
        ) {
            Icon(
                painter = playPainter,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            AnimatedVisibility(
                visible = text != null,
                enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.quick))
            ) {
                Text(
                    text = text ?: "",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun ActionIconButtonPainter(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    enabled: Boolean = true
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .showsName(contentDescription)
            .size(NuvioTheme.spacing.xxxl)
            .mobileTap(onClick = { if (enabled) onClick() }) // A finger tap in the mobile view
            .artworkGlass()
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .focusProperties { up = FocusRequester.Cancel },
        colors = IconButtonDefaults.colors(
            containerColor = artworkContainerColor(),
            focusedContainerColor = heroActionFocusFill(),
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContentColor = heroActionFocusInk()
        ),
        border = IconButtonDefaults.border(
            focusedBorder = heroActionRing()
        ),
        shape = IconButtonDefaults.shape(shape = skinControlShape()),
        scale = IconButtonDefaults.scale(focusedScale = NuvioTheme.skin.parts.buttonLift)
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun ActionIconButton(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    painter: Painter? = null,
    contentDescription: String,
    /** What shows under it while it is highlighted. */
    name: String = contentDescription,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    // When true this icon button is a state toggle (watched/unwatched) and announces itself as
    // such; the library add/remove button is a plain action and leaves this off.
    toggleable: Boolean = false,
    selectedContainerColor: Color = Color(0xFF7CFF9B),
    selectedContentColor: Color = Color.Black,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null
) {
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()

    IconButton(
        onClick = {
            if (longPressTriggered) {
                longPressTriggered = false
            } else {
                onClick()
            }
        },
        enabled = enabled,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .showsName(name)
            .size(NuvioTheme.spacing.xxxl)
            .mobileTap(onClick = { if (enabled) onClick() }, onLongPress = onLongPress) // A finger tap in the mobile view
            .spokenMore(onLongPress)
            .then(if (selected) Modifier else Modifier.artworkGlass())
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0 && isSelectKey(native.keyCode)) {
                    longPressTriggered = false
                }
                if (onLongPress != null && native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        longPressTriggered = true
                        if (native.repeatCount == 0) onLongPress()
                        return@onPreviewKeyEvent true
                    }
                }
                if (onLongPress != null &&
                    longPressKeyTracker.handle(native, ::isSelectKey) {
                        longPressTriggered = true
                        onLongPress()
                    }
                ) {
                    if (native.action == AndroidKeyEvent.ACTION_UP) {
                        longPressTriggered = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (native.action == AndroidKeyEvent.ACTION_UP && longPressTriggered) {
                    if (isSelectOrMenuKey(native.keyCode)) {
                        longPressTriggered = false
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .focusProperties { up = FocusRequester.Cancel }
            .semantics {
                if (toggleable) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                }
            },
        colors = IconButtonDefaults.colors(
            containerColor = if (selected) selectedContainerColor else artworkContainerColor(),
            focusedContainerColor = heroActionFocusFill(),
            contentColor = if (selected) selectedContentColor else NuvioTheme.colors.TextPrimary,
            focusedContentColor = heroActionFocusInk()
        ),
        border = IconButtonDefaults.border(
            focusedBorder = heroActionRing()
        ),
        shape = IconButtonDefaults.shape(shape = skinControlShape()),
        scale = IconButtonDefaults.scale(focusedScale = NuvioTheme.skin.parts.buttonLift)
    ) {
        when {
            painter != null -> Icon(
                painter = painter,
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp)
            )
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(NuvioTheme.spacing.xl)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MetaInfoRow(
    meta: Meta,
    hideImdbRating: Boolean,
    showFullReleaseDate: Boolean = true,
    tmdbRating: Float? = null
) {
    val context = LocalContext.current
    val genresText = remember(meta.genres) {
        meta.genres
            .take(MAX_VISIBLE_HERO_GENRES)
            .joinToString(" • ") { localizedGenreLabel(context, it) }
    }
    val runtimeText = remember(meta.runtime) { meta.runtime?.let { formatRuntime(it) } }
    val yearText = remember(meta.releaseInfo, meta.released, meta.type, showFullReleaseDate) { heroYear(meta, showFullReleaseDate) }
    val imdbRating = if (hideImdbRating) null else meta.imdbRating
    val reserveImdbRatingHeight = meta.imdbRating != null
    val shouldShowImdbRating = imdbRating != null
    val shouldShowTmdbRating = tmdbRating != null
    val tmdbModel = remember(context) {
        ImageRequest.Builder(context)
            .data(com.nuvio.tv.R.raw.mdblist_tmdb)
            .build()
    }
    val ageRatingBadge = remember(meta.ageRating) {
        meta.ageRating?.trim()?.takeIf { it.isNotBlank() }
    }
    val isSeries = meta.type == ContentType.SERIES || meta.type == ContentType.TV
    val strStatusEnded = stringResource(if (isSeries) R.string.series_status_ended else R.string.movie_status_ended)
    val strStatusContinuing = stringResource(if (isSeries) R.string.series_status_continuing else R.string.movie_status_continuing)
    val strStatusCurrent = stringResource(if (isSeries) R.string.series_status_current else R.string.movie_status_current)
    val strStatusCancelled = stringResource(if (isSeries) R.string.series_status_cancelled else R.string.movie_status_cancelled)
    val strStatusReleased = stringResource(if (isSeries) R.string.series_status_released else R.string.movie_status_released)
    val strStatusPlanned = stringResource(if (isSeries) R.string.series_status_planned else R.string.movie_status_planned)
    val strStatusRumored = stringResource(if (isSeries) R.string.series_status_rumored else R.string.movie_status_rumored)
    val strStatusInProduction = stringResource(if (isSeries) R.string.series_status_in_production else R.string.movie_status_in_production)
    val strStatusPostProduction = stringResource(if (isSeries) R.string.series_status_post_production else R.string.movie_status_post_production)
    val statusBadge = remember(meta.status, isSeries, strStatusEnded) { // The word too: another app language
        when (meta.status?.trim()?.lowercase()) {
            "ended" -> strStatusEnded.uppercase()
            "continuing", "returning series" -> strStatusContinuing.uppercase()
            "current" -> strStatusCurrent.uppercase()
            "cancelled", "canceled" -> strStatusCancelled.uppercase()
            "released" -> strStatusReleased.uppercase()
            "planned" -> strStatusPlanned.uppercase()
            "rumored" -> strStatusRumored.uppercase()
            "in production" -> strStatusInProduction.uppercase()
            "post production" -> strStatusPostProduction.uppercase()
            else -> meta.status?.trim()?.takeIf { it.isNotBlank() }?.uppercase()
        }
    }
    Log.d("HeroBadge", "name=${meta.name} ageRating=${meta.ageRating} status=${meta.status} ageRatingBadge=$ageRatingBadge statusBadge=$statusBadge")
    val secondaryItems = remember(runtimeText, meta.country, meta.language) {
        buildList<String> {
            runtimeText?.takeIf { it.isNotBlank() }?.let { add(it) }
            meta.country?.trim()?.takeIf { it.isNotBlank() }?.let { add(normalizeCountryLabel(it)) }
            meta.language?.trim()?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        // Primary row: Genres, Release, Ratings
        Row(
            modifier = if (reserveImdbRatingHeight) Modifier.height(30.dp) else Modifier,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (meta.genres.isNotEmpty()) {
                Text(
                    text = genresText,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelLarge,
                    color = NuvioTheme.extendedColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (yearText != null || shouldShowImdbRating || shouldShowTmdbRating) {
                    MetaInfoDivider()
                }
            }

            yearText?.let { year ->
                Text(
                    text = year,
                    style = MaterialTheme.typography.labelLarge,
                    color = NuvioTheme.extendedColors.textSecondary
                )
                if (shouldShowImdbRating || shouldShowTmdbRating) {
                    MetaInfoDivider()
                }
            }

            imdbRating?.let { rating ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
                ) {
                    ImdbRatingSourceLabel(
                        logoModifier = Modifier.size(30.dp),
                        textStyle = MaterialTheme.typography.labelLarge,
                        textColor = NuvioTheme.extendedColors.textSecondary
                    )
                    val ratingText = remember(rating) { String.format("%.1f", rating) }
                    Text(
                        text = ratingText,
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.extendedColors.textSecondary
                    )
                }
            }

            tmdbRating?.let { rating ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
                ) {
                    AsyncImage(
                        model = tmdbModel,
                        contentDescription = null,
                        modifier = Modifier.size(NuvioTheme.spacing.xl),
                        contentScale = ContentScale.Fit
                    )
                    val ratingText = remember(rating) { (rating * 10).toInt().toString() }
                    Text(
                        text = ratingText,
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.extendedColors.textSecondary
                    )
                }
            }
        }

        // Secondary row: Runtime, Age Rating, Status, Country, Language
        if (ageRatingBadge != null || statusBadge != null || secondaryItems.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (ageRatingBadge != null && statusBadge != null) {
                    CombinedMetaBadge(
                        leftText = ageRatingBadge,
                        leftColor = NuvioTheme.colors.TextSecondary,
                        rightText = statusBadge,
                        rightColor = NuvioTheme.colors.TextPrimary
                    )
                } else {
                    ageRatingBadge?.let { badge ->
                        HeroMetaBadge(text = badge)
                    }
                    statusBadge?.let { badge ->
                        HeroMetaBadge(
                            text = badge,
                            contentColor = NuvioTheme.colors.TextPrimary
                        )
                    }
                }
                if ((ageRatingBadge != null || statusBadge != null) && secondaryItems.isNotEmpty()) {
                    MetaInfoDivider()
                }
                secondaryItems.forEachIndexed { index, value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium,
                        color = NuvioTheme.colors.TextPrimary
                    )
                    if (index < secondaryItems.lastIndex) {
                        MetaInfoDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetaBadge(
    text: String,
    contentColor: Color = NuvioTheme.colors.TextSecondary
) {
    Box(
        modifier = Modifier
            .border(
                border = BorderStroke(NuvioTheme.spacing.hairline, contentColor.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(NuvioTheme.skin.parts.badgeCorner)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun CombinedMetaBadge(
    leftText: String,
    leftColor: Color = NuvioTheme.colors.TextSecondary,
    rightText: String,
    rightColor: Color = NuvioTheme.colors.TextPrimary
) {
    val dividerColor = leftColor.copy(alpha = 0.55f)
    Row(
        modifier = Modifier
            .border(
                border = BorderStroke(NuvioTheme.spacing.hairline, dividerColor),
                shape = RoundedCornerShape(NuvioTheme.skin.parts.badgeCorner)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Text(
            text = leftText,
            style = MaterialTheme.typography.labelMedium,
            color = leftColor,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .width(NuvioTheme.spacing.hairline)
                .height(NuvioTheme.spacing.md)
                .background(dividerColor)
        )
        Text(
            text = rightText,
            style = MaterialTheme.typography.labelMedium,
            color = rightColor,
            maxLines = 1
        )
    }
}

private fun normalizeCountryLabel(raw: String): String {
    val displayLocale = Locale.getDefault()
    return raw
        .split(",")
        .joinToString(", ") { part ->
            val code = part.trim()
            if (code.matches(Regex("[A-Za-z]{2}"))) {
                Locale("", code).getDisplayCountry(displayLocale).takeIf { it.isNotBlank() } ?: code
            } else {
                code
            }
        }
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}

private fun isSelectOrMenuKey(keyCode: Int): Boolean {
    return isSelectKey(keyCode) || keyCode == AndroidKeyEvent.KEYCODE_MENU
}


/** When it came out: a film's whole date with [fullDate], otherwise the year or years. */
private fun heroYear(meta: Meta, fullDate: Boolean): String? = meta.released?.takeIf { fullDate && meta.type == ContentType.MOVIE }
    ?.let { runCatching { java.time.OffsetDateTime.parse(it).toLocalDate() }.getOrNull() }
    ?.let { val locale = Locale.getDefault(); java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMMy"), locale).format(java.util.Date(it.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())) }
    ?: formatYearRange(meta.releaseInfo)

/** A phone's one line about a title: its genre, when it came out, how long it is and who it is for. */
private fun heroFacts(context: android.content.Context, meta: Meta, fullDate: Boolean): List<String> = listOfNotNull(
    meta.genres.firstOrNull()?.let { localizedGenreLabel(context, it) }, heroYear(meta, fullDate), meta.runtime?.let(::formatRuntime), meta.ageRating?.trim()
).filter { it.isNotBlank() }

private fun formatYearRange(releaseInfo: String?): String? {
    if (releaseInfo.isNullOrBlank()) return null
    return releaseInfo.trim().keepLtr() // "2008-2013", not the other way round, in Arabic and Hebrew
}

/**
 * Null when the runtime is zero or unparseable-as-positive.
 *
 * TMDB answers with runtime 0, not null, for a title whose length it does not know yet, so
 * every branch below could reach the end with a total of zero and render a literal "0m" in the
 * metadata row. The caller already drops a null.
 */
private fun formatRuntime(runtime: String): String? {
    val trimmed = runtime.trim()
    // Already in "Xh Ym" or "Xh" format
    if (trimmed.contains('h') || trimmed.contains('m')) {
        val hours = Regex("(\\d+)\\s*h").find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val mins = Regex("(\\d+)\\s*m").find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        formatRuntimeMinutes(hours * 60 + mins)?.let { return it }
    }
    // "H:MM" or "HH:MM" format
    if (trimmed.contains(':')) {
        val parts = trimmed.split(':')
        val hours = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val mins = parts.getOrNull(1)?.toIntOrNull() ?: 0
        formatRuntimeMinutes(hours * 60 + mins)?.let { return it }
    }
    // Plain number (minutes)
    val minutes = trimmed.filter { it.isDigit() }.toIntOrNull() ?: return runtime
    return formatRuntimeMinutes(minutes)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MetaInfoDivider() {
    Text(
        text = "•",
        style = MaterialTheme.typography.labelLarge,
        color = NuvioTheme.extendedColors.textTertiary
    )
}
