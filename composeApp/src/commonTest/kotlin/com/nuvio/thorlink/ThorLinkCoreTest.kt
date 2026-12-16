package com.nuvio.thorlink

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Thor Link protocol 2. These run on a plain JVM in CI for both apps (the core file is identical in each).
 * The session tests drive a pretend Thor, Shield and Sony through the handoff machine and fail if two
 * devices ever play at once, or if the Thor keeps its player while a TV has the movie.
 */
class ThorLinkCoreTest {

    // ------------------------------------------------------------------------------------ languages and tracks

    @Test
    fun languagesFoldToOneCode() {
        assertEquals("en", Languages.normalize("eng"))
        assertEquals("en", Languages.normalize("en-US"))
        assertEquals("en", Languages.normalize("English (SDH)"))
        assertEquals("ja", Languages.normalize("jpn"))
        assertEquals("es", Languages.normalize("Latino"))
        assertNull(Languages.normalize("und"))
        assertNull(Languages.normalize("xx"))
        assertEquals("ja", Languages.mentionedIn("Japanese [Original] 2.0"))
        assertNull(Languages.mentionedIn("Stereo"))
    }

    private val dualAudio = listOf(
        LinkTrack("a0", "Japanese 2.0", "jpn", selected = true),
        LinkTrack("a1", "English 5.1", "eng"),
        LinkTrack("a2", "English Commentary", "eng"),
    )

    @Test
    fun englishDubIsTrackTwoNotCommentary() {
        assertEquals("a1", TrackMatch.audio(dualAudio, AudioWish("en", null))?.key)
        assertEquals("a1", TrackMatch.audio(dualAudio, AudioWish("eng", "English 5.1"))?.key)
        assertEquals("a2", TrackMatch.audio(dualAudio, AudioWish("en", "English Commentary"))?.key)
    }

    @Test
    fun neverSwapsInAnotherLanguage() {
        val japaneseOnly = listOf(LinkTrack("a0", "Japanese", "ja", selected = true))
        assertNull(TrackMatch.audio(japaneseOnly, AudioWish("en", "English")))
        val plan = TicketApply.plan(ticket().copy(audio = AudioWish("en", "English")), japaneseOnly, emptyList(), emptyList(), 0, 1f)
        assertTrue(plan.audioMissing)
        assertNull(plan.audioKey)
    }

    @Test
    fun unlabeledTracksMatchByName() {
        val tracks = listOf(LinkTrack("1", "Track 1", null), LinkTrack("2", "English", null))
        assertEquals("2", TrackMatch.audio(tracks, AudioWish("en", null))?.key)
    }

    @Test
    fun fullEnglishCaptionsBeatForcedOnes() {
        val subs = listOf(LinkTrack("s0", "English (Forced)", "en"), LinkTrack("s1", "English", "en"), LinkTrack("s2", "English SDH", "en"))
        assertEquals("s1", TrackMatch.subtitle(subs, SubtitleWish(language = "en", name = "English"))?.key)
        assertEquals("s0", TrackMatch.subtitle(subs, SubtitleWish(language = "en", name = "English (Forced)"))?.key)
    }

    @Test
    fun captionPlanCoversOffAddonsAndFallback() {
        val builtIn = listOf(LinkTrack("s0", "Japanese", "ja", selected = true))
        val addons = listOf(LinkTrack("os:1", "English", "en"), LinkTrack("os:2", "Spanish", "es"))
        val off = TicketApply.plan(ticket().copy(subtitle = SubtitleWish(off = true)), emptyList(), builtIn, addons, 0, 1f)
        assertTrue(off.subtitlesOff)
        val byId = TicketApply.plan(ticket().copy(subtitle = SubtitleWish(language = "es", addonId = "os:2")), emptyList(), builtIn, addons, 0, 1f)
        assertEquals("os:2", byId.addonSubtitleKey)
        val fallback = TicketApply.plan(ticket().copy(subtitle = SubtitleWish(language = "en", name = "English")), emptyList(), builtIn, addons, 0, 1f)
        assertNull(fallback.subtitleKey)
        assertEquals("os:1", fallback.addonSubtitleKey)
    }

    @Test
    fun planCarriesOffsetAndSpeedOnlyWhenTheyDiffer() {
        val plan = TicketApply.plan(ticket().copy(subtitleDelayMs = 250, speed = 1.25f), emptyList(), emptyList(), emptyList(), 100, 1f)
        assertEquals(150, plan.subtitleDelayDeltaMs)
        assertEquals(1.25f, plan.speed)
        val same = TicketApply.plan(ticket(), emptyList(), emptyList(), emptyList(), 0, 1f)
        assertEquals(0, same.subtitleDelayDeltaMs)
        assertNull(same.speed)
    }

    @Test
    fun alreadySelectedTracksAreLeftAlone() {
        val plan = TicketApply.plan(ticket().copy(audio = AudioWish("ja", null)), dualAudio, emptyList(), emptyList(), 0, 1f)
        assertNull(plan.audioKey)
        assertFalse(plan.audioMissing)
    }

    // ------------------------------------------------------------------------------------ the ticket

    private fun ticket(pos: Long = 600_000L) = ResumeTicket(
        title = "The Dark Knight",
        url = "https://example.com/v.mkv",
        positionMs = pos,
        durationMs = 9_120_000L,
    )

    @Test
    fun ticketSurvivesTheWire() {
        val full = ResumeTicket(
            title = "Dragon Ball Z", url = "https://cdn.example/dbz-s1e5.mkv", headers = mapOf("Referer" to "https://x"),
            contentId = "tt0214341", contentType = "series", contentName = "Dragon Ball Z", videoId = "tt0214341:1:5",
            season = 1, episode = 5, episodeTitle = "Gohan's Rage", poster = "p", backdrop = "b", logo = "l", sourceName = "Torrentio",
            positionMs = 431_500L, durationMs = 1_380_000L, playing = false, live = false,
            audio = AudioWish("en", "English 2.0"), subtitle = SubtitleWish(false, "en", "Signs", "os:9", "https://s/9.srt"),
            subtitleDelayMs = -350, speed = 1.5f, queue = listOf(QueueEntry("series", "tt0214341", "Dragon Ball Z", "tt0214341:1:6")),
            partyId = "party-1", ageMs = 120L,
        )
        val text = full.toJson().toString()
        val back = ResumeTicket.fromJson(Json.parseToJsonElement(text) as JsonObject)
        assertEquals(full, back)
    }

    @Test
    fun ticketWithoutUrlIsRefused() {
        assertNull(ResumeTicket.fromJson(Json.parseToJsonElement("""{"title":"x"}""") as JsonObject))
    }

    @Test
    fun positionMovesOnlyWhilePlaying() {
        val playing = ticket(60_000L).copy(ageMs = 2_000L)
        assertEquals(65_000L, playing.positionAfter(3_000L))
        assertEquals(60_000L, playing.copy(playing = false).positionAfter(3_000L))
        assertEquals(0L, playing.copy(live = true).positionAfter(3_000L))
        assertEquals(9_119_000L, ticket(9_119_500L).positionAfter(10_000L))
        assertEquals(67_500L, playing.copy(speed = 1.5f).positionAfter(3_000L))
    }

    // ------------------------------------------------------------------------------------ commands

    @Test
    fun commandsNeedASessionAndAreNumbered() {
        val tracker = CommandTracker()
        assertNull(tracker.stamp("pause", 0L))
        tracker.startSession("tv-1")
        assertEquals(1L, tracker.stamp("pause", 0L))
        assertEquals(2L, tracker.stamp("seekTo", 0L))
        assertEquals(CommandTracker.Ack.Confirmed, tracker.onAck("tv-1", 1L, ok = true))
        assertEquals(CommandTracker.Ack.Unknown, tracker.onAck("tv-1", 1L, ok = true))
        assertEquals(CommandTracker.Ack.Stale, tracker.onAck("tv-0", 2L, ok = true))
    }

    @Test
    fun numbersKeepRisingAcrossReconnects() {
        val tracker = CommandTracker()
        tracker.startSession("s1", firstSeq = 1_000L)
        assertEquals(1_000L, tracker.stamp("pause", 0L))
        tracker.startSession("s1", firstSeq = 5L) // same session: nothing changes
        assertEquals(1_001L, tracker.stamp("play", 0L))
        tracker.startSession("s2", firstSeq = 10L) // an older clock never goes backwards
        assertEquals(1_002L, tracker.stamp("play", 0L))
    }

    @Test
    fun justStopLeavesNothingPlaying() {
        val m = onTv()
        assertEquals(listOf<HandoffAction>(HandoffAction.SendStop("shield", "s1")), m.stop())
        assertEquals(HandoffState.Local, m.state)
        assertTrue(m.stop().isEmpty())
    }

    @Test
    fun aNewSeekReplacesAnUnconfirmedOne() {
        val tracker = CommandTracker()
        tracker.startSession("s")
        tracker.stamp("seekTo", 0L)
        tracker.stamp("seekBy", 10L)
        tracker.stamp("seekTo", 20L)
        val late = tracker.overdue(10_000L)
        assertEquals(1, late.size)
        assertEquals(3L, late.single().seq)
        assertTrue(tracker.overdue(20_000L).isEmpty())
    }

    @Test
    fun theTvAppliesEachCommandOnce() {
        val guard = SessionGuard()
        assertEquals(SessionGuard.Verdict.Legacy, guard.check("thor", null, null))
        assertEquals(SessionGuard.Verdict.Stale, guard.check("thor", "x-1", 1L))
        val first = guard.begin("x")
        assertEquals(SessionGuard.Verdict.Apply, guard.check("thor", first, 1L))
        assertEquals(SessionGuard.Verdict.Repeat, guard.check("thor", first, 1L))
        assertEquals(SessionGuard.Verdict.Apply, guard.check("thor", first, 2L))
        assertEquals(SessionGuard.Verdict.Apply, guard.check("phone", first, 1L))
        val second = guard.begin("x")
        assertTrue(first != second)
        assertEquals(SessionGuard.Verdict.Stale, guard.check("thor", first, 3L))
        assertEquals(SessionGuard.Verdict.Apply, guard.check("thor", second, 1L))
        guard.end()
        assertEquals(SessionGuard.Verdict.Stale, guard.check("thor", second, 2L))
    }

    @Test
    fun capsComeFromTheHello() {
        val v2 = Json.parseToJsonElement("""{"t":"hello","v":2,"caps":["ticket","ack","future"]}""") as JsonObject
        assertEquals(setOf("ticket", "ack", "future"), LinkProtocol.caps(v2))
        val v1 = Json.parseToJsonElement("""{"t":"hello","v":1}""") as JsonObject
        assertTrue(LinkProtocol.caps(v1).isEmpty())
    }

    // ------------------------------------------------------------------------------------ handoff, step by step

    @Test
    fun sendWaitsForTheTvBeforeLettingGo() {
        val m = HandoffMachine()
        val sent = m.send("shield", ticket(), localPlaying = true, nowMs = 0L)
        assertEquals(HandoffAction.PauseLocal, sent.first())
        val play = sent.filterIsInstance<HandoffAction.SendPlay>().single()
        assertTrue(m.state is HandoffState.Sending)
        assertEquals(listOf(HandoffAction.ReleaseLocal), m.onTvPlaying("shield", play.requestId, "s1", null))
        assertEquals("s1", (m.state as HandoffState.OnTv).session)
    }

    @Test
    fun aFailedSendCarriesOnHere() {
        val m = HandoffMachine()
        val play = m.send("shield", ticket(), localPlaying = true, nowMs = 0L).filterIsInstance<HandoffAction.SendPlay>().single()
        val out = m.onTvFailed("shield", play.requestId, "no network")
        assertTrue(HandoffAction.PlayLocal in out)
        assertEquals(HandoffState.Local, m.state)
    }

    @Test
    fun aPausedMovieStaysPausedWhenTheSendFails() {
        val m = HandoffMachine()
        m.send("shield", ticket(), localPlaying = false, nowMs = 0L)
        val out = m.tick(15_000L)
        assertFalse(HandoffAction.PlayLocal in out)
        assertEquals(HandoffState.Local, m.state)
    }

    @Test
    fun aLateStartAfterGivingUpIsStopped() {
        val m = HandoffMachine()
        val play = m.send("shield", ticket(), localPlaying = true, nowMs = 0L).filterIsInstance<HandoffAction.SendPlay>().single()
        m.tick(16_000L)
        val out = m.onTvPlaying("shield", play.requestId, "s1", null)
        assertEquals(listOf<HandoffAction>(HandoffAction.SendStop("shield", "s1")), out)
        assertEquals(HandoffState.Local, m.state)
    }

    @Test
    fun takingBackPausesTheTvThenStopsItOnceTheThorPlays() {
        val m = onTv()
        val out = m.takeBack(1_000L, ticket(700_000L))
        assertEquals(HandoffAction.SendPause("shield", "s1"), out[0])
        assertEquals(700_000L, (out[1] as HandoffAction.OpenLocal).ticket.positionMs)
        assertEquals(listOf<HandoffAction>(HandoffAction.SendStop("shield", "s1")), m.onLocalReady())
        assertEquals(HandoffState.Local, m.state)
    }

    @Test
    fun aFailedTakeBackLeavesItOnTheTv() {
        val m = onTv()
        m.takeBack(1_000L)
        val out = m.onLocalFailed("source expired")
        assertTrue(HandoffAction.AbandonLocal in out)
        assertTrue(HandoffAction.SendResume("shield", "s1") in out)
        assertTrue(m.state is HandoffState.OnTv)
        val slow = onTv()
        slow.takeBack(0L)
        assertTrue(slow.tick(20_000L).contains(HandoffAction.SendResume("shield", "s1")))
    }

    @Test
    fun losingTheLinkNeverClaimsTheMovie() {
        val m = onTv()
        assertTrue(m.onLinkLost("shield").isEmpty())
        assertFalse((m.state as HandoffState.OnTv).linkUp)
        val out = m.onRejoinExpired("shield")
        assertTrue(out.none { it is HandoffAction.OpenLocal || it is HandoffAction.PlayLocal })
        assertTrue(m.state is HandoffState.Detached)
        m.onLinkRestored("shield", "s1", ticket(800_000L))
        assertEquals(800_000L, (m.state as HandoffState.OnTv).ticket.positionMs)
    }

    @Test
    fun reopeningTheThorFollowsTheTvWithoutPlayingHere() {
        val m = HandoffMachine()
        val out = m.onLinkRestored("shield", "s7", ticket(1_000_000L))
        assertTrue(out.isEmpty())
        assertEquals("s7", (m.state as HandoffState.OnTv).session)
        assertTrue(m.onLinkRestored("sony", null, null).isEmpty())
    }

    @Test
    fun movingBetweenTvsStopsTheFirstOnlyWhenTheSecondPlays() {
        val m = onTv()
        val out = m.moveTo("sony", 0L)
        assertEquals(HandoffAction.SendPause("shield", "s1"), out[0])
        val play = out[1] as HandoffAction.SendPlay
        assertEquals("sony", play.tv)
        val done = m.onTvPlaying("sony", play.requestId, "y1", null)
        assertEquals(HandoffAction.SendStop("shield", "s1"), done.first())
        assertEquals("sony", (m.state as HandoffState.OnTv).tv)
    }

    @Test
    fun aFailedMoveResumesTheFirstTv() {
        val m = onTv()
        val play = m.moveTo("sony", 0L)[1] as HandoffAction.SendPlay
        val out = m.onTvFailed("sony", play.requestId, null)
        assertTrue(HandoffAction.SendResume("shield", "s1") in out)
        assertEquals("shield", (m.state as HandoffState.OnTv).tv)
    }

    @Test
    fun theTvClosingDoesNotRestartTheThor() {
        val m = onTv()
        val out = m.onTvClosed("shield")
        assertTrue(out.none { it is HandoffAction.OpenLocal || it is HandoffAction.PlayLocal })
        assertEquals(HandoffState.Local, m.state)
    }

    private fun onTv(): HandoffMachine {
        val m = HandoffMachine()
        val play = m.send("shield", ticket(), localPlaying = true, nowMs = 0L).filterIsInstance<HandoffAction.SendPlay>().single()
        m.onTvPlaying("shield", play.requestId, "s1", null)
        return m
    }

    // ------------------------------------------------------------------------------------ a whole evening

    /** A pretend Thor, Shield and Sony that do what the machine says, and count who's playing. */
    private class World {
        enum class Local { Closed, Paused, Playing }
        var local = Local.Playing
        val tvs = mutableMapOf("shield" to false, "sony" to false) // playing?
        val tvSession = mutableMapOf<String, String?>()
        var sessions = 0
        val m = HandoffMachine()
        val log = mutableListOf<String>()

        fun apply(actions: List<HandoffAction>) {
            actions.forEach { a ->
                log += a.toString()
                when (a) {
                    HandoffAction.PauseLocal -> if (local != Local.Closed) local = Local.Paused
                    HandoffAction.PlayLocal -> if (local != Local.Closed) local = Local.Playing
                    HandoffAction.ReleaseLocal -> local = Local.Closed
                    HandoffAction.AbandonLocal -> local = Local.Closed
                    is HandoffAction.OpenLocal -> local = Local.Paused // loading
                    is HandoffAction.SendPause -> tvs[a.tv] = false
                    is HandoffAction.SendResume -> tvs[a.tv] = true
                    is HandoffAction.SendStop -> { tvs[a.tv] = false; tvSession[a.tv] = null }
                    is HandoffAction.SendPlay -> Unit // the TV answers later
                    is HandoffAction.Notify -> Unit
                }
            }
            check()
        }

        fun tvStarts(tv: String, requestId: String) {
            tvs[tv] = true
            val s = "$tv-${++sessions}"
            tvSession[tv] = s
            apply(m.onTvPlaying(tv, requestId, s, null))
        }

        fun localStarts() {
            local = Local.Playing
            apply(m.onLocalReady())
        }

        fun check() {
            val playing = tvs.values.count { it } + if (local == Local.Playing) 1 else 0
            assertTrue(playing <= 1, "Two devices playing at once after: ${log.takeLast(3)} (Thor $local, TVs $tvs)")
            if (m.state is HandoffState.OnTv) assertEquals(Local.Closed, local, "The Thor kept its player while the TV has the movie")
        }
    }

    @Test
    fun aWholeEveningKeepsOnePlayer() {
        val w = World()
        // Start on the Thor, send it to the Shield.
        val play = w.m.send("shield", ticket(), localPlaying = true, nowMs = 0L)
        w.apply(play)
        w.tvStarts("shield", (play[1] as HandoffAction.SendPlay).requestId)
        assertEquals(World.Local.Closed, w.local)
        // The Thor drops off Wi-Fi for a long time; the Shield plays on.
        w.apply(w.m.onLinkLost("shield"))
        w.apply(w.m.onRejoinExpired("shield"))
        assertTrue(w.tvs.getValue("shield"))
        // Back in touch: follow the Shield, then take it back.
        w.apply(w.m.onLinkRestored("shield", w.tvSession["shield"], ticket(1_200_000L)))
        w.apply(w.m.takeBack(10_000L))
        w.localStarts()
        assertEquals(World.Local.Playing, w.local)
        assertFalse(w.tvs.getValue("shield"))
        // Send it again, then move it to the Sony.
        val again = w.m.send("shield", ticket(1_300_000L), localPlaying = true, nowMs = 20_000L)
        w.apply(again)
        w.tvStarts("shield", (again[1] as HandoffAction.SendPlay).requestId)
        val move = w.m.moveTo("sony", 30_000L)
        w.apply(move)
        w.tvStarts("sony", (move[1] as HandoffAction.SendPlay).requestId)
        assertFalse(w.tvs.getValue("shield"))
        assertTrue(w.tvs.getValue("sony"))
        // And back to the Thor for bed.
        w.apply(w.m.takeBack(40_000L))
        w.localStarts()
        assertEquals(listOf(false, false), w.tvs.values.toList())
        assertEquals(World.Local.Playing, w.local)
    }

    @Test
    fun aSendLostMidwayNeverDoublesTheAudio() {
        val m = HandoffMachine()
        val play = m.send("shield", ticket(), localPlaying = true, nowMs = 0L).filterIsInstance<HandoffAction.SendPlay>().single()
        // Wi-Fi drops before the Shield answers: carry on here.
        assertTrue(HandoffAction.PlayLocal in m.onLinkLost("shield"))
        assertEquals(HandoffState.Local, m.state)
        // The Shield had started after all. When it reports in, the Thor stops it there.
        assertEquals(listOf<HandoffAction>(HandoffAction.SendStop("shield", "late")), m.onTvPlaying("shield", play.requestId, "late", null))
        assertEquals(HandoffState.Local, m.state)
    }

    // ------------------------------------------------------------------------------------ pairing

    @Test
    fun onlyApprovedDevicesGetIn() {
        val book = PairingBook()
        assertFalse(book.isTrusted("thor-1", "t0k3n"))
        book.approve("thor-1", "AYN Thor", "t0k3n-abcdef", 5L)
        assertTrue(book.isTrusted("thor-1", "t0k3n-abcdef"))
        assertFalse(book.isTrusted("thor-1", "t0k3n-abcdeg"))
        assertFalse(book.isTrusted("thor-2", "t0k3n-abcdef"))
        assertFalse(book.isTrusted("thor-1", null))
        val copy = PairingBook.fromJson(Json.parseToJsonElement(book.toJson().toString()) as kotlinx.serialization.json.JsonArray)
        assertTrue(copy.isTrusted("thor-1", "t0k3n-abcdef"))
        assertTrue(copy.revoke("thor-1"))
        assertFalse(copy.isTrusted("thor-1", "t0k3n-abcdef"))
    }

    @Test
    fun matchCodesAreFourDigitsAndStable() {
        val a = PairingBook.matchCode("thor-1", "n1")
        assertEquals(4, a.length)
        assertTrue(a.all { it.isDigit() })
        assertEquals(a, PairingBook.matchCode("thor-1", "n1"))
        assertNotNull(PairingBook.matchCode("thor-1", "n2"))
    }
}
