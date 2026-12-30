package com.nuvio.tv.music

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * Music's player as Android's own media controls see it (the notification shade, the lock screen, headphones). The
 * player holds one song at a time, so by itself it offers no Next there; these go through Music's queue. [buttons]: what
 * there is to move to, which for a nuTube video carried on as sound depends on what follows it.
 */
@UnstableApi
internal class MusicSessionPlayer(
    player: Player,
    private val buttons: () -> LockScreenButtons,
    private val next: () -> Unit,
    private val previous: () -> Unit
) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands {
        val now = buttons()
        return super.getAvailableCommands().buildUpon()
            .apply { if (now.next) addAll(*NEXT) else removeAll(*NEXT) }
            .apply { if (now.previous) addAll(*PREVIOUS) else removeAll(*PREVIOUS) }
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun seekToNext() = next()
    override fun seekToNextMediaItem() = next()
    override fun seekToPrevious() = previous()
    override fun seekToPreviousMediaItem() = previous()

    private companion object {
        val NEXT = intArrayOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        val PREVIOUS = intArrayOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
    }
}
