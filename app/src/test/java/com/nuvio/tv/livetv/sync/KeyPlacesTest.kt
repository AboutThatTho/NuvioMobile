package com.nuvio.tv.livetv.sync

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What stands where in the Nuvio account. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class KeyPlacesTest {
    private fun key(of: Int) = SetupKey(ByteArray(32) { of.toByte() }, of.toLong())
    private fun JsonObject.at(server: String) = KeyPlaces.read(this, KeyPlaces.name("ann", server))

    private val none = JsonObject(emptyMap())

    @Test fun `the key also stands where beta 3 looks`() {
        val saved = KeyPlaces.write(none, "ann", "live", key(1))
        assertArrayEquals(key(1).key, saved.at("live")!!.key)
        assertArrayEquals(key(1).key, KeyPlaces.read(saved, "ann")!!.key)
        assertEquals(none, KeyPlaces.write(saved, "ann", "live", null))
    }

    @Test fun `an older test build that writes over beta 3's place leaves this one alone`() {
        val older = KeyPlaces.write(none, "ann", "test", key(2)).getValue("ann")
        val saved = JsonObject(KeyPlaces.write(none, "ann", "live", key(1)) + ("ann" to older))
        assertArrayEquals(key(1).key, saved.at("live")!!.key)
        assertEquals("another setup's key stays", setOf("ann"), KeyPlaces.write(saved, "ann", "live", null).keys)
    }

    @Test fun `linked accounts keep a key each`() {
        val saved = KeyPlaces.write(KeyPlaces.write(none, "ann", "live", key(1)), "bob", "live", key(2))
        assertArrayEquals(key(1).key, saved.at("live")!!.key)
        assertNull(KeyPlaces.read(saved, "carl"))
    }
}
