package com.nuvio.tv.ui.screens.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.PhonePairingSession
import com.nuvio.tv.core.launcher.PhoneSetupHost
import com.nuvio.tv.core.launcher.PhoneSignInBridge
import com.nuvio.tv.core.player.ExternalPlaybackKeepAliveService
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Launcher first run: the setup starts with the phone's QR code. One scan starts both halves at once. The phone signs in
 * to Nuvio ([needsSignIn]: SetupPhoneSignIn) and is done with that; the TV sets itself up meanwhile and shows how both
 * go ([SetupProgressPage]), with whatever it needs. Once both are done or skipped it moves on by itself ([onDone]).
 * The TV's own switches come up when they stop the setup (PreflightChecklist). Everything for when it doesn't work, and
 * the step-by-step TV flow, is behind the "?" ([SetupHelpDialog]); "Skip Launcher Setup" leaves the launcher features
 * for later. The first screen itself is drawn by [PhoneSetupPage].
 */
@Composable
internal fun PhoneSetupWelcome(
    session: PhonePairingSession,
    needsSignIn: Boolean,
    isSignedIn: () -> Boolean,
    onSignInFinished: () -> Unit,
    onTvInstead: () -> Unit,
    onSkip: () -> Unit,
    onDone: (incomplete: Boolean) -> Unit
) {
    val context = LocalContext.current
    // Kept running under the dialogs too, and until it says so itself: [needsSignIn] can turn false a moment before.
    var signingIn by remember { mutableStateOf(needsSignIn) }
    if (signingIn) SetupPhoneSignIn(onFinished = { signingIn = false; onSignInFinished() })
    // While the user is in the TV's Settings flipping switches, the TV can freeze Nuvio in the background.
    DisposableEffect(Unit) {
        PhoneSetupHost.onScreen = true
        ExternalPlaybackKeepAliveService.start(context)
        onDispose {
            PhoneSetupHost.onScreen = false
            ExternalPlaybackKeepAliveService.stop(context)
        }
    }
    val state by session.state.collectAsStateWithLifecycle()
    LaunchedEffect(state, signingIn) {
        val done = state as? PhonePairingSession.State.Done
        if (done != null && !signingIn) {
            delay(1_500)
            onDone(done.incomplete)
        }
    }
    val phoneSeen by session.phoneSeen.collectAsStateWithLifecycle()
    var checkTv by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    // The TV can't be reached, or wants its pairing code typed on the phone: when that's because this TV's debugging is
    // off, or its code still has to be opened, say so here with the way to it. Once for each time it gets stuck.
    LaunchedEffect(phoneSeen, state) {
        val needsCode = state is PhonePairingSession.State.NeedsCode
        if (!phoneSeen || !needsCode && state !is PhonePairingSession.State.Idle && state !is PhonePairingSession.State.Failed) return@LaunchedEffect
        delay(SWITCH_CHECK_MS)
        if (needsCode || !withContext(Dispatchers.IO) { session.readSwitches() }.debugging) { help = false; checkTv = true }
    }
    // Back from the TV's Settings with the phone still waiting for the pairing code: the checklist shows what's left.
    LifecycleResumeEffect(session) {
        if (session.state.value is PhonePairingSession.State.NeedsCode) checkTv = true
        onPauseOrDispose {}
    }
    // Asked for again, the code stays until a phone has opened its page once more.
    val pageOpens by session.pageOpens.collectAsStateWithLifecycle()
    var codeShownAt by remember { mutableIntStateOf(-1) }
    val showCode = !phoneSeen || codeShownAt == pageOpens
    // Long enough to have scanned the code: if no phone has asked for the page by then, point to the help.
    var phoneLate by remember { mutableStateOf(false) }
    LaunchedEffect(showCode) {
        phoneLate = false
        if (showCode) { delay(PHONE_LATE_MS); phoneLate = true }
    }
    // The focus starts on the "?", which a stray press of OK can't skip the setup with.
    val focus = remember { FocusRequester() }
    LaunchedEffect(checkTv, help, showCode) { if (showCode && !checkTv && !help) { delay(150); focus.tryRequestFocus() } }

    if (showCode) PhoneSetupPage(
        phoneUrl = session.phoneUrl,
        body = stringResource(R.string.setup_scan_body),
        status = stringResource(if (phoneLate) R.string.setup_phone_late else R.string.self_setup_waiting),
        helpFocus = focus,
        onSkip = onSkip,
        onHelp = { help = true }
    ) else SetupProgressPage(
        state = state,
        signIn = if (signingIn) SignInMark.WAITING else if (isSignedIn()) SignInMark.DONE else SignInMark.SKIPPED,
        covered = checkTv || help,
        onRetry = { session.submit(null) },
        onShowCode = { codeShownAt = session.pageOpens.value },
        onCheckTv = { checkTv = true },
        onSkipSignIn = { PhoneSignInBridge.skip() },
        onSkip = onSkip,
        onHelp = { help = true }
    )
    if (help) SetupHelpDialog(
        phoneUrl = session.phoneUrl,
        onCheckTv = { help = false; checkTv = true },
        onTvInstead = onTvInstead,
        onDismiss = { help = false }
    )
    if (checkTv) PreflightChecklist(session, onClose = { checkTv = false })
}

private const val PHONE_LATE_MS = 45_000L
private const val SWITCH_CHECK_MS = 500L
