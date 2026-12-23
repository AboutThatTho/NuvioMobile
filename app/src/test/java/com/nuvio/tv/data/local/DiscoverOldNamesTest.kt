package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.discover.DiscoverCatalogProvider
import com.nuvio.tv.core.discover.DiscoverMixCatalogProvider
import com.nuvio.tv.core.discover.ask.AskCatalogProvider
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DiscoverOldNamesTest {
    @get:Rule val folder = TemporaryFolder()
    private val old = OLD_DISCOVER_NAME

    private fun file(path: String, text: String) = File(folder.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun text(path: String) = File(folder.root, path).readText()

    @Test
    fun `everything saved under the old name moves, and nothing newer is lost`() {
        file("files/$old/taste_1.json", "taste")
        listOf("", "_p2", "_shared", "_mixes", "_mixes_p2", "_ask").forEach { file("files/datastore/$old$it.preferences_pb", "store$it") }
        file("files/datastore/$old.preferences_pb.bak", "backup")
        file("files/datastore/layout_settings.preferences_pb", "layout")
        file("prefs/${old}_ai_spend.xml", "old")
        file("prefs/discover_ai_spend.xml", "newer")
        repeat(2) { DiscoverOldNames.moveFiles(File(folder.root, "files"), File(folder.root, "prefs")) }
        assertEquals("taste", text("files/discover/taste_1.json"))
        listOf("", "_p2", "_shared", "_mixes", "_mixes_p2", "_ask").forEach { assertEquals("store$it", text("files/datastore/discover$it.preferences_pb")) }
        assertEquals("backup", text("files/datastore/discover.preferences_pb.bak"))
        assertEquals("layout", text("files/datastore/layout_settings.preferences_pb"))
        assertEquals("newer", text("prefs/discover_ai_spend.xml"))
    }

    @Test
    fun `the rows keep their place on Home`() = runBlocking {
        val now = listOf(
            catalogRowLegacyKey(DiscoverCatalogProvider.ADDON_ID, "discover", "because_0"),
            catalogRowLegacyKey(AskCatalogProvider.ADDON_ID, "discover", "row1"),
            "collection_" + DiscoverCatalogProvider.TILES_COLLECTION_ID,
            "collection_" + DiscoverMixCatalogProvider.COLLECTION_ID,
            DiscoverCatalogProvider.BASE_URL + "_discover_gems_Gems"
        )
        val before = now.map { it.replace("discover", old) } + "https://$old.example/manifest.json"
        val key = stringPreferencesKey("home_catalog_order_keys")
        val prefs = emptyPreferences().toMutablePreferences().apply { this[key] = JSONArray(before).toString() }
        assertTrue(discoverOldRowsMigration.shouldMigrate(prefs))
        val moved = discoverOldRowsMigration.migrate(prefs)
        assertEquals(now + before.last(), JSONArray(moved[key]).let { a -> List(a.length(), a::getString) })
        assertFalse(discoverOldRowsMigration.shouldMigrate(moved))
    }
}
