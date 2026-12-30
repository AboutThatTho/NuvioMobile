package com.nuvio.tv.ui.screens.profile

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.mobile.keyHintsShown
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * Private PIN Keypad (Discord, Dec 27): entered as on Google TV. Up and Down choose a row, which lights up as a whole;
 * Left, OK and Right then type its first, second and third digit, so nobody watching the TV sees which.
 */

/** Settings › Account & Profiles › "Private PIN Keypad" (TV only, off unless switched on). */
internal object PrivatePin {
    private const val KEY = "private_pin"
    // Beside the profile picker's other settings, in a file that already syncs.
    private fun store(context: Context) = context.applicationContext.getSharedPreferences("launcher_profile_idle", Context.MODE_PRIVATE) // sync-check: ok: LauncherSettingsSync carries it

    fun on(context: Context) = store(context).getBoolean(KEY, false)
    fun set(context: Context, on: Boolean) = store(context).edit().putBoolean(KEY, on).apply()
}

/** Whether PINs are typed on the private keypad here: it needs a remote. */
@Composable
internal fun rememberPrivatePin(): Boolean {
    val context = LocalContext.current
    return remember { PrivatePin.on(context) } && keyHintsShown
}

/** Which row is lit, and what a press of the remote means. */
internal class PrivatePinKeys {
    var row by mutableIntStateOf(0)
        private set

    /** The next PIN, or the next try, starts at the first row again. */
    fun startOver() { row = 0 }

    /** The digit [keyCode] types, or null when it types none (it may have moved to another row). */
    fun press(keyCode: Int): Char? {
        val column = when {
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> 0
            isProfileSelectKey(keyCode) -> 1
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> 2
            keyCode == KeyEvent.KEYCODE_DPAD_UP -> { row = (row - 1).coerceAtLeast(0); return null }
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN && row == 2 -> return '0'
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> { row++; return null }
            else -> return null
        }
        return '1' + row * 3 + column
    }

    /**
     * Takes every arrow, OK and Back, so nothing else on the page moves. Only a fresh press counts: a held key would
     * type the same digit again. Back takes the last digit away, then leaves.
     */
    fun handle(event: KeyEvent, empty: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit, onLeave: () -> Unit): Boolean {
        val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
        val moves = event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER || isProfileSelectKey(event.keyCode)
        if (!back && !moves) return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        when {
            moves -> press(event.keyCode)?.let(onDigit)
            empty -> onLeave()
            else -> onDelete()
        }
        return true
    }
}

/** The keypad itself: only the lit row shows, never a single digit. */
@Composable
internal fun PrivatePinPad(row: Int, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { // As the remote's Left and Right
        Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            repeat(3) { index ->
                val lit = index == row
                val shape = RoundedCornerShape(NuvioTheme.radii.md)
                Column(
                    Modifier.clip(shape)
                        .background(if (lit) NuvioTheme.colors.FocusBackground else Color.Transparent)
                        .then(if (lit) Modifier.border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape) else Modifier) // theme-check: ok: a row of digits, not a button; only the pad takes the remote
                        .padding(vertical = NuvioTheme.spacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row { repeat(3) { PadDigit('1' + index * 3 + it, lit) } }
                    if (index == 2) PadDigit('0', lit)
                }
            }
        }
    }
}

@Composable
private fun PadDigit(digit: Char, lit: Boolean) = Box(Modifier.size(72.dp, 38.dp), contentAlignment = Alignment.Center) {
    Text(
        digit.toString(),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (lit) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary
    )
}

/**
 * A PIN of [length] digits on the private keypad, checked as soon as the last one is in. [wrongCount] goes up by one
 * for every wrong try, which empties it.
 */
@Composable
internal fun PrivatePinDialog(title: String, subtitle: String?, length: Int, wrongCount: Int, onDone: (String) -> Unit, onClose: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    val keys = remember { PrivatePinKeys() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusAfterFrames() }
    val entered = stringResource(R.string.profile_pin_enter)
    NuvioDialog(onDismiss = onClose, title = title, subtitle = subtitle, suppressFirstKeyUp = false) {
        // From Android 13 Back comes to the dialog itself, not as a key.
        BackHandler(enabled = pin.isNotEmpty()) { pin = pin.dropLast(1) }
        Column(
            Modifier.fillMaxWidth().focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    keys.handle(event.nativeKeyEvent, pin.isEmpty(), onDelete = { pin = pin.dropLast(1) }, onLeave = onClose, onDigit = {
                        pin += it
                        if (pin.length >= length) { val typed = pin; pin = ""; keys.startOver(); onDone(typed) }
                    })
                }
                .focusable() // theme-check: ok: the lit row is the highlight
                .semantics { contentDescription = entered },
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                repeat(length) {
                    Box(
                        Modifier.size(NuvioTheme.spacing.md).clip(CircleShape)
                            .background(if (it < pin.length) NuvioTheme.colors.TextPrimary else Color.Transparent)
                            .border(NuvioTheme.spacing.xxs, if (it < pin.length) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary, CircleShape)
                    )
                }
            }
            PrivatePinPad(keys.row)
            val wrong = wrongCount > 0 && pin.isEmpty()
            Text(
                stringResource(if (wrong) R.string.servers_pin_wrong else R.string.private_pin_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = if (wrong) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** "Private PIN Keypad", in Settings › Account & Profiles (TV only). */
@Composable
internal fun PrivatePinRow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(PrivatePin.on(context)) }
    SettingsToggleRow(
        title = stringResource(R.string.private_pin_title),
        subtitle = stringResource(R.string.private_pin_subtitle),
        checked = on,
        onToggle = { on = !on; PrivatePin.set(context, on) },
        modifier = modifier
    )
}

/** Asks for a PIN that has [length] digits: on the private keypad when it is switched on, else as typed text. */
@Composable
internal fun PinInputDialog(
    title: String, hint: String, confirmLabel: String, length: Int, wrong: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit,
    maxLength: Int = Int.MAX_VALUE,
    /** Another value empties the box, for the next PIN. The private keypad empties itself. */
    step: Int = 0
) {
    if (rememberPrivatePin()) PrivatePinDialog(title, null, length, if (wrong) 1 else 0, onConfirm, onDismiss)
    else key(step) { TextInputDialog(title = title, initial = "", hint = hint, confirmLabel = confirmLabel, numeric = true, maxLength = maxLength, onDismiss = onDismiss, onConfirm = onConfirm) }
}

/** Chooses a PIN of four digits, as a profile's: typed twice, and saved by [onSave] when both are the same. */
@Composable
internal fun NewPinDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var step by remember { mutableIntStateOf(0) } // Each step starts with an empty box
    val new = stringResource(R.string.iptv_settings_new_pin)
    PinInputDialog(
        title = stringResource(problem ?: if (first == null) R.string.iptv_settings_new_pin else R.string.profile_pin_overlay_confirm_heading),
        hint = if (first == null) stringResource(R.string.profile_pin_enter) else new,
        confirmLabel = stringResource(if (first == null) R.string.iptv_settings_next else R.string.action_save),
        length = ProfilePinLength, wrong = false, step = step, maxLength = ProfilePinLength, onDismiss = onDismiss,
        onConfirm = { typed ->
            val pin = typed.trim()
            problem = null
            when {
                pin.length != ProfilePinLength || !pin.all(Char::isDigit) -> problem = R.string.profile_pin_enter
                first == null -> first = pin
                first == pin -> onSave(pin)
                else -> { first = null; problem = R.string.profile_pin_overlay_mismatch }
            }
            step++
        }
    )
}
