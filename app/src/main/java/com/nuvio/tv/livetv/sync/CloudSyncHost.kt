package com.nuvio.tv.livetv.sync

import com.nuvio.tv.R
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.ui.components.PromoChoice
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CloudSyncEntryPoint {
    fun cloudSync(): LiveTvCloudSync
}

/**
 * Starts Setup Sync when the app opens (so it reacts to a sign-in right away, from any
 * screen) and shows its two one-time questions on top of whatever screen you're on.
 * Lives next to the app's navigation.
 */
@Composable
fun CloudSyncHost() {
    val sync = rememberCloudSync()
    com.nuvio.tv.mobile.PhoneMenuStart(sync)
    if (sync == null) return
    LaunchedEffect(Unit) { runCatching { sync.start() } }
    CloudSyncQuestion(sync)
}

/** Setup Sync, for screens outside a Hilt view model. */
@Composable
internal fun rememberCloudSync(): LiveTvCloudSync? {
    val context = LocalContext.current
    return remember {
        runCatching { EntryPointAccessors.fromApplication(context.applicationContext, CloudSyncEntryPoint::class.java).cloudSync() }.getOrNull()
    }
}

/** Setup Sync's one-time question, while one is waiting, or this device's wait to be let in. The first-run setup asks on its own page (SetupSyncPage). */
@Composable
internal fun CloudSyncQuestion(sync: LiveTvCloudSync) {
    SetupJoinDialog(sync)
    val state by sync.state.collectAsState()
    val prompt = state.prompt ?: return
    val first = remember(prompt) { FocusRequester() }
    LaunchedEffect(prompt) { delay(80); runCatching { first.requestFocus() } }

    when (prompt) {
        CloudPrompt.Moved -> SetupMovedDialog(sync::answerMoved)
        CloudPrompt.BackUp -> SyncDialog(
            stringResource(R.string.iptv_setup_sync_keep_question),
            stringResource(if (sync.vault != null) R.string.setup_vault_about else R.string.iptv_settings_keeps_your_live_tv_setup_the_same_on),
            onDismiss = { sync.answerBackUp(false) }
        ) {
            SyncAnswer(R.string.iptv_setup_sync_save, R.string.setup_sync_on_note, Icons.Default.Sync) { sync.answerBackUp(true) }.Tile(Modifier.focusRequester(first))
            SyncAnswer.later(R.string.iptv_setup_sync_not_now) { sync.answerBackUp(false) }.Tile()
        }
        CloudPrompt.Choose -> SyncDialog(
            stringResource(R.string.iptv_setup_sync_saved_title), stringResource(R.string.iptv_setup_sync_saved_body), onDismiss = { sync.answerChoose(CloudChoice.Later) }
        ) {
            // This device's own setup is one in use: keeping both comes first.
            savedSetupAnswers(sync::answerChoose, combineFirst = true).forEachIndexed { i, it -> it.Tile(if (i == 0) Modifier.focusRequester(first) else Modifier) }
        }
    }
}

/** One answer to Setup Sync's questions: its name, what it does, a plain icon, and doing it. Drawn alike on the setup's page and in the pop-ups. */
internal class SyncAnswer(@StringRes val label: Int, @StringRes val note: Int?, val icon: ImageVector, val onClick: () -> Unit) {
    @Composable
    fun Tile(modifier: Modifier = Modifier) = PromoChoice(stringResource(label), modifier, note?.let { stringResource(it) }, icon, onClick)

    companion object {
        fun later(@StringRes label: Int, onClick: () -> Unit) = SyncAnswer(label, R.string.setup_sync_later_note, Icons.Default.Schedule, onClick)
    }
}

/** What to do with a saved setup on a device that has its own. */
internal fun savedSetupAnswers(choose: (CloudChoice) -> Unit, combineFirst: Boolean): List<SyncAnswer> {
    val both = listOf(
        SyncAnswer(R.string.iptv_setup_sync_use_saved, R.string.setup_sync_use_saved_note, Icons.Default.CloudDownload) { choose(CloudChoice.UseSaved) },
        SyncAnswer(R.string.iptv_setup_sync_combine, R.string.setup_sync_combine_note, Icons.AutoMirrored.Filled.CallMerge) { choose(CloudChoice.Combine) }
    )
    return (if (combineFirst) both.reversed() else both) + SyncAnswer.later(R.string.iptv_setup_sync_not_now) { choose(CloudChoice.Later) }
}
