package com.nuvio.tv.core.tmdb

import android.util.Log
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupDetails
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.Meta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** The other orders a show's episodes come in, from TMDB's episode groups. */
@Singleton
class EpisodeOrderService @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService
) {
    private class Cached(val groups: List<TmdbEpisodeGroupDetails>, val at: Long)

    private val cache = ConcurrentHashMap<Int, Cached>()

    /** The orders [meta] can be watched in besides its own, empty when TMDB has none; null when TMDB couldn't be asked. */
    suspend fun ordersFor(meta: Meta): List<EpisodeOrder>? {
        val tmdbId = tmdbService.ensureTmdbId(meta.id, "series", fallbackImdbId = meta.imdbId)?.toIntOrNull() ?: return null
        val groups = groupsOf(tmdbId) ?: return null
        // The fullest of each kind (they come fullest first): two "Story Orders" can't be told apart in a menu.
        return groups.mapNotNull { buildEpisodeOrder(it, meta.videos) }.distinctBy { it.numbers }.distinctBy { it.type }
    }

    private suspend fun groupsOf(tmdbId: Int): List<TmdbEpisodeGroupDetails>? {
        cache[tmdbId]?.takeIf { System.currentTimeMillis() - it.at < CACHE_MS }?.let { return it.groups }
        return try {
            val listed = tmdbApi.getTvEpisodeGroups(tmdbId, BuildConfig.TMDB_API_KEY).takeIf { it.isSuccessful }?.body() ?: return null
            // The fullest first: a group with a handful of episodes is seldom an order for the whole show.
            val picked = listed.results.orEmpty().sortedByDescending { it.episodeCount ?: 0 }.mapNotNull { it.id }.take(MAX_GROUPS)
            val groups = coroutineScope {
                picked.map { id -> async { tmdbApi.getTvEpisodeGroup(id, BuildConfig.TMDB_API_KEY).takeIf { it.isSuccessful }?.body() } }.awaitAll()
            }
            // One that failed may be the order in use, so ask again next time.
            if (groups.none { it == null }) cache[tmdbId] = Cached(groups.filterNotNull(), System.currentTimeMillis())
            groups.filterNotNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Episode orders unavailable for $tmdbId: ${e.message}")
            null
        }
    }

    private companion object {
        const val TAG = "EpisodeOrders"
        const val MAX_GROUPS = 8
        const val CACHE_MS = 24 * 60 * 60 * 1000L
    }
}
