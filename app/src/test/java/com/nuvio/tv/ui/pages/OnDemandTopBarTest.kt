package com.nuvio.tv.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.Mui
import com.nuvio.tv.livetv.mui.MuiThemeColors
import com.nuvio.tv.livetv.ondemand.OnDemandTopBar
import com.nuvio.tv.livetv.ondemand.OnDemandUnderTopBar
import com.nuvio.tv.livetv.ondemand.OnDemandViewModel
import com.nuvio.tv.livetv.ondemand.PlaylistPicker
import com.nuvio.tv.livetv.ondemand.VodKind
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.Screens
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** On Demand's buttons with everything they can hold: two playlists (a long name on a phone), movies and series. */
class OnDemandTopBarOnEveryScreenTest : EveryScreen("on demand bar") {
    /** The playlist's button has the colours of the redesigned page drawn last, by another test too: here, none was. */
    @Before fun noPageBefore() = Mui.sync(MuiThemeColors(), deep = false, accent = Color.White, onAccent = Color.Black)

    @Composable override fun Page() = Box(Modifier.fillMaxSize()) {
        OnDemandUnderTopBar(true) { Box(Modifier.fillMaxSize().pageBackground()) }
        val choices = listOf(if (rememberIsCompact()) LONG_NAME else "Harbour TV", "Second").mapIndexed { i, name -> OnDemandViewModel.VodPlaylistChoice("$i", name, "", false) }
        OnDemandTopBar({ PlaylistPicker(choices, "0") {} }, VodKind.MOVIE, {}, false, {}, {}, {}, {},
            remember { FocusRequester() }, remember { FocusRequester() }, remember { FocusRequester() }, Modifier.align(Alignment.TopEnd))
    }

    /** Search and Settings are on the screen without sliding anything, inside the bar's own line. */
    @Test @Config(qualifiers = Screens.PHONE) fun `search and settings stay in view on an upright phone`() {
        `on a phone`()
        val words = RuntimeEnvironment.getApplication()
        val width = words.resources.displayMetrics.widthPixels
        for (id in listOf(R.string.nav_search, R.string.mui_od_settings)) {
            val at = compose.onNode(hasContentDescription(words.getString(id)) or hasText(words.getString(id)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$at", at.left >= 0f && at.right <= width && at.bottom <= 64 * 2)
        }
    }
}
