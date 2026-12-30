package com.nuvio.tv.thor

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.nuvio.tv.ui.screens.player.PlayerViewModel

/**
 * Nuvio Thor's own sections, started from one place: Daily Dose and Anime. It also keeps the player that is open,
 * for the bottom screen.
 *
 * Nuvio Launcher files call in here only: [start] (NuvioApplication), [attachPlayer] / [detachPlayer] (PlayerViewModel).
 */
object ThorHub {
    private val main = Handler(Looper.getMainLooper())
    private var app: Application? = null
    private var player: PlayerViewModel? = null

    fun start(application: Application) {
        if (app != null) return
        app = application
        com.nuvio.tv.thor.media.AnimeData.init(application)
        com.nuvio.tv.thor.dose.DoseData.init(application)
    }

    fun attachPlayer(viewModel: PlayerViewModel) { player = viewModel }

    fun detachPlayer(viewModel: PlayerViewModel) { if (player === viewModel) player = null }
}
