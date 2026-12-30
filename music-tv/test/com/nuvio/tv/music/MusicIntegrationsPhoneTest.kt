package com.nuvio.tv.music

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.ondemand.VodDownloadsEntryPoint
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountState
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The app as far as the whole Music page asks it for something. */
class MusicScreenTestApp : Application(), GeneratedComponentManager<Any> {
    private val component by lazy {
        mockk<GeneratedComponent>(moreInterfaces = arrayOf(LiveTvStartupEntryPoint::class, VodDownloadsEntryPoint::class, CalendarEntryPoint::class), relaxed = true).also {
            val profiles = (it as LiveTvStartupEntryPoint).profileManager()
            every { profiles.activeProfileReady } returns MutableStateFlow(false)
            every { profiles.activeProfileId } returns MutableStateFlow(1)
            val downloads = (it as VodDownloadsEntryPoint).vodDownloads()
            every { downloads.entries(any()) } returns MutableStateFlow(emptyList())
        }
    }
    override fun generatedComponent(): Any = component
}

/** Integrations inside the Music page on an upright phone: it starts at the top, with Spotify first. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = MusicScreenTestApp::class)
class MusicIntegrationsPhoneTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private var shown by mutableStateOf(true)

    @Before fun openMusic() {
        touch.touch()
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        repeat(100) { if (opening.isActive) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue(opening.isCompleted)
        // Their own files need Android's key store, which there is none of here.
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
    }

    @After fun closeMusic() {
        shown = false
        settle()
        MusicRuntime.current?.close(app)
        unmockkAll()
    }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); Thread.sleep(10); compose.waitForIdle() }

    @Test fun `the page starts at the top, with Spotify first`() {
        val music = mockk<MusicViewModel>(relaxed = true) { every { state } returns MutableStateFlow(MusicUiState()) }
        val account = mockk<YouTubeAccountViewModel>(relaxed = true) { every { state } returns MutableStateFlow(YouTubeAccountState()) }
        MusicLaunch.openIntegrations()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { if (shown) MusicScreen(music, account) {} } }
        settle()
        touch.picture(compose, "phone integrations")
        fun top(text: String) = compose.onAllNodesWithText(text, ignoreCase = true).onFirst().getUnclippedBoundsInRoot().top
        assertTrue("The title is at ${top("Integrations")}", top("Integrations") < 60.dp)
        assertTrue(top("Spotify") < top("Last.fm"))
    }

    @Test fun `the Spotify card's buttons fit across`() {
        MusicSpotifyWebSession.init(app)
        MusicSpotifyWebSession.save(app, "cookie")
        MusicSpotifyWebSession.setName("Someone With Quite a Long Name on Spotify")
        // Its own reading doesn't start: it takes this one to be going on.
        MusicSpotifyStore::class.java.getDeclaredField("reading").apply { isAccessible = true }.set(MusicSpotify, Job())
        @Suppress("UNCHECKED_CAST")
        val state = MusicSpotifyStore::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(MusicSpotify) as MutableStateFlow<MusicSpotifyState>
        state.value = MusicSpotifyState(error = "Spotify sign-in expired. Link your account again.")
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { if (shown) MusicTextTheme { MusicSpotifyCard() } } }
        settle()
        touch.picture(compose, "phone spotify failed")
        compose.assertTapsFit()
    }
}
