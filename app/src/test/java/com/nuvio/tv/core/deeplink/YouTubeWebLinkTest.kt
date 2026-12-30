package com.nuvio.tv.core.deeplink

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class YouTubeWebLinkTest {
    private val video = AreaLink.NuTubeVideo("aqz-KE-bpKQ")
    private val opened = mapOf(
        "https://www.youtube.com/watch?v=aqz-KE-bpKQ" to video,
        "http://youtube.com/watch?list=PLabc&v=aqz-KE-bpKQ&t=30s" to video,
        "https://m.youtube.com/shorts/aqz-KE-bpKQ?feature=share" to video,
        "https://www.youtube.com/live/aqz-KE-bpKQ" to video,
        "https://youtu.be/aqz-KE-bpKQ?si=x" to video,
        "vnd.youtube:aqz-KE-bpKQ" to video,
        "https://www.youtube.com/playlist?list=PLabc-_1" to AreaLink.NuTubePlaylist("PLabc-_1"),
        "https://www.youtube.com/channel/UCabc" to AreaLink.NuTubeChannel("UCabc"),
        "https://www.youtube.com/results?search_query=r%26b+live" to AreaLink.Search(AreaLink.Area.NUTUBE, "r&b live"),
    )

    @Test fun `every YouTube address opens in nuTube, and Android offers the app for it`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        opened.forEach { (address, link) ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
            assertEquals(address, link, AreaLink.of(intent)?.let(AreaLink::parse))
            val offered = app.packageManager.queryIntentActivities(intent.setPackage(app.packageName), 0)
            assertEquals(address, listOf(MainActivity::class.java.name), offered.map { it.activityInfo.name })
        }
    }

    @Test fun `other addresses are left alone`() {
        listOf(
            "https://www.youtube.com/", "https://www.youtube.com/@name", "https://www.youtube.com/watch?v=short", "https://youtu.be/",
            "https://example.com/watch?v=aqz-KE-bpKQ", "https://youtube.com.example.com/watch?v=aqz-KE-bpKQ", "nuvio://tv/tt0944947",
        ).forEach { assertNull(it, AreaLink.of(Intent(Intent.ACTION_VIEW, Uri.parse(it)))) }
    }
}
