package com.nuvio.tv.livetv.sync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.domain.model.AuthState
import java.net.URL
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** This app's side against the real server code, running on this computer (backend/sync/README.md says how). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SetupVaultServerTest {
    private val address = System.getenv("SETUP_SYNC_TEST_URL")

    @Before fun needsTheServer() = assumeTrue(address != null)

    private object Plain : DeviceSecret {
        override fun lock(text: String) = "locked:" + text.reversed()
        override fun unlock(locked: String) = locked.removePrefix("locked:").reversed()
    }

    /** Each device has its own storage. */
    private class Storage(val name: String) : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(file: String, mode: Int): SharedPreferences = baseContext.getSharedPreferences("$name $file", mode)
    }

    private var asked = 0
    private fun device(name: String, person: String?, storage: Context = Storage("$name $person"), app: String = "test-app"): SetupVault {
        val login = MutableStateFlow(if (person == null) AuthState.SignedOut else AuthState.FullAccount(person, "$person@mail.test"))
        val http = OkHttpClient.Builder().addInterceptor { asked++; it.proceed(it.request()) }.build()
        return SetupVault(storage, address!!.toHttpUrl(), http, login, { person?.let { URL("$address/login/$it").readText() } }, Plain, app, pollMs = 50)
    }

    private fun until(what: String, check: () -> Boolean) = runBlocking {
        runCatching { withTimeout(10_000) { while (!check()) delay(20) } }.getOrElse { error("Never: $what") }
    }

    private fun SetupVault.on() = apply { beginSignIn(); until("on") { account.value != null } }
    private fun SetupVault.value() = runBlocking { savedCopy() }?.data?.getString("v")
    private fun SetupVault.save(from: String?, what: String) = runBlocking { saveCopy(from, JSONObject().put("v", what)) }
    private fun person() = "person-" + java.util.UUID.randomUUID()

    /** [new] is let in by [old], both people saying the numbers match. */
    private fun letIn(old: SetupVault, new: SetupVault) {
        new.beginSignIn()
        until("waiting") { new.join.value != null }
        old.startApproving()
        until("numbers") { new.join.value?.digits != null && old.approval.value?.digits != null }
        assertEquals(new.join.value?.digits, old.approval.value?.digits)
        old.approveVisitor()
        Thread.sleep(300)
        assertNull("no key before it is confirmed here too", new.account.value)
        new.answerDigits(true)
        until("in") { new.account.value != null }
    }

    @Test fun `two devices share a setup the server can't read`() {
        val ann = person()
        val tv = device("tv", ann).on()
        assertNull(tv.value())
        assertEquals(DriveSave.SAVED, tv.save(null, "my-playlist-password"))
        val phone = device("phone", ann)
        letIn(tv, phone)
        assertEquals("my-playlist-password", phone.value())
        assertEquals(DriveSave.SAVED, phone.save("1", "second"))
        assertEquals(DriveSave.CONFLICT, tv.save("1", "too late"))
        assertEquals("second", tv.value())
        assertEquals("my-playlist-password", runBlocking { tv.earlierCopy() }?.getString("v"))
        val stored = URL("$address/stored").readText()
        for (secret in listOf("my-playlist-password", ann, "mail.test")) assertFalse(stored.contains(secret))
    }

    @Test fun `a device keeps its place after a restart, and stops while signed out`() {
        val ann = person()
        val storage = Storage(ann)
        device("tv", ann, storage).on().save(null, "kept")
        assertEquals("kept", device("tv", ann, storage).value())
        val out = device("tv", null, storage)
        until("off") { out.account.value == null }
        until("off for someone else") { device("tv", person(), storage).account.value == null }
        assertEquals("kept", device("tv", ann, storage).value())
    }

    @Test fun `numbers that don't match let nobody in`() {
        val ann = person()
        val tv = device("tv", ann).on()
        val phone = device("phone", ann)
        phone.beginSignIn()
        until("waiting") { phone.join.value != null }
        tv.startApproving()
        until("numbers") { phone.join.value?.digits != null && tv.approval.value?.digits != null }
        tv.stopApproving()
        until("turned away") { phone.join.value == null }
        assertNull(phone.account.value)
        assertNotNull(phone.state.value.message)
    }

    @Test fun `the recovery code opens it with every device lost, and only the newest code does`() {
        val ann = person()
        val tv = device("tv", ann).on()
        tv.save(null, "years of work")
        val old = runBlocking { tv.newCode() }!!
        val code = runBlocking { tv.newCode() }!!
        val new = device("new", ann)
        new.beginSignIn()
        until("waiting") { new.join.value != null }
        for (wrong in listOf(old, "nonsense")) {
            new.useCode(wrong)
            until("refused") { new.join.value?.wrongCode == true }
        }
        new.useCode(code.lowercase())
        until("in") { new.account.value != null }
        assertEquals("years of work", new.value())
    }

    @Test fun `starting over, taking it back, and deleting`() {
        val ann = person()
        val tv = device("tv", ann).on()
        tv.save(null, "old")
        val other = device("other", ann)
        other.startOver()
        until("started over") { other.account.value != null }
        assertNull(other.value())
        assertEquals("old", tv.value())
        assertNotNull(tv.erasedAt.value)
        tv.keep()
        until("kept") { tv.erasedAt.value == null }
        runBlocking { tv.deleteCopy() }
        assertNull(tv.account.value)
        assertFalse(tv.state.value.connected)
    }

    @Test fun `someone who synced before starts without a question, once`() = runBlocking {
        val ann = person()
        assertNull(device("tv", ann).startQuietly("someone else"))
        assertEquals(true, device("tv", ann).startQuietly(ann))
        assertEquals(false, device("second", ann).startQuietly(ann))
    }

    @Test fun `signed out, it says nothing to the server, and another app is turned away`() {
        val nobody = device("tv", null)
        assertFalse(nobody.signedIn)
        nobody.beginSignIn()
        until("answered") { nobody.state.value.message != null }
        assertEquals(0, asked)
        val fork = device("fork", person(), app = "other-app")
        fork.beginSignIn()
        until("refused") { fork.state.value.message != null }
        assertNull(fork.account.value)
        assertNotEquals(0, asked)
        assertTrue(fork.join.value == null)
    }
}
