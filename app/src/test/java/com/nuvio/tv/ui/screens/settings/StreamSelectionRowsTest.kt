package com.nuvio.tv.ui.screens.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Settings, Playback, the stream selection rows on a TV: Reuse Last Link is there only when it does something. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w960dp-h540dp-land-television-xhdpi", application = SettingsTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StreamSelectionRowsTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun text(id: Int) = ApplicationProvider.getApplicationContext<android.app.Application>().getString(id)

    private fun settle() {
        compose.mainClock.autoAdvance = false
        Snapshot.sendApplyNotifications() // After another page's test in the same run, nothing else tells Compose a press changed something
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun open(mode: StreamAutoPlayMode) {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(start = 280.dp, end = 32.dp, top = 40.dp)) {
                        PlaybackSettingsSections(PlayerSettings(streamAutoPlayMode = mode), mockk(relaxed = true), false, false, false, {}, {}, {}, {})
                    }
                }
            }
        }
        settle()
        val section = hasTestTag(PlaybackSettingsTestTags.section(PlaybackSection.STREAM_SELECTION))
        scrollTo(section)
        compose.onAllNodes(hasClickAction() and (section or hasAnyAncestor(section)))[0].performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun scrollTo(what: androidx.compose.ui.test.SemanticsMatcher) {
        compose.mainClock.autoAdvance = true
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(what)
        settle()
    }

    private fun highlight(id: Int, picture: String) {
        val row = hasText(text(id), substring = true) and hasRequestFocusAction()
        compose.onNode(row).requestFocus()
        settle()
        System.getenv("ROW_PICTURES")?.let { folder ->
            val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
            compose.runOnUiThread {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File(folder, "$picture.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
        }
        compose.assertNothingCutOff { settle() }
    }

    private fun rows(id: Int) = compose.onAllNodes(hasText(text(id), substring = true) and hasRequestFocusAction()).fetchSemanticsNodes().size

    @Test fun `Manual ends at Preload Next Episode Sources`() {
        open(StreamAutoPlayMode.MANUAL)
        highlight(R.string.autoplay_stream_selection, "manual-1")
        highlight(R.string.autoplay_preload_next_episode, "manual-2")
        assertEquals(0, rows(R.string.autoplay_reuse_last_link))
        assertEquals(0, rows(R.string.autoplay_last_link_cache))
    }

    @Test fun `any other mode shows Reuse Last Link and how long`() {
        open(StreamAutoPlayMode.QUALITY_RANK)
        highlight(R.string.autoplay_stream_selection, "best-1")
        highlight(R.string.autoplay_reuse_last_link, "best-2")
        highlight(R.string.autoplay_last_link_cache, "best-3")
    }
}
