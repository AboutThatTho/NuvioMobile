package com.nuvio.tv.cameras

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = LayoutTestApp::class)
class CameraButtonTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val door = Camera("Door", "rtsp://192.168.1.20/a")
    private val garden = Camera("Garden", "rtsp://192.168.1.21/a")

    @After fun close() = CameraView.close()

    @Test
    fun `the button opens the camera in the small window and closes it again`() {
        Cameras.add(context, listOf(door, garden))
        CameraButton.press(context)
        assertEquals(door, CameraView.camera)
        assertFalse(CameraView.fullScreen)
        CameraButton.press(context)
        assertNull(CameraView.camera)
    }

    @Test
    fun `it opens the camera watched last, and the first when that one was removed`() {
        Cameras.add(context, listOf(door, garden))
        Cameras.watched(context, garden)
        assertEquals(garden, Cameras.last(context))
        Cameras.remove(context, garden)
        assertEquals(door, Cameras.last(context))
    }

    @Test
    fun `without a camera nothing opens`() {
        Cameras.saved.value.forEach { Cameras.remove(context, it) }
        CameraButton.press(context)
        assertNull(CameraView.camera)
    }

    @Test
    fun `the button's choice is read back from its saved name`() {
        assertEquals(ButtonAction.ToggleCamera, ButtonAction.fromStorageKey("TOGGLE_CAMERA"))
    }
}
