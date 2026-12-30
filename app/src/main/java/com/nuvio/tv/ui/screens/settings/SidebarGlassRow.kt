package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.SidebarGlass

/** The side menu's glass: none, dark or light. [heldBack]: Performance Mode has the blur off for now. */
@Composable
internal fun SidebarGlassRow(
    glass: SidebarGlass,
    heldBack: Boolean,
    onGlassSelected: (SidebarGlass) -> Unit
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val options = listOf(
        SettingsPickerOption(
            SidebarGlass.NONE,
            stringResource(R.string.action_none),
            stringResource(R.string.layout_modern_sidebar_glass_none_desc)
        ),
        SettingsPickerOption(
            SidebarGlass.DARK,
            stringResource(R.string.layout_modern_sidebar_glass_dark),
            stringResource(R.string.layout_modern_sidebar_glass_dark_desc)
        ),
        SettingsPickerOption(
            SidebarGlass.LIGHT,
            stringResource(R.string.layout_modern_sidebar_glass_light),
            stringResource(R.string.layout_modern_sidebar_glass_light_desc)
        )
    )

    SettingsActionRow(
        title = stringResource(R.string.layout_modern_sidebar_blur),
        subtitle = stringResource(if (heldBack) R.string.layout_turned_off_by_performance_mode else R.string.layout_modern_sidebar_glass_sub),
        value = options.first { it.value == glass }.title,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.layout_modern_sidebar_blur),
            subtitle = stringResource(R.string.layout_modern_sidebar_glass_sub),
            options = options,
            selectedValue = glass,
            onOptionSelected = { selected ->
                onGlassSelected(selected)
                showDialog = false
            },
            onDismiss = { showDialog = false },
            width = 460.dp,
            maxHeight = 380.dp
        )
    }
}
