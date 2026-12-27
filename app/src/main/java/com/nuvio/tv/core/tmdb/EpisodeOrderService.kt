package com.nuvio.tv.core.tmdb

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbEpisodeGroupDetails
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.Meta
import dagger.hilt.android.qualifiers.ApplicationContext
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
    @param:ApplicationContext private val context: Context,
    private val tmdbApi: TmdbApi,
    private val tmdbService: TmdbService
) {
    private class Cached(val groups: List<TmdbEpisodeGroupDetails>, val at: Long)

    private val cache = ConcurrentHashMap<Int, Cached>()

    /** The orders [meta] can be watched in besides its own, empty when TMDB has none; null when TMDB couldn't be asked. */
    suspend fun ordersFor(meta: Meta): List<EpisodeOrder>? {
        val tmdbId = tmdbService.ensureTmdbId(meta.id, "series", fallbackImdbId = meta.imdbId)?.toIntOrNull() ?: return null
        val groups = groupsOf(tmdbId) ?: return null
        val names = context.withAppLocale()
        return groups.mapNotNull { group -> buildEpisodeOrder(group, group.label(names), meta.videos) }
            .distinctBy { it.numbers }
            .withDistinctNames()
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

    private fun TmdbEpisodeGroupDetails.label(names: Context): String =
        name?.trim()?.takeIf { it.isNotEmpty() } ?: names.getString(typeName(type))

    /** Two orders with one name can't be told apart in a menu, so the later ones get a number. */
    private fun List<EpisodeOrder>.withDistinctNames(): List<EpisodeOrder> {
        val seen = mutableMapOf<String, Int>()
        return map { order ->
            val count = seen.merge(order.name.lowercase(), 1, Int::plus) ?: 1
            if (count == 1) order else order.copy(name = "${order.name} ($count)")
        }
    }

    private companion object {
        const val TAG = "EpisodeOrders"
        const val MAX_GROUPS = 8
        const val CACHE_MS = 24 * 60 * 60 * 1000L

        @StringRes
        fun typeName(type: Int?): Int = when (type) {
            1 -> R.string.playback_order_air_date
            2 -> R.string.playback_order_absolute
            3 -> R.string.playback_order_dvd
            4 -> R.string.playback_order_digital
            5 -> R.string.playback_order_story
            6 -> R.string.playback_order_production
            else -> R.string.playback_order_tv
        }
    }
}
