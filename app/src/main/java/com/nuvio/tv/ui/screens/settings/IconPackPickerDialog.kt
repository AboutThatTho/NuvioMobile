@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.IconPackInfo
import com.nuvio.tv.core.apps.IconPackManager
import com.nuvio.tv.core.apps.OwnPackDownload
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.ownPackDownloadText
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.skinShape

@Composable
fun IconPackPickerDialog(
    installedPacks: List<IconPackInfo>,
    selectedPackage: String?,
    isLoading: Boolean,
    ownPackInstalled: Boolean,
    /** How the download of Nuvio Launcher Icons is going; null where it can't be downloaded from the app. */
    ownPackStatus: OwnPackDownload.Status?,
    onDownloadOwnPack: () -> Unit,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val initialFocusRequester = remember { FocusRequester() }

    // The highlight starts on the chosen pack, or on System default when none is chosen (or it was uninstalled).
    // Asked again once the list has loaded: while loading there is no row to take it.
    val focusPackage = selectedPackage?.takeIf { pkg -> if (pkg == IconPackManager.DEFAULT_PACK) ownPackInstalled else installedPacks.any { it.packageName == pkg } }
    LaunchedEffect(isLoading) {
        if (!isLoading) initialFocusRequester.requestFocusAfterFrames()
    }

    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.appearance_icon_pack_dialog_title),
        subtitle = stringResource(R.string.appearance_icon_pack_dialog_subtitle),
        width = 520.dp,
        suppressFirstKeyUp = false
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                    contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)
                ) {
                    // 1. Our own pack, the standard one: chosen here, or downloaded first
                    if (ownPackInstalled || ownPackStatus != null) item(key = IconPackManager.DEFAULT_PACK) {
                        val own = installedPacks.firstOrNull { it.packageName == IconPackManager.DEFAULT_PACK }
                        IconPackOptionRow(
                            name = stringResource(R.string.own_icon_pack_name),
                            packageName = if (ownPackInstalled || ownPackStatus == null) IconPackManager.DEFAULT_PACK
                                else ownPackDownloadText(ownPackStatus),
                            icon = own?.icon,
                            isSelected = selectedPackage == IconPackManager.DEFAULT_PACK,
                            onClick = { if (ownPackInstalled) onSelect(IconPackManager.DEFAULT_PACK) else onDownloadOwnPack() },
                            modifier = if (focusPackage == IconPackManager.DEFAULT_PACK) Modifier.focusRequester(initialFocusRequester) else Modifier
                        )
                    }

                    // 2. System Default Option
                    item(key = "__system_default__") {
                        val isSelected = selectedPackage == null
                        val takesFocus = focusPackage == null
                        IconPackOptionRow(
                            name = stringResource(R.string.appearance_icon_pack_system_default),
                            packageName = stringResource(R.string.appearance_icon_pack_system_default_subtitle),
                            icon = null,
                            isSelected = isSelected,
                            onClick = { onSelect(null) },
                            modifier = if (takesFocus) Modifier.focusRequester(initialFocusRequester) else Modifier
                        )
                    }

                    // 3. Other installed icon packs
                    items(installedPacks.filter { it.packageName != IconPackManager.DEFAULT_PACK }, key = { it.packageName }) { pack ->
                        val isSelected = selectedPackage == pack.packageName
                        IconPackOptionRow(
                            name = pack.name,
                            packageName = pack.packageName,
                            icon = pack.icon,
                            isSelected = isSelected,
                            onClick = { onSelect(pack.packageName) },
                            modifier = if (pack.packageName == focusPackage) Modifier.focusRequester(initialFocusRequester) else Modifier
                        )
                    }

                    if (installedPacks.isEmpty() && ownPackStatus == null) {
                        item(key = "__empty_notice__") {
                            Text(
                                text = stringResource(R.string.appearance_icon_pack_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = NuvioTheme.colors.TextSecondary,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconPackOptionRow(
    name: String,
    packageName: String,
    icon: androidx.compose.ui.graphics.ImageBitmap?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NuvioRowCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            },
        shape = skinShape(NuvioTheme.skin.parts.overlayCorner),
        fill = if (isSelected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(NuvioTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(NuvioTheme.radii.sm))
                    .background(NuvioTheme.colors.Background.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = null,
                        tint = NuvioTheme.colors.TextSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isSelected) NuvioTheme.colors.Primary else NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.cd_selected),
                    tint = NuvioTheme.colors.Primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
