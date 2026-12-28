package com.nuvio.tv.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Whether the song [id] is in Liked Songs: liked here, or on the YouTube account. */
@Composable
internal fun MusicRuntime.rememberLiked(id: String?): Boolean {
    val here by musicLibrary.liked.collectAsState()
    val account by musicAccountRepository.liked.collectAsState()
    return remember(id, here, account) { id != null && (here.any { it.videoId == id } || account.any { it.videoId == id }) }
}

internal object MusicLikes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Adds [picked] to Liked Songs or takes it out, in the library and on the account or server it comes from. */
    fun toggle(picked: Song) {
        val music = MusicRuntime.current ?: return
        val song = music.musicSpotify.known(picked)
        val onAccount = music.musicAccountRepository.liked.value.any { it.videoId == song.videoId }
        // Liked on the YouTube account only: it is in Liked Songs too, so this takes it out.
        val likedNow = if (onAccount && !music.musicLibrary.isLiked(song.videoId)) false else music.musicLibrary.toggleLike(song)
        when {
            song.videoId.startsWith("navidrome:") -> scope.launch { music.musicNavidrome.setStarred(song, likedNow) }
            // One that plays from its download is still the account's song.
            song.localUri.isNullOrBlank() || onAccount -> onAccounts(music, song.copy(localUri = null), likedNow)
        }
    }

    /** Tells the YouTube and Spotify accounts that [song] was liked here, or no longer is. */
    fun onAccounts(music: MusicRuntime, song: Song, liked: Boolean) {
        if (!song.isUnmatchedSpotify) music.musicAccountRepository.syncLike(song, liked)
        else if (music.musicAccountRepository.isSignedIn()) scope.launch {
            // YouTube only knows its own song.
            val match = try { music.musicSpotify.matched(song) } catch (_: SearchFailed) { null }
            match?.let { music.musicAccountRepository.syncLike(it, liked) }
        }
        music.musicSpotify.likeChanged(song, liked)
    }
}
