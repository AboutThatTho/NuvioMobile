package com.nuvio.tv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.deeplink.AreaLink.Area
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvSearch
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.ui.util.tryRequestFocus

/** What the box says: where on the TV it searches. */
@Composable
private fun Area.hint(): String = when (this) {
    Area.MAIN -> stringResource(R.string.search_placeholder)
    Area.LIVE_TV -> stringResource(R.string.search_placeholder_live)
    Area.NUTUBE -> "${stringResource(R.string.nav_search)}  •  ${stringResource(R.string.button_mapper_page_nutube)}"
    Area.MUSIC -> "${stringResource(R.string.nav_search)}  •  ${stringResource(R.string.music_nav_label)}"
}

/** The remote's search box, closed: a tap opens [TvSearchPage]. */
@Composable
internal fun TvSearchButton(search: TvSearch, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm).nuvioFieldLook(false).clickable(role = Role.Button, onClick = onOpen)
        .heightIn(min = 48.dp).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
) {
    Icon(Icons.Default.Search, null, tint = NuvioTheme.colors.TextSecondary)
    Hint(search.area)
}

@Composable
private fun Hint(area: Area) = Text(area.hint(), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)

/** Typing a search for the TV on the phone's keyboard, over the TV's recent ones. [onClose] brings the remote back, to choose a result. */
@Composable
internal fun ColumnScope.TvSearchPage(search: TvSearch, send: (PhoneSays) -> Unit, onClose: () -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.tryRequestFocus() }
    BackHandler(onBack = onClose)
    fun go(what: String) {
        if (what.isBlank()) return
        send(PhoneSays.Search(what.trim(), search.area))
        onClose()
    }
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        BasicTextField(
            words, { words = it.take(MOST_LETTERS); send(PhoneSays.Type(words)) }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary), cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go(words) }),
            modifier = Modifier.weight(1f).focusRequester(field).textBoxKeys(),
            decorationBox = { text ->
                Box(Modifier.nuvioFieldLook(false).fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm), Alignment.CenterStart) {
                    if (words.isEmpty()) Hint(search.area)
                    text()
                }
            }
        )
    }
    val recent = search.recent.filter { it.contains(words.trim(), ignoreCase = true) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = NuvioTheme.spacing.md)) {
        if (recent.isNotEmpty()) Text(
            stringResource(R.string.search_recent_title), Modifier.padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm).spokenHeading(),
            style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextSecondary
        )
        recent.forEach { one -> MobileSheetRow(one, onClick = { go(one) }) { Icon(Icons.Default.History, null, tint = NuvioTheme.colors.TextSecondary) } }
    }
}

private const val MOST_LETTERS = 200
