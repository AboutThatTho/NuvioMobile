package com.nuvio.tv.core.tvlink

import android.content.Context
import android.os.SystemClock
import com.nuvio.tv.core.deeplink.AreaLink.Area
import com.nuvio.tv.data.local.SearchHistoryDataStore
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountScopes
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TvSearchesEntryPoint {
    fun searchHistory(): SearchHistoryDataStore
}

/** What was searched for on this TV, for a phone that types its searches. Each area has its own list. */
internal class TvSearches(private val context: Context, private val scope: CoroutineScope) {
    private var main = emptyList<String>()
    private var nuTube = emptyList<String>()
    private var nuTubeReadAt = 0L

    /** Keeps up with the main search's list, for as long as it runs. */
    suspend fun watch() {
        EntryPointAccessors.fromApplication(context, TvSearchesEntryPoint::class.java).searchHistory().recentSearches.collect { main = it }
    }

    fun of(area: Area): List<String> = when (area) {
        Area.MAIN, Area.LIVE_TV -> main
        Area.MUSIC -> MusicRuntime.current?.musicLibrary?.searches?.value.orEmpty()
        Area.NUTUBE -> nuTube.also { if (nuTubeReadAt == 0L || SystemClock.elapsedRealtime() - nuTubeReadAt > FRESH_MS) readNuTube(0L) }
    }.take(MOST)

    /** A search was sent to [area]. nuTube's list is the account's, so it is read again once YouTube has the new one. */
    fun searched(area: Area) { if (area == Area.NUTUBE) readNuTube(NOTED_MS) }

    private fun readNuTube(after: Long) {
        nuTubeReadAt = SystemClock.elapsedRealtime()
        scope.launch {
            delay(after)
            nuTube = withContext(Dispatchers.IO) {
                runCatching { YouTubeAccountScopes.engine(context, AccountScope.NUTUBE).contentService.getSearchTagsObserve("").blockingFirst() }.getOrNull()
            }?.filter { it.isNotBlank() } ?: nuTube
        }
    }
}

private const val MOST = 8
private const val FRESH_MS = 300_000L
private const val NOTED_MS = 5_000L
