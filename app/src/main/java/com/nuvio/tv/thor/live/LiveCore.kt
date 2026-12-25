package com.nuvio.tv.thor.live

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * Live TV rules with no Android in them, so they run on a plain JVM in CI: how a guide row is laid out, which cell
 * Up/Down lands on, how times are labelled, reminders, and the Quick Switch strip in the player.
 */

/** One cell of a guide row: listing [index] in the channel's list, or a gap ([index] = -1) with nothing listed. */
internal data class GuideCell(val startMs: Long, val endMs: Long, val index: Int) {
    val gap: Boolean get() = index < 0
    fun contains(ms: Long) = ms >= startMs && ms < endMs
}

internal object LiveGuideLayout {
    private const val HALF_HOUR = 1_800_000L
    private const val MIN_CELL = 60_000L

    /**
     * Lays a channel's listings out between [from] and [to] with nothing overlapping: when two listings overlap the
     * later start wins (as [LiveGuidePolicy.verticalTarget] resolves them), holes become gap cells, and slivers under
     * a minute are dropped. Every instant in the window belongs to exactly one cell.
     */
    fun row(listings: List<LiveGuidePolicy.Listing>, from: Long, to: Long): List<GuideCell> {
        if (to <= from) return emptyList()
        val order = listings.indices.filter { listings[it].valid && listings[it].endMs > from && listings[it].startMs < to }
            .sortedWith(compareBy({ listings[it].startMs }, { it }))
        val out = ArrayList<GuideCell>()
        var cursor = from
        for ((n, i) in order.withIndex()) {
            val l = listings[i]
            val start = maxOf(l.startMs, from)
            // A later listing that starts before this one ends cuts it short.
            val nextStart = order.drop(n + 1).firstOrNull { listings[it].startMs > l.startMs }?.let { listings[it].startMs } ?: Long.MAX_VALUE
            val end = minOf(l.endMs, to, nextStart)
            if (start > cursor) out += GuideCell(cursor, start, -1)
            val s = maxOf(start, cursor)
            if (end - s >= MIN_CELL) { out += GuideCell(s, end, i); cursor = end }
            else if (end > cursor) cursor = maxOf(cursor, end)
        }
        if (cursor < to) {
            // Merge a trailing sliver into the gap before it rather than leaving it unreachable.
            if (out.isNotEmpty() && out.last().gap) out[out.size - 1] = out.last().copy(endMs = to) else out += GuideCell(cursor, to, -1)
        }
        return out
    }

    /** The cell Up/Down lands on: the one holding the time cursor, else the nearest in time. Never null for a row that has cells. */
    fun landing(cells: List<GuideCell>, anchorMs: Long): Int? {
        if (cells.isEmpty()) return null
        cells.indexOfFirst { it.contains(anchorMs) }.takeIf { it >= 0 }?.let { return it }
        return if (anchorMs < cells.first().startMs) 0 else cells.lastIndex
    }

    /**
     * The window the guide shows: from the half hour before the current one, to the end of what's actually loaded
     * (at least 3 hours so there's something to browse, at most a day).
     */
    fun window(nowMs: Long, lastLoadedEndMs: Long?): Pair<Long, Long> {
        val from = (nowMs / HALF_HOUR) * HALF_HOUR - HALF_HOUR
        val loaded = lastLoadedEndMs?.let { ((it + HALF_HOUR - 1) / HALF_HOUR) * HALF_HOUR } ?: 0L
        val to = loaded.coerceIn(from + 6 * HALF_HOUR, from + 48 * HALF_HOUR)
        return from to to
    }

    /** Where the time cursor goes when you move along a row onto [cell]: now if it's on, else its start. */
    fun anchorFor(cell: GuideCell, nowMs: Long): Long = if (cell.contains(nowMs)) nowMs else cell.startMs

    /** Keeps the cursor when it already falls inside the cell (Up/Down across a long game); otherwise moves it there. */
    fun keepAnchor(anchorMs: Long, cell: GuideCell, nowMs: Long): Long = if (cell.contains(anchorMs)) anchorMs else anchorFor(cell, nowMs)
}

/** Local times for the guide, with the day added when it isn't today (so 12:30 AM after midnight reads as tomorrow's). */
internal object LiveTimes {
    fun time(ms: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(Instant.ofEpochMilli(ms).atZone(zone))

    fun label(ms: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val t = time(ms, zone, locale)
        return if (day == today) t else DateTimeFormatter.ofPattern("EEE", locale).format(day) + " " + t
    }

    fun range(startMs: Long, endMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        label(startMs, nowMs, zone, locale) + " – " + label(endMs, startMs, zone, locale)

    /** Whole minutes left, rounded up so a show with 20 seconds to go still says 1 min. */
    fun minutesLeft(endMs: Long, nowMs: Long): Int = (((endMs - nowMs).coerceAtLeast(0L) + 59_999L) / 60_000L).toInt()
}

/**
 * A reminder for one airing: a profile's, for a channel and listing identified by the channel's stable key, the
 * listing's start and its title (never by display number, which providers reuse).
 */
internal data class LiveReminder(
    val profile: String,
    val channelKey: String,
    val channelName: String,
    val title: String,
    val startMs: Long,
    val endMs: Long,
) {
    val id: String get() = "$profile|$channelKey|$startMs|${title.trim().lowercase()}"
}

/** A guide listing as reminders see it. */
internal data class ReminderListing(val startMs: Long, val endMs: Long, val title: String)

/** Reminders: deduped by identity, cancelled by id, moved when the guide corrects a time, fired once while the app is open. */
internal class ReminderBook(val all: List<LiveReminder> = emptyList(), val fired: Set<String> = emptySet()) {
    fun forProfile(profile: String) = all.filter { it.profile == profile }

    fun has(profile: String, channelKey: String, title: String, startMs: Long) =
        all.any { it.profile == profile && it.channelKey == channelKey && it.startMs == startMs && it.title.trim().equals(title.trim(), ignoreCase = true) }

    /** Adds it, or removes it if it's already there (so two presses never make two reminders). */
    fun toggle(r: LiveReminder): ReminderBook =
        if (all.any { it.id == r.id }) ReminderBook(all.filterNot { it.id == r.id }, fired - r.id)
        else ReminderBook((all + r).sortedBy { it.startMs }, fired)

    fun cancel(id: String) = ReminderBook(all.filterNot { it.id == id }, fired - id)

    /**
     * Follows the guide: a listing with the same title on the same channel within three hours moves the reminder to
     * its new time; one that's gone from a part of the guide that's loaded is reported and dropped. Reminders past
     * what's loaded stay as they are.
     */
    fun reconcile(listingsFor: (String) -> List<ReminderListing>?, loadedUntilMs: Long): Pair<ReminderBook, List<LiveReminder>> {
        val dropped = ArrayList<LiveReminder>()
        val kept = all.mapNotNull { r ->
            val list = listingsFor(r.channelKey) ?: return@mapNotNull r
            if (r.startMs >= loadedUntilMs) return@mapNotNull r
            val same = list.filter { it.title.trim().equals(r.title.trim(), ignoreCase = true) }
            val exact = same.firstOrNull { it.startMs == r.startMs }
            if (exact != null) return@mapNotNull r.copy(endMs = exact.endMs)
            val moved = same.filter { kotlin.math.abs(it.startMs - r.startMs) <= 3 * 3_600_000L }.minByOrNull { kotlin.math.abs(it.startMs - r.startMs) }
            if (moved != null) r.copy(startMs = moved.startMs, endMs = moved.endMs) else { dropped += r; null }
        }
        val distinct = kept.distinctBy { it.id }
        return ReminderBook(distinct, fired.filter { f -> distinct.any { it.id == f } }.toSet()) to dropped
    }

    /**
     * The reminders to show now: starting within a minute or already on, not shown before. Works from the wall clock
     * each time it's asked, so a clock change can't fire one twice; one whose show already ended is never shown.
     */
    fun due(profile: String, nowMs: Long): List<LiveReminder> =
        all.filter { it.profile == profile && it.id !in fired && nowMs >= it.startMs - 60_000L && nowMs < it.endMs }

    fun markFired(ids: Collection<String>) = ReminderBook(all, fired + ids)

    /** Forgets reminders for shows that have ended. */
    fun prune(nowMs: Long) = ReminderBook(all.filter { it.endMs > nowMs }, fired.filter { f -> all.any { it.id == f && it.endMs > nowMs } }.toSet())
}

/**
 * The Quick Switch strip over a playing channel. Left/Right browse cards, OK switches once, Back closes without
 * switching; nothing here ever tunes while browsing. Cards are favourites then recent channels, by stable key,
 * without duplicates or the channel already playing.
 */
internal class QuickSwitch {
    enum class Key { LEFT, RIGHT, OK, BACK, UP, DOWN, OTHER }
    sealed interface Result {
        data object Ignored : Result
        data object Moved : Result
        data object Closed : Result
        data class Switch(val key: String) : Result
    }

    var open = false; private set
    var items: List<String> = emptyList(); private set
    var index = 0; private set
    /** Switches asked for: one per deliberate OK, none for browsing. */
    var switches = 0; private set
    val focused: String? get() = items.getOrNull(index)

    fun show(favorites: List<String>, recent: List<String>, playing: String?, allowed: (String) -> Boolean = { true }, fallback: List<String> = emptyList()): Boolean {
        val picked = (favorites + recent).distinct().filter { it != playing && allowed(it) }
        val filled = if (picked.size >= 3) picked else (picked + fallback.filter { it != playing && it !in picked && allowed(it) }).take(maxOf(picked.size, 8))
        items = filled.take(30)
        index = 0
        open = items.isNotEmpty()
        return open
    }

    fun close() { open = false }

    fun key(k: Key, repeat: Boolean = false): Result {
        if (!open) return Result.Ignored
        return when (k) {
            Key.LEFT -> { if (index > 0) index--; Result.Moved }
            Key.RIGHT -> { if (index < items.lastIndex) index++; Result.Moved }
            Key.OK -> if (repeat) Result.Moved else {
                val target = focused
                open = false
                if (target == null) Result.Closed else { switches++; Result.Switch(target) }
            }
            Key.BACK, Key.UP, Key.DOWN -> { open = false; Result.Closed }
            Key.OTHER -> Result.Ignored
        }
    }
}

/**
 * Channel names as people want to read them. Providers write "AU | SKY NEWS AUSTRALIA" or "US: ESPN HD"; this shows
 * "Sky News Australia" with "AU" as a small tag. Only for display: channels are still told apart by their keys.
 */
internal object LiveNames {
    private val prefix = Regex("""^\s*([A-Za-z]{2,3})\s*(?:\||:|-|–|»|/)\s*(.+)$""")
    private val keepUpper = setOf(
        "ABC", "BBC", "CBS", "NBC", "CNN", "HBO", "ESPN", "TNT", "TBS", "AMC", "MTV", "VH1", "NFL", "NBA", "MLB", "NHL", "UFC", "WWE",
        "SBS", "NITV", "TVNZ", "ITV", "RTE", "TV", "TV1", "TV2", "UK", "US", "USA", "AU", "NZ", "CA", "FX", "FXX", "BET", "CNBC",
        "MSNBC", "HGTV", "TLC", "PBS", "CW", "ION", "QVC", "HSN", "DAZN", "BT", "PPV", "HD", "FHD", "UHD", "4K", "SD", "AXS",
        "NHK", "RT", "DW", "TV5", "A&E", "E!", "OWN", "TCM", "TMZ", "USA", "WGN", "ID", "CMT", "BYU", "EWTN", "TBN", "NASA",
    )

    /** The name to show, and the country/region tag if the provider put one in front. */
    fun split(raw: String): Pair<String, String?> {
        val m = prefix.matchEntire(raw.trim())
        val (region, rest) = if (m != null) m.groupValues[1].uppercase() to m.groupValues[2] else null to raw.trim()
        return tidy(rest) to region
    }

    /** Title case for names written in capitals, keeping real acronyms ("ABC News", "NITV", "9Life"). */
    fun tidy(name: String): String {
        val s = name.replace(Regex("""\s+"""), " ").trim()
        val letters = s.filter { it.isLetter() }
        if (letters.isEmpty() || letters.any { it.isLowerCase() }) return s
        return s.split(' ').joinToString(" ") { w ->
            val bare = w.trim('(', ')', '[', ']', ',', '.')
            when {
                bare.uppercase() in keepUpper -> w
                bare.length <= 2 && bare.all { it.isLetter() } -> w
                bare.none { it.isLetter() } -> w
                bare.any { it.isDigit() } -> w.lowercase().replaceFirstChar { c -> c.uppercase() }.let { fixDigits(it) }
                bare.count { it.lowercase() in "aeiouy" } == 0 -> w // no vowels: an acronym
                else -> w.lowercase().replaceFirstChar { it.uppercase() }
            }
        }
    }

    // "9life" -> "9Life", "e4" -> "E4"
    private fun fixDigits(w: String): String {
        val sb = StringBuilder(w)
        for (i in 1 until sb.length) if (sb[i - 1].isDigit() && sb[i].isLetter()) sb.setCharAt(i, sb[i].uppercaseChar())
        return sb.toString()
    }
}

/** One thing a station plays: an episode (or film) by its add-on video id, with the slot length it's scheduled for. */
internal data class StationItem(
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val title: String,
    val durationMs: Long,
    /** The show or film it belongs to, its IMDb id and add-on type ("series" or "movie"). */
    val show: String = "",
    val contentId: String = "",
    val type: String = "series",
    val year: Int? = null,
)

/** How a station lines up its shows. */
internal object StationLineup {
    /** Several shows taking turns, each in its own order, like a programming block (Toonami). Shorter shows start over. */
    fun rotate(shows: List<List<StationItem>>): List<StationItem> {
        val lists = shows.filter { it.isNotEmpty() }
        if (lists.isEmpty()) return emptyList()
        val rounds = lists.maxOf { it.size }
        return (0 until rounds).flatMap { r -> lists.map { it[r % it.size] } }
    }

    /** A fixed shuffle that's the same on every device (a seeded Fisher–Yates). */
    fun shuffled(items: List<StationItem>, seed: Long): List<StationItem> {
        val out = items.toMutableList()
        var x = seed xor 0x5DEECE66DL
        for (i in out.indices.reversed()) {
            x = (x * 6364136223846793005L + 1442695040888963407L)
            val j = ((x ushr 33) % (i + 1)).toInt().let { if (it < 0) -it else it }
            val t = out[i]; out[i] = out[j]; out[j] = t
        }
        return out
    }
}

/**
 * A 24/7 station's schedule, worked out from the clock alone: the same answer on every TV and on the Thor, with
 * nothing to sync. Items play back to back from [epochMs] and the lineup repeats when it runs out.
 */
internal class StationSchedule(val items: List<StationItem>, val epochMs: Long) {
    data class Slot(val index: Int, val item: StationItem, val startMs: Long, val endMs: Long) {
        fun offsetAt(t: Long) = (t - startMs).coerceIn(0L, endMs - startMs)
    }

    private val starts = LongArray(items.size + 1).also { a -> for (i in items.indices) a[i + 1] = a[i] + items[i].durationMs.coerceAtLeast(60_000L) }
    val cycleMs: Long get() = starts[items.size]

    /** What's on at [t]. */
    fun at(t: Long): Slot? {
        if (items.isEmpty() || cycleMs <= 0L) return null
        val since = t - epochMs
        val cycle = Math.floorDiv(since, cycleMs)
        val pos = since - cycle * cycleMs
        var lo = 0; var hi = items.size - 1
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (starts[mid] <= pos) lo = mid else hi = mid - 1 }
        val start = epochMs + cycle * cycleMs + starts[lo]
        return Slot(lo, items[lo], start, start + (starts[lo + 1] - starts[lo]))
    }

    /** The slot after [slot], wrapping round to the start of the lineup. */
    fun next(slot: Slot): Slot {
        val i = (slot.index + 1) % items.size
        return Slot(i, items[i], slot.endMs, slot.endMs + (starts[i + 1] - starts[i]))
    }

    /** Every slot that overlaps [from, to). */
    fun between(from: Long, to: Long, max: Int = 400): List<Slot> {
        var s = at(from) ?: return emptyList()
        val out = ArrayList<Slot>()
        while (s.startMs < to && out.size < max) { out += s; s = next(s) }
        return out
    }
}

/** Picks the stream a station plays, from what the add-ons offer: playable at once, English dub first, steady quality. */
internal object StationPicker {
    data class Option(val key: String, val text: String, val direct: Boolean, val torrent: Boolean, val quality: Int, val group: String?, val cached: Boolean)

    private val dub = Regex("""(?i)\b(eng(lish)?[ ._-]?dub(bed)?|dub(bed)?|english|eng|dual[ ._-]?audio|multi[ ._-]?audio)\b""")
    private val subOnly = Regex("""(?i)\b(jap(anese)?|jpn|raw|vostfr|subbed|sub[ ._-]?only)\b""")

    fun score(o: Option, lastGroup: String?): Int {
        var s = 0
        if (o.direct) s += 20 else if (o.torrent) s += 2 else return Int.MIN_VALUE
        if (o.cached) s += 6
        if (dub.containsMatchIn(o.text)) s += 10
        if (subOnly.containsMatchIn(o.text) && !dub.containsMatchIn(o.text)) s -= 12
        if (lastGroup != null && o.group == lastGroup) s += 8
        s += when (o.quality) { in 700..1100 -> 4; in 400..699 -> 2; in 1101..1600 -> 3; else -> 0 }
        if (o.quality >= 2000) s -= 3 // 4K is heavy for a channel that never stops
        return s
    }

    fun pick(options: List<Option>, lastGroup: String?): Option? =
        options.map { it to score(it, lastGroup) }.filter { it.second > Int.MIN_VALUE }.maxByOrNull { it.second }?.first
}
