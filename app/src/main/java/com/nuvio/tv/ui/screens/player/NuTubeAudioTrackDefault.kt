package com.nuvio.tv.ui.screens.player

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import com.nuvio.tv.youtube.YouTubeAudioTracks
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeSettings
import kotlinx.coroutines.flow.update

/**
 * Chooses a compatible surround or Dolby audio track for nuTube videos based on [YouTubeSettings.audioPreference].
 *
 * Always respects renderer support and output capabilities so playback never goes silent, and stays within
 * the video's primary/original language pool so surround preference never switches into a dub or audio description.
 */
internal object NuTubeAudioTrackDefault {

    data class OutputCapabilities(
        val maxChannels: Int,
        val supportsEac3: Boolean,
        val supportsAc3: Boolean,
        val allowSurround: Boolean
    )

    data class Candidate(
        val index: Int,
        val trackId: String?,
        val language: String?,
        val label: String?,
        val sampleMimeType: String?,
        val codecs: String?,
        val channelCount: Int,
        val bitrate: Int,
        val roleFlags: Int,
        val selectionFlags: Int,
        val isSupported: Boolean,
        val isSelected: Boolean
    )

    private const val TAG = "NuTubeAudio"

    @SuppressLint("NewApi")
    private fun routedAudioDevice(context: Context): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return runCatching {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            audioManager.getAudioDevicesForAttributes(attrs).firstOrNull()
        }.getOrNull()
    }

    @UnstableApi
    fun detectOutputCapabilities(
        context: Context,
        safeAudioMode: Boolean
    ): OutputCapabilities {
        if (safeAudioMode || AudioOutputRouteDetector.isBluetoothMediaOutput(context)) {
            return OutputCapabilities(
                maxChannels = 2,
                supportsEac3 = false,
                supportsAc3 = false,
                allowSurround = false
            )
        }
        val routed = routedAudioDevice(context)
        val routedCaps = routed?.let { device ->
            runCatching { AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, device) }.getOrNull()
        }
        val defaultCaps = runCatching {
            AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
        }.getOrNull()
        val capList = listOfNotNull(routedCaps, defaultCaps)
        if (capList.isEmpty()) {
            return OutputCapabilities(
                maxChannels = 2,
                supportsEac3 = false,
                supportsAc3 = false,
                allowSurround = false
            )
        }
        val supportsEac3 = capList.any {
            it.supportsEncoding(C.ENCODING_E_AC3) || it.supportsEncoding(C.ENCODING_E_AC3_JOC)
        }
        val supportsAc3 = capList.any { it.supportsEncoding(C.ENCODING_AC3) }
        val maxChannels = capList.maxOf { it.maxChannelCount }.coerceAtLeast(2)
        return OutputCapabilities(
            maxChannels = maxChannels,
            supportsEac3 = supportsEac3,
            supportsAc3 = supportsAc3,
            allowSurround = maxChannels >= 6 || supportsEac3 || supportsAc3
        )
    }

    internal fun isEac3(candidate: Candidate): Boolean {
        val mime = candidate.sampleMimeType?.lowercase().orEmpty()
        if (mime == MimeTypes.AUDIO_E_AC3 || mime == MimeTypes.AUDIO_E_AC3_JOC) return true
        val codec = candidate.codecs?.lowercase().orEmpty()
        if (codec.startsWith("ec-3") || codec.startsWith("ec+3") || codec == "eac3") return true
        val baseItag = baseItag(candidate.trackId)
        return baseItag == "328"
    }

    internal fun isAc3(candidate: Candidate): Boolean {
        val mime = candidate.sampleMimeType?.lowercase().orEmpty()
        if (mime == MimeTypes.AUDIO_AC3) return true
        val codec = candidate.codecs?.lowercase().orEmpty()
        if (codec.startsWith("ac-3") || codec == "ac3") return true
        val baseItag = baseItag(candidate.trackId)
        return baseItag == "380" || baseItag == "381"
    }

    internal fun effectiveChannelCount(candidate: Candidate): Int {
        if (candidate.channelCount > 0) return candidate.channelCount
        return YouTubeAudioTracks.inferredChannelsForRepresentationId(candidate.trackId) ?: 2
    }

    private fun baseItag(trackId: String?): String =
        trackId?.trim()?.substringBefore('-').orEmpty()

    private fun isDrc(candidate: Candidate): Boolean =
        candidate.trackId?.lowercase()?.endsWith("-drc") == true

    private fun isDescriptive(candidate: Candidate): Boolean =
        (candidate.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0 ||
            (candidate.roleFlags and C.ROLE_FLAG_COMMENTARY) != 0 ||
            candidate.label?.contains("audio description", ignoreCase = true) == true

    private fun isDubbed(candidate: Candidate): Boolean =
        (candidate.roleFlags and C.ROLE_FLAG_DUB) != 0

    private fun isCompatible(candidate: Candidate, capabilities: OutputCapabilities): Boolean {
        if (!candidate.isSupported) return false
        if (isEac3(candidate)) return capabilities.supportsEac3
        if (isAc3(candidate)) return capabilities.supportsAc3
        if (effectiveChannelCount(candidate) >= 6) {
            return capabilities.allowSurround && capabilities.maxChannels >= 6
        }
        return true
    }

    private fun tierFor(candidate: Candidate, preference: String): Int? {
        val eac3 = isEac3(candidate)
        val ac3 = isAc3(candidate)
        val surround = effectiveChannelCount(candidate) >= 6
        return when (preference) {
            YouTubeSettings.AUDIO_SURROUND_51 -> when {
                surround && eac3 -> 3
                surround && ac3 -> 2
                surround -> 1
                else -> null
            }
            YouTubeSettings.AUDIO_DDP -> when {
                eac3 && surround -> 4
                eac3 -> 3
                ac3 && surround -> 2
                ac3 -> 1
                else -> null
            }
            YouTubeSettings.AUDIO_DD -> when {
                ac3 && surround -> 4
                ac3 -> 3
                eac3 && surround -> 2
                eac3 -> 1
                else -> null
            }
            else -> null
        }
    }

    private fun primaryLanguagePool(candidates: List<Candidate>): List<Candidate> {
        val nonDescriptive = candidates.filterNot(::isDescriptive)
        val working = nonDescriptive.ifEmpty { candidates }
        val selected = working.firstOrNull { it.isSelected }
        val anchor = selected
            ?: working.firstOrNull { (it.roleFlags and C.ROLE_FLAG_MAIN) != 0 }
            ?: working.firstOrNull { !isDubbed(it) }
            ?: working.first()
        val anchorLang = anchor.language?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "und" }
        val anchorIsDub = isDubbed(anchor)
        return working.filter { candidate ->
            val candLang = candidate.language?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "und" }
            val sameLang = anchorLang == null || candLang == null || candLang == anchorLang ||
                candLang.substringBefore('-') == anchorLang.substringBefore('-')
            sameLang && (anchorIsDub || !isDubbed(candidate))
        }.ifEmpty { working }
    }

    /**
     * Picks the best supported track index matching [preference] and [capabilities], or `null` to keep the
     * player's current/default track (safe fallback).
     */
    fun pickPreferredIndex(
        candidates: List<Candidate>,
        preference: String,
        capabilities: OutputCapabilities
    ): Int? {
        if (preference == YouTubeSettings.AUDIO_AUTO || candidates.isEmpty()) return null
        val pool = primaryLanguagePool(candidates)
        val ranked = pool.mapNotNull { candidate ->
            if (!isCompatible(candidate, capabilities)) return@mapNotNull null
            val tier = tierFor(candidate, preference) ?: return@mapNotNull null
            candidate to tier
        }
        if (ranked.isEmpty()) return null
        return ranked
            .sortedWith(
                compareByDescending<Pair<Candidate, Int>> { it.second }
                    .thenByDescending { effectiveChannelCount(it.first) }
                    .thenBy { if (isDrc(it.first)) 1 else 0 }
                    .thenByDescending { it.first.bitrate.coerceAtLeast(0) }
                    .thenBy { it.first.index }
            )
            .first()
            .first
            .index
    }
}

/**
 * Applies [YouTubeSettings.audioPreference] once per nuTube VOD stream if the viewer has not explicitly
 * chosen a track. Never forces unsupported codecs and safely falls back to the player's default audio track.
 */
@UnstableApi
internal fun PlayerRuntimeController.applyNuTubeAudioPreferenceIfUnset(
    tracks: Tracks,
    audioTracks: List<TrackInfo>
) {
    if (!YouTubeProgress.isYouTubeId(contentId) || isUsingMpvEngine()) return
    if (nuTubeAudioPreferenceStreamUrl != currentStreamUrl) {
        nuTubeAudioPreferenceStreamUrl = currentStreamUrl
        nuTubeAudioPreferenceAppliedForStream = false
    }
    if (audioTracks.isEmpty() || nuTubeAudioPreferenceAppliedForStream) return
    nuTubeAudioPreferenceAppliedForStream = true

    val preference = YouTubeSettings.audioPreference(context)
    if (preference == YouTubeSettings.AUDIO_AUTO) return

    val hasSavedAudioChoice = rememberedTrackPreference?.audio != null ||
        persistedTrackPreference?.audio != null ||
        loadedTrackPreference?.audio != null ||
        pendingEngineSwitchTrackPreference?.preference?.audio != null
    if (hasSavedAudioChoice) return

    val candidates = mutableListOf<NuTubeAudioTrackDefault.Candidate>()
    var audioIndex = 0
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            val format = group.getTrackFormat(i)
            candidates.add(
                NuTubeAudioTrackDefault.Candidate(
                    index = audioIndex,
                    trackId = format.id?.substringAfterLast(':'), // "0:251" beside captions of their own (NuTubeSabr)
                    language = format.language,
                    label = format.label,
                    sampleMimeType = format.sampleMimeType,
                    codecs = format.codecs,
                    channelCount = format.channelCount,
                    bitrate = format.bitrate,
                    roleFlags = format.roleFlags,
                    selectionFlags = format.selectionFlags,
                    isSupported = group.isTrackSupported(i),
                    isSelected = group.isTrackSelected(i)
                )
            )
            audioIndex++
        }
    }

    val capabilities = NuTubeAudioTrackDefault.detectOutputCapabilities(
        context = context,
        safeAudioMode = isSafeAudioModeActiveForCurrentPlayback
    )
    val selectedIndex = candidates.firstOrNull { it.isSelected }?.index
        ?: _uiState.value.selectedAudioTrackIndex
    val pick = NuTubeAudioTrackDefault.pickPreferredIndex(
        candidates = candidates,
        preference = preference,
        capabilities = capabilities
    )
    Log.i(
        "NuTubeAudio",
        "pref=$preference caps=(ch=${capabilities.maxChannels},eac3=${capabilities.supportsEac3}," +
            "ac3=${capabilities.supportsAc3},surround=${capabilities.allowSurround}) " +
            "selected=$selectedIndex pick=$pick candidates=${
                candidates.joinToString { c ->
                    "#${c.index}:${c.trackId}/${c.sampleMimeType}/${c.codecs}/ch=${c.channelCount}/sup=${c.isSupported}"
                }
            }"
    )
    if (pick == null || pick == selectedIndex) return

    selectAudioTrack(pick)
    _uiState.update { it.copy(selectedAudioTrackIndex = pick) }
}
