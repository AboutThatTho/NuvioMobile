package com.nuvio.tv.livetv.lists

import com.nuvio.tv.core.util.withAppLocale
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineExceptionHandler
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.core.torrent.TorrentSettings
import com.nuvio.tv.core.trakt.TraktPublicListSourceResolver
import com.nuvio.tv.data.local.CollectionsDataStore
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.remote.api.TorboxApi
import com.nuvio.tv.domain.model.AddonCatalogCollectionSource
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TraktCollectionSource
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.StreamRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import com.nuvio.tv.livetv.data.editListChannelSchedules
import com.nuvio.tv.livetv.data.saveListChannelDefs

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ListChannelsEntryPoint {
    fun addonRepository(): AddonRepository
    fun catalogRepository(): CatalogRepository
    fun metaRepository(): MetaRepository
    fun tmdbService(): com.nuvio.tv.core.tmdb.TmdbService
    fun streamRepository(): StreamRepository
    fun libraryRepository(): LibraryRepository
    fun collectionsDataStore(): CollectionsDataStore
    fun tmdbResolver(): TmdbCollectionSourceResolver
    fun traktResolver(): TraktPublicListSourceResolver
    fun watchedItems(): WatchedItemsPreferences
    fun playerSettings(): PlayerSettingsDataStore
    fun directDebridResolver(): DirectDebridResolver
    fun debridSettings(): DebridSettingsDataStore
    fun torboxApi(): TorboxApi
    fun torrentSettings(): TorrentSettings
    fun okHttpClient(): OkHttpClient
    fun liveTvPreferences(): com.nuvio.tv.livetv.data.LiveTvPreferences
}

/** No stream could be found for what is on a list channel right now. */
class ListChannelUnavailableException(message: String) : Exception(message)

/** An entry of a list, as far as scheduling needs it. */
internal data class ListItem(val id: String, val type: String, val name: String, val poster: String?, val description: String?)

/**
 * Channels made from the viewer's lists, played as if they were live. Each channel has a
 * schedule: its lists' items (movies and shows mixed) in a fixed shuffled order, one after the
 * other, each lasting as long as it runs. A show plays its next episode that neither the viewer
 * nor this channel has played. The schedule is kept on the device and carried on as time
 * passes; tuning in joins the programme on now part-way through, and the next one starts when
 * it ends. Streams come from the viewer's addons, the way a film's do.
 */
internal object ListChannels {
    private const val TAG = "ListChannels"
    private const val HORIZON_MS = 26L * 60 * 60 * 1000
    private const val KEEP_PAST_MS = 6L * 60 * 60 * 1000
    private const val MAX_SLOTS = 150
    private const val MAX_PER_LIST = 60
    private const val POOL_TTL_MS = 20L * 60 * 1000
    private const val TICK_MS = 60_000L
    private const val PENDING_TORRENT_MS = 3L * 60 * 1000
    private const val NETWORK_TIMEOUT_MS = 20_000L
    private const val TMDB_MISS_TTL_MS = 10L * 60 * 1000
    private const val DEFAULT_MOVIE_MIN = 100
    private const val DEFAULT_EPISODE_MIN = 45
    private const val MAX_BUILD_FAILURES = 6
    /** A channel is tuned in to with at least this much ahead; its schedule is carried on long before. */
    private const val LEAST_AHEAD_MS = 3L * 60 * 60 * 1000
    /** The next programme's link is looked for this long before it starts. */
    private const val READY_AHEAD_MS = 4L * 60 * 1000

    // Background work (schedules, preparing ahead) must never take the app down.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, error -> Log.w(TAG, "Background work failed", error) },
    )
    private val mutex = Mutex()
    private val channelLocks = ConcurrentHashMap<String, Mutex>()
    private val _channels = MutableStateFlow<List<ListChannel>>(emptyList())
    val channels: StateFlow<List<ListChannel>> = _channels.asStateFlow()

    @Volatile private var slotsById: Map<String, List<ListSlot>> = emptyMap()
    @Volatile private var store: ListChannelStore? = null
    @Volatile private var profileId = -1
    private var appContext: Context? = null
    private var tickJob: Job? = null
    private val links = ListChannelLinks(scope, { appContext }, ::deps, { store }, { text, title -> toast(text, title) })
    private val poolCache = HashMap<String, Pair<Long, List<ListItem>>>()
    /** Channels whose programme was left early: the next resolve moves on from it rather than replaying it. */
    private val leftEarly = ConcurrentHashMap<String, Long>()
    /** The programme each channel was last opened on, for where in it playback starts. */
    private val opened = ConcurrentHashMap<String, ListSlot>()
    /** Programmes already looked at ahead (by episode or film id: for Torbox, and to have their link ready), so each is looked at once. */
    private val prepared: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** The peer-to-peer stream a list channel (by its link) last resolved to, played by the torrent engine. */
    private val torrents = ConcurrentHashMap<String, Stream>()
    /** The channel whose torrent was last handed to the player, until its local link is known. */
    @Volatile private var pendingTorrentChannel: String? = null
    @Volatile private var pendingTorrentAtMs = 0L
    /** The channel the player is showing right now (its id), or null: the only time anything is prepared ahead. */
    @Volatile private var watchingChannelId: String? = null

    /** Set by Live TV: the list of channels changed. */
    @Volatile var channelsListener: () -> Unit = {}
    /** Set by Live TV: what is on now moved on. */
    @Volatile var programmesListener: () -> Unit = {}

    /** The list channels as Live TV channels, for the guide. */
    private val _liveChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val liveChannelsFlow: StateFlow<List<LiveChannel>> = _liveChannels.asStateFlow()

    /** Every list channel's scheduled programmes, by channel key, for the guide. */
    private val _programmes = MutableStateFlow<Map<String, List<EpgProgram>>>(emptyMap())
    val programmesFlow: StateFlow<Map<String, List<EpgProgram>>> = _programmes.asStateFlow()

    private fun onChannelsChanged() {
        _liveChannels.value = liveChannels()
        channelsListener()
    }

    private fun onProgrammesChanged() {
        _programmes.value = slotsById.entries.associate { (id, slots) -> listChannelGuideKey(id) to slots.map { it.toProgramme() } }
        programmesListener()
    }


    private fun deps(): ListChannelsEntryPoint =
        EntryPointAccessors.fromApplication(appContext!!, ListChannelsEntryPoint::class.java)

    /** Loads [profileId]'s channels and starts keeping their schedules up to date. Reads files: not on the main thread. */
    fun attach(context: Context, profileId: Int) {
        if (this.profileId == profileId && store != null) return
        detach()
        val app = context.applicationContext
        appContext = app
        this.profileId = profileId
        val saved = ListChannelStore(app, profileId)
        val list = saved.channels()
        NuvioChannels.init(app)
        val initialSlots = HashMap<String, List<ListSlot>>()
        (list + NuvioChannels.all).forEach { initialSlots[it.id] = saved.slots(it.id) }
        slotsById = initialSlots
        store = saved
        _channels.value = list
        onChannelsChanged()
        onProgrammesChanged()
        tickJob = scope.launch {
            while (isActive) {
                keepSchedulesCurrent()
                delay(TICK_MS)
            }
        }
        followSyncedDefinitions()
    }

    fun detach() {
        tickJob?.cancel()
        tickJob = null
        defsJob?.cancel()
        defsJob = null
        defsWrites.set(0)
        store = null
        profileId = -1
        slotsById = emptyMap()
        opened.clear()
        prepared.clear()
        links.clear()
        sharedSchedules = null
        torrents.clear()
        channelLocks.clear()
        pendingTorrentChannel = null
        watchingChannelId = null
        synchronized(poolCache) { poolCache.clear() }
        _channels.value = emptyList()
        _liveChannels.value = emptyList()
        _programmes.value = emptyMap()
    }

    // region Channels

    fun create(name: String, refs: List<ListRef>): ListChannel =
        ListChannel(
            id = "${System.currentTimeMillis()}-${(0..9999).random()}",
            name = name.trim(),
            refs = refs,
            seed = java.util.Random().nextLong(),
        ).also(::save)

    /** Adds [channel] or replaces the one with its id. Other lists mean a new schedule. */
    fun save(channel: ListChannel) {
        val saved = store ?: return
        val before = _channels.value.firstOrNull { it.id == channel.id }
        val list = if (before == null) _channels.value + channel else _channels.value.map { if (it.id == channel.id) channel else it }
        if (before != null && before.refs.map(ListRef::key) != channel.refs.map(ListRef::key)) resetSchedule(channel.id, saved)
        saved.saveChannels(list)
        _channels.value = list
        onChannelsChanged()
        mirrorDefinitions()
        scope.launch { runCatching { extend(channel, System.currentTimeMillis()) }; onProgrammesChanged() }
    }

    fun remove(id: String) {
        val saved = store ?: return
        val list = _channels.value.filterNot { it.id == id }
        resetSchedule(id, saved)
        saved.saveChannels(list)
        _channels.value = list
        onChannelsChanged()
        mirrorDefinitions()
    }

    // region Backup and sync of the viewer's own channels

    private var defsJob: Job? = null
    /** Saves to the synced store still running; while one is, what the store shows is not yet what was just saved. */
    private val defsWrites = java.util.concurrent.atomic.AtomicInteger(0)

    /** Puts this profile's own channels (not the My Lists ones) into the settings store, which Drive and cloud sync carry. */
    private fun mirrorDefinitions() {
        val saved = store ?: return
        val json = saved.definitionsJson(_channels.value)
        val forProfile = profileId
        val live = runCatching { deps().liveTvPreferences() }.getOrNull() ?: return
        defsWrites.incrementAndGet()
        scope.launch {
            try { runCatching { live.saveListChannelDefs(forProfile, json) } } finally { defsWrites.decrementAndGet() }
        }
    }

    /**
     * Another TV (or a restore after a reinstall) changed this profile's channels in the synced store: take them. When the store has
     * nothing yet (never saved), what this TV has is put there instead, so the channels made before this existed are backed up too.
     */
    private fun followSyncedDefinitions() {
        val live = runCatching { deps().liveTvPreferences() }.getOrNull() ?: return
        defsJob?.cancel()
        defsJob = scope.launch {
            launch { live.listChannelSchedules.collect { json -> followSharedSchedules(json) } }
            live.listChannelDefs.collect { json -> if (defsWrites.get() == 0) applySyncedDefinitions(json) }
        }
    }

    /** The schedules this account's devices share, as this one last saw them; null until read. */
    @Volatile private var sharedSchedules: Map<String, SharedSchedule>? = null

    private fun scheduleOf(channel: ListChannel, slots: List<ListSlot>, state: ListChannelState, now: Long) = SharedSchedule(
        source = ListChannelSharing.sourceOf(channel), since = state.since, changedAt = state.changedAt, keeper = state.keeper,
        cursor = state.cursor, slots = ListChannelSharing.outline(slots, now),
    )

    /** Another device's schedule for a channel, where it is the one to keep, takes the place of the one here. */
    private suspend fun followSharedSchedules(json: String) {
        val shared = ListChannelSharing.parse(json).orEmpty()
        sharedSchedules = shared
        _channels.value.forEach { follow(it) }
        onProgrammesChanged()
    }

    private suspend fun follow(channel: ListChannel) = mutex.withLock {
        val theirs = sharedSchedules?.get(channel.id) ?: return@withLock
        val saved = store ?: return@withLock
        val now = System.currentTimeMillis()
        if (theirs.source != ListChannelSharing.sourceOf(channel) || theirs.endsAt <= now) return@withLock
        val slots = slotsById[channel.id] ?: saved.slots(channel.id)
        val state = saved.state(channel.id)
        val mine = scheduleOf(channel, slots, state, now)
        if (state.since > 0L && ListChannelSharing.better(mine, theirs, now) === mine) return@withLock
        val known = slots.associateBy { it.videoId }
        val taken = slots.filter { it.endMs <= (theirs.slots.first().startMs) } +
            theirs.slots.map { it.copy(description = known[it.videoId]?.description ?: it.description) }
        saved.saveSchedule(
            channel.id, taken,
            // What it plays here counts as played, should this device have to carry the schedule on.
            ListChannelState(theirs.cursor, state.played + theirs.slots.filter { it.episode != null }.map { it.videoId }, theirs.since, theirs.changedAt, theirs.keeper),
        )
        slotsById = slotsById + (channel.id to taken)
    }

    /** Hands on the schedules that changed here enough for the other devices to notice. */
    private suspend fun shareSchedules(now: Long) {
        val saved = store ?: return
        val shared = sharedSchedules ?: return
        val mine = _channels.value.mapNotNull { channel ->
            val slots = slotsById[channel.id]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            // From before schedules were shared: it counts from its first programme.
            val state = saved.state(channel.id).let { old ->
                if (old.since > 0L) old
                else old.copy(since = slots.first().startMs, changedAt = now, keeper = saved.deviceName).also { saved.saveSchedule(channel.id, slots, it) }
            }
            scheduleOf(channel, slots, state, now).takeIf { ListChannelSharing.worthSharing(it, shared[channel.id], now) }?.let { channel.id to it }
        }.toMap()
        if (mine.isEmpty()) return
        val channels = _channels.value.mapTo(HashSet()) { it.id }
        deps().liveTvPreferences().editListChannelSchedules(profileId) { json ->
            val before = ListChannelSharing.parse(json).orEmpty().filterKeys { it in channels }
            ListChannelSharing.write(ListChannelSharing.combined(mine, before, now))
        }
    }

    private fun applySyncedDefinitions(json: String) {
        val saved = store ?: return
        if (json.isBlank()) {
            if (_channels.value.isNotEmpty()) mirrorDefinitions()
            return
        }
        val remote = saved.parseDefinitions(json) ?: return
        val mine = _channels.value
        if (mine == remote) return
        val remoteIds = remote.map { it.id }.toSet()
        mine.filter { it.id !in remoteIds }.forEach { resetSchedule(it.id, saved) }
        val changed = remote.filter { r -> mine.firstOrNull { it.id == r.id }?.let { it.refs.map(ListRef::key) != r.refs.map(ListRef::key) } == true }
        changed.forEach { resetSchedule(it.id, saved) }
        val added = remote.filter { r -> mine.none { it.id == r.id } } + changed
        val list = remote
        saved.saveChannels(list)
        _channels.value = list
        onChannelsChanged()
        scope.launch {
            // The other device's schedule first, where it sent one along: only without it does this one begin its own.
            added.forEach { runCatching { follow(it); extend(it, System.currentTimeMillis()) } }
            onProgrammesChanged()
        }
    }

    // endregion

    internal fun entryPoint(): ListChannelsEntryPoint? = appContext?.let { runCatching { deps() }.getOrNull() }

    internal fun appContextOrNull(): Context? = appContext

    private fun resetSchedule(id: String, saved: ListChannelStore) {
        saved.delete(id)
        slotsById = slotsById - id
        opened.remove(id)
        synchronized(poolCache) { poolCache.remove(id) }
    }

    /** The channels as Live TV shows them: one per list channel, in their own category. */
    /** The viewer's channels and the built-in Nuvio ones: everything that is scheduled. */
    private fun scheduled(): List<ListChannel> = _channels.value + NuvioChannels.all

    fun liveChannels(): List<LiveChannel> = NuvioChannels.all.map { channel ->
        LiveChannel(
            key = listChannelGuideKey(channel.id),
            sourceId = LIST_CHANNELS_SOURCE_ID,
            sourceName = NUVIO_CHANNELS_GROUP,
            name = channel.name,
            tvgId = null,
            tvgName = null,
            logo = NuvioChannels.logoOf(channel.id),
            groupId = NUVIO_CHANNELS_GROUP,
            group = NUVIO_CHANNELS_GROUP,
            number = NuvioChannels.numberOf(channel.id) ?: LIST_CHANNEL_NUMBER_BASE,
            url = listChannelUrl(channel.id)
        )
    } + _channels.value.mapIndexed { index, channel ->
        LiveChannel(
            key = listChannelGuideKey(channel.id),
            sourceId = LIST_CHANNELS_SOURCE_ID,
            sourceName = LIST_CHANNELS_GROUP,
            name = channel.name,
            tvgId = null,
            tvgName = null,
            logo = null,
            groupId = LIST_CHANNELS_GROUP,
            group = LIST_CHANNELS_GROUP,
            number = LIST_CHANNEL_NUMBER_BASE + index,
            url = listChannelUrl(channel.id)
        )
    }

    // endregion

    // region Guide

    /** What is on now for each list channel, by guide key. A memory lookup. */
    fun nowProgrammes(nowMs: Long = System.currentTimeMillis()): Map<String, EpgProgram> {
        val result = HashMap<String, EpgProgram>()
        slotsById.forEach { (id, slots) ->
            slots.firstOrNull { nowMs in it.startMs until it.endMs }?.let { result[listChannelGuideKey(id)] = it.toProgramme() }
        }
        return result
    }

    /** The scheduled programmes of the channel with [guideKey], earliest first. */
    fun schedule(guideKey: String): List<EpgProgram> {
        if (!guideKey.startsWith("list:")) return emptyList()
        return slotsById[guideKey.removePrefix("list:")].orEmpty().map { it.toProgramme() }
    }

    private fun ListSlot.toProgramme() = EpgProgram(startMs = startMs, stopMs = endMs, title = title, description = description, icon = image)

    /** The slot opened last on [channelUrl]. */
    fun openedSlot(channelUrl: String): ListSlot? = opened[listChannelIdOf(channelUrl)]

    /** How far into the programme opened last on [channelUrl] playback should start. */
    fun startOffsetMs(channelUrl: String): Long {
        val slot = opened[listChannelIdOf(channelUrl)] ?: return 0L
        val offset = System.currentTimeMillis() - slot.startMs
        return offset.coerceIn(0L, (slot.durationMs - 20_000L).coerceAtLeast(0L))
    }

    /**
     * Guide lengths come from addon metadata (or a default), which often differs from the real file.
     * Once the player knows the true length of the programme opened on [channelUrl], resize its slot
     * and move everything after it, so the guide, "ends at" time and next programme line up.
     */
    fun reconcileDuration(channelUrl: String, actualMs: Long) {
        val id = listChannelIdOf(channelUrl)
        val opened0 = opened[id] ?: return
        val updated = ListChannelTimeline.resized(slotsById[id] ?: return, opened0, actualMs, System.currentTimeMillis()) ?: return
        opened[id] = updated.first { it.startMs == opened0.startMs && it.videoId == opened0.videoId }
        saveTiming(id, updated)
    }

    private fun saveTiming(id: String, slots: List<ListSlot>) {
        slotsById = slotsById + (id to slots)
        store?.let { it.saveSchedule(id, slots, it.state(id).copy(changedAt = System.currentTimeMillis())) }
        onProgrammesChanged()
    }

    /**
     * The file of the programme opened on [channelUrl] ended: its slot ends now, if the guide still
     * had it running (an estimated length is rarely exact), and what follows moves up to meet it, so
     * the channel carries on with the next programme instead of replaying the end of this one.
     */
    fun finishOpenedNow(channelUrl: String) {
        val id = listChannelIdOf(channelUrl)
        val opened0 = opened[id] ?: return
        saveTiming(id, ListChannelTimeline.finished(slotsById[id] ?: return, opened0, System.currentTimeMillis()) ?: return)
    }

    private suspend fun keepSchedulesCurrent() {
        val now = System.currentTimeMillis()
        scheduled().forEach { channel ->
            follow(channel)
            val last = slotsById[channel.id]?.lastOrNull()?.endMs ?: 0L
            // One device carries a shared schedule on; the others only when that one hasn't for hours.
            val state = store?.state(channel.id)
            val mine = state == null || state.keeper.isEmpty() || state.keeper == store?.deviceName
            val ahead = if (mine) HORIZON_MS / 2 else HORIZON_MS / 4
            if (last < now + ahead) {
                try {
                    extend(channel, now, ahead)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Log.w(TAG, "Could not carry on the schedule of ${channel.name}", error)
                }
            }
        }
        onProgrammesChanged()
        shareSchedules(now)
        prepareNext(now)
    }

    /**
     * While a list channel is being watched, looks at the programme after the one on: a title Torbox has to fetch is on its
     * way well before it starts, and shortly before, its link is found, so it starts at once. Nothing when nobody watches.
     */
    private suspend fun prepareNext(now: Long) {
        val id = watchingChannelId ?: return
        val next = slotsById[id].orEmpty().firstOrNull { it.startMs > now } ?: return
        try {
            if (ListChannelSettings.torboxDownloads(appContext ?: return) && prepared.add(next.videoId)) links.fetchAhead(next)
            if (next.startMs - now < READY_AHEAD_MS && prepared.add("ready ${next.videoId}")) links.getReady(next)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w(TAG, "Could not prepare ${next.title}", error)
        }
    }

    /** The player shows [channelUrl] (a list channel) and the app is in front, or null when nothing is watched. */
    fun setWatching(channelUrl: String?) {
        watchingChannelId = channelUrl?.takeIf { it.isListChannelUrl() }?.let(::listChannelIdOf)
        if (watchingChannelId != null) scope.launch { prepareNext(System.currentTimeMillis()) }
    }

    /** [channelUrl] stopped being watched; another channel taking over is left alone. */
    fun stopWatching(channelUrl: String?) {
        if (channelUrl != null && channelUrl.isListChannelUrl() && watchingChannelId == listChannelIdOf(channelUrl)) watchingChannelId = null
    }

    // endregion

    // region Schedule

    /**
     * Carries [channel]'s schedule on until it covers the next few hours. A schedule the viewer
     * was away from for longer than it covered starts again from now, part-way through its first item.
     */
    private suspend fun extend(channel: ListChannel, now: Long, ahead: Long = LEAST_AHEAD_MS): List<ListSlot> = mutex.withLock {
        val saved = store ?: return@withLock emptyList()
        var slots = (slotsById[channel.id] ?: saved.slots(channel.id)).filter { it.endMs > now - KEEP_PAST_MS }
        if (slots.isNotEmpty() && slots.last().endMs < now) slots = emptyList()
        if ((slots.lastOrNull()?.endMs ?: 0L) >= now + ahead) return@withLock slots

        val items = pool(channel)
        if (items.isEmpty()) return@withLock slots
        val before = slots.size
        var state = saved.state(channel.id).let { it.copy(since = if (slots.isEmpty()) now else it.since.takeIf { since -> since > 0L } ?: slots.first().startMs) }
        var failures = 0
        while ((slots.lastOrNull()?.endMs ?: 0L) < now + HORIZON_MS && failures < MAX_BUILD_FAILURES && slots.size < MAX_SLOTS) {
            val item = items[state.cursor % items.size]
            state = state.copy(cursor = state.cursor + 1)
            val built = buildSlot(item, state.played)
            if (built == null) {
                failures++
                continue
            }
            val (slot, playedId) = built
            if (playedId != null) state = state.copy(played = state.played + playedId)
            // A new schedule joins its first programme part-way, the way a channel left on would be.
            val start = slots.lastOrNull()?.endMs
                ?: (now - (slot.durationMs * (((channel.seed and Long.MAX_VALUE) + state.cursor) % 55) / 100))
            slots = slots + slot.copy(startMs = start, endMs = start + slot.durationMs)
        }
        if (slots.size > before) state = state.copy(changedAt = now, keeper = saved.deviceName)
        saved.saveSchedule(channel.id, slots, state)
        slotsById = slotsById + (channel.id to slots)
        slots
    }

    private suspend fun buildSlot(item: ListItem, played: Set<String>): Pair<ListSlot, String?>? {
        val d = deps()
        val meta: Meta = fetch { d.metaRepository().getMetaFromAllAddons(item.type, item.id) } ?: return null
        val episodes = meta.videos
            .filter { it.season != null && it.episode != null && isReleased(it) }
            .let { all -> all.filter { (it.season ?: 0) > 0 }.ifEmpty { all } }
            .sortedWith(compareBy<Video>({ it.season }, { it.episode }))
        if (episodes.isEmpty()) {
            if (meta.videos.isNotEmpty()) return null // a show with nothing out yet
            val minutes = (runtimeOrTmdb(parseRuntimeMinutes(meta.runtime), item.id, "movie") ?: DEFAULT_MOVIE_MIN).coerceIn(5, 240)
            return ListSlot(
                itemId = item.id, itemType = item.type, videoId = item.id, season = null, episode = null,
                title = meta.name.ifBlank { item.name }, description = meta.description ?: item.description,
                image = meta.background ?: meta.poster ?: item.poster,
                startMs = 0L, endMs = minutes * 60_000L,
            ) to null
        }
        val watched = runCatching { d.watchedItems().getWatchedEpisodesForContent(item.id).first() }.getOrDefault(emptySet())
        val fresh = episodes.filter { video ->
            video.id !in played && (video.season to video.episode) !in watched
        }
        // Everything seen: the show starts over from its first episode not played on this channel.
        val pick = fresh.firstOrNull() ?: episodes.firstOrNull { it.id !in played } ?: episodes.first()
        val minutes = (runtimeOrTmdb(pick.runtime ?: parseRuntimeMinutes(meta.runtime), item.id, "series") ?: DEFAULT_EPISODE_MIN).coerceIn(5, 240)
        val label = "S${pick.season}E${pick.episode}" // theme-check: ok (an episode number)
        return ListSlot(
            itemId = item.id, itemType = item.type, videoId = pick.id, season = pick.season, episode = pick.episode,
            title = "${meta.name.ifBlank { item.name }} · $label ${pick.title}".trim(),
            description = pick.overview ?: meta.description ?: item.description,
            image = pick.thumbnail ?: meta.background ?: meta.poster ?: item.poster,
            startMs = 0L, endMs = minutes * 60_000L,
        ) to pick.id
    }

    private fun isReleased(video: Video): Boolean {
        if (video.available == false) return false
        val released = video.released?.take(10)?.takeIf { it.length == 10 } ?: return true
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return released <= today
    }

    private val tmdbRuntimes = ConcurrentHashMap<String, Int>()
    private val tmdbRuntimeMisses = ConcurrentHashMap<String, Long>()

    /**
     * [known] if the addons gave a runtime, else what TMDB lists, so the guide matches the real file.
     * Answers are remembered per title, and a title TMDB could not answer is not asked again for a while,
     * so extending a long schedule never repeats the same slow lookups.
     */
    private suspend fun runtimeOrTmdb(known: Int?, imdbId: String, type: String): Int? {
        if (known != null) return known
        val base = imdbId.substringBefore(':')
        val key = "${if (type == "movie") "movie" else "tv"}:$base"
        tmdbRuntimes[key]?.let { return it }
        val missAt = tmdbRuntimeMisses[key]
        if (missAt != null && SystemClock.elapsedRealtime() - missAt < TMDB_MISS_TTL_MS) return null
        val minutes = withTimeoutOrNull(4_000L) {
            runCatching { deps().tmdbService().fetchImdbImages(base, type)?.runtimeMinutes }.getOrNull()
        }
        if (minutes != null) tmdbRuntimes[key] = minutes else tmdbRuntimeMisses[key] = SystemClock.elapsedRealtime()
        return minutes
    }

    private fun parseRuntimeMinutes(text: String?): Int? {
        val t = text?.lowercase()?.trim().orEmpty()
        if (t.isEmpty()) return null
        val hours = Regex("""(\d+)\s*h""").find(t)?.groupValues?.get(1)?.toIntOrNull()
        val minutes = Regex("""(\d+)\s*m""").find(t)?.groupValues?.get(1)?.toIntOrNull()
        return when {
            hours != null -> hours * 60 + (minutes ?: 0)
            minutes != null -> minutes
            else -> Regex("""\d+""").find(t)?.value?.toIntOrNull()
        }?.takeIf { it > 0 }
    }

    // endregion

    // region Items

    /** The channel's items: its lists mixed, in the channel's own fixed shuffled order. */
    private suspend fun pool(channel: ListChannel): List<ListItem> {
        val cached = synchronized(poolCache) { poolCache[channel.id] }
        if (cached != null && System.currentTimeMillis() - cached.first < POOL_TTL_MS) return cached.second
        val merged = LinkedHashMap<String, ListItem>()
        channel.refs.forEach { ref ->
            val items = try {
                items(ref).take(MAX_PER_LIST)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.w(TAG, "Could not read ${ref.title}", error)
                emptyList()
            }
            items.forEach { merged.putIfAbsent("${it.type}:${it.id}", it) }
        }
        val shuffled = merged.values.toList().let { if (channel.ordered) it else it.shuffled(java.util.Random(channel.seed)) }
        if (shuffled.isNotEmpty()) synchronized(poolCache) { poolCache[channel.id] = System.currentTimeMillis() to shuffled }
        return shuffled
    }

    private suspend fun items(ref: ListRef): List<ListItem> {
        val d = deps()
        return when (ref) {
            is ListRef.Catalog -> catalogItems(ref.addonId, ref.type, ref.catalogId, ref.genre, ref.title)
            is ListRef.Titles -> NuvioChannels.items(ref)
            is ListRef.Library -> d.libraryRepository().libraryItems.first()
                .filter { ref.listKey in it.listKeys }
                .map { ListItem(it.id, it.type, it.name, it.poster, it.description) }
            is ListRef.Folder -> {
                val folder = d.collectionsDataStore().getCurrentCollections()
                    .firstOrNull { it.id == ref.collectionId }?.folders?.firstOrNull { it.id == ref.folderId }
                    ?: return emptyList()
                folder.sources.flatMap { source ->
                    when (source) {
                        is AddonCatalogCollectionSource ->
                            catalogItems(source.addonId, source.type, source.catalogId, source.genre, ref.title)
                        is TmdbCollectionSource -> rowItems(fetch { d.tmdbResolver().resolve(source, 1) })
                        is TraktCollectionSource -> rowItems(fetch { d.traktResolver().resolve(source, 1) })
                        else -> emptyList()
                    }
                }
            }
        }
    }

    private suspend fun catalogItems(addonId: String, type: String, catalogId: String, genre: String?, title: String): List<ListItem> {
        val d = deps()
        val addon = d.addonRepository().getInstalledAddons().first().enabledAddons().firstOrNull { it.id == addonId }
            ?: return emptyList()
        val catalog = addon.catalogs.firstOrNull { it.id == catalogId && it.apiType == type }
            ?: addon.catalogs.firstOrNull { it.id == catalogId }
        val row = fetch {
            d.catalogRepository().getCatalog(
                addonBaseUrl = addon.baseUrl,
                addonId = addon.id,
                addonName = addon.displayName,
                catalogId = catalogId,
                catalogName = catalog?.name ?: title,
                type = catalog?.apiType ?: type,
                skip = 0,
                skipStep = catalog?.skipStep() ?: 100,
                extraArgs = genre?.let { mapOf("genre" to it) } ?: emptyMap(),
                supportsSkip = catalog?.supportsExtra("skip") ?: false,
            )
        }
        return rowItems(row)
    }

    private fun rowItems(row: CatalogRow?): List<ListItem> =
        row?.items.orEmpty().map { ListItem(it.id, it.apiType, it.name, it.poster, it.description) }

    /** The last result a repository flow gave, within the time allowed; null when it gave none. */
    private suspend fun <T> fetch(block: () -> Flow<NetworkResult<T>>): T? {
        var latest: T? = null
        withTimeoutOrNull(NETWORK_TIMEOUT_MS) {
            block().collect { if (it is NetworkResult.Success) latest = it.data }
        }
        return latest
    }

    /** Every list a channel can be made from: addon catalogs, collection folders and library lists. */
    suspend fun availableLists(): List<ListRef> {
        val d = deps()
        val result = ArrayList<ListRef>()
        d.addonRepository().getInstalledAddons().first().enabledAddons().forEach { addon ->
            addon.catalogs
                .filter { it.extraRequired.isEmpty() && it.apiType != "channel" && it.apiType != "tv" }
                .forEach { catalog ->
                    result += ListRef.Catalog(addon.id, catalog.apiType, catalog.id, "${catalog.name} · ${catalog.apiType} · ${addon.displayName}")
                }
        }
        d.collectionsDataStore().getCurrentCollections().forEach { collection ->
            collection.folders.forEach { folder ->
                result += ListRef.Folder(collection.id, folder.id, "${collection.title} / ${folder.title}")
            }
        }
        runCatching { d.libraryRepository().listTabs.first() }.getOrDefault(emptyList()).forEach { tab ->
            result += ListRef.Library(tab.key, tab.title)
        }
        return result
    }

    // endregion

    // region Playback

    /** The peer-to-peer stream [channelUrl] resolved to, or null when it resolved to a link. */
    fun torrentStreamFor(channelUrl: String): Stream? = torrents[channelUrl]

    /**
     * Called once the player has a local link for a torrent started for a list channel:
     * the channel it was started for, or null (also when it was started a while ago).
     */
    fun takePendingTorrentChannel(): String? {
        val channel = pendingTorrentChannel ?: return null
        if (SystemClock.elapsedRealtime() - pendingTorrentAtMs > PENDING_TORRENT_MS) {
            pendingTorrentChannel = null
            return null
        }
        return channel
    }

    fun clearPendingTorrentChannel() {
        pendingTorrentChannel = null
    }

    /**
     * The channel as the player should open it, for what is on now. A link plays as it is. A
     * stream a debrid service has to prepare is prepared first. When it has a peer-to-peer
     * torrent, its link is "torrent://hash" and [torrentStreamFor] has the stream. Throws
     * [ListChannelUnavailableException] when nothing can be played.
     */
    suspend fun resolve(channel: LiveChannel): LiveChannel = withContext(Dispatchers.Default) {
        try {
            resolveNow(channel)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (unavailable: ListChannelUnavailableException) {
            lastFailure = unavailable.message
            throw unavailable
        } catch (error: Exception) {
            // Anything unexpected is shown to the viewer, never thrown at the screen that asked.
            Log.w(TAG, "Could not play ${channel.name}", error)
            val reason = appContext?.let { com.nuvio.tv.livetv.ui.plainError(it, error, it.withAppLocale().getString(R.string.iptv_multiview_error_failed)) }
                ?: "${error.javaClass.simpleName}: ${error.message.orEmpty()}".trim().take(160)
            lastFailure = reason
            throw ListChannelUnavailableException(reason)
        }
    }

    /** Why the last [resolve] failed, for the message shown. */
    @Volatile var lastFailure: String? = null
        private set

    private suspend fun resolveNow(channel: LiveChannel): LiveChannel {
        val id = listChannelIdOf(channel.url)
        val now = System.currentTimeMillis()
        val definition = scheduled().firstOrNull { it.id == id }
            ?: throw ListChannelUnavailableException("The channel no longer exists")
        val slots = extend(definition, now)
        if (slots.isEmpty()) throw ListChannelUnavailableException("No titles could be loaded from its lists")
        val airingIndex = slots.indexOfFirst { now in it.startMs until it.endMs }.takeIf { it >= 0 } ?: slots.lastIndex
        // Having left the programme airing now early, the channel goes on to the one after it.
        val leftStart = leftEarly.remove(id)
        val initialIndex = if (leftStart != null && slots.getOrNull(airingIndex)?.startMs == leftStart && airingIndex + 1 in slots.indices) airingIndex + 1 else airingIndex
        if (slots.getOrNull(initialIndex)?.let(links::known) == null) toast(R.string.live_tv_list_finding, definition.name)
        val tried = (initialIndex until minOf(slots.size, initialIndex + 3)).toList()
        for (index in tried) {
            links.find(slots[index])?.let { return open(channel, slots, airingIndex, index, it) }
        }
        // Nothing ready on this channel: wait a little for what Torbox is fetching.
        for (index in tried) {
            links.awaitFetched(slots[index])?.let { return open(channel, slots, airingIndex, index, it) }
        }
        throw ListChannelUnavailableException("No playable stream was found for ${slots.getOrNull(initialIndex)?.title.orEmpty()}")
    }

    /** [slots]' programme at [index] plays from [link]; when it isn't the one airing, it takes that one's place now. */
    private fun open(channel: LiveChannel, slots: List<ListSlot>, airing: Int, index: Int, link: ChannelLink): LiveChannel {
        val id = listChannelIdOf(channel.url)
        if (index == airing) {
            opened[id] = slots[index]
            onProgrammesChanged()
        } else {
            val moved = ListChannelTimeline.movedUp(slots, airing, index, System.currentTimeMillis(), links::isComing)
            opened[id] = moved[airing]
            saveTiming(id, moved)
        }
        val torrent = link.torrent
        if (torrent == null) {
            torrents.remove(channel.url)
            pendingTorrentChannel = null
            return channel.copy(url = link.url.orEmpty(), headers = link.headers)
        }
        torrents[channel.url] = torrent
        pendingTorrentChannel = channel.url
        pendingTorrentAtMs = SystemClock.elapsedRealtime()
        return channel.copy(url = "torrent://${torrent.getEffectiveInfoHash()}", headers = emptyMap())
    }

    /** Another source for what [channel] is playing, after the one it had failed; null when there is none left. */
    suspend fun nextLink(channel: LiveChannel, dead: Boolean): LiveChannel? = withContext(Dispatchers.Default) {
        val slot = opened[listChannelIdOf(channel.url)] ?: return@withContext null
        val link = links.next(slot, dead) ?: return@withContext null
        link.url?.let { channel.copy(url = it, headers = link.headers) }
    }

    /** Tuning in to [channelUrl] searches again. */
    fun forgetLinks(channelUrl: String) {
        openedSlot(channelUrl)?.let(links::forget)
    }

    /** What [channelUrl] was opened on is playing. */
    fun linkStarted(channelUrl: String) {
        openedSlot(channelUrl)?.let(links::started)
    }

    /** The viewer switched [channelUrl] to this source. */
    fun sourceChosen(channelUrl: String, url: String, headers: Map<String, String>) {
        openedSlot(channelUrl)?.let { links.chosen(it, url, headers) }
    }

    /** Every source the viewer's addons have for what the channel is playing now (the bar's Sources panel). */
    suspend fun sourceStreams(channelUrl: String): List<Stream> = withContext(Dispatchers.Default) {
        val slot = opened[listChannelIdOf(channelUrl)] ?: return@withContext emptyList()
        links.all(slot)
    }

    /** The playable link for [stream], one of [sourceStreams], for the channel being watched. */
    suspend fun resolveSource(channel: LiveChannel, stream: Stream): LiveChannel = withContext(Dispatchers.Default) {
        val slot = opened[listChannelIdOf(channel.url)] ?: throw ListChannelUnavailableException("The channel is not playing anything")
        val playable = deps().directDebridResolver().resolveToPlayableStream(stream, slot.season, slot.episode)
        val ready = (playable as? DirectDebridPlayableResult.Success)?.stream
        val url = ready?.getStreamUrl() ?: throw ListChannelUnavailableException("That source is not ready (not cached on your debrid service)")
        channel.copy(url = url, headers = ready.behaviorHints?.proxyHeaders?.request.orEmpty())
    }

    private fun toast(resId: Int, vararg args: Any) {
        val app = appContext ?: return
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, app.getString(resId, *args), Toast.LENGTH_SHORT).show()
        }
    }

    // endregion
}
