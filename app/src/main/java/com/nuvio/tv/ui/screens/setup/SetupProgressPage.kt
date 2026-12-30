package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.PhonePairingSession.State
import com.nuvio.tv.core.launcher.SetupStep
import com.nuvio.tv.ui.components.PromoChoice
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/** How the Nuvio sign-in on the phone is going. */
internal enum class SignInMark { WAITING, DONE, SKIPPED }

private val STEPS = listOf(
    SetupStep.CONNECT to R.string.setup_row_connect, SetupStep.HOME to R.string.launcher_settings_home_button,
    SetupStep.NOTIFICATIONS to R.string.notifications_title, SetupStep.CHECKS to R.string.setup_row_checks
)

/**
 * The TV's side of the first-run setup, once a phone has scanned the code: every step with how it stands, the Nuvio
 * sign-in on the phone among them, and on the left what is going on, what the TV's own questions need, or what went
 * wrong. One button fits the moment: Try Again, the TV's switches, or the QR code again for a phone that lost its page.
 * [covered]: a dialog is over it and has the focus.
 */
@Composable
internal fun SetupProgressPage(
    state: State,
    signIn: SignInMark,
    covered: Boolean,
    onRetry: () -> Unit,
    onShowCode: () -> Unit,
    onCheckTv: () -> Unit,
    onSkipSignIn: () -> Unit,
    onSkip: () -> Unit,
    onHelp: () -> Unit
) {
    val waiting = signIn == SignInMark.WAITING
    val step = when (state) {
        is State.Working -> state.step
        is State.Failed -> state.step
        else -> null
    }
    // The TV's own questions all belong to connecting.
    val at = STEPS.indexOfFirst { it.first == step }.coerceAtLeast(0)
    fun mark(row: Int): CheckMark = when {
        state is State.Done -> if (state.incomplete && STEPS[row].first == SetupStep.NOTIFICATIONS) CheckMark.OFF else CheckMark.ON
        row < at -> CheckMark.ON
        row > at || state is State.Idle || state is State.NeedsCode -> CheckMark.WAITING
        else -> if (state is State.Failed) CheckMark.OFF else CheckMark.CHECKING
    }
    val title = when (state) {
        is State.Failed -> R.string.setup_progress_failed
        is State.Done -> R.string.setup_progress_ready
        else -> R.string.setup_progress_title
    }
    val body = when (state) {
        is State.Failed -> state.message
        State.Idle -> stringResource(R.string.setup_progress_switch)
        State.NeedsCode -> stringResource(R.string.self_setup_needs_code)
        is State.Done -> stringResource(if (waiting) R.string.self_setup_step_signin else R.string.setup_progress_opens)
        is State.Working -> stringResource(
            when (state.step) {
                SetupStep.PROMPTS_AHEAD -> R.string.preflight_debug_fire_note
                SetupStep.TUNNEL -> R.string.self_setup_step_tunnel
                SetupStep.ALLOW_ON_TV -> R.string.self_setup_step_allow
                else -> if (waiting) R.string.setup_progress_phone else R.string.setup_progress_opens
            }
        )
    }
    val main = when {
        state is State.Failed -> Triple(R.string.setup_sync_retry, Icons.Default.Refresh, onRetry)
        state is State.Idle -> Triple(R.string.setup_check_tv, Icons.Default.Tune, onCheckTv)
        state is State.NeedsCode || waiting -> Triple(R.string.setup_show_code, Icons.Default.QrCode2, onShowCode)
        else -> null
    }
    // Again when the button in focus is replaced or goes away.
    val focus = remember(main?.first) { FocusRequester() }
    LaunchedEffect(main?.first, covered) { if (!covered) focus.requestFocusAfterFrames() }
    SetupPage(stringResource(title), body) {
        Column(Modifier.promoCard(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            STEPS.forEachIndexed { row, (_, name) -> ProgressRow(mark(row), stringResource(name)) }
            ProgressRow(
                when (signIn) {
                    SignInMark.WAITING -> CheckMark.CHECKING
                    SignInMark.DONE -> CheckMark.ON
                    SignInMark.SKIPPED -> CheckMark.WAITING
                },
                stringResource(if (signIn == SignInMark.SKIPPED) R.string.setup_row_account_skipped else R.string.setup_row_account)
            )
        }
        if (main != null) PromoChoice(stringResource(main.first), Modifier.focusRequester(focus), icon = main.second, onClick = main.third)
        // With the TV's part done, all that is left to skip is the sign-in.
        val skipSignIn = state is State.Done && waiting
        SetupSkipAndHelp(
            stringResource(if (skipSignIn) R.string.setup_skip_sign_in else R.string.setup_skip_launcher), if (main == null) focus else null,
            if (skipSignIn) onSkipSignIn else onSkip, onHelp
        )
    }
}

@Composable
private fun ProgressRow(mark: CheckMark, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SetupCheckMark(mark)
        Text(
            name, style = MaterialTheme.typography.titleMedium,
            color = if (mark == CheckMark.WAITING) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
        )
    }
}
