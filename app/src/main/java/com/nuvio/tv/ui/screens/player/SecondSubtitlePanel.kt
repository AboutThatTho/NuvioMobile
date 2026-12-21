package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.SecondSubtitlePosition
import com.nuvio.tv.data.local.SecondSubtitleStyle
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog

/**
 * Fork: Nuvio One's dual subtitles, picked from the player's More menu (Second Subtitle). Nuvio One puts these rows
 * in its subtitle quick menu, which this player doesn't have: its subtitle overlay is three rails with their own
 * focus handling, so the second line gets this panel instead. The track, its size, colour and where it sits.
 */
@Composable
internal fun SecondSubtitlePanel(uiState: PlayerUiState, onEvent: (PlayerEvent) -> Unit) {
    if (!uiState.showSecondSubtitlePanel) return
    val available = uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER
    val options = remember(uiState.addonSubtitles, uiState.selectedAddonSubtitle, uiState.installedSubtitleAddonOrder) {
        secondSubtitleOptions(uiState.addonSubtitles, uiState.selectedAddonSubtitle, uiState.installedSubtitleAddonOrder)
    }
    val second = uiState.secondAddonSubtitle
    val style = uiState.secondSubtitleStyle
    var picking by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(picking) { if (!picking) first.requestFocusAfterFrames() }
    fun change(f: (SecondSubtitleStyle) -> SecondSubtitleStyle) = onEvent(SecondSubtitleEvent.SetStyle(f))
    val dismiss = { onEvent(SecondSubtitleEvent.DismissPanel) }

    NuvioDialog(onDismiss = dismiss, title = stringResource(R.string.dual_sub_title), subtitle = stringResource(R.string.dual_sub_description), width = 560.dp) {
        Column(Modifier.fillMaxWidth()) {
            SettingsActionRow(
                title = stringResource(R.string.dual_sub_track),
                subtitle = when {
                    !available -> stringResource(R.string.dual_sub_exo_only)
                    options.isEmpty() && second == null -> stringResource(R.string.dual_sub_none)
                    else -> second?.addonName
                },
                value = second?.let { Subtitle.languageCodeToName(normalizeOverlayLanguageKey(it.lang)) } ?: stringResource(R.string.dual_sub_off),
                onClick = { if (available && (options.isNotEmpty() || second != null)) picking = true },
                leadingIcon = Icons.Default.Subtitles,
                modifier = Modifier.focusRequester(first)
            )
            val on = available && second != null
            SettingsActionRow(
                title = stringResource(R.string.dual_sub_size),
                subtitle = stringResource(R.string.dual_sub_size_hint),
                value = "${style.sizePercent}%",
                enabled = on,
                leadingIcon = Icons.Default.FormatSize,
                // OK steps up and wraps round; left and right step down and up.
                onClick = { change { it.copy(sizePercent = if (it.sizePercent >= SecondSubtitleStyle.MAX_SIZE_PERCENT) SecondSubtitleStyle.MIN_SIZE_PERCENT else it.sizePercent + 5) } },
                modifier = Modifier.onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = when (e.key.nativeKeyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -5; KeyEvent.KEYCODE_DPAD_RIGHT -> 5; else -> return@onPreviewKeyEvent false }
                    change { it.copy(sizePercent = (it.sizePercent + step).coerceIn(SecondSubtitleStyle.MIN_SIZE_PERCENT, SecondSubtitleStyle.MAX_SIZE_PERCENT)) }
                    true
                }
            )
            SettingsActionRow(
                title = stringResource(R.string.dual_sub_color),
                subtitle = null,
                value = colorLabel(style.textColor),
                enabled = on,
                leadingIcon = Icons.Default.Palette,
                onClick = { change { it.copy(textColor = SECOND_COLORS[(SECOND_COLORS.indexOf(it.textColor) + 1).mod(SECOND_COLORS.size)]) } }
            )
            SettingsActionRow(
                title = stringResource(R.string.dual_sub_position),
                subtitle = null,
                value = stringResource(if (style.position == SecondSubtitlePosition.TOP) R.string.dual_sub_top else R.string.dual_sub_above_main),
                enabled = on,
                leadingIcon = Icons.Default.VerticalAlignTop,
                onClick = {
                    change { it.copy(position = if (it.position == SecondSubtitlePosition.TOP) SecondSubtitlePosition.ABOVE_MAIN else SecondSubtitlePosition.TOP) }
                }
            )
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.action_close), onClick = dismiss, primary = true)
        }
    }

    if (picking) {
        val offLabel = stringResource(R.string.dual_sub_off)
        val pickerOptions = remember(options, offLabel) {
            listOf(SettingsPickerOption<String?>(null, offLabel)) + options.map {
                SettingsPickerOption<String?>(it.url, Subtitle.languageCodeToName(normalizeOverlayLanguageKey(it.lang)), description = it.addonName)
            }
        }
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.dual_sub_title),
            options = pickerOptions,
            selectedValue = second?.url,
            onOptionSelected = { url ->
                onEvent(SecondSubtitleEvent.Select(options.firstOrNull { it.url == url }))
                picking = false
            },
            onDismiss = { picking = false }
        )
    }
}

/** The colours OK steps through, as in Nuvio One. null is "same as main". */
private val SECOND_COLORS = listOf<Int?>(
    SecondSubtitleStyle.SOFT_YELLOW,
    null,
    0xFFFFFFFF.toInt(),
    0xFFD9D9D9.toInt(),
    0xFFFFFF00.toInt(),
    0xFF00FFFF.toInt(),
    0xFF90EE90.toInt()
)

@Composable
private fun colorLabel(color: Int?): String = when (color) {
    null -> stringResource(R.string.dual_sub_same_as_main)
    SecondSubtitleStyle.SOFT_YELLOW -> stringResource(R.string.dual_sub_color_soft_yellow)
    0xFFFFFFFF.toInt() -> stringResource(R.string.dual_sub_color_white)
    0xFFD9D9D9.toInt() -> stringResource(R.string.dual_sub_color_grey)
    0xFFFFFF00.toInt() -> stringResource(R.string.dual_sub_color_yellow)
    0xFF00FFFF.toInt() -> stringResource(R.string.dual_sub_color_cyan)
    0xFF90EE90.toInt() -> stringResource(R.string.dual_sub_color_green)
    else -> "#%06X".format(0xFFFFFF and color) // theme-check: ok (a colour's hex code, not text)
}

/**
 * What the second subtitle line can show: one text track per language (the best source first). Styled ASS/SSA
 * files are left out (the second line is drawn as plain text cues), as is the language already playing as the main
 * add-on subtitle. From Nuvio One.
 */
private fun secondSubtitleOptions(
    addonSubtitles: List<Subtitle>,
    selectedAddonSubtitle: Subtitle?,
    installedAddonOrder: List<String>
): List<Subtitle> {
    val order = installedAddonOrder.withIndex().associate { (index, name) -> name to index }
    val mainKey = selectedAddonSubtitle?.let { normalizeOverlayLanguageKey(it.lang) }
    return addonSubtitles
        .filterNot {
            it.url.substringBefore('?').lowercase().let { path ->
                path.endsWith(".ass") || path.endsWith(".ssa")
            }
        }
        .filterNot { it.url == selectedAddonSubtitle?.url }
        .groupBy { normalizeOverlayLanguageKey(it.lang) }
        .filterKeys { it != SubtitleUnknownLanguageKey && it != mainKey }
        .values
        .map { subs ->
            subs.withIndex()
                .sortedWith(
                    compareBy(
                        { (_, subtitle) -> if (subtitle.isStreamProvided) 0 else 1 },
                        { (_, subtitle) -> order[subtitle.addonName] ?: Int.MAX_VALUE },
                        { (index, _) -> index }
                    )
                )
                .first()
                .value
        }
        .sortedBy { Subtitle.languageCodeToName(normalizeOverlayLanguageKey(it.lang)) }
}
