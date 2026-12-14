package com.nuvio.app.features.thor

import co.touchlab.kermit.Logger
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.player.dualscreen.DualScreenAppBridge
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import com.nuvio.app.features.player.dualscreen.DualScreenPlayerState
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.streams.StreamLaunch
import com.nuvio.app.features.watched.WatchedRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private val log = Logger.withTag("MyChannels")

/** A show or movie in a channel's lineup. */
@Serializable
data class ChannelEntry(
    val type: String,
    val id: String,
    val name: String,
    val poster: String? = null,
)

@Serializable
enum class ChannelOrder(val label: String, val blurb: String) {
    InOrder("In order", "Shows take turns; episodes in order"),
    ShuffleShows("Shuffle shows", "A random show each time; episodes stay in order"),
    ShuffleAll("Shuffle everything", "Any episode of any show"),
}

/** Where a channel has got to: the next episode of each show, and what's been played this round. */
@Serializable
data class ChannelCursor(
    val positions: Map<String, Int> = emptyMap(),
    val played: List<String> = emptyList(),
    val lastEntryId: String? = null,
    val turn: Int = 0,
)

@Serializable
data class MyChannel(
    val id: String,
    val name: String,
    val entries: List<ChannelEntry> = emptyList(),
    val order: ChannelOrder = ChannelOrder.ShuffleShows,
    /** Nothing repeats until everything in the channel has played. */
    val noRepeats: Boolean = true,
    val cursor: ChannelCursor = ChannelCursor(),
)

/** Something waiting in Up Next: a movie, a specific episode, or "the next episode" of a show. */
@Serializable
data class QueueItem(
    val key: String,
    val type: String,
    val id: String,
    val name: String,
    val poster: String? = null,
    val videoId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
) {
    val label: String
        get() = if (season != null && episode != null) "$name · S$season E$episode" else name
}

@Serializable
data class MyChannelsData(
    val channels: List<MyChannel> = emptyList(),
    val queue: List<QueueItem> = emptyList(),
)

/** One planned airing on a channel. */
data class ChannelSlot(
    val entry: ChannelEntry,
    val meta: MetaDetails,
    val video: MetaVideo?,
    val cursorAfter: ChannelCursor,
) {
    val title: String get() = meta.name
    val subtitle: String?
        get() = video?.let { v ->
            val code = if (v.season != null && v.episode != null) "S${v.season} E${v.episode}" else null
            listOfNotNull(code, v.title.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { null }
        }
    val label: String get() = listOfNotNull(title, subtitle).joinToString(" · ")
    val image: String? get() = video?.thumbnail ?: meta.background ?: meta.poster
}

/** A channel on air: what's on now and what's coming. */
data class ChannelOnAir(
    val channelId: String,
    val channelName: String,
    val now: ChannelSlot? = null,
    val upcoming: List<ChannelSlot> = emptyList(),
    val tuning: Boolean = false,
    val message: String? = null,
)

/**
 * My Channels: your own 24/7 channels built from shows and movies, and the Up Next queue.
 * Playing an airing uses the normal source search with auto-pick, so each episode finds a source the
 * way "next episode" does. When an airing ends (or you skip), the next one starts: Up Next first,
 * then the channel.
 */
@OptIn(ExperimentalTime::class)
object MyChannels {
    private const val KEY = "thor_my_channels"
    private const val PLAN_AHEAD = 5
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()

    private val mutableData = MutableStateFlow(MyChannelsData())
    val data: StateFlow<MyChannelsData> = mutableData.asStateFlow()

    private val mutableOnAir = MutableStateFlow<ChannelOnAir?>(null)
    val onAir: StateFlow<ChannelOnAir?> = mutableOnAir.asStateFlow()

    /** The video id being started by a channel or the queue: its sources are picked automatically. */
    @kotlin.concurrent.Volatile
    private var pickId: String? = null
    @kotlin.concurrent.Volatile
    private var pickAtMs = 0L
    val autoPickVideoId: String?
        get() = pickId?.takeIf { now() - pickAtMs < 90_000 }

    private val metaCache = mutableMapOf<String, MetaDetails>()
    private var lastLaunchMs = 0L
    private var watchingStarted = false

    fun load() {
        val saved = ThorStore.get(KEY) ?: return
        runCatching { json.decodeFromString(MyChannelsData.serializer(), saved) }
            .onSuccess { mutableData.value = it }
            .onFailure { log.w(it) { "Couldn't read My Channels" } }
        watchPlayback()
    }

    private fun save(update: (MyChannelsData) -> MyChannelsData) {
        mutableData.update(update)
        ThorStore.put(KEY, json.encodeToString(MyChannelsData.serializer(), mutableData.value))
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    // ------------------------------------------------------------------ channels

    fun createChannel(name: String): MyChannel {
        val channel = MyChannel(id = "ch" + now().toString(36) + Random.nextInt(1000), name = name.ifBlank { "My channel" })
        save { it.copy(channels = it.channels + channel) }
        return channel
    }

    fun channel(id: String): MyChannel? = data.value.channels.firstOrNull { it.id == id }

    private fun updateChannel(id: String, change: (MyChannel) -> MyChannel) =
        save { d -> d.copy(channels = d.channels.map { if (it.id == id) change(it) else it }) }

    fun rename(id: String, name: String) = updateChannel(id) { it.copy(name = name.ifBlank { it.name }) }
    fun setOrder(id: String, order: ChannelOrder) = updateChannel(id) { it.copy(order = order, cursor = it.cursor.copy(played = emptyList())) }.also { replanIfOnAir(id) }
    fun setNoRepeats(id: String, on: Boolean) = updateChannel(id) { it.copy(noRepeats = on) }.also { replanIfOnAir(id) }
    fun deleteChannel(id: String) {
        if (onAir.value?.channelId == id) stop()
        save { d -> d.copy(channels = d.channels.filterNot { it.id == id }) }
    }

    fun addToChannel(id: String, entry: ChannelEntry) {
        updateChannel(id) { ch -> if (ch.entries.any { it.id == entry.id }) ch else ch.copy(entries = ch.entries + entry) }
        replanIfOnAir(id)
    }

    fun removeFromChannel(id: String, entryId: String) {
        updateChannel(id) { ch -> ch.copy(entries = ch.entries.filterNot { it.id == entryId }) }
        replanIfOnAir(id)
    }

    // ------------------------------------------------------------------ Up Next

    fun enqueue(item: QueueItem, playNext: Boolean) = save { d ->
        val rest = d.queue.filterNot { it.key == item.key }
        d.copy(queue = if (playNext) listOf(item) + rest else rest + item)
    }

    fun removeFromQueue(key: String) = save { d -> d.copy(queue = d.queue.filterNot { it.key == key }) }

    fun moveUp(key: String) = save { d ->
        val i = d.queue.indexOfFirst { it.key == key }
        if (i <= 0) d else d.copy(queue = d.queue.toMutableList().apply { add(i - 1, removeAt(i)) })
    }

    fun clearQueue() = save { it.copy(queue = emptyList()) }

    /** A movie, or a show's next unwatched episode, for the queue. */
    fun queueTitle(type: String, id: String, name: String, poster: String?, playNext: Boolean) =
        enqueue(QueueItem(key = "$type:$id:${now()}", type = type, id = id, name = name, poster = poster), playNext)

    // ------------------------------------------------------------------ on air

    /** Something should follow the current video: Up Next, or a channel. */
    fun takesOverNext(): Boolean = data.value.queue.isNotEmpty() || onAir.value != null

    /** "Up next" text for the remote, when a channel or the queue decides what's next. */
    fun upNextLabel(): String? {
        data.value.queue.firstOrNull()?.let { return "Up Next: ${it.label}" }
        val air = onAir.value ?: return null
        return air.upcoming.firstOrNull()?.let { "Next on ${air.channelName}: ${it.label}" }
    }

    fun start(channelId: String) {
        val channel = channel(channelId) ?: return
        if (channel.entries.isEmpty()) {
            mutableOnAir.value = ChannelOnAir(channelId, channel.name, message = "Add shows or movies to this channel first")
            return
        }
        mutableOnAir.value = ChannelOnAir(channelId, channel.name, tuning = true)
        scope.launch {
            lock.withLock { plan(channelId) }
            playNextNow(fromChannelStart = true)
        }
    }

    fun stop() {
        mutableOnAir.value = null
        pickId = null
    }

    /** Skip to what's next (the remote's Next button, or the end of the video). */
    fun skip() {
        scope.launch { playNextNow(fromChannelStart = false) }
    }

    private fun replanIfOnAir(channelId: String) {
        if (onAir.value?.channelId != channelId) return
        scope.launch { lock.withLock { plan(channelId) } }
    }

    /** Fills the upcoming list from the channel's saved position. */
    private suspend fun plan(channelId: String) {
        val channel = channel(channelId) ?: return
        val upcoming = mutableListOf<ChannelSlot>()
        var cursor = channel.cursor
        val random = Random(now())
        var guard = 0
        while (upcoming.size < PLAN_AHEAD && guard++ < PLAN_AHEAD * 6) {
            val slot = pickNext(channel, cursor, random) ?: break
            upcoming += slot
            cursor = slot.cursorAfter
        }
        mutableOnAir.update { air ->
            if (air?.channelId != channelId) air
            else air.copy(
                upcoming = upcoming,
                message = if (upcoming.isEmpty()) "Couldn't find any episodes for this channel's lineup" else null,
            )
        }
    }

    private suspend fun meta(entry: ChannelEntry): MetaDetails? {
        metaCache[entry.id]?.let { return it }
        val fetched = runCatching { MetaDetailsRepository.fetch(entry.type, entry.id) }.getOrNull() ?: return null
        metaCache[entry.id] = fetched
        return fetched
    }

    /** A show's episodes in watching order (no specials); a movie is a list of one (null). */
    private fun episodes(meta: MetaDetails): List<MetaVideo?> {
        val videos = meta.videos
            .filter { (it.season ?: 1) > 0 && it.available }
            .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
        return if (videos.isEmpty() || meta.type == "movie") listOf(null) else videos
    }

    private suspend fun pickNext(channel: MyChannel, cursor: ChannelCursor, random: Random): ChannelSlot? {
        val entries = channel.entries
        if (entries.isEmpty()) return null
        return when (channel.order) {
            ChannelOrder.ShuffleAll -> pickShuffled(channel, cursor, random)
            ChannelOrder.InOrder, ChannelOrder.ShuffleShows -> {
                // A show is "done" for this round once all its episodes have aired (with no repeats).
                val lists = mutableMapOf<String, List<MetaVideo?>>()
                val metas = mutableMapOf<String, MetaDetails>()
                for (entry in entries) {
                    val m = meta(entry) ?: continue
                    metas[entry.id] = m
                    lists[entry.id] = episodes(m)
                }
                if (metas.isEmpty()) return null
                fun done(entry: ChannelEntry, c: ChannelCursor): Boolean =
                    channel.noRepeats && (c.positions[entry.id] ?: 0) >= (lists[entry.id]?.size ?: 0)
                var c = cursor
                var available = entries.filter { it.id in metas && !done(it, c) }
                if (available.isEmpty()) {
                    // Everything has aired: a new round from the first episode.
                    c = c.copy(positions = emptyMap())
                    available = entries.filter { it.id in metas }
                }
                val entry = if (channel.order == ChannelOrder.InOrder) {
                    val ordered = entries.filter { e -> available.any { it.id == e.id } }
                    ordered[c.turn.mod(ordered.size)]
                } else {
                    val choices = available.filter { it.id != c.lastEntryId }.ifEmpty { available }
                    choices[random.nextInt(choices.size)]
                }
                val list = lists.getValue(entry.id)
                val position = (c.positions[entry.id] ?: 0).let { if (it >= list.size) 0 else it }
                ChannelSlot(
                    entry = entry,
                    meta = metas.getValue(entry.id),
                    video = list[position],
                    cursorAfter = c.copy(
                        positions = c.positions + (entry.id to position + 1),
                        lastEntryId = entry.id,
                        turn = c.turn + 1,
                    ),
                )
            }
        }
    }

    private suspend fun pickShuffled(channel: MyChannel, cursor: ChannelCursor, random: Random): ChannelSlot? {
        val pool = mutableListOf<Triple<ChannelEntry, MetaDetails, MetaVideo?>>()
        for (entry in channel.entries) {
            val m = meta(entry) ?: continue
            episodes(m).forEach { pool += Triple(entry, m, it) }
        }
        if (pool.isEmpty()) return null
        fun key(t: Triple<ChannelEntry, MetaDetails, MetaVideo?>) = t.first.id + "|" + (t.third?.id ?: t.second.id)
        var played = cursor.played
        var choices = if (channel.noRepeats) pool.filter { key(it) !in played } else pool
        if (choices.isEmpty()) {
            played = emptyList()
            choices = pool
        }
        val notSameShow = choices.filter { it.first.id != cursor.lastEntryId }.ifEmpty { choices }
        val pick = notSameShow[random.nextInt(notSameShow.size)]
        return ChannelSlot(
            entry = pick.first,
            meta = pick.second,
            video = pick.third,
            cursorAfter = cursor.copy(played = (played + key(pick)).takeLast(5000), lastEntryId = pick.first.id),
        )
    }

    /** Starts what's next: the queue first, then the channel. */
    private suspend fun playNextNow(fromChannelStart: Boolean) {
        val nowMs = now()
        if (!fromChannelStart && nowMs - lastLaunchMs < 8_000) return // one skip at a time
        lastLaunchMs = nowMs

        val queued = data.value.queue.firstOrNull()
        if (queued != null && !fromChannelStart) {
            removeFromQueue(queued.key)
            launchQueueItem(queued)
            return
        }

        val air = onAir.value ?: return
        val slot = lock.withLock {
            if (air.upcoming.isEmpty()) plan(air.channelId)
            val next = onAir.value?.upcoming?.firstOrNull() ?: return@withLock null
            // Remember the channel's place, so it carries on from here next time.
            updateChannel(air.channelId) { it.copy(cursor = next.cursorAfter) }
            mutableOnAir.update { it?.copy(now = next, upcoming = it.upcoming.drop(1), tuning = false) }
            next
        }
        if (slot == null) {
            mutableOnAir.update { it?.copy(tuning = false, message = "Nothing to play on this channel") }
            return
        }
        startAiring(slot.entry.type, slot.meta, slot.video)
        scope.launch { lock.withLock { topUp(air.channelId) } }
    }

    /** Keeps the upcoming list full after one airs. */
    private suspend fun topUp(channelId: String) {
        val air = onAir.value ?: return
        if (air.channelId != channelId) return
        val channel = channel(channelId) ?: return
        var cursor = air.upcoming.lastOrNull()?.cursorAfter ?: channel.cursor
        val random = Random(now())
        val more = mutableListOf<ChannelSlot>()
        var guard = 0
        while (air.upcoming.size + more.size < PLAN_AHEAD && guard++ < PLAN_AHEAD * 4) {
            val slot = pickNext(channel, cursor, random) ?: break
            more += slot
            cursor = slot.cursorAfter
        }
        mutableOnAir.update { if (it?.channelId == channelId) it.copy(upcoming = it.upcoming + more) else it }
    }

    private suspend fun launchQueueItem(item: QueueItem) {
        val entry = ChannelEntry(item.type, item.id, item.name, item.poster)
        val m = meta(entry)
        if (m == null) {
            log.w { "Couldn't load ${item.name} for Up Next" }
            return
        }
        val video = when {
            item.videoId != null -> m.videos.firstOrNull { it.id == item.videoId }
            m.type == "movie" -> null
            else -> episodes(m).firstOrNull { v ->
                v != null && !WatchedRepository.isWatched(id = m.id, type = m.type, season = v.season, episode = v.episode)
            } ?: episodes(m).firstOrNull()
        }
        startAiring(item.type, m, video)
    }

    private suspend fun startAiring(type: String, meta: MetaDetails, video: MetaVideo?) {
        val videoId = video?.id ?: meta.id
        pickId = videoId
        pickAtMs = now()
        val streamLaunch = StreamLaunch(
            profileId = ProfileRepository.activeProfileId,
            type = meta.type.ifBlank { type },
            videoId = videoId,
            parentMetaId = meta.id,
            parentMetaType = meta.type.ifBlank { type },
            title = meta.name,
            logo = meta.logo,
            poster = meta.poster,
            background = meta.background,
            seasonNumber = video?.season,
            episodeNumber = video?.episode,
            episodeTitle = video?.title,
            episodeThumbnail = video?.thumbnail,
            resumePositionMs = 0L,
            startFromBeginning = true,
        )
        withContext(Dispatchers.Main) {
            DualScreenAppBridge.navigator?.openStreams(streamLaunch)
        }
    }

    // ------------------------------------------------------------------ following playback

    /** Starts the next airing when a video ends (or is closed right at its end). */
    private fun watchPlayback() {
        if (watchingStarted) return
        watchingStarted = true
        scope.launch {
            var last: DualScreenPlayerState? = null
            DualScreenBridge.state.collect { state ->
                val previous = last
                last = state
                if (state != null && pickId != null && state.positionMs > 0) {
                    // The airing has started: later source searches are back to normal.
                    pickId = null
                }
                if (!takesOverNext()) return@collect
                val endedNow = state?.isEnded == true && previous?.isEnded != true
                val closedAtEnd = state == null && previous != null && previous.durationMs > 0 &&
                    previous.durationMs - previous.positionMs < 45_000
                if (endedNow || closedAtEnd) playNextNow(fromChannelStart = false)
            }
        }
    }
}
