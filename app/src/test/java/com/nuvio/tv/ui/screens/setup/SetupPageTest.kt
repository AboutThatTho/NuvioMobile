package com.nuvio.tv.ui.screens.setup

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.PromoChoice
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The setup's pages hold still: only their words change. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupPageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `the title and the answers start at the same height on every page`() {
        var short by mutableStateOf(true)
        compose.setContent {
            NuvioTheme {
                if (short) SetupPage("Title", "One line.") { repeat(2) { PromoChoice("Answer $it", note = "Note") {} } }
                else SetupPage("Title", "Several lines of text. ".repeat(8), step = "Step 2 of 3", detail = "Small print. ".repeat(6)) {
                    repeat(3) { PromoChoice("Answer $it", note = "Note") {} }
                    SetupPageBusy("Working")
                }
            }
        }
        fun tops() = listOf(
            compose.onNodeWithText("Title").getBoundsInRoot().top,
            compose.onNode(hasText("Answer 0") and hasClickAction()).getBoundsInRoot().top,
            compose.onNode(hasText("Answer 1") and hasClickAction()).getBoundsInRoot().top
        )
        val before = tops()
        short = false
        compose.waitForIdle()
        assertEquals(before, tops())
    }

    /** The left side can't scroll, so its longest text has to fit in every language. */
    @Test fun `the left side of every page fits in every language`() {
        val step = R.string.setup_flow_step_of
        val pages = listOf(
            Triple(R.string.setup_flow_title, R.string.setup_flow_welcome_body, null),
            Triple(R.string.mobile_welcome_title, R.string.mobile_welcome_body, null),
            Triple(R.string.setup_home_title, R.string.setup_home_body, null),
            Triple(R.string.setup_home_title, R.string.setup_home_unavailable, null),
            Triple(R.string.setup_override_title, R.string.setup_override_body, R.string.setup_override_note),
            Triple(R.string.setup_override_title, R.string.wizard_override_lost, R.string.setup_override_note),
            Triple(R.string.setup_override_title, R.string.setup_override_blocked, null),
            Triple(R.string.setup_notifications_title, R.string.setup_notifications_body, null),
            Triple(R.string.setup_notifications_title, R.string.setup_notifications_unavailable, null),
            Triple(R.string.setup_suggest_title, R.string.setup_suggest_body, null),
            Triple(R.string.setup_finish_title, R.string.setup_finish_body, null),
            Triple(R.string.iptv_setup_sync_saved_title, R.string.iptv_setup_sync_saved_body, null),
            Triple(R.string.setup_sync_title, R.string.setup_vault_about, null),
            Triple(R.string.setup_sync_not_done, R.string.setup_sync_not_done_body, null)
        )
        val languages = File("src/main/res").list()!!.filter { it.startsWith("values-") && File("src/main/res/$it/strings_launcher.xml").exists() }.map { it.removePrefix("values-") }
        assertTrue("languages: $languages", languages.size > 30)
        var now by mutableStateOf("en" to pages.first())
        var height = 0
        val titles = mutableSetOf<String>()
        compose.setContent {
            val base = LocalContext.current
            val tag = now.first.let { if (it.startsWith("b+")) it.removePrefix("b+").replace('+', '-') else it.replace("-r", "-") }
            val config = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(tag)) }
            CompositionLocalProvider(LocalContext provides base.createConfigurationContext(config), LocalConfiguration provides config) {
                NuvioTheme {
                    val (title, body, detail) = now.second
                    titles += stringResource(R.string.setup_override_title)
                    // As wide as beside the answers, and as tall as it likes.
                    Box(Modifier.width(328.dp).height(540.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
                        SetupPageTitle(stringResource(title), stringResource(body), Modifier.fillMaxWidth().onSizeChanged { height = it.height }, stringResource(step, 2, 3), detail?.let { stringResource(it) })
                    }
                }
            }
        }
        val tooTall = mutableListOf<String>()
        for (language in listOf("en") + languages) for (page in pages) {
            now = language to page
            compose.waitForIdle()
            val dp = with(compose.density) { height.toDp().value.toInt() }
            if (dp > 520) tooTall += "$language ${ApplicationProvider.getApplicationContext<Context>().resources.getResourceEntryName(page.first)} $dp"
        }
        assertTrue("languages drawn: ${titles.size}", titles.size > 30)
        assertTrue("Too tall: $tooTall", tooTall.isEmpty())
    }
}
