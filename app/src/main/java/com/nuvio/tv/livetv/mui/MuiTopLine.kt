package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.LocalForkPageInset
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.navigation.PAGE_START_MARGIN

/** The top bar of a page inside [muiPageFrame]: [tabs] at the start and [buttons] at the end; an upright phone's own line there. */
@Composable
internal fun MuiTopLine(tabs: @Composable () -> Unit, buttons: @Composable () -> Unit) {
    TabLine { if (rememberIsMobileView()) MobileTopLine(Modifier.height(MuiTopBarRowHeight), buttons = buttons, tabs = tabs)
    else Row(
        Modifier.muiTopBarRow().mobileRowScroll(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap),
    ) {
        tabs()
        Spacer(Modifier.weight(1f))
        buttons()
    } }
}

/**
 * [MuiMargin], but beside the side menu as wide on the screen as every other page's: drawn smaller with the redesign,
 * it left the first button no room to grow in, and the menu cut it off.
 */
@Composable
internal fun muiStartMargin(): Dp =
    if (LocalMuiScaled.current && LocalForkPageInset.current > 0.dp) maxOf(MuiMargin, PAGE_START_MARGIN / LocalMuiK.current) else MuiMargin
