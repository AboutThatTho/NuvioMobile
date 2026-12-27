package com.nuvio.tv.livetv.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.ui.components.LocalGlassButtons
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.PROMO_EDGE
import com.nuvio.tv.ui.components.PROMO_PANEL
import com.nuvio.tv.ui.components.PROMO_TEXT
import com.nuvio.tv.ui.components.PromoChoice
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One of Setup Sync's pop-ups: a title, what it is about, [number] large when there is one, and the [choices] ([PromoChoice]).
 * In the setup's purple [inSetup]; over the rest of the app dark glass, like the side menu.
 */
@Composable
internal fun SyncDialog(title: String, body: String, onDismiss: () -> Unit, number: String? = null, warning: Boolean = false, inSetup: Boolean = false, choices: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalGlassButtons provides !inSetup) {
    NuvioDialog(
        onDismiss = onDismiss, title = "", width = 560.dp, suppressFirstKeyUp = false, usePlatformDefaultWidth = false,
        containerBrush = PROMO_PANEL, containerBorderColor = PROMO_EDGE, darkGlass = !inSetup, contentPadding = 28.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            // The dialog's own title is one line, and these are sentences in many languages.
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, lineBreak = LineBreak.Heading), color = NuvioTheme.colors.TextPrimary, modifier = Modifier.spokenHeading())
            Text(body, style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), color = if (warning) NuvioTheme.colors.Warning else NuvioTheme.colors.TextSecondary)
            if (number != null) {
                val large = MaterialTheme.typography.headlineLarge
                Text(number, style = if (inSetup) large.copy(brush = Brush.horizontalGradient(PROMO_TEXT)) else large, color = if (inSetup) Color.Unspecified else NuvioTheme.colors.TextPrimary)
            }
        }
        Column(
            // Room for the highlighted tile, which grows a little: the scroll clips at its edges.
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = NuvioTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), content = choices
        )
    }
}

/** "123456" as "123 456", easier to compare across a room. */
private fun spaced(digits: String) = digits.chunked(3).joinToString(" ")

/** Shown while this device waits to be let in: by another device (both show the same number), or with the recovery code. */
@Composable
internal fun SetupJoinDialog(vault: SetupVault, inSetup: Boolean = false) {
    val state by vault.join.collectAsState()
    val join = state ?: return
    var typing by remember { mutableStateOf(false) }
    var startingOver by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(join.digits, join.confirmed, typing, startingOver) { delay(80); runCatching { first.requestFocus() } }
    when {
        typing -> TextInputDialog(
            title = stringResource(R.string.setup_vault_code), initial = "", hint = stringResource(R.string.setup_vault_code_hint),
            confirmLabel = stringResource(R.string.setup_continue), onDismiss = { typing = false }, onConfirm = { typing = false; vault.useCode(it) }
        )
        startingOver -> SyncDialog(stringResource(R.string.setup_vault_start_over), stringResource(R.string.setup_vault_start_over_body), onDismiss = { startingOver = false }, inSetup = inSetup) {
            PromoChoice(stringResource(R.string.action_cancel), Modifier.focusRequester(first)) { startingOver = false }
            PromoChoice(stringResource(R.string.setup_vault_start_over)) { startingOver = false; vault.startOver() }
        }
        join.digits != null -> SyncDialog(
            stringResource(R.string.setup_vault_join_title),
            stringResource(if (join.confirmed) R.string.setup_vault_confirm_there else R.string.setup_vault_compare),
            onDismiss = vault::cancelSignIn, number = spaced(join.digits), inSetup = inSetup
        ) {
            if (!join.confirmed) {
                PromoChoice(stringResource(R.string.setup_vault_match), Modifier.focusRequester(first)) { vault.answerDigits(true) }
                PromoChoice(stringResource(R.string.setup_vault_no_match)) { vault.answerDigits(false) }
            } else PromoChoice(stringResource(R.string.action_cancel), Modifier.focusRequester(first)) { vault.cancelSignIn() }
        }
        else -> SyncDialog(
            stringResource(R.string.setup_vault_join_title),
            when {
                join.busy -> stringResource(R.string.iptv_settings_syncing)
                join.wrongCode -> stringResource(R.string.setup_vault_code_wrong)
                else -> stringResource(R.string.setup_vault_join_body)
            },
            onDismiss = vault::cancelSignIn, warning = join.wrongCode, inSetup = inSetup
        ) {
            PromoChoice(stringResource(R.string.setup_vault_use_code), Modifier.focusRequester(first)) { typing = true }
            PromoChoice(stringResource(R.string.setup_vault_start_over)) { startingOver = true }
            PromoChoice(stringResource(R.string.setup_sync_later)) { vault.cancelSignIn() }
        }
    }
}

/** "Add a Device": waits for a new device of this account and compares numbers with it. */
@Composable
internal fun SetupApproveDialog(vault: SetupVault, onClose: () -> Unit) {
    val state by vault.approval.collectAsState()
    DisposableEffect(vault) { vault.startApproving(); onDispose { vault.stopApproving() } }
    val approval = state ?: SetupApproval()
    val first = remember { FocusRequester() }
    LaunchedEffect(approval) { delay(80); runCatching { first.requestFocus() } }
    SyncDialog(
        stringResource(R.string.setup_vault_add),
        approval.message ?: stringResource(if (approval.done) R.string.setup_vault_added else if (approval.digits != null) R.string.setup_vault_compare else R.string.setup_vault_looking),
        onDismiss = onClose, number = approval.digits?.let(::spaced), warning = approval.message != null
    ) {
        if (approval.digits != null) {
            PromoChoice(stringResource(R.string.setup_vault_match), Modifier.focusRequester(first)) { vault.approveVisitor() }
            PromoChoice(stringResource(R.string.setup_vault_no_match)) { onClose() }
        } else {
            if (approval.message != null) PromoChoice(stringResource(R.string.setup_sync_retry)) { vault.startApproving() }
            PromoChoice(stringResource(R.string.action_close), Modifier.focusRequester(first)) { onClose() }
        }
    }
}

/** Makes and shows a new recovery code. It says first that the old one stops working. */
@Composable
internal fun SetupCodeDialog(vault: SetupVault, onClose: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(code) { delay(80); runCatching { first.requestFocus() } }
    SyncDialog(
        stringResource(R.string.setup_vault_code),
        stringResource(if (failed) R.string.iptv_status_sync_unreachable else if (code != null) R.string.setup_vault_code_body else R.string.setup_vault_code_new_body),
        onDismiss = onClose, number = code, warning = failed
    ) {
        if (code != null) PromoChoice(stringResource(R.string.setup_vault_code_saved), Modifier.focusRequester(first)) { onClose() }
        else {
            PromoChoice(stringResource(R.string.setup_vault_code_show), Modifier.focusRequester(first)) {
                if (!busy) {
                    busy = true
                    scope.launch { code = vault.newCode(); failed = code == null; busy = false }
                }
            }
            PromoChoice(stringResource(R.string.action_cancel)) { onClose() }
        }
    }
}

/** "Your Devices": which devices sync, and taking a lost one out. That ends the recovery code, so a new one is offered. */
@Composable
internal fun SetupDevicesDialog(vault: SetupVault, onClose: () -> Unit) {
    var showingCode by remember { mutableStateOf(false) }
    if (showingCode) return SetupCodeDialog(vault, onClose)
    var devices by remember { mutableStateOf<List<SetupDevice>?>(null) }
    var chosen by remember { mutableStateOf<SetupDevice?>(null) }
    var removed by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { devices = vault.devices(); failed = devices == null; busy = false }
    LaunchedEffect(devices, chosen, removed, failed, busy) { delay(80); runCatching { first.requestFocus() } }
    val one = chosen
    val others = devices.orEmpty().filter { !it.here }
    val syncing = stringResource(R.string.iptv_settings_syncing)
    val unreachable = stringResource(R.string.iptv_status_sync_unreachable)
    when {
        one != null && removed -> SyncDialog(stringResource(R.string.setup_vault_devices), stringResource(R.string.setup_vault_remove_done, one.name), onDismiss = onClose) {
            PromoChoice(stringResource(R.string.setup_vault_code), Modifier.focusRequester(first)) { showingCode = true }
            PromoChoice(stringResource(R.string.action_close)) { onClose() }
        }
        one != null -> SyncDialog(
            stringResource(R.string.setup_vault_remove_title, one.name),
            if (busy) syncing else if (failed) unreachable else stringResource(R.string.setup_vault_remove_body),
            // It can't be stopped halfway, and the recovery code comes after it.
            onDismiss = { if (!busy) { chosen = null; failed = false } }, warning = failed && !busy
        ) {
            if (!busy) {
                PromoChoice(stringResource(R.string.action_cancel), Modifier.focusRequester(first)) { chosen = null; failed = false }
                PromoChoice(stringResource(R.string.setup_vault_remove)) {
                    busy = true
                    scope.launch { removed = vault.remove(one.id); failed = !removed; busy = false }
                }
            }
        }
        else -> SyncDialog(
            stringResource(R.string.setup_vault_devices),
            when {
                busy -> syncing
                failed -> unreachable
                others.isEmpty() -> stringResource(R.string.setup_vault_devices_alone)
                else -> stringResource(R.string.setup_vault_devices_body, devices.orEmpty().firstOrNull { it.here }?.name.orEmpty())
            },
            onDismiss = onClose, warning = failed
        ) {
            val dates = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, LocalConfiguration.current.locales[0])
            others.forEachIndexed { i, device ->
                PromoChoice(
                    stringResource(R.string.setup_vault_devices_added, device.name, dates.format(java.util.Date(device.addedMs))),
                    if (i == 0) Modifier.focusRequester(first) else Modifier
                ) { chosen = device }
            }
            PromoChoice(stringResource(R.string.action_close), if (others.isEmpty()) Modifier.focusRequester(first) else Modifier) { onClose() }
        }
    }
}

/** Once, for someone who synced before: where the setup is kept now. */
@Composable
internal fun SetupMovedDialog(onAnswer: (turnOff: Boolean) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    SyncDialog(stringResource(R.string.setup_vault_moved_title), stringResource(R.string.setup_vault_moved_body), onDismiss = { onAnswer(false) }) {
        PromoChoice(stringResource(R.string.action_close), Modifier.focusRequester(first)) { onAnswer(false) }
        PromoChoice(stringResource(R.string.setup_vault_turn_off)) { onAnswer(true) }
    }
}
