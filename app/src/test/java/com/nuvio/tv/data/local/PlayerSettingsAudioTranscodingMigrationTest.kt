package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlayerSettingsAudioTranscodingMigrationTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }

    private fun createDataStore(): Pair<PlayerSettingsDataStore, InMemoryPreferencesDataStore> {
        val prefsStore = InMemoryPreferencesDataStore()
        val diagnosticsStore = InMemoryPreferencesDataStore()
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(any(), "player_settings") } returns prefsStore
        every { factory.get(any(), any()) } answers {
            if (secondArg<String>() == "player_settings") prefsStore else diagnosticsStore
        }

        val profileManager = mockk<ProfileManager>(relaxed = true)
        every { profileManager.activeProfileId } returns MutableStateFlow(1)

        val context = mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns Files.createTempDirectory("audio_transcoding_migration_test")
                .toFile()
                .apply { deleteOnExit() }
        }

        val store = PlayerSettingsDataStore(
            factory = factory,
            profileManager = profileManager,
            context = context
        )
        return store to prefsStore
    }

    @Test
    fun `fresh profile defaults to transcoding off and TrueHD-only codec set`() = runBlocking {
        val (store, _) = createDataStore()

        val initial = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.OFF, initial.audioTranscodingMode)
        assertFalse(initial.forceOpticalPassthrough)
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD), initial.audioTranscodingAc3Codecs)
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD), initial.audioTranscodingEac3Codecs)
        assertFalse(initial.limitEac3ToFiveOne)

        // Enabling transcoding for a fresh user keeps ONLY TrueHD enabled by default.
        store.setAudioTranscodingMode(AudioTranscodingMode.EAC3)
        val eac3 = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.EAC3, eac3.audioTranscodingMode)
        assertFalse(eac3.forceOpticalPassthrough)
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD), eac3.activeAudioTranscodingCodecs)
    }

    @Test
    fun `legacy force_optical_passthrough true migrates automatically to AC-3 with all multichannel codecs`() = runBlocking {
        val (store, rawStore) = createDataStore()
        rawStore.edit { prefs ->
            prefs[booleanPreferencesKey("force_optical_passthrough")] = true
        }

        val migrated = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.AC3, migrated.audioTranscodingMode)
        assertTrue(migrated.forceOpticalPassthrough)
        assertEquals(AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET, migrated.audioTranscodingAc3Codecs)
        assertEquals(AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET, migrated.activeAudioTranscodingCodecs)
        // E-AC-3 codec set remains TrueHD-only until the user opts into others.
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD), migrated.audioTranscodingEac3Codecs)
    }

    @Test
    fun `toggling a single codec on migrated legacy profile preserves remaining legacy codecs`() = runBlocking {
        val (store, rawStore) = createDataStore()
        rawStore.edit { prefs ->
            prefs[booleanPreferencesKey("force_optical_passthrough")] = true
        }

        store.setAudioTranscodeCodecEnabled(
            targetMode = AudioTranscodingMode.AC3,
            codec = AudioTranscodeCodec.OTHER_MULTICHANNEL,
            enabled = false
        )

        val updated = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.AC3, updated.audioTranscodingMode)
        assertEquals(
            AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET - AudioTranscodeCodec.OTHER_MULTICHANNEL,
            updated.audioTranscodingAc3Codecs
        )
    }

    @Test
    fun `switching mode off and back to AC-3 preserves migrated legacy codec set`() = runBlocking {
        val (store, rawStore) = createDataStore()
        rawStore.edit { prefs ->
            prefs[booleanPreferencesKey("force_optical_passthrough")] = true
        }

        store.setAudioTranscodingMode(AudioTranscodingMode.OFF)
        val offState = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.OFF, offState.audioTranscodingMode)
        assertFalse(offState.forceOpticalPassthrough)

        store.setAudioTranscodingMode(AudioTranscodingMode.AC3)
        val backOn = store.playerSettings.first()
        assertEquals(AudioTranscodingMode.AC3, backOn.audioTranscodingMode)
        assertTrue(backOn.forceOpticalPassthrough)
        assertEquals(AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET, backOn.audioTranscodingAc3Codecs)
    }

    @Test
    fun `AC-3 and E-AC-3 codec selections persist independently and ignore EAC3 codec for EAC3 mode`() = runBlocking {
        val (store, _) = createDataStore()

        store.setAudioTranscodingMode(AudioTranscodingMode.AC3)
        store.setAudioTranscodeCodecEnabled(AudioTranscodingMode.AC3, AudioTranscodeCodec.DTS, true)
        store.setAudioTranscodeCodecEnabled(AudioTranscodingMode.EAC3, AudioTranscodeCodec.DTS_HD, true)
        store.setAudioTranscodeCodecEnabled(AudioTranscodingMode.EAC3, AudioTranscodeCodec.EAC3, true)
        store.setLimitEac3ToFiveOne(true)

        val state = store.playerSettings.first()
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD, AudioTranscodeCodec.DTS), state.audioTranscodingAc3Codecs)
        assertEquals(setOf(AudioTranscodeCodec.TRUEHD, AudioTranscodeCodec.DTS_HD), state.audioTranscodingEac3Codecs)
        assertTrue(state.limitEac3ToFiveOne)

        // Legacy TvSetup helper keeps mode synced.
        store.setForceOpticalPassthrough(false)
        assertEquals(AudioTranscodingMode.OFF, store.playerSettings.first().audioTranscodingMode)
    }
}
