package com.nuvio.tv.thor.ds

import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/*
 * Nuvio Launcher's Live TV, in the shapes the ported second-screen code reads (it was written for the old Nuvio Thor
 * app's Live TV): the groups with their channels, the guide, and the clock. Fed from Live TV's own view model while
 * Live TV is open ([LiveShim.follow]); empty otherwise.
 */

internal object LiveTvClock {
    fun nowMs(): Long = System.currentTimeMillis()
}

internal data class LiveGroup(val id: String, val title: String, val locked: Boolean = false)

internal data class LiveGroupSection(val group: LiveGroup, val channels: List<LiveChannel>)

internal data class LiveListState(
    val sections: List<LiveGroupSection> = emptyList(),
    val visible: List<LiveChannel> = emptyList(),
    /** The viewer's favorite channels, in their order (for the home screen). */
    val favorites: List<LiveChannel> = emptyList(),
)

internal object LiveTvViewState {
    internal val mutableList = MutableStateFlow(LiveListState())
    val list: StateFlow<LiveListState> = mutableList.asStateFlow()
}

internal object LiveTvRepository {
    internal val mutablePrograms = MutableStateFlow<Map<String, List<EpgProgram>>>(emptyMap())
    val programs: StateFlow<Map<String, List<EpgProgram>>> = mutablePrograms.asStateFlow()

    /** The guide for [keys] (what Live TV has loaded; the window is ignored). */
    fun programsIn(keys: List<String>, @Suppress("UNUSED_PARAMETER") from: Long, @Suppress("UNUSED_PARAMETER") to: Long): Map<String, List<EpgProgram>> {
        val all = programs.value
        return keys.mapNotNull { key -> all[key]?.let { key to it } }.toMap()
    }
}

internal object LiveShim {
    private var job: Job? = null
    private var homeJob: Job? = null

    /** From app start: the favorite channels and the guide, for the home screen's Favorite channels. */
    fun start(app: android.content.Context, scope: CoroutineScope) {
        if (homeJob != null) return
        val deps = runCatching { dagger.hilt.android.EntryPointAccessors.fromApplication(app, ThorDsDeps::class.java) }.getOrNull() ?: return
        val repo = deps.liveTvRepository()
        homeJob = scope.launch {
            combine(repo.channels, deps.liveTvPreferences().userState) { channels, user ->
                val byKey = channels.associateBy { it.key }
                user.favorites.mapNotNull { byKey[it] }
            }.collect { favorites -> LiveTvViewState.mutableList.value = LiveTvViewState.mutableList.value.copy(favorites = favorites) }
        }
        scope.launch {
            repo.programs.collect { programs -> if (job == null) LiveTvRepository.mutablePrograms.value = programs }
        }
    }

    /** Live TV opened: mirror its groups, channels and guide until [stop]. */
    fun follow(vm: LiveTvViewModel, scope: CoroutineScope) {
        job?.cancel()
        job = scope.launch {
            combine(vm.uiState, vm.programs) { ui, programs -> ui to programs }.collect { (ui, programs) ->
                val visible = ui.allRows?.channels ?: ui.allVisibleChannels
                val sections = ui.groups
                    .filter { it.id != ChannelGroup.ALL && !it.special }
                    .map { g -> LiveGroupSection(LiveGroup(g.id, g.title), visible.filter { it.groupId == g.id }) }
                    .filter { it.channels.isNotEmpty() }
                LiveTvViewState.mutableList.value = LiveTvViewState.mutableList.value.copy(
                    sections = listOf(LiveGroupSection(LiveGroup(ChannelGroup.ALL, "All channels"), visible)) + sections,
                    visible = visible,
                )
                LiveTvRepository.mutablePrograms.value = programs
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        LiveTvViewState.mutableList.value = LiveListState(favorites = LiveTvViewState.mutableList.value.favorites)
    }
}
