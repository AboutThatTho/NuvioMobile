package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Liked Songs, the playlists made here and the Spotify sign-in, for Setup Sync, profile by profile and also while Music is
 * closed. Backups have the songs only.
 * Songs that play from this device or its own servers stay here: another device couldn't play them.
 */
internal object MusicLibrarySync {
    /** One profile's list as it travels. [new] until a sync has written it here: what is missing from it was never here. */
    class Entry(val value: String, val new: String? = null, val gone: Boolean = false)

    private const val NOTES = "nuvio_music_sync"
    private const val LIKED = "liked"
    private const val PLAYLISTS = "playlists"
    /** The Spotify sign-in; blank once signed out. */
    private const val SPOTIFY = "spotify"
    private val all = listOf(LIKED, PLAYLISTS, SPOTIFY)
    /** More than this would leave no room for the rest of the setup. */
    private const val MAX_SONGS = 10_000
    private val json = Json { ignoreUnknownKeys = true }
    private val songs = ListSerializer(StoredSong.serializer())
    private val lists = ListSerializer(StoredPlaylist.serializer())

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val opened = HashMap<String, SharedPreferences>()
    /** What was exported last and from what, by profile and list: it is asked for several times in one sync. */
    private val exported = HashMap<String, Pair<Any, String>>()

    /** Liked Songs, a playlist or the Spotify sign-in changed here. */
    fun changed() = listeners.forEach { it() }

    fun observe(onChange: () -> Unit): AutoCloseable {
        listeners += onChange
        return AutoCloseable { listeners -= onChange }
    }

    private fun notes(context: Context) = context.applicationContext.getSharedPreferences(NOTES, Context.MODE_PRIVATE) // sync-check: ok: what this device has synced already, its own bookkeeping
    private fun exists(context: Context, id: Int, name: String = MusicLibraryStore.PREFS_NAME) =
        File(context.applicationInfo.dataDir, "shared_prefs/${name}_p$id.xml").exists()
    private fun prefs(context: Context, id: Int, name: String = MusicLibraryStore.PREFS_NAME) =
        opened.getOrPut("${name}_p$id") { MusicSecurePreferencesStore.create(context.applicationContext, "${name}_p$id") }
    /** Songs may still have been found wrongly here, until Music opens ([MusicSpotifyStore.forgetGuesses]): nothing comes or goes before that. */
    private fun guessed(context: Context, id: Int) =
        File(context.filesDir, "${MusicSpotifyStore.GUESSES}_p$id").exists() && !File(context.filesDir, "${MusicSpotifyMatcher.FILE}_p$id").exists()
    private fun runtime(id: Int) = MusicRuntime.current?.takeIf { it.profile == id && !it.removed }
    private fun open(id: Int) = runtime(id)?.musicLibrary?.takeIf { it.isOpen }

    /** Every profile's lists, by "<profile>.<list>". One that can't be read is left out, never taken for an empty one. */
    @Synchronized
    fun export(context: Context): Map<String, Entry> {
        val out = LinkedHashMap<String, Entry>()
        val notes = notes(context)
        for (id in 1..ProfileManager.MAX_PROFILES) {
            if (guessed(context, id)) continue
            if (!exists(context, id) && open(id) == null) {
                // The number can be given to a new profile, which must not get the removed one's songs.
                if (notes.getBoolean("$id.gone", false)) for (list in listOf(LIKED, PLAYLISTS)) out["$id.$list"] = Entry("[]", gone = true)
                continue
            }
            runCatching {
                val library = open(id)
                if (library == null) MusicSaver.finish()
                fun add(list: String, value: String?) {
                    if (value == null) return
                    val key = "$id.$list"
                    out[key] = Entry(value, if (notes.getBoolean("$key.in_step", false)) null else token(notes, key))
                }
                val liked: Any? = if (library != null) library.liked.value else prefs(context, id).getString(MusicLibraryStore.KEY_LIKED, null)
                val playlists: Any? = if (library != null) library.playlists.value else prefs(context, id).getString(MusicLibraryStore.KEY_PLAYLISTS, null)
                fun saved(key: String) = library == null || prefs(context, id).contains(key)
                add(LIKED, value("$id.$LIKED", liked, songs, saved(MusicLibraryStore.KEY_LIKED)) { all -> all.mapNotNull { it.portable() } })
                add(PLAYLISTS, value("$id.$PLAYLISTS", playlists, lists, saved(MusicLibraryStore.KEY_PLAYLISTS)) { all -> all.map { list -> list.copy(songs = list.songs.mapNotNull { it.portable() }) } })
            }.onFailure { Log.w("MusicLibrarySync", "a library couldn't be read", it) }
        }
        if (out.values.sumOf { it.value.split("\"videoId\"").size - 1 } > MAX_SONGS) {
            com.nuvio.tv.livetv.model.LiveTvLoadReport.add("Setup Sync: more than $MAX_SONGS songs, so Liked Songs and playlists stay on this device")
            out.clear()
        }
        for (id in 1..ProfileManager.MAX_PROFILES) {
            if (exists(context, id, MusicSpotifyWebSessionStore.PREFS)) {
                runCatching { MusicSpotifyWebSessionStore.read(prefs(context, id, MusicSpotifyWebSessionStore.PREFS)) }.getOrNull()
                    ?.let { out["$id.$SPOTIFY"] = Entry(it) }
            } else if (notes.getBoolean("$id.gone", false)) out["$id.$SPOTIFY"] = Entry("", gone = true)
        }
        return out
    }

    private fun token(notes: SharedPreferences, key: String) = notes.getString("$key.new", null)
        ?: UUID.randomUUID().toString().take(12).also { notes.edit().putString("$key.new", it).apply() }

    private fun <T> value(key: String, from: Any?, type: KSerializer<List<T>>, saved: Boolean, portable: (List<T>) -> List<T>): String? {
        if (from == null) return null
        exported[key]?.let { (before, text) -> if (before === from || before is String && before == from) return text }
        @Suppress("UNCHECKED_CAST")
        val all = if (from is String) json.decodeFromString(type, from) else from as List<T>
        // Never saved and nothing in it: this device has no say.
        if (all.isEmpty() && !saved && key !in exported) return null
        return json.encodeToString(type, portable(all)).also { exported[key] = from to it }
    }

    /** Makes the list [key] the one in [value]; this device's own songs stay in it. [inStep]: from a sync, so the next one can tell what was taken off here. */
    @Synchronized
    fun restore(context: Context, key: String, value: String, inStep: Boolean) {
        val (id, list) = parse(key) ?: return
        if (list == SPOTIFY) return restoreSignIn(context, id, value)
        if (guessed(context, id)) return
        val before = exported[key]?.second
        val there = value != "[]" || exists(context, id) || open(id) != null
        if (there && value != before) {
            val library = open(id)
            if (list == LIKED) {
                val incoming = json.decodeFromString(songs, value)
                val change = { here: List<StoredSong> -> withOwn(incoming, here) }
                if (library != null) library.changeLiked(change) else write(context, id, MusicLibraryStore.KEY_LIKED, songs, change)
            } else {
                val incoming = json.decodeFromString(lists, value)
                val change = { here: List<StoredPlaylist> ->
                    val own = here.associateBy { it.id }
                    incoming.map { it.copy(songs = withOwn(it.songs, own[it.id]?.songs.orEmpty())) }
                }
                if (library != null) library.changePlaylists(change) else write(context, id, MusicLibraryStore.KEY_PLAYLISTS, lists, change)
            }
        }
        val edit = notes(context).edit()
        if (value != "[]") edit.remove("$id.gone")
        if (inStep) edit.putBoolean("$key.in_step", true).remove("$key.new")
        edit.apply()
    }

    private fun restoreSignIn(context: Context, id: Int, value: String) {
        val name = MusicSpotifyWebSessionStore.PREFS
        if (value.isBlank() && !exists(context, id, name)) return
        val prefs = prefs(context, id, name)
        val before = MusicSpotifyWebSessionStore.read(prefs)
        if (before == value) return
        val same = MusicSpotifyWebSessionStore.sameAccount(before, value)
        // Kept before anything else: the next sync must not take the old one for a change made here.
        MusicSpotifyWebSessionStore.write(prefs, value)
        val open = runtime(id)
        when {
            open != null -> open.musicSpotify.signInSynced(context.applicationContext, same)
            !same -> MusicSpotifyStore.FILES.forEach { File(context.filesDir, "${it}_p$id").delete() }
        }
    }

    private fun <T> write(context: Context, id: Int, key: String, type: KSerializer<List<T>>, change: (List<T>) -> List<T>) {
        MusicSaver.finish()
        val prefs = prefs(context, id)
        val here = runCatching { prefs.getString(key, null)?.let { json.decodeFromString(type, it) } }.getOrNull().orEmpty()
        prefs.edit().putString(key, json.encodeToString(type, change(here))).commit()
    }

    fun parse(key: String): Pair<Int, String>? {
        val id = key.substringBefore('.').toIntOrNull()?.takeIf { it in 1..ProfileManager.MAX_PROFILES } ?: return null
        return key.substringAfter('.', "").takeIf { it in all }?.let { id to it }
    }

    /** The key of a sign-in, not of a list. */
    fun isSignIn(key: String) = parse(key)?.second == SPOTIFY

    /** The profile was removed, here or on another device. */
    @Synchronized
    fun removeProfile(context: Context, id: Int, everywhere: Boolean) {
        opened.keys.removeAll { it.endsWith("_p$id") }
        val notes = notes(context)
        val edit = notes.edit()
        notes.all.keys.filter { it.startsWith("$id.") }.forEach(edit::remove)
        if (everywhere) edit.putBoolean("$id.gone", true)
        edit.commit()
        exported.keys.removeAll { it.startsWith("$id.") }
    }

    /** Runs [import], which writes an older version's library over [prefs], and keeps what a sync had put there. */
    fun keepingSynced(prefs: SharedPreferences, import: () -> Unit) {
        val synced = listOf(LIKED to MusicLibraryStore.KEY_LIKED, PLAYLISTS to MusicLibraryStore.KEY_PLAYLISTS).associateWith { prefs.getString(it.second, null) }
        import()
        for ((name, before) in synced) {
            val now = prefs.getString(name.second, null)
            if (before != null && now != null && before != now) prefs.edit().putString(name.second, combine("1.${name.first}", null, now, before) ?: before).commit()
        }
    }

    /** What plays on any device, without the file it has here. */
    private fun StoredSong.portable(): StoredSong? = when {
        videoId.isBlank() -> null
        ':' in videoId && !toSong().isUnmatchedSpotify -> null
        localUri == null && localPath == null -> this
        else -> copy(localUri = null, localPath = null)
    }

    /** [incoming], with the files this device has for its songs, and the songs only this device has where they were. */
    private fun withOwn(incoming: List<StoredSong>, here: List<StoredSong>): List<StoredSong> {
        val files = here.filter { it.localUri != null || it.localPath != null }.associateBy { it.videoId }
        val synced = if (files.isEmpty()) incoming else incoming.map { song -> files[song.videoId]?.let { song.copy(localUri = it.localUri, localPath = it.localPath) } ?: song }
        return inOrder(synced, here.map { it.videoId }, here.filter { it.portable() == null }) { it.videoId }
    }

    // ------------------------------------------------------------------ two devices' lists

    /**
     * Two devices' lists as one: what either added is kept, and only what someone took off since [base] goes. Null: one of
     * them can't be read. [base] null: nothing was agreed on yet.
     */
    fun combine(key: String, base: String?, here: String, there: String): String? = when {
        here == there || base == here -> there
        base == there -> here
        isSignIn(key) -> there.ifBlank { here }
        else -> runCatching {
            if (parse(key)?.second == LIKED) {
                json.encodeToString(songs, combineSongs(base?.let { json.decodeFromString(songs, it) }, json.decodeFromString(songs, here), json.decodeFromString(songs, there)))
            } else {
                json.encodeToString(lists, combineLists(base?.let { json.decodeFromString(lists, it) }.orEmpty(), json.decodeFromString(lists, here), json.decodeFromString(lists, there)))
            }
        }.getOrNull()
    }

    private fun combineSongs(before: List<StoredSong>?, here: List<StoredSong>, there: List<StoredSong>): List<StoredSong> {
        val all = combineItems(before, here, there) { it.videoId }
        // One device found the YouTube Music song of a Spotify one, which keeps Spotify's names, and the other hasn't yet.
        // Both on one device are two songs of the same name.
        val sides = listOf(here, there).map { side -> side.mapTo(HashSet()) { it.videoId } }
        val found = all.filterNot { it.toSong().isUnmatchedSpotify }.groupBy { it.title to it.artist }
        return all.filterNot { song ->
            song.toSong().isUnmatchedSpotify &&
                found[song.title to song.artist].orEmpty().any { match -> sides.none { song.videoId in it && match.videoId in it } }
        }
    }

    private fun combineLists(before: List<StoredPlaylist>, here: List<StoredPlaylist>, there: List<StoredPlaylist>): List<StoredPlaylist> {
        val was = before.associateBy { it.id }
        val mine = here.associateBy { it.id }
        return combineItems(before, here, there) { it.id }.map { list ->
            val own = mine[list.id] ?: return@map list
            val theirs = there.firstOrNull { it.id == list.id } ?: return@map list
            val old = was[list.id]
            list.copy(
                name = if (old != null && old.name != own.name) own.name else theirs.name,
                songs = when (old?.songs) {
                    own.songs -> theirs.songs
                    theirs.songs -> own.songs
                    else -> combineSongs(old?.songs, own.songs, theirs.songs)
                }
            )
        }
    }

    private fun <T> combineItems(before: List<T>?, here: List<T>, there: List<T>, id: (T) -> String): List<T> {
        val was = before.orEmpty().mapTo(HashSet(), id)
        val mine = here.mapTo(HashSet(), id)
        val theirs = there.mapTo(HashSet(), id)
        val kept = there.filter { id(it) in mine || id(it) !in was }
        return inOrder(kept, here.map(id), here.filter { id(it) !in theirs && id(it) !in was }, id)
    }
}

/** [list] with [new] put in: each after the item before it in [order], or first of all. */
internal fun <T> inOrder(list: List<T>, order: List<String>, new: List<T>, id: (T) -> String): List<T> {
    val present = list.mapTo(HashSet(), id)
    val adding = new.filter { id(it) !in present }.associateBy(id)
    if (adding.isEmpty()) return list
    // The new items that follow each one here, and those before all of them ("").
    val following = HashMap<String, MutableList<T>>()
    var after = ""
    for (one in order.distinct()) {
        if (one in present) after = one else adding[one]?.let { following.getOrPut(after) { ArrayList() } += it }
    }
    return following[""].orEmpty() + list.flatMap { listOf(it) + following[id(it)].orEmpty() }
}
