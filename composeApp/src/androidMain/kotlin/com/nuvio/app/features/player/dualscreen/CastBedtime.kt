package com.nuvio.app.features.player.dualscreen

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.nuvio.app.core.ui.NuvioToastController
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bedtime: when you'd be done if you keep watching, how many more episodes fit before the time
 * you set, and (if you like) the TV pausing at the right moment. Also "Are you still watching?":
 * after a few episodes in a row with no touch on the Thor, the TV pauses.
 */
internal object CastBedtime {
    enum class Action(val label: String) { Tell("Just tell me"), AfterEpisode("Pause after the episode"), AtBedtime("Pause at bedtime") }

    data class Settings(
        val enabled: Boolean = false,
        val minutes: Int = 23 * 60 + 30,
        val action: Action = Action.AfterEpisode,
        /** Pause after this many episodes in a row with no touch; 0 = off. */
        val stillWatching: Int = 3,
    )

    data class Stop(val label: String, val title: String?, val endsAt: Long, val current: Boolean)

    data class Plan(
        val stops: List<Stop>,
        val bedtimeAt: Long?,
        /** Episodes after this one that end before bedtime. */
        val moreThatFit: Int,
        /** How long this one runs past bedtime, if it does. */
        val pastBedtimeMs: Long,
    ) {
        val current: Stop? get() = stops.firstOrNull { it.current }
        val last: Stop? get() = stops.lastOrNull()
    }

    private val mutableSettings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = mutableSettings.asStateFlow()
    private var prefs: SharedPreferences? = null
    private val main = Handler(Looper.getMainLooper())

    fun initialize(context: Context) {
        val p = context.getSharedPreferences("nuvio_bedtime", Context.MODE_PRIVATE)
        prefs = p
        mutableSettings.value = Settings(
            enabled = p.getBoolean("enabled", false),
            minutes = p.getInt("minutes", 23 * 60 + 30),
            action = runCatching { Action.valueOf(p.getString("action", null) ?: "") }.getOrDefault(Action.AfterEpisode),
            stillWatching = p.getInt("still_watching", 3),
        )
        main.post(tick)
    }

    fun update(change: (Settings) -> Settings) {
        val next = change(mutableSettings.value)
        mutableSettings.value = next
        armedFor = null
        firedAt = 0L
        prefs?.edit()
            ?.putBoolean("enabled", next.enabled)
            ?.putInt("minutes", next.minutes)
            ?.putString("action", next.action.name)
            ?.putInt("still_watching", next.stillWatching)
            ?.apply()
    }

    fun nudge(minutes: Int) = update { it.copy(enabled = true, minutes = Math.floorMod(it.minutes + minutes, 24 * 60)) }

    fun label(minutes: Int = mutableSettings.value.minutes): String {
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60) }
        return time(cal.timeInMillis)
    }

    fun time(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

    /** The coming bedtime; one that passed up to 4 hours ago still counts (you're up late). */
    fun bedtimeAt(now: Long, minutes: Int = mutableSettings.value.minutes): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var at = cal.timeInMillis
        if (at < now - 4 * 3_600_000L) at += 24 * 3_600_000L
        if (at > now + 20 * 3_600_000L) at -= 24 * 3_600_000L
        return at
    }

    fun plan(state: DualScreenPlayerState, cast: CastUi, now: Long): Plan {
        val settings = mutableSettings.value
        val rate = (if (cast.casting) cast.rate else state.playbackSpeed).coerceAtLeast(0.25f)
        val duration = if (cast.casting && cast.durationMs > 0) cast.durationMs else state.durationMs
        val position = if (cast.casting) cast.positionMs else state.positionMs
        val bedtime = if (settings.enabled) bedtimeAt(now) else null
        if (state.kind == "live" || duration <= 0) return Plan(emptyList(), bedtime, 0, 0L)

        val stops = ArrayList<Stop>()
        var at = now + ((duration - position).coerceAtLeast(0L) / rate).toLong()
        stops += Stop(state.episodeLabel?.substringBefore(" ·")?.substringBefore("  ") ?: "This", null, at, true)
        val episodes = state.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val index = episodes.indexOfFirst { it.season == state.seasonNumber && it.episode == state.episodeNumber }
        if (index >= 0) {
            episodes.drop(index + 1).filter { it.season == state.seasonNumber }.forEach { ep ->
                at += ((ep.runtimeMin?.takeIf { it > 0 }?.times(60_000L) ?: duration) / rate).toLong()
                stops += Stop("S${ep.season} E${ep.episode}", ep.title, at, false)
            }
        }
        val first = stops.first().endsAt
        val more = if (bedtime != null && first <= bedtime) stops.drop(1).count { it.endsAt <= bedtime } else 0
        val past = if (bedtime != null) (first - bedtime).coerceAtLeast(0L) else 0L
        return Plan(stops, bedtime, more, past)
    }

    /** One line for the screens: "Done 11:42 PM · 2 more fit before bedtime 12:30 AM". */
    fun summary(plan: Plan): String? {
        val current = plan.current ?: return null
        val parts = ArrayList<String>()
        parts += "Done ${time(current.endsAt)}"
        val bedtime = plan.bedtimeAt
        when {
            bedtime == null -> if (plan.stops.size > 1) parts += "season done ${time(plan.last!!.endsAt)}"
            plan.pastBedtimeMs > 60_000L -> parts += "${plan.pastBedtimeMs / 60_000L} min past bedtime"
            plan.moreThatFit == 0 -> parts += "last one before bedtime ${time(bedtime)}"
            else -> parts += "${plan.moreThatFit} more fit before ${time(bedtime)}"
        }
        return parts.joinToString(" · ")
    }

    // ---------------------------------------------------------------- watching over it

    @Volatile private var lastTouch = SystemClock.elapsedRealtime()
    private var lastButtonSeen = 0L
    private var episodeKey: String? = null
    private var episodeStartedAt = 0L
    private var untouchedEpisodes = 0
    private var armedFor: String? = null
    private var firedAt = 0L

    /** Someone touched the Thor (or pressed a button): they're still watching. */
    fun touched() {
        lastTouch = SystemClock.elapsedRealtime()
        untouchedEpisodes = 0
    }

    private val tick = object : Runnable {
        override fun run() {
            runCatching { step() }
            main.postDelayed(this, 5_000L)
        }
    }

    private fun step() {
        val button = DualScreenGamepad.lastButtonPress.value
        if (button != lastButtonSeen) { lastButtonSeen = button; touched() }
        if (!ThorCast.casting()) { episodeKey = null; return }
        val state = ThorCast.nowPlaying() ?: return
        val cast = ThorCast.ui.value
        val settings = mutableSettings.value
        val key = state.title + "|" + state.episodeLabel

        // A new episode started on its own.
        if (key != episodeKey) {
            if (episodeKey != null && lastTouch < episodeStartedAt) untouchedEpisodes++
            episodeKey = key
            episodeStartedAt = SystemClock.elapsedRealtime()
            if (settings.stillWatching > 0 && untouchedEpisodes >= settings.stillWatching && ThorCast.tvPlaying()) {
                ThorCast.togglePlayback()
                untouchedEpisodes = 0
                NuvioToastController.show("Still watching? The TV paused after ${settings.stillWatching} episodes in a row. Press play to carry on.", 6_000L)
                return
            }
        }

        if (!settings.enabled) return
        val now = System.currentTimeMillis()
        val plan = plan(state, cast, now)
        val bedtime = plan.bedtimeAt ?: return
        when (settings.action) {
            Action.Tell, Action.AtBedtime -> if (now >= bedtime && now - bedtime < 10 * 60_000L && firedAt != bedtime) {
                firedAt = bedtime
                if (settings.action == Action.AtBedtime && ThorCast.tvPlaying()) {
                    ThorCast.togglePlayback()
                    NuvioToastController.show("It's bedtime (${time(bedtime)}). The TV is paused. Good night.", 6_000L)
                } else {
                    val ends = plan.current?.let { " This one ends ${time(it.endsAt)}." }.orEmpty()
                    NuvioToastController.show("It's bedtime (${time(bedtime)}).$ends", 6_000L)
                }
            }
            Action.AfterEpisode -> {
                val current = plan.current ?: return
                val next = plan.stops.getOrNull(1)
                val lastThatFits = current.endsAt > bedtime || next == null || next.endsAt > bedtime
                // Only near bedtime, so an afternoon binge isn't stopped.
                if (lastThatFits && bedtime - now < 3 * 3_600_000L && armedFor != key && CastSleep.mode.value == CastSleep.Mode.Off) {
                    armedFor = key
                    CastSleep.set(CastSleep.Mode.EndOfEpisode, quiet = true)
                    NuvioToastController.show("Bedtime ${time(bedtime)}: the TV will pause after this episode (${time(current.endsAt)}).", 5_000L)
                }
            }
        }
    }
}
