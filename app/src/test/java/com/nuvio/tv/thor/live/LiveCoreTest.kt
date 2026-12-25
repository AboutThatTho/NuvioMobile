package com.nuvio.tv.thor.live

import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Live TV's guide rules, reminders and Quick Switch, on a plain JVM. */
class LiveCoreTest {
    private val min = 60_000L
    private fun l(a: Long, b: Long) = LiveGuidePolicy.Listing(a * min, b * min)

    // ------------------------------------------------------------ the supplied policy

    @Test
    fun theSuppliedPolicyChecksPass() = verifyGuidePolicy()

    @Test
    fun okOnTheGuideNeverTunesAPastOrFutureListing() {
        val slot = l(540, 570) // 9:00–9:30
        assertEquals(LiveGuidePolicy.Action.WATCH_LIVE, LiveGuidePolicy.program(slot, 552 * min, false)) // 9:12
        // The old rule (start <= now + 5 min) tuned a show starting in 3 minutes; now it opens its details.
        assertEquals(LiveGuidePolicy.Action.FUTURE_DETAILS, LiveGuidePolicy.program(l(555, 585), 552 * min, false))
        // And an ended show is never tuned.
        assertEquals(LiveGuidePolicy.Action.PAST_DETAILS, LiveGuidePolicy.program(l(510, 540), 552 * min, false))
        assertEquals(LiveGuidePolicy.Action.RETURN_TO_PLAYER, LiveGuidePolicy.program(slot, 552 * min, true))
    }

    @Test
    fun progressIsDrawnFromLiveTimestamps() {
        // 9:12 in a 9:00–9:30 slot is 40%.
        assertTrue(kotlin.math.abs(LiveGuidePolicy.progress(l(540, 570), 552 * min)!! - 0.4f) < 0.0001f)
        assertNull(LiveGuidePolicy.progress(l(570, 600), 552 * min))
    }

    // ------------------------------------------------------------ layout

    @Test
    fun rowsHaveGapsAndNoOverlap() {
        val cells = LiveGuideLayout.row(listOf(l(0, 30), l(45, 90), l(80, 120)), 0, 150 * min)
        assertEquals(listOf(0L, 30L, 45L, 80L, 120L), cells.map { it.startMs / min })
        assertEquals(listOf(30L, 45L, 80L, 120L, 150L), cells.map { it.endMs / min })
        assertEquals(listOf(0, -1, 1, 2, -1), cells.map { it.index })
        // Every instant belongs to one cell.
        for (t in 0 until 150) assertEquals(1, cells.count { it.contains(t * min) })
    }

    @Test
    fun anEmptyChannelIsOneGap() {
        val cells = LiveGuideLayout.row(emptyList(), 0, 60 * min)
        assertEquals(1, cells.size)
        assertTrue(cells[0].gap)
    }

    @Test
    fun upAndDownKeepTheInstantAcrossALongGame() {
        val game = LiveGuideLayout.row(listOf(l(0, 30), l(30, 150)), 0, 180 * min) // a two-hour game from 0:30
        val halves = LiveGuideLayout.row(listOf(l(0, 30), l(30, 60), l(60, 90), l(90, 120)), 0, 180 * min)
        var anchor = 95 * min // on the fourth half hour
        val onGame = LiveGuideLayout.landing(game, anchor)!!
        anchor = LiveGuideLayout.keepAnchor(anchor, game[onGame], 10 * min)
        assertEquals(95 * min, anchor) // the game holds 95 min, so the cursor stays
        val back = LiveGuideLayout.landing(halves, anchor)!!
        assertEquals(90 * min, halves[back].startMs) // not the 30-min slot the game started in
    }

    @Test
    fun theWindowFollowsWhatIsLoaded() {
        val now = (21 * 60 + 12) * min
        val (from, to) = LiveGuideLayout.window(now, now + 2 * 60 * min)
        assertEquals((20 * 60 + 30) * min, from)
        assertEquals(from + 3 * 60 * min, to) // at least three hours
        val (_, far) = LiveGuideLayout.window(now, now + 40 * 60 * min)
        assertEquals(from + 24 * 60 * min, far) // at most a day
    }

    @Test
    fun timesAddTheDayAcrossMidnight() {
        val zone = ZoneId.of("America/New_York")
        val now = java.time.ZonedDateTime.of(2026, 12, 17, 23, 40, 0, 0, zone).toInstant().toEpochMilli()
        val half = now + 50 * min // 12:30 AM tomorrow
        assertFalse(LiveTimes.label(now, now, zone, Locale.US).contains("Fri"))
        assertTrue(LiveTimes.label(half, now, zone, Locale.US).startsWith("Fri "))
    }

    @Test
    fun timesFollowDaylightSaving() {
        val zone = ZoneId.of("America/New_York")
        // 2027-03-14 2:00 AM EST jumps to 3:00 AM EDT: a listing an hour after 1:30 AM is labelled 3:30 AM.
        val before = java.time.ZonedDateTime.of(2027, 3, 14, 1, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertTrue(LiveTimes.time(before + 60 * min, zone, Locale.US).startsWith("3:30"))
    }

    @Test
    fun minutesLeftRoundUp() {
        assertEquals(18, LiveTimes.minutesLeft(570 * min, 552 * min))
        assertEquals(1, LiveTimes.minutesLeft(570 * min, 570 * min - 20_000L))
        assertEquals(0, LiveTimes.minutesLeft(570 * min, 571 * min))
    }

    // ------------------------------------------------------------ reminders

    private fun r(start: Long, title: String = "Cowboy Bebop", profile: String = "1") =
        LiveReminder(profile, "p:toonami", "Toonami Nights", title, start * min, (start + 30) * min)

    @Test
    fun remindersDedupeAndCancel() {
        var book = ReminderBook().toggle(r(570))
        assertTrue(book.has("1", "p:toonami", "cowboy bebop", 570 * min))
        assertFalse(book.has("2", "p:toonami", "Cowboy Bebop", 570 * min)) // another profile's
        book = book.toggle(r(570)) // the same press again cancels rather than doubling
        assertTrue(book.all.isEmpty())
        book = book.toggle(r(570)).toggle(r(600, "Samurai Champloo"))
        book = book.cancel(r(570).id)
        assertEquals(listOf("Samurai Champloo"), book.all.map { it.title })
    }

    @Test
    fun remindersFollowGuideCorrections() {
        val book = ReminderBook().toggle(r(570)).toggle(r(600, "Gone Show"))
        val (fixed, dropped) = book.reconcile({ listOf(ReminderListing(575 * min, 605 * min, "Cowboy Bebop")) }, loadedUntilMs = 2000 * min)
        assertEquals(575 * min, fixed.all.single().startMs)
        assertEquals(listOf("Gone Show"), dropped.map { it.title })
        // Beyond what's loaded, a reminder is left alone.
        val (later, none) = ReminderBook().toggle(r(3000)).reconcile({ emptyList() }, loadedUntilMs = 2000 * min)
        assertEquals(1, later.all.size); assertTrue(none.isEmpty())
    }

    @Test
    fun remindersFireOnceAndNeverForAnEndedShow() {
        var book = ReminderBook().toggle(r(570))
        assertTrue(book.due("1", 560 * min).isEmpty())
        assertEquals(1, book.due("1", 569 * min + 30_000L).size)
        book = book.markFired(book.due("1", 569 * min + 30_000L).map { it.id })
        assertTrue(book.due("1", 571 * min).isEmpty()) // shown once
        assertTrue(ReminderBook().toggle(r(570)).due("1", 601 * min).isEmpty()) // the clock jumped past the end
        assertTrue(ReminderBook().toggle(r(570)).due("2", 571 * min).isEmpty()) // not another profile's
        assertTrue(book.prune(601 * min).all.isEmpty())
    }

    // ------------------------------------------------------------ Quick Switch

    @Test
    fun quickSwitchBrowsesWithoutTuningAndSwitchesOnceOnOk() {
        val q = QuickSwitch()
        assertTrue(q.show(favorites = listOf("ny", "toonami", "kungfu"), recent = listOf("toonami", "classic", "kungfu"), playing = "kungfu"))
        assertEquals(listOf("ny", "toonami", "classic"), q.items) // no duplicates, not what's playing
        repeat(100) { q.key(if (it % 3 == 0) QuickSwitch.Key.LEFT else QuickSwitch.Key.RIGHT) }
        assertEquals(0, q.switches) // a hundred moves, no tune
        val target = q.focused
        assertEquals(QuickSwitch.Result.Switch(target!!), q.key(QuickSwitch.Key.OK))
        assertEquals(QuickSwitch.Result.Ignored, q.key(QuickSwitch.Key.OK)) // a held OK can't switch twice
        assertEquals(1, q.switches)
    }

    @Test
    fun quickSwitchBackClosesWithoutSwitching() {
        val q = QuickSwitch()
        q.show(listOf("a", "b"), emptyList(), playing = "c")
        q.key(QuickSwitch.Key.RIGHT)
        assertEquals(QuickSwitch.Result.Closed, q.key(QuickSwitch.Key.BACK))
        assertFalse(q.open)
        assertEquals(0, q.switches)
    }

    @Test
    fun quickSwitchRespectsRestrictionsAndFillsFromTheList() {
        val q = QuickSwitch()
        q.show(listOf("adult"), emptyList(), playing = "x", allowed = { it != "adult" }, fallback = listOf("x", "y", "z"))
        assertEquals(listOf("y", "z"), q.items)
        assertFalse(QuickSwitch().show(emptyList(), emptyList(), playing = "x"))
    }

    // ------------------------------------------------------------ names

    @Test
    fun channelNamesReadCleanly() {
        assertEquals("Sky News Australia" to "AU", LiveNames.split("AU | SKY NEWS AUSTRALIA"))
        assertEquals("ABC News" to "AU", LiveNames.split("AU| ABC NEWS"))
        assertEquals("9Life" to "AU", LiveNames.split("AU | 9LIFE"))
        assertEquals("NITV" to "AU", LiveNames.split("AU | NITV"))
        assertEquals("Fox Sports 501" to "AU", LiveNames.split("AU | FOX SPORTS 501"))
        assertEquals("ESPN HD" to "US", LiveNames.split("US: ESPN HD"))
        assertEquals("Toonami Nights" to null, LiveNames.split("Toonami Nights")) // already fine
        assertEquals("Channel 9" to "AU", LiveNames.split("AU | CHANNEL 9"))
    }

    // ------------------------------------------------------------ 24/7 stations

    private fun dbz(n: Int) = StationSchedule((1..n).map { StationItem("tt0214341:1:$it", 1, it, "Episode $it", 24 * min) }, epochMs = 0L)

    @Test
    fun stationsRunOnTheClock() {
        val s = dbz(10)
        val slot = s.at(9 * 60 * min + 12 * min)!! // 9:12 into the day
        // 552 min / 24 = 23 slots in: 23 % 10 = episode 4 (index 3), started at 552 - 552 % 24 = 552
        assertEquals(3, slot.index)
        assertEquals(552 * min, slot.startMs)
        assertEquals(0L, slot.offsetAt(552 * min))
        assertEquals(12 * min, s.at(564 * min)!!.offsetAt(564 * min))
        // Every device asking at the same moment gets the same answer, and the lineup loops.
        assertEquals(s.at(1_000 * min), dbz(10).at(1_000 * min))
        assertEquals(s.at(5 * min)!!.index, s.at(5 * min + s.cycleMs)!!.index)
    }

    @Test
    fun stationsListTheirSlotsForTheGuide() {
        val s = dbz(3)
        val slots = s.between(0, 2 * 60 * min)
        assertEquals(5, slots.size) // 0, 24, 48, 72, 96 (120 is the end)
        assertEquals(listOf(0, 1, 2, 0, 1), slots.map { it.index })
        assertEquals(slots[0].endMs, slots[1].startMs)
        assertEquals(s.next(slots[2]).index, 0)
    }

    @Test
    fun stationsPreferAPlayableEnglishDub() {
        val japanese = StationPicker.Option("a", "DBZ S01E05 1080p JPN", direct = true, torrent = false, quality = 1080, group = "x", cached = true)
        val dub = StationPicker.Option("b", "Dragon Ball Z 05 720p English Dub", direct = true, torrent = false, quality = 720, group = "y", cached = true)
        val torrent = StationPicker.Option("c", "DBZ 05 Dual Audio", direct = false, torrent = true, quality = 1080, group = null, cached = false)
        assertEquals("b", StationPicker.pick(listOf(japanese, dub, torrent), null)?.key)
        // A steady source wins ties, so episodes keep the same audio and quality.
        val dub2 = dub.copy(key = "d", group = "x")
        assertEquals("d", StationPicker.pick(listOf(dub, dub2), lastGroup = "x")?.key)
        assertNull(StationPicker.pick(listOf(japanese.copy(direct = false)), null))
    }

    @Test
    fun blocksTakeTurnsAndShortShowsStartOver() {
        fun show(name: String, n: Int) = (1..n).map { StationItem("$name:$it", 1, it, "$name $it", 24 * min, show = name) }
        val block = StationLineup.rotate(listOf(show("DBZ", 3), show("Bebop", 2), show("Gundam", 1)))
        assertEquals(listOf("DBZ 1", "Bebop 1", "Gundam 1", "DBZ 2", "Bebop 2", "Gundam 1", "DBZ 3", "Bebop 1", "Gundam 1"), block.map { it.title })
    }

    @Test
    fun shufflesAreTheSameEverywhere() {
        val films = (1..20).map { StationItem("tt$it", null, null, "Film $it", 100 * min, type = "movie") }
        val a = StationLineup.shuffled(films, 42L)
        assertEquals(a, StationLineup.shuffled(films, 42L))
        assertEquals(films.toSet(), a.toSet())
        assertFalse(a == films)
    }
}
