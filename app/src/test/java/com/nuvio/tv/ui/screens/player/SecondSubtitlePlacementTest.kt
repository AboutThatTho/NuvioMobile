package com.nuvio.tv.ui.screens.player

import android.view.View
import android.widget.FrameLayout
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Subtitle
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.ref.WeakReference

/** The second subtitle keeps clear of the main one, and ends with its episode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecondSubtitlePlacementTest {
    private val ui = MutableStateFlow(PlayerUiState())
    private val tracker = SubtitleCueTracker()
    private val frame = FrameLayout(ApplicationProvider.getApplicationContext())
    private val main = SubtitleView(frame.context)
    private val second = SubtitleView(frame.context)

    private fun player(): PlayerRuntimeController {
        listOf(main, second).forEach { frame.addView(it, FrameLayout.LayoutParams(1920, 1080)) }
        frame.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, 1920, 1080)
        var style: SubtitleStyleSettings? = null
        var texts: List<CharSequence> = emptyList()
        var measuredFor: Triple<String?, Float, Int>? = null
        var measured = 0
        var layout = Long.MIN_VALUE
        return mockk(relaxed = true) {
            every { scope } returns TestScope() // never advanced, so background work only queues
            every { _uiState } returns ui
            every { subtitleCueTracker } returns tracker
            every { exoSubtitleViewRef } returns WeakReference(main)
            every { secondSubtitleViewRef } returns WeakReference(second)
            every { appliedSecondStyle } answers { style }
            every { appliedSecondStyle = any() } answers { style = firstArg() }
            every { secondShownMainTexts } answers { texts }
            every { secondShownMainTexts = any() } answers { texts = firstArg() }
            every { secondMeasuredFor } answers { measuredFor }
            every { secondMeasuredFor = any() } answers { measuredFor = firstArg() }
            every { secondMeasuredPx } answers { measured }
            every { secondMeasuredPx = any() } answers { measured = firstArg() }
            every { lastSecondLayout } answers { layout }
            every { lastSecondLayout = any() } answers { layout = firstArg() }
        }
    }

    /** How far up the second line sits, as a share of the picture. */
    private val height: Float
        get() = SubtitleView::class.java.getDeclaredField("bottomPaddingFraction").apply { isAccessible = true }.getFloat(second)

    private fun cue(text: String) = listOf(Cue.Builder().setText(text).build())

    @Test
    fun `it moves clear of a main line that comes after it`() {
        val player = player()
        player.showSecondSubtitle(second, cue("Hola"))
        val alone = height
        tracker.update(cue("Hello"))
        player.relayoutSecondSubtitle()
        val aboveOne = height
        assertTrue("$aboveOne > $alone", aboveOne > alone + 0.03f)
        tracker.update(cue("Hello\nthere"))
        player.relayoutSecondSubtitle()
        assertTrue("$height > $aboveOne", height > aboveOne + 0.03f)
    }

    @Test
    fun `it stays where it is when the main line ends first`() {
        val player = player()
        tracker.update(cue("Hello"))
        player.showSecondSubtitle(second, cue("Hola"))
        val above = height
        tracker.update(emptyList())
        player.relayoutSecondSubtitle()
        assertEquals(above, height, 0f)
        player.showSecondSubtitle(second, cue("Sola"))
        assertTrue(height < above)
    }

    @Test
    fun `the next episode starts without the last one's second subtitle`() {
        val prepare = "com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerScrobbleKt"
        mockkStatic(prepare)
        try {
            val player = player()
            every { player.preparePlaybackBeforeStart(any(), any(), any()) } just runs
            ui.value = PlayerUiState(secondAddonSubtitle = Subtitle("es", "https://subs/1/es.srt", "es", "Subs", null))
            player.switchToEpisodeStream(
                Stream(
                    name = "Source", title = null, description = null, url = "https://video/2.mkv", ytId = null, infoHash = null,
                    fileIdx = null, externalUrl = null, behaviorHints = null, addonName = "Videos", addonLogo = null
                )
            )
            verify { player.preparePlaybackBeforeStart(any(), any(), any()) }
            assertNull(ui.value.secondAddonSubtitle)
        } finally {
            unmockkStatic(prepare)
        }
    }
}
