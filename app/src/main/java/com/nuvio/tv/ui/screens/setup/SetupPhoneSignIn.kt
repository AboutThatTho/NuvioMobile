package com.nuvio.tv.ui.screens.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.core.launcher.PhoneSignInBridge
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.ui.screens.account.AccountViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Nuvio's QR sign-in without its screen, for the first-run phone setup: starts the QR login and hands its link to the
 * phone page ([PhoneSignInBridge]). Calls [onFinished] once signed in, or when it is skipped on the phone or the TV.
 * Same steps as AuthQrSignInScreen: start, exchange once approved, start again when a code fails or runs out.
 */
@Composable
internal fun SetupPhoneSignIn(onFinished: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val finish by rememberUpdatedState(onFinished)
    var finished by remember { mutableStateOf(false) }

    fun done() {
        if (finished) return
        finished = true
        PhoneSignInBridge.pending.value = false
        PhoneSignInBridge.url.value = null
        // As the sign-in screen's "continue without": no half-made session is left behind.
        if (viewModel.uiState.value.authState !is AuthState.FullAccount) viewModel.signOut()
        viewModel.clearQrLoginSession()
        finish()
    }

    DisposableEffect(Unit) {
        PhoneSignInBridge.pending.value = true
        onDispose {
            PhoneSignInBridge.pending.value = false
            PhoneSignInBridge.url.value = null
            if (!finished) viewModel.clearQrLoginSession()
        }
    }
    // Collected, not keyed on what is drawn: while the user flips the TV's switches in its Settings nothing here is
    // redrawn, and the sign-in has to go on all the same.
    LaunchedEffect(Unit) {
        viewModel.uiState.map { SignInStep(it.authState, it.qrLoginUrl, it.qrLoginCode, it.isLoading, it.error, it.qrLoginExpiresAtMillis, it.qrLoginStatus) }
            .distinctUntilChanged().collectLatest { now ->
                if (finished) return@collectLatest
                if (now.auth is AuthState.FullAccount) return@collectLatest done()
                PhoneSignInBridge.url.value = now.url
                if (now.auth is AuthState.Loading || now.busy) return@collectLatest
                if (now.code.isNullOrBlank()) {
                    if (!now.error.isNullOrBlank()) delay(RETRY_MS)
                } else {
                    if (now.status?.contains("approved", ignoreCase = true) == true) viewModel.exchangeQrLogin()
                    val end = now.expiresAt ?: return@collectLatest
                    delay((end - System.currentTimeMillis()).coerceAtLeast(0) + RETRY_MS)
                }
                viewModel.startQrLogin()
            }
    }
    LaunchedEffect(Unit) { PhoneSignInBridge.skipRequests.collect { done() } }
}

private data class SignInStep(
    val auth: AuthState, val url: String?, val code: String?, val busy: Boolean, val error: String?, val expiresAt: Long?, val status: String?
)

private const val RETRY_MS = 5_000L
