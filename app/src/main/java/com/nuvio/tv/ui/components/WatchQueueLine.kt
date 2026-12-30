package com.nuvio.tv.ui.components

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.mobile.PhoneTvLink

/** The queue of films and shows: this device's, or on a phone connected to a TV, the TV's. */
@Composable
internal fun rememberWatchQueue(): List<QueuedTitle> {
    val here by WatchQueue.items.collectAsStateWithLifecycle()
    val tv by PhoneTvLink.state.collectAsStateWithLifecycle()
    return if (tv.connected) tv.now.queue else here
}

/** "Add to Queue" for [title], or "Remove from Queue" while it (or, for a show, an episode of it) waits there; and what it does. */
@Composable
internal fun rememberQueueAction(title: QueuedTitle): Pair<String, () -> Unit> {
    val context = LocalContext.current
    val added = stringResource(R.string.nutube_queue_added)
    val waiting = rememberWatchQueue().filter { if (title.videoId == null) it.id == title.id else it.key == title.key }
    return if (waiting.isEmpty()) stringResource(R.string.nutube_queue_add) to {
        WatchQueue.add(title)
        Toast.makeText(context, added, Toast.LENGTH_SHORT).show()
    } else stringResource(R.string.nutube_queue_remove) to { waiting.forEach(WatchQueue::remove) }
}

/** The queue's row in a film's or show's menu; none for what the queue can't hold (null). */
@Composable
internal fun WatchQueueLine(title: QueuedTitle?, onDone: () -> Unit) {
    val (label, act) = rememberQueueAction(title ?: return)
    NuvioMenuRow(label, onClick = { act(); onDone() })
}
