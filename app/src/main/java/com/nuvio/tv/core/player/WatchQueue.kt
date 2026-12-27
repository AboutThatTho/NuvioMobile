package com.nuvio.tv.core.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.domain.model.EpisodeOrders
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.livetv.home.SavedHomeIds
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.mobile.PhoneTvLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A film, a show (its next episode plays) or one episode waiting in the [WatchQueue]. */
@Serializable
@Immutable
data class QueuedTitle(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    /** Set for one episode. */
    val videoId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeName: String? = null,
) {
    val key: String get() = if (videoId == null) id else "$id|$videoId"

    /** The season and number to show: those of the show's chosen playback order. */
    val shownEpisode: Pair<Int?, Int?> get() = EpisodeOrders.shown(id, season, episode)

    companion object {
        /** [item] for the queue; null for what can't be found again by its id, and for what isn't a film or show. */
        fun of(item: MetaPreview): QueuedTitle? =
            if (canHold(item.id, item.apiType)) QueuedTitle(item.id, item.apiType, item.name, item.poster, item.background, item.logo) else null

        fun of(meta: Meta): QueuedTitle? =
            if (canHold(meta.id, meta.apiType)) QueuedTitle(meta.id, meta.apiType, meta.name, meta.poster, meta.background, meta.logo) else null

        fun of(show: Meta, video: Video): QueuedTitle? {
            if (video.season == null || video.episode == null) return null
            return of(show)?.copy(videoId = video.id, season = video.season, episode = video.episode, episodeName = video.title)
        }

        private fun canHold(id: String, type: String): Boolean =
            id.isNotBlank() && WatchQueue.plays(type) && VodHomeIds.uidOf(id) == null && !SavedHomeIds.isSaved(id)
    }
}

/**
 * Films and shows picked to play one after another. When what is playing ends, the first one here plays, before a show's
 * next episode; it leaves the queue as it starts. Each profile has its own, kept on this device. On a phone connected to
 * a TV, adding and removing changes the TV's queue ([PhoneTvLink]). nuTube has a queue of its own.
 */
object WatchQueue {
    private const val PREFS = "watch_queue"
    private const val MOST = 100
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow<List<QueuedTitle>>(emptyList())
    val items: StateFlow<List<QueuedTitle>> = _items.asStateFlow()
    private var prefs: SharedPreferences? = null
    private var profile = 1

    /** Shows [profile]'s queue. */
    fun use(context: Context, profile: Int) {
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        this.profile = profile
        _items.value = store.getString("queue_$profile", null)?.let { runCatching { json.decodeFromString<List<QueuedTitle>>(it) }.getOrNull() }.orEmpty()
    }

    /** A deleted profile's queue goes with it. */
    fun forget(context: Context, profile: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("queue_$profile").apply()
        if (profile == this.profile) _items.value = emptyList()
    }

    fun plays(type: String?): Boolean = type.equals("movie", ignoreCase = true) || isSeriesLikeType(type)

    fun add(title: QueuedTitle) {
        if (PhoneTvLink.send(PhoneSays.Queue(title, add = true))) return
        val now = _items.value
        if (now.size < MOST && now.none { it.key == title.key }) keep(now + title)
    }

    fun remove(title: QueuedTitle) {
        if (PhoneTvLink.send(PhoneSays.Queue(title, add = false))) return
        keep(_items.value.filter { it.key != title.key })
    }

    /** What plays after [id] ([name]), or null. Another title or episode than the one playing. */
    fun next(id: String?, type: String?, name: String?, season: Int?, episode: Int?): QueuedTitle? =
        if (!plays(type)) null else _items.value.firstOrNull { !it.isPlaying(id, name, season, episode) }

    /** Takes [key] out to play it. */
    fun take(key: String): QueuedTitle? = _items.value.firstOrNull { it.key == key }?.also { taken -> keep(_items.value - taken) }

    /** Something began to play: it no longer waits. */
    fun started(id: String?, type: String?, name: String?, season: Int?, episode: Int?) {
        if (plays(type)) keep(_items.value.filterNot { it.isPlaying(id, name, season, episode) })
    }

    private fun QueuedTitle.isPlaying(id: String?, name: String?, season: Int?, episode: Int?): Boolean {
        // The same title can go by an IMDb id here and a TMDB one there: then its name decides.
        val sameTitle = this.id == id || (id != null && this.id.scheme() != id.scheme() && this.name.equals(name, ignoreCase = true))
        return sameTitle && (videoId == null || (this.season == season && this.episode == episode))
    }

    private fun String.scheme() = if (startsWith("tt")) "tt" else substringBefore(':', "")

    private fun keep(next: List<QueuedTitle>) {
        if (next == _items.value) return
        _items.value = next
        prefs?.edit()?.putString("queue_$profile", json.encodeToString(next))?.apply()
    }
}
