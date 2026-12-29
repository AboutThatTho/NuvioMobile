package com.nuvio.tv.ui.screens.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.launcher.PhoneAccount
import com.nuvio.tv.core.launcher.PhoneAccountBridge
import com.nuvio.tv.core.launcher.PhoneAccountStep
import com.nuvio.tv.livetv.sync.CloudChoice
import com.nuvio.tv.livetv.sync.CloudPrompt
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import com.nuvio.tv.livetv.sync.SavedSetup
import com.nuvio.tv.livetv.sync.SetupVault
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Once [ready] (the Nuvio sign-in is done or skipped), offers [accounts] on the setup's phone page, one after the other, without anything on the TV: the phone says yes or
 * no ([PhoneAccountBridge]) and opens the service's own sign-in page, while the TV waits for the service's answer.
 * [onSync] gets whether Setup Sync is on: true once it's connected, or with our own server as soon as the phone says yes. Calls [onFinished] after the last one.
 */
@Composable
internal fun SetupPhoneAccounts(
    ready: Boolean,
    accounts: () -> List<PhoneAccount>,
    sync: LiveTvCloudSync?,
    onSync: (Boolean) -> Unit,
    onFinished: () -> Unit
) {
    DisposableEffect(Unit) {
        PhoneAccountBridge.pending.value = true
        onDispose {
            PhoneAccountBridge.pending.value = false
            PhoneAccountBridge.step.value = null
        }
    }
    if (!ready) return
    val offered = remember { accounts() }
    var position by remember { mutableIntStateOf(0) }
    val finish by rememberUpdatedState(onFinished)
    val account = offered.getOrNull(position)
    LaunchedEffect(account) { if (account == null) finish() }
    // Asked early, as a "not signed in" takes a moment to be sure of.
    if (PhoneAccount.YOUTUBE in offered) hiltViewModel<YouTubeAccountViewModel>().let { LaunchedEffect(it) { it.refresh() } }
    key(account) {
        when (account) {
            PhoneAccount.SYNC -> if (sync != null) SyncOffer(sync) { on -> onSync(on); position++ }
            PhoneAccount.YOUTUBE -> YouTubeOffer { position++ }
            PhoneAccount.DRIVE, null -> Unit
        }
    }
}

@Composable
private fun SyncOffer(sync: LiveTvCloudSync, onNext: (Boolean) -> Unit) {
    val connection by sync.connection.collectAsStateWithLifecycle()
    if (sync.vault != null) return SavedSetupOffer(sync, connection.connected, onNext)
    AccountOffer(
        account = PhoneAccount.SYNC,
        connected = connection.connected,
        link = connection.signIn?.qrUrl,
        code = connection.signIn?.userCode,
        message = connection.message,
        onStart = sync::connect,
        onCancel = sync::cancelConnect,
        onNext = onNext
    )
}

/**
 * With our own server. An account that already has a saved setup syncs here too, unasked: the phone only shows a question
 * when this TV has a setup as well. Anyone else says yes or no. Letting this TV in is for the TV alone
 * (SetupSyncPage), as the phone's page isn't private.
 */
@Composable
internal fun SavedSetupOffer(sync: LiveTvCloudSync, connected: Boolean, onNext: (Boolean) -> Unit) {
    LaunchedEffect(Unit) { sync.lookForSaved() }
    val saved by sync.saved.collectAsStateWithLifecycle()
    val state by sync.state.collectAsStateWithLifecycle()
    var yes by remember { mutableStateOf(false) }
    // There is a saved setup, but it can't open here yet: the phone that did the scan can start this TV from a backup.
    val vault = sync.vault
    val join = vault?.join?.collectAsStateWithLifecycle()?.value
    var fromDrive by remember { mutableStateOf(false) }
    val next by rememberUpdatedState(onNext)
    val cantOpen = join != null || saved == SavedSetup.CANT_OPEN
    // A build without Google Drive has nothing to offer here: the TV's own page says what to do.
    LaunchedEffect(cantOpen) { if (cantOpen) { if (sync.driveConnection.value.available) fromDrive = true else next(true) } }
    if (vault != null && fromDrive) return DriveBackupOffer(sync, vault, onNext)
    if (yes || (!connected && saved == SavedSetup.NONE)) return AccountOffer(
        account = PhoneAccount.SYNC, connected = yes, link = null, code = null, message = null, locked = true,
        onStart = { sync.connect(); yes = true }, onCancel = {}, onNext = onNext, codeFirst = false
    )
    val found = state.prompt == CloudPrompt.Choose
    LaunchedEffect(found, connected, state.checked) {
        PhoneAccountBridge.step.value = PhoneAccountStep(PhoneAccount.SYNC, locked = true, looking = !found, found = found)
        if (found) {
            val answer = PhoneAccountBridge.answers.first { it.account == PhoneAccount.SYNC }
            sync.answerChoose(if (!answer.yes) CloudChoice.Later else if (answer.combine) CloudChoice.Combine else CloudChoice.UseSaved)
            next(answer.yes)
        } else if (connected) {
            // Restored by itself. Taking long: the rest of the setup doesn't wait for it.
            if (!state.checked) delay(RESTORE_WAIT_MS)
            next(true)
        }
    }
}

/**
 * The saved setup can't open here yet: starts this TV from the Google Drive backup, signed in to on the phone like the
 * other accounts, or leaves it for later ([onNext] false both times, so nothing about it comes up on the TV again).
 * [onNext] true when the setup opened meanwhile, or when another device answers and the numbers have to be compared on the TV.
 */
@Composable
private fun DriveBackupOffer(sync: LiveTvCloudSync, vault: SetupVault, onNext: (Boolean) -> Unit) {
    val drive by sync.driveConnection.collectAsStateWithLifecycle()
    val backup by sync.driveStart.collectAsStateWithLifecycle()
    val connection by sync.connection.collectAsStateWithLifecycle()
    val join by vault.join.collectAsStateWithLifecycle()
    val next by rememberUpdatedState(onNext)
    var started by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    fun settle(on: Boolean) {
        if (settled) return
        settled = true
        if (!sync.driveStart.value.busy) sync.cancelDriveStart()
        sync.driveStartSeen()
        next(on)
    }
    fun start() { started = true; sync.startFromDrive() }
    LaunchedEffect(Unit) {
        // The code first, so that one tap can open Google's page. Signed in already, there is nothing to open: it waits for the yes.
        if (!sync.driveConnection.value.connected) start()
        PhoneAccountBridge.answers.collect { answer ->
            if (answer.account != PhoneAccount.DRIVE || settled) return@collect
            if (answer.yes) start() else { vault.cancelSignIn(); settle(false) }
        }
    }
    LaunchedEffect(drive, backup, started) {
        PhoneAccountBridge.step.value = PhoneAccountStep(
            PhoneAccount.DRIVE, started, drive.signIn?.qrUrl, drive.signIn?.userCode, backup.message ?: drive.message, looking = backup.busy
        )
    }
    val opened = connection.connected || join?.digits != null
    LaunchedEffect(backup.done, opened) { if (backup.done) settle(false) else if (opened) settle(true) }
}

/** nuTube and Music share this sign-in (YouTubeAccountScopes). Moves on once it's approved: the TV reads the account meanwhile. */
@Composable
private fun YouTubeOffer(viewModel: YouTubeAccountViewModel = hiltViewModel(), onNext: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.checked) return // Already signed in: nothing to show
    AccountOffer(
        account = PhoneAccount.YOUTUBE,
        connected = state.signedIn || state.approved,
        link = state.activateLink,
        code = state.code,
        message = state.error,
        onStart = viewModel::startSignIn,
        onCancel = viewModel::cancelSignIn,
        onNext = { onNext() }
    )
}

/**
 * One offer: [onNext] with whether it's [connected] in the end. [onStart] gets the service's code: with [codeFirst] as
 * soon as the offer shows, so that one tap on the phone can open the service's page; otherwise on a yes. A yes after a
 * [message] tries again.
 */
@Composable
internal fun AccountOffer(
    account: PhoneAccount,
    connected: Boolean,
    link: String?,
    code: String?,
    message: String?,
    locked: Boolean = false,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onNext: (Boolean) -> Unit,
    codeFirst: Boolean = true
) {
    val start by rememberUpdatedState(onStart)
    val cancel by rememberUpdatedState(onCancel)
    val next by rememberUpdatedState(onNext)
    var started by remember { mutableStateOf(codeFirst) }
    var settled by remember { mutableStateOf(false) }
    fun settle(on: Boolean) {
        if (settled) return
        settled = true
        next(on)
    }
    LaunchedEffect(started, link, code, message) {
        PhoneAccountBridge.step.value =
            if (started) PhoneAccountStep(account, true, link, code, message, locked) else PhoneAccountStep(account, locked = locked)
    }
    LaunchedEffect(connected) { if (connected) settle(true) }
    LaunchedEffect(Unit) {
        if (codeFirst && !connected) start()
        PhoneAccountBridge.answers.collect { answer ->
            if (answer.account != account || settled) return@collect
            if (answer.yes) { started = true; start() } else settle(false)
        }
    }
    // Skipped, or the setup moved on: a sign-in nobody will finish doesn't keep asking the service.
    val waiting by rememberUpdatedState(started && !connected)
    DisposableEffect(Unit) { onDispose { if (waiting) cancel() } }
}

private const val RESTORE_WAIT_MS = 15_000L
