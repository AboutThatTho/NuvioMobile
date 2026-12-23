package com.nuvio.tv.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.core.scout.ScoutCatalogProvider
import com.nuvio.tv.core.scout.ScoutMixCatalogProvider
import com.nuvio.tv.domain.model.ScoutFeature
import com.nuvio.tv.ui.scout.ScoutAskHost
import com.nuvio.tv.ui.screens.player.PlayerExitReason
import com.nuvio.tv.ui.screens.scout.ScoutMixNavViewModel
import com.nuvio.tv.ui.screens.scout.ScoutMixOwnScreen
import com.nuvio.tv.ui.screens.scout.ScoutMixScreen
import com.nuvio.tv.ui.screens.scout.ScoutNavViewModel
import com.nuvio.tv.ui.screens.scout.ScoutPickerScreen
import com.nuvio.tv.ui.screens.scout.ScoutQuickStartGate
import com.nuvio.tv.ui.screens.scout.ScoutQuickStartScreen
import com.nuvio.tv.ui.screens.scout.ScoutScreen
import com.nuvio.tv.ui.screens.scout.ScoutWordsScreen
import com.nuvio.tv.ui.screens.scout.ask.AskAccessViewModel
import com.nuvio.tv.ui.screens.scout.ask.AskScreen

/** Scout's own pages. Those with the side menu ([ScoutMenuPage], [ScoutMixesPage]) are root pages, added by [NuvioNavHost]. */
internal fun NavGraphBuilder.scoutPages(navController: NavHostController) {
    composable(Screen.ScoutAsk.route) { AskPage(navController) }

    composable(
        route = Screen.ScoutAskQuestion.route,
        arguments = listOf(navArgument("q") { type = NavType.StringType })
    ) { AskPage(navController) }

    composable(
        route = Screen.ScoutMix.route,
        arguments = listOf(
            navArgument("mixId") { type = NavType.StringType },
            navArgument("play") { type = NavType.StringType; nullable = true; defaultValue = null }
        )
    ) {
        ScoutMixScreen(
            onBack = { navController.popBackStack() },
            onPlay = { pick, pickForMe ->
                navController.navigate(
                    Screen.Stream.createRoute(
                        videoId = pick.video.id,
                        contentType = pick.meta.apiType,
                        title = pick.meta.name,
                        poster = pick.meta.poster,
                        backdrop = pick.meta.backdropUrl,
                        logo = pick.meta.logo,
                        season = pick.video.season,
                        episode = pick.video.episode,
                        episodeName = pick.video.title,
                        genres = pick.meta.genres.joinToString(", "),
                        year = pick.meta.releaseInfo,
                        contentId = pick.meta.id,
                        contentName = pick.meta.name,
                        runtime = pick.video.runtime,
                        pickForMe = pickForMe
                    )
                )
            },
            onOpenShow = { show ->
                navController.navigate(Screen.Detail.createRoute(show.id, show.type, show.addonBaseUrl))
            },
            onFindShow = { navController.navigate(Screen.Search.route) },
            onAdjust = { recipe -> navController.navigate(Screen.ScoutMixOwn.createRoute(recipe)) }
        )
    }

    composable(
        route = Screen.ScoutMixOwn.route,
        arguments = listOf(navArgument("recipe") { type = NavType.StringType; nullable = true; defaultValue = null })
    ) {
        ScoutMixOwnScreen(
            onBack = { navController.popBackStack() },
            onMade = { id -> navController.navigate(Screen.ScoutMix.createRoute(id, play = true)) }
        )
    }

    composable(Screen.ScoutQuickStart.route) {
        ScoutQuickStartScreen(onDone = { navController.popBackStack() })
    }

    composable(Screen.ScoutWords.route) { ScoutWordsScreen() }

    composable(Screen.ScoutTaste.route) { ScoutPage(navController, startOnTaste = true) }

    composable(Screen.ScoutPicker.route) {
        ScoutPickerScreen(
            onOpenSlice = { sliceId ->
                navController.navigate(Screen.FolderDetail.createRoute(ScoutCatalogProvider.TILES_COLLECTION_ID, sliceId))
            },
            onBack = { navController.popBackStack() }
        )
    }
}

/** Scout itself; offers the quick start the first time. [inMenu]: it has its own entry in the side menu. */
@Composable
internal fun ScoutMenuPage(navController: NavHostController, inMenu: Boolean) {
    if (!inMenu) BackToOpener(navController)
    ScoutQuickStartGate(onOffer = { navController.navigate(Screen.ScoutQuickStart.route) })
    ScoutPage(navController)
}

/** Scout opened on its Channels, from their row on Home. */
@Composable
internal fun ScoutMixesPage(navController: NavHostController) {
    BackToOpener(navController)
    ScoutPage(navController, startOnMixes = true)
}

/** Back returns to the page this one was opened from, where a menu page's Back opens the side menu. */
@Composable
private fun BackToOpener(navController: NavHostController) {
    BackHandler(enabled = !LocalSidebarExpanded.current) { navController.popBackStack() }
}

@Composable
private fun ScoutPage(navController: NavHostController, startOnTaste: Boolean = false, startOnMixes: Boolean = false) {
    val askAccess: AskAccessViewModel = hiltViewModel()
    val askHasKey by askAccess.hasKey.collectAsStateWithLifecycle()
    ScoutScreen(
        onOpenTitle = { id, type -> navController.navigate(Screen.Detail.createRoute(id, type, null)) },
        onOpenPicker = { navController.navigate(Screen.ScoutPicker.route) },
        onOpenPerson = { id, name, crew -> navController.navigate(Screen.CastDetail.createRoute(id, name, crew)) },
        onOpenSlice = { sliceId ->
            navController.navigate(Screen.FolderDetail.createRoute(ScoutCatalogProvider.TILES_COLLECTION_ID, sliceId))
        },
        onAsk = if (askHasKey) { { navController.navigate(Screen.ScoutAsk.route) } } else null,
        startOnTaste = startOnTaste,
        startOnMixes = startOnMixes,
        onPlayMix = { id -> navController.navigate(Screen.ScoutMix.createRoute(id, play = true)) },
        onOpenMix = { id -> navController.navigate(Screen.ScoutMix.createRoute(id)) },
        onMixOwn = { recipe -> navController.navigate(Screen.ScoutMixOwn.createRoute(recipe)) }
    )
}

@Composable
private fun AskPage(navController: NavHostController) {
    AskScreen(
        onOpenTitle = { itemId, itemType ->
            navController.navigate(Screen.Detail.createRoute(itemId = itemId, itemType = itemType))
        },
        onBack = { navController.popBackStack() }
    )
}

/** "How was it?" after a title, on top of whatever screen you're on. */
@Composable
internal fun ScoutAskOverlay(navController: NavHostController) {
    if (!ScoutFeature.available) return
    val entry = navController.currentBackStackEntryAsState().value
    ScoutAskHost(isPlayerShowing = entry?.destination?.route?.startsWith("player/") == true)
}

/** A tile picked on Home: Scout's and the Mixes' own tiles go to their pages, the rest open their folder. */
internal fun openHomeFolder(
    navController: NavHostController,
    scoutNav: ScoutNavViewModel,
    collectionId: String,
    folderId: String
) {
    val scoutTile = collectionId == ScoutCatalogProvider.TILES_COLLECTION_ID
    val surprise = if (scoutTile && folderId == ScoutCatalogProvider.FOLDER_SURPRISE) scoutNav.surprisePick() else null
    val route = when {
        collectionId == ScoutMixCatalogProvider.COLLECTION_ID ->
            if (folderId == ScoutMixCatalogProvider.FOLDER_MORE) Screen.ScoutMixes.route else Screen.ScoutMix.createRoute(folderId)
        surprise != null ->
            Screen.Detail.createRoute("tmdb:${surprise.tmdbId}", if (surprise.tv) "series" else "movie", null)
        scoutTile && (folderId == ScoutCatalogProvider.FOLDER_SURPRISE || folderId == ScoutCatalogProvider.FOLDER_MORE) ->
            Screen.Discover.route
        else -> Screen.FolderDetail.createRoute(collectionId, folderId)
    }
    navController.navigate(route)
}

/** Back from the player while a Mix plays: true once it's back on the Mix's page. */
internal fun ScoutMixNavViewModel.backToMix(navController: NavHostController, contentId: String?, watched: Boolean): Boolean =
    backPressed(contentId, watched = watched) && navController.popBackStack(Screen.ScoutMix.route, inclusive = false)

/** Something ended while a Mix plays, or its Next was picked: true once the Mix's page has taken over. */
internal fun ScoutMixNavViewModel.endToMix(
    navController: NavHostController,
    contentId: String?,
    nextVideoId: String?,
    exitReason: PlayerExitReason?
): Boolean {
    fun toMix() = navController.popBackStack(Screen.ScoutMix.route, inclusive = false)
    return (exitReason == PlayerExitReason.ScoutMixNext && nextChosen(contentId) && toMix()) ||
        (nextVideoId == null && playbackEnded(contentId) && toMix())
}
