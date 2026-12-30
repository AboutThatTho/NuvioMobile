package com.nuvio.tv.mobile

import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.components.pageBackground
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/** One row of the mobile Settings list. [startsGroup] puts a gap above it, so the rows read as grouped cards. */
class MobileSettingsEntry(
    val title: String,
    val icon: ImageVector?,
    @param:RawRes val rawIconRes: Int?,
    val startsGroup: Boolean,
    val onClick: () -> Unit,
)

/** The phone's Settings page: a big title and the sections as rows grouped in cards. [state]: where it is scrolled to, kept while a section is open. */
@Composable
fun MobileSettingsList(entries: List<MobileSettingsEntry>, state: LazyListState = rememberLazyListState()) {
    LazyColumn(
        state = state,
        modifier = Modifier
            .fillMaxSize()
            .pageBackground()
            .statusBarsPadding(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 24.dp), // The sides are the page's own,
    ) {
        item {
            Text(androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.nav_settings), color = NuvioTheme.colors.TextPrimary, fontSize = 38.sp, fontWeight = FontWeight.Bold, modifier = Modifier.spokenHeading())
        }
        itemsIndexed(entries) { index, entry ->
            val first = index == 0 || entry.startsGroup
            val last = index == entries.lastIndex || entries[index + 1].startsGroup
            val shape = RoundedCornerShape(
                topStart = if (first) 20.dp else 0.dp, topEnd = if (first) 20.dp else 0.dp,
                bottomStart = if (last) 20.dp else 0.dp, bottomEnd = if (last) 20.dp else 0.dp,
            )
            if (first) Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .skinCard(shape, NuvioTheme.colors.BackgroundCard)
                    .clickable(role = Role.Button, onClick = entry.onClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(NuvioTheme.colors.Secondary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val painter = entry.icon?.let { rememberVectorPainter(it) }
                        ?: entry.rawIconRes?.let { com.nuvio.tv.ui.util.rememberRawSvgPainter(it) }
                    if (painter != null) Icon(painter, contentDescription = null, tint = NuvioTheme.colors.Secondary, modifier = Modifier.size(24.dp))
                }
                Text(com.nuvio.tv.sidebarLabelText(entry.title), inlineContent = com.nuvio.tv.sidebarLabelInline(NuvioTheme.colors.TextPrimary), color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp))
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            MobileSettingsSingleRow(androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.cameras_title), Icons.Default.Videocam) { MobileCameras.open = true }
        }
        MobileMode.switchProfile?.let { switch ->
            item {
                Spacer(Modifier.height(16.dp))
                MobileSettingsSingleRow(androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.mobile_switch_profile), Icons.Default.Person, switch)
            }
        }
    }
}

/** A row on a card of its own, under the sections. */
@Composable
private fun MobileSettingsSingleRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .skinCard(RoundedCornerShape(20.dp), NuvioTheme.colors.BackgroundCard)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(NuvioTheme.colors.Secondary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = NuvioTheme.colors.Secondary, modifier = Modifier.size(24.dp))
        }
        Text(title, color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp))
    }
}

/** The name in the phone's settings bar ([MobileSettingsHeader]), so the section doesn't show it again under it. */
object MobileSettingsTitle {
    /** The opened section's name, and how to go back from it. */
    var shown by androidx.compose.runtime.mutableStateOf<String?>(null)
    var back: (() -> Unit)? = null
    /** What the opened pages call themselves, a page inside a section last ([MobileSettingsBackTitle]). */
    val names = androidx.compose.runtime.mutableStateListOf<Pair<Any, String>>()
    /** Stays when the page's first item, which names it, has scrolled away. */
    var last by androidx.compose.runtime.mutableStateOf<String?>(null)
}

/**
 * The page's own title; in a section opened on a phone, or a page inside it, [title] goes to the bar above the page
 * ([MobileSettingsHeader]) instead, where it stays with the back arrow while the page scrolls.
 */
@Composable
fun MobileSettingsBackTitle(title: String, content: @Composable () -> Unit) {
    if (MobileSettingsTitle.shown == null || MobileSettingsTitle.back == null) {
        content()
        return
    }
    androidx.compose.runtime.DisposableEffect(title) {
        val mine = Any() to title
        MobileSettingsTitle.names += mine
        MobileSettingsTitle.last = title
        onDispose { MobileSettingsTitle.names -= mine }
    }
}

/** The bar above an opened settings section: a back arrow and the section name. Back (button or gesture) returns to the list. */
@Composable
fun MobileSettingsHeader(title: String, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    // The arrow does what the back gesture does: from a page inside the section, back to the section first.
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val goBack: () -> Unit = { dispatcher?.onBackPressed() ?: onBack() }
    MobileSettingsTitle.back = goBack
    androidx.compose.runtime.DisposableEffect(title) {
        MobileSettingsTitle.shown = title
        MobileSettingsTitle.last = null
        onDispose { if (MobileSettingsTitle.shown == title) MobileSettingsTitle.shown = null }
    }
    val name = MobileSettingsTitle.names.lastOrNull()?.second ?: MobileSettingsTitle.last ?: title
    // The arrow itself, not the round space a finger has for it, starts where the page does.
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).offset(x = (-12).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = goBack), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.action_back), tint = NuvioTheme.colors.TextPrimary)
        }
        Text(
            com.nuvio.tv.sidebarLabelText(name), inlineContent = com.nuvio.tv.sidebarLabelInline(NuvioTheme.colors.TextPrimary), // the nuTube page's "nu"
            color = NuvioTheme.colors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.spokenHeading(),
        )
    }
}
