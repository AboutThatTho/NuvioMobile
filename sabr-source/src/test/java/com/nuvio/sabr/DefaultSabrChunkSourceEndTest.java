package com.nuvio.sabr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import androidx.media3.common.C;
import androidx.media3.exoplayer.LoadingInfo;
import androidx.media3.exoplayer.source.chunk.ChunkHolder;
import androidx.media3.exoplayer.source.chunk.ContainerMediaChunk;
import androidx.media3.exoplayer.source.chunk.MediaChunk;
import com.nuvio.sabr.manifest.AdaptationSet;
import com.nuvio.sabr.manifest.SabrManifest;
import com.nuvio.sabr.parser.SabrStream;
import com.nuvio.sabr.parser.misc.SabrExtractorInput;
import com.nuvio.sabr.parser.ump.UMPPartId;
import com.nuvio.sabr.protos.misc.FormatId;
import com.nuvio.sabr.protos.videostreaming.FormatInitializationMetadata;
import com.nuvio.sabr.protos.videostreaming.MediaHeader;
import androidx.media3.test.utils.FakeExtractorInput;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

/**
 * A video's track that ends short of its duration (see DefaultSabrChunkSource#maybeEndTrack). KWBGDHPX: 32 stalls on a video's last
 * frame, each with one video request answered with no media and the last video segment ending 0.7-3.7 s before the position; the
 * player was never told the track's end.
 */
@RunWith(AndroidJUnit4.class)
@Config(sdk = 28)
public class DefaultSabrChunkSourceEndTest {
    private static final int ITAG = 137;
    private static final int LOWER_ITAG = 136;
    private static final long SEGMENT_MS = 2_000;
    private static final byte[] MEDIA_DATA = {5, 6, 7, 8};
    private final AdaptationSet mSet = TestManifests.set(C.TRACK_TYPE_VIDEO, false, TestManifests.video(ITAG, 1080), TestManifests.video(LOWER_ITAG, 720));
    private final SabrManifest mManifest = TestManifests.manifest(TestManifests.SABR_URL, "", mSet);
    private final DefaultSabrChunkSource mSource = TestManifests.source(mManifest, mSet, 0);
    private final SabrStream mStream = mManifest.getSabrStream(C.TRACK_TYPE_VIDEO);
    private final List<MediaChunk> mQueue = new ArrayList<>();
    private final ChunkHolder mOut = new ChunkHolder();

    /**
     * The last segment (2 s long) ends 3 s before the duration, and the chunk asked after it is guessed to end 1 s before it, past
     * the 0.7 s the end is told within: its answer has no media, and the same was asked again and again. One such answer is asked
     * again (the server's may be a one-off); the same answer to that is the track's end, not another request.
     */
    @Test
    public void aTrackAnsweredTwiceWithNoMediaNearThePeriodsEndIsEnded() throws Exception {
        loadSegment(55_000);

        next(57_000_000);
        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
        // As its request guessed: the segment before's length after its end
        assertEquals(59_000_000, ((MediaChunk) mOut.chunk).endTimeUs);

        answerWithNoMedia();
        next(59_000_000);
        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);

        answerWithNoMedia();
        next(59_000_000);

        assertTrue(mOut.endOfStream);
        assertNull(mOut.chunk);
    }

    /**
     * In mid-video, answers with no media are asked again, however many: the server may send the media with the next one (KWBGDHPX
     * #78-#82)
     */
    @Test
    public void aTrackAnsweredWithNoMediaFarFromTheEndIsAskedAgain() throws Exception {
        loadSegment(20_000);

        next(22_000_000);
        answerWithNoMedia();
        next(24_000_000);
        answerWithNoMedia();
        next(24_000_000);

        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
    }

    /**
     * The server sent the stream elsewhere with the second answer (a redirect, or the stream left a host that didn't answer): the
     * segment is asked for there
     */
    @Test
    public void anAnswerThatMovedTheStreamIsNotTheEnd() throws Exception {
        loadSegment(55_000);
        next(57_000_000);
        answerWithNoMedia();

        next(59_000_000);
        read(response(new long[0], 12));
        mStream.setServerAbrStreamingUrl("https://rr2---sn-secondary.googlevideo.com/videoplayback?mn=sn-primary%2Csn-secondary");
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        next(59_000_000);

        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
    }

    /**
     * The second one's connection broke before any media came: the response ended early, it wasn't answered with none, and the one
     * after it is the first again
     */
    @Test
    public void aResponseEndedEarlyIsNotTheEnd() throws Exception {
        loadSegment(55_000);
        next(57_000_000);
        answerWithNoMedia();

        next(59_000_000);
        read(response(new long[0], 12));
        mStream.setResponseError(new IOException("unexpected end of stream"));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        next(59_000_000);
        assertFalse(mOut.endOfStream);

        answerWithNoMedia();
        next(59_000_000);

        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
    }

    /**
     * Sent back from the end, the track loads from there: where it ended isn't known from another time
     */
    @Test
    public void aSeekForgetsTheEnd() throws Exception {
        loadSegment(55_000);
        next(57_000_000);
        answerWithNoMedia();
        next(59_000_000);
        answerWithNoMedia();

        mQueue.clear();
        next(10_000_000);

        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
    }

    /**
     * The server numbers the format's segments and says the last one's number: once it came, the track ends there, with no request
     * answered with no media
     */
    @Test
    public void aTrackEndsWithTheSegmentItsServerNumberedLast() throws Exception {
        next(55_000_000);
        read(response(new long[] {55_000}, 28, 28));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);

        next(57_000_000);

        assertTrue(mOut.endOfStream);
        assertNull(mOut.chunk);
    }

    /**
     * Sent right into the last segment (a seek): it ends there too. Ended by answers with no media, it wasn't: none had come since the
     * seek.
     */
    @Test
    public void aTrackSentIntoItsLastSegmentEndsWithIt() throws Exception {
        // The format's metadata comes once a stream, with its first response
        next(20_000_000);
        read(response(new long[] {20_000}, 11, 28));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        mQueue.clear();

        next(56_000_000);
        read(response(new long[] {55_000}, 28, 28));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        next(57_000_000);

        assertTrue(mOut.endOfStream);
    }

    /**
     * Its last segment's number not reached yet, or the response ended early: not the end
     */
    @Test
    public void aSegmentBeforeTheLastIsntTheEnd() throws Exception {
        next(53_000_000);
        read(response(new long[] {53_000}, 27, 28));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        next(55_000_000);
        assertFalse(mOut.endOfStream);

        read(response(new long[] {55_000}, 28, 28));
        mStream.setResponseError(new IOException("unexpected end of stream"));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
        // Short of the duration by more than the tolerance (see NEAR_END_TOLERANCE_US)
        next(57_000_000);

        assertFalse(mOut.endOfStream);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
    }

    /**
     * The connection got slower: the lower quality goes on from where the last segment really ended, not from where the chunk was
     * guessed to
     */
    @Test
    public void anotherQualityGoesOnFromTheLastSegmentsEnd() throws Exception {
        loadSegment(20_000);
        mSource.updateTrackSelection(TestManifests.selection(mSet, 1));

        next(25_000_000);

        MediaChunk chunk = (MediaChunk) mOut.chunk;
        assertEquals("136", chunk.trackFormat.id);
        assertEquals(21_999_999, chunk.startTimeUs);
        assertEquals(LOWER_ITAG, mManifest.createVideoPlaybackAbrRequest(C.TRACK_TYPE_VIDEO, false).getPreferredVideoFormatIds(0).getItag());
    }

    /**
     * A chunk asked from the time (the queue empty), answered with the segment that starts there
     */
    private void loadSegment(long segmentStartMs) throws Exception {
        next(segmentStartMs * 1_000);
        assertTrue(mOut.chunk instanceof ContainerMediaChunk);
        read(response(new long[] {segmentStartMs}, 11));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
    }

    private void answerWithNoMedia() throws Exception {
        read(response(new long[0], 12));
        mSource.onChunkLoadCompleted(mOut.chunk);
        mQueue.add((MediaChunk) mOut.chunk);
    }

    private void next(long loadPositionUs) {
        mOut.clear();
        mSource.getNextChunk(new LoadingInfo.Builder().setPlaybackPositionUs(loadPositionUs).build(), loadPositionUs, new ArrayList<>(mQueue), mOut);
    }

    private void read(byte[] response) throws Exception {
        SabrExtractorInput input = new SabrExtractorInput(mStream);
        input.init(new FakeExtractorInput.Builder().setData(response).build());
        byte[] buffer = new byte[16];

        while (input.read(buffer, 0, buffer.length) != C.RESULT_END_OF_INPUT) {
            // the media isn't looked at
        }
    }

    /**
     * The format's metadata, then a segment of SEGMENT_MS for each start, numbered from the first sequence number
     */
    private static byte[] response(long[] startsMs, int firstSequence) throws Exception {
        return response(startsMs, firstSequence, 100);
    }

    /**
     * @param endSegmentNumber the last segment's number, as the server says it in the format's metadata
     */
    private static byte[] response(long[] startsMs, int firstSequence, int endSegmentNumber) throws Exception {
        FormatId formatId = FormatId.newBuilder().setItag(ITAG).build();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        part(out, UMPPartId.FORMAT_INITIALIZATION_METADATA, FormatInitializationMetadata.newBuilder()
                .setFormatId(formatId)
                .setMimeType("video/mp4; codecs=\"avc1.640028\"")
                .setEndSegmentNumber(endSegmentNumber)
                .build().toByteArray());

        for (int i = 0; i < startsMs.length; i++) {
            part(out, UMPPartId.MEDIA_HEADER, MediaHeader.newBuilder()
                    .setHeaderId(i)
                    .setItag(ITAG)
                    .setFormatId(formatId)
                    .setSequenceNumber(firstSequence + i)
                    .setStartMs(startsMs[i])
                    .setDurationMs(SEGMENT_MS)
                    .build().toByteArray());
            byte[] media = new byte[1 + MEDIA_DATA.length];
            media[0] = (byte) i;
            System.arraycopy(MEDIA_DATA, 0, media, 1, MEDIA_DATA.length);
            part(out, UMPPartId.MEDIA, media);
            part(out, UMPPartId.MEDIA_END, new byte[] {(byte) i});
        }

        return out.toByteArray();
    }

    /**
     * Ids and sizes below 128: a one-byte varint each
     */
    private static void part(ByteArrayOutputStream out, int partId, byte[] payload) throws Exception {
        out.write(partId);
        out.write(payload.length);
        out.write(payload);
    }
}
