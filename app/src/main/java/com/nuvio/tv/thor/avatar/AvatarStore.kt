package com.nuvio.tv.thor.avatar

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** A badge: earned once, worth some Screen Cred. */
data class Badge(val id: String, val title: String, val description: String, val cred: Int, val tier: Int)

/** Everything progress-related for one Nuvio profile. */
data class AvatarProfile(
    val look: AvatarLook? = null,
    /** The full-body 3D avatar (replaces the 2D [look] where 3D is available). */
    val body: Avatar3DLook? = null,
    /** A small head shot of [body] (JPEG, base64), for the Thor and for chat. */
    val face: String? = null,
    val xp: Long = 0L,
    val badges: Map<String, Long> = emptyMap(),
    val minutes: Long = 0L,
    val episodes: Int = 0,
    val movies: Int = 0,
    val shows: Set<String> = emptySet(),
    val partyMates: Set<String> = emptySet(),
    val parties: Int = 0,
    val streakDays: Int = 0,
    val bestStreak: Int = 0,
    /** Rewards bought in the Cred Store (ids from NuvitarRewards). */
    val owned: Set<String> = emptySet(),
    /** The badge whose title shows under your name. */
    val titleBadge: String? = null,
    /** When the Nuvitar was last changed (for keeping two TVs in step). */
    val bodyAt: Long = 0L,
) {
    val level: Int get() = AvatarStore.levelFor(xp)
    val screenCred: Int get() = badges.keys.sumOf { id -> AvatarStore.badge(id)?.cred ?: 0 } + (level - 1) * 5
}

/**
 * Avatars, XP, levels, badges and Screen Cred (our gamerscore), kept per Nuvio profile on this device. XP comes from
 * watching (a point a minute, more for finishing things); levels come from XP; badges are milestones, each worth
 * Screen Cred, and every level adds 5 more.
 */
object AvatarStore {
    const val SCORE_NAME = "Screen Cred"

    val BADGES = listOf(
        Badge("avatar", "New Look", "Make your Nuvitar", 5, 0),
        Badge("first", "Lights, Camera…", "Finish your first episode or movie", 10, 0),
        Badge("movie1", "Feature Presentation", "Finish a movie", 10, 0),
        Badge("ep10", "Hooked", "Finish 10 episodes", 15, 1),
        Badge("binge3", "Just One More", "Finish 3 episodes in one sitting", 15, 1),
        Badge("night", "Night Owl", "Finish something between 1 and 5 AM", 15, 1),
        Badge("morning", "Early Bird", "Watch between 5 and 8 AM", 10, 1),
        Badge("party1", "Watch Party", "Watch together with friends", 15, 1),
        Badge("thor", "Two Screens", "Control the TV from your AYN Thor", 20, 1),
        Badge("streak3", "On a Roll", "Watch 3 days in a row", 15, 1),
        Badge("hours10", "Ten-Hour Club", "Watch 10 hours", 20, 2),
        Badge("shows10", "Explorer", "Start 10 different shows", 25, 2),
        Badge("binge6", "Binge Mode", "Finish 6 episodes in one sitting", 30, 2),
        Badge("marathon", "Marathon", "Watch 5 hours in one day", 30, 2),
        Badge("level10", "Double Digits", "Reach level 10", 25, 2),
        Badge("movie25", "Cinephile", "Finish 25 movies", 50, 3),
        Badge("ep100", "Season Pass", "Finish 100 episodes", 50, 3),
        Badge("streak7", "Weekly Ritual", "Watch 7 days in a row", 40, 3),
        Badge("party5", "Social Butterfly", "Watch with 5 different people", 40, 3),
        Badge("hours100", "Centurion", "Watch 100 hours", 75, 4),
        Badge("ep500", "Couch Legend", "Finish 500 episodes", 100, 4),
        Badge("streak30", "Daily Devotion", "Watch 30 days in a row", 100, 4),
        Badge("level25", "Screen Legend", "Reach level 25", 75, 4),
    )

    fun badge(id: String): Badge? = BADGES.firstOrNull { it.id == id }

    /** XP needed to reach [level]: 0, 100, 300, 600, 1000… (each level takes 100 more than the last). */
    fun xpForLevel(level: Int): Long = 100L * (level - 1) * level / 2

    fun levelFor(xp: Long): Int {
        var level = 1
        while (xpForLevel(level + 1) <= xp && level < 99) level++
        return level
    }

    fun titleFor(level: Int): String = when {
        level >= 40 -> "Screen Legend"
        level >= 25 -> "Marathoner"
        level >= 15 -> "Cinephile"
        level >= 10 -> "Binge Apprentice"
        level >= 5 -> "Popcorn Regular"
        else -> "Couch Rookie"
    }

    // ---------------------------------------------------------------- storage

    private var context: Context? = null
    private var profileId = -1
    private var prefs: SharedPreferences? = null
    private val mutable = MutableStateFlow(AvatarProfile())
    val profile: StateFlow<AvatarProfile> = mutable.asStateFlow()

    /** The studio is open (shown over everything by the nav host's hook). */
    val studioOpen = MutableStateFlow(false)
    /** Which Studio category to open on ("Store" from Nuvitar Home's Cred Store), or null for the usual. */
    val studioStart = MutableStateFlow<String?>(null)

    /** Badge and level-up pop-ups waiting to be shown. */
    data class Unlock(val title: String, val subtitle: String, val cred: Int, val level: Int? = null)
    val unlocks = MutableStateFlow<List<Unlock>>(emptyList())

    fun init(app: Context) {
        context = app.applicationContext
        AvatarCatalog.load(app)
        ensureProfile()
    }

    /** Follows the Nuvio profile in use (each profile has its own avatar and progress). */
    fun ensureProfile() {
        val id = runCatching { com.nuvio.tv.core.profile.ActiveProfile.id }.getOrDefault(1)
        if (id == profileId && prefs != null) return
        val ctx = context ?: return
        profileId = id
        prefs = ctx.getSharedPreferences("thor_avatar_p$id", Context.MODE_PRIVATE)
        mutable.value = load()
    }

    private fun load(): AvatarProfile {
        val p = prefs ?: return AvatarProfile()
        val json = runCatching { JSONObject(p.getString("data", null) ?: "{}") }.getOrDefault(JSONObject())
        fun set(key: String): Set<String> = json.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
        val badges = json.optJSONObject("badges")?.let { b -> b.keys().asSequence().associateWith { b.optLong(it) } }.orEmpty()
        return AvatarProfile(
            look = AvatarLook.fromJson(json.optJSONObject("look")),
            body = Avatar3DLook.fromJson(json.optJSONObject("body")),
            face = json.optString("face").takeIf { it.isNotBlank() },
            xp = json.optLong("xp"),
            badges = badges,
            minutes = json.optLong("minutes"),
            episodes = json.optInt("episodes"),
            movies = json.optInt("movies"),
            shows = set("shows"),
            partyMates = set("partyMates"),
            parties = json.optInt("parties"),
            streakDays = json.optInt("streakDays"),
            bestStreak = json.optInt("bestStreak"),
            owned = set("owned"),
            titleBadge = json.optString("titleBadge").ifBlank { null },
            bodyAt = json.optLong("bodyAt"),
        )
    }

    private fun save(profile: AvatarProfile) {
        val json = JSONObject()
            .put("xp", profile.xp)
            .put("badges", JSONObject(profile.badges as Map<*, *>))
            .put("minutes", profile.minutes)
            .put("episodes", profile.episodes)
            .put("movies", profile.movies)
            .put("shows", JSONArray(profile.shows.toList().takeLast(500)))
            .put("partyMates", JSONArray(profile.partyMates.toList()))
            .put("parties", profile.parties)
            .put("streakDays", profile.streakDays)
            .put("bestStreak", profile.bestStreak)
            .put("owned", JSONArray(profile.owned.toList()))
            .put("bodyAt", profile.bodyAt)
        profile.titleBadge?.let { json.put("titleBadge", it) }
        profile.look?.let { json.put("look", it.toJson()) }
        profile.body?.let { json.put("body", it.toJson()) }
        profile.face?.let { json.put("face", it) }
        prefs?.edit()?.putString("data", json.toString())?.apply()
    }

    private fun update(change: (AvatarProfile) -> AvatarProfile) {
        ensureProfile()
        val before = mutable.value
        var after = change(before)
        after = awardMilestones(before, after)
        mutable.value = after
        save(after)
        if (after.level > before.level) {
            push(Unlock("Level ${after.level}", titleFor(after.level), 5, level = after.level))
        }
        // Rewards that a level, a badge or a purchase just opened up.
        val opened = NuvitarRewards.unlockedIds(after) - NuvitarRewards.unlockedIds(before).toSet()
        opened.mapNotNull { NuvitarRewards.reward(it) }.forEach { r ->
            push(Unlock("New ${r.kind.label.lowercase()}: ${r.name}", "Ready in your Nuvitar studio", 0))
        }
        NuvitarSync.changed()
        com.nuvio.tv.thor.ThorLinkTv.onAvatarChanged()
    }

    private fun push(unlock: Unlock) {
        unlocks.value = unlocks.value + unlock
        com.nuvio.tv.thor.ThorLinkTv.onUnlock(unlock.title, unlock.subtitle, unlock.cred, unlock.level)
    }

    fun popUnlock() {
        unlocks.value = unlocks.value.drop(1)
    }

    // ---------------------------------------------------------------- what earns things

    fun saveLook(look: AvatarLook) = update { p ->
        val first = p.look == null
        p.copy(look = look).let { if (first) grant(it, "avatar") else it }
    }

    /** Saves the 3D avatar; [face] is its head shot, once drawn. */
    fun saveBody(body: Avatar3DLook, face: String?) = update { p ->
        val first = p.look == null && p.body == null
        p.copy(body = body, face = face ?: p.face.takeIf { p.body == body }, bodyAt = if (p.body == body) p.bodyAt else System.currentTimeMillis())
            .let { if (first) grant(it, "avatar") else it }
    }

    /** Buys a Cred Store reward; false when it isn't for sale or you can't afford it. */
    fun buy(id: String): Boolean {
        val r = NuvitarRewards.reward(id) ?: return false
        val p = profile.value
        val cost = r.cost ?: return false
        if (id in p.owned || NuvitarRewards.balance(p) < cost) return false
        update { it.copy(owned = it.owned + id) }
        return true
    }

    /** Shows an earned badge's title under your name (null: your level title). */
    fun setTitle(badgeId: String?) = update { it.copy(titleBadge = badgeId?.takeIf { b -> b in it.badges }) }

    /** The title under your name. */
    fun displayTitle(p: AvatarProfile = profile.value): String = p.titleBadge?.let { badge(it)?.title } ?: titleFor(p.level)

    /**
     * Another TV's copy of this profile (or the Thor's watching): keeps both in step. Counters take the higher number,
     * badges, shows, friends and purchases are combined, and the newer Nuvitar wins.
     */
    fun mergeRemote(j: JSONObject) = update { p ->
        fun set(key: String): Set<String> = j.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
        val theirBadges = j.optJSONObject("badges")?.let { b -> b.keys().asSequence().associateWith { b.optLong(it) } }.orEmpty()
        val badges = (p.badges.keys + theirBadges.keys).associateWith { k -> listOfNotNull(p.badges[k], theirBadges[k]).min() }
        val theirBodyAt = j.optLong("bodyAt")
        val theirs = Avatar3DLook.fromJson(j.optJSONObject("body"))
        val takeBody = theirs != null && theirBodyAt > p.bodyAt
        p.copy(
            xp = maxOf(p.xp, j.optLong("xp")),
            minutes = maxOf(p.minutes, j.optLong("minutes")),
            episodes = maxOf(p.episodes, j.optInt("episodes")),
            movies = maxOf(p.movies, j.optInt("movies")),
            parties = maxOf(p.parties, j.optInt("parties")),
            streakDays = maxOf(p.streakDays, j.optInt("streakDays")),
            bestStreak = maxOf(p.bestStreak, j.optInt("bestStreak")),
            badges = badges,
            shows = (p.shows + set("shows")).toList().takeLast(500).toSet(),
            partyMates = p.partyMates + set("partyMates"),
            owned = p.owned + set("owned"),
            titleBadge = if (takeBody) j.optString("titleBadge").ifBlank { null } ?: p.titleBadge else p.titleBadge,
            body = if (takeBody) theirs else p.body,
            face = if (takeBody) j.optString("face").ifBlank { null } ?: p.face else p.face,
            bodyAt = maxOf(p.bodyAt, theirBodyAt),
        )
    }

    /** The whole profile as JSON (for another TV). */
    fun fullJson(): JSONObject {
        val p = profile.value
        return JSONObject()
            .put("xp", p.xp).put("minutes", p.minutes).put("episodes", p.episodes).put("movies", p.movies)
            .put("parties", p.parties).put("streakDays", p.streakDays).put("bestStreak", p.bestStreak)
            .put("badges", JSONObject(p.badges as Map<*, *>))
            .put("shows", JSONArray(p.shows.toList().takeLast(500)))
            .put("partyMates", JSONArray(p.partyMates.toList()))
            .put("owned", JSONArray(p.owned.toList()))
            .put("bodyAt", p.bodyAt)
            .apply { p.titleBadge?.let { put("titleBadge", it) } }
            .apply { p.body?.let { put("body", it.toJson()) } }
            .apply { p.face?.let { put("face", it) } }
    }

    /** Watching done on the Thor (sent over the link): counts like watching here. */
    fun creditRemote(minutes: Int, finished: List<Triple<String, Boolean, String?>>) {
        repeat(minutes.coerceIn(0, 24 * 60)) { minuteWatched() }
        finished.take(50).forEach { (key, episode, show) ->
            if (finishedRemote.add(key)) finished(episode, show)
        }
    }
    private val finishedRemote = HashSet<String>()

    val hasAvatar: Boolean get() = profile.value.let { it.body != null || it.look != null }

    fun grantBadge(id: String) = update { grant(it, id) }

    private fun grant(p: AvatarProfile, id: String): AvatarProfile {
        if (id in p.badges) return p
        val badge = badge(id) ?: return p
        push(Unlock(badge.title, badge.description, badge.cred))
        return p.copy(badges = p.badges + (id to System.currentTimeMillis()))
    }

    private fun awardMilestones(before: AvatarProfile, p: AvatarProfile): AvatarProfile {
        var q = p
        fun check(id: String, ok: Boolean) { if (ok) q = grant(q, id) }
        check("first", q.episodes + q.movies >= 1)
        check("movie1", q.movies >= 1)
        check("movie25", q.movies >= 25)
        check("ep10", q.episodes >= 10)
        check("ep100", q.episodes >= 100)
        check("ep500", q.episodes >= 500)
        check("hours10", q.minutes >= 600)
        check("hours100", q.minutes >= 6000)
        check("shows10", q.shows.size >= 10)
        check("party1", q.parties >= 1)
        check("party5", q.partyMates.size >= 5)
        check("streak3", q.streakDays >= 3)
        check("streak7", q.streakDays >= 7)
        check("streak30", q.streakDays >= 30)
        check("level10", q.level >= 10)
        check("level25", q.level >= 25)
        @Suppress("UNUSED_VARIABLE") val unused = before
        return q
    }

    // ---------------------------------------------------------------- watching

    private var playingMs = 0L
    private var lastTick = 0L
    private var finishedKey: String? = null
    private var lastFinishAt = 0L
    private var sittingCount = 0
    private var todayMinutes = 0L
    private var today = -1

    /** Every half second from the player: counts time watched, and finished episodes and movies. */
    fun onPlayback(
        playing: Boolean,
        key: String?,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean,
        isEpisode: Boolean,
        showKey: String?,
    ) {
        val now = SystemClock.elapsedRealtime()
        val delta = if (lastTick == 0L) 0L else (now - lastTick).coerceIn(0L, 2_000L)
        lastTick = now
        if (playing) {
            playingMs += delta
            if (playingMs >= 60_000L) {
                playingMs -= 60_000L
                minuteWatched()
            }
        }
        val nearEnd = durationMs > 120_000L && positionMs >= durationMs * 0.9
        if (key != null && (nearEnd || ended) && finishedKey != key) {
            finishedKey = key
            finished(isEpisode, showKey)
        }
    }

    private fun minuteWatched() {
        val cal = Calendar.getInstance()
        val day = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        if (day != today) {
            today = day
            todayMinutes = 0L
            onNewDay(day)
        }
        todayMinutes++
        update { p ->
            var q = p.copy(minutes = p.minutes + 1, xp = p.xp + 1)
            if (hour in 5..7) q = grant(q, "morning")
            if (todayMinutes >= 300) q = grant(q, "marathon")
            q
        }
    }

    /** First minute watched today: keeps (or starts) the daily streak, with a small bonus. */
    private fun onNewDay(day: Int) {
        val p = prefs ?: return
        val last = p.getInt("lastDay", -1)
        if (last == day) return
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }
        p.edit().putInt("lastDay", day).apply()
        update { q ->
            val streak = if (last == yesterday) q.streakDays + 1 else 1
            q.copy(streakDays = streak, bestStreak = maxOf(q.bestStreak, streak), xp = q.xp + 15)
        }
    }

    private fun finished(isEpisode: Boolean, showKey: String?) {
        val now = SystemClock.elapsedRealtime()
        sittingCount = if (now - lastFinishAt < 75 * 60_000L) sittingCount + 1 else 1
        lastFinishAt = now
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        update { p ->
            var q = if (isEpisode) p.copy(episodes = p.episodes + 1, xp = p.xp + 25) else p.copy(movies = p.movies + 1, xp = p.xp + 60)
            if (showKey != null && showKey !in q.shows) q = q.copy(shows = q.shows + showKey, xp = q.xp + 40)
            if (hour in 1..4) q = grant(q, "night")
            if (isEpisode && sittingCount >= 3) q = grant(q, "binge3")
            if (isEpisode && sittingCount >= 6) q = grant(q, "binge6")
            q
        }
    }

    /** In a Watch Together party with these people (their member ids). */
    fun onParty(partyId: String, mates: Collection<String>) {
        val p = prefs ?: return
        val seen = p.getString("lastParty", null)
        update { q ->
            var r = q.copy(partyMates = q.partyMates + mates)
            if (seen != partyId) {
                p.edit().putString("lastParty", partyId).apply()
                r = r.copy(parties = r.parties + 1, xp = r.xp + 30)
            }
            r
        }
    }

    /** As sent to the Thor and to a party: the look and the numbers. */
    fun publicJson(): JSONObject {
        val p = profile.value
        return JSONObject()
            .put("level", p.level)
            .put("xp", p.xp)
            .put("nextLevelXp", xpForLevel(p.level + 1))
            .put("levelXp", xpForLevel(p.level))
            .put("cred", p.screenCred)
            .put("badges", p.badges.size)
            .put("balance", NuvitarRewards.balance(p))
            .put("title", displayTitle(p))
            .put("unlocked", JSONArray(NuvitarRewards.unlockedIds(p)))
            .apply { p.look?.let { put("look", it.toJson()) } }
            .apply { p.body?.let { put("body", it.toJson()) } }
            .apply { p.face?.let { put("face", it) } }
    }
}
