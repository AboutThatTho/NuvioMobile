package com.nuvio.tv.music

import android.content.Context
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.ListenableFuture
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.radioLiked
import com.nuvio.tv.youtube.NuTubeBackground
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What Android's own player (lock screen, notification shade) offers besides Play and the seek bar. [shuffle] and
 * [liked] are how those buttons stand, or null without the button: they are a phone's.
 */
internal data class LockScreenButtons(
    val previous: Boolean = true,
    val next: Boolean = true,
    val shuffle: Boolean? = null,
    val liked: Boolean? = null
) {
    companion object {
        const val SHUFFLE = "com.nuvio.tv.music.SHUFFLE"
        const val LIKE = "com.nuvio.tv.music.LIKE"

        /** The buttons for what [state] plays. */
        fun of(state: MusicPlayerStore.State, music: MusicRuntime): LockScreenButtons {
            val phone = MobileMode.phoneDevice
            val song = state.song
            return when {
                NuTubeBackground.owns(song) -> LockScreenButtons(previous = phone, next = phone && NuTubeBackground.upcoming.value != null)
                !phone || song == null -> LockScreenButtons()
                RadioStation.isRadio(song) -> LockScreenButtons(liked = radioLiked(song, RadioSongLike.onAir.value, music.musicLibrary.liked.value))
                else -> LockScreenButtons(
                    shuffle = state.shuffle,
                    liked = music.musicLibrary.isLiked(song.videoId) || music.musicAccountRepository.liked.value.any { it.videoId == song.videoId }
                )
            }
        }

        /** [of], as it changes. */
        fun follow(music: MusicRuntime): Flow<LockScreenButtons> {
            val state = music.musicPlayer.state
            val nuTube = combine(NuTubeBackground.videoId, NuTubeBackground.upcoming) { id, next -> id to next?.videoId }
            val songs = state.map { listOf(it.song?.videoId, it.shuffle) }.distinctUntilChanged()
            return combine(songs, music.musicLibrary.liked, music.musicAccountRepository.liked, RadioSongLike.onAir, nuTube) { _, _, _, _, _ ->
                of(state.value, music)
            }.distinctUntilChanged()
        }
    }
}

/** Shuffle and Like for [session], as Media3 hands them to Android. */
@UnstableApi
internal fun LockScreenButtons.forSession(context: Context): List<CommandButton> {
    val text = context.withAppLocale()
    return listOfNotNull(
        shuffle?.let { on ->
            CommandButton.Builder(if (on) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(text.getString(if (on) R.string.music_p2_shuffle_on else R.string.music_p2_shuffle))
                .setSessionCommand(SessionCommand(LockScreenButtons.SHUFFLE, Bundle.EMPTY))
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build()
        },
        liked?.let { on ->
            CommandButton.Builder(if (on) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(text.getString(if (on) R.string.music_p2_liked else R.string.music_p2_like))
                .setSessionCommand(SessionCommand(LockScreenButtons.LIKE, Bundle.EMPTY))
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build()
        }
    )
}

/** Media3 only shows a session's own buttons on Android's player once the app has connected to it as that player. */
@UnstableApi
internal fun connectLockScreen(context: Context, session: MediaSession): ListenableFuture<MediaController> =
    MediaController.Builder(context, session.token)
        .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
        .buildAsync()
