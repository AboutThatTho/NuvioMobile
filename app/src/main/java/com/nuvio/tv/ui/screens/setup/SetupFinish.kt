@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.setup

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.AccessibilityWatchdog
import com.nuvio.tv.core.launcher.LauncherIdleCompile
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import com.nuvio.tv.ui.components.PromoChoice

/** The finish screen needs the on-device ADB access the setup gives: without it nothing can compile the app. */
internal fun canOptimizeNow(context: android.content.Context): Boolean = AccessibilityWatchdog.canWriteSecureSettings(context)

/**
 * Last screen of the first-run setup: optimize the app now (about a minute, then Home is smooth from the start), or
 * leave it for the first time the TV goes to standby. [onBack] returns to the screen before; [onDone] ends the
 * wizard, after the compile when the person chose it.
 */
@Composable
internal fun SetupFinish(onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    var working by remember { mutableStateOf(false) }
    // Back would leave the compile running behind a screen that no longer shows it.
    BackHandler { if (!working) onBack() }
    LaunchedEffect(working) {
        if (!working) return@LaunchedEffect
        LauncherIdleCompile.request(context)
        LauncherIdleCompile.runNow(context)
        // It sets "running" before it returns; if it couldn't start, running is already false and this passes at once.
        withTimeoutOrNull(6 * 60_000L) { LauncherIdleCompile.running.first { !it } }
        onDone()
    }
    val primary = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); repeat(8) { if (primary.tryRequestFocus()) return@LaunchedEffect; delay(150) } }
    SetupPage(stringResource(R.string.setup_finish_title), stringResource(R.string.setup_finish_body)) {
        if (working) SetupPageBusy(stringResource(R.string.setup_finish_working))
        else {
            PromoChoice(
                stringResource(R.string.setup_finish_optimize), Modifier.focusRequester(primary),
                stringResource(R.string.setup_finish_optimize_note), Icons.Default.Speed
            ) { working = true }
            PromoChoice(stringResource(R.string.setup_sync_later), note = stringResource(R.string.setup_finish_skip_hint), icon = Icons.Default.Schedule) {
                LauncherIdleCompile.request(context)
                onDone()
            }
        }
    }
}
