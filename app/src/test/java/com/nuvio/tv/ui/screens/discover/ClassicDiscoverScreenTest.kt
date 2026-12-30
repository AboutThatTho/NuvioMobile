package com.nuvio.tv.ui.screens.discover

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.testing.EveryScreen
import com.nuvio.tv.ui.testing.LONG_NAME
import com.nuvio.tv.ui.testing.Screens
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun title(n: Int, name: String = "Title $n") = MetaPreview(
    id = "tt$n", type = ContentType.MOVIE, name = name, poster = null, posterShape = PosterShape.POSTER, background = null,
    logo = null, description = null, releaseInfo = "20${10 + n}", imdbRating = null, genres = emptyList()
)

private fun catalog(name: String, addon: String, genres: List<String> = listOf("Action", "Science Fiction")) =
    ClassicCatalog("$addon-$name", addon, addon, "https://$addon", name, name, "movie", genres, genreRequired = false, supportsSkip = true, skipStep = 50)

private val long = catalog(LONG_NAME, "Cinemeta")
private val filled = ClassicDiscoverState(
    ready = true, catalogs = listOf(long, catalog("New", "TMDB")), catalog = long, genre = "Science Fiction",
    items = listOf(title(1, LONG_NAME)) + (2..16).map { title(it) }
)

/** Base Nuvio's Discover, back behind the Personalized Discover switch. */
class ClassicDiscoverScreenTest : EveryScreen("classic discover") {
    @Composable override fun Page() =
        ClassicDiscoverContent(filled, labels = true, addonNames = true, isWatched = { it.id == "tt2" }, actions = ClassicDiscoverActions())
}

/** Moving about on it with a remote. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = Screens.TV, application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClassicDiscoverRemoteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var onPage by mutableStateOf(true)

    private fun settle() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }

    private fun focus(what: SemanticsMatcher) {
        compose.onNode(what and hasClickAction()).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
    }

    @Before fun show() {
        asTelevision()
        val remote = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
            val pages = rememberSaveableStateHolder()
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                if (onPage) pages.SaveableStateProvider("page") {
                    ClassicDiscoverContent(filled, labels = true, addonNames = true, isWatched = { false }, actions = ClassicDiscoverActions())
                }
            }
        } } }
        settle()
    }

    @Test
    fun `back from a title lands on its poster, and Back on a poster goes up to the choices`() {
        focus(hasContentDescription("Title 14"))
        compose.picture("classic poster lit")
        onPage = false
        settle()
        onPage = true
        settle()
        compose.onNode(hasContentDescription("Title 14") and hasClickAction()).assertIsFocused()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNode(hasText(compose.activity.getString(R.string.library_filter_type)) and hasClickAction()).assertIsFocused()
    }

    @Test
    fun `the choices open in Nuvio's menu`() {
        compose.onNode(hasText(LONG_NAME) and hasText(compose.activity.getString(R.string.catalog_see_all_title_fallback)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.picture("classic catalogs open")
        compose.onNode(hasText("New") and hasClickAction()).assertExists()
    }
}
