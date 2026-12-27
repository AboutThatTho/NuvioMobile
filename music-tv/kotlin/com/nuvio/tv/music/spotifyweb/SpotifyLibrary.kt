/*
 * BitChord Desktop Revived by Bntagaaa and contributors, from BitChord by Kushagra Singh. Original source:
 * https://github.com/Bntagaaa/BitChord-Desktop-Revived/blob/8b56ddd06490cbd67e2c6fb2ca84705a8254a2d7/app/src/main/java/com/music/bitchord/data/spotify/SpotifyLibrary.kt
 * Adapted for Nuvio Launcher on 2026-12-24.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music.spotifyweb

import com.music.bitchord.data.Http
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The id Liked Songs goes by here: to Spotify it is no playlist and has none. */
internal const val SPOTIFY_LIKED = "liked"

@Serializable
data class SpotifyPlaylist(val id: String, val name: String, val owner: String? = null, val imageUrl: String? = null)

internal data class SpotifyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Int = 0,
    val imageUrl: String? = null
)

/** One answer: what was kept of it, how many there are in all, and how many this page held. */
internal class SpotifyPage<T>(val items: List<T>, val total: Int, val read: Int)

/** Reads and changes the signed-in listener's library the way Spotify's web player does. */
internal class SpotifyLibrary(private val token: SpotifyToken) {
    /** Every playlist, those in folders too. Liked Songs isn't one of them. */
    suspend fun playlists(): List<SpotifyPlaylist> = allPages { offset -> parsePlaylists(ask(Query.LIBRARY, libraryVariables(offset))) }

    /** Every track of a playlist, or of Liked Songs ([SPOTIFY_LIKED]); [onPage] gets those read so far. */
    suspend fun tracks(playlistId: String, onPage: suspend (List<SpotifyTrack>) -> Unit): List<SpotifyTrack> = allPages(onPage) { offset ->
        if (playlistId == SPOTIFY_LIKED) likedPage(offset)
        else parseTracks(ask(Query.PLAYLIST, playlistVariables(playlistId, offset)))
    }

    /** All of Liked Songs, newest first. Fails when Spotify gave only a part of them: the rest would look unliked. */
    suspend fun liked(): List<SpotifyTrack> = allPages(orFail = failed(Query.LIKED), page = ::likedPage)

    private suspend fun likedPage(offset: Int) = parseLiked(ask(Query.LIKED, buildJsonObject { put("offset", offset); put("limit", 100) }))

    /** The songs Spotify finds for [words]. */
    suspend fun search(words: String): List<SpotifyTrack> = parseSearch(ask(Query.SEARCH, searchVariables(words)))

    /** Puts the tracks [ids] in Liked Songs, or takes them out. */
    suspend fun setLiked(ids: List<String>, liked: Boolean) {
        val query = if (liked) Query.LIKE else Query.UNLIKE
        val answer = ask(query, buildJsonObject { putJsonArray("libraryItemUris") { ids.forEach { add("spotify:track:$it") } } })
        check(changedLibrary(answer)) { failed(query) }
    }

    suspend fun accountName(): String? =
        ask(Query.PROFILE, JsonObject(emptyMap())).at("data", "me", "profile")?.text("name")?.takeIf { it.isNotBlank() }

    private suspend fun ask(query: Query, variables: JsonObject): JsonObject {
        val headers = token.headers() ?: throw IllegalStateException(EXPIRED)
        return try {
            spotifyQuery(query, variables, headers)
        } catch (_: SignInRefused) { // The token ended early: once more with a new one.
            token.invalidate(headers)
            spotifyQuery(query, variables, token.headers() ?: throw IllegalStateException(EXPIRED))
        } catch (e: QueryMoved) {
            // Spotify's web player was updated and its queries have new ids: read them from the player itself.
            if (!readQueryIds()) throw e
            spotifyQuery(query, variables, headers)
        }
    }

    private suspend fun readQueryIds(): Boolean {
        val url = token.bundle() ?: return false
        return withContext(Dispatchers.IO) {
            val script = Http.client.newCall(Request.Builder().url(url).header("User-Agent", SPOTIFY_USER_AGENT).build()).execute()
                .use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
            queryIdsIn(script).also { queryIds.putAll(it) }.isNotEmpty()
        }
    }

    companion object {
        /** Known to KnownText, so it is shown in the app's language. */
        const val EXPIRED = "Spotify sign-in expired."
    }
}

/**
 * The web player's queries, with the ids BitChord Desktop Revived had on 2026-12-23. Searching and changing the library are
 * as Spotifly (https://github.com/ralph/Spotifly, MIT) had them until 2026-12-21.
 */
internal enum class Query(val operation: String, val id: String) {
    LIBRARY("libraryV3", "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3"),
    PLAYLIST("fetchPlaylist", "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763"),
    LIKED("fetchLibraryTracks", "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"),
    PROFILE("profileAttributes", "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0"),
    SEARCH("searchTracks", "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751"),
    LIKE("addToLibrary", "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148"),
    UNLIKE("removeFromLibrary", "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148")
}

private fun failed(query: Query) = "Spotify's ${query.operation} query failed."

private class SignInRefused : IllegalStateException(SpotifyLibrary.EXPIRED)
internal class TooManyRequests(val waitSeconds: Long?) : IllegalStateException("Spotify returned HTTP 429.")
private class QueryMoved(query: Query) : IllegalStateException(failed(query))

/** Newer ids than [Query]'s own, once they had to be looked up. */
private val queryIds = ConcurrentHashMap<Query, String>()
private val json = Json { ignoreUnknownKeys = true; isLenient = true }
private const val PAGES_AT_ONCE = 4
/** How often a request is made again when it was too much at once, and the longest wait for that. */
private const val RETRIES = 3
private const val LONGEST_WAIT_S = 30L
private const val QUERY_URL = "https://api-partner.spotify.com/pathfinder/v2/query"

internal fun queryIdsIn(script: String): Map<Query, String> = Query.entries.mapNotNull { query ->
    Regex("\"${query.operation}\",\"(?:query|mutation)\",\"([0-9a-f]{64})\"").find(script)?.let { query to it.groupValues[1] }
}.toMap()

/** Asks the service behind Spotify's web player. [headers] carry the token. */
internal suspend fun spotifyQuery(query: Query, variables: JsonObject, headers: Map<String, String>): JsonObject = patiently { withContext(Dispatchers.IO) {
    val body = buildJsonObject {
        put("variables", variables)
        put("operationName", query.operation)
        putJsonObject("extensions") {
            putJsonObject("persistedQuery") {
                put("version", 1)
                put("sha256Hash", queryIds[query] ?: query.id)
            }
        }
    }
    val request = Request.Builder().url(QUERY_URL)
        .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .build()
    Http.client.newCall(request).execute().use { response ->
        val text = response.body?.string().orEmpty()
        when {
            "PersistedQueryNotFound" in text -> throw QueryMoved(query)
            response.code == 401 -> throw SignInRefused()
            response.code == 429 -> throw TooManyRequests(response.header("Retry-After")?.toLongOrNull())
            !response.isSuccessful -> throw IllegalStateException("Spotify returned HTTP ${response.code}.")
        }
        val root = json.parseToJsonElement(text).jsonObject
        if (root["data"] !is JsonObject) throw IllegalStateException(failed(query))
        root
    }
} }

/** Runs [ask], and again after the wait Spotify asks for when it was too much at once. */
internal suspend fun <T> patiently(ask: suspend () -> T): T {
    repeat(RETRIES) { before ->
        try {
            return ask()
        } catch (e: TooManyRequests) {
            val wait = e.waitSeconds ?: (2L shl before)
            if (wait > LONGEST_WAIT_S) throw e
            delay(wait * 1000)
        }
    }
    return ask()
}

/**
 * Every page, in order. The first says how many there are; the others are asked for [PAGES_AT_ONCE] at a time, as a long
 * library is dozens of them. [onPage] gets everything read so far. When Spotify gives only a part, that is all there is, or
 * it fails with the words [orFail].
 */
internal suspend fun <T> allPages(onPage: suspend (List<T>) -> Unit = {}, orFail: String? = null, page: suspend (Int) -> SpotifyPage<T>): List<T> = coroutineScope {
    val all = ArrayList<T>()
    var next = page(0)
    val size = next.read
    var offset = 0
    val coming = ArrayDeque<Pair<Int, Deferred<SpotifyPage<T>>>>()
    while (true) {
        all += next.items
        offset += next.read
        onPage(all.toList())
        if (next.read == 0 || offset >= next.total) break
        // A page came back shorter than the others: the ones asked for don't follow on it.
        if (coming.isNotEmpty() && coming.first().first != offset) {
            coming.forEach { it.second.cancel() }
            coming.clear()
        }
        while (coming.size < PAGES_AT_ONCE) {
            val from = (coming.lastOrNull()?.first?.plus(size)) ?: offset
            if (from >= next.total) break
            coming += from to async { page(from) }
        }
        next = coming.removeFirst().second.await()
    }
    coming.forEach { it.second.cancel() }
    check(orFail == null || offset >= next.total) { orFail.orEmpty() }
    all
}

private fun libraryVariables(offset: Int) = buildJsonObject {
    putJsonArray("filters") { add("Playlists") }
    put("order", null as String?)
    put("textFilter", "")
    putJsonArray("features") { listOf("LIKED_SONGS", "YOUR_EPISODES_V2", "PRERELEASES", "EVENTS").forEach { add(it) } }
    put("limit", 50)
    put("offset", offset)
    put("flatten", true)
    putJsonArray("expandedFolders") {}
    put("folderUri", null as String?)
    put("includeFoldersWhenFlattening", false)
}

private fun playlistVariables(playlistId: String, offset: Int) = buildJsonObject {
    put("uri", "spotify:playlist:$playlistId")
    put("offset", offset)
    put("limit", 100)
    put("enableWatchFeedEntrypoint", false)
}

private fun searchVariables(words: String) = buildJsonObject {
    put("searchTerm", words)
    put("offset", 0)
    put("limit", 10)
    put("numberOfTopResults", 10)
    put("includePreReleases", true)
    put("includeArtistHasConcertsField", false)
    put("includeAudiobooks", true)
    put("includeAuthors", true)
    put("includeEpisodeContentRatingsV2", false)
}

internal fun parseSearch(root: JsonObject): List<SpotifyTrack> {
    val tracks = root.at("data", "searchV2", "tracksV2") ?: throw IllegalStateException(failed(Query.SEARCH))
    return tracks.page { entry -> entry.at("item")?.let(::track) }.items
}

/** Whether Spotify changed the library: it answers a refusal like a success, only by another name. */
internal fun changedLibrary(root: JsonObject): Boolean =
    root.at("data", "addLibraryItems")?.text("__typename") == "AddLibraryItemsResponse" ||
        root.at("data", "removeLibraryItems")?.text("__typename") == "RemoveLibraryItemsResponse"

internal fun parsePlaylists(root: JsonObject): SpotifyPage<SpotifyPlaylist> {
    val library = root.at("data", "me", "libraryV3") ?: throw IllegalStateException("Spotify's libraryV3 query failed.")
    return library.page { entry ->
        val item = entry.at("item")
        val data = item?.at("data")?.takeIf { it.text("__typename") == "Playlist" }
        val uri = item?.text("_uri") ?: data?.text("uri")
        val name = data?.text("name")
        if (uri == null || name.isNullOrBlank()) null
        else SpotifyPlaylist(uri.substringAfterLast(':'), name, data.at("ownerV2", "data")?.text("name"), widest(data.at("images")?.list("items")?.firstOrNull()))
    }
}

internal fun parseTracks(root: JsonObject): SpotifyPage<SpotifyTrack> {
    val content = root.at("data", "playlistV2", "content") ?: throw IllegalStateException("Spotify's fetchPlaylist query failed.")
    return content.page { entry -> entry.at("itemV2")?.let(::track) }
}

/** Liked Songs, where each entry holds its track under another name. */
internal fun parseLiked(root: JsonObject): SpotifyPage<SpotifyTrack> {
    val tracks = root.at("data", "me", "library", "tracks") ?: throw IllegalStateException("Spotify's fetchLibraryTracks query failed.")
    return tracks.page { entry -> entry.at("track")?.let(::track) }
}

private fun track(wrapper: JsonObject): SpotifyTrack? {
    val data = wrapper.at("data") ?: return null
    val uri = wrapper.text("_uri") ?: data.text("uri") ?: data.text("_uri") ?: return null
    val title = data.text("name")?.trim().orEmpty()
    // Podcast episodes sit in playlists too, and YouTube Music has no song for them.
    if (title.isEmpty() || uri.startsWith("spotify:episode:")) return null
    val album = data.at("albumOfTrack")
    return SpotifyTrack(
        id = uri.substringAfterLast(':'),
        title = title,
        artist = data.at("artists")?.list("items").orEmpty().mapNotNull { it.at("profile")?.text("name")?.takeIf(String::isNotBlank) }.joinToString(", "),
        album = album?.text("name"),
        durationMs = (data.at("trackDuration") ?: data.at("duration"))?.number("totalMilliseconds") ?: 0,
        imageUrl = widest(album?.at("coverArt"))
    )
}

/** A picture's largest size: Spotify lists them in no fixed order. */
private fun widest(image: JsonObject?): String? =
    image?.list("sources")?.filter { it.text("url") != null }?.maxByOrNull { it.number("width") ?: 0 }?.text("url")

private fun <T> JsonObject.page(read: (JsonObject) -> T?): SpotifyPage<T> {
    val entries = list("items").orEmpty()
    return SpotifyPage(entries.mapNotNull(read), number("totalCount") ?: entries.size, entries.size)
}

private fun JsonObject.at(vararg path: String): JsonObject? = path.fold(this as JsonObject?) { from, key -> from?.get(key) as? JsonObject }
private fun JsonObject.list(key: String): List<JsonObject>? = (this[key] as? JsonArray)?.filterIsInstance<JsonObject>()
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.number(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
