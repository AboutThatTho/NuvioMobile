package com.nuvio.tv.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import com.nuvio.tv.R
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** On Demand's buttons with everything they can hold: two playlists (a long name on a phone), movies and series. */
class OnDemandTopBarOnEveryScreenTest : EveryScreen("on demand bar") {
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

    /** The switch inside Tidy View made that button taller than the rest. */
    @Test @Config(qualifiers = Screens.TV) fun `the buttons are all the same height`() {
        `on a TV`()
        val words = RuntimeEnvironment.getApplication()
        val heights = listOf(R.string.iptv_od_movies, R.string.iptv_od_tidy_view, R.string.iptv_od_playlist, R.string.iptv_od_downloads).associate { id ->
            words.getString(id).let { it to compose.onNode(hasText(it)).fetchSemanticsNode().size.height }
        }
        assertEquals("$heights", 1, heights.values.toSet().size)
    }
}
