package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import com.nuvio.tv.data.local.PlayerSettingsDataStore.Companion.AUDIO_AMPLIFICATION_DB_MAX
import com.nuvio.tv.data.local.PlayerSettingsDataStore.Companion.AUDIO_AMPLIFICATION_DB_MIN
import com.nuvio.tv.data.local.PlayerSettingsDataStore.Companion.CENTER_MIX_LEVEL_DB_MAX
import com.nuvio.tv.data.local.PlayerSettingsDataStore.Companion.CENTER_MIX_LEVEL_DB_MIN

suspend fun PlayerSettingsDataStore.setPlayerPreference(preference: PlayerPreference) {
    store().edit { prefs ->
        prefs[playerPreferenceKey] = preference.name
    }
}
suspend fun PlayerSettingsDataStore.setInternalPlayerEngine(engine: InternalPlayerEngine) {
    store().edit { prefs ->
        prefs[internalPlayerEngineKey] = engine.name
    }
}
suspend fun PlayerSettingsDataStore.setDecoderPriority(priority: Int) {
    store().edit { prefs ->
        prefs[decoderPriorityKey] = priority.coerceIn(0, 2)
    }
}
suspend fun PlayerSettingsDataStore.setDownmixEnabled(enabled: Boolean) {
    store().edit { prefs ->
        prefs[downmixEnabledKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setAudioOutputChannels(channels: AudioOutputChannels) {
    store().edit { prefs ->
        prefs[downmixEnabledKey] = true
        prefs[audioOutputChannelsKey] = channels.settingValue
    }
}
suspend fun PlayerSettingsDataStore.setMaintainOriginalAudioOnDownmix(enabled: Boolean) {
    store().edit { prefs ->
        prefs[downmixEnabledKey] = true
        prefs[maintainOriginalAudioOnDownmixKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setDownmixLfeLevel(level: DownmixLfeLevel) {
    store().edit { prefs ->
        prefs[downmixLfeLevelKey] = level.settingValue
    }
}
suspend fun PlayerSettingsDataStore.setTunnelingEnabled(enabled: Boolean) {
    store().edit { prefs ->
        prefs[tunnelingEnabledKey] = enabled
    }
}
internal fun PlayerSettingsDataStore.isLegacyForceOpticalActive(
    prefs: androidx.datastore.preferences.core.Preferences
): Boolean = prefs[audioTranscodingModeKey] == null && prefs[forceOpticalPassthroughKey] == true

internal fun PlayerSettingsDataStore.resolveAudioTranscodingMode(
    prefs: androidx.datastore.preferences.core.Preferences
): AudioTranscodingMode = when {
    prefs[audioTranscodingModeKey] != null ->
        AudioTranscodingMode.fromStoredValue(prefs[audioTranscodingModeKey])
    prefs[forceOpticalPassthroughKey] == true -> AudioTranscodingMode.AC3
    else -> AudioTranscodingMode.OFF
}

internal fun PlayerSettingsDataStore.resolveAudioTranscodingAc3Codecs(
    prefs: androidx.datastore.preferences.core.Preferences
): Set<AudioTranscodeCodec> = prefs[audioTranscodingAc3CodecsKey]
    ?.mapNotNull(AudioTranscodeCodec::fromStoredValue)
    ?.toSet()
    ?: if (isLegacyForceOpticalActive(prefs)) {
        AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET
    } else {
        AudioTranscodeCodec.DEFAULT_SET
    }

internal fun PlayerSettingsDataStore.resolveAudioTranscodingEac3Codecs(
    prefs: androidx.datastore.preferences.core.Preferences
): Set<AudioTranscodeCodec> = prefs[audioTranscodingEac3CodecsKey]
    ?.mapNotNull(AudioTranscodeCodec::fromStoredValue)
    ?.filter { it.allowedForEac3 }
    ?.toSet()
    ?: AudioTranscodeCodec.DEFAULT_SET

suspend fun PlayerSettingsDataStore.setForceOpticalPassthrough(enabled: Boolean) {
    store().edit { prefs ->
        if (isLegacyForceOpticalActive(prefs) && prefs[audioTranscodingAc3CodecsKey] == null) {
            prefs[audioTranscodingAc3CodecsKey] = AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET
                .map { it.settingValue }
                .toSet()
        }
        prefs[forceOpticalPassthroughKey] = enabled
        prefs[audioTranscodingModeKey] = if (enabled) {
            AudioTranscodingMode.AC3.settingValue
        } else {
            AudioTranscodingMode.OFF.settingValue
        }
    }
}

suspend fun PlayerSettingsDataStore.setAudioTranscodingMode(mode: AudioTranscodingMode) {
    store().edit { prefs ->
        if (isLegacyForceOpticalActive(prefs) && prefs[audioTranscodingAc3CodecsKey] == null) {
            prefs[audioTranscodingAc3CodecsKey] = AudioTranscodeCodec.LEGACY_OPTICAL_AC3_SET
                .map { it.settingValue }
                .toSet()
        }
        prefs[audioTranscodingModeKey] = mode.settingValue
        prefs[forceOpticalPassthroughKey] = mode == AudioTranscodingMode.AC3
    }
}

suspend fun PlayerSettingsDataStore.setAudioTranscodeCodecEnabled(
    targetMode: AudioTranscodingMode,
    codec: AudioTranscodeCodec,
    enabled: Boolean
) {
    if (targetMode == AudioTranscodingMode.OFF) return
    if (targetMode == AudioTranscodingMode.EAC3 && !codec.allowedForEac3) return
    store().edit { prefs ->
        val current = if (targetMode == AudioTranscodingMode.EAC3) {
            resolveAudioTranscodingEac3Codecs(prefs)
        } else {
            resolveAudioTranscodingAc3Codecs(prefs)
        }
        if (isLegacyForceOpticalActive(prefs)) {
            prefs[audioTranscodingModeKey] = AudioTranscodingMode.AC3.settingValue
        }
        val key = if (targetMode == AudioTranscodingMode.EAC3) {
            audioTranscodingEac3CodecsKey
        } else {
            audioTranscodingAc3CodecsKey
        }
        val updated = if (enabled) current + codec else current - codec
        prefs[key] = updated.map { it.settingValue }.toSet()
    }
}

suspend fun PlayerSettingsDataStore.setLimitEac3ToFiveOne(enabled: Boolean) {
    store().edit { prefs ->
        prefs[limitEac3ToFiveOneKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setSkipSilence(enabled: Boolean) {
    store().edit { prefs ->
        prefs[skipSilenceKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setNightMode(mode: NightMode) {
    store().edit { prefs ->
        prefs[nightModeKey] = mode.settingValue
    }
}
suspend fun PlayerSettingsDataStore.setAudioAmplificationDb(db: Int) {
    store().edit { prefs ->
        prefs[audioAmplificationDbKey] = db.coerceIn(
            AUDIO_AMPLIFICATION_DB_MIN,
            AUDIO_AMPLIFICATION_DB_MAX
        )
    }
}
suspend fun PlayerSettingsDataStore.setCenterMixLevelDb(db: Int) {
    store().edit { prefs ->
        prefs[centerMixLevelDbKey] = db.coerceIn(
            CENTER_MIX_LEVEL_DB_MIN,
            CENTER_MIX_LEVEL_DB_MAX
        )
    }
}
suspend fun PlayerSettingsDataStore.setPersistAudioAmplification(
    enabled: Boolean,
    dbToPersist: Int? = null,
    centerMixDbToPersist: Int? = null
) {
    store().edit { prefs ->
        prefs[persistAudioAmplificationKey] = enabled
        if (enabled && dbToPersist != null) {
            prefs[audioAmplificationDbKey] = dbToPersist.coerceIn(
                AUDIO_AMPLIFICATION_DB_MIN,
                AUDIO_AMPLIFICATION_DB_MAX
            )
        }
        if (enabled && centerMixDbToPersist != null) {
            prefs[centerMixLevelDbKey] = centerMixDbToPersist.coerceIn(
                CENTER_MIX_LEVEL_DB_MIN,
                CENTER_MIX_LEVEL_DB_MAX
            )
        }
    }
}
suspend fun PlayerSettingsDataStore.setRememberVideoZoom(enabled: Boolean) {
    store().edit { prefs ->
        prefs[rememberVideoZoomKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setRememberAudioDelayPerDevice(enabled: Boolean) {
    store().edit { prefs ->
        prefs[rememberAudioDelayPerDeviceKey] = enabled
    }
}
suspend fun PlayerSettingsDataStore.setPreferredAudioLanguage(language: String) {
    store().edit { it[preferredAudioLanguageKey] = normalizeSelectableLanguageCode(language.ifBlank { AudioLanguageOption.DEVICE }) }
}
suspend fun PlayerSettingsDataStore.setSecondaryPreferredAudioLanguage(language: String?) {
    store().edit { prefs ->
        val normalizedLanguage = language?.takeIf { it.isNotBlank() }?.let(::normalizeSecondaryAudioLanguageCode)
        if (normalizedLanguage != null) prefs[secondaryPreferredAudioLanguageKey] = normalizedLanguage
        else prefs.remove(secondaryPreferredAudioLanguageKey)
    }
}
