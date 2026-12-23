@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.ui.components.skinControlRing
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Mic
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.nuvio.tv.domain.model.DiscoverRating
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverAnswers
import com.nuvio.tv.core.discover.DiscoverMood
import com.nuvio.tv.core.discover.DiscoverTime
import com.nuvio.tv.core.discover.DiscoverTune
import com.nuvio.tv.core.discover.DiscoverWatch
import com.nuvio.tv.core.discover.ask.AskFailure
import com.nuvio.tv.core.discover.discoverRegion
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsViewModel
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.discover.ask.AskInputBar
import com.nuvio.tv.ui.screens.discover.ask.failureText
import com.nuvio.tv.ui.screens.settings.DiscoverThumbsPage
import com.nuvio.tv.mobile.mobilePageScroll
import com.nuvio.tv.mobile.mobileScrollX
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.delay

private const val MIX_ART_SETTLE_MS = 250L
private const val FOCUS_MODIFIER_CAP = 256

/** The Mixes backdrop follows the focused tile once it has rested there, as the picks' hero does. */
@Composable
private fun settledMixArt(art: String?): String? {
    val shown = remember { mutableStateOf(art) }
    LaunchedEffect(art) {
        if (shown.value != null && art != null) delay(MIX_ART_SETTLE_MS)
        shown.value = art
    }
    return shown.value
}
private const val TAB_TASTE = "tab_taste"
private const val TAB_MOOD = "mood_"
private const val TAB_TUNE = "tune_"
private const val TAB_SURPRISE = "tab_surprise"
private const val TAB_FILTERS = "tab_filters"
private const val ASK_INPUT = "ask_input"
private const val CHOOSING_LENGTH = "length"
private const val CHOOSING_WHO = "who"
private const val CHOOSING_COUNTRY = "country"
private const val FOCUS_TRIES = 8
private const val WORD_MIXES = "word_mixes"
private const val WORD_COUNTRY = "word_country"
private val COMPACT_PAGE = 680.dp
private const val ROW_TILES = 4
private const val TASTE_ACROSS = 10
/** The strip of tiles along the bottom, as a part of the page's height. */
private const val STRIP_SHARE = .21f
private val MOBILE_STRIP = 112.dp
private val MOBILE_TASTE_TILE = 150.dp
private val MOBILE_TASTE_SLOT = 92.dp
private val TOP_CIRCLE = 36.dp
private val HERO_PLACE = BiasAlignment(-1f, 0f)

/** Room for the focus edge. Goes inside a scroll modifier, which clips, and comes off the padding outside it. */
internal val DiscoverFocusRoom = 20.dp
private val FOCUS_ROOM = DiscoverFocusRoom

/** Sentences to read at the small size, spaced like the episode card descriptions. */
@Composable
@ReadOnlyComposable
internal fun discoverReadingStyle() = MaterialTheme.typography.bodySmall.let { it.copy(lineHeight = it.fontSize * 1.5f) }

/** The page's boxes. */
@Composable
internal fun Modifier.discoverPanel(shape: Shape): Modifier =
    background(NuvioTheme.colors.BackgroundCard, shape)

@Composable
fun DiscoverScreen(
    onOpenTitle: (id: String, type: String) -> Unit,
    onOpenPicker: () -> Unit,
    onOpenPerson: (id: Int, name: String, crew: Boolean) -> Unit,
    onOpenSlice: (sliceId: String) -> Unit,
    onAsk: (() -> Unit)?,
    startOnTaste: Boolean = false,
    startOnMixes: Boolean = false,
    onPlayMix: (id: String) -> Unit = {},
    onOpenMix: (id: String) -> Unit = {},
    onMixOwn: (recipe: String?) -> Unit = {},
    viewModel: DiscoverViewModel = hiltViewModel(),
    posterOptions: PosterOptionsViewModel = hiltViewModel(),
    ratings: DiscoverRatingViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saved by viewModel.savedRows.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val activeId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val pictures by viewModel.profilePictures.collectAsStateWithLifecycle()
    val discoverProfile by ratings.profile.collectAsStateWithLifecycle()
    val requesters = remember { HashMap<String, FocusRequester>() }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    var showThumbs by rememberSaveable { mutableStateOf(false) }
    var chosenGenre by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmFresh by rememberSaveable { mutableStateOf(false) }
    var mixesOpen by rememberSaveable { mutableStateOf(startOnMixes) }
    var mixesOpened by remember { mutableStateOf(false) }
    if (mixesOpen) mixesOpened = true
    val readyModel = if (mixesOpened) hiltViewModel<DiscoverReadyMixesViewModel>() else null
    val readyState = readyModel?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(readyModel, state.answers.family, state.kids) { readyModel?.setFamily(state.answers.family || state.kids) }
    BackHandler(enabled = mixesOpen && !startOnMixes) { mixesOpen = false }
    var countryOpen by rememberSaveable { mutableStateOf(false) }
    val countryModel = hiltViewModel<DiscoverCountryViewModel>()
    val countryState by countryModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.answers.family, state.kids) { countryModel.setFamily(state.answers.family || state.kids) }
    LaunchedEffect(countryOpen) { if (countryOpen) countryModel.refresh() }
    LaunchedEffect(countryState.on) { if (!countryState.on) countryOpen = false }
    BackHandler(enabled = countryOpen) { countryOpen = false }
    // One modifier per key, kept: a new one on every pass would stop each word, tab and tile from skipping.
    val focusModifiers = remember { HashMap<String, Modifier>() }
    fun focus(key: String): Modifier = focusModifiers.getOrPut(key) {
        if (focusModifiers.size >= FOCUS_MODIFIER_CAP) focusModifiers.clear()
        Modifier
            .focusRequester(requesters.getOrPut(key) { FocusRequester() })
            .onFocusChanged { if (it.isFocused && viewModel.focusPending == null) viewModel.focusKey = key }
    }

    BackHandler(enabled = showThumbs) { showThumbs = false }
    BackHandler(enabled = !showThumbs && (state.surprise || state.moreLike != null || state.asking)) { viewModel.backToMoods() }
    // Each of these is left with Back (the handlers around here).
    com.nuvio.tv.mobile.MobileInnerPage((mixesOpen && !startOnMixes) || countryOpen || showThumbs || state.surprise || state.moreLike != null || state.asking || (!startOnTaste && state.tab == DiscoverTab.Taste))
    LaunchedEffect(state.askFailure) { if (state.askFailure == AskFailure.NO_KEY) onAsk?.invoke() }

    LaunchedEffect(Unit) {
        if (startOnTaste) {
            viewModel.focusKey = TAB_TASTE
            viewModel.focusTab(DiscoverTab.Taste)
        }
    }
    BackHandler(enabled = !showThumbs && !startOnTaste && state.tab == DiscoverTab.Taste && !state.surprise && state.moreLike == null && !state.asking) { viewModel.leaveTaste() }
    LaunchedEffect(state.surprise, state.moreLike != null, state.asking, state.pinFor, showThumbs, state.tab == DiscoverTab.Taste, mixesOpen, countryOpen) {
        if (state.pinFor != null || showThumbs || state.asking || mixesOpen || countryOpen) return@LaunchedEffect
        val first = if (state.surprise) DISCOVER_FOCUS_THREE_MORE else DISCOVER_FOCUS_FOR_YOU
        repeat(FOCUS_TRIES) {
            val target = requesters[viewModel.focusPending ?: viewModel.focusKey] ?: requesters[first]
            if (target?.requestFocusAfterFrames() == true) {
                viewModel.focusPending = null
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
        viewModel.focusPending = null
    }

    var tasteOpened by remember { mutableStateOf(false) }
    if (state.tab == DiscoverTab.Taste) tasteOpened = true
    val tasteModel = if (tasteOpened) hiltViewModel<DiscoverTasteViewModel>() else null
    val taste = tasteModel?.state?.collectAsStateWithLifecycle()?.value

    if (showThumbs && taste != null && tasteModel != null) {
        LaunchedEffect(taste.thumbs) { if (taste.thumbs == 0) showThumbs = false }
        Box(
            Modifier
                .fillMaxSize()
                .background(NuvioTheme.colors.Background)
                .padding(horizontal = com.nuvio.tv.mobile.discoverEdge(), vertical = com.nuvio.tv.mobile.discoverEdgeTall())
        ) {
            DiscoverThumbsPage(
                entries = taste.profile.ratings.values.sortedByDescending { it.ratedAt },
                onRate = { entry, chosen -> tasteModel.setRating(entry.title, chosen) }
            )
        }
        return
    }

    fun rate(pick: DiscoverPick, chosen: DiscoverRating?) =
        ratings.setRating(DiscoverTitle("tmdb:${pick.tmdbId}", if (pick.tv) "series" else "movie", pick.name, pick.poster), chosen)
    fun openPick(pick: DiscoverPick) = onOpenTitle("tmdb:${pick.tmdbId}", if (pick.tv) "series" else "movie")
    val onTaste = !mixesOpen && !countryOpen && state.tab == DiscoverTab.Taste && !state.surprise && state.moreLike == null
    if (state.pinFor == null) BoxWithConstraints(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) page@{
        val compact = maxHeight < COMPACT_PAGE
        val tallest = maxHeight * .31f
        // Mixes covers the whole page, so the picks backdrop under it is not drawn while it is open.
        if (!mixesOpen && !countryOpen) DiscoverBackdrop(
            picture = if (onTaste) taste?.summary?.backdrops?.firstOrNull() else state.hero?.pick?.backdrop,
            wide = onTaste
        )
        if (mixesOpen) Box(Modifier.matchParentSize().background(NuvioTheme.colors.Background)) {
            DiscoverBackdrop(settledMixArt(readyState?.focusedTile?.art))
        }
        if (countryOpen) Box(Modifier.matchParentSize().background(NuvioTheme.colors.Background)) {
            DiscoverBackdrop(settledMixArt(countryState.focusedTitle?.pick?.let { it.backdrop ?: it.poster }))
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = com.nuvio.tv.mobile.discoverEdge() - FOCUS_ROOM,
                    end = com.nuvio.tv.mobile.discoverEdge() - FOCUS_ROOM,
                    top = NuvioTheme.spacing.md
                )
        ) {
        val phone = com.nuvio.tv.mobile.rememberIsPhoneDevice()
        val cardScale = com.nuvio.tv.ui.components.pageCardScale()
        val stripHeight = (this@page.maxHeight * STRIP_SHARE * cardScale).let { if (phone) it.coerceAtLeast(MOBILE_STRIP) else it }
        // Just under a quarter of the row each, so rounding never pushes the fourth tile past the end.
        val mixTileHeight = if (phone) stripHeight else (discoverTileHeight(maxWidth, ROW_TILES) - .5.dp) * cardScale
        val tasteTileHeight = if (phone) MOBILE_TASTE_TILE else (discoverTileHeight(maxWidth, ROW_TILES) * cardScale).coerceAtMost(tallest)
        val tasteSlot = if (phone) MOBILE_TASTE_SLOT else (maxWidth - FOCUS_ROOM * 2 - NuvioTheme.spacing.lg * (TASTE_ACROSS - 1)) / TASTE_ACROSS
        val entry = { key: String -> requesters.getOrPut(key) { FocusRequester() } }
        val heroBox = Modifier.fillMaxWidth().padding(horizontal = FOCUS_ROOM, vertical = NuvioTheme.spacing.sm)
        // The same list instance while the tabs read the same, so the tab row can skip a rebuild.
        val builtTabs = discoverTabItems(state)
        val tabs = remember(builtTabs) { builtTabs }
        Column(Modifier.fillMaxSize()) {
            DiscoverTopRow(
                answers = state.answers,
                family = state.answers.family || state.kids,
                others = state.others,
                profiles = profiles,
                pictures = pictures,
                activeId = activeId,
                focus = ::focus,
                down = when {
                    onTaste -> null
                    mixesOpen -> readyState?.let { entry(discoverReadyTabKey(it)) }
                    countryOpen -> entry(discoverCountryTabKey(countryState))
                    state.asking -> entry(ASK_INPUT)
                    else -> (tabs.firstOrNull { it.selected } ?: tabs.firstOrNull())?.let { entry(it.key) }
                },
                onWatch = {
                    mixesOpen = false
                    countryOpen = false
                    // From Your Taste a word goes to its picks; pressed there again it doesn't switch itself off.
                    if (onTaste) viewModel.focusTab(DiscoverTab.ForYou)
                    if (!onTaste || state.answers.watch != it) viewModel.pressWatch(it)
                },
                onAsk = onAsk?.let {
                    {
                        mixesOpen = false
                        countryOpen = false
                        viewModel.openAsk()
                    }
                },
                asking = state.asking && !mixesOpen && !countryOpen,
                onLength = { choosing = CHOOSING_LENGTH },
                lengthOpen = choosing == CHOOSING_LENGTH,
                onTime = {
                    if (it != null) viewModel.pressTime(it)
                    choosing = null
                },
                onWho = { choosing = CHOOSING_WHO },
                onTaste = onTaste,
                onOpenTaste = {
                    mixesOpen = false
                    countryOpen = false
                    viewModel.focusTab(DiscoverTab.Taste)
                },
                mixesOn = mixesOpen,
                onMixes = {
                    countryOpen = false
                    mixesOpen = true
                },
                regional = countryState.on,
                countryOn = countryOpen,
                onCountry = {
                    mixesOpen = false
                    countryOpen = true
                }
            )
            if (mixesOpen && readyState != null && readyModel != null) {
                val play = { id: String -> readyModel.prepare(id) { onPlayMix(id) } }
                val open = { id: String -> readyModel.prepare(id) { onOpenMix(id) } }
                DiscoverReadyTabs(
                    state = readyState,
                    focus = ::focus,
                    entry = entry,
                    onTab = readyModel::focusTab,
                    onOwn = { onMixOwn(if (state.kids) com.nuvio.tv.core.discover.DiscoverMixRecipe(family = true).encode() else null) }
                )
                Box(heroBox.weight(1f), contentAlignment = HERO_PLACE) {
                    DiscoverReadyHero(readyState, ::focus, onPlay = play, onSave = readyModel::save, onAdjust = { onMixOwn(if (state.kids) com.nuvio.tv.core.discover.DiscoverMixRecipe.decode(it)?.copy(family = true)?.encode() ?: it else it) })
                }
                DiscoverReadyTiles(readyState, mixTileHeight, ::focus, entry, onFocusMix = readyModel::focusMix, onOpen = open)
                DiscoverReadyFirstFocus(readyState, viewModel.focusKey, entry)
            } else if (countryOpen) {
                val row = countryState.shownTab
                val title = countryState.focusedTitle
                DiscoverCountryTabs(countryState, ::focus, entry, onTab = countryModel::focusTab, changing = choosing == CHOOSING_COUNTRY, onChanging = { choosing = CHOOSING_COUNTRY.takeIf { _ -> it } }, onChoose = {
                    countryModel.choose(it)
                    choosing = null
                })
                Box(heroBox.weight(1f), contentAlignment = HERO_PLACE) {
                    if (row != null && title != null) {
                        val pick = title.pick
                        DiscoverHeroBlock(
                            shown = DiscoverShownPick(pick, countryState.details[pick.key], reason = discoverCountryWhy(row, title, countryState.country)),
                            logo = countryState.logos[pick.key],
                            compact = compact,
                            ratingsOn = discoverProfile.settings.ratingsEnabled,
                            rating = discoverProfile.rating("tmdb:${pick.tmdbId}"),
                            focus = ::focus,
                            controller = posterOptions.controller,
                            onOpen = { openPick(pick) },
                            onRate = { rate(pick, it) }
                        )
                    } else if (!countryState.loading) {
                        DiscoverPageMessage(
                            if (countryState.country.isBlank()) stringResource(R.string.discover_country_choose)
                            else stringResource(R.string.discover_country_empty, discoverCountryName(countryState.country)),
                            stringResource(R.string.discover_country_empty_sub)
                        )
                    }
                }
                DiscoverCountryTiles(
                    state = countryState,
                    tileHeight = stripHeight,
                    focus = ::focus,
                    entry = entry,
                    onFocusTitle = countryModel::focusTitle,
                    onOpen = { openPick(it.pick) },
                    onLongPress = { posterOptions.controller.show(it.pick.toPreview(), null) }
                )
                key(countryState.country) { DiscoverCountryFirstFocus(countryState, viewModel.focusKey, entry) }
            } else if (onTaste) {
                val hero: @Composable () -> Unit = { if (taste != null && tasteModel != null) DiscoverTasteHero(taste, ::focus, chosenGenre, onGenre = { chosenGenre = it }, onOpenSlice = onOpenSlice, onLeaveOut = tasteModel::leaveOut) }
                val bottom: @Composable () -> Unit = {
                    if (taste != null && tasteModel != null) DiscoverTasteBottom(
                        state = taste,
                        viewModel = tasteModel,
                        height = tasteTileHeight,
                        slot = tasteSlot,
                        focus = ::focus,
                        onOpenTitle = onOpenTitle,
                        onOpenPerson = onOpenPerson,
                        onThumbs = { showThumbs = true },
                        onStartFresh = { confirmFresh = true }
                    )
                }
                if (phone) Column(Modifier.weight(1f).mobilePageScroll()) {
                    Box(Modifier.padding(horizontal = FOCUS_ROOM)) { hero() }
                    Spacer(Modifier.height(NuvioTheme.spacing.xl))
                    bottom()
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = FOCUS_ROOM), contentAlignment = Alignment.TopStart) { hero() }
                    bottom()
                }
            } else {
                if (state.asking) Box(Modifier.fillMaxWidth().padding(horizontal = FOCUS_ROOM)) {
                    AskInputBar(onAsk = viewModel::ask, focusIn = entry(ASK_INPUT), down = entry(DISCOVER_FOCUS_FOR_YOU))
                }
                key(state.surprise, state.asking) {
                    DiscoverTabs(
                        items = tabs,
                        selected = tabs.firstOrNull { it.selected }?.let { entry(it.key) } ?: FocusRequester.Default,
                        entry = { entry(it.key) },
                        focus = ::focus,
                        onFocused = { item ->
                            if (!state.surprise && !state.asking) when {
                                item.key == DISCOVER_FOCUS_FOR_YOU -> viewModel.focusTab(DiscoverTab.ForYou)
                                item.key.startsWith(TAB_MOOD) -> moodOf(item.key)?.let { viewModel.focusTab(DiscoverTab.Feeling(it)) }
                            }
                        },
                        onClick = { item ->
                            when {
                                state.asking -> viewModel.backToMoods()
                                item.key == TAB_SURPRISE -> viewModel.surprise()
                                item.key == TAB_FILTERS -> onOpenPicker()
                                item.key == DISCOVER_FOCUS_THREE_MORE -> viewModel.threeMore()
                                item.key.startsWith(TAB_TUNE) -> DiscoverTune.entries.firstOrNull { it.code == item.key.removePrefix(TAB_TUNE) }?.let(viewModel::pressTune)
                            }
                        },
                        down = entry(DISCOVER_FOCUS_PLAY)
                    )
                }
                Box(heroBox.weight(1f), contentAlignment = HERO_PLACE) {
                    val hero = state.hero
                    when {
                        state.askBusy -> DiscoverPageMessage(stringResource(R.string.discover_question_thinking, stringResource(R.string.nav_discover)))
                        state.askFailure != null -> DiscoverPageMessage(stringResource(failureText(state.askFailure!!)))
                        state.nothing -> DiscoverPageMessage(stringResource(R.string.discover_nothing_fits), stringResource(R.string.discover_nothing_fits_sub))
                        hero != null -> DiscoverHeroBlock(
                            shown = hero,
                            logo = state.heroLogo,
                            compact = compact,
                            ratingsOn = discoverProfile.settings.ratingsEnabled,
                            rating = discoverProfile.rating("tmdb:${hero.pick.tmdbId}"),
                            focus = ::focus,
                            controller = posterOptions.controller,
                            onOpen = { openPick(hero.pick) },
                            onRate = { rate(hero.pick, it) },
                            kind = when {
                                state.moreLike != null -> stringResource(R.string.discover_more_like, state.moreLike!!)
                                state.surprise -> stringResource(R.string.discover_tile_surprise)
                                else -> null
                            }
                        )
                    }
                }
                DiscoverPickRow(state, saved, stripHeight, ::focus, entry, viewModel, ::openPick) { pick ->
                    posterOptions.controller.show(pick.toPreview(), null)
                }
            }
            Spacer(Modifier.height(NuvioTheme.spacing.sm))
        }
        }
    }

    if (tasteModel != null && taste != null) {
        DiscoverTasteDialogs(
            viewModel = tasteModel,
            thumbs = taste.thumbs,
            confirmFresh = confirmFresh,
            onCloseFresh = { confirmFresh = false },
            onFresh = { requesters[TAB_TASTE]?.let { runCatching { it.requestFocus() } } }
        )
    }

    if (state.pinFor == null && choosing == CHOOSING_WHO) {
        DiscoverWhoDialog(state, profiles, pictures, activeId, viewModel, onDismiss = { choosing = null })
    }

    val optionsState by posterOptions.controller.state.collectAsState()
    PosterOptionsHost(
        state = optionsState,
        controller = posterOptions.controller,
        onNavigateToDetail = { id, type, _ -> onOpenTitle(id, type) },
        onMoreLike = { item ->
            state.row.firstOrNull { "tmdb:${it.tmdbId}" == item.id }?.let { viewModel.moreLike(it) }
        }
    )

    state.pinFor?.let { profile ->
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            com.nuvio.tv.ui.screens.profile.ProfilePinOverlay(
                state = com.nuvio.tv.ui.screens.profile.ProfilePinOverlayState.Unlock(profile),
                isWorking = state.pinChecking,
                errorMessage = if (state.pinWrong) stringResource(R.string.account_error_incorrect_pin) else null,
                onClearError = viewModel::clearPinError,
                onDismiss = viewModel::dismissPin,
                onSubmit = viewModel::submitPin
            )
        }
    }
}

private fun moodOf(key: String) = DiscoverMood.entries.firstOrNull { it.code == key.removePrefix(TAB_MOOD) }

/** The height that makes [count] tiles fill the row exactly, each the same size. */
@Composable
private fun discoverTileHeight(rowWidth: Dp, count: Int): Dp =
    (rowWidth - FOCUS_ROOM * 2 - NuvioTheme.spacing.xl * (count - 1)) / count * 9f / 16f

@Composable
private fun discoverTabItems(state: DiscoverScreenState): List<DiscoverTabItem> {
    val answers = state.answers
    if (state.asking) return listOf(DiscoverTabItem(DISCOVER_FOCUS_FOR_YOU, stringResource(R.string.discover_for_you), false))
    if (state.surprise) {
        return buildList {
            add(DiscoverTabItem(DISCOVER_FOCUS_THREE_MORE, stringResource(R.string.discover_tune_more), false))
            DiscoverTune.entries.filter { it != DiscoverTune.FROM_COUNTRY }.forEach {
                add(DiscoverTabItem(TAB_TUNE + it.code, stringResource(it.labelRes), it in answers.tunes))
            }
            if (state.fromCountryOffered && answers.offersFromCountry) {
                add(
                    DiscoverTabItem(
                        TAB_TUNE + DiscoverTune.FROM_COUNTRY.code,
                        stringResource(R.string.discover_tune_from_country, discoverCountryName(discoverRegion())),
                        DiscoverTune.FROM_COUNTRY in answers.tunes
                    )
                )
            }
        }
    }
    val tab = state.tab
    return buildList {
        add(DiscoverTabItem(DISCOVER_FOCUS_FOR_YOU, stringResource(R.string.discover_for_you), tab == DiscoverTab.ForYou))
        state.moods().forEach { mood ->
            add(DiscoverTabItem(TAB_MOOD + mood.code, stringResource(mood.labelRes), tab == DiscoverTab.Feeling(mood)))
        }
        add(DiscoverTabItem(TAB_SURPRISE, stringResource(R.string.discover_tile_surprise), false, Icons.Default.AutoAwesome))
        add(DiscoverTabItem(TAB_FILTERS, stringResource(R.string.discover_more_filters), false, Icons.Default.Tune))
    }
}

/** The top of the page: what to watch as words, and everything else as round icons at the end. */
@Composable
internal fun DiscoverTopRow(
    answers: DiscoverAnswers,
    family: Boolean,
    others: Set<Int>,
    profiles: List<UserProfile>,
    pictures: Map<Int, String>,
    activeId: Int,
    focus: (String) -> Modifier,
    down: FocusRequester?,
    onWatch: (DiscoverWatch) -> Unit,
    onAsk: (() -> Unit)?,
    asking: Boolean,
    onLength: () -> Unit,
    lengthOpen: Boolean,
    onTime: (DiscoverTime?) -> Unit,
    onWho: () -> Unit,
    onTaste: Boolean,
    onOpenTaste: () -> Unit,
    mixesOn: Boolean,
    onMixes: () -> Unit,
    regional: Boolean,
    countryOn: Boolean,
    onCountry: () -> Unit
) {
    val upright = com.nuvio.tv.mobile.rememberIsMobileView()
    // The words begin where the row of moods below them does.
    val words: @Composable (Modifier) -> Unit = { slide ->
        Row(slide.padding(start = FOCUS_ROOM)) {
            DiscoverWatch.entries.forEach { watch ->
                DiscoverWord(
                    label = stringResource(watch.labelRes),
                    onClick = { onWatch(watch) },
                    modifier = focus("watch_${watch.code}"),
                    on = !mixesOn && !countryOn && !onTaste && answers.watch == watch
                )
                if (watch == DiscoverWatch.SERIES && com.nuvio.tv.domain.model.DiscoverMixes.available) {
                    DiscoverWord(stringResource(R.string.discover_premix_word), onMixes, focus(WORD_MIXES), on = mixesOn)
                }
            }
            if (regional) DiscoverWord(stringResource(R.string.discover_regional), onCountry, focus(WORD_COUNTRY), on = countryOn)
        }
    }
    val icons: @Composable () -> Unit = {
        Row(Modifier.padding(start = if (upright) 0.dp else NuvioTheme.spacing.md, end = FOCUS_ROOM), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            if (onAsk != null) {
                DiscoverCircle(stringResource(R.string.discover_or_just_ask), onAsk, focus("ask"), TOP_CIRCLE, on = asking, quiet = true) { DiscoverCircleIcon(Icons.Default.Mic) }
            }
            Box {
                DiscoverCircle(stringResource(answers.time.labelRes), onLength, focus("word_length"), TOP_CIRCLE, on = answers.time != DiscoverTime.ANY, quiet = true) {
                    DiscoverCircleIcon(Icons.Default.Schedule)
                }
                if (lengthOpen) DiscoverLengthDropDown(answers, onChoose = onTime, onDismiss = { onTime(null) })
            }
            DiscoverCircle(stringResource(R.string.discover_your_taste), onOpenTaste, focus(TAB_TASTE), TOP_CIRCLE, on = onTaste, quiet = true) { DiscoverCircleIcon(Icons.Default.Insights) }
            val joined = profiles.filter { it.id in others }
            val active = profiles.firstOrNull { it.id == activeId }
            DiscoverCircle(
                label = when (discoverWhoLabel(joined.size, family)) {
                    DiscoverWhoLabel.JUST_ME -> stringResource(R.string.discover_just_me)
                    DiscoverWhoLabel.FAMILY -> stringResource(R.string.discover_family_night)
                    DiscoverWhoLabel.WITH_ONE -> stringResource(R.string.discover_who_and, joined.first().name)
                    DiscoverWhoLabel.COUNT -> stringResource(R.string.discover_who_count, joined.size + 1)
                },
                onClick = onWho,
                modifier = focus("word_who"),
                size = TOP_CIRCLE,
                on = joined.isNotEmpty() || family,
                quiet = true
            ) {
                if (joined.isNotEmpty() || family || active == null) DiscoverCircleIcon(Icons.Default.Groups)
                else ProfileAvatarCircle(active.name, active.avatarColorHex, size = TOP_CIRCLE - NuvioTheme.spacing.sm, avatarImageUrl = pictures[active.id])
            }
        }
    }
    val exits = Modifier.discoverRowExit(down = down)
    if (upright) com.nuvio.tv.mobile.MobileTopLine(exits, buttons = icons) { words(Modifier) }
    else Row(exits.fillMaxWidth()) {
        Box(Modifier.weight(1f)) { words(Modifier.horizontalScroll(rememberScrollState())) }
        icons()
    }
}

/** What the page says in place of a title. */
@Composable
private fun DiscoverPageMessage(text: String, more: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        more?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary) }
    }
}

@Composable
private fun DiscoverPickRow(
    state: DiscoverScreenState,
    saved: Set<String>,
    height: Dp,
    focus: (String) -> Modifier,
    entry: (String) -> FocusRequester,
    viewModel: DiscoverViewModel,
    onOpen: (DiscoverPick) -> Unit,
    onLongPress: (DiscoverPick) -> Unit
) {
    key(state.rowTurn) {
        DiscoverStrip(height, up = entry(DISCOVER_FOCUS_PLAY), first = state.row.firstOrNull()?.let { entry("pick_${it.key}") }) {
            items(state.row, key = { it.key }) { pick ->
                DiscoverPosterTile(
                    picture = pick.poster ?: pick.backdrop,
                    title = pick.name,
                    height = height,
                    onClick = { onOpen(pick) },
                    onLongClick = { onLongPress(pick) },
                    onFocused = { viewModel.focusPick(pick) },
                    modifier = Modifier.focusProperties { canFocus = !state.rowLoading }.then(focus("pick_${pick.key}"))
                )
            }
            if (state.canSave && state.row.isNotEmpty()) {
                item(key = "save") {
                    DiscoverPosterTile(
                        picture = null,
                        title = stringResource(if (state.answers.encode() in saved) R.string.discover_saved_row else R.string.discover_save_row),
                        height = height,
                        onClick = viewModel::toggleSaved,
                        onFocused = {},
                        modifier = focus("save")
                    )
                }
            }
        }
    }
}

internal fun DiscoverPick.toPreview() = MetaPreview(
    id = "tmdb:$tmdbId",
    type = if (tv) ContentType.SERIES else ContentType.MOVIE,
    rawType = if (tv) "series" else "movie",
    name = name,
    poster = poster,
    posterShape = PosterShape.POSTER,
    background = backdrop,
    logo = null,
    description = overview,
    releaseInfo = released?.take(4),
    released = released,
    imdbRating = rating,
    voteCount = votes,
    genres = emptyList()
)

@Composable
internal fun DiscoverPageTitle(
    subtitle: String,
    inset: Dp = FOCUS_ROOM,
    subtitleLines: Int = 1,
    end: @Composable RowScope.() -> Unit = {}
) {
    if (com.nuvio.tv.mobile.rememberIsMobileView()) { // Upright, the buttons go on a line of their own
        Column(Modifier.fillMaxWidth().padding(horizontal = inset), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                Icon(Icons.Default.Explore, null, Modifier.size(28.dp), tint = NuvioTheme.colors.Secondary)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleLarge.copy(textDirection = subtitle.contentTextDirection()),
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(Modifier.mobileScrollX(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), content = end)
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = inset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Icon(Icons.Default.Explore, null, Modifier.size(28.dp), tint = NuvioTheme.colors.Secondary)
        Text(stringResource(R.string.nav_discover), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, modifier = Modifier.alignByBaseline())
        Text(
            text = subtitle,
            style = MaterialTheme.typography.titleMedium.copy(textDirection = subtitle.contentTextDirection()),
            color = NuvioTheme.colors.TextSecondary,
            maxLines = subtitleLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).alignByBaseline()
        )
        end()
    }
}

/**
 * Left and Right stay inside: the end of a row is the end, wherever something else happens to sit further along.
 * Up and Down go to [up] and [down] when given and on screen, not to whatever is nearest.
 */
internal fun Modifier.discoverRowBounds(up: FocusRequester? = null, down: FocusRequester? = null): Modifier = discoverRowExit(up, down, bounded = true)

/** [discoverRowBounds] without the ends: Left and Right leave the row as usual. */
internal fun Modifier.discoverRowExit(up: FocusRequester? = null, down: FocusRequester? = null, bounded: Boolean = false): Modifier = focusProperties {
    onExit = {
        when (requestedFocusDirection) {
            FocusDirection.Left, FocusDirection.Right -> if (bounded) cancelFocusChange()
            FocusDirection.Up -> up?.tryRequestFocus()
            FocusDirection.Down -> down?.tryRequestFocus()
        }
    }
}.focusGroup()

@Composable
internal fun DiscoverQuestion(label: String, bounded: Boolean = true, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        FlowRow(
            modifier = if (bounded) Modifier.discoverRowBounds() else Modifier,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) { chips() }
    }
}

/** One chip. Being on never changes its size, so nothing around it moves. */
@Composable
internal fun DiscoverChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    primary: Boolean = false,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    trailing: (@Composable (focused: Boolean) -> Unit)? = null
) {
    val secondary = NuvioTheme.colors.Secondary
    var focused by remember { mutableStateOf(false) }
    val press = { if (enabled) onClick() }
    val chip = modifier
        .onFocusChanged { focused = it.isFocused }
        .alpha(if (enabled) 1f else .45f)
    val shape = RoundedCornerShape(NuvioTheme.radii.full)
    Button(
        onClick = press,
        modifier = chip,
        shape = ButtonDefaults.shape(shape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        colors = ButtonDefaults.colors(
            containerColor = when {
                primary -> secondary
                on -> NuvioTheme.colors.FocusBackground
                else -> NuvioTheme.colors.BackgroundCard
            },
            focusedContainerColor = NuvioTheme.colors.TextPrimary,
            contentColor = if (primary) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
            focusedContentColor = NuvioTheme.colors.Background
        ),
        border = ButtonDefaults.border(
            border = if (on) Border(androidx.compose.foundation.BorderStroke(1.dp, secondary), shape = shape) else Border.None,
            focusedBorder = Border(skinControlRing(NuvioTheme.spacing.xxs, filled = primary), shape = shape)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    ) {
        DiscoverChipContent(label, icon, MaterialTheme.typography.labelLarge)
        trailing?.let {
            Spacer(Modifier.width(8.dp))
            it(focused)
        }
    }
}

@Composable
private fun DiscoverChipContent(label: String, icon: (@Composable () -> Unit)?, style: androidx.compose.ui.text.TextStyle) {
    if (icon != null) {
        icon()
        Spacer(Modifier.width(8.dp))
    }
    Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
