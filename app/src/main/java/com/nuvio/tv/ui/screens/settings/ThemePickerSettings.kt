package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioTheme

/** The themes to pick from, for the launcher or for Settings. */
@Composable
internal fun SkinPickerGroup(
    title: String,
    subtitle: String,
    selected: AppSkin,
    onSelect: (AppSkin) -> Unit
) {
    val focusRequesters = remember { AppSkin.entries.associateWith { FocusRequester() } }
    SettingsGroupCard(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        subtitle = subtitle
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(NuvioTheme.spacing.xs)
                .settingsOptionRow(focusRequesters.getValue(selected)),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppSkin.entries.forEach { skin ->
                SettingsOptionCard(
                    title = skin.localizedName(),
                    description = skin.localizedDescription(),
                    isSelected = skin == selected,
                    onClick = { onSelect(skin) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRequester(focusRequesters.getValue(skin))
                )
            }
        }
    }
}

@Composable
private fun AppSkin.localizedName(): String = when (this) {
    AppSkin.CLASSIC -> stringResource(R.string.theme_classic)
    AppSkin.GLASS -> stringResource(R.string.theme_glass)
    AppSkin.MATERIAL -> stringResource(R.string.theme_material)
}

@Composable
private fun AppSkin.localizedDescription(): String = when (this) {
    AppSkin.CLASSIC -> stringResource(R.string.theme_classic_desc)
    AppSkin.GLASS -> stringResource(R.string.theme_glass_desc)
    AppSkin.MATERIAL -> stringResource(R.string.theme_material_desc)
}

/** One choice out of a few, as a card with its name, a line about it, and a tick on the one in use. */
@Composable
internal fun SettingsOptionCard(
    title: String,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val soft = NuvioTheme.skin.softRows
    val cardShape = RoundedCornerShape(18.dp)

    Card(
        onClick = onClick,
        modifier = modifier.mobileTap(onClick = { onClick() }) // A finger tap in the mobile view
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Inset,
            focusedContainerColor = if (soft) settingsFocusFillColor() else NuvioTheme.colors.Inset
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = cardShape
            ) else Border.None,
            focusedBorder = if (soft) settingsSoftRing(cardShape) else Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = cardShape
            )
        ),
        shape = CardDefaults.shape(cardShape),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(NuvioTheme.spacing.md)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isFocused || isSelected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = NuvioTheme.colors.Secondary,
                        modifier = Modifier
                            .size(16.dp)
                            .align(Alignment.CenterEnd)
                    )
                }
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xxs))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextTertiary,
                maxLines = 3
            )
        }
    }
}
