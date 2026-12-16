package com.nuvio.thorlink

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/*
 * Thor Link, protocol 2: the parts both apps share, word for word.
 *
 * This file is copied unchanged into Nuvio Thor (composeApp commonMain) and Nuvio TV Thor (app main).
 * It has no Android code, no clock and no I/O, so every rule here is unit tested on a plain JVM.
 * Keep the two copies identical: ThorLinkCoreTest checks the behaviour, CI checks the copies match.
 *
 * The rules it enforces:
 *  - One player owns the movie at a time. The Thor lets go of its player only once the TV confirms
 *    it is playing, and takes it back only once its own player is ready; a failure hands it back.
 *  - Every command carries the session it was meant for and a sequence number. The TV applies each
 *    one once, ignores commands for a session that has ended, and confirms what it did.
 *  - A handoff carries everything needed to carry on: position, audio, captions, offset, speed, queue.
 */

object LinkProtocol {
    const val VERSION = 2

    /** What a side can do, announced in its hello as `caps`. Unknown ones are ignored. */
    const val CAP_TICKET = "ticket"
    const val CAP_ACK = "ack"
    const val CAP_PAIR = "pair"
    const val CAP_HANDOFF = "handoff"
    val ALL_CAPS = listOf(CAP_TICKET, CAP_ACK, CAP_PAIR, CAP_HANDOFF)

    fun caps(hello: JsonObject): Set<String> {
        val listed = (hello["caps"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() }?.toSet()
        if (listed != null) return listed
        return emptySet() // protocol 1: basic controls only
    }
}

// ------------------------------------------------------------------------------------------------ JSON helpers

internal fun JsonPrimitive.contentOrNullSafe(): String? = if (this is JsonNull) null else content

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNullSafe()?.takeIf { it.isNotEmpty() }
internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
internal fun JsonObject.int(key: String): Int? = long(key)?.toInt()
internal fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

private fun putIfNotNull(builder: MutableMap<String, JsonElement>, key: String, value: String?) {
    if (value != null) builder[key] = JsonPrimitive(value)
}

// ------------------------------------------------------------------------------------------------ languages

/** Language names and codes, folded to one code so "eng", "en-US" and "English" all match. */
object Languages {
    private val aliases: Map<String, String> = buildMap {
        fun add(code: String, vararg names: String) {
            put(code, code)
            names.forEach { put(it, code) }
        }
        add("en", "eng", "english")
        add("ja", "jpn", "japanese", "jp")
        add("es", "spa", "spanish", "espanol", "español", "castellano", "latino", "lat")
        add("fr", "fre", "fra", "french", "francais", "français")
        add("de", "ger", "deu", "german", "deutsch")
        add("it", "ita", "italian", "italiano")
        add("pt", "por", "portuguese", "portugues", "português", "brazilian")
        add("ru", "rus", "russian")
        add("zh", "chi", "zho", "chinese", "mandarin", "cantonese")
        add("ko", "kor", "korean")
        add("ar", "ara", "arabic")
        add("hi", "hin", "hindi")
        add("tr", "tur", "turkish")
        add("pl", "pol", "polish")
        add("nl", "dut", "nld", "dutch")
        add("sv", "swe", "swedish")
        add("no", "nor", "nob", "norwegian")
        add("da", "dan", "danish")
        add("fi", "fin", "finnish")
        add("el", "gre", "ell", "greek")
        add("he", "heb", "hebrew")
        add("th", "tha", "thai")
        add("vi", "vie", "vietnamese")
        add("id", "ind", "indonesian")
        add("ms", "may", "msa", "malay")
        add("tl", "tgl", "fil", "tagalog", "filipino")
        add("uk", "ukr", "ukrainian")
        add("cs", "cze", "ces", "czech")
        add("hu", "hun", "hungarian")
        add("ro", "rum", "ron", "romanian")
    }

    /** "en", "eng", "en-US", "English (SDH)" → "en"; null when unknown. */
    fun normalize(raw: String?): String? {
        val text = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "und" } ?: return null
        aliases[text]?.let { return it }
        val head = text.split('-', '_', ' ', '(', '[', '.', ',', '/').firstOrNull { it.isNotEmpty() } ?: return null
        return aliases[head]
    }

    /** The language a track's name mentions ("English 5.1", "Japanese [Original]"), if any. */
    fun mentionedIn(name: String?): String? {
        val words = name?.lowercase()?.split(' ', '-', '_', '(', ')', '[', ']', '.', ',', '/', '|', ':')?.filter { it.length >= 2 } ?: return null
        for (word in words) aliases[word]?.takeIf { word.length >= 3 || words.size == 1 }?.let { return it }
        return null
    }
}

// ------------------------------------------------------------------------------------------------ tracks

/** An audio or caption track as a player lists it. [key] is whatever that player selects it by. */
data class LinkTrack(val key: String, val name: String, val language: String?, val selected: Boolean = false)

/** Which audio track to carry over: its language and name as the sending player showed them. */
data class AudioWish(val language: String?, val name: String?)

/** Which captions to carry over. [off] wins; an add-on subtitle is matched by id, then like a track. */
data class SubtitleWish(
    val off: Boolean = false,
    val language: String? = null,
    val name: String? = null,
    val addonId: String? = null,
    val addonUrl: String? = null,
)

object TrackMatch {
    private val commentary = listOf("commentary", "comment", "director", "descriptive", "description", "audio description", " ad ")
    private val sdh = listOf("sdh", "hearing", "cc")
    private val forced = listOf("forced", "signs", "songs")

    private fun has(text: String, words: List<String>) = words.any { (" " + text.lowercase() + " ").contains(it) }

    private fun languageOf(track: LinkTrack): String? = Languages.normalize(track.language) ?: Languages.mentionedIn(track.name)

    /**
     * The track that best matches [language] and [name]: the same name and language first, then the same
     * language. Commentary, forced and SDH tracks lose unless the wish names them. Null when no track has
     * the wanted language (never a different language "because it's close").
     */
    fun best(tracks: List<LinkTrack>, language: String?, name: String?): LinkTrack? {
        if (tracks.isEmpty()) return null
        val wantLang = Languages.normalize(language) ?: Languages.mentionedIn(name)
        val wantName = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val wantsCommentary = wantName != null && has(wantName, commentary)
        val wantsForced = wantName != null && has(wantName, forced)
        val wantsSdh = wantName != null && has(wantName, sdh)
        var best: LinkTrack? = null
        var bestScore = Int.MIN_VALUE
        tracks.forEachIndexed { i, track ->
            val lang = languageOf(track)
            if (wantLang != null && lang != null && lang != wantLang) return@forEachIndexed
            val trackName = track.name.lowercase()
            var score = 0
            if (wantLang != null && lang == wantLang) score += 50
            if (wantLang != null && lang == null) score -= 20 // unlabeled: only if nothing better
            if (wantName != null && trackName == wantName) score += 30
            else if (wantName != null && (trackName.contains(wantName) || wantName.contains(trackName)) && trackName.isNotBlank()) score += 10
            if (has(trackName, commentary) != wantsCommentary) score -= 40
            if (has(trackName, forced) != wantsForced) score -= 25
            if (has(trackName, sdh) != wantsSdh) score -= 5
            score -= i // earlier tracks win ties
            if (score > bestScore) { best = track; bestScore = score }
        }
        val pick = best ?: return null
        if (wantLang != null && languageOf(pick) == null && tracks.size > 1 && wantName == null) return null
        if (wantLang == null && wantName == null) return null
        return pick
    }

    fun audio(tracks: List<LinkTrack>, wish: AudioWish?): LinkTrack? = wish?.let { best(tracks, it.language, it.name) }

    /** A built-in caption track for [wish], or null (off, an add-on subtitle, or nothing that matches). */
    fun subtitle(tracks: List<LinkTrack>, wish: SubtitleWish?): LinkTrack? {
        if (wish == null || wish.off || wish.addonId != null) return null
        return best(tracks, wish.language, wish.name)
    }

    /** An add-on subtitle for [wish]: the same id first, then the same language and name. */
    fun addonSubtitle(addons: List<LinkTrack>, wish: SubtitleWish?): LinkTrack? {
        if (wish == null || wish.off) return null
        if (wish.addonId != null) addons.firstOrNull { it.key == wish.addonId }?.let { return it }
        if (wish.addonId == null && wish.addonUrl == null) return null
        return best(addons, wish.language, wish.name)
    }
}

// ------------------------------------------------------------------------------------------------ the resume ticket

data class QueueEntry(val type: String, val id: String, val name: String, val videoId: String? = null, val poster: String? = null)

/**
 * Everything needed to carry on watching on another device. Built from the player that has the movie now,
 * applied by the one taking it. [sampledAtMs] is the sender's clock when [positionMs] was read; the receiver
 * only uses it through [positionAt] with the same clock (the sender's ticks are sent as an age instead).
 */
data class ResumeTicket(
    val title: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val contentId: String? = null,
    val contentType: String? = null,
    val contentName: String? = null,
    val videoId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val sourceName: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = true,
    val live: Boolean = false,
    val audio: AudioWish? = null,
    val subtitle: SubtitleWish? = null,
    val subtitleDelayMs: Int = 0,
    val speed: Float = 1f,
    val queue: List<QueueEntry> = emptyList(),
    val partyId: String? = null,
    val ageMs: Long = 0L,
) {
    /** Where the movie is now, [elapsedMs] after the ticket was read (live streams always rejoin live). */
    fun positionAfter(elapsedMs: Long): Long {
        if (live) return 0L
        val moved = if (playing) ((ageMs + elapsedMs.coerceAtLeast(0L)) * speed).toLong() else 0L
        val at = positionMs + moved
        return if (durationMs > 0) at.coerceAtMost((durationMs - 1_000L).coerceAtLeast(0L)) else at
    }

    fun toJson(): JsonObject = JsonObject(buildMap {
        put("title", JsonPrimitive(title))
        put("url", JsonPrimitive(url))
        if (headers.isNotEmpty()) put("headers", JsonObject(headers.mapValues { JsonPrimitive(it.value) }))
        putIfNotNull(this, "contentId", contentId)
        putIfNotNull(this, "contentType", contentType)
        putIfNotNull(this, "contentName", contentName)
        putIfNotNull(this, "videoId", videoId)
        season?.let { put("season", JsonPrimitive(it)) }
        episode?.let { put("episode", JsonPrimitive(it)) }
        putIfNotNull(this, "episodeTitle", episodeTitle)
        putIfNotNull(this, "poster", poster)
        putIfNotNull(this, "backdrop", backdrop)
        putIfNotNull(this, "logo", logo)
        putIfNotNull(this, "sourceName", sourceName)
        put("pos", JsonPrimitive(positionMs))
        put("dur", JsonPrimitive(durationMs))
        put("playing", JsonPrimitive(playing))
        if (live) put("live", JsonPrimitive(true))
        audio?.let { a ->
            put("audio", buildJsonObject { a.language?.let { put("lang", it) }; a.name?.let { put("name", it) } })
        }
        subtitle?.let { s ->
            put("sub", buildJsonObject {
                if (s.off) put("off", true)
                s.language?.let { put("lang", it) }
                s.name?.let { put("name", it) }
                s.addonId?.let { put("addonId", it) }
                s.addonUrl?.let { put("addonUrl", it) }
            })
        }
        if (subtitleDelayMs != 0) put("subDelay", JsonPrimitive(subtitleDelayMs))
        if (speed != 1f) put("speed", JsonPrimitive(speed.toDouble()))
        if (queue.isNotEmpty()) put("queue", buildJsonArray {
            queue.forEach { q ->
                add(buildJsonObject {
                    put("type", q.type); put("id", q.id); put("name", q.name)
                    q.videoId?.let { put("videoId", it) }
                    q.poster?.let { put("poster", it) }
                })
            }
        })
        putIfNotNull(this, "party", partyId)
        if (ageMs > 0) put("age", JsonPrimitive(ageMs))
    })

    companion object {
        fun fromJson(json: JsonObject?): ResumeTicket? {
            json ?: return null
            val url = json.str("url") ?: return null
            return ResumeTicket(
                title = json.str("title") ?: "Video",
                url = url,
                headers = json.obj("headers")?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNullSafe()?.let { k to it } }?.toMap().orEmpty(),
                contentId = json.str("contentId"),
                contentType = json.str("contentType"),
                contentName = json.str("contentName"),
                videoId = json.str("videoId"),
                season = json.int("season"),
                episode = json.int("episode"),
                episodeTitle = json.str("episodeTitle"),
                poster = json.str("poster"),
                backdrop = json.str("backdrop"),
                logo = json.str("logo"),
                sourceName = json.str("sourceName"),
                positionMs = json.long("pos")?.coerceAtLeast(0L) ?: 0L,
                durationMs = json.long("dur")?.coerceAtLeast(0L) ?: 0L,
                playing = json.bool("playing") ?: true,
                live = json.bool("live") ?: false,
                audio = json.obj("audio")?.let { AudioWish(it.str("lang"), it.str("name")) },
                subtitle = json.obj("sub")?.let {
                    SubtitleWish(it.bool("off") ?: false, it.str("lang"), it.str("name"), it.str("addonId"), it.str("addonUrl"))
                },
                subtitleDelayMs = json.int("subDelay") ?: 0,
                speed = (json.dbl("speed") ?: 1.0).toFloat().takeIf { it in 0.25f..4f } ?: 1f,
                queue = json.arr("queue")?.mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    QueueEntry(o.str("type") ?: return@mapNotNull null, o.str("id") ?: return@mapNotNull null, o.str("name") ?: "", o.str("videoId"), o.str("poster"))
                }.orEmpty(),
                partyId = json.str("party"),
                ageMs = json.long("age")?.coerceAtLeast(0L) ?: 0L,
            )
        }
    }
}

/** Steps that bring a freshly opened player in line with a ticket, once its tracks are known. */
data class TicketPlan(
    val audioKey: String?,
    val subtitleKey: String?,
    val addonSubtitleKey: String?,
    val subtitlesOff: Boolean,
    val subtitleDelayDeltaMs: Int,
    val speed: Float?,
    /** The wanted audio language isn't on this source (say a Japanese-only file for an English dub). */
    val audioMissing: Boolean,
)

object TicketApply {
    fun plan(
        ticket: ResumeTicket,
        audio: List<LinkTrack>,
        subtitles: List<LinkTrack>,
        addonSubtitles: List<LinkTrack>,
        currentSubtitleDelayMs: Int,
        currentSpeed: Float,
    ): TicketPlan {
        val audioPick = TrackMatch.audio(audio, ticket.audio)
        val wish = ticket.subtitle
        var addonPick = TrackMatch.addonSubtitle(addonSubtitles, wish)
        val subPick = if (addonPick == null) TrackMatch.subtitle(subtitles, wish) else null
        // English captions were built into the Thor's file but this source has none: an add-on's will do.
        if (addonPick == null && subPick == null && wish != null && !wish.off && wish.language != null) {
            addonPick = TrackMatch.best(addonSubtitles, wish.language, null)
        }
        val audioMissing = ticket.audio?.language?.let { Languages.normalize(it) } != null && audioPick == null && audio.isNotEmpty()
        return TicketPlan(
            audioKey = audioPick?.takeIf { !it.selected }?.key,
            subtitleKey = subPick?.takeIf { !it.selected }?.key,
            addonSubtitleKey = addonPick?.takeIf { !it.selected }?.key,
            subtitlesOff = wish?.off == true && (subtitles.any { it.selected } || addonSubtitles.any { it.selected }),
            subtitleDelayDeltaMs = ticket.subtitleDelayMs - currentSubtitleDelayMs,
            speed = ticket.speed.takeIf { it != currentSpeed },
            audioMissing = audioMissing,
        )
    }
}

// ------------------------------------------------------------------------------------------------ commands (Thor side)

/** A command the TV hasn't confirmed yet. */
data class PendingCommand(val seq: Long, val name: String, val sentAtMs: Long)

/**
 * Numbers the Thor's commands for the TV's current session and matches the TV's confirmations to them.
 * A new seek replaces an unconfirmed one (only the last place matters). Confirmations for another
 * session are ignored. Commands the TV hasn't confirmed in [timeoutMs] are reported once by [overdue].
 */
class CommandTracker(private val timeoutMs: Long = 4_000L) {
    var session: String? = null
        private set
    private var nextSeq = 1L
    private val pending = LinkedHashMap<Long, PendingCommand>()

    /**
     * Follows the TV's session [id]. The TV applies each sender's numbers in rising order, so [firstSeq]
     * should keep rising across reconnects too (the Thor passes its clock).
     */
    fun startSession(id: String?, firstSeq: Long = 1L) {
        if (id == session) return
        session = id
        pending.clear()
        if (firstSeq > nextSeq) nextSeq = firstSeq
    }

    /** The sequence number to send [name] with, or null when there's no session to send it to. */
    fun stamp(name: String, nowMs: Long): Long? {
        if (session == null) return null
        if (name == "seekTo" || name == "seekBy") pending.values.removeAll { it.name == "seekTo" || it.name == "seekBy" }
        if (name == "play" || name == "pause") pending.values.removeAll { it.name == "play" || it.name == "pause" }
        val seq = nextSeq++
        pending[seq] = PendingCommand(seq, name, nowMs)
        return seq
    }

    enum class Ack { Confirmed, Refused, Stale, Unknown }

    fun onAck(session: String?, seq: Long, ok: Boolean): Ack {
        if (session == null || session != this.session) return Ack.Stale
        val was = pending.remove(seq) ?: return Ack.Unknown
        return if (ok) Ack.Confirmed else Ack.Refused.also { pending.remove(was.seq) }
    }

    fun isPending(name: String): Boolean = pending.values.any { it.name == name }

    fun overdue(nowMs: Long): List<PendingCommand> {
        val late = pending.values.filter { nowMs - it.sentAtMs >= timeoutMs }
        late.forEach { pending.remove(it.seq) }
        return late
    }
}

// ------------------------------------------------------------------------------------------------ sessions (TV side)

/**
 * The TV's side of command numbering: one session per video it plays. Commands from protocol 1 clients
 * (no session, no number) are applied as before. Protocol 2 commands are applied once, in order;
 * a repeat is confirmed again without being applied; one for an ended session is refused.
 */
class SessionGuard {
    var session: String? = null
        private set
    private val lastSeq = HashMap<String, Long>()
    private var counter = 0L

    /** Starts a session for a new video and returns its id. [salt] keeps ids unique across restarts. */
    fun begin(salt: String): String {
        counter++
        val id = "$salt-$counter"
        session = id
        lastSeq.clear()
        return id
    }

    fun end() {
        session = null
        lastSeq.clear()
    }

    enum class Verdict { Apply, Repeat, Stale, Legacy }

    fun check(client: String, session: String?, seq: Long?): Verdict {
        if (session == null && seq == null) return Verdict.Legacy
        val current = this.session ?: return Verdict.Stale
        if (session != current || seq == null) return Verdict.Stale
        val last = lastSeq[client] ?: 0L
        if (seq <= last) return Verdict.Repeat
        lastSeq[client] = seq
        return Verdict.Apply
    }
}

// ------------------------------------------------------------------------------------------------ handoff (Thor side)

/** What the Thor should do next. The app carries these out; the machine never touches a player itself. */
sealed interface HandoffAction {
    /** Ask [tv] to play [ticket]; it answers `playing` or `playFailed` with [requestId]. */
    data class SendPlay(val tv: String, val ticket: ResumeTicket, val requestId: String) : HandoffAction
    data class SendPause(val tv: String, val session: String?) : HandoffAction
    data class SendResume(val tv: String, val session: String?) : HandoffAction
    data class SendStop(val tv: String, val session: String?) : HandoffAction

    /** Pause the Thor's own player (it stays loaded until the TV confirms). */
    data object PauseLocal : HandoffAction
    /** Carry on playing the Thor's own player (a send failed while it was still loaded). */
    data object PlayLocal : HandoffAction
    /** Close the Thor's own player and free its decoder: the TV has the movie. */
    data object ReleaseLocal : HandoffAction
    /** Open the Thor's own player from [ticket] (taking the movie back). */
    data class OpenLocal(val ticket: ResumeTicket) : HandoffAction
    /** Close a Thor player that was opening for a take-back that failed. */
    data object AbandonLocal : HandoffAction

    data class Notify(val text: String) : HandoffAction
}

/** Who has the movie, as far as the Thor knows. */
sealed interface HandoffState {
    /** The Thor (or nothing) has it. */
    data object Local : HandoffState
    data class Sending(val tv: String, val ticket: ResumeTicket, val requestId: String, val sinceMs: Long, val localWasPlaying: Boolean) : HandoffState
    data class OnTv(val tv: String, val session: String?, val ticket: ResumeTicket, val linkUp: Boolean = true) : HandoffState
    data class TakingBack(val tv: String?, val session: String?, val ticket: ResumeTicket, val sinceMs: Long) : HandoffState
    data class Moving(val from: String, val fromSession: String?, val to: String, val ticket: ResumeTicket, val requestId: String, val sinceMs: Long) : HandoffState
    /** The link to the TV is gone, but the TV was playing and probably still is. The Thor doesn't claim it. */
    data class Detached(val tv: String, val ticket: ResumeTicket) : HandoffState
}

class HandoffMachine(
    private val tvNames: (String) -> String = { it },
    private val sendTimeoutMs: Long = 15_000L,
    private val takeBackTimeoutMs: Long = 20_000L,
) {
    var state: HandoffState = HandoffState.Local
        private set
    private var requests = 0L
    private val abandoned = LinkedHashSet<String>()

    private fun newRequest(): String = "r" + (++requests)

    /** The TV tied to the current state, if any. */
    val tv: String?
        get() = when (val s = state) {
            HandoffState.Local -> null
            is HandoffState.Sending -> s.tv
            is HandoffState.OnTv -> s.tv
            is HandoffState.TakingBack -> s.tv
            is HandoffState.Moving -> s.to
            is HandoffState.Detached -> s.tv
        }

    /** Send what the Thor is playing (described by [ticket]) to [tv]. */
    fun send(tv: String, ticket: ResumeTicket, localPlaying: Boolean, nowMs: Long): List<HandoffAction> {
        return when (val s = state) {
            HandoffState.Local -> {
                val id = newRequest()
                state = HandoffState.Sending(tv, ticket, id, nowMs, localPlaying)
                listOf(HandoffAction.PauseLocal, HandoffAction.SendPlay(tv, ticket, id))
            }
            is HandoffState.OnTv -> if (s.tv == tv) emptyList() else moveTo(tv, nowMs)
            is HandoffState.Detached -> {
                val id = newRequest()
                state = HandoffState.Sending(tv, ticket, id, nowMs, false)
                listOf(HandoffAction.SendPlay(tv, ticket, id))
            }
            else -> emptyList() // one handoff at a time
        }
    }

    /** Move the movie from the TV that has it to [to] (Shield to Sony). */
    fun moveTo(to: String, nowMs: Long): List<HandoffAction> {
        val s = state as? HandoffState.OnTv ?: return emptyList()
        if (s.tv == to) return emptyList()
        val id = newRequest()
        state = HandoffState.Moving(s.tv, s.session, to, s.ticket, id, nowMs)
        return listOf(HandoffAction.SendPause(s.tv, s.session), HandoffAction.SendPlay(to, s.ticket.copy(playing = true), id))
    }

    /** The TV says it is playing [session], in answer to [requestId] (null for a status update). */
    fun onTvPlaying(tv: String, requestId: String?, session: String?, ticket: ResumeTicket?): List<HandoffAction> {
        if (requestId != null && requestId in abandoned) {
            abandoned.remove(requestId)
            // A send we gave up on started after all. Only one device may play: stop it there.
            return if (state is HandoffState.OnTv && (state as HandoffState.OnTv).tv == tv) emptyList()
            else listOf(HandoffAction.SendStop(tv, session))
        }
        return when (val s = state) {
            is HandoffState.Sending -> if (s.tv == tv && (requestId == null || requestId == s.requestId)) {
                state = HandoffState.OnTv(tv, session, ticket ?: s.ticket)
                listOf(HandoffAction.ReleaseLocal)
            } else emptyList()
            is HandoffState.Moving -> if (s.to == tv && (requestId == null || requestId == s.requestId)) {
                state = HandoffState.OnTv(tv, session, ticket ?: s.ticket)
                listOf(HandoffAction.SendStop(s.from, s.fromSession), HandoffAction.Notify("Now playing on ${tvNames(tv)}"))
            } else emptyList()
            is HandoffState.OnTv -> {
                if (s.tv == tv) state = s.copy(session = session ?: s.session, ticket = ticket ?: s.ticket, linkUp = true)
                emptyList()
            }
            is HandoffState.Detached -> {
                if (s.tv == tv) {
                    state = HandoffState.OnTv(tv, session, ticket ?: s.ticket)
                    listOf(HandoffAction.Notify("Back in touch with ${tvNames(tv)}"))
                } else emptyList()
            }
            is HandoffState.TakingBack -> {
                if (s.tv == tv && ticket != null) state = s.copy(ticket = ticket.copy(playing = true))
                emptyList()
            }
            HandoffState.Local -> emptyList()
        }
    }

    /** Fresh position and tracks from the TV that has the movie (status updates). */
    fun onTvTicket(tv: String, ticket: ResumeTicket) {
        val s = state
        if (s is HandoffState.OnTv && s.tv == tv) state = s.copy(ticket = ticket)
        if (s is HandoffState.Detached && s.tv == tv) state = s.copy(ticket = ticket)
    }

    fun onTvFailed(tv: String, requestId: String?, reason: String?): List<HandoffAction> {
        val why = reason?.let { ": $it" }.orEmpty()
        return when (val s = state) {
            is HandoffState.Sending -> if (s.tv == tv && (requestId == null || requestId == s.requestId)) {
                state = HandoffState.Local
                listOfNotNull(
                    HandoffAction.PlayLocal.takeIf { s.localWasPlaying },
                    HandoffAction.Notify("${tvNames(tv)} couldn't play it$why. Carrying on here."),
                )
            } else emptyList()
            is HandoffState.Moving -> if (s.to == tv && (requestId == null || requestId == s.requestId)) {
                state = HandoffState.OnTv(s.from, s.fromSession, s.ticket)
                listOf(HandoffAction.SendResume(s.from, s.fromSession), HandoffAction.Notify("${tvNames(tv)} couldn't play it$why. Still on ${tvNames(s.from)}."))
            } else emptyList()
            else -> emptyList()
        }
    }

    /** Take the movie back to the Thor. [fresh] is the latest ticket from the TV, if newer than the one held. */
    fun takeBack(nowMs: Long, fresh: ResumeTicket? = null): List<HandoffAction> {
        return when (val s = state) {
            is HandoffState.OnTv -> {
                val ticket = fresh ?: s.ticket
                state = HandoffState.TakingBack(s.tv, s.session, ticket, nowMs)
                listOf(HandoffAction.SendPause(s.tv, s.session), HandoffAction.OpenLocal(ticket))
            }
            is HandoffState.Detached -> {
                val ticket = fresh ?: s.ticket
                state = HandoffState.TakingBack(null, null, ticket, nowMs)
                listOf(
                    HandoffAction.OpenLocal(ticket),
                    HandoffAction.Notify("Can't reach ${tvNames(s.tv)}, so it may still be playing there."),
                )
            }
            else -> emptyList()
        }
    }

    /** The Thor's player opened for a take-back and is playing. */
    fun onLocalReady(): List<HandoffAction> {
        val s = state as? HandoffState.TakingBack ?: return emptyList()
        state = HandoffState.Local
        return listOfNotNull(s.tv?.let { HandoffAction.SendStop(it, s.session) })
    }

    fun onLocalFailed(reason: String?): List<HandoffAction> {
        val s = state as? HandoffState.TakingBack ?: return emptyList()
        val why = reason?.let { ": $it" }.orEmpty()
        val tv = s.tv
        return if (tv != null) {
            state = HandoffState.OnTv(tv, s.session, s.ticket)
            listOf(HandoffAction.AbandonLocal, HandoffAction.SendResume(tv, s.session), HandoffAction.Notify("Couldn't play it here$why. Still on ${tvNames(tv)}."))
        } else {
            state = HandoffState.Local
            listOf(HandoffAction.AbandonLocal, HandoffAction.Notify("Couldn't play it here$why."))
        }
    }

    /** Stop on the TV without bringing it back here ("Just stop"). */
    fun stop(): List<HandoffAction> {
        return when (val s = state) {
            is HandoffState.OnTv -> { state = HandoffState.Local; listOf(HandoffAction.SendStop(s.tv, s.session)) }
            is HandoffState.Detached -> { state = HandoffState.Local; emptyList() }
            else -> emptyList()
        }
    }

    /** The TV's player closed by itself (someone pressed Back on the TV, or the queue ran out). */
    fun onTvClosed(tv: String): List<HandoffAction> {
        val s = state
        if (s is HandoffState.OnTv && s.tv == tv) {
            state = HandoffState.Local
            return listOf(HandoffAction.Notify("Stopped on ${tvNames(tv)}"))
        }
        if (s is HandoffState.Detached && s.tv == tv) state = HandoffState.Local
        return emptyList()
    }

    /** The link dropped. The TV keeps playing; nothing is claimed while the Thor tries to get back. */
    fun onLinkLost(tv: String): List<HandoffAction> {
        return when (val s = state) {
            is HandoffState.OnTv -> { if (s.tv == tv) state = s.copy(linkUp = false); emptyList() }
            is HandoffState.Sending -> if (s.tv == tv) {
                // We can't tell if the TV started. Carry on here, and stop it there if it turns out it did.
                abandoned += s.requestId
                state = HandoffState.Local
                listOfNotNull(HandoffAction.PlayLocal.takeIf { s.localWasPlaying }, HandoffAction.Notify("Lost ${tvNames(tv)} while sending. Carrying on here."))
            } else emptyList()
            is HandoffState.Moving -> if (s.to == tv) {
                abandoned += s.requestId
                state = HandoffState.OnTv(s.from, s.fromSession, s.ticket)
                listOf(HandoffAction.SendResume(s.from, s.fromSession))
            } else if (s.from == tv) {
                emptyList() // the new TV can still confirm; the old one is stopped once we're back in touch
            } else emptyList()
            else -> emptyList()
        }
    }

    /** The Thor gave up getting back to [tv]. It doesn't claim the movie: the TV is probably still playing. */
    fun onRejoinExpired(tv: String): List<HandoffAction> {
        val s = state as? HandoffState.OnTv ?: return emptyList()
        if (s.tv != tv) return emptyList()
        state = HandoffState.Detached(tv, s.ticket)
        return listOf(HandoffAction.Notify("Lost touch with ${tvNames(tv)}. It's probably still playing there; take it back to watch here."))
    }

    /** Back in touch with [tv]: [playingSession] is what it's playing now, or null when its player is closed. */
    fun onLinkRestored(tv: String, playingSession: String?, ticket: ResumeTicket?): List<HandoffAction> {
        return when (val s = state) {
            is HandoffState.OnTv -> if (s.tv == tv) {
                if (playingSession == null) { state = HandoffState.Local; listOf(HandoffAction.Notify("${tvNames(tv)} isn't playing any more.")) }
                else { state = s.copy(session = playingSession, ticket = ticket ?: s.ticket, linkUp = true); emptyList() }
            } else emptyList()
            is HandoffState.Detached -> if (s.tv == tv) {
                if (playingSession == null) { state = HandoffState.Local; emptyList() }
                else { state = HandoffState.OnTv(tv, playingSession, ticket ?: s.ticket); listOf(HandoffAction.Notify("Back in touch with ${tvNames(tv)}")) }
            } else emptyList()
            HandoffState.Local -> {
                // The Thor app restarted while the TV played: follow it, without starting anything here.
                if (playingSession != null && ticket != null) { state = HandoffState.OnTv(tv, playingSession, ticket); emptyList() } else emptyList()
            }
            else -> emptyList()
        }
    }

    /** Time passing: gives up on handoffs that never got an answer. */
    fun tick(nowMs: Long): List<HandoffAction> {
        return when (val s = state) {
            is HandoffState.Sending -> if (nowMs - s.sinceMs >= sendTimeoutMs) {
                abandoned += s.requestId
                state = HandoffState.Local
                listOfNotNull(
                    HandoffAction.PlayLocal.takeIf { s.localWasPlaying },
                    HandoffAction.Notify("${tvNames(s.tv)} didn't start in time. Carrying on here."),
                )
            } else emptyList()
            is HandoffState.Moving -> if (nowMs - s.sinceMs >= sendTimeoutMs) {
                abandoned += s.requestId
                state = HandoffState.OnTv(s.from, s.fromSession, s.ticket)
                listOf(HandoffAction.SendResume(s.from, s.fromSession), HandoffAction.Notify("${tvNames(s.to)} didn't start in time. Still on ${tvNames(s.from)}."))
            } else emptyList()
            is HandoffState.TakingBack -> if (nowMs - s.sinceMs >= takeBackTimeoutMs) onLocalFailed("it took too long") else emptyList()
            else -> emptyList()
        }
    }
}

// ------------------------------------------------------------------------------------------------ pairing (TV side)

data class TrustedDevice(val id: String, val name: String, val token: String, val addedAtMs: Long)

/**
 * Devices allowed to control this TV. A new device is let in only after someone approves it on the TV;
 * it then gets a token and is let in without asking next time. Removing it revokes the token.
 */
class PairingBook(initial: List<TrustedDevice> = emptyList()) {
    private val devices = LinkedHashMap<String, TrustedDevice>().apply { initial.forEach { put(it.id, it) } }

    val all: List<TrustedDevice> get() = devices.values.toList()

    fun isTrusted(id: String?, token: String?): Boolean {
        if (id.isNullOrBlank() || token.isNullOrBlank()) return false
        val device = devices[id] ?: return false
        return constantTimeEquals(device.token, token)
    }

    /** Approves [id] and returns its token. [token] must come from a secure random source. */
    fun approve(id: String, name: String, token: String, nowMs: Long): TrustedDevice {
        val device = TrustedDevice(id, name.take(60), token, nowMs)
        devices[id] = device
        return device
    }

    fun revoke(id: String): Boolean = devices.remove(id) != null

    fun toJson(): JsonArray = buildJsonArray {
        devices.values.forEach { d ->
            add(buildJsonObject { put("id", d.id); put("name", d.name); put("token", d.token); put("at", d.addedAtMs) })
        }
    }

    companion object {
        fun fromJson(json: JsonArray?): PairingBook = PairingBook(
            json?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                TrustedDevice(o.str("id") ?: return@mapNotNull null, o.str("name") ?: "Device", o.str("token") ?: return@mapNotNull null, o.long("at") ?: 0L)
            }.orEmpty(),
        )

        /** The short code both screens show while a new device waits, so you know it's yours. */
        fun matchCode(deviceId: String, nonce: String): String {
            var h = 0x811c9dc5.toInt()
            (deviceId + "|" + nonce).forEach { c -> h = (h xor c.code) * 0x01000193 }
            return ((h.toLong() and 0xffffffffL) % 10_000L).toString().padStart(4, '0')
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
            return diff == 0
        }
    }
}
