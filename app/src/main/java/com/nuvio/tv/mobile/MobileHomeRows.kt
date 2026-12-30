package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenButton

/** Home on a phone: a row's "See all" action, set by HomeScreen and used by the ">" next to each row title. */
val LocalMobileSeeAll = androidx.compose.runtime.staticCompositionLocalOf<(String, String, String) -> Unit> { { _, _, _ -> } }

/** The ">" at the end of a row's title line: opens the whole list as a grid (the other layouts' "See all"). */
@Composable
fun MobileRowArrow(catalogId: String?, addonId: String?, type: String?) {
    if (!rememberIsMobileView() || catalogId == null || addonId == null || type == null) return
    if (addonId == com.nuvio.tv.livetv.home.SavedHomeIds.QUEUE_ADDON) return // The queue has no list to open
    val see = LocalMobileSeeAll.current
    val open = { see(catalogId, addonId, type) }
    // Taller than the title for a finger, but it takes no height: rows with a ">" stood further from their titles than the others.
    Box(Modifier.layout { box, space -> box.measure(space.copy(minHeight = 0)).let { layout(it.width, 0) { it.place(0, -it.height / 2) } } }.size(width = 48.dp, height = 36.dp).clip(CircleShape).mobileTap(onClick = open).spokenButton(stringResource(R.string.action_see_all), open), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = NuvioTheme.colors.TextSecondary, modifier = Modifier.size(28.dp))
    }
}

/** Set while a collection's page is showing: the phone shows a banner and a title there instead of the hero. */
val LocalMobileNoHero = androidx.compose.runtime.compositionLocalOf { false }
