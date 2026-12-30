package com.nuvio.tv.youtube

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** On an upright phone a Short's progress line is just over the buttons, clear of the channel's name and of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-port-xhdpi", application = android.app.Application::class)
class ShortsProgressPlaceTest {
    @get:Rule val compose = createComposeRule()

    @Before fun phone() { MobileMode.touchscreen = true }
    @After fun after() { MobileMode.touchscreen = null }

    /** The bottom of the Shorts screen, laid out as ShortsPlayer does, for a Short that [fills] it or ends above it. */
    private fun show(fills: Boolean) = compose.setContent {
        NuvioTheme {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val room = SHORTS_BUTTONS_ROOM
                Box(Modifier.fillMaxWidth().then(if (fills) Modifier.fillMaxSize() else Modifier.aspectRatio(9f / 16f)).background(Brush.verticalGradient(listOf(Color(0xFF55707F), Color(0xFF6B5548), Color.Black))))
                Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = room + 13.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
                    LiveText("BIG NEWS", size = 22.sp, color = Color.White)
                    ShortsChannel("Big guy", "none", focused = false, upright = true, onOpen = {})
                }
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().height(room).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    ShortsSubscribe(null, ShortsSpot.VIDEO) {}
                    ShortsButtons("a", null, ShortsSpot.VIDEO, all = false) {}
                }
                ShortsProgress({ 0.2f }, Modifier.align(Alignment.BottomStart).padding(bottom = SHORTS_PROGRESS_UP).testTag("line"))
            }
        }
    }

    private fun check(name: String) {
        compose.waitForIdle()
        System.getenv("TABLET_SHOTS")?.let { folder ->
            val view = (compose.onNode(isRoot()).fetchSemanticsNode().root as androidx.compose.ui.node.RootForTest).let { (it as androidx.compose.ui.platform.ViewRootForTest).view }
            compose.runOnUiThread {
                val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(picture))
                File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
        }
        val line = compose.onNodeWithTag("line").getUnclippedBoundsInRoot()
        val channel = compose.onNodeWithText("Big guy", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("BIG NEWS", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("The channel at $channel is closer to the title at $title than to $line", channel.top - title.bottom < (line.top - channel.bottom) / 2)
        val button = compose.onNodeWithText("Subscribe", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$line is too close to the name at $channel", line.top - channel.bottom >= 8.dp)
        assertTrue("$line is too close to the buttons at $button", button.top - line.bottom >= 12.dp)
        assertTrue("$line is far from the buttons at $button", button.top - line.bottom <= 32.dp)
    }

    @Test fun `under a tall Short`() { show(fills = false); check("shorts phone") }
    @Test fun `over a Short that fills the screen`() { show(fills = true); check("shorts phone full") }
}
