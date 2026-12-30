package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.clearOfFades
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import com.nuvio.tv.ui.components.nuvioRowLook
import com.nuvio.tv.ui.components.NuvioButtonLook
import com.nuvio.tv.livetv.ui.LiveLook
import com.nuvio.tv.livetv.ui.LiveType
import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.TABLET_DP
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.MobileTouchDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.spokenCursor
import com.nuvio.tv.livetv.ui.spokenSwitch
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** The parts of a group's line, left to right. */
private enum class GroupControl { TOGGLE, SORT, RENAME, UP, DOWN }

/** Where the highlight is: a control on a group's line, or a footer action. */
private sealed interface PanelSpot {
    data class Line(val index: Int, val control: GroupControl) : PanelSpot
    /** Tidy View (only while it's on): a part's switch, or a hidden genre / director (OK brings it back). */
    data class Part(val index: Int) : PanelSpot
    data class Hidden(val index: Int) : PanelSpot
    data object SelectAll : PanelSpot
    data object DeselectAll : PanelSpot
    data object Reset : PanelSpot
    data object Done : PanelSpot
    data object AllSettings : PanelSpot
}

/**
 * Manage VOD Groups: show or hide, rename and reorder your provider's groups on the On Demand
 * page. With the remote: Down/Up move to the same control on the next/previous group (to switch
 * many groups off quickly), Left/Right move along a line, Right from the last control goes to
 * Done. Down from the last group reaches Select all / Deselect all, then Reset / Done.
 * With Tidy View on, its own part comes first: a switch for each of its parts, then what you
 * hid (hold OK on a genre or director), where OK shows it again. Changes apply on Done.
 */
@Composable
internal fun ManageVodGroupsPanel(
    groups: List<VodGroupEntry>,
    /** Default Sort Order's name, shown on groups that follow it. */
    defaultSortLabel: String,
    /** Tidy View's parts and what's hidden there; null while Tidy View is off (no Tidy View part). */
    tidy: OnDemandViewModel.TidySettings? = null,
    /** Done: groups, and (with [tidy]) Tidy View's parts switched off and hidden genres / directors. */
    onDone: (List<VodGroupEntry>, Set<String>?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = NuvioTheme.colors
    val edited = remember(groups) { mutableStateListOf<VodGroupEntry>().apply { addAll(groups) } }
    val parts = remember(tidy) { mutableStateListOf<OnDemandViewModel.TidyPart>().apply { addAll(tidy?.parts.orEmpty()) } }
    val hidden = remember(tidy) { mutableStateListOf<OnDemandViewModel.TidyHiddenEntry>().apply { addAll(tidy?.hidden.orEmpty()) } }
    fun tidySet(): Set<String>? = tidy?.let { parts.filter { !it.on }.map { it.id }.toSet() + hidden.map { it.id } }
    val tidyBefore = remember(tidy) { tidySet() }
    var spot by remember { mutableStateOf<PanelSpot>(when {
        tidy != null -> PanelSpot.Part(0)
        groups.isEmpty() -> PanelSpot.SelectAll
        else -> PanelSpot.Line(0, GroupControl.TOGGLE)
    }) }
    // Where each spot sits in the list: Tidy View's title, its parts, "Hidden" and its lines, "Groups", then the groups.
    val hiddenStart = if (tidy != null) 1 + parts.size + 1 else 0
    val groupStart = if (tidy != null) hiddenStart + maxOf(hidden.size, 1) + 1 else 0
    // A phone: as wide as it allows, room for a finger, and the buttons for the whole list on its first line, so the
    // groups have the height. An upright one also gives a group's buttons a line of their own, under its name.
    val phone = rememberIsCompact()
    val twoLines = phone && LocalConfiguration.current.screenWidthDp < TABLET_DP
    val square = if (phone) 44.dp else 34.dp
    val head = if (phone) 1 else 0
    /** The last Tidy View spot (Up from the first group goes there). */
    fun lastTidySpot(): PanelSpot? = when {
        tidy == null -> null
        hidden.isNotEmpty() -> PanelSpot.Hidden(hidden.lastIndex)
        else -> PanelSpot.Part(parts.lastIndex)
    }
    fun firstGroupSpot(): PanelSpot = if (edited.isEmpty()) PanelSpot.SelectAll else PanelSpot.Line(0, GroupControl.TOGGLE)
    var renaming by remember { mutableStateOf<Int?>(null) }
    var sorting by remember { mutableStateOf<Int?>(null) }
    // Back with unsaved changes: ask before throwing them away.
    var confirmLeave by remember { mutableStateOf(false) }
    // All Settings leaves the same way (asking about unsaved changes), then opens Settings.
    var toSettings by remember { mutableStateOf(false) }
    val allSettings = com.nuvio.tv.ui.screens.settings.LocalAllSettings.current
    fun closed() { if (toSettings) allSettings(com.nuvio.tv.ui.screens.settings.SettingsCategory.ON_DEMAND) }
    fun leave() { if (edited.toList() != groups || tidySet() != tidyBefore) confirmLeave = true else { onDismiss(); closed() } }
    fun finish() { onDone(edited.toList(), tidySet()); closed() }
    val listState = rememberLazyListState()
    val keys = remember { FocusRequester() }

    val fade = with(LocalDensity.current) { 48.dp.roundToPx() } // listEdgeFade's longer one
    LaunchedEffect(Unit) { runCatching { keys.requestFocus() } }
    // Keep the highlighted group in view.
    LaunchedEffect(spot) {
        val line = when (val s = spot) {
            is PanelSpot.Line -> head + groupStart + s.index
            is PanelSpot.Part -> head + 1 + s.index
            is PanelSpot.Hidden -> head + hiddenStart + s.index
            else -> return@LaunchedEffect
        }
        val visible = listState.layoutInfo.visibleItemsInfo
        // By touch the line pressed is on the screen already: it stays under the finger.
        if (phone && visible.any { it.index == line }) return@LaunchedEffect
        if (line !in listState.clearOfFades(fade)) runCatching { listState.animateScrollToItem((line - 2).coerceAtLeast(0)) }
    }

    fun press(target: PanelSpot = spot) {
        spot = target
        // Pointer and remote activation share the same action; the parent consumes remote OK.
        runCatching { keys.requestFocus() }
        when (val s = target) {
            is PanelSpot.Line -> {
                val i = s.index
                val g = edited.getOrNull(i) ?: return
                when (s.control) {
                    GroupControl.TOGGLE -> edited[i] = g.copy(visible = !g.visible)
                    GroupControl.SORT -> sorting = i
                    GroupControl.RENAME -> renaming = i
                    GroupControl.UP -> if (i > 0) {
                        edited.removeAt(i); edited.add(i - 1, g); spot = s.copy(index = i - 1)
                    }
                    GroupControl.DOWN -> if (i < edited.lastIndex) {
                        edited.removeAt(i); edited.add(i + 1, g); spot = s.copy(index = i + 1)
                    }
                }
            }
            is PanelSpot.Part -> parts.getOrNull(s.index)?.let { parts[s.index] = it.copy(on = !it.on) }
            is PanelSpot.Hidden -> if (s.index in hidden.indices) {
                hidden.removeAt(s.index)
                spot = if (hidden.isEmpty()) PanelSpot.Part(parts.lastIndex) else PanelSpot.Hidden(s.index.coerceAtMost(hidden.lastIndex))
            }
            PanelSpot.SelectAll -> edited.indices.forEach { i -> edited[i] = edited[i].copy(visible = true) }
            PanelSpot.DeselectAll -> edited.indices.forEach { i -> edited[i] = edited[i].copy(visible = false) }
            PanelSpot.Reset -> onReset()
            PanelSpot.Done -> finish()
            PanelSpot.AllSettings -> { toSettings = true; leave() }
        }
    }

    Dialog(onDismissRequest = { leave() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
            Column(
                modifier = Modifier
                    .then(if (phone) Modifier.padding(NuvioTheme.spacing.sm).widthIn(max = 640.dp).fillMaxWidth() else Modifier.padding(24.dp).width(500.dp))
                    .fillMaxHeight()
                    .skinPanel(RoundedCornerShape(22.dp), border = null)
                    .padding(if (phone) NuvioTheme.spacing.md else 20.dp)
                    .focusRequester(keys)
                    .spokenCursor(when (val s = spot) {
                        is PanelSpot.Line -> edited.getOrNull(s.index)?.let { g ->
                            listOf(
                                g.displayName,
                                when (s.control) {
                                    GroupControl.TOGGLE -> stringResource(if (g.visible) R.string.iptv_gx_a11y_shown else R.string.iptv_gx_a11y_hidden)
                                    GroupControl.SORT -> stringResource(R.string.iptv_od_sort_button, sortLabel(g.sort) ?: stringResource(R.string.iptv_od_default))
                                    GroupControl.RENAME -> stringResource(R.string.iptv_od_rename_group)
                                    GroupControl.UP -> stringResource(R.string.cd_move_up)
                                    GroupControl.DOWN -> stringResource(R.string.cd_move_down)
                                }
                            )
                        }.orEmpty()
                        is PanelSpot.Part -> parts.getOrNull(s.index)?.let { p ->
                            listOf(p.label, stringResource(if (p.on) R.string.launcher_settings_on else R.string.launcher_settings_off))
                        }.orEmpty()
                        is PanelSpot.Hidden -> listOf(hidden.getOrNull(s.index)?.name, stringResource(R.string.iptv_od_unhide))
                        PanelSpot.SelectAll -> listOf(stringResource(R.string.iptv_od_select_all))
                        PanelSpot.DeselectAll -> listOf(stringResource(R.string.iptv_od_deselect_all))
                        PanelSpot.Reset -> listOf(stringResource(R.string.iptv_od_reset_default))
                        PanelSpot.Done -> listOf(stringResource(R.string.iptv_od_done))
                        PanelSpot.AllSettings -> listOf(stringResource(R.string.quick_settings_all_settings))
                    })
                    .focusable() // theme-check: ok: the whole list takes the keys; every line in it takes a finger
                    .onPreviewKeyEvent { e ->
                        if (renaming != null || sorting != null || confirmLeave) return@onPreviewKeyEvent false
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent e.key != Key.Back
                        val s = spot
                        val last = edited.lastIndex
                        when (e.key) {
                            Key.DirectionDown -> {
                                spot = when (s) {
                                    is PanelSpot.Line -> if (s.index < last) s.copy(index = s.index + 1) else PanelSpot.SelectAll
                                    is PanelSpot.Part -> when {
                                        s.index < parts.lastIndex -> s.copy(index = s.index + 1)
                                        hidden.isNotEmpty() -> PanelSpot.Hidden(0)
                                        else -> firstGroupSpot()
                                    }
                                    is PanelSpot.Hidden -> if (s.index < hidden.lastIndex) s.copy(index = s.index + 1) else firstGroupSpot()
                                    PanelSpot.SelectAll -> PanelSpot.Reset
                                    PanelSpot.DeselectAll -> PanelSpot.Done
                                    PanelSpot.Reset, PanelSpot.Done -> PanelSpot.AllSettings
                                    else -> s
                                }; true
                            }
                            Key.DirectionUp -> {
                                spot = when (s) {
                                    is PanelSpot.Line -> if (s.index > 0) s.copy(index = s.index - 1) else lastTidySpot() ?: s
                                    is PanelSpot.Part -> if (s.index > 0) s.copy(index = s.index - 1) else s
                                    is PanelSpot.Hidden -> if (s.index > 0) s.copy(index = s.index - 1) else PanelSpot.Part(parts.lastIndex)
                                    PanelSpot.Reset -> PanelSpot.SelectAll
                                    PanelSpot.Done -> PanelSpot.DeselectAll
                                    PanelSpot.AllSettings -> PanelSpot.Done
                                    else -> if (last >= 0) PanelSpot.Line(last, GroupControl.TOGGLE) else lastTidySpot() ?: s
                                }; true
                            }
                            Key.DirectionLeft -> {
                                spot = when (s) {
                                    is PanelSpot.Line -> s.copy(control = GroupControl.entries[(s.control.ordinal - 1).coerceAtLeast(0)])
                                    PanelSpot.Done -> PanelSpot.Reset
                                    PanelSpot.DeselectAll -> PanelSpot.SelectAll
                                    else -> s
                                }; true
                            }
                            Key.DirectionRight -> {
                                spot = when (s) {
                                    // Right from the last control on a line: straight to Done.
                                    is PanelSpot.Line -> if (s.control == GroupControl.DOWN) PanelSpot.Done
                                        else s.copy(control = GroupControl.entries[s.control.ordinal + 1])
                                    is PanelSpot.Part, is PanelSpot.Hidden -> PanelSpot.Done
                                    PanelSpot.Reset -> PanelSpot.Done
                                    PanelSpot.SelectAll -> PanelSpot.DeselectAll
                                    else -> s
                                }; true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (e.nativeKeyEvent.repeatCount == 0) press(); true }
                            Key.Back -> { leave(); true }
                            else -> false
                        }
                    }
            ) {
                // A finger needs no highlight (MobileNoHighlight does this for the app's own); a key brings it back.
                val lit = if (com.nuvio.tv.mobile.rememberIsPhoneDevice() && LocalInputModeManager.current.inputMode == InputMode.Touch) null else spot
                LiveText(stringResource(R.string.iptv_od_manage_groups), size = LiveType.Large, weight = FontWeight.Bold, color = colors.TextPrimary, modifier = Modifier.spokenHeading())
                Spacer(Modifier.height(6.dp))
                val hint = @Composable {
                    LiveText(
                        stringResource(R.string.iptv_od_manage_hint),
                        size = LiveType.Body, color = colors.TextSecondary, maxLines = if (phone) Int.MAX_VALUE else 1
                    )
                }
                if (!phone) {
                    hint()
                    Spacer(Modifier.height(14.dp))
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f).listEdgeFade(listState), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (phone) item(key = "all") {
                        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            hint()
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PanelButton(stringResource(R.string.iptv_od_select_all), primary = false, focused = lit == PanelSpot.SelectAll, onClick = { press(PanelSpot.SelectAll) }, modifier = Modifier.weight(1f))
                                PanelButton(stringResource(R.string.iptv_od_deselect_all), primary = false, focused = lit == PanelSpot.DeselectAll, onClick = { press(PanelSpot.DeselectAll) }, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PanelButton(stringResource(R.string.iptv_od_reset_default), primary = false, focused = lit == PanelSpot.Reset, onClick = { press(PanelSpot.Reset) }, modifier = Modifier.weight(1f))
                                PanelButton(stringResource(R.string.quick_settings_all_settings), primary = false, focused = lit == PanelSpot.AllSettings, onClick = { press(PanelSpot.AllSettings) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (tidy != null) {
                        item(key = "tidy_title") { SectionTitle(stringResource(R.string.iptv_od_tidy_view)) }
                        itemsIndexed(parts, key = { _, p -> "part_" + p.id }) { i, p ->
                            val on = lit == PanelSpot.Part(i)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (on) LiveLook.Tint.copy(alpha = 0.06f) else Color.Transparent)
                                    .spokenSwitch(p.on)
                                    .clickable(role = Role.Switch) { press(PanelSpot.Part(i)) }
                                    .then(if (phone) Modifier.heightIn(min = 48.dp) else Modifier)
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ToggleSwitch(on = p.on, focused = on, name = null, onClick = { press(PanelSpot.Part(i)) })
                                Spacer(Modifier.width(12.dp))
                                LiveText(p.label, size = LiveType.Title, maxLines = 1, color = if (p.on) colors.TextPrimary else colors.TextSecondary)
                            }
                        }
                        item(key = "tidy_hidden_title") { SectionTitle(stringResource(R.string.iptv_od_tidy_hidden)) }
                        if (hidden.isEmpty()) item(key = "tidy_hidden_none") {
                            LiveText(stringResource(com.nuvio.tv.mobile.touchHint(R.string.iptv_od_tidy_hidden_none, R.string.iptv_od_tidy_hidden_none_touch)), size = LiveType.Body, color = colors.TextTertiary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        itemsIndexed(hidden, key = { _, h -> "hidden_" + h.id }) { i, h ->
                            val on = lit == PanelSpot.Hidden(i)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (on) LiveLook.Tint.copy(alpha = 0.06f) else Color.Transparent)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    LiveText(h.name, size = LiveType.Title, maxLines = 1, color = colors.TextPrimary)
                                    LiveText(stringResource(if (h.director) R.string.iptv_od_directors else R.string.iptv_od_genres), size = LiveType.Small, color = colors.TextTertiary)
                                }
                                SortChip(label = stringResource(R.string.iptv_od_unhide), custom = false, focused = on, height = square, onClick = { press(PanelSpot.Hidden(i)) })
                            }
                        }
                        item(key = "groups_title") { SectionTitle(stringResource(R.string.iptv_od_groups)) }
                    }
                    itemsIndexed(edited, key = { _, g -> g.uid }) { i, g ->
                        val lineSpot = lit as? PanelSpot.Line
                        val onLine = lineSpot?.index == i
                        val line = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (onLine) LiveLook.Tint.copy(alpha = 0.06f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                        val name: @Composable RowScope.() -> Unit = {
                            ToggleSwitch(
                                on = g.visible,
                                focused = onLine && lineSpot?.control == GroupControl.TOGGLE,
                                name = g.displayName,
                                onClick = { press(PanelSpot.Line(i, GroupControl.TOGGLE)) }
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                LiveText(g.displayName, size = LiveType.Title, maxLines = 1, color = if (g.visible) colors.TextPrimary else colors.TextSecondary)
                                LiveText(stringResource(if (g.kind == VodKind.SERIES) R.string.iptv_od_series else R.string.iptv_od_movies), size = LiveType.Small, color = colors.TextTertiary)
                            }
                        }
                        val controls = @Composable {
                            SortChip(
                                label = sortLabel(g.sort) ?: stringResource(R.string.iptv_od_default),
                                custom = g.sort != null,
                                focused = onLine && lineSpot?.control == GroupControl.SORT,
                                height = square,
                                onClick = { press(PanelSpot.Line(i, GroupControl.SORT)) }
                            )
                            Spacer(Modifier.width(6.dp))
                            IconSquare(Icons.Default.Edit, stringResource(R.string.iptv_od_rename_group), onLine && lineSpot?.control == GroupControl.RENAME, square, onClick = { press(PanelSpot.Line(i, GroupControl.RENAME)) })
                            Spacer(Modifier.width(6.dp))
                            IconSquare(Icons.Default.KeyboardArrowUp, stringResource(R.string.cd_move_up), onLine && lineSpot?.control == GroupControl.UP, square, enabled = i > 0, onClick = { press(PanelSpot.Line(i, GroupControl.UP)) })
                            Spacer(Modifier.width(6.dp))
                            IconSquare(Icons.Default.KeyboardArrowDown, stringResource(R.string.cd_move_down), onLine && lineSpot?.control == GroupControl.DOWN, square, enabled = i < edited.lastIndex, onClick = { press(PanelSpot.Line(i, GroupControl.DOWN)) })
                        }
                        if (twoLines) Column(line, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                            Row(verticalAlignment = Alignment.CenterVertically, content = name)
                            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) { controls() }
                        } else Row(line, verticalAlignment = Alignment.CenterVertically) {
                            name()
                            controls()
                        }
                    }
                }
                Spacer(Modifier.height(if (phone) NuvioTheme.spacing.sm else 14.dp))
                if (phone) PanelButton(stringResource(R.string.iptv_od_done), primary = true, focused = lit == PanelSpot.Done, onClick = { press(PanelSpot.Done) }, modifier = Modifier.fillMaxWidth())
                else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PanelButton(stringResource(R.string.iptv_od_select_all), primary = false, focused = lit == PanelSpot.SelectAll, onClick = { press(PanelSpot.SelectAll) }, modifier = Modifier.weight(1f))
                        PanelButton(stringResource(R.string.iptv_od_deselect_all), primary = false, focused = lit == PanelSpot.DeselectAll, onClick = { press(PanelSpot.DeselectAll) }, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PanelButton(stringResource(R.string.iptv_od_reset_default), primary = false, focused = lit == PanelSpot.Reset, onClick = { press(PanelSpot.Reset) }, modifier = Modifier.weight(1f))
                        PanelButton(stringResource(R.string.iptv_od_done), primary = true, focused = lit == PanelSpot.Done, onClick = { press(PanelSpot.Done) }, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    PanelButton(stringResource(R.string.quick_settings_all_settings), primary = false, focused = lit == PanelSpot.AllSettings, onClick = { press(PanelSpot.AllSettings) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (confirmLeave) {
        val saveFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(80)
            runCatching { saveFocus.requestFocus() }
        }
        com.nuvio.tv.ui.components.NuvioDialog(
            onDismiss = { confirmLeave = false; toSettings = false; runCatching { keys.requestFocus() } },
            title = stringResource(R.string.iptv_od_save_changes),
            subtitle = stringResource(R.string.iptv_od_save_changes_hint),
            width = 520.dp
        ) {
            com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow {
                com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton(
                    text = stringResource(R.string.iptv_od_dont_save),
                    onClick = { confirmLeave = false; onDismiss(); closed() }
                )
                Box(Modifier.focusRequester(saveFocus)) {
                    com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton(
                        text = stringResource(R.string.iptv_od_save),
                        onClick = { confirmLeave = false; finish() },
                        primary = true
                    )
                }
            }
        }
    }

    sorting?.let { i ->
        val g = edited.getOrNull(i)
        if (g == null) { sorting = null } else VodSortPicker(
            title = stringResource(R.string.iptv_od_sort_title, g.displayName),
            current = VodSort.parse(g.sort)?.first,
            useDefaultLabel = stringResource(R.string.iptv_od_sort_default, defaultSortLabel),
            onPick = { picked ->
                edited[i] = g.copy(sort = picked?.let { VodSort.encode(it) })
                sorting = null
                runCatching { keys.requestFocus() }
            },
            onDismiss = { sorting = null; runCatching { keys.requestFocus() } }
        )
    }

    renaming?.let { i ->
        val g = edited.getOrNull(i)
        if (g == null) { renaming = null } else com.nuvio.tv.livetv.ui.TextInputDialog(
            title = stringResource(R.string.iptv_od_rename_group),
            initial = g.displayName,
            hint = g.cleanedDefaultName,
            confirmLabel = stringResource(R.string.iptv_od_save),
            onDismiss = { renaming = null; runCatching { keys.requestFocus() } },
            onConfirm = { name ->
                edited[i] = g.copy(name = name.trim().ifBlank { g.defaultName }, manuallyNamed = name.isNotBlank())
                renaming = null
                runCatching { keys.requestFocus() }
            }
        )
    }
}

/** A heading inside the list (Tidy View, Hidden, Groups). */
@Composable
private fun SectionTitle(text: String) = com.nuvio.tv.ui.components.NuvioGroupHeading(text, Modifier.padding(start = 8.dp))

@Composable
private fun ToggleSwitch(on: Boolean, focused: Boolean, name: String?, onClick: () -> Unit) { // No name: the row around it is the switch
    com.nuvio.tv.ui.components.NuvioSwitch(
        on,
        Modifier
            .then(if (name == null) Modifier.clearAndSetSemantics { } else Modifier.spokenSwitch(on).semantics { contentDescription = name })
            .clickable(role = Role.Switch, onClick = onClick)
            .then(if (focused) Modifier.border(com.nuvio.tv.ui.components.skinControlRing(NuvioTheme.spacing.xxs), CircleShape) else Modifier)
    )
}

@Composable
private fun IconSquare(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, focused: Boolean, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = NuvioTheme.colors
    Box(
        modifier = Modifier
            .size(size)
            .nuvioRowLook(focused, RoundedCornerShape(8.dp), LiveLook.Tint.copy(alpha = 0.08f))
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = label,
            tint = if (enabled) colors.TextPrimary else colors.TextTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PanelButton(label: String, primary: Boolean, focused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    NuvioButtonLook(label, focused, modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick), primary = primary)

/** The group's sort on its line ("A–Z", or "Default" when it follows Default Sort Order). */
@Composable
private fun SortChip(label: String, custom: Boolean, focused: Boolean, height: Dp, onClick: () -> Unit) =
    NuvioButtonLook(label, focused, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick), selected = custom, height = height)
