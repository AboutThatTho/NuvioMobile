package com.nuvio.tv.ui.screens.stream

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.player.StreamListChoice
import com.nuvio.tv.core.player.StreamListFilter
import com.nuvio.tv.core.player.StreamListTally
import com.nuvio.tv.core.player.StreamTagGroup
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.data.local.setStreamListWords
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMenuWidth
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.screens.collection.NuvioTextField
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.home.isSelectKey
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The keywords kept for this profile. */
@HiltViewModel
class StreamListWordsViewModel @Inject constructor(private val settings: PlayerSettingsDataStore) : ViewModel() {
    val words = settings.playerSettings.map { it.streamListWords }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun save(words: List<String>) {
        viewModelScope.launch { settings.setStreamListWords(words) }
    }
}

/** What the source list and the player's Sources panel give the Filter & Sort button. */
internal class StreamListControls(
    val choice: StreamListChoice,
    /** Changes when the sources do, so they are counted again. */
    val sources: Any,
    val onChoice: (StreamListChoice) -> Unit,
    val tally: (StreamListChoice, List<String>) -> StreamListTally
)

/** Filter & Sort, in front of the source chips. Lit while a filter is on, with how many. */
@Composable
internal fun StreamListFilterButton(controls: StreamListControls, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val choice = controls.choice
    val name = stringResource(R.string.stream_filter_menu)
    NuvioRoundButton(
        icon = Icons.Default.FilterList,
        label = if (choice.filtering) counted(name, choice.filters) else name,
        onClick = { open = true },
        selected = choice.filtering,
        named = true,
        modifier = modifier.padding(start = NuvioTheme.spacing.sm), // The source cards' edge
        content = if (choice.filtering) { { FiltersOn(choice.filters, name) } } else null
    )
    if (open) StreamListFilterMenu(controls) { open = false }
}

/** The source chips with Filter & Sort in front; [chips] is given what the arrow does at their start. */
@Composable
internal fun SourceChipsRow(controls: StreamListControls?, chips: @Composable (toFilter: (() -> Unit)?) -> Unit) {
    if (controls == null) return chips(null)
    val button = remember { FocusRequester() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StreamListFilterButton(controls, Modifier.focusRequester(button))
        Box(Modifier.weight(1f)) { chips { runCatching { button.requestFocus() } } }
    }
}

@Composable
private fun FiltersOn(count: Int, name: String) =
    Row(Modifier.semantics { contentDescription = name }, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(count.toString(), maxLines = 1, style = MaterialTheme.typography.labelMedium)
    }

@Composable
private fun StreamListFilterMenu(controls: StreamListControls, onDismiss: () -> Unit) {
    val keep: StreamListWordsViewModel = hiltViewModel()
    val words by keep.words.collectAsStateWithLifecycle()
    StreamListFilterDialog(controls, words, keep::save, onDismiss)
}

@Composable
internal fun StreamListFilterDialog(
    controls: StreamListControls,
    words: List<String>,
    onWords: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val choice = controls.choice
    var typing by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val removing = remember { booleanArrayOf(false) } // A held OK took the last word's button away: letting go mustn't press Add Word
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    // Reading hundreds of names takes a moment on a TV: off the main thread.
    val tally by produceState<StreamListTally?>(null, controls.sources, choice, words) {
        value = withContext(Dispatchers.Default) { controls.tally(choice, words) }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.stream_filter_menu),
        subtitle = tally?.let { "${it.shown} / ${it.all}" },
        width = NuvioMenuWidth
    ) {
        Column(
            Modifier.weight(1f, fill = false).onPreviewKeyEvent { event ->
                if (!removing[0] || !event.key.isSelectKey()) return@onPreviewKeyEvent false
                val newPress = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
                if (newPress || event.type == KeyEventType.KeyUp) removing[0] = false
                !newPress
            }.verticalScroll(rememberScrollState()).padding(vertical = NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            NuvioMenuHeading(stringResource(R.string.library_filter_sort))
            Choices {
                StreamListSort.entries.forEach { sort ->
                    NuvioTab(
                        stringResource(sort.label), selected = sort == choice.sort, compact = true,
                        onClick = { controls.onChoice(choice.copy(sort = sort)) },
                        modifier = if (sort == choice.sort) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
            // Always there: appearing with the first filter, it would push the highlighted one down
            NuvioMenuRow(stringResource(R.string.stream_filter_clear), modifier = Modifier.focusProperties { canFocus = choice.filtering }, enabled = choice.filtering, onClick = {
                first.requestFocus()
                controls.onChoice(choice.cleared())
            })
            val counted = tally
            if (counted != null) StreamTagGroup.entries.forEach { group ->
                val tags = counted.tags.filterKeys { it.group == group }
                if (tags.isEmpty()) return@forEach
                NuvioMenuHeading(stringResource(group.label))
                Choices {
                    tags.forEach { (tag, count) ->
                        NuvioTab(
                            counted(tag.label, count), selected = tag in choice.tags, compact = true, leading = tick(tag in choice.tags),
                            onClick = { controls.onChoice(choice.toggled(tag)) }
                        )
                    }
                }
            }
            NuvioMenuHeading(stringResource(R.string.stream_filter_words))
            Choices {
                words.forEach { word ->
                    NuvioTab(
                        counted(word, counted?.words?.get(word)), selected = word in choice.words, compact = true, leading = tick(word in choice.words),
                        onClick = { controls.onChoice(choice.toggled(word)) },
                        onLongClick = {
                            removing[0] = word == words.last() // Any other: the next word takes over its button, which knows of the hold
                            if (word in choice.words) controls.onChoice(choice.toggled(word))
                            onWords(words - word)
                        }
                    )
                }
                if (words.size < StreamListFilter.MOST_WORDS) {
                    NuvioTab(stringResource(R.string.stream_filter_add_word), selected = false, compact = true, onClick = { typing = true })
                }
            }
            Text(
                stringResource(if (words.isEmpty()) R.string.stream_filter_words_hint else R.string.stream_filter_words_remove),
                style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary
            )
        }
    }
    if (typing) StreamWordDialog(onDismiss = { typing = false }) { word ->
        typing = false
        val same = words.firstOrNull { it.equals(word, ignoreCase = true) }
        if (same == null) onWords(words + word)
        if ((same ?: word) !in choice.words) controls.onChoice(choice.toggled(same ?: word))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(content: @Composable () -> Unit) = FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
) { content() }

/** Highlighted, a filter that is on looks like any other: the tick tells them apart. */
private fun tick(on: Boolean): (@Composable () -> Unit)? =
    if (on) { { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) } } else null

private fun counted(name: String, count: Int?): String = if (count == null) name else "$name  $count"

@Composable
private fun StreamWordDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocusAfterFrames() }
    val word = StreamListFilter.wordOf(typed)
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.stream_filter_add_word),
        subtitle = stringResource(R.string.stream_filter_words_hint),
        width = NuvioMenuWidth
    ) {
        NuvioTextField(
            value = typed, onValueChange = { typed = it.take(StreamListFilter.LONGEST_WORD) },
            modifier = Modifier.fillMaxWidth(), focusRequester = field
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            NuvioMenuRow(stringResource(R.string.cd_add), modifier = Modifier.weight(1f), enabled = word != null, onClick = { word?.let(onAdd) })
            NuvioMenuRow(stringResource(R.string.action_cancel), modifier = Modifier.weight(1f), onClick = onDismiss)
        }
    }
}

/** In place of the sources when the filters leave none. */
@Composable
internal fun NoStreamMatches(modifier: Modifier = Modifier) = Text(
    stringResource(R.string.stream_filter_no_match), modifier.padding(NuvioTheme.spacing.xxl),
    style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.extendedColors.textSecondary
)

internal val StreamListSort.label: Int
    get() = when (this) {
        StreamListSort.SOURCE_ORDER -> R.string.stream_sort_source_order
        StreamListSort.BEST_QUALITY_FIRST -> R.string.stream_sort_best_first
        StreamListSort.LARGEST_FIRST -> R.string.debrid_stream_sort_largest
        StreamListSort.SMALLEST_FIRST -> R.string.debrid_stream_sort_smallest
    }

private val StreamTagGroup.label: Int
    get() = when (this) {
        StreamTagGroup.RESOLUTION -> R.string.usenet_filter_resolution
        StreamTagGroup.SOURCE -> R.string.usenet_filter_source
        StreamTagGroup.HDR -> R.string.debrid_stream_hdr_title
        StreamTagGroup.AUDIO -> R.string.audio_section
        StreamTagGroup.CODEC -> R.string.stream_info_codec
    }
