package com.nuvio.tv.music

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.livetv.ui.plainError
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MusicGeminiUiState(
    val profileId: Int = -1,
    val configured: Boolean = false,
    val enabled: Boolean = true,
    val model: String = GeminiSettings.DEFAULT_MODEL,
    val shareTopArtists: Boolean = true,
    val shareLiked: Boolean = true,
    val shareRecents: Boolean = true,
    val sharePlaylists: Boolean = true,
    val generating: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val tracks: List<Song> = emptyList(),
    val albums: List<MusicCuratedMix> = emptyList(),
    val lastGeneratedAtMs: Long = 0L,
)

@HiltViewModel
class MusicGeminiViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val keyStore: GeminiKeyStore,
) : ViewModel() {
    private val _state = MutableStateFlow(MusicGeminiUiState())
    val state: StateFlow<MusicGeminiUiState> = _state.asStateFlow()

    private var generateJob: Job? = null

    init {
        MusicPlayer.init(context)
        MusicGeminiSettings.init(context)
        viewModelScope.launch {
            profileManager.activeProfileId.collectLatest { profileId -> load(profileId) }
        }
    }

    private fun load(profileId: Int) {
        MusicGeminiSettings.init(context)
        val settings = MusicGeminiSettings.load(profileId)
        val cached = MusicGeminiCache.load(context, profileId)
        _state.value = MusicGeminiUiState(
            profileId = profileId,
            configured = keyStore.read(profileId) != null,
            enabled = settings.enabled,
            model = settings.model,
            shareTopArtists = settings.shareTopArtists,
            shareLiked = settings.shareLiked,
            shareRecents = settings.shareRecents,
            sharePlaylists = settings.sharePlaylists,
            tracks = cached?.tracks.orEmpty(),
            albums = cached?.albums.orEmpty(),
            lastGeneratedAtMs = settings.lastGeneratedAtMs,
        )
    }

    fun saveKey(key: String) {
        val profileId = currentProfileId() ?: return
        if (key.isBlank()) {
            _state.value = _state.value.copy(error = text(R.string.music_gemini_paste_first))
            return
        }
        keyStore.write(profileId, key)
        _state.value = _state.value.copy(configured = true, error = null, notice = text(R.string.music_gemini_key_saved))
    }

    fun removeKey() {
        val profileId = currentProfileId() ?: return
        keyStore.write(profileId, null)
        MusicGeminiCache.clear(context, profileId)
        _state.value = _state.value.copy(
            configured = false,
            tracks = emptyList(),
            albums = emptyList(),
            error = null,
            notice = text(R.string.music_gemini_key_removed),
        )
    }

    fun setEnabled(enabled: Boolean) {
        val profileId = currentProfileId() ?: return
        MusicGeminiSettings.update(profileId) { it.copy(enabled = enabled) }
        _state.value = _state.value.copy(enabled = enabled)
        if (enabled && _state.value.tracks.isEmpty() && _state.value.albums.isEmpty() &&
            _state.value.configured
        ) {
            generate()
        }
    }

    fun setModel(model: String) {
        val profileId = currentProfileId() ?: return
        MusicGeminiSettings.update(profileId) { it.copy(model = model) }
        _state.value = _state.value.copy(model = model)
    }

    fun setShareTopArtists(value: Boolean) = updateShare { it.copy(shareTopArtists = value) }
    fun setShareLiked(value: Boolean) = updateShare { it.copy(shareLiked = value) }
    fun setShareRecents(value: Boolean) = updateShare { it.copy(shareRecents = value) }
    fun setSharePlaylists(value: Boolean) = updateShare { it.copy(sharePlaylists = value) }

    private fun updateShare(change: (GeminiSettings) -> GeminiSettings) {
        val profileId = currentProfileId() ?: return
        val next = MusicGeminiSettings.update(profileId, change)
        _state.value = _state.value.copy(
            shareTopArtists = next.shareTopArtists,
            shareLiked = next.shareLiked,
            shareRecents = next.shareRecents,
            sharePlaylists = next.sharePlaylists,
        )
    }

    fun generate() {
        if (_state.value.generating) return
        val profileId = currentProfileId() ?: return
        val key = keyStore.read(profileId)
        if (key.isNullOrBlank()) {
            _state.value = _state.value.copy(error = text(R.string.music_gemini_add_first))
            return
        }
        val settings = MusicGeminiSettings.load(profileId)
        generateJob?.cancel()
        generateJob = viewModelScope.launch {
            _state.value = _state.value.copy(generating = true, error = null, notice = null)
            val result = withContext(Dispatchers.IO) {
                MusicGeminiRepository.generate(key, settings)
            }
            result.fold(
                onSuccess = { picks ->
                    MusicGeminiCache.save(context, profileId, picks)
                    MusicGeminiSettings.markGenerated(profileId, "")
                    _state.value = _state.value.copy(
                        generating = false,
                        tracks = picks.tracks,
                        albums = picks.albums,
                        lastGeneratedAtMs = System.currentTimeMillis(),
                        notice = when {
                            picks.tracks.isEmpty() && picks.albums.isEmpty() ->
                                text(R.string.music_gemini_nothing_playable)
                            picks.unmatched > 0 ->
                                context.withAppLocale().resources.getQuantityString(
                                    R.plurals.music_gemini_ready_unmatched,
                                    picks.tracks.size + picks.albums.size,
                                    picks.tracks.size + picks.albums.size,
                                    picks.unmatched
                                )
                            else -> text(R.string.music_gemini_updated)
                        },
                    )
                },
                onFailure = { error ->
                    _state.value = _state.value.copy(
                        generating = false,
                        error = plainError(context, error, text(R.string.music_gemini_failed)),
                    )
                },
            )
        }
    }

    fun clearSuggestions() {
        val profileId = currentProfileId() ?: return
        MusicGeminiCache.clear(context, profileId)
        _state.value = _state.value.copy(tracks = emptyList(), albums = emptyList(), notice = text(R.string.music_gemini_cleared))
    }

    private fun text(@StringRes id: Int): String = context.withAppLocale().getString(id)

    private fun currentProfileId(): Int? =
        profileManager.activeProfileId.value.takeIf { it > 0 }
}
