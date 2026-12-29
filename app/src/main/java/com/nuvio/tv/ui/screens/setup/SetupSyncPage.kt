package com.nuvio.tv.ui.screens.setup

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sync.CloudChoice
import com.nuvio.tv.livetv.sync.CloudPrompt
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import com.nuvio.tv.livetv.sync.SavedSetup
import com.nuvio.tv.livetv.sync.SetupJoinDialog
import com.nuvio.tv.livetv.sync.SyncAnswer
import com.nuvio.tv.livetv.sync.rememberSetupWait
import com.nuvio.tv.livetv.sync.savedSetupAnswers
import com.nuvio.tv.mobile.MobileSetupSync
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.screens.settings.DriveSignInDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.delay

/** Longer than Google Drive's own time limits, so this only ends a wait that nothing else would. */
private const val GIVE_UP_MS = 75_000L

/**
 * Setup Sync's one page in the first-run setup. It first looks whether this account already has a saved setup: then this
 * device syncs without being asked, and only one that has a setup of its own too gets the question what to do with both.
 * One that can't be opened here yet is said on the same page ([rememberSetupWait]).
 * Otherwise it offers to turn sync on (or to connect Google Drive in a build without our server). Every answer goes
 * straight on ([onDone], with whether to sync); the page stays only for something that needs the person. [onBack] null: nothing comes before
 * it, so Back leaves it for later. [look] false: the setup is looking already, since the sign-in. A phone or tablet draws it as [MobileSetupSync].
 */
@Composable
internal fun SetupSyncPage(sync: LiveTvCloudSync, onBack: (() -> Unit)?, look: Boolean = true, onDone: (synced: Boolean) -> Unit) {
    var finished by remember { mutableStateOf(false) }
    fun finish(on: Boolean) {
        if (!finished) {
            finished = true
            sync.markAsked()
            onDone(on)
        }
    }
    LaunchedEffect(Unit) { if (look) sync.lookForSaved() }
    val saved by sync.saved.collectAsStateWithLifecycle()
    val state by sync.state.collectAsStateWithLifecycle()
    val connection by sync.connection.collectAsStateWithLifecycle()
    var gaveUp by remember { mutableStateOf(false) }
    val connected = connection.connected
    val choosing = connected && state.prompt == CloudPrompt.Choose
    val joining = sync.vault?.join?.collectAsStateWithLifecycle()?.value != null
    // A setup is saved but doesn't open here yet: the page says so, and what to do meanwhile.
    val wait = rememberSetupWait(sync) { finish(false) }?.takeIf { !connected && connection.message == null && (joining || saved == SavedSetup.CANT_OPEN) }
    val working = if (wait != null) wait.busy else !choosing && !gaveUp &&
        if (connected) state.busy || !state.checked else saved == SavedSetup.LOOKING || (sync.vault != null && connection.busy)
    LaunchedEffect(working) {
        if (!working) return@LaunchedEffect
        delay(GIVE_UP_MS)
        gaveUp = true
    }
    // This device and the account hold the same setup: nothing to read or press.
    val synced = connected && !working && !choosing && state.enabled
    LaunchedEffect(synced) { if (synced) finish(true) }
    BackHandler { if (onBack != null) onBack() else finish(false) }
    connection.signIn?.let { DriveSignInDialog(it, onCancel = sync::cancelConnect) }
    SetupJoinDialog(sync, inSetup = true)
    val choose = { choice: CloudChoice -> sync.answerChoose(choice); finish(choice != CloudChoice.Later) }
    val retry = { gaveUp = false; if (connected) sync.turnOn() else sync.connect() }
    val offering = !connected && connection.message == null && !gaveUp
    val title = stringResource(
        when {
            choosing -> R.string.iptv_setup_sync_saved_title
            wait != null -> R.string.setup_vault_wait_title
            working || synced || offering -> R.string.setup_sync_title
            else -> R.string.setup_sync_not_done
        }
    )
    val body = when {
        choosing -> stringResource(R.string.iptv_setup_sync_saved_body)
        wait != null -> wait.body
        working || synced || offering -> stringResource(if (sync.vault != null) R.string.setup_vault_about else R.string.iptv_settings_keeps_your_live_tv_setup_the_same_on)
        else -> (if (connected) state.message else connection.message) ?: stringResource(R.string.setup_sync_not_done_body)
    }
    val status = stringResource(if (connected) R.string.setup_sync_working else R.string.iptv_settings_syncing).takeIf { working || synced }
    // The first is the one to press; the last leaves it for later.
    val answers = when {
        // After an update (nothing before this page) this device's own setup is one in use: keeping both comes first.
        choosing -> savedSetupAnswers(choose, combineFirst = onBack == null)
        wait != null -> wait.answers
        working || synced -> listOf(SyncAnswer(R.string.setup_sync_background, null, Icons.AutoMirrored.Filled.ArrowForward) { finish(true) })
        offering -> listOf(
            SyncAnswer(if (sync.vault != null) R.string.iptv_settings_turn_on else R.string.iptv_settings_connect_google_drive, R.string.setup_sync_on_note, Icons.Default.Sync, sync::connect),
            SyncAnswer.later(R.string.setup_sync_later) { finish(false) }
        )
        else -> listOf(SyncAnswer(R.string.setup_sync_retry, null, Icons.Default.Refresh, retry), SyncAnswer.later(R.string.setup_sync_later) { finish(false) })
    }
    if (rememberIsMobileView() || rememberIsPhoneDevice()) {
        MobileSetupSync(title, body, status, answers)
        return
    }

    val primary = remember { FocusRequester() }
    LaunchedEffect(answers.first().label, connection.signIn) { if (connection.signIn == null) primary.requestFocusAfterFrames() }
    SetupPage(title, body) {
        answers.forEachIndexed { i, it -> it.Tile(if (i == 0) Modifier.focusRequester(primary) else Modifier) }
        if (status != null) SetupPageBusy(status)
    }
}
