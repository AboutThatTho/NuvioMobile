package com.nuvio.sabr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.datasource.DataSpec;
import androidx.media3.exoplayer.LoadingInfo;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;
import androidx.media3.exoplayer.source.chunk.Chunk;
import androidx.media3.exoplayer.source.chunk.ChunkHolder;
import androidx.media3.exoplayer.source.chunk.ContainerMediaChunk;
import androidx.media3.exoplayer.source.chunk.InitializationChunk;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.nuvio.sabr.manifest.AdaptationSet;
import com.nuvio.sabr.manifest.SabrManifest;
import com.nuvio.sabr.manifest.SabrSession;
import com.nuvio.sabr.parser.exceptions.SabrProtocolError;
import com.nuvio.sabr.parser.exceptions.SabrReloadPlayerError;

import java.io.IOException;
import java.util.Collections;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

@RunWith(AndroidJUnit4.class)
@Config(sdk = 28)
public class DefaultSabrChunkSourceTest {
    @Test
    public void videoIsAskedForWithAPost() {
        assertSabrRequest(TestManifests.video(137, 1080), C.TRACK_TYPE_VIDEO);
    }

    @Test
    public void audioIsAskedForWithAPost() {
        assertSabrRequest(TestManifests.audio(140), C.TRACK_TYPE_AUDIO);
    }

    @Test
    public void theInitializationIsAskedForFirst() {
        AdaptationSet set = TestManifests.set(C.TRACK_TYPE_VIDEO, true, TestManifests.video(137, 1080));
        SabrManifest manifest = TestManifests.manifest(TestManifests.SABR_URL, "", set);

        Chunk chunk = firstChunk(TestManifests.source(manifest, set, 0), 0);

        assertTrue(chunk instanceof InitializationChunk);
        assertEquals(DataSpec.HTTP_METHOD_POST, chunk.dataSpec.httpMethod);
        assertEquals(TestManifests.SABR_URL + "&rn=0", chunk.dataSpec.uri.toString());
    }

    /** The samples before a seek's position are dropped by the player only when the chunk starts before it. */
    @Test
    public void aSeeksFirstChunkStartsBeforeItsPosition() {
        AdaptationSet set = TestManifests.set(C.TRACK_TYPE_VIDEO, false, TestManifests.video(137, 1080));
        SabrManifest manifest = TestManifests.manifest(TestManifests.SABR_URL, "", set);

        ContainerMediaChunk chunk = (ContainerMediaChunk) firstChunk(TestManifests.source(manifest, set, 0), 30_000_000);

        assertEquals(29_999_999, chunk.startTimeUs);
        assertEquals(30_000_000, chunk.clippedStartTimeUs);
    }

    /** The refused request is told to the player, which leaves SABR for ordinary streams: no media network is given up for it. */
    @Test
    public void aRefusedRequestIsNotTriedOnAnotherNetwork() {
        AdaptationSet set = TestManifests.set(C.TRACK_TYPE_VIDEO, false, TestManifests.video(137, 1080));
        SabrManifest manifest = spy(TestManifests.manifest(TestManifests.SABR_URL, "", set));
        DefaultSabrChunkSource source = TestManifests.source(manifest, set, 0);
        Chunk chunk = firstChunk(source, 0);

        assertFalse(fail(source, chunk, new IOException(new SabrProtocolError("sabr.no_video_selected", 2, 400))));

        verify(manifest, never()).maybeUseNextCdn(anyString());
    }

    @Test
    public void aReloadRequestIsLoadedAgainWithTheNewSession() {
        AdaptationSet set = TestManifests.set(C.TRACK_TYPE_VIDEO, false, TestManifests.video(137, 1080));
        SabrManifest manifest = TestManifests.manifest(TestManifests.SABR_URL, "", set);
        manifest.setSessionRefresher((token, callback) -> callback.onSession(new SabrSession(
                "https://media.example/videoplayback?n=" + token, "Cg==", null, manifest.getClientInfo(), Collections.singleton(137))));
        DefaultSabrChunkSource source = TestManifests.source(manifest, set, 0);
        Chunk chunk = firstChunk(source, 0);

        assertTrue(fail(source, chunk, new IOException(new SabrReloadPlayerError("again"))));

        assertTrue(firstChunk(source, 0).dataSpec.uri.toString().startsWith("https://media.example/videoplayback?n=again"));
    }

    @Test
    public void aReloadRequestThatCantBeRenewedFailsTheLoad() {
        AdaptationSet set = TestManifests.set(C.TRACK_TYPE_VIDEO, false, TestManifests.video(137, 1080));
        SabrManifest manifest = TestManifests.manifest(TestManifests.SABR_URL, "", set);
        DefaultSabrChunkSource source = TestManifests.source(manifest, set, 0);

        assertFalse(fail(source, firstChunk(source, 0), new IOException(new SabrReloadPlayerError("again"))));
    }

    private static boolean fail(DefaultSabrChunkSource source, Chunk chunk, IOException error) {
        LoadEventInfo loadEvent = new LoadEventInfo(0, chunk.dataSpec, 0);
        return source.onChunkLoadError(chunk, true, new LoadErrorInfo(loadEvent, new MediaLoadData(C.DATA_TYPE_MEDIA), error, 1),
                new DefaultLoadErrorHandlingPolicy());
    }

    private static Chunk firstChunk(DefaultSabrChunkSource source, long positionUs) {
        ChunkHolder out = new ChunkHolder();
        source.getNextChunk(new LoadingInfo.Builder().setPlaybackPositionUs(positionUs).build(), positionUs, Collections.emptyList(), out);
        return out.chunk;
    }

    private static void assertSabrRequest(Format format, int trackType) {
        AdaptationSet set = TestManifests.set(trackType, false, format);
        SabrManifest manifest = TestManifests.manifest(TestManifests.SABR_URL, "", set);

        Chunk chunk = firstChunk(TestManifests.source(manifest, set, 0), 0);

        assertTrue(chunk instanceof ContainerMediaChunk);
        assertEquals(DataSpec.HTTP_METHOD_POST, chunk.dataSpec.httpMethod);
        assertEquals(TestManifests.SABR_URL + "&rn=0", chunk.dataSpec.uri.toString());
        assertEquals("application/x-protobuf", chunk.dataSpec.httpRequestHeaders.get("Content-Type"));
        assertTrue(chunk.dataSpec.httpBody.length > 0);
    }
}
