package com.nuvio.tv.livetv.lists

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/** The link of a list channel in Live TV; the player is given the resolved stream instead. */
const val LIST_CHANNEL_SCHEME = "nuvio-list://"
/** The [com.nuvio.tv.livetv.model.LiveChannel.sourceId] every list channel has. */
const val LIST_CHANNELS_SOURCE_ID = "lists"
/** The category list channels are shown in. */
const val LIST_CHANNELS_GROUP = "List channels"
/** Where list channels are numbered from, well clear of playlist channel numbers. */
const val LIST_CHANNEL_NUMBER_BASE = 9000

fun listChannelUrl(id: String): String = LIST_CHANNEL_SCHEME + id
fun String?.isListChannelUrl(): Boolean = this != null && startsWith(LIST_CHANNEL_SCHEME)
fun listChannelIdOf(url: String): String = url.removePrefix(LIST_CHANNEL_SCHEME)
fun listChannelGuideKey(id: String): String = "list:$id"

/** A list a channel plays from. Its items are fetched when the channel is scheduled. */
@Immutable
sealed interface ListRef {
    val title: String
    /** Stable identity, so the editor can tick a list again and a channel can be matched to it. */
    val key: String

    /** An addon catalog: a Home row, or an addon source of a collection. */
    @Immutable
    data class Catalog(
        val addonId: String,
        val type: String,
        val catalogId: String,
        override val title: String,
        val genre: String? = null,
    ) : ListRef {
        override val key: String get() = "c|$addonId|$type|$catalogId|${genre.orEmpty()}"
    }

    /** One folder of a collection: all its sources (addon catalogs, TMDB, Trakt) together. */
    @Immutable
    data class Folder(val collectionId: String, val folderId: String, override val title: String) : ListRef {
        override val key: String get() = "f|$collectionId|$folderId"
    }

    /** A fixed lineup of titles: a built-in Nuvio channel's ([NuvioChannels]). Never saved. */
    @Immutable
    data class Titles(val id: String, override val title: String, val type: String, val picks: List<NuvioChannels.Pick>) : ListRef {
        override val key: String get() = "t|$id"
    }

    /** One of the viewer's library lists (watchlist, a personal or tracker list). */
    @Immutable
    data class Library(val listKey: String, override val title: String) : ListRef {
        override val key: String get() = "l|$listKey"
    }
}

/**
 * A channel the viewer made from [refs]. [seed] fixes the order its items are played in.
 */
@Immutable
data class ListChannel(
    val id: String,
    val name: String,
    val refs: List<ListRef>,
    val seed: Long,
    /** Plays its items in the lists' own order instead of shuffled (the built-in Nuvio channels). */
    val ordered: Boolean = false,
)

/** One scheduled programme of a list channel: what plays between [startMs] and [endMs]. */
@Immutable
data class ListSlot(
    val itemId: String,
    /** The type the addons know the item by (movie, series, ...): what streams are asked for. */
    val itemType: String,
    /** The id streams are asked for: the movie's, or the episode's. */
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val title: String,
    val description: String?,
    val image: String?,
    val startMs: Long,
    val endMs: Long,
) {
    val durationMs: Long get() = endMs - startMs
}

/** Where a channel is in its list: the next item, and the episodes it has already played. */
data class ListChannelState(
    val cursor: Int = 0,
    val played: Set<String> = emptySet(),
    /** When this schedule was begun and last changed, and the device that carries it on (see ListChannelSharing). */
    val since: Long = 0L,
    val changedAt: Long = 0L,
    val keeper: String = "",
)

/** Saves list channels, their schedule and state for one profile. Small JSON in preferences. */
internal class ListChannelStore(context: Context, profileId: Int) {
    private val prefs = context.applicationContext.getSharedPreferences("live_tv_list_channels_$profileId", Context.MODE_PRIVATE)

    fun channels(): List<ListChannel> = runCatching {
        val array = JSONArray(prefs.getString(KEY_CHANNELS, "[]"))
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toChannel() }
    }.getOrDefault(emptyList())

    /** The channels the viewer made, as the JSON Drive and cloud sync carry. */
    fun definitionsJson(channels: List<ListChannel>): String {
        val array = JSONArray()
        channels.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    /** The channels in [json] from [definitionsJson]; null when it can't be read. */
    fun parseDefinitions(json: String): List<ListChannel>? = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toChannel() }
    }.getOrNull()

    fun saveChannels(channels: List<ListChannel>) {
        val array = JSONArray()
        channels.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_CHANNELS, array.toString()).apply()
    }

    fun slots(channelId: String): List<ListSlot> = runCatching {
        val array = JSONArray(prefs.getString(KEY_SLOTS + channelId, "[]"))
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toSlot() }
    }.getOrDefault(emptyList())

    fun state(channelId: String): ListChannelState = runCatching {
        val json = JSONObject(prefs.getString(KEY_STATE + channelId, "{}"))
        val played = json.optJSONArray("played")
        ListChannelState(
            cursor = json.optInt("cursor", 0),
            played = played?.let { array -> (0 until array.length()).map(array::getString).toSet() }.orEmpty(),
            since = json.optLong("since"),
            changedAt = json.optLong("changed"),
            keeper = json.optString("keeper"),
        )
    }.getOrDefault(ListChannelState())

    fun saveSchedule(channelId: String, slots: List<ListSlot>, state: ListChannelState) {
        val array = JSONArray()
        slots.forEach { array.put(it.toJson()) }
        val stateJson = JSONObject().put("cursor", state.cursor).put("played", JSONArray(state.played.toList().takeLast(MAX_PLAYED)))
            .put("since", state.since).put("changed", state.changedAt).put("keeper", state.keeper)
        prefs.edit().putString(KEY_SLOTS + channelId, array.toString()).putString(KEY_STATE + channelId, stateJson.toString()).apply()
    }

    fun delete(channelId: String) {
        prefs.edit().remove(KEY_SLOTS + channelId).remove(KEY_STATE + channelId).apply()
    }

    /** This device's name among the ones that share schedules: random, and only used for that. */
    val deviceName: String by lazy {
        prefs.getString(KEY_DEVICE, null) ?: java.util.UUID.randomUUID().toString().take(8).also { prefs.edit().putString(KEY_DEVICE, it).apply() }
    }

    /** The release (binge group) each show last played from, so its next episode comes from the same one. */
    fun release(itemId: String): String? = releases().optString(itemId).ifBlank { null }

    fun saveRelease(itemId: String, group: String) {
        val all = releases()
        if (all.optString(itemId) == group) return
        all.remove(itemId)
        all.put(itemId, group)
        while (all.length() > MAX_RELEASES) all.remove(all.keys().next())
        prefs.edit().putString(KEY_RELEASES, all.toString()).apply()
    }

    private fun releases(): JSONObject = runCatching { JSONObject(prefs.getString(KEY_RELEASES, "{}").orEmpty()) }.getOrDefault(JSONObject())

    private fun ListChannel.toJson() = JSONObject()
        .put("id", id).put("name", name).put("seed", seed)
        .put("refs", JSONArray().also { array -> refs.forEach { array.put(it.toJson()) } })

    private fun JSONObject.toChannel(): ListChannel? {
        val id = optString("id").ifBlank { return null }
        val refs = optJSONArray("refs")?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toRef() } }.orEmpty()
        return ListChannel(id, optString("name"), refs, optLong("seed"))
    }

    private fun ListRef.toJson(): JSONObject = when (this) {
        is ListRef.Catalog -> JSONObject().put("k", "c").put("title", title).put("addon", addonId).put("type", type)
            .put("catalog", catalogId).apply { genre?.let { put("genre", it) } }
        is ListRef.Folder -> JSONObject().put("k", "f").put("title", title).put("collection", collectionId).put("folder", folderId)
        is ListRef.Library -> JSONObject().put("k", "l").put("title", title).put("list", listKey)
        is ListRef.Titles -> JSONObject().put("k", "t").put("title", title).put("id", id)
    }

    private fun JSONObject.toRef(): ListRef? = when (optString("k")) {
        "c" -> ListRef.Catalog(optString("addon"), optString("type"), optString("catalog"), optString("title"), optString("genre").ifBlank { null })
        "f" -> ListRef.Folder(optString("collection"), optString("folder"), optString("title"))
        "l" -> ListRef.Library(optString("list"), optString("title"))
        else -> null
    }

    private companion object {
        const val KEY_CHANNELS = "channels"
        const val KEY_SLOTS = "slots_"
        const val KEY_STATE = "state_"
        const val KEY_DEVICE = "device"
        const val KEY_RELEASES = "releases"
        const val MAX_PLAYED = 400
        const val MAX_RELEASES = 200
    }
}

internal fun ListSlot.toJson() = JSONObject()
    .put("item", itemId).put("type", itemType).put("video", videoId)
    .apply {
        season?.let { put("s", it) }
        episode?.let { put("e", it) }
        description?.let { put("d", it) }
        image?.let { put("i", it) }
    }
    .put("title", title).put("start", startMs).put("end", endMs)

internal fun JSONObject.toSlot(): ListSlot? {
    val video = optString("video").ifBlank { return null }
    return ListSlot(
        itemId = optString("item"),
        itemType = optString("type", "movie"),
        videoId = video,
        season = if (has("s")) optInt("s") else null,
        episode = if (has("e")) optInt("e") else null,
        title = optString("title"),
        description = optString("d").ifBlank { null },
        image = optString("i").ifBlank { null },
        startMs = optLong("start"),
        endMs = optLong("end"),
    )
}
