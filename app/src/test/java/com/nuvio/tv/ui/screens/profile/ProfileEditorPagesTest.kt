package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.nuvio.tv.data.remote.supabase.AvatarCatalogItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TV = "w960dp-h540dp-land-television-xhdpi"
private const val PHONE = "w411dp-h891dp-port-xhdpi"
private const val SIDEWAYS = "w891dp-h411dp-land-xhdpi"
private const val TABLET = "w800dp-h1280dp-port-xhdpi"
private const val TABLET_SIDEWAYS = "w1280dp-h800dp-land-xhdpi"

/** Making and changing a profile: the name's box was a thin line on a phone held sideways, and a new profile had no upright page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = TV)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileEditorPagesTest {
    @get:Rule val compose = createComposeRule()
    private val profile = UserProfile(6, "Test", "#1E88E5")
    private val avatars = (1..24).map { AvatarCatalogItem("a$it", "Avatar $it", "", listOf("animals", "linear", "originals", "portraits", "sketches")[it % 5], it) }

    @After fun clear() { MobileMode.phoneDevice = false }

    private fun check(name: String, phone: Boolean = true, page: @Composable () -> Unit) {
        MobileMode.phoneDevice = phone
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { page() } } }
        compose.waitForIdle()
        compose.picture("profile $name")
        val box = compose.onNode(hasSetTextAction())
        if (phone && !name.endsWith("tablet sideways")) box.performScrollTo()
        box.assertIsDisplayed().assertHeightIsAtLeast(44.dp)
        if (phone) compose.assertTapsFit()
    }

    private fun edit(name: String, phone: Boolean = true) = check("edit $name", phone) { EditProfileOverlay(profile, avatars, emptyList(), false, false, { null }, {}, {}) }
    private fun create(name: String, phone: Boolean = true) = check("create $name", phone) { CreateProfileOverlay(listOf(profile), avatars, false, {}, { _, _, _, _, _, _ -> }) }

    /** The box that takes the digits is never behind the keyboard, or Android slides the heading off the top. */
    private fun pin(name: String, phone: Boolean = true) {
        MobileMode.phoneDevice = phone
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            ProfilePinOverlay(ProfilePinOverlayState.Set(profile), false, null, {}, {}, {})
        } } }
        compose.mainClock.autoAdvance = false // Its cursor blinks for ever
        compose.mainClock.advanceTimeBy(1_000)
        compose.picture("profile pin $name")
        compose.onNodeWithText("Test", substring = true).assertIsDisplayed()
        assertEquals(0f, compose.onNode(hasSetTextAction()).fetchSemanticsNode().positionInRoot.y, 2f)
    }

    @Test fun `PIN on a TV`() = pin("tv", false)
    @Test @Config(qualifiers = SIDEWAYS) fun `PIN on a phone held sideways`() = pin("sideways")
    @Test fun `edit on a TV`() = edit("tv", false)
    @Test @Config(qualifiers = PHONE) fun `edit on a phone`() = edit("phone")
    @Test @Config(qualifiers = SIDEWAYS) fun `edit on a phone held sideways`() = edit("sideways")
    @Test @Config(qualifiers = TABLET) fun `edit on a tablet`() = edit("tablet")
    @Test @Config(qualifiers = TABLET_SIDEWAYS) fun `edit on a tablet held sideways`() = edit("tablet sideways")
    @Test fun `create on a TV`() = create("tv", false)
    @Test @Config(qualifiers = PHONE) fun `create on a phone`() = create("phone")
    @Test @Config(qualifiers = SIDEWAYS) fun `create on a phone held sideways`() = create("sideways")
    @Test @Config(qualifiers = TABLET) fun `create on a tablet`() = create("tablet")
    @Test @Config(qualifiers = TABLET_SIDEWAYS) fun `create on a tablet held sideways`() = create("tablet sideways")
}
