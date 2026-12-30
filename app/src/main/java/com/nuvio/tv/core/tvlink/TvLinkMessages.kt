package com.nuvio.tv.core.tvlink

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.music.StoredSong
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What a phone and a TV say to each other, so the phone can play on the TV and be its remote. The idea and parts of the
 * connection (this file, TvLinkKeys, TvLinkServer, TvKeyPresses) are adapted from Connect in Nuvio ReSeq
 * (github.com/abbaskip/Nuvio-ReSeq, GPL-3.0). A message neither side knows is passed over, so versions can differ.
 */

/** From the phone. */
@Serializable
internal sealed interface PhoneSays {
    /** The first message. [commit]: a hash of the phone's secret number, which it shows after the TV's ([TvLinkCode]). */
    @Serializable @SerialName("hello") data class Hello(val name: String, val commit: String) : PhoneSays
    /** Instead of [Hello]: only asks whether this TV is here and awake ([TvSays.Here]). */
    @Serializable @SerialName("look") data object Look : PhoneSays
    @Serializable @SerialName("reveal") data class Reveal(val number: String) : PhoneSays
    @Serializable @SerialName("key") data class Key(val key: TvKey, val phase: KeyPhase) : PhoneSays
    @Serializable @SerialName("play") data class Play(val what: PlayOnTvRequest) : PhoneSays
    @Serializable @SerialName("pause") data class Pause(val paused: Boolean) : PhoneSays
    /** Back or forward, by the TV's own step; in music the song before or after. */
    @Serializable @SerialName("skip") data class Skip(val forward: Boolean) : PhoneSays
    /** Adds a film, show or episode to the TV's queue, or takes it off. */
    @Serializable @SerialName("queue") data class Queue(val title: QueuedTitle, val add: Boolean) : PhoneSays
    /** Goes to this place in what plays ([TvState.canSeek]). */
    @Serializable @SerialName("seek") data class Seek(val positionMs: Long) : PhoneSays
    /** A nuTube video for the TV's queue of them, or out of it. */
    @Serializable @SerialName("video") data class Video(val video: WaitingVideo, val place: QueuePlace) : PhoneSays
    /** A song for the queue in Music. */
    @Serializable @SerialName("song") data class QueueSong(val song: StoredSong, val next: Boolean) : PhoneSays
    /** One of [TvState.songs], at [at] in them: plays it now, or takes it off. */
    @Serializable @SerialName("waiting_song") data class PickSong(val id: String, val at: Int, val remove: Boolean) : PhoneSays
    /** The song [id] that is on or in the queue goes into Liked Songs, or out. */
    @Serializable @SerialName("like") data class Like(val id: String, val on: Boolean) : PhoneSays
    /** The same for one of [TvState.playlists]; no [playlist]: a new one. */
    @Serializable @SerialName("playlist") data class InPlaylist(val id: String, val playlist: String, val on: Boolean) : PhoneSays
    /** The video of [TvState.given] opens on the phone, so the TV closes it. */
    @Serializable @SerialName("took") data class Took(val number: Long) : PhoneSays
    /** One of [OnTvFilm.audio] or [OnTvFilm.subtitles], by its id. */
    @Serializable @SerialName("choose") data class Choose(val audio: Boolean, val id: String) : PhoneSays
    /** All of what is typed so far in [TvState.typing] of this [number]. [done]: the keyboard's own search or done key. */
    @Serializable @SerialName("type") data class Type(val words: String, val number: Long = 0L, val done: Boolean = false) : PhoneSays
    /** Opens this page of the menu on the TV, unless something fills its screen. */
    @Serializable @SerialName("page") data class Page(val route: String) : PhoneSays
    /** Something about the party in Music. [id]: the song asked for, of [OnTvParty.requests]. */
    @Serializable @SerialName("party") data class Party(val change: PartyChange, val id: String = "") : PhoneSays
    /** Something about the watch party ([TvState.watchParty]). [code]: the party to join. */
    @Serializable @SerialName("watch_party") data class WatchParty(val change: WatchPartyChange, val code: String = "") : PhoneSays
    /** [words] for the watch party's chat, or [again]: the key of a message that didn't go through. */
    @Serializable @SerialName("say") data class Say(val words: String, val again: Boolean = false) : PhoneSays
    /** An emoji that floats up on every screen of the watch party. */
    @Serializable @SerialName("react") data class React(val emoji: String) : PhoneSays
    /** How the TV shows the watch party's messages from now on. */
    @Serializable @SerialName("party_look") data class ShowParty(val look: PartyLook) : PhoneSays
    @Serializable @SerialName("ping") data object Ping : PhoneSays
}

/** From the TV. */
@Serializable
internal sealed interface TvSays {
    /** The person at the TV is being asked; both show the same code. */
    @Serializable @SerialName("ask") data class Ask(val number: String) : TvSays
    @Serializable @SerialName("here") data class Here(val awake: Boolean) : TvSays
    @Serializable @SerialName("welcome") data class Welcome(val name: String) : TvSays
    @Serializable @SerialName("refused") data class Refused(val why: Refusal) : TvSays
    @Serializable @SerialName("state") data class State(val state: TvState) : TvSays
}

/** [DENIED]: the person chose Don't Allow. [NOT_NOW]: they closed the question or didn't answer it. [NOT_OPEN]: another app is in front, so nobody could be asked. [BUSY]: another phone is being asked about. */
@Serializable
internal enum class Refusal { DENIED, NOT_NOW, NOT_OPEN, BUSY }

@Serializable
internal enum class TvKey { UP, DOWN, LEFT, RIGHT, SELECT, BACK, HOME }

/** A press is sent as it happens, so holding a button on the phone holds it on the TV. */
@Serializable
internal enum class KeyPhase { DOWN, REPEAT, UP, CANCEL }

@Serializable
internal enum class PartyChange { START, END, LOCK, UNLOCK, ASK_FIRST, ASK_NOT, ACCEPT, DECLINE }

/** [WATCH]: opens what the party watches. */
@Serializable
internal enum class WatchPartyChange { START, JOIN, WATCH, LEAVE, END, ONLY_HOST, EVERYONE }

@Serializable
internal enum class QueuePlace { NEXT, LAST, OUT }

/** A nuTube video that plays after this one. [queued]: from the queue, not the playlist that is on. */
@Serializable
@Immutable
internal data class WaitingVideo(
    val id: String, val title: String, val channel: String? = null, val facts: String? = null, val length: String? = null, val channelId: String? = null, val queued: Boolean = true,
)

/** A song that plays after this one. [by]: the guest of the party who added it. */
@Serializable
@Immutable
internal data class WaitingSong(val id: String, val title: String, val artist: String, val picture: String? = null, val by: String? = null)

/** A playlist of Music on the TV. [has]: the song that is on is in it. */
@Serializable
@Immutable
internal data class OnTvPlaylist(val id: String, val name: String, val has: Boolean = false)

/** What the phone asks the TV to play. The TV finds its own source for it. */
@Serializable
internal data class PlayOnTvRequest(
    val kind: Kind,
    /** A title's id, a channel's key, a nuTube video's id or the key of a title in the TV's queue. */
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val videoId: String = "",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val episodeName: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val year: String? = null,
    val genres: String? = null,
    val runtime: Int? = null,
    val language: String? = null,
    val fromStart: Boolean = false,
    /** The person asked to choose the source: the TV shows its list. */
    val chooseSource: Boolean = false,
    /** The songs of a [Kind.SONGS], played in turn from [startAt]. */
    val songs: List<StoredSong> = emptyList(),
    val startAt: Int = 0,
    /** The video was playing on the other screen, up to here; -1 for one that starts anew. */
    val movedAtMs: Long = -1L,
) {
    /** [PAGE]: the menu's page [id]. [PARTY]: what the watch party this TV is in watches. */
    @Serializable enum class Kind { TITLE, CHANNEL, NUTUBE, SONGS, QUEUED, PAGE, PARTY }
}

/** A video the TV hands to the phone with the key [to]. [number]: a new one each time. */
@Serializable
internal data class GivenVideo(val number: Long, val to: String, val what: PlayOnTvRequest)

/** What the phone shows about the film or episode that is on: who is in it, its chapters, and the sound and subtitles to choose from. */
@Serializable
@Immutable
internal data class OnTvFilm(
    val cast: List<OnTvPerson> = emptyList(), val chapters: List<OnTvChapter> = emptyList(), val audio: List<OnTvChoice> = emptyList(), val subtitles: List<OnTvChoice> = emptyList(),
)

/** [id]: TMDB's, for the page about them. */
@Serializable
@Immutable
internal data class OnTvPerson(val name: String, val character: String? = null, val photo: String? = null, val id: Int? = null)

@Serializable
@Immutable
internal data class OnTvChapter(val title: String, val startMs: Long)

/** [on]: the one in use. [group]: the heading it is under. */
@Serializable
@Immutable
internal data class OnTvChoice(val id: String, val name: String, val about: String = "", val on: Boolean = false, val group: String = "")

/** The game on the channel: [event] as Sports saves it, with the TV's own Score Delay, so the phone never knows a score first. */
@Serializable
@Immutable
internal data class OnTvGame(val event: String, val delayMs: Long = 0L)

/** The text box open on the TV, which the phone types in. [number]: a new one each time. [suggestions]: null for a box that isn't a search. */
@Serializable
@Immutable
internal data class OnTvField(val number: Long, val words: String = "", val kind: Kind = Kind.TEXT, val suggestions: List<String>? = null) {
    @Serializable enum class Kind { TEXT, NUMBER, PIN, PASSWORD }
}

/** The party in the TV's Music: guests on the Wi-Fi open [url] and add songs to the queue. [asksFirst]: they wait in [requests] for a yes. */
@Serializable
@Immutable
internal data class OnTvParty(
    val running: Boolean = false, val url: String? = null, val locked: Boolean = false, val asksFirst: Boolean = false, val requests: List<PartyRequest> = emptyList(), val error: String? = null,
)

@Serializable
@Immutable
internal data class PartyRequest(val id: String, val title: String, val artist: String, val guest: String = "", val picture: String? = null)

/**
 * The watch party of the TV. [canStart]: what plays can be watched together. [blocked]: why there are no parties here. [problem]: why the last
 * start or join didn't work. [watching]: the TV has the party's title open. [waiting]: messages kept back so as not to spoil what is still to come.
 */
@Serializable
@Immutable
internal data class OnTvWatchParty(
    val canStart: Boolean = false, val busy: Boolean = false, val blocked: PartyError? = null, val problem: PartyError? = null, val running: Boolean = false, val code: String = "", val link: String = "",
    val title: String = "", val watching: Boolean = false, val connected: Boolean = false, val host: Boolean = false, val hostOnly: Boolean = false, val mostPeople: Int = 0,
    val people: List<OnTvPartyPerson> = emptyList(), val messages: List<OnTvPartyMessage> = emptyList(), val waiting: Int = 0,
    val look: PartyLook = PartyLook(),
)

/** [status]: a name of PartyMemberStatus; null for someone offline. */
@Serializable
@Immutable
internal data class OnTvPartyPerson(val id: String, val name: String, val picture: String? = null, val color: String? = null, val status: String? = null, val host: Boolean = false, val you: Boolean = false)

/** [from]: the person's id; a [guest] writes from the web page of that person's TV. */
@Serializable
@Immutable
internal data class OnTvPartyMessage(
    val key: String, val name: String, val words: String, val at: Long = 0L, val from: String = "", val mine: Boolean = false, val guest: Boolean = false, val sent: Boolean = true, val failed: Boolean = false,
)

/** What the TV is doing, for the phone's bar and remote. */
@Serializable
internal data class TvState(
    val title: String = "",
    /** The show an episode is from, or the artist. */
    val detail: String = "",
    val kind: Kind = Kind.NOTHING,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** There is something to go back and forward in. */
    val canSkip: Boolean = false,
    /** Nuvio is on the TV's screen; over another app the arrows can't reach it. */
    val inFront: Boolean = true,
    /** False in standby. */
    val awake: Boolean = true,
    /** The TV's queue of films and shows, without their pictures. */
    val queue: List<QueuedTitle> = emptyList(),
    /** [PhoneSays.Seek] works on it. */
    val canSeek: Boolean = false,
    /** The nuTube video that is on, also when only its sound is. */
    val nuTube: String = "",
    /** The song that is on in Music. */
    val song: String = "",
    val picture: String? = null,
    /** What plays after a nuTube video, and after a song. */
    val videos: List<WaitingVideo> = emptyList(),
    val songs: List<WaitingSong> = emptyList(),
    /** The [song] with its album and artist, and whether it is in Liked Songs; null from a TV that can't be told to like it. */
    val songFacts: StoredSong? = null,
    val liked: Boolean? = null,
    val playlists: List<OnTvPlaylist> = emptyList(),
    val film: OnTvFilm? = null,
    val game: OnTvGame? = null,
    val given: GivenVideo? = null,
    val typing: OnTvField? = null,
    /** Null from a TV whose party can't be run from a phone. */
    val party: OnTvParty? = null,
    /** Null from a TV whose watch party can't be run from a phone. */
    val watchParty: OnTvWatchParty? = null,
) {
    @Serializable enum class Kind { NOTHING, VIDEO, LIVE, MUSIC }
}

/** The four digits both screens show while the TV asks. Neither side can pick them, so a device in between can't make them match. */
internal object TvLinkCode {
    private val random = SecureRandom()

    fun number(): String = ByteArray(16).also(random::nextBytes).hex()
    fun commit(number: String): String = sha256(number.toByteArray()).hex()

    fun code(phoneKey: String, tvKey: String, phoneNumber: String, tvNumber: String): String {
        val hash = sha256("$phoneKey|$tvKey|$phoneNumber|$tvNumber".toByteArray())
        val value = hash.take(4).fold(0L) { sum, byte -> (sum shl 8) or (byte.toLong() and 0xFF) }
        return (value % 10_000).toString().padStart(4, '0')
    }
}

internal fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

/** Messages on the wire: a length, then JSON. */
internal object TvLinkWire {
    private const val MAX_BYTES = 65_536
    /** Once let in: a list of songs is long. */
    const val MAX_BYTES_KNOWN = 1_048_576
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    fun send(out: DataOutputStream, message: PhoneSays) = write(out, json.encodeToString(PhoneSays.serializer(), message))
    fun send(out: DataOutputStream, message: TvSays) = write(out, json.encodeToString(TvSays.serializer(), message))
    /** The next message, or null for one this version doesn't know. */
    fun fromPhone(input: DataInputStream, maxBytes: Int = MAX_BYTES): PhoneSays? = read(input, maxBytes).let { runCatching { json.decodeFromString(PhoneSays.serializer(), it) }.getOrNull() }
    fun fromTv(input: DataInputStream, maxBytes: Int = MAX_BYTES): TvSays? = read(input, maxBytes).let { runCatching { json.decodeFromString(TvSays.serializer(), it) }.getOrNull() }

    private fun write(out: DataOutputStream, text: String) {
        val bytes = text.toByteArray()
        if (bytes.size > MAX_BYTES_KNOWN) throw IOException("Message too long")
        synchronized(out) {
            out.writeInt(bytes.size)
            out.write(bytes)
            out.flush()
        }
    }

    private fun read(input: DataInputStream, maxBytes: Int = MAX_BYTES): String {
        val size = input.readInt()
        if (size !in 1..maxBytes) throw IOException("Bad message length")
        return String(ByteArray(size).also(input::readFully))
    }
}
