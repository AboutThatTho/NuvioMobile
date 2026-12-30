package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.wetrakr.WeTrakrAccount
import com.nuvio.tv.data.wetrakr.WeTrakrAuthError
import com.nuvio.tv.data.wetrakr.WeTrakrAuthState
import com.nuvio.tv.data.wetrakr.WeTrakrConfig
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Settings › Integrations: WeTrakr's sign-in for the active profile. */
@HiltViewModel
class WeTrakrSettingsViewModel @Inject constructor(
    private val account: WeTrakrAccount,
    profiles: ProfileManager
) : ViewModel() {
    val state: StateFlow<WeTrakrAuthState> = combine(account.state, profiles.activeProfileId) { auth, profileId ->
        auth.takeIf { it.scope.profileId == profileId } ?: WeTrakrAuthState()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, WeTrakrAuthState())

    fun connect() { viewModelScope.launch { account.connect() } }
    fun cancel() = account.cancelAuthorization()
    fun disconnect() = account.disconnect()
    fun syncNow() = account.syncNow()
}

@Composable
private fun errorText(error: WeTrakrAuthError?): String? = when (error) {
    null -> null
    WeTrakrAuthError.REQUEST_FAILED -> stringResource(R.string.wetrakr_error_network)
    WeTrakrAuthError.RATE_LIMITED -> stringResource(R.string.wetrakr_rate_limited)
    WeTrakrAuthError.APP_SUSPENDED -> stringResource(R.string.wetrakr_missing_client)
    WeTrakrAuthError.ACCESS_DENIED -> stringResource(R.string.wetrakr_access_denied)
    WeTrakrAuthError.CODE_EXPIRED -> stringResource(R.string.wetrakr_error_code_expired)
    WeTrakrAuthError.AUTHORIZATION_REVOKED -> stringResource(R.string.wetrakr_error_authorization_revoked)
}

@Composable
private fun connectedAs(state: WeTrakrAuthState) =
    stringResource(R.string.wetrakr_connected_as, state.user?.username ?: stringResource(R.string.wetrakr_account_fallback))

@Composable
internal fun WeTrakrRow(state: WeTrakrAuthState, onClick: () -> Unit, focus: FocusRequester?) {
    val (subtitle, value, color) = when {
        state.isAuthenticated -> Triple(connectedAs(state), R.string.tracking_status_connected, NuvioTheme.colors.Success)
        state.awaitingApproval -> Triple(stringResource(R.string.tracking_finish_connection), R.string.tracking_status_waiting, NuvioTheme.colors.Warning)
        state.isBusy -> Triple(stringResource(R.string.tracking_connecting_provider, stringResource(R.string.wetrakr_name)), R.string.tracking_status_connecting, NuvioTheme.colors.Info)
        else -> Triple(errorText(state.error) ?: stringResource(R.string.wetrakr_tracking_description), R.string.tracking_status_disconnected, NuvioTheme.colors.TextSecondary)
    }
    SettingsActionRow(
        title = stringResource(R.string.wetrakr_name),
        subtitle = subtitle,
        value = stringResource(value),
        valueColor = color,
        leadingPainter = painterResource(R.drawable.wetrakr_logo),
        leadingArtworkSize = 40.dp,
        onClick = onClick,
        modifier = Modifier
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .testTag(TrackingSettingsTestTags.WETRAKR_PROVIDER)
    )
}

@Composable
internal fun WeTrakrAccountDialog(state: WeTrakrAuthState, onConnect: () -> Unit, onSync: () -> Unit, onDisconnect: () -> Unit, onDismiss: () -> Unit) {
    val logo = painterResource(R.drawable.wetrakr_logo)
    val name = stringResource(R.string.wetrakr_name)
    if (state.isAuthenticated) {
        ConnectedTrackingAccountDialog(TrackingDialogBrand.WETRAKR, logo, onDismiss) {
            ConnectedTrackingAccountContent(
                brand = TrackingDialogBrand.WETRAKR,
                logo = logo,
                logoContentDescription = name,
                connectedLabel = connectedAs(state),
                connectedDescription = stringResource(R.string.wetrakr_tracking_description),
                statusMessage = null,
                errorMessage = errorText(state.error),
                isLoading = state.isBusy,
                onDisconnect = onDisconnect,
                onSync = onSync
            )
        }
        return
    }
    NuvioDialog(onDismiss = onDismiss, title = "", width = 720.dp, titleTextAlign = TextAlign.Center, suppressFirstKeyUp = false) {
        TrackingDeviceAuthContent(
            providerName = name,
            logo = logo,
            logoContentDescription = name,
            logoLabel = name,
            qrContentDescription = stringResource(R.string.wetrakr_qr_description),
            instruction = stringResource(R.string.wetrakr_awaiting_instruction),
            userCode = state.userCode.takeIf { state.awaitingApproval },
            displayUrl = WeTrakrConfig.DEFAULT_VERIFICATION_URL,
            qrUrl = state.verificationUrl,
            expiresAtEpochMs = state.expiresAtEpochMs,
            isLoading = state.isBusy && !state.awaitingApproval,
            isPolling = state.awaitingApproval,
            credentialsConfigured = WeTrakrConfig.isConfigured,
            statusMessage = null,
            errorMessage = errorText(state.error),
            missingCredentialsMessage = stringResource(R.string.wetrakr_missing_client),
            onStartConnection = onConnect,
            onRetryPolling = onConnect,
            onDismiss = onDismiss
        )
    }
}
