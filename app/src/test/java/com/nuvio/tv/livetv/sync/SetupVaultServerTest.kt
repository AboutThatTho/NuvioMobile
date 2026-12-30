package com.nuvio.tv.livetv.sync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.domain.model.AuthState
import java.net.URL
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

    /** The Nuvio accounts, and what is kept in each. [works] false: Nuvio can't be reached. */
    private class Accounts(var works: Boolean = true) : AccountKey {
        val keys = java.util.concurrent.ConcurrentHashMap<String, SetupKey>()
        override suspend fun read(owner: String): SetupKey? { check(works); return keys[owner] }
        override suspend fun write(owner: String, key: SetupKey?) { check(works); if (key == null) keys.remove(owner) else keys[owner] = key }
    }

    private var asked = 0
    private var downloads = 0
    private fun device(
        name: String, person: String?, storage: Context = Storage("$name $person"), app: String = "test-app", nuvio: AccountKey = Accounts(works = false), testBuild: Boolean = false
    ): SetupVault {
        val login = MutableStateFlow(if (person == null) AuthState.SignedOut else AuthState.FullAccount(person, "$person@mail.test"))
        val http = OkHttpClient.Builder().addInterceptor { asked++; if (it.request().run { method == "GET" && url.encodedPath.endsWith("/shared") }) downloads++; it.proceed(it.request()) }.build()
        return SetupVault(storage, address!!.toHttpUrl(), http, login, { person?.let { URL("$address/login/$it").readText() } }, Plain, nuvio, app, pollMs = 50, testBuild = testBuild)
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

    @Test fun `the setup isn't downloaded again until another device changed it`() {
        val ann = person()
        val nuvio = Accounts()
        val tv = device("tv", ann, nuvio = nuvio).on()
        tv.save(null, "first")
        fun downloads(what: () -> Unit) = downloads.let { before -> what(); downloads - before }
        assertEquals(0, downloads { assertEquals("first", tv.value()) })
        val phone = device("phone", ann, nuvio = nuvio).on()
        assertEquals(DriveSave.SAVED, phone.save(runBlocking { phone.savedCopy() }?.version, "second"))
        assertEquals(1, downloads { assertEquals("second", tv.value()) })
        assertEquals(0, downloads { assertEquals("second", tv.value()) })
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

    @Test fun `a device that waits keeps trying after its pop-up is gone, and after a restart`() {
        val ann = person()
        val nuvio = Accounts()
        val storage = Storage("tv $ann")
        device("tv", ann, storage).on().save(null, "on the TV")
        val phoneStorage = Storage("phone $ann")
        val phone = device("phone", ann, phoneStorage, nuvio = nuvio)
        assertFalse("never turned on here", runBlocking { phone.joinIfWaiting() })
        phone.beginSignIn()
        until("waiting") { phone.join.value != null }
        assertTrue(runBlocking { phone.waits.first() })
        phone.cancelSignIn()
        assertNull(phone.join.value)
        assertFalse("no key yet", runBlocking { phone.joinIfWaiting() })

        device("tv", ann, storage, nuvio = nuvio).value()
        assertFalse("someone else signed in", runBlocking { device("phone", person(), phoneStorage, nuvio = nuvio).joinIfWaiting() })
        val later = device("phone", ann, phoneStorage, nuvio = nuvio)
        assertTrue(runBlocking { later.joinIfWaiting() })
        assertEquals("on the TV", later.value())
        assertFalse(runBlocking { later.waits.first() })
        assertFalse(runBlocking { later.joinIfWaiting() })
    }

    @Test fun `an account that doesn't keep the key is tried again`() {
        val ann = person()
        var keeps = false
        val nuvio = object : AccountKey {
            var key: SetupKey? = null
            override suspend fun read(owner: String) = key
            override suspend fun write(owner: String, key: SetupKey?) { if (keeps) this.key = key }
        }
        val tv = device("tv", ann, nuvio = nuvio).on()
        tv.save(null, "kept")
        tv.value()
        assertNull(nuvio.key)
        keeps = true
        tv.value()
        assertNotNull(nuvio.key)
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

    @Test fun `signing in to Nuvio is enough on a new device`() {
        val ann = person()
        val nuvio = Accounts()
        val tv = device("tv", ann, nuvio = nuvio).on()
        assertFalse("nobody else's", runBlocking { device("stranger", person(), nuvio = nuvio).joinByLogin() })
        tv.value()
        tv.save(null, "years of work")
        assertEquals("years of work", device("phone", ann, nuvio = nuvio).on().value())
        val quiet = device("tablet", ann, nuvio = nuvio)
        assertTrue(runBlocking { quiet.joinByLogin() })
        assertEquals("years of work", quiet.value())
        val stored = URL("$address/stored").readText()
        assertFalse("our server never gets the key", stored.contains(nuvio.keys.getValue(ann).key.url64()))
    }

    @Test fun `looking for a saved setup tells one that can't open from none`() {
        val ann = person()
        val nuvio = Accounts()
        fun look(vault: SetupVault) = runBlocking { vault.findSaved() }
        assertEquals(SetupVault.Found.NOTHING, look(device("tv", ann, nuvio = nuvio)))
        val tv = device("tv", ann, nuvio = nuvio).on()
        tv.save(null, "on the TV")
        tv.value() // Leaves the key
        val key = nuvio.keys.getValue(ann)
        val phone = device("phone", ann, nuvio = nuvio)
        nuvio.keys[ann] = SetupKey(SetupLock.random(32), 1)
        assertEquals("another setup's key", SetupVault.Found.CANT_OPEN, look(phone))
        assertTrue(runBlocking { phone.waits.first() })
        nuvio.keys.clear()
        assertEquals("no key", SetupVault.Found.CANT_OPEN, look(phone))
        nuvio.keys[ann] = key
        assertEquals(SetupVault.Found.IN, look(phone))
        assertEquals("on the TV", phone.value())
    }

    @Test fun `setting up again and again still finds the saved setup`() {
        val ann = person()
        val tv = device("tv", ann, nuvio = Accounts()).on()
        tv.save(null, "on the TV")
        repeat(5) { assertEquals(SetupVault.Found.CANT_OPEN, runBlocking { device("phone $it", ann, nuvio = Accounts()).findSaved() }) }
        val last = device("last", ann, nuvio = Accounts()).also { it.beginSignIn() }
        until("waiting, without an error") { last.join.value != null }
        assertNull(last.state.value.message)
        last.cancelSignIn()
    }

    @Test fun `the key beta 3 left is used, also when it isn't the first one tried`() {
        val ann = person()
        val nuvio = Accounts()
        device("tv", ann, nuvio = nuvio).on().apply { save(null, "on the TV") }.value()
        val left = nuvio.keys.getValue(ann)
        val both = object : AccountKey {
            override suspend fun read(owner: String) = SetupKey(SetupLock.random(32), 1)
            override suspend fun older(owner: String) = left
            override suspend fun write(owner: String, key: SetupKey?) = Unit
        }
        assertEquals("on the TV", device("phone", ann, nuvio = both).also { assertTrue(runBlocking { it.joinByLogin() }) }.value())
    }

    @Test fun `a test build from before it shared the released app's setups joins them by itself`() {
        val ann = person()
        val nuvio = Accounts()
        val storage = Storage("test $ann")
        val old = person()
        device("test", ann, storage, nuvio = Accounts()).on().save(null, "on another server")
        val prefs = storage.getSharedPreferences("setup_sync_vault", Context.MODE_PRIVATE)
        val seat = JSONObject(Plain.unlock(prefs.getString("seat", null)!!))
        // As if that place was on another server: named, or not noted yet, as test builds did.
        for (server in listOf("other.test", null)) {
            val who = person()
            prefs.edit().clear().putString("seat", Plain.lock(JSONObject(seat.toString()).put("owner", who).put("server", server).toString())).commit()
            device("tv", who, nuvio = nuvio).on().apply { save(null, "the real one") }.value()
            val updated = device("test", who, storage, nuvio = nuvio, testBuild = true)
            assertNull(updated.account.value)
            assertTrue(runBlocking { updated.waits.first() && updated.joinIfWaiting() })
            assertEquals("the real one", updated.value())
            assertEquals("the real one", device("test", who, storage, nuvio = nuvio, testBuild = true).value())
        }
        // Nothing saved on this server: nothing to wait for.
        prefs.edit().clear().putString("seat", Plain.lock(JSONObject(seat.toString()).put("owner", old).put("server", "other.test").toString())).commit()
        nuvio.keys[old] = SetupKey(SetupLock.random(32), 1) // What that test build left
        val alone = device("test", old, storage, nuvio = nuvio, testBuild = true)
        assertFalse(runBlocking { alone.joinIfWaiting() })
        assertFalse(runBlocking { alone.waits.first() })
    }

    @Test fun `a device that waits gets in once one that syncs is updated`() {
        val ann = person()
        val nuvio = Accounts()
        val storage = Storage(ann)
        device("tv", ann, storage).on().save(null, "from beta 2")
        val phone = device("phone", ann, nuvio = nuvio)
        assertFalse(runBlocking { phone.joinByLogin() })
        phone.beginSignIn()
        until("waiting") { phone.join.value != null }
        device("tv", ann, storage, nuvio = nuvio).value()
        until("in") { phone.account.value != null }
        assertNull(phone.join.value)
        assertEquals("from beta 2", phone.value())
    }

    @Test fun `the key in the Nuvio account follows a removed device, starting over and deleting`() {
        val ann = person()
        val nuvio = Accounts()
        val tv = device("tv", ann, nuvio = nuvio).on()
        tv.value()
        tv.save(null, "old")
        val away = device("away", ann, nuvio = nuvio).on().also { it.value() }
        repeat(2) { n ->
            val lost = device("lost$n", ann, nuvio = nuvio).on()
            val lostId = lost.devicesHere()
            assertTrue(runBlocking { tv.remove(lostId) })
            assertTrue(runCatching { lost.value() }.isFailure)
        }
        assertEquals("away for two changes, and still in", "old", away.value())
        assertEquals("old", device("new", ann, nuvio = nuvio).on().value())

        val other = device("other", ann, nuvio = nuvio)
        other.startOver()
        until("started over") { other.account.value != null }
        assertNull(other.value())
        other.save(null, "new start")
        tv.value()
        assertEquals("the newer copy's key stays", "new start", device("after", ann, nuvio = nuvio).on().value())
        tv.keep()
        until("kept") { tv.erasedAt.value == null && nuvio.keys[ann]?.epoch == 3L }
        assertEquals("old", device("back", ann, nuvio = nuvio).on().value())

        runBlocking { tv.deleteCopy() }
        assertNull(nuvio.keys[ann])
        assertFalse("nothing is started by itself", runBlocking { device("later", ann, nuvio = nuvio).joinByLogin() })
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

    private fun SetupVault.others() = runBlocking { devices() }!!.also { assertTrue(it.first().here) }.drop(1)

    @Test fun `a lost device is taken out, and the others carry on by themselves`() {
        val ann = person()
        val storage = Storage(ann)
        val tv = device("tv", ann).on()
        tv.save(null, "first")
        tv.save("1", "years of work")
        val lost = device("lost", ann).also { letIn(tv, it) }
        lost.value()
        val lostId = tv.others().single().id
        val stays = device("stays", ann, storage).also { letIn(tv, it) }
        assertEquals("years of work", stays.value())
        assertEquals(2, tv.others().size)

        assertTrue(runBlocking { tv.remove(lostId) })
        assertTrue(runCatching { lost.value() }.isFailure)
        assertNull(lost.account.value)
        assertNotNull(lost.state.value.message)
        // The one that stays takes the new key, also after a restart, and what was saved is all there.
        assertEquals("years of work", stays.value())
        assertEquals("first", runBlocking { stays.earlierCopy() }?.getString("v"))
        assertEquals(DriveSave.SAVED, stays.save("2", "third"))
        assertEquals("third", device("stays", ann, storage).value())
        assertEquals("third", tv.value())
        assertTrue(tv.others().none { it.id == lostId })
        assertTrue("already gone", runBlocking { tv.remove(lostId) })
    }

    @Test fun `a save on the way isn't lost while a device is taken out`() {
        val ann = person()
        val tv = device("tv", ann).on()
        tv.save(null, "before")
        val phone = device("phone", ann).also { letIn(tv, it) }
        val lost = device("lost", ann).also { letIn(tv, it) }
        phone.value(); lost.value()
        val known = tv.others().map { it.id }.toSet()
        assertEquals(2, known.size)
        val lostId = runBlocking { lost.devices() }!!.first().id
        assertTrue(runBlocking { tv.remove(lostId) })
        // The phone still has the old key: its save is refused as one from an old copy, and works the next time.
        assertEquals(DriveSave.CONFLICT, phone.save("1", "from the phone"))
        assertEquals("before", phone.value())
        assertEquals(DriveSave.SAVED, phone.save("1", "from the phone"))
        assertEquals("from the phone", tv.value())
    }

    @Test fun `a device that was away for two changes is approved again`() {
        val ann = person()
        val tv = device("tv", ann).on()
        tv.save(null, "kept")
        val away = device("away", ann, nuvio = Accounts()).also { letIn(tv, it) }
        away.value()
        repeat(2) { n ->
            val lost = device("lost$n", ann).also { letIn(tv, it) }
            assertTrue(runBlocking { tv.remove(lost.devicesHere()) })
        }
        assertTrue(runCatching { away.value() }.isFailure)
        assertNull(away.account.value)
        assertNotNull(away.state.value.message)
        letIn(tv, away)
        assertEquals("kept", away.value())
    }

    private fun SetupVault.devicesHere() = runBlocking { devices() }!!.first().id

    @Test fun `turning sync off takes a device off the list`() {
        val ann = person()
        val tv = device("tv", ann).on()
        val phone = device("phone", ann).also { letIn(tv, it) }
        phone.value()
        assertEquals(1, tv.others().size)
        phone.disconnect()
        until("off the list") { tv.others().isEmpty() }
    }
}
