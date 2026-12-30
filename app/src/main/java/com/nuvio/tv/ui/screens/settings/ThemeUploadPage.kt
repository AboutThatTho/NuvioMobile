package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.mobile.MobileThemeMaker
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SkinPreview

/** The code to scan, beside a small Home in the theme being made, so whoever is making it sees each change on the TV. */
@Composable
internal fun ThemeUploadPage(state: ThemeUpload, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val done = remember { FocusRequester() }
    // A frame later: a button asked before it is drawn has the focus without showing it.
    LaunchedEffect(Unit) { done.requestFocusAfterFrames() }
    SkinPreview(state.trying ?: state.added ?: AppSkin.CLASSIC) {
        val upright = rememberIsCompact()
        Box(Modifier.fillMaxSize().pageBackground(), contentAlignment = Alignment.Center) {
            if (upright) Column(
                Modifier.verticalScroll(rememberScrollState()).padding(NuvioTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)
            ) {
                Showing(state, Modifier.fillMaxWidth())
                Code(state, onClose, done, Modifier.fillMaxWidth())
            } else Row(
                Modifier.padding(horizontal = NuvioTheme.spacing.xxxl),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxxl),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Scrolls only on a low screen or with large text. The room at its sides is what a highlighted button grows into.
                Code(state, onClose, done, Modifier.width(CODE_WIDTH).verticalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.xs, vertical = NuvioTheme.spacing.xl))
                Showing(state, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Code(state: ThemeUpload, onClose: () -> Unit, done: FocusRequester, modifier: Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Text(stringResource(R.string.my_themes_add), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
            Text(
                state.problem ?: stringResource(R.string.my_themes_scan),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
            )
        }
        if (state.code != null) Image(state.code.asImageBitmap(), stringResource(R.string.cd_qr_code), Modifier.size(CODE_SIZE))
        if (state.address != null) Text(
            state.address.removePrefix("http://"),
            Modifier.skinCard(CircleShape, NuvioTheme.colors.BackgroundCard).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
            style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1
        )
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            // A phone or tablet can't scan its own screen: the page opens in the app.
            if (state.address != null && rememberIsPhoneDevice()) {
                var making by rememberSaveable { mutableStateOf(false) }
                NuvioActionButton(stringResource(R.string.layout_open), { making = true }, primary = true)
                if (making) MobileThemeMaker("http://127.0.0.1:${state.address.substringAfterLast(':')}", onClose = { making = false })
            } else if (state.address != null) OpenLinkButton(state.address)
            NuvioActionButton(stringResource(R.string.collections_editor_done), onClose, Modifier.focusRequester(done))
        }
    }

/** The small Home, with the theme's name and colours under it. */
@Composable
private fun Showing(state: ThemeUpload, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
    val name = (state.trying ?: state.added)?.theme?.name ?: stringResource(R.string.theme_classic)
    ThemeHome(name, Modifier.fillMaxWidth())
    Row(
        Modifier.heightIn(min = NuvioTheme.spacing.xxxl + NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        // Room for two lines is kept, so nothing moves when the first theme arrives.
        Text(
            if (state.added != null && state.trying == null) stringResource(R.string.my_themes_added, name) else name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        val colors = NuvioTheme.colors
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            for (color in listOf(colors.Background, colors.BackgroundElevated, colors.BackgroundCard, colors.Secondary, colors.FocusRing, colors.TextSecondary)) {
                Box(Modifier.size(NuvioTheme.spacing.xl).background(colors.TextTertiary, CircleShape).padding(NuvioTheme.spacing.hairline).background(colors.Background, CircleShape).background(color, CircleShape))
            }
        }
    }
}

private val CODE_WIDTH = 300.dp
private val CODE_SIZE = 184.dp
