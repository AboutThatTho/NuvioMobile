package com.nuvio.tv.livetv.mui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.rememberLiveBell
import com.nuvio.tv.livetv.data.CatchupUrlBuilder
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.NuvioTitle
import com.nuvio.tv.livetv.ui.canFixMatch
import com.nuvio.tv.livetv.ui.canWatchFromStart
import com.nuvio.tv.livetv.ui.findInNuvio
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.isSeries
import com.nuvio.tv.livetv.ui.playCatchup
import com.nuvio.tv.livetv.ui.preferredEnglishEventTitle
import com.nuvio.tv.livetv.ui.rememberGuideDayLabels
import com.nuvio.tv.livetv.ui.titleMarks
import com.nuvio.tv.livetv.ui.toggleRecording
import com.nuvio.tv.livetv.ui.toggleReminder
import com.nuvio.tv.livetv.ui.toggleScheduled
import com.nuvio.tv.livetv.ui.toggleSeries
import com.nuvio.tv.livetv.ui.watchFromStart

/** What recording [p] would do now: stop the recording that runs, cancel one that is set, or record it. */
internal enum class ShowRecording(val label: Int) {
    RUNNING(R.string.livetv_backups_stop_recording), SET(R.string.livetv_backups_cancel_recording), NONE(R.string.livetv_backups_record);

    companion object {
        fun of(live: Boolean, channelRecording: Boolean, scheduled: Boolean): ShowRecording = when {
            live && channelRecording -> RUNNING
            scheduled -> SET
            else -> NONE
        }
    }
}

internal fun LiveTvViewModel.showRecording(channel: LiveChannel, p: EpgProgram, now: Long): ShowRecording =
    ShowRecording.of(p.isLive(now), recorder.activeFor(channel.key) != null, scheduler.isScheduled(channel.key, p))

/** Records [p], or stops or cancels its recording: what [showRecording]'s label says. */
internal fun LiveTvViewModel.toggleShowRecording(channel: LiveChannel, p: EpgProgram, now: Long) {
    if (showRecording(channel, p, now) == ShowRecording.RUNNING) toggleRecording(channel) { LiveTvNotice.show(it) } else toggleScheduled(channel, p)
}

/** Whether "Remind me" is set for [p]. Reminders are kept on the original channel, also when [channel] is a copy in a group. */
internal fun LiveTvViewModel.isReminded(channel: LiveChannel, p: EpgProgram): Boolean {
    val base = ChannelPlacement.baseKeyOf(channel.key)
    return userState.value.reminders.any { it.channelKey == base && it.startMs == p.startMs }
}

/** A listing with a name of its own: not made from the channel's name, and not "No information". */
internal fun EpgProgram.isNamed(): Boolean = channelNameSchedule == null && !LiveTvRepository.isPlaceholderTitle(title)

/**
 * The Record rows of [p]: one that opens [MuiRecordMenu] ([onChoose]) while nothing is set. Once it records or will, that
 * can be stopped right here, with the series beside it.
 */
@Composable
internal fun recordItems(vm: LiveTvViewModel, channel: LiveChannel, p: EpgProgram, now: Long, onChoose: () -> Unit, onDone: () -> Unit): List<MuiItem> {
    val state = vm.showRecording(channel, p, now)
    val series = vm.isSeries(channel, p)
    return buildList {
        val open = MuiItem(stringResource(if (state == ShowRecording.NONE) R.string.mui_record else R.string.mui7_record_series)) { onChoose() }
        if (state != ShowRecording.NONE && p.stopMs > now) add(MuiItem(stringResource(state.label)) { onDone(); vm.toggleShowRecording(channel, p, now) })
        if (series) {
            if (state == ShowRecording.NONE && p.stopMs > now) add(MuiItem(stringResource(R.string.mui_record)) { onDone(); vm.toggleShowRecording(channel, p, now) })
            add(MuiItem(stringResource(R.string.mui7_stop_series)) { onDone(); LiveTvNotice.show(vm.toggleSeries(channel, p)) })
        } else {
            add(open)
        }
    }
}

/** Record: this show, every episode, or the new ones only. */
@Composable
internal fun MuiRecordMenu(vm: LiveTvViewModel, channel: LiveChannel, p: EpgProgram, now: Long, onBack: () -> Unit, onDone: () -> Unit) {
    MuiMenu(
        title = stringResource(R.string.mui_record),
        subtitle = titleMarks(p.title).title,
        onClose = onBack,
        items = buildList {
            if (p.stopMs > now && vm.showRecording(channel, p, now) == ShowRecording.NONE) {
                add(MuiItem(stringResource(R.string.iptv_gx_h_this_show)) { onDone(); vm.toggleShowRecording(channel, p, now) })
            }
            add(MuiItem(stringResource(R.string.mui7_record_series)) { onDone(); LiveTvNotice.show(vm.toggleSeries(channel, p)) })
            add(MuiItem(stringResource(R.string.mui7_record_new_only)) { onDone(); LiveTvNotice.show(vm.toggleSeries(channel, p, newOnly = true)) })
        },
    )
}

/**
 * A show's menu in the guide (hold OK, or OK on a show that isn't on now and can't be replayed): only what is about the
 * show; the channel's own actions are under Channel options. Drawn by the Live TV screen over everything (drawn inside
 * the guide it had no room and was invisible, while still holding the remote).
 */
@Composable
internal fun MuiGuideShowMenu(
    vm: LiveTvViewModel,
    ch: LiveChannel,
    p: EpgProgram?,
    now: Long,
    use24h: Boolean,
    onWatch: (LiveChannel) -> Unit,
    onWatchArchive: () -> Unit,
    onChannelMenu: (LiveChannel) -> Unit,
    onProgramInfo: (EpgProgram) -> Unit,
    onFixMatch: (EpgProgram) -> Unit,
    onFindInNuvio: (String) -> Unit,
    onOpenNuvioTitle: (NuvioTitle) -> Unit,
    onClose: () -> Unit,
    /** Closes this menu because another pop-up is opening in its place: that pop-up takes the highlight, not the guide behind. */
    onHandOff: () -> Unit = onClose,
) {
    var choosingRecording by remember { mutableStateOf(false) }
    if (choosingRecording && p != null) {
        MuiRecordMenu(vm, ch, p, now, onBack = { choosingRecording = false }, onDone = onClose)
        return
    }
    val replayUnavailable = stringResource(R.string.mui_guide_replay_unavailable)
    // A block made from the channel's name has no real listing behind it: no replay, recording or reminder.
    val real = p?.channelNameSchedule == null
    val named = p?.takeIf { it.isNamed() }
    // The Calendar's bell: follow this show, or put this movie's airing on the Calendar.
    val bell = rememberLiveBell(named, ch)
    val dayLabels = rememberGuideDayLabels()
    MuiMenu(
        title = p?.let { titleMarks(if (vm.guidePresentation.value.let { pr -> ch.key in pr.eventLabels || ChannelPlacement.baseKeyOf(ch.key) in pr.eventLabels }) it.preferredEnglishEventTitle() ?: it.title else it.title).title } ?: ch.name,
        // The day in front of the time for a show on another day ("Tue 8:00 PM – 9:00 PM"), as in the classic guide.
        subtitle = p?.let { "${ch.name} · ${dayLabels.dayClock(it.startMs, now, use24h)} – ${formatClock(it.stopMs, use24h)}" } ?: ch.name,
        onClose = onClose,
        items = buildList {
            if (p == null || p.isLive(now)) add(MuiItem(stringResource(R.string.mui_watch_now)) { onClose(); onWatch(ch) })
            if (p != null && real && p.startMs < now &&
                (vm.canWatchFromStart(ch) || (p.stopMs <= now && ch.catchup != null && CatchupUrlBuilder.isAvailable(ch, p, now)))
            ) {
                add(MuiItem(stringResource(R.string.mui_watch_from_the_start)) {
                    onClose()
                    val ok = if (p.isLive(now)) vm.watchFromStart(ch) else vm.playCatchup(ch, p)
                    if (ok) onWatchArchive() else LiveTvNotice.show(replayUnavailable)
                })
            }
            if (p != null && real) {
                if (named != null) {
                    addAll(recordItems(vm, ch, p, now, onChoose = { choosingRecording = true }, onDone = onClose))
                } else if (p.stopMs > now) {
                    add(MuiItem(stringResource(vm.showRecording(ch, p, now).label)) { onClose(); vm.toggleShowRecording(ch, p, now) })
                }
                if (p.startMs > now) add(MuiItem(stringResource(if (vm.isReminded(ch, p)) R.string.iptv_guide_cancel_reminder else R.string.mui_remind_me)) {
                    onClose(); vm.toggleReminder(ch, p)
                })
                bell?.let { b -> add(MuiItem(b.label, hint = b.value, selected = b.on) { onClose(); b.toggle() }) }
            }
            if (p != null) add(MuiItem(stringResource(R.string.iptv_guide_program_info)) { onHandOff(); onProgramInfo(p) })
            if (named != null) {
                add(MuiItem(stringResource(R.string.mui7_find_nuvio)) { onClose(); vm.findInNuvio(named, ch, onTitle = onOpenNuvioTitle, onSearch = onFindInNuvio) })
                if (vm.canFixMatch(named, ch)) add(MuiItem(stringResource(R.string.iptv_od_fix_match)) { onHandOff(); onFixMatch(named) })
            }
            add(MuiItem(stringResource(R.string.mui_channel_options)) { onHandOff(); onChannelMenu(ch) })
        },
    )
}
