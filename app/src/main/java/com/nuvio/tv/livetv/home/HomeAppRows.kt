package com.nuvio.tv.livetv.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.youtube.NuTubeHomeFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What OK, hold OK and See all do on Home's nuTube and Music rows (given by the navigation). */
data class HomeAppRowActions(
    /** Opens a nuTube video in the player (id, title, thumbnail). */
    val playNuTube: (videoId: String, title: String, thumbnail: String?) -> Unit = { _, _, _ -> },
    val openNuTube: () -> Unit = {},
    val openMusic: () -> Unit = {}
)

/** A nuTube row's cards: wide thumbnails, the channel and views underneath, as on the nuTube page. */
@Composable
internal fun nuTubeHomeCards(source: String): List<SavedCard> {
    val context = LocalContext.current
    val videos by produceState(NuTubeHomeFeed.cached(source), source) {
        value = withContext(Dispatchers.IO) { NuTubeHomeFeed.load(context.applicationContext, source) }
    }
    return videos.map { v ->
        SavedCard(
            id = SavedHomeIds.nuTubeVideo(v.videoId),
            name = v.title,
            series = false,
            poster = v.thumbnail,
            wide = v.thumbnail,
            background = v.thumbnail,
            description = listOfNotNull(v.channel, v.details).joinToString(" · ").ifBlank { null },
            releaseInfo = v.channel,
            shape = PosterShape.LANDSCAPE
        )
    }
}
