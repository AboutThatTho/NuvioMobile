package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.core.player.SourceHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QuickFailoverTest {
    private fun answer(code: Int) = HttpDataSource.InvalidResponseCodeException(
        code, null, null, emptyMap(), DataSpec(Uri.parse("https://x.example/a.mkv")), ByteArray(0)
    )
    private fun dead(error: IOException, failures: Int = 2, type: Int = C.DATA_TYPE_MEDIA, hls: Boolean = false) =
        isDeadStart(error, type, hls, failures)

    @Test fun aServerThatIsDownTwiceIsLeft() {
        assertTrue(dead(answer(503)))
        assertTrue(dead(answer(404)))
        assertTrue(dead(IOException(ConnectException("refused"))))
    }

    @Test fun oneHiccupIsNot() = assertFalse(dead(answer(503), failures = 1))

    @Test fun aSlowOrBusyServerKeepsItsRetries() {
        assertFalse(dead(IOException(SocketTimeoutException())))
        assertFalse(dead(answer(429)))
    }

    @Test fun aSlowOrBusyServerIsOnlyLeftForNow() {
        listOf(answer(403), answer(429), IOException(SocketTimeoutException())).forEach { assertEquals("$it", SourceHealth.Answer.NOT_NOW, SourceHealth.answerOf(it)) }
        listOf(answer(404), answer(503), IOException(ConnectException("refused"))).forEach { assertEquals("$it", SourceHealth.Answer.GONE, SourceHealth.answerOf(it)) }
    }

    @Test fun onlyThePlaylistSpeaksForAnHlsVideo() {
        assertFalse(dead(answer(404), hls = true))
        assertTrue(dead(answer(404), type = C.DATA_TYPE_MANIFEST, hls = true))
    }
}
