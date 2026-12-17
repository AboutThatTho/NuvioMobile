package com.nuvio.tv.youtube

import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import com.nuvio.tv.ui.util.tryRequestFocus
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuvio.tv.R
import kotlin.math.abs
import kotlinx.coroutines.delay

internal val YtRed = OneTubeColors.Red
internal val CardBg = OneTubeColors.Card
/** Small edge margin for the page. The side menu's own room comes from LocalForkPageInset. */
private val YouTubeEdgeInset = 28.dp

/**
 * The YouTube page: its own section in the side menu, laid out like the YouTube app: feeds along
 * the top, then rows or a grid. Videos play in Nuvio's own player via [onPlay]; nothing here feeds
 * Home or Continue Watching.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YouTubeScreen(
    onPlay: (YtPlayable) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: YouTubeViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val error by viewModel.error.collectAsState()
    val cardMenu by viewModel.menu.collectAsState()

    // YouTube changes its recommendations over time. A TV app can stay in memory for days, so
    // reload a stale feed when the app comes back instead of showing the same rows forever.
    val lifecycleOwner = LocalLifecycleOwner.current
    val accountViewModel: YouTubeAccountViewModel = hiltViewModel()
    DisposableEffect(lifecycleOwner, accountViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshIfStale()
                accountViewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Coming back to OneTube from another tab should refresh it too, if it has gone stale.
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    // Once a feed has loaded, warm its first video so the first click doesn't wait for a cold start.
    LaunchedEffect(state.tab, state.loading) {
        if (!state.loading) viewModel.prefetchFirstFeedVideo()
    }

    var query by remember { mutableStateOf("") }
    // OneTube sits slightly smaller than the rest of the app; the section scaling above the
    // NavHost applies that now, so this is already the page's final density.
    val contentDensity = LocalDensity.current

    // Signing in happens on this page: the code shows here and the tab reloads when it's approved.
    val account by accountViewModel.state.collectAsState()
    var signInStarted by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    var suggestionsOpen by remember { mutableStateOf(false) }
    val suggestions by viewModel.suggestions.collectAsState()
    val firstSuggestion = remember { FocusRequester() }
    // Search stays a magnifier until it's opened, so the header isn't dominated by a text box.
    var searchExpanded by remember { mutableStateOf(false) }
    var searchEditing by remember { mutableStateOf(false) }
    var collapseToSearchIcon by remember { mutableStateOf(false) }
    // Scrolling down through the cards collapses the header and tab strip so more cards fit.
    var headerHidden by remember { mutableStateOf(false) }
    var headerHideSuppressedUntil by remember { mutableLongStateOf(0L) }
    var focusHeaderAfterBack by remember { mutableStateOf(false) }
    val selectedTabFocus = remember { FocusRequester() }
    val searchIconFocus = remember { FocusRequester() }
    // Down from any tab should land on the first video card, not whichever card happens
    // to sit underneath that tab.
    val firstCardFocus = remember { FocusRequester() }
    var feedScrollToTopTick by remember { mutableIntStateOf(0) }
    val focusFeedFromTabs = {
        if (state.rows.isNotEmpty() || state.grid.isNotEmpty()) feedScrollToTopTick++
    }
    val tabsDownFocus = if (state.rows.isNotEmpty() || state.grid.isNotEmpty()) firstCardFocus else null
    // Down from the header should land on the tab you're actually on, not whichever tab
    // happens to sit underneath the search icon.
    val headerDownFocus = if (state.subTitle == null) selectedTabFocus else null
    // Kept outside the collapsing band so the tab strip doesn't jump back to the start when the
    // header is shown again.
    val tabScrollState = rememberScrollState()
    // Keep focused tabs where they are when they're already fully visible. The default
    // bring-into-view spec centres them, which used to scroll Home off-screen just for pressing
    // Up on the first card.
    val tabDensity = contentDensity
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val tabBringIntoViewSpec = remember(tabDensity, defaultBringIntoViewSpec) {
        val margin = with(tabDensity) { 8.dp.toPx() }
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : BringIntoViewSpec {
            override val scrollAnimationSpec = defaultBringIntoViewSpec.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (containerSize <= 0f) return 0f
                val end = offset + abs(size)
                return when {
                    offset < margin -> offset - margin
                    end > containerSize - margin -> end - (containerSize - margin)
                    else -> 0f
                }
            }
        }
    }

    // The tabs you've left on in Settings. Read each time you come to the page.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val tabs = remember { YouTubeSettings.visibleTabs(appContext) }
    var pinnedPlaylists by remember { mutableStateOf(YouTubeSettings.pinnedPlaylists(appContext)) }
    // Pinning or unpinning happens in the card menu; refresh the row when that closes.
    LaunchedEffect(cardMenu) {
        if (cardMenu == null) pinnedPlaylists = YouTubeSettings.pinnedPlaylists(appContext)
    }
    LaunchedEffect(tabs) {
        // A tab you've since turned off can't stay open.
        if (state.tab !in tabs) viewModel.selectTab(tabs.first())
    }
    LaunchedEffect(account.signedIn) {
        if (signInStarted && account.signedIn) {
            signInStarted = false
            viewModel.selectTab(state.tab)
        }
    }
    com.nuvio.tv.launcher.OneTubeAutoSignIn( // Signed out, the sign-in card shows straight away
        needed = account.checked && !account.signedIn && !state.signedIn && !state.loading && state.subTitle == null &&
            account.code == null && (state.tab.needsSignIn || (state.tab == YtTab.HOME && state.isEmpty)),
        code = account.code, failed = account.error != null
    ) { signInStarted = true; accountViewModel.startSignIn() }
    // The page can open before the account is known; once it turns out you're signed in, load your feed.
    LaunchedEffect(account.checked, account.signedIn) {
        if (account.checked && account.signedIn && !state.signedIn) viewModel.selectTab(state.tab)
    }
    // A sign-in that YouTube's account list didn't answer keeps the token but not the name yet.
    var nameRefreshTried by remember { mutableStateOf(false) }
    LaunchedEffect(account.checked, account.signedIn, account.accountName) {
        if (account.checked && account.signedIn && account.accountName == null && !nameRefreshTried) {
            nameRefreshTried = true
            accountViewModel.refreshAccountInfo()
        }
    }
    // An error from a card action is useful for a moment, then it should get out of the way.
    LaunchedEffect(error) {
        if (error != null) {
            delay(6000)
            viewModel.clearError()
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val sidebarExpanded = com.nuvio.tv.LocalSidebarExpanded.current
    val openNuvioSidebar = com.nuvio.tv.LocalOpenSidebar.current
    // Room for the side menu only while it is showing, plus a small edge margin. This keeps
    // the first poster clear of the rail without leaving black bands when the menu is hidden.
    val pageStartInset = com.nuvio.tv.LocalForkPageInset.current + YouTubeEdgeInset
    val pageEndInset = YouTubeEdgeInset

    // Leaving the search behind (another tab, a card, settings) should put the magnifier back,
    // not leave a text box sitting in the header of the next page.
    fun collapseSearch() {
        keyboard?.hide()
        suggestionsOpen = false
        searchEditing = false
        searchExpanded = false
        query = ""
    }

    // After the search box closes, the remote's highlight goes back to the magnifier.
    LaunchedEffect(collapseToSearchIcon) {
        if (collapseToSearchIcon) {
            runCatching { searchIconFocus.requestFocus() }
            collapseToSearchIcon = false
        }
    }

    // Back goes up from a channel, playlist or search before it leaves the page.
    BackHandler(enabled = state.subTitle == null && !showAccounts && !suggestionsOpen && !sidebarExpanded) { openNuvioSidebar() }
    BackHandler(enabled = state.subTitle != null) {
        viewModel.back()
        // Put focus back on the tab strip so Down can enter the restored feed. Without this,
        // focus stayed on the removed channel/playlist page and the remote seemed stuck.
        headerHidden = false
        focusHeaderAfterBack = true
    }
    BackHandler(enabled = showAccounts) { showAccounts = false }
    BackHandler(enabled = suggestionsOpen) { suggestionsOpen = false }
    BackHandler(
        enabled = headerHidden && state.subTitle == null && !showAccounts &&
            !suggestionsOpen && !sidebarExpanded
    ) {
        headerHidden = false
        headerHideSuppressedUntil = android.os.SystemClock.elapsedRealtime() + 700L
        focusHeaderAfterBack = true
    }

    LaunchedEffect(focusHeaderAfterBack, headerHidden) {
        if (focusHeaderAfterBack && !headerHidden) {
            // The header expands with an animation, so the selected tab may not be placed on
            // the first frame. Keep asking across a few frames until focus actually lands.
            repeat(8) {
                delay(30)
                if (selectedTabFocus.tryRequestFocus()) {
                    focusHeaderAfterBack = false
                    return@LaunchedEffect
                }
            }
            focusHeaderAfterBack = false
        }
    }

    CompositionLocalProvider(LocalDensity provides contentDensity) {
    Column(Modifier.fillMaxSize().padding(start = pageStartInset, end = pageEndInset, top = 16.dp)) {
        // The header and tab strip share one collapsing band, so the cards get the full screen
        // height while browsing and the whole header comes back on one press.
        AnimatedVisibility(
            visible = !headerHidden,
            enter = expandVertically(tween(220)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(120))
        ) {
            Column {
                Box(Modifier.fillMaxWidth().height(64.dp)) {
                    // Clock on the far left, when it's on in Settings.
                    if (YouTubeSettings.showClock(appContext) && !com.nuvio.tv.mobile.rememberIsMobileView()) { // No clock on a phone
                        HeaderClock(Modifier.align(Alignment.CenterStart))
                    }
                    // The page name sits dead centre, whatever is either side.
                    Row(
                        Modifier
                            .align(if (com.nuvio.tv.mobile.rememberIsMobileView()) Alignment.CenterStart else Alignment.Center) // At the start on a phone
                            .widthIn(max = if (searchExpanded) 220.dp else 320.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val subTitle = state.subTitle
                        if (subTitle == null) {
                            Image(
                                painterResource(R.drawable.nutube_wordmark),
                                contentDescription = stringResource(R.string.onetube_settings_onetube),
                                modifier = Modifier.height(36.dp)
                            )
                        } else {
                            Text(
                                subTitle,
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    // Search, settings and the account, together at the end.
                    Row(
                        Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!searchExpanded) {
                            // Reloads this page now, with the newest uploads from the subscriptions.
                            // Down goes to the tab you're on, like the other header buttons (it fell to the nearest tab, News).
                            IconChip(Icons.Default.Refresh, stringResource(R.string.onetube_refresh), downFocusRequester = headerDownFocus) {
                                viewModel.refreshNow()
                            }
                            IconChip(
                                Icons.Default.Search,
                                stringResource(R.string.onetube_search),
                                searchIconFocus,
                                downFocusRequester = headerDownFocus
                            ) {
                                searchExpanded = true
                                // Open straight into typing: the field takes focus and the
                                // keyboard comes up without an extra OK press.
                                searchEditing = true
                            }
                        } else {
                            // The box is selected like any other item on the page (it's just something the arrows land on),
                            // and only starts taking text, with the keyboard, once OK is pressed on it.
                            var boxFocused by remember { mutableStateOf(false) }
                            var boxHadFocus by remember { mutableStateOf(false) }
                            var textPlaced by remember { mutableStateOf(false) }
                            // The field gets a focus-lost callback as it enters composition. Only
                            // leave typing mode after it has actually held focus and then lost it.
                            var hadTextFocus by remember { mutableStateOf(false) }
                            val textFocus = remember { FocusRequester() }
                            val clearFocus = remember { FocusRequester() }
                            LaunchedEffect(searchEditing, textPlaced) {
                                if (searchEditing && textPlaced) {
                                    // Focus restoration after the search icon disappears can land on the
                                    // account chip. Keep asking for the field across a few frames until
                                    // it actually owns focus.
                                    repeat(6) {
                                        delay(30)
                                        if (textFocus.tryRequestFocus()) {
                                            keyboard?.show()
                                            return@LaunchedEffect
                                        }
                                    }
                                    keyboard?.show()
                                }
                            }
                            // Back out of the search: the keyboard goes, the suggestions close, and the
                            // magnifier takes its place again. The query is kept for the next time it opens.
                            BackHandler {
                                keyboard?.hide()
                                suggestionsOpen = false
                                searchEditing = false
                                searchExpanded = false
                                query = ""
                                collapseToSearchIcon = true
                            }
                            Box(
                                Modifier
                                    .width(280.dp)
                                    .focusRequester(searchIconFocus)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(CardBg)
                                    .border(2.dp, if (boxFocused || searchEditing) Color.White else Color.Transparent, RoundedCornerShape(24.dp))
                                    // Down from the box goes into the suggestions when they're showing.
                                    .focusProperties {
                                        if (query.isNotEmpty()) right = clearFocus
                                        if (suggestionsOpen && suggestions.isNotEmpty()) down = firstSuggestion
                                        else if (headerDownFocus != null) down = headerDownFocus
                                    }
                                    .onFocusChanged { focusState ->
                                        boxFocused = focusState.isFocused
                                        // Moving focus out to the page (not down into a visible
                                        // suggestion list) means the search is done: collapse it.
                                        if (boxHadFocus && !focusState.hasFocus &&
                                            !(suggestionsOpen && suggestions.isNotEmpty())
                                        ) {
                                            searchEditing = false
                                            searchExpanded = false
                                        }
                                        boxHadFocus = focusState.hasFocus
                                    }
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null
                                    ) { searchEditing = true }
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BasicTextField(
                                        value = query,
                                        onValueChange = {
                                            query = it
                                            viewModel.suggest(it)
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                                        cursorBrush = SolidColor(Color.White),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = {
                                            // Close the keyboard and move on to the results.
                                            keyboard?.hide()
                                            suggestionsOpen = false
                                            searchEditing = false
                                            focusManager.moveFocus(FocusDirection.Down)
                                            viewModel.search(query)
                                            query = ""
                                        }),
                                        modifier = Modifier
                                            .weight(1f)
                                            .onPlaced { textPlaced = true }
                                            .focusRequester(textFocus)
                                            // Only while typing: the arrows never land inside the text field by themselves.
                                            .focusProperties {
                                                canFocus = searchEditing
                                                if (suggestionsOpen && suggestions.isNotEmpty()) {
                                                    down = firstSuggestion
                                                } else if (headerDownFocus != null) {
                                                    down = headerDownFocus
                                                }
                                            }
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    hadTextFocus = true
                                                    suggestionsOpen = true
                                                    viewModel.suggest(query)
                                                } else if (hadTextFocus && searchEditing) {
                                                    // Focus left the box (down into the suggestions, say): done typing.
                                                    hadTextFocus = false
                                                    searchEditing = false
                                                    // With no suggestion list to browse, the arrows have moved on to the
                                                    // page itself, so put the magnifier back instead of leaving the box open.
                                                    if (!(suggestionsOpen && suggestions.isNotEmpty())) {
                                                        searchExpanded = false
                                                    }
                                                }
                                            },
                                        decorationBox = { inner ->
                                            if (query.isEmpty()) Text(stringResource(R.string.onetube_search_hint), color = Color.Gray, fontSize = 18.sp)
                                            inner()
                                        }
                                    )
                                    if (query.isNotEmpty()) {
                                        var clearFocused by remember { mutableStateOf(false) }
                                        Box(
                                            Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (clearFocused) Color.White.copy(alpha = 0.16f)
                                                    else Color.Transparent
                                                )
                                                .focusRequester(clearFocus)
                                                .onFocusChanged { clearFocused = it.isFocused }
                                                .clickable {
                                                    query = ""
                                                    viewModel.suggest("")
                                                    if (searchEditing) {
                                                        runCatching { textFocus.requestFocus() }
                                                    } else {
                                                        runCatching { searchIconFocus.requestFocus() }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = stringResource(R.string.onetube_clear_search),
                                                tint = if (clearFocused) Color.White else Color.Gray,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        IconChip(
                            Icons.Default.Settings,
                            stringResource(R.string.onetube_settings_title),
                            downFocusRequester = headerDownFocus
                        ) {
                            collapseSearch()
                            onOpenSettings()
                        }
                        // While the search box is open it takes the room the account chip would
                        // use, so the centred title never collides with the controls.
                        if (!searchExpanded) {
                            AccountChip(
                                label = when {
                                    account.signedIn -> account.accountName ?: stringResource(R.string.onetube_account)
                                    !account.checked -> stringResource(R.string.onetube_account)
                                    else -> stringResource(R.string.onetube_sign_in)
                                },
                                signedIn = account.signedIn,
                                downFocusRequester = headerDownFocus
                            ) {
                                if (account.signedIn) showAccounts = !showAccounts
                                else {
                                    signInStarted = true
                                    accountViewModel.startSignIn()
                                }
                            }
                        }
                    }
                }

                // The tabs stay centred under the header. If the enabled tabs are wider than the
                // screen the row still scrolls normally instead of clipping the first tab.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val tabsMaxWidth = maxWidth
                    CompositionLocalProvider(LocalBringIntoViewSpec provides tabBringIntoViewSpec) {
                    Box(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .horizontalScroll(tabScrollState)
                                .widthIn(min = tabsMaxWidth)
                                .wrapContentWidth(Alignment.CenterHorizontally)
                                .padding(top = 8.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEach { tab ->
                                TabChip(
                                    stringResource(tab.titleRes),
                                    selected = state.tab == tab && state.subTitle == null,
                                    focusRequester = if (state.tab == tab) selectedTabFocus else null,
                                    downFocusRequester = tabsDownFocus,
                                    onDownKey = focusFeedFromTabs
                                ) {
                                    query = ""
                                    collapseSearch()
                                    viewModel.selectTab(tab)
                                }
                            }
                        }
                        // With every tab switched on the strip can be wider than the TV; the
                        // chevrons say there are more tabs that way instead of leaving them hidden.
                        if (tabScrollState.value > 0 && !com.nuvio.tv.mobile.rememberIsMobileView()) { // No arrows on a phone
                            RowScrollCue(Alignment.CenterStart, Icons.AutoMirrored.Filled.KeyboardArrowLeft)
                        }
                        if (tabScrollState.value < tabScrollState.maxValue && !com.nuvio.tv.mobile.rememberIsMobileView()) {
                            RowScrollCue(Alignment.CenterEnd, Icons.AutoMirrored.Filled.KeyboardArrowRight)
                        }
                    }
                }
            }
        }
        }

        // Playlists pinned from their card menu, so they're one press away from the top of the page.
        if (pinnedPlaylists.isNotEmpty() && state.subTitle == null) {
            LazyRow(
                Modifier.padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text(stringResource(R.string.onetube_pinned), color = Color.Gray, fontSize = 14.sp)
                }
                items(pinnedPlaylists) { (id, title) ->
                    TabChip(
                        title,
                        selected = false,
                        upFocusRequester = if (!headerHidden) selectedTabFocus else null,
                        downFocusRequester = tabsDownFocus,
                        onDownKey = focusFeedFromTabs
                    ) {
                        query = ""
                        collapseSearch()
                        viewModel.openPlaylistById(id, title)
                    }
                }
            }
        }

        error?.let {
            Text(it, color = YtRed, modifier = Modifier.padding(bottom = 8.dp).clickable { viewModel.clearError() })
        }

        // A failed sign-in used to be silent: the code screen closed and nothing said why.
        account.error?.let {
            Text(it, color = YtRed, modifier = Modifier.padding(bottom = 8.dp))
        }

        if (suggestionsOpen && suggestions.isNotEmpty()) {
            SuggestionList(
                modifier = Modifier.weight(1f, fill = false),
                items = suggestions,
                recent = query.isBlank(),
                first = firstSuggestion,
                onPick = { text ->
                    query = text
                    suggestionsOpen = false
                    keyboard?.hide()
                    viewModel.search(text)
                },
                onClearHistory = {
                    viewModel.clearSearchHistory()
                    suggestionsOpen = false
                }
            )
        } else Content(
            state = state,
            account = account,
            viewModel = viewModel,
            pageStartInset = pageStartInset,
            pageEndInset = pageEndInset,
            onPlay = { playable ->
                collapseSearch()
                onPlay(playable)
            },
            onSignIn = {
                signInStarted = true
                accountViewModel.startSignIn()
            },
            onCancelSignIn = {
                signInStarted = false
                accountViewModel.cancelSignIn()
            },
            showAccounts = showAccounts,
            onSelectAccount = { id ->
                showAccounts = false
                accountViewModel.selectAccount(id) { viewModel.selectTab(state.tab) }
            },
            onAddAccount = {
                showAccounts = false
                signInStarted = true
                accountViewModel.startSignIn()
            },
            onSignOut = {
                showAccounts = false
                accountViewModel.signOut { viewModel.selectTab(state.tab) }
            },
            // Up from the first row should land on the tab that's actually selected, not
            // whichever tab happens to sit under the card by geometry. A channel or playlist
            // has no selected tab, so there is nothing to point at then.
            tabsFocus = if (!headerHidden && state.subTitle == null) selectedTabFocus else null,
            firstCardFocus = firstCardFocus,
            feedScrollToTopTick = feedScrollToTopTick,
            onScrollPosition = { index, offset ->
                val now = android.os.SystemClock.elapsedRealtime()
                if (index == 0 && offset <= 24) {
                    if (headerHidden && now >= headerHideSuppressedUntil) {
                        headerHidden = false
                        headerHideSuppressedUntil = now + 700L
                    }
                } else if (now >= headerHideSuppressedUntil) {
                    headerHidden = true
                }
            }
        )
    }
    }

    cardMenu?.let { open ->
        YouTubeItemMenuDialog(
            menu = open,
            onClose = { viewModel.closeMenu() },
            onOpenChannel = {
                open.item.channelId?.let { id ->
                    viewModel.openChannel(id, open.item.author?.takeIf { it.isNotBlank() } ?: open.item.title)
                }
                viewModel.closeMenu()
            },
            onOpenItem = {
                viewModel.open(open.item)
                viewModel.closeMenu()
            },
            onToggleSubscribe = { viewModel.menuToggleSubscribe() },
            onTogglePlaylist = { viewModel.menuTogglePlaylist(it) },
            onNewPlaylist = { viewModel.menuCreatePlaylist(it) },
            onTogglePinned = { viewModel.menuTogglePinned() },
            onDeletePlaylist = { viewModel.menuDeletePlaylist() },
            onNotInterested = { viewModel.menuNotInterested() },
            onBlockChannel = { viewModel.menuBlockChannel() },
            onRemoveFromPlaylist = { viewModel.menuRemoveFromThisPlaylist() }
        )
    }
}
