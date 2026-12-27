package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal object MusicLikes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Adds [picked] to Liked Songs or takes it out, in the library and on the account or server it comes from. */
    fun toggle(picked: Song) {
        val music = MusicRuntime.current ?: return
        val song = music.musicSpotify.known(picked)
        val likedNow = music.musicLibrary.toggleLike(song)
        when {
            song.videoId.startsWith("navidrome:") -> scope.launch { music.musicNavidrome.setStarred(song, likedNow) }
            song.localUri.isNullOrBlank() -> onAccounts(music, song, likedNow)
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
