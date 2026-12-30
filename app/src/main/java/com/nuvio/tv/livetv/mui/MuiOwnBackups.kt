package com.nuvio.tv.livetv.mui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.BackupCandidate
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.backupChoices
import com.nuvio.tv.livetv.ui.backupsFor
import com.nuvio.tv.livetv.ui.changeBackups
import com.nuvio.tv.livetv.ui.channelByKey

/**
 * Backup Channels for one channel: the ones you added, the ones found by name, and the matches you
 * said are wrong. Selecting one takes it out or puts it back; Add Backup Channel looks through every playlist.
 */
@Composable
internal fun MuiOwnBackups(vm: LiveTvViewModel, channel: LiveChannel, onClose: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var changes by remember { mutableStateOf(0) }
    val playlists by vm.playlistNames.collectAsState()
    if (picking) {
        MuiBackupPicker(vm, channel, playlists, onBack = { picking = false }) { pick ->
            vm.changeBackups({ it.withAdded(channel.key, pick.key) }) { changes++; picking = false }
        }
        return
    }
    val own = remember(changes) { vm.hooks.ownBackups }
    val found = remember(changes, channel.key) { vm.backupsFor(channel).filter { it.key != channel.key } }
    val addedKeys = own.addedTo(channel.key).toSet()
    fun where(c: LiveChannel) = listOf(playlists[c.sourceId] ?: c.sourceName, c.group).filter { it.isNotBlank() }.joinToString("  ·  ")
    val removeHint = stringResource(R.string.own_backups_remove)
    val wrongHint = stringResource(R.string.own_backups_wrong)
    val restoreHint = stringResource(R.string.own_backups_restore)
    fun row(c: LiveChannel, what: String, onClick: () -> Unit) =
        MuiItem(c.name, hint = listOf(where(c), what).filter { it.isNotBlank() }.joinToString("  ·  "), onClick = onClick)
    MuiMenu(
        title = stringResource(R.string.own_backups_title),
        subtitle = channel.name,
        onClose = onClose,
        wide = true,
        items = buildList {
            add(MuiItem(stringResource(R.string.own_backups_add)) { picking = true })
            val added = found.filter { it.key in addedKeys }
            val automatic = found.filter { it.key !in addedKeys }
            val wrong = own.notSameAs(channel.key).mapNotNull(vm::channelByKey)
            if (added.isNotEmpty()) add(MuiItem(stringResource(R.string.own_backups_added), header = true))
            added.forEach { c -> add(row(c, removeHint) { vm.changeBackups({ it.without(channel.key, c.key) }) { changes++ } }) }
            if (automatic.isNotEmpty()) add(MuiItem(stringResource(R.string.own_backups_automatic), header = true))
            automatic.forEach { c -> add(row(c, wrongHint) { vm.changeBackups({ it.withNotSame(channel.key, c.key) }) { changes++ } }) }
            if (wrong.isNotEmpty()) add(MuiItem(stringResource(R.string.own_backups_not_same), header = true))
            wrong.forEach { c -> add(row(c, restoreHint) { vm.changeBackups({ it.without(channel.key, c.key) }) { changes++ } }) }
        },
    )
}

/** Every playlist's channels, closest names first; Search narrows them down. */
@Composable
private fun MuiBackupPicker(
    vm: LiveTvViewModel, channel: LiveChannel, playlists: Map<String, String>, onBack: () -> Unit, onPick: (LiveChannel) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val choices by produceState<List<BackupCandidate>?>(null, channel.key, query) {
        value = null
        value = vm.backupChoices(channel, query, playlists)
    }
    if (asking) {
        MuiTextPrompt(
            title = stringResource(R.string.own_backups_add), search = true,
            initial = query,
            hint = stringResource(R.string.own_backups_search_hint),
            onDone = { query = it.trim(); asking = false },
            onClose = { asking = false },
        )
        return
    }
    val list = choices
    MuiMenu(
        title = stringResource(R.string.own_backups_add),
        subtitle = channel.name,
        onClose = onBack,
        wide = true,
        focusIndex = if (list.isNullOrEmpty()) 0 else 1,
        focusKey = list,
        items = buildList {
            add(MuiItem(stringResource(R.string.nav_search), hint = query.ifBlank { null }) { asking = true })
            if (list == null) add(MuiItem(stringResource(R.string.own_backups_looking), header = true))
            else if (list.isEmpty()) add(MuiItem(stringResource(R.string.own_backups_none), header = true))
            list.orEmpty().forEach { c ->
                val from = listOf(playlists[c.channel.sourceId] ?: c.channel.sourceName, c.channel.group).filter { it.isNotBlank() }.joinToString("  ·  ")
                add(MuiItem(c.channel.name, hint = from.ifBlank { null }, logo = c.channel.logo) { onPick(c.channel) })
            }
        },
    )
}
