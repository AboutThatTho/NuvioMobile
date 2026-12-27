@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sync.CloudChoice
import com.nuvio.tv.livetv.sync.CloudPrompt
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import com.nuvio.tv.livetv.sync.SavedSetup
import com.nuvio.tv.livetv.sync.SetupJoinDialog
import com.nuvio.tv.mobile.MobileSetupSync
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.settings.DriveSignInDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.delay

/** Longer than Google Drive's own time limits, so this only ends a wait that nothing else would. */
private const val GIVE_UP_MS = 75_000L

/**
 * Setup Sync's one page in the first-run setup. It first looks whether this account already has a saved setup: then this
 * device syncs without being asked, and only one that has a setup of its own too gets the question what to do with both.
 * Otherwise it offers to turn sync on (or to connect Google Drive in a build without our server). Every answer goes
 * straight on ([onDone], with whether to sync); the page stays only for something that needs the person. [onBack] null: nothing comes before
 * it, so Back leaves it for later. A phone or tablet draws it as [MobileSetupSync].
 */
@Composable
internal fun SetupSyncPage(sync: LiveTvCloudSync, onBack: (() -> Unit)?, onDone: (synced: Boolean) -> Unit) {
    var finished by remember { mutableStateOf(false) }
    fun finish(on: Boolean) {
        if (!finished) {
            finished = true
            sync.markAsked()
            onDone(on)
        }
    }
    LaunchedEffect(Unit) { sync.lookForSaved() }
    val saved by sync.saved.collectAsStateWithLifecycle()
    val state by sync.state.collectAsStateWithLifecycle()
    val connection by sync.connection.collectAsStateWithLifecycle()
    var gaveUp by remember { mutableStateOf(false) }
    val connected = connection.connected
    val choosing = connected && state.prompt == CloudPrompt.Choose
    val joining = sync.vault?.join?.collectAsStateWithLifecycle()?.value != null
    val working = !choosing && !gaveUp &&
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
    sync.vault?.let { SetupJoinDialog(it) }
    val choose = { choice: CloudChoice -> sync.answerChoose(choice); finish(choice != CloudChoice.Later) }
    val retry = { gaveUp = false; if (connected) sync.turnOn() else sync.connect() }
    val offering = !connected && connection.message == null && !gaveUp
    val title = stringResource(
        when {
            choosing -> R.string.iptv_setup_sync_saved_title
            working || synced || offering -> R.string.setup_sync_title
            else -> R.string.setup_sync_not_done
        }
    )
    val body = when {
        choosing -> stringResource(R.string.iptv_setup_sync_saved_body)
        working || synced || offering -> stringResource(if (sync.vault != null) R.string.setup_vault_about else R.string.iptv_settings_keeps_your_live_tv_setup_the_same_on)
        else -> (if (connected) state.message else connection.message) ?: stringResource(R.string.setup_sync_not_done_body)
    }
    val status = stringResource(if (connected) R.string.setup_sync_working else R.string.iptv_settings_syncing).takeIf { working || synced }
    // The first is the one to press; the last leaves it for later.
    val buttons: List<Pair<Int, () -> Unit>> = when {
        choosing -> {
            val answers = listOf(R.string.iptv_setup_sync_use_saved to { choose(CloudChoice.UseSaved) }, R.string.iptv_setup_sync_combine to { choose(CloudChoice.Combine) })
            // After an update this device's own setup is one in use: keeping both comes first.
            (if (onBack == null) answers.reversed() else answers) + (R.string.iptv_setup_sync_not_now to { choose(CloudChoice.Later) })
        }
        working || synced -> listOf(R.string.setup_sync_background to { finish(true) })
        offering -> listOf((if (sync.vault != null) R.string.iptv_settings_turn_on else R.string.iptv_settings_connect_google_drive) to sync::connect, R.string.setup_sync_later to { finish(false) })
        else -> listOf(R.string.setup_sync_retry to retry, R.string.setup_sync_later to { finish(false) })
    }
    if (rememberIsMobileView() || rememberIsPhoneDevice()) {
        MobileSetupSync(title, body, status, buttons)
        return
    }

    val primary = remember { FocusRequester() }
    LaunchedEffect(buttons.first().first, connection.signIn, joining) { if (connection.signIn == null && !joining) primary.requestFocusAfterFrames() }
    TwoPaneLayout(
        left = {
            Text(title, style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.spokenHeading())
            Spacer(Modifier.height(20.dp))
            Text(body, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
        },
        right = {
            if (status != null) {
                LoadingIndicator(modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(16.dp))
                Text(status, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                Spacer(Modifier.height(28.dp))
            }
            buttons.forEachIndexed { i, (label, press) ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                if (i == 0 && status == null) Button(onClick = press, modifier = Modifier.fillMaxWidth().focusRequester(primary)) { Text(stringResource(label)) } // theme-check: ok: the setup's own buttons
                else OutlinedButton(onClick = press, modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(primary) else Modifier)) { Text(stringResource(label)) } // theme-check: ok: the setup's own buttons
            }
            if (onBack != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.setup_back)) }
            }
        }
    )
}
