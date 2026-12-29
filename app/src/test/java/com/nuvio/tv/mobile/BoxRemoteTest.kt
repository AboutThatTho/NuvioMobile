package com.nuvio.tv.mobile

import android.view.KeyEvent
import com.nuvio.tv.core.tvlink.KeyPhase
import com.nuvio.tv.core.tvlink.TvKey
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.hex
import java.io.BufferedInputStream
import java.io.Closeable
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The TV's own remote, against a pretend TV on this computer that speaks as Android TV does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BoxRemoteTest {
    /** Android TV's remote service: pairs on one port, takes presses on the other. */
    private class Tv : Closeable {
        private val mine = BoxKey.make()
        private val letIn = CopyOnWriteArrayList<X509Certificate>()
        val pressed = CopyOnWriteArrayList<String>()
        val names = CopyOnWriteArrayList<String>()
        @Volatile var code = ""
        @Volatile var line: SSLSocket? = null
        private val ports = listOf(listen(BoxPairing.PORT, ::pair), listen(BoxRemote.PORT, ::remote))

        private fun listen(port: Int, serve: (SSLSocket) -> Unit): SSLServerSocket {
            val store = java.security.KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("tv", mine.key, CharArray(0), arrayOf(mine.certificate)) }
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }.keyManagers
            val trust = object : X509TrustManager {
                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, type: String?) = Unit
            }
            val socket = SSLContext.getInstance("TLS").apply { init(keys, arrayOf(trust), null) }.serverSocketFactory.createServerSocket() as SSLServerSocket
            socket.needClientAuth = true
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("127.0.0.1", port))
            thread { while (true) { val phone = runCatching { socket.accept() as SSLSocket }.getOrNull() ?: break; thread { runCatching { phone.use(serve) } } } }
            return socket
        }

        private fun pair(phone: SSLSocket) {
            val input = BufferedInputStream(phone.inputStream)
            fun say(field: Int, message: ByteArray = ByteArray(0)) = Proto.write(phone.outputStream, Proto.number(1, 2) + Proto.number(2, 200) + Proto.bytes(field, message))
            Proto.read(input).message(10)!!; names += "asked"
            say(11)
            assertEquals(6, Proto.read(input).message(20)!!.message(1)!!.number(2))
            say(20)
            assertEquals(3, Proto.read(input).message(30)!!.message(1)!!.number(1))
            val certificate = phone.session.peerCertificates.single() as X509Certificate
            val random = byteArrayOf(0x4F, 0xA0.toByte())
            code = (byteArrayOf(BoxPairing.secret(certificate.publicKey, mine.certificate.publicKey, random)[0]) + random).hex()
            say(31)
            Proto.read(input).message(40)!! // Only sent when the code is right
            letIn += certificate
            say(41)
        }

        private fun remote(phone: SSLSocket) {
            phone.startHandshake()
            if (phone.session.peerCertificates.single() !in letIn) return
            line = phone
            val input = BufferedInputStream(phone.inputStream)
            fun say(field: Int, message: ByteArray) = Proto.write(phone.outputStream, Proto.bytes(field, message))
            say(1, Proto.number(1, 622))
            assertEquals(610, Proto.read(input).message(1)!!.number(1))
            say(2, ByteArray(0))
            assertEquals(610, Proto.read(input).message(2)!!.number(1))
            say(8, Proto.number(1, 300))
            assertEquals(300, Proto.read(input).message(9)!!.number(1))
            while (true) Proto.read(input).message(10)?.let { pressed += "${it.number(1)} ${it.number(2)}" }
        }

        fun forget() { letIn.clear(); runCatching { line?.close() } }
        override fun close() { ports.forEach { it.close() }; runCatching { line?.close() } }
    }

    private fun until(what: () -> Boolean) {
        repeat(300) { if (what()) return; Thread.sleep(50) }
        assertTrue("Waited fifteen seconds", what())
    }

    private fun press(key: TvKey, vararg phases: KeyPhase) = phases.map { PhoneBoxLink.press(key, it) }.toSet().single()

    @Test fun `the code is asked for once, and then the buttons work in the app that is open`() = Tv().use { tv ->
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val on = PhoneTvState(tv = NearbyTv("a", "Shield", "127.0.0.1", 1), connected = true, now = TvState(inFront = false))
        fun now() = PhoneBoxLink.control.value
        try {
            PhoneTvLink.pretend(on)
            PhoneBoxLink.follow(RuntimeEnvironment.getApplication(), scope)
            until { now() == BoxControl.OFFERED }
            assertTrue("The TV shows nothing by itself", tv.names.isEmpty())
            assertFalse(press(TvKey.UP, KeyPhase.DOWN))

            PhoneBoxLink.start()
            until { now() == BoxControl.CODE }
            PhoneBoxLink.cancel()
            until { now() == BoxControl.OFFERED }

            PhoneBoxLink.start()
            until { now() == BoxControl.CODE }
            PhoneBoxLink.code("%02x".format(tv.code.take(2).toInt(16) xor 1) + tv.code.drop(2))
            until { now() == BoxControl.WRONG_CODE }
            PhoneBoxLink.code(tv.code.uppercase())
            until { now() == BoxControl.READY }

            assertTrue(press(TvKey.UP, KeyPhase.DOWN, KeyPhase.REPEAT, KeyPhase.UP))
            assertTrue(press(TvKey.SELECT, KeyPhase.DOWN, KeyPhase.UP))
            assertTrue(press(TvKey.BACK, KeyPhase.DOWN, KeyPhase.REPEAT, KeyPhase.REPEAT, KeyPhase.UP))
            assertFalse("Home brings Nuvio back", press(TvKey.HOME, KeyPhase.DOWN, KeyPhase.UP))
            assertFalse("Began in Nuvio", press(TvKey.SELECT, KeyPhase.UP))
            val said = listOf("${KeyEvent.KEYCODE_DPAD_UP} 3", "${KeyEvent.KEYCODE_DPAD_UP} 3", "${KeyEvent.KEYCODE_DPAD_CENTER} 3", "${KeyEvent.KEYCODE_BACK} 1", "${KeyEvent.KEYCODE_BACK} 2")
            until { tv.pressed.size == said.size }
            assertEquals(said, tv.pressed)

            // Nuvio in front: its own link is the remote. The other app again: no second code.
            PhoneTvLink.pretend(on.copy(now = TvState()))
            until { now() == BoxControl.NONE }
            until { !press(TvKey.UP, KeyPhase.DOWN) }
            PhoneTvLink.pretend(on)
            until { now() == BoxControl.READY }
            assertEquals(2, tv.names.size)

            // A dropped connection comes back; a TV that forgot the phone offers the code again.
            tv.line?.close()
            until { now() != BoxControl.READY }
            until { now() == BoxControl.READY }
            tv.forget()
            until { now() == BoxControl.OFFERED }
        } finally {
            scope.cancel()
            PhoneTvLink.pretend(PhoneTvState())
            PhoneBoxLink.pretend(BoxControl.NONE)
        }
    }

    @Test fun `what is sent is what Google's own tools make of it`() {
        val head = Proto.number(1, 2) + Proto.number(2, 200)
        assertEquals("080210c80152120a0961747672656d6f7465120550686f6e65", (head + Proto.bytes(10, Proto.text(1, "atvremote") + Proto.text(2, "Phone"))).hex())
        assertEquals("080210c801a201080a04080310061801", (head + Proto.bytes(20, Proto.bytes(1, Proto.number(1, 3) + Proto.number(2, 6)) + Proto.number(3, 1))).hex())
        assertEquals("520408131003", Proto.bytes(10, Proto.number(1, KeyEvent.KEYCODE_DPAD_UP) + Proto.number(2, BoxRemote.Press.SHORT.code)).hex())
        assertEquals("4a0308ac02", Proto.bytes(9, Proto.number(1, 300)).hex())
        assertEquals(300, Proto.parse(Proto.bytes(9, Proto.number(1, 300))).message(9)?.number(1))
        assertTrue(runCatching { Proto.parse(byteArrayOf(0x0A, 0x7F, 1)) }.isFailure)
    }

    @Test fun `the phone's key is a sound one and is read back the same`() {
        val made = BoxKey.make()
        made.certificate.checkValidity()
        made.certificate.verify(made.certificate.publicKey)
        assertEquals(made.certificate, BoxKey.read(made.certificate.encoded, made.key.encoded).certificate)
    }
}
