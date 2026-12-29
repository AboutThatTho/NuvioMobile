package com.nuvio.sabr.manifest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.media3.common.C;
import com.nuvio.sabr.TestManifests;
import com.nuvio.sabr.protos.videostreaming.VideoPlaybackAbrRequest;
import com.google.protobuf.ByteString;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

/**
 * A refused request says how its session came (see SabrManifest#describeRequest): a refusal 38-95 ms into a new session (0CW972QK,
 * H8ZP1GPV) didn't come again with sessions the app asked for, and the server's asks, with their reload token, were the difference left
 */
@RunWith(AndroidJUnit4.class)
@Config(sdk = 28)
public class SabrManifestSessionTest {
    @Test
    public void audioAndVideoReuseTheConfigUntilTheSessionChanges() {
        SabrManifest manifest = TestManifests.manifest("https://media.example/videoplayback?n=1", "Cg==");
        manifest.getSabrStream(C.TRACK_TYPE_AUDIO);
        manifest.getSabrStream(C.TRACK_TYPE_VIDEO);

        VideoPlaybackAbrRequest audio = manifest.createVideoPlaybackAbrRequest(C.TRACK_TYPE_AUDIO, true);
        VideoPlaybackAbrRequest video = manifest.createVideoPlaybackAbrRequest(C.TRACK_TYPE_VIDEO, false);
        assertEquals(ByteString.copyFrom(new byte[]{10}), audio.getVideoPlaybackUstreamerConfig());
        assertSame(audio.getVideoPlaybackUstreamerConfig(), video.getVideoPlaybackUstreamerConfig());

        manifest.refreshSession("https://media.example/videoplayback?n=2", "-_8=", null);
        VideoPlaybackAbrRequest refreshed = manifest.createVideoPlaybackAbrRequest(C.TRACK_TYPE_AUDIO, false);
        assertEquals(ByteString.copyFrom(new byte[]{-5, -1}), refreshed.getVideoPlaybackUstreamerConfig());
        assertEquals(ByteString.copyFrom(new byte[]{10}), audio.getVideoPlaybackUstreamerConfig());
    }

    @Test
    public void eachSessionSaysHowItCame() {
        SabrManifest manifest = TestManifests.manifest("https://media.example/videoplayback?n=1", "Cg==");
        manifest.setSessionRefresher((token, callback) -> callback.onSession(new SabrSession("https://media.example/videoplayback?n=2",
                "Cg==", null, manifest.getClientInfo(), Collections.emptySet())));

        assertEquals(SabrManifest.SESSION_FIRST, manifest.getSessionOrigin());

        manifest.requestSessionRefresh(manifest.getSessionId(), "reload-token");

        assertEquals(1, manifest.getSessionId());
        assertEquals(SabrManifest.SESSION_ASKED_WITH_TOKEN, manifest.getSessionOrigin());

        // Fetched again before they expire 
        manifest.refreshSession("https://media.example/videoplayback?n=3", "Cg==", null);

        assertEquals(SabrManifest.SESSION_REFETCHED, manifest.getSessionOrigin());
    }

    @Test
    public void theRequestSaysHowItsSessionCame() {
        assertEquals("init, video none, audio none, selected none, session 2 (server-asked)",
                SabrManifest.describeRequest(VideoPlaybackAbrRequest.newBuilder().build(), true, 2, SabrManifest.SESSION_ASKED));
    }
}
