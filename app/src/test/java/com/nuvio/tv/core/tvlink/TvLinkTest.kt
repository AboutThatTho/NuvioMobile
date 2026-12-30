package com.nuvio.tv.core.tvlink

import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.music.StoredSong
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A phone and a TV talking over a real encrypted connection, on this computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TvLinkTest {
    private class Tv(private val says: Refusal? = null, private val cannot: Refusal? = null) : TvLinkOwner {
        override val name = "Living Room TV"
        override val state = MutableStateFlow(TvState())
        override var awake = true
        val letIn = CopyOnWriteArrayList<String>()
        val codes = CopyOnWriteArrayList<String>()
        val heard = CopyOnWriteArrayList<PhoneSays>()
        val gone = CopyOnWriteArrayList<String>()
        override fun knows(phone: String) = phone in letIn
        override suspend fun cannotAsk(phone: String) = cannot
        override suspend fun ask(phone: String, name: String, code: String): Refusal? { codes += "$name $code"; if (says == null) letIn += phone; return says }
        override fun connected(phone: String) = Unit
        override fun act(phone: String, message: PhoneSays) { heard += message }
        override fun left(phone: String) { gone += phone }
    }

    private val open = mutableListOf<TvLinkServer>()
    @After fun close() = open.forEach { it.close() }

    private fun serve(tv: Tv) = TvLinkServer(TV, tv, 0).also { open += it }

    private fun connect(server: TvLinkServer, expected: (String) -> Boolean = { true }, onAsk: (String) -> Unit = {}) =
        TvLinkClient.connect(PHONE, InetSocketAddress(InetAddress.getLoopbackAddress(), server.port), "John's Phone", expected, onAsk)

    private fun until(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(50) }
        assertTrue("Waited five seconds", what())
    }

    @Test fun `a new phone is asked about once, both show the same code, and then it is the remote`() {
        val tv = Tv()
        val server = serve(tv)
        var code: String? = null
        val link = (connect(server) { code = it } as TvLinkAnswer.Connected).link
        assertEquals(listOf("John's Phone $code"), tv.codes)
        assertEquals("Living Room TV", link.tvName)
        assertEquals(TV.fingerprint, link.tv)

        val seen = CopyOnWriteArrayList<TvState>()
        thread { link.listen { seen += it } }
        val film = TvState("Heat", kind = TvState.Kind.VIDEO, playing = true, positionMs = 5, durationMs = 100, canSkip = true)
        tv.state.value = film
        until { seen.lastOrNull() == film }
        val asked = PlayOnTvRequest(PlayOnTvRequest.Kind.TITLE, "tt0113277", "Heat", "movie", season = 1)
        link.send(PhoneSays.Key(TvKey.UP, KeyPhase.DOWN)); link.send(PhoneSays.Ping); link.send(PhoneSays.Play(asked)); link.send(PhoneSays.Pause(true))
        until { tv.heard.size == 3 }
        assertEquals(listOf(PhoneSays.Key(TvKey.UP, KeyPhase.DOWN), PhoneSays.Play(asked), PhoneSays.Pause(true)), tv.heard)
        link.close()
        until { tv.gone == listOf(PHONE.fingerprint) }

        assertTrue(connect(server) { error("Asked again") } is TvLinkAnswer.Connected)
        assertEquals(1, tv.codes.size)
    }

    @Test fun `a phone that drops off while the TV tells it something does not close Nuvio`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        val crashes = CopyOnWriteArrayList<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> crashes += error }
        try {
            val tv = Tv()
            val server = serve(tv)
            repeat(15) { round ->
                var line: java.io.Closeable? = null
                val answer = TvLinkClient.connect(PHONE, InetSocketAddress(InetAddress.getLoopbackAddress(), server.port), "John's Phone", { true }, {}, { line = it })
                assertTrue(answer is TvLinkAnswer.Connected)
                val telling = thread { repeat(400) { tv.state.value = TvState("Heat", positionMs = round * 1_000L + it); Thread.sleep(0, 200_000) } }
                Thread.sleep(10)
                // Gone at once, as when its Wi-Fi drops or it is closed: no goodbye.
                (line as java.net.Socket).apply { setSoLinger(true, 0); close() }
                telling.join()
                until { tv.gone.size == round + 1 }
            }
            Thread.sleep(200)
            assertEquals(emptyList<Throwable>(), crashes.toList())
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
    }

    @Test fun `a long list of songs goes over whole, from a phone that was let in only`() {
        val tv = Tv()
        val link = (connect(serve(tv)) as TvLinkAnswer.Connected).link
        val songs = List(500) { StoredSong("song$it", "A Rather Long Song Name $it", "An Artist", "https://lh3.googleusercontent.com/" + "x".repeat(300)) }
        val asked = PhoneSays.Play(PlayOnTvRequest(PlayOnTvRequest.Kind.SONGS, songs = songs, startAt = 50))
        link.send(asked)
        until { tv.heard == listOf(asked) }
        link.close()
        val wire = java.io.ByteArrayOutputStream().also { TvLinkWire.send(DataOutputStream(it), asked) }.toByteArray()
        assertTrue(runCatching { TvLinkWire.fromPhone(DataInputStream(wire.inputStream())) }.isFailure)
    }

    @Test fun `a TV with a very long queue keeps its phone`() {
        val tv = Tv()
        val link = (connect(serve(tv)) as TvLinkAnswer.Connected).link
        val seen = CopyOnWriteArrayList<TvState>()
        thread { link.listen { seen += it } }
        val now = TvState("Rain", song = "s1", songs = List(300) { WaitingSong("s$it", "A Rather Long Song Name $it", "Artist", "https://lh3.googleusercontent.com/" + "x".repeat(300)) }, liked = true, playlists = listOf(OnTvPlaylist("p1", "Sunday", has = true)), songFacts = StoredSong("s1", "Rain", "Artist", artistId = "UC1"))
        tv.state.value = now
        until { seen.lastOrNull() == now }
        val asked = listOf(PhoneSays.Like("s1", false), PhoneSays.InPlaylist("s1", "p1", true))
        asked.forEach { link.send(it) }
        until { tv.heard == asked }
        link.close()
    }

    @Test fun `what the page about a video or a song needs goes both ways`() {
        val tv = Tv()
        val link = (connect(serve(tv)) as TvLinkAnswer.Connected).link
        val seen = CopyOnWriteArrayList<TvState>()
        thread { link.listen { seen += it } }
        val video = WaitingVideo("v2", "Next Up", "A Channel", "3 days ago", "12:01", "UC1")
        val now = TvState("Rain", kind = TvState.Kind.VIDEO, durationMs = 100, canSeek = true, nuTube = "v1", videos = listOf(video), song = "s1", songs = listOf(WaitingSong("s2", "Song", "Artist")), given = GivenVideo(7, link.phone, PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, "v1", movedAtMs = 50)), film = OnTvFilm(cast = listOf(OnTvPerson("Alex Roe", id = 7)), audio = listOf(OnTvChoice("1", "Dub", on = true))), game = OnTvGame("[]", 30), typing = OnTvField(3, "ra", suggestions = listOf("rain")), party = OnTvParty(running = true, url = "http://tv/party", requests = listOf(PartyRequest("r1", "Song", "Artist", "Sam"))), watchParty = OnTvWatchParty(running = true, code = "K7P4XD", problem = PartyError.Full, people = listOf(OnTvPartyPerson("m1", "Mia")), messages = listOf(OnTvPartyMessage("id:1", "Mia", "hi 😭", at = 9))))
        tv.state.value = now
        until { seen.lastOrNull() == now }
        val asked = listOf(
            PhoneSays.Seek(50), PhoneSays.Video(video, QueuePlace.NEXT), PhoneSays.QueueSong(StoredSong("s3", "Third", "Artist", null), next = false), PhoneSays.PickSong("s2", 0, remove = true), PhoneSays.Took(7), PhoneSays.Choose(audio = true, "1"), PhoneSays.Type("ra", 3), PhoneSays.Type("rain", 3, done = true), PhoneSays.Page("youtube"), PhoneSays.Party(PartyChange.ACCEPT, "r1"), PhoneSays.WatchParty(WatchPartyChange.JOIN, "K7P4XD"), PhoneSays.Say("hello"), PhoneSays.React("😂")
        )
        asked.forEach { link.send(it) }
        until { tv.heard == asked }
        link.close()
    }

    @Test fun `a phone can see whether a TV is here and awake without anyone being asked`() {
        val tv = Tv()
        val server = serve(tv)
        val address = InetSocketAddress(InetAddress.getLoopbackAddress(), server.port)
        assertEquals(true, TvLinkClient.look(PHONE, address) { it == TV.fingerprint })
        tv.awake = false
        assertEquals(false, TvLinkClient.look(PHONE, address) { it == TV.fingerprint })
        assertNull("Another TV in its place", TvLinkClient.look(PHONE, address) { it == PHONE.fingerprint })
        assertTrue(tv.codes.isEmpty() && tv.heard.isEmpty() && tv.gone.isEmpty())
        server.close()
        assertNull(TvLinkClient.look(PHONE, address) { true })
    }

    @Test fun `an older TV, which hangs up when looked at, counts as awake`() {
        val old = TV.ssl().serverSocketFactory.createServerSocket(0) as javax.net.ssl.SSLServerSocket
        old.needClientAuth = true
        thread { runCatching { old.accept().use { TvLinkWire.fromPhone(DataInputStream(it.inputStream)) } } }
        assertEquals(true, old.use { TvLinkClient.look(PHONE, InetSocketAddress(InetAddress.getLoopbackAddress(), it.localPort)) { true } })
    }

    @Test fun `two phones are on one TV, and then one of them on another`() {
        val (first, second) = listOf(Tv(), Tv())
        val (one, two) = listOf(serve(first), serve(second))
        val left = (connect(one) as TvLinkAnswer.Connected).link
        val other = (TvLinkClient.connect(TABLET, InetSocketAddress(InetAddress.getLoopbackAddress(), one.port), "Tablet", { true }, {}) as TvLinkAnswer.Connected).link
        left.close()
        until { first.gone == listOf(PHONE.fingerprint) }
        val now = (connect(two) as TvLinkAnswer.Connected).link
        now.send(PhoneSays.Pause(true)); other.send(PhoneSays.Pause(false))
        until { second.heard.toList() == listOf(PhoneSays.Pause(true)) && first.heard.toList() == listOf(PhoneSays.Pause(false)) }
        now.close(); other.close()
    }

    @Test fun `a phone turned down is told so and reaches nothing`() {
        val tv = Tv(says = Refusal.DENIED)
        assertEquals(Refusal.DENIED, (connect(serve(tv)) as TvLinkAnswer.Refused).why)
        assertTrue(tv.heard.isEmpty())
    }

    @Test fun `a question that is closed refuses nobody, and the next try asks again`() {
        val tv = Tv(says = Refusal.NOT_NOW)
        val server = serve(tv)
        repeat(3) { assertEquals(Refusal.NOT_NOW, (connect(server) as TvLinkAnswer.Refused).why) }
        assertEquals(3, tv.codes.size)
    }

    @Test fun `with another app in front nobody is asked`() {
        val tv = Tv(cannot = Refusal.NOT_OPEN)
        assertEquals(Refusal.NOT_OPEN, (connect(serve(tv)) as TvLinkAnswer.Refused).why)
        assertTrue(tv.codes.isEmpty())
    }

    @Test fun `another device in the place of the TV picked is left alone`() {
        val tv = Tv()
        assertEquals(TvLinkAnswer.NoAnswer, connect(serve(tv), expected = { it == PHONE.fingerprint }))
        assertTrue(tv.codes.isEmpty())
    }

    @Test fun `the number a phone shows must be the one it promised`() {
        val tv = Tv()
        val socket = PHONE.ssl().socketFactory.createSocket(InetAddress.getLoopbackAddress(), serve(tv).port)
        val out = DataOutputStream(socket.outputStream)
        val input = DataInputStream(socket.inputStream)
        TvLinkWire.send(out, PhoneSays.Hello("Sly", TvLinkCode.commit("one")))
        assertTrue(TvLinkWire.fromTv(input) is TvSays.Ask)
        TvLinkWire.send(out, PhoneSays.Reveal("two"))
        assertTrue(runCatching { TvLinkWire.fromTv(input) }.isFailure) // The TV hangs up
        assertTrue(tv.codes.isEmpty())
    }

    @Test fun `a message from a newer version is passed over`() {
        val bytes = """{"type":"dance"}""".toByteArray()
        val wire = java.io.ByteArrayOutputStream().also { DataOutputStream(it).run { writeInt(bytes.size); write(bytes) } }
        assertNull(TvLinkWire.fromPhone(DataInputStream(wire.toByteArray().inputStream())))
    }

    @Test fun `only addresses of the home network get through`() {
        fun home(address: String) = TvLinkServer.isHome(InetAddress.getByName(address))
        assertTrue(home("192.168.1.20")); assertTrue(home("10.0.0.4")); assertTrue(home("fe80::1")); assertTrue(home("fd00::1"))
        assertFalse(home("8.8.8.8")); assertFalse(home("2001:4860:4860::8888"))
    }

    @Test fun `a phone not used for three months is forgotten`() {
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("known", 0)
        var day = 0L
        fun known() = KnownDevices(prefs) { day * DAY_MS }
        known().remember("a", "Old Phone")
        day = 80
        known().used("a")
        day = 160
        assertEquals("Old Phone", known().name("a"))
        day = 260
        assertNull(known().name("a"))
    }

    private companion object {
        val TV by lazy { identity("tv") }
        val PHONE by lazy { identity("phone") }
        val TABLET by lazy { identity("tablet") }

        /** Android's key store isn't there in a test: Java's own tool makes the key. */
        fun identity(name: String): TvLinkIdentity {
            val file = File.createTempFile("tvlink", ".p12").apply { delete(); deleteOnExit() }
            val made = ProcessBuilder(
                File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", name, "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=$name", "-storetype", "PKCS12", "-keystore", file.path, "-storepass", "secret"
            ).redirectErrorStream(true).start()
            val said = made.inputStream.bufferedReader().readText()
            assertEquals(said, 0, made.waitFor())
            val store = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, "secret".toCharArray()) } }
            return TvLinkIdentity(store.getCertificate(name) as X509Certificate, store.getKey(name, "secret".toCharArray()) as PrivateKey)
        }
    }
}
