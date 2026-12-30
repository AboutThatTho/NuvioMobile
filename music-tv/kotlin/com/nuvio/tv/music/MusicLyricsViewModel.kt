/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicLyricsViewModel.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.bitchord.data.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MusicLyricsViewModel @Inject constructor(private val choices: MusicLyricsChoices) : ViewModel() {
    sealed interface State {
        data object Idle : State
        data object Loading : State
        /** [others]: more sources have lyrics for this song, for Try Another Source. */
        data class Ready(val lyrics: MusicLyricsRepository.Lyrics, val others: Boolean = false) : State
        data object Unavailable : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var loadedVideoId: String? = null
    private var found: List<MusicLyricsRepository.Lyrics> = emptyList()

    fun load(song: Song?) {
        if (song == null) {
            loadJob?.cancel()
            loadedVideoId = null
            _state.value = State.Idle
            return
        }
        if (song.videoId == loadedVideoId && _state.value is State.Ready) return
        loadedVideoId = song.videoId
        loadJob?.cancel()
        found = emptyList()
        loadJob = viewModelScope.launch {
            _state.value = State.Loading
            val chosen = choices.of(song.videoId)
            MusicLyricsRepository.search(song)
                .catch { emit(MusicLyricsRepository.Search(found, done = true)) }
                .collect { search ->
                    found = search.found
                    val lyrics = found.firstOrNull { it.source == chosen }
                        // The source picked for this song last time may still answer.
                        ?: found.firstOrNull().takeIf { chosen == null || search.done }
                    if (lyrics != null) _state.value = State.Ready(lyrics, others = search.done && found.size > 1)
                    else if (search.done) _state.value = State.Unavailable
                }
        }
    }

    /** The next source that has lyrics for this song, and after the last one the first again. Kept for this song. */
    fun tryAnotherSource() {
        val videoId = loadedVideoId ?: return
        val shown = (_state.value as? State.Ready)?.takeIf { it.others } ?: return
        val next = found[(found.indexOf(shown.lyrics) + 1) % found.size]
        choices.set(videoId, next.source.takeIf { next != found.first() })
        _state.value = shown.copy(lyrics = next)
    }
}
