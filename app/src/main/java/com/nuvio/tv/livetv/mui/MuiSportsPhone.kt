package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.mobile.mobileScrollX

/*
 * The redesigned Sports page on a phone held upright: the same page, with what sits side by side on a TV put one
 * under the other. Its pages ask `rememberIsMobileView()`; the parts only an upright phone draws are here.
 */

/** The space at the left and right edge of the Sports pages on an upright phone. */
internal val UPRIGHT_EDGE = 16.dp

/** The top bar on an upright phone: the page's name and its buttons, and under them the tabs, which a finger slides. */
@Composable
internal fun MuiSportsUprightBar(buttons: @Composable () -> Unit, tabs: @Composable () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().height(MuiTopBarRowHeight).padding(end = UPRIGHT_EDGE),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap),
        ) {
            MuiText(stringResource(R.string.sportsui_sports), Modifier.weight(1f), size = 26, strong = true)
            buttons()
        }
        Row(
            Modifier.fillMaxWidth().height(MuiTopBarRowHeight).mobileScrollX().padding(end = UPRIGHT_EDGE),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap),
        ) { tabs() }
    }
}
