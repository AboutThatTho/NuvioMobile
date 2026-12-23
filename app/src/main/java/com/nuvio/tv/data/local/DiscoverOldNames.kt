package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import java.io.File

/** What Discover was called in test builds up to 1.2.6. The only place that still needs the name; the file can go once those boxes have updated. */
internal const val OLD_DISCOVER_NAME = "scout"
private const val OLD = OLD_DISCOVER_NAME
private const val NEW = "discover"

/** Moves what Discover saved under its old name (ratings, channels, picks, AI keys) to its new one. Runs before anything reads them. */
internal object DiscoverOldNames {
    fun move(context: Context) {
        runCatching { moveFiles(context.filesDir, File(context.applicationInfo.dataDir, "shared_prefs")) }
        runCatching { moveKeys(context) }
    }

    internal fun moveFiles(filesDir: File, sharedPrefs: File) {
        moveTo(File(filesDir, OLD), File(filesDir, NEW))
        File(filesDir, "datastore").listFiles { file -> file.name.startsWith(OLD) }.orEmpty()
            .forEach { moveTo(it, File(it.parentFile, NEW + it.name.removePrefix(OLD))) }
        listOf("ai_spend", "rating_limit").forEach {
            moveTo(File(sharedPrefs, "${OLD}_$it.xml"), File(sharedPrefs, "${NEW}_$it.xml"))
        }
    }

    /** Never over something saved since. */
    private fun moveTo(old: File, new: File) {
        if (old.exists() && !new.exists()) old.renameTo(new)
    }

    /** The AI keys are locked to the name they were saved under, so they are read with the old one and saved again. */
    private fun moveKeys(context: Context) {
        val name = "${OLD}_ask_keys"
        if (!File(context.applicationInfo.dataDir, "shared_prefs/$name.xml").exists()) return
        val old = ProtectedProfilePreferences(context, name, "${name}_v1")
        val new = ProtectedProfilePreferences(context, "${NEW}_ask_keys", "${NEW}_ask_keys_v1")
        old.profileIds().filterNot(new.profileIds()::contains).forEach { id -> old.read(id)?.let { new.write(id, it) } }
        context.deleteSharedPreferences(name)
    }
}

/** Discover's rows keep their place, their own titles and their on/off switch on Home and in Ambient Mode. */
internal val discoverOldRowsMigration = object : DataMigration<Preferences> {
    private val rowKeys = listOf(
        "home_catalog_order_keys", "disabled_home_catalog_keys", "custom_catalog_titles",
        "hero_catalog_key", "hero_catalog_keys", "ambient_catalog_keys"
    ).map(::stringPreferencesKey)

    private val names = listOf(
        "${OLD}_${OLD}_" to "${NEW}_${NEW}_",
        "$OLD-ask_${OLD}_" to "$NEW-ask_${NEW}_",
        "collection_${OLD}_" to "collection_${NEW}_"
    )

    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        rowKeys.any { key -> currentData[key]?.let { it != renamed(it) } == true }

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        rowKeys.forEach { key -> this[key]?.let { this[key] = renamed(it) } }
    }.toPreferences()

    override suspend fun cleanUp() = Unit

    private fun renamed(value: String) = names.fold(value) { text, (old, new) -> text.replace(old, new) }
}
