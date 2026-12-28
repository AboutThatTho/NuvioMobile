package com.nuvio.tv.livetv.ui

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.livetv.data.changeOwnBackups
import com.nuvio.tv.livetv.model.BackupOrder
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.OwnBackups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun LiveTvViewModel.changeBackups(change: (OwnBackups) -> OwnBackups, onDone: () -> Unit = {}) {
    viewModelScope.launch {
        hooks.ownBackups = prefs.changeOwnBackups(change)
        onDone()
    }
}

/** A channel to pick as a backup, and how close its name is (1 = the same). */
internal class BackupCandidate(val channel: LiveChannel, val closeness: Float)

/**
 * Every channel that could be added as a backup for [ch], closest names first. [query]: only
 * those with all its words in their name, group or playlist. Without one, only names with something in common.
 */
internal suspend fun LiveTvViewModel.backupChoices(ch: LiveChannel, query: String, playlists: Map<String, String>): List<BackupCandidate> {
    val taken = backupsFor(ch).mapTo(HashSet()) { ChannelPlacement.baseKeyOf(it.key) } + ChannelPlacement.baseKeyOf(ch.key)
    val all = repository.guideChannels.value
    return withContext(Dispatchers.Default) {
        rankBackupChoices(ch.name, query, all.filter { it.key !in taken && !BackupOrder.isAddon(it) && canOfferAsBackup(it) },
            { playlists[it.sourceId] ?: it.sourceName }) { ensureActive() }
            .map { BackupCandidate(channelByKey(it.channel.key) ?: it.channel, it.closeness) }
    }
}

internal const val BACKUP_CHOICES_SHOWN = 200

internal fun rankBackupChoices(
    name: String, query: String, channels: List<LiveChannel>, playlist: (LiveChannel) -> String, checkpoint: () -> Unit = {},
): List<BackupCandidate> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    val normalize = backupNameNormalizer()
    val wanted = pairsOf(normalize(name))
    var seen = 0
    return channels.asSequence()
        .onEach { if (seen++ % 512 == 0) checkpoint() }
        .filter { c -> words.isEmpty() || "${c.name} ${c.group} ${playlist(c)}".lowercase().let { text -> words.all { it in text } } }
        .map { BackupCandidate(it, closeness(wanted, pairsOf(normalize(it.name)))) }
        .filter { words.isNotEmpty() || it.closeness >= 0.3f }
        .sortedWith(compareByDescending<BackupCandidate> { it.closeness }.thenBy { it.channel.name.lowercase() })
        .take(BACKUP_CHOICES_SHOWN)
        .toList()
}

private fun pairsOf(name: String): Set<String> = if (name.length < 2) setOf(name) else name.windowed(2).toHashSet()

private fun closeness(a: Set<String>, b: Set<String>): Float =
    if (a.isEmpty() || b.isEmpty()) 0f else 2f * a.count { it in b } / (a.size + b.size)
