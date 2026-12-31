package com.nuvio.tv.thor

import android.app.Application
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Nuvio Thor's own parts, started from one place: Daily Dose, Anime, and the second screen's data. It also keeps the
 * player and Live TV that are open, for the bottom screen.
 *
 * Nuvio Launcher files call in here only: [start] (NuvioApplication), [attachPlayer] / [detachPlayer] (PlayerViewModel),
 * [attachLive] / [detachLive] (LiveTvViewModel).
 */
object ThorHub {
    private var app: Application? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _player = kotlinx.coroutines.flow.MutableStateFlow<PlayerViewModel?>(null)
    /** The film or episode player that is open, if one is (the bottom screen's remote follows it). */
    val player: kotlinx.coroutines.flow.StateFlow<PlayerViewModel?> = _player

    fun start(application: Application) {
        if (app != null) return
        app = application
        com.nuvio.tv.thor.media.AnimeData.init(application)
        com.nuvio.tv.thor.dose.DoseData.init(application)
        com.nuvio.tv.thor.ds.ThorData.init(application)
        com.nuvio.tv.thor.ds.DualScreenSettings.initialize(application)
        com.nuvio.tv.thor.ds.LiveShim.start(application, scope)
    }

    private val _live = kotlinx.coroutines.flow.MutableStateFlow<com.nuvio.tv.livetv.ui.LiveTvViewModel?>(null)
    /** Live TV, while its guide or player is open. */
    val live: kotlinx.coroutines.flow.StateFlow<com.nuvio.tv.livetv.ui.LiveTvViewModel?> = _live

    fun attachLive(viewModel: com.nuvio.tv.livetv.ui.LiveTvViewModel) {
        _live.value = viewModel
        com.nuvio.tv.thor.ds.LiveBridge.attach(viewModel)
    }

    fun detachLive(viewModel: com.nuvio.tv.livetv.ui.LiveTvViewModel) {
        com.nuvio.tv.thor.ds.LiveBridge.detach(viewModel)
        if (_live.value === viewModel) _live.value = null
    }

    fun attachPlayer(viewModel: PlayerViewModel) {
        _player.value = viewModel
        com.nuvio.tv.thor.ds.PlayerBridge.attach(viewModel)
    }

    fun detachPlayer(viewModel: PlayerViewModel) {
        com.nuvio.tv.thor.ds.PlayerBridge.detach(viewModel)
        if (_player.value !== viewModel) return
        _player.value = null
    }

    /** The watch party this Thor is in, if any. */
    fun party(): com.nuvio.tv.core.party.ActiveParty? =
        com.nuvio.tv.thor.ds.ThorData.deps()?.partyRepository()?.state?.value?.party

    fun inParty(): Boolean = party() != null
}
