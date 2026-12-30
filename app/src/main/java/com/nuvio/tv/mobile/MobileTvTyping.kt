package com.nuvio.tv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvField
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.delay

/**
 * This phone's keyboard for the text box that is open on the TV: each letter shows there as it is typed, and a search's
 * suggestions show here. [onClose]: put away, or done; the remote is next, to choose a result.
 */
@Composable
internal fun ColumnScope.TvTypingPage(tv: String, box: OnTvField, send: (PhoneSays) -> Unit, onClose: () -> Unit) {
    val secret = box.kind == OnTvField.Kind.PASSWORD || box.kind == OnTvField.Kind.PIN
    var words by remember(box.number) { mutableStateOf(TextFieldValue(box.words, TextRange(box.words.length))) }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(box.number) { field.tryRequestFocus(); keyboard?.show() }
    // Typed or picked on the TV meanwhile, or not taken there as typed here.
    if (!secret) LaunchedEffect(box.words, words.text) {
        delay(SETTLES_MS)
        if (box.words != words.text) words = TextFieldValue(box.words, TextRange(box.words.length))
    }
    BackHandler(onBack = onClose)
    fun done(what: String) {
        send(PhoneSays.Type(what, box.number, done = true))
        onClose()
    }
    TvName(tv)
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.xl, top = NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        BasicTextField(
            words,
            {
                val typed = it.copy(text = it.text.take(MOST_LETTERS))
                if (typed.text != words.text) send(PhoneSays.Type(typed.text, box.number))
                words = typed
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary), cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = box.suggestions != null,
                keyboardType = when (box.kind) {
                    OnTvField.Kind.TEXT -> KeyboardType.Text
                    OnTvField.Kind.NUMBER -> KeyboardType.Number
                    OnTvField.Kind.PIN -> KeyboardType.NumberPassword
                    OnTvField.Kind.PASSWORD -> KeyboardType.Password
                },
                imeAction = if (box.suggestions != null) ImeAction.Search else ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onSearch = { done(words.text) }, onDone = { done(words.text) }),
            modifier = Modifier.weight(1f).focusRequester(field).textBoxKeys(),
            decorationBox = { text -> TvTextBox(empty = words.text.isEmpty(), hint = if (box.suggestions != null) stringResource(R.string.nav_search) else "", text) }
        )
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = NuvioTheme.spacing.sm)) {
        // Before anything is typed the TV offers what was searched for before.
        val icon = if (words.text.isBlank()) Icons.Default.History else Icons.Default.Search
        box.suggestions.orEmpty().forEach { one -> MobileSheetRow(one, onClick = { done(one) }) { Icon(icon, null, tint = NuvioTheme.colors.TextSecondary) } }
    }
}

/** What a text box on these pages looks like round its [text]; [hint] while it is [empty]. */
@Composable
internal fun TvTextBox(empty: Boolean, hint: String, text: @Composable () -> Unit) =
    Box(Modifier.nuvioFieldLook(false).fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm), Alignment.CenterStart) {
        if (empty && hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        text()
    }

private const val MOST_LETTERS = 1_000
/** The TV's words are behind what was typed here for this long. */
private const val SETTLES_MS = 1_500L
