package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.home.SavedHomeIds
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** One fewer than makes a row end in See All: the queue has no page of its own. */
private const val MOST_CARDS = 14

/** Home's Queue row, there only while films or shows wait in the [WatchQueue]: a card for each title, in the order they play. */
internal fun watchQueueRow(context: Context, queue: List<QueuedTitle>): CatalogRow? {
    if (queue.isEmpty()) return null
    val texts = context.withAppLocale()
    val name = texts.getString(R.string.iptv_od_queue)
    val cards = queue.distinctBy { it.id }.take(MOST_CARDS).map { title ->
        MetaPreview(
            id = title.id, type = ContentType.fromString(title.type), rawType = title.type, name = title.name, poster = title.poster,
            posterShape = PosterShape.POSTER, background = title.backdrop, logo = title.logo, description = null,
            releaseInfo = title.shownEpisode.let { (season, episode) -> episode?.let { texts.getString(R.string.season_episode_format, season ?: 0, it) } }, imdbRating = null, genres = emptyList()
        )
    }
    return CatalogRow(
        addonId = SavedHomeIds.QUEUE_ADDON, addonName = "", addonBaseUrl = "", catalogId = "queue", catalogName = name,
        type = ContentType.MOVIE, items = cards, hasMore = false
    )
}

internal fun HomeViewModel.observeWatchQueueRow() {
    viewModelScope.launch { WatchQueue.items.drop(1).collect { scheduleUpdateCatalogRows() } }
}
