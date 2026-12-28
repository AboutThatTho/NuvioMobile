package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.mobileDp
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberSidewaysPhone
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * How the pages that make and change a profile lie: the picture and name beside the avatars, or above them on an upright
 * phone or tablet, where the whole panel scrolls. A phone held sideways is short: the picture is smaller and the name's side scrolls.
 */

/** The panel's own room, and its scroll where it is upright. */
@Composable
internal fun Modifier.profileEditorPanel(): Modifier {
    val upright = rememberIsMobileView()
    val room = if (rememberSidewaysPhone()) NuvioTheme.spacing.lg else mobileDp(NuvioTheme.spacing.xxl, 16.dp)
    return (if (upright) statusBarsPadding().padding(vertical = 16.dp).verticalScroll(rememberScrollState()) else this).padding(room)
}

/** The space above the two sides and under them. */
@Composable
internal fun profileEditorGap(): Dp = if (rememberSidewaysPhone()) NuvioTheme.spacing.sm else NuvioTheme.spacing.xl

@Composable
internal fun profileEditorPictureSize(): Dp = if (rememberSidewaysPhone()) 72.dp else ProfileSelectionSpacing.EditorPreviewAvatarSize

/** The avatars take what is left beside the name, so the line under them keeps its place; upright the panel scrolls. */
@Composable
internal fun ColumnScope.profileAvatarsRoom(most: Dp): Modifier =
    if (rememberIsMobileView()) Modifier.heightIn(max = most) else Modifier.weight(1f, fill = false).heightIn(max = most)

/** [top] and [gap]: the room above the picture's side and between what is on it, on a TV. */
@Composable
internal fun ProfileEditorSides(top: Dp, gap: Dp, left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    if (rememberIsMobileView()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap), Alignment.CenterHorizontally, left)
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.md), content = right)
        }
        return
    }
    val short = rememberSidewaysPhone()
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 360.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .width(ProfileSelectionSpacing.EditorPreviewWidth)
                .then(if (short) Modifier.listEdgeFade(scroll).verticalScroll(scroll) else Modifier)
                .padding(
                    if (short) PaddingValues(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm)
                    else PaddingValues(start = NuvioTheme.spacing.xl, top = top, end = NuvioTheme.spacing.xl, bottom = NuvioTheme.spacing.xl)
                ),
            verticalArrangement = Arrangement.spacedBy(if (short) NuvioTheme.spacing.md else gap),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = left
        )
        Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))
        EditorSectionDivider()
        Spacer(modifier = Modifier.width(ProfileSelectionSpacing.EditorDividerSpacing))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            content = right
        )
    }
}
