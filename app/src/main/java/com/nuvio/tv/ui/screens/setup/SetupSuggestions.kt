@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.TvSetupViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.delay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.ui.text.font.FontWeight
import com.nuvio.tv.ui.components.PROMO_TEXT
import com.nuvio.tv.ui.components.PromoChoice

/**
 * End of the first-run setup: the TV check from Settings → Playback → Set up for this TV, with its suggested changes
 * to accept or leave, or Back ([onBack]) to the screen before. Moves straight on ([onDone]) when nothing needs changing.
 */
@Composable
internal fun SetupSuggestions(onBack: () -> Unit, onDone: () -> Unit, viewModel: TvSetupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.check() }
    BackHandler { onBack() }
    val facts = state.facts
    val changes = state.items.filter { it.needsChange }
    LaunchedEffect(facts, changes.isEmpty()) { if (facts != null && changes.isEmpty()) onDone() }
    if (facts == null || changes.isEmpty()) return

    val primary = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); repeat(8) { if (primary.tryRequestFocus()) return@LaunchedEffect; delay(150) } }
    SetupPage(stringResource(R.string.setup_suggest_title), stringResource(R.string.setup_suggest_body)) {
        Column(Modifier.promoCard(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            changes.forEach { item ->
                Column {
                    Text(item.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = NuvioTheme.colors.TextPrimary)
                    Text(
                        stringResource(R.string.tv_setup_row_change, item.now, item.suggested),
                        style = MaterialTheme.typography.bodyMedium, color = PROMO_TEXT.first()
                    )
                    // A long list has to fit above the answers without scrolling: a remote can't reach text.
                    if (changes.size <= MOST_WITH_REASONS) Text(item.reason, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
                }
            }
        }
        PromoChoice(
            stringResource(R.string.setup_suggest_apply), Modifier.focusRequester(primary),
            stringResource(R.string.setup_suggest_apply_note), Icons.Default.Check
        ) { viewModel.applyAll { onDone() } }
        PromoChoice(stringResource(R.string.setup_suggest_keep), note = stringResource(R.string.setup_suggest_keep_note), icon = Icons.Default.Schedule, onClick = onDone)
    }
}

/** With more changes than this each shows only what changes, not why (Settings → Playback has the reasons). */
private const val MOST_WITH_REASONS = 2
