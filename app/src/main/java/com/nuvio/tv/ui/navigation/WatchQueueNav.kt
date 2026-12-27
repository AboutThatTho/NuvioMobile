package com.nuvio.tv.ui.navigation

import androidx.navigation.NavHostController
import com.nuvio.tv.core.player.QueuedTitle

/** Plays [title] from the queue: an episode from its sources, a film or a show the way Play on its page does. [closing]: the page it takes the place of. */
internal fun NavHostController.playQueued(title: QueuedTitle, closing: String? = null) {
    val route = if (title.videoId != null) Screen.Stream.createRoute(
        videoId = title.videoId, contentType = title.type, title = title.name, poster = title.poster, backdrop = title.backdrop, logo = title.logo,
        season = title.season, episode = title.episode, episodeName = title.episodeName, contentId = title.id, contentName = title.name
    ) else Screen.Detail.createRoute(title.id, title.type, heroBackdropUrl = title.backdrop, playOnLoad = true)
    navigate(route) { if (closing != null) popUpTo(closing) { inclusive = true } }
}
