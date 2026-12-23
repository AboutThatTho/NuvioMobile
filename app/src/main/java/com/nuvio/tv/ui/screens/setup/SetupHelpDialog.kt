package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LocalDarkPanels
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Behind the "?" on the setup's first screen: a phone that can't open the page ([phoneUrl] typed by hand), a look at
 * the TV's own switches ([onCheckTv]: PreflightChecklist), and the step-by-step TV route for who has no phone.
 */
@Composable
internal fun SetupHelpDialog(phoneUrl: String?, onCheckTv: () -> Unit, onTvInstead: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    CompositionLocalProvider(LocalDarkPanels provides true) {
        NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.setup_help_title), width = 560.dp) {
            HelpSection(stringResource(R.string.setup_help_phone_title)) {
                HelpText(stringResource(R.string.self_setup_help_phone))
                if (phoneUrl != null) {
                    HelpText(stringResource(R.string.self_setup_no_camera))
                    Text(phoneUrl.removePrefix("http://"), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                }
            }
            HelpSection(stringResource(R.string.setup_help_tv_title)) {
                HelpText(stringResource(R.string.setup_help_tv_body))
                HelpButton(stringResource(R.string.setup_check_tv), Modifier.focusRequester(first), onCheckTv)
            }
            HelpSection(stringResource(R.string.setup_help_no_phone_title)) {
                HelpButton(stringResource(R.string.setup_phone_first_tv_instead), onClick = onTvInstead)
            }
        }
    }
}

@Composable
private fun HelpSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
        content()
    }
}

@Composable
private fun HelpText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

@Composable
private fun HelpButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier, scale = ButtonDefaults.scale(focusedScale = 1.04f)) { Text(text) }
}
