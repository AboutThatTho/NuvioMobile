package com.nuvio.app.features.player.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.HomeRepository

/**
 * Browse mode: the home rows on the second screen. Tapping a poster opens its page on the main
 * screen (where its trailer can take over after a few seconds); the rows stay down here.
 */
@Composable
internal fun DualScreenBrowse(
    host: DualScreenHost,
    onDashboard: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val home by HomeRepository.uiState.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val sections = home.sections.filter { it.items.isNotEmpty() }

    DimmableScreen(host = host, dimAfterMs = 60_000L, ambient = {}) {
        Column(modifier = Modifier.fillMaxSize().padding(top = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            ) {
                Text("Browse", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(DualSurface)
                        .clickable(onClick = onDashboard)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.Rounded.GridView, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dashboard", color = Color.White, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(modifier = Modifier.padding(horizontal = 14.dp)) { OpenTitleActions(accent = accent, tap = { it() }) }
            if (sections.isEmpty()) {
                Text(
                    text = if (home.isLoading) "Loading your rows…" else "Your home rows show up here once Home has loaded on the top screen.",
                    color = DualMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp),
                )
                Text(
                    text = "Open Home",
                    color = accent,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .clickable { DualScreenAppBridge.navigator?.openSection(DualScreenSection.Home) },
                )
                return@Column
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(sections, key = { it.key }) { section ->
                    Column {
                        Text(
                            text = section.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                        ) {
                            items(section.items.take(30)) { item ->
                                val selected = item.id == selectedId
                                Column(
                                    modifier = Modifier
                                        .width(92.dp)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedId = item.id
                                            DualScreenAppBridge.navigator?.openDetails(item.type, item.id, item.name)
                                        },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(138.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(DualSurface)
                                            .then(if (selected) Modifier.border(2.dp, accent, RoundedCornerShape(10.dp)) else Modifier),
                                    ) {
                                        AsyncImage(
                                            model = item.poster ?: item.banner,
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = item.name,
                                        color = if (selected) accent else Color.White,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
