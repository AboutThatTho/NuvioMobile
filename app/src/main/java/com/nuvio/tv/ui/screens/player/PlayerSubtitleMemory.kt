package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeSettings
import kotlinx.coroutines.launch

/*
 * Subtitles turned on or off in the player, used for whatever plays next. nuTube keeps its own (its Subtitles setting);
 * movies, shows and the rest of this player share one. A title you chose subtitles on yourself keeps that choice, and
 * changing the subtitle settings starts afresh.
 */

/** The last choice: off, or on in [language] (null: the language is not known). */
internal data class SubtitleMemory(val on: Boolean, val language: String? = null) {
    /** As it is stored, with the settings it was made under. */
    fun stored(preferred: String, forced: Boolean) =
        listOf(if (on) "on" else "off", language.orEmpty(), preferred.trim().lowercase(), forced).joinToString("|")

    companion object {
        /** The choice in [stored], or null when there is none or the settings have changed since. */
        fun of(stored: String?, preferred: String, forced: Boolean): SubtitleMemory? {
            val parts = stored?.split('|')?.takeIf { it.size == 4 } ?: return null
            if (parts[2] != preferred.trim().lowercase() || parts[3] != forced.toString()) return null
            return SubtitleMemory(parts[0] == "on", parts[1].ifBlank { null })
        }
    }
}

internal suspend fun PlayerRuntimeController.loadRememberedSubtitles() {
    storedSubtitleMemory = trackPreferenceDataStore.loadLastSubtitles()
}

/** The choice that counts for what is playing, or null when the settings decide. */
internal fun PlayerRuntimeController.subtitleMemory(): SubtitleMemory? {
    if (YouTubeProgress.isYouTubeId(contentId)) return null
    val style = _uiState.value.subtitleStyle
    return SubtitleMemory.of(storedSubtitleMemory, style.preferredLanguage, style.useForcedSubtitles)
}

/** You turned subtitles off in the player. */
internal fun PlayerRuntimeController.rememberSubtitlesOff() {
    YouTubeSettings.rememberSubtitles(context, contentId, on = false)
    keepSubtitleMemory(SubtitleMemory(on = false).takeUnless { subtitlesOffInSettings() })
}

/** You picked subtitles in the player. Where the settings would have shown these anyway, they go back to deciding. */
internal fun PlayerRuntimeController.rememberSubtitlesOn(language: String?, forced: Boolean) {
    YouTubeSettings.rememberSubtitles(context, contentId, on = true)
    val code = language?.trim()?.takeIf { it.isNotEmpty() && !it.equals("und", ignoreCase = true) && '|' !in it }
    keepSubtitleMemory(SubtitleMemory(on = true, language = code).takeUnless { forced || settingsShow(code) })
}

/** The language subtitles start in: the one last picked, else [setting]. */
internal fun PlayerRuntimeController.startSubtitleLanguage(setting: String): String =
    subtitleMemory()?.takeIf { it.on }?.language ?: setting

/** The languages to look for, best first. */
internal fun PlayerRuntimeController.startSubtitleTargets(): List<String> =
    (listOfNotNull(subtitleMemory()?.takeIf { it.on }?.language) + subtitleLanguageTargets()).distinct()

internal fun PlayerRuntimeController.subtitlesOffInSettings() =
    _uiState.value.subtitleStyle.preferredLanguage.trim().equals("none", ignoreCase = true)

private fun PlayerRuntimeController.settingsShow(language: String?): Boolean {
    val state = _uiState.value
    val wanted = subtitleLanguageTargets()
    val first = wanted.firstOrNull() ?: return false
    if (language != null && wanted.none { PlayerSubtitleUtils.matchesLanguageCode(language, it) }) return false
    val audio = selectedAudioTrackForSubtitleMatching(state)
    val onlyForced = state.subtitleStyle.useForcedSubtitles && audio != null && audioMatchesSubtitleTargetForForced(audio, first)
    return !onlyForced
}

private fun PlayerRuntimeController.keepSubtitleMemory(memory: SubtitleMemory?) {
    if (YouTubeProgress.isYouTubeId(contentId)) return
    val style = _uiState.value.subtitleStyle
    val stored = memory?.stored(style.preferredLanguage, style.useForcedSubtitles)
    storedSubtitleMemory = stored
    scope.launch { trackPreferenceDataStore.saveLastSubtitles(stored) }
}
