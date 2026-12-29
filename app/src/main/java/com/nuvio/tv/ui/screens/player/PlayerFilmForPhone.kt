package com.nuvio.tv.ui.screens.player

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.core.tvlink.OnTvChapter
import com.nuvio.tv.core.tvlink.OnTvChoice
import com.nuvio.tv.core.tvlink.OnTvFilm
import com.nuvio.tv.core.tvlink.OnTvPerson
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.ui.util.languageCodeToName

/** What a connected phone shows about the film or episode, kept until something in it changes: the phone asks every second. */
internal class PlayerFilmForPhone(private val context: Context) {
    private var from: List<Any?>? = null
    private var made: OnTvFilm? = null

    /** Null when there is nothing to show. */
    fun of(ui: PlayerUiState): OnTvFilm? {
        val now = listOf(
            ui.castMembers, ui.chapters, ui.serverAudioTracks, ui.audioTracks, ui.selectedAudioTrackIndex, ui.serverSubtitleTracks, ui.subtitleTracks, ui.selectedSubtitleTrackIndex,
            ui.addonSubtitles, ui.selectedAddonSubtitle
        )
        if (now != from) {
            from = now
            made = make(ui, context.withAppLocale()).takeIf { it != OnTvFilm() }
        }
        return made
    }

    private fun make(ui: PlayerUiState, words: Context) = OnTvFilm(
        cast = ui.castMembers.filter { it.character !in CREW }.take(MOST).map { OnTvPerson(it.name, it.character, it.photo, it.tmdbId) },
        chapters = ui.chapters.take(MOST).mapIndexed { index, one -> OnTvChapter(one.title ?: words.getString(R.string.player_chapter_number, index + 1), one.startMs) },
        // One track is nothing to choose from.
        audio = audioTracks(ui).takeIf { it.size > 1 }.orEmpty().map { track ->
            val language = track.language?.takeIf { it.isNotBlank() && it != "und" }?.let(::languageCodeToName)
            OnTvChoice("${track.index}", track.name, listOfNotNull(language, track.codec).distinct().joinToString("  •  "), track.index == selectedAudio(ui))
        },
        subtitles = subtitles(ui, words),
    )

    private fun audioTracks(ui: PlayerUiState) = ui.serverAudioTracks.ifEmpty { ui.audioTracks }
    private fun selectedAudio(ui: PlayerUiState) = ui.serverAudioTracks.firstOrNull { it.isSelected }?.index ?: ui.selectedAudioTrackIndex

    /** As in the player's own list: the languages you prefer first, each with what the file has before what add-ons found. */
    private fun subtitles(ui: PlayerUiState, words: Context): List<OnTvChoice> {
        val style = ui.subtitleStyle
        val unknown = words.getString(R.string.subtitle_language_unknown)
        val tracks = ui.serverSubtitleTracks.ifEmpty { ui.subtitleTracks }
        val index = ui.serverSubtitleTracks.firstOrNull { it.isSelected }?.index ?: ui.selectedSubtitleTrackIndex
        val on = selectedSubtitleOptionId(tracks, index, ui.selectedAddonSubtitle)
        val languages = buildSubtitleLanguageRailItems(
            tracks, ui.addonSubtitles, style.preferredLanguage, style.secondaryPreferredLanguage, style.filtersToPreferredLanguages,
            selectedSubtitleLanguageKey(tracks, index, ui.selectedAddonSubtitle), words.getString(R.string.subtitle_none), unknown
        )
        if (languages.size < 2) return emptyList()
        val found = languages.flatMap { language ->
            buildSubtitleOptionRailItems(
                language.key, tracks, ui.addonSubtitles, ui.installedSubtitleAddonOrder, on, words.getString(R.string.subtitle_built_in), words.getString(R.string.sub_forced_lang), unknown
            ).take(MOST_IN_LANGUAGE).map { OnTvChoice(it.id, it.title, listOfNotNull(it.sourceLabel, it.meta?.take(MOST_LETTERS)).joinToString("  •  "), it.isSelected, language.label) }
        }
        return listOf(OnTvChoice(OFF, languages.first().label, on = on == null)) + found.take(MOST)
    }
}

/** What the phone chose. Nothing opens over the picture for it. */
internal fun PlayerViewModel.chooseFromPhone(audio: Boolean, id: String) {
    val ui = uiState.value
    when {
        audio -> id.toIntOrNull()?.let { onEvent(PlayerEvent.OnSelectAudioTrack(it)) }
        id == OFF -> { controller.disableSubtitlesByUser(); controller.rememberSecondSubtitleOff(true); controller.stopSecondAddonSubtitle() }
        id.startsWith(INTERNAL) -> id.removePrefix(INTERNAL).toIntOrNull()?.let(controller::selectInternalSubtitleByUser)
        else -> ui.addonSubtitles.firstOrNull { addonSubtitleOptionId(it) == id }?.let(controller::selectAddonSubtitleByUser)
    }
}

private const val OFF = "off"
private const val INTERNAL = "internal:"
private const val MOST = 60
private const val MOST_IN_LANGUAGE = 12
private const val MOST_LETTERS = 80
/** What an add-on calls people behind the camera, in the same list as the cast. */
private val CREW = setOf("Creator", "Director", "Writer")
