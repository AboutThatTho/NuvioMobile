package com.nuvio.sabr;

import android.net.Uri;
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Log;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.LoadingInfo;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.source.chunk.BaseMediaChunkOutput;
import androidx.media3.exoplayer.source.chunk.BundledChunkExtractor;
import androidx.media3.exoplayer.source.chunk.Chunk;
import androidx.media3.exoplayer.source.chunk.ChunkExtractor;
import androidx.media3.exoplayer.source.chunk.ChunkHolder;
import androidx.media3.exoplayer.source.chunk.ChunkSource;
import androidx.media3.exoplayer.source.chunk.ContainerMediaChunk;
import androidx.media3.exoplayer.source.chunk.InitializationChunk;
import androidx.media3.exoplayer.source.chunk.MediaChunk;
import androidx.media3.exoplayer.source.chunk.MediaChunkIterator;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.Extractor;

import com.nuvio.sabr.manifest.AdaptationSet;
import com.nuvio.sabr.manifest.Representation;
import com.nuvio.sabr.manifest.SabrManifest;
import com.nuvio.sabr.parser.SabrStream;
import com.nuvio.sabr.parser.adapter.SabrFragmentedMp4Adapter;
import com.nuvio.sabr.parser.adapter.SabrMatroskaAdapter;
import com.nuvio.sabr.parser.exceptions.BrokenResponseError;
import com.nuvio.sabr.parser.exceptions.PoTokenError;
import com.nuvio.sabr.parser.exceptions.SabrBackoffError;
import com.nuvio.sabr.parser.exceptions.SabrProtocolError;
import com.nuvio.sabr.parser.exceptions.SabrReloadPlayerError;
import com.nuvio.sabr.parser.exceptions.SabrStreamError;
import com.nuvio.sabr.parser.models.FormatSelector;
import com.nuvio.sabr.protos.misc.FormatId;
import com.nuvio.sabr.protos.videostreaming.MediaHeader;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Asks for the media of one track of a SABR stream, a request at a time. SABR has no segment index: a request says which time and
 * format are wanted, and what came last is known from the server's media headers (see SabrStream).
 */
public final class DefaultSabrChunkSource implements ChunkSource {
    private static final String TAG = DefaultSabrChunkSource.class.getSimpleName();
    /**
     * The SabrError of a stream's config the server found malformed (see #onChunkLoadError)
     */
    private static final String MALFORMED_CONFIG = "sabr.malformed_config";
    private static final long NEAR_END_TOLERANCE_US = 700_000L; // 0.7 seconds
    /**
     * This many media requests in a row answered with no media near the period's end are the track's end (see maybeEndTrack): one
     * may be the server's, and the same request asked again brings the media
     */
    private static final int END_ANSWERS = 2;
    /**
     * Of a media segment, about: the first media chunk's length, before any segment of its format is received
     */
    private static final long DEFAULT_SEGMENT_DURATION_MS = 5_000;
    /**
     * The longest wait the server asks for before an init request is sent again (see maybeWaitForInit): a longer one fails the load
     * (see SabrExtractorInput#MIN_SWALLOW_BACKOFF_MS)
     */
    private static final long MAX_INIT_WAIT_MS = 15_000;
    private static final Map<String, String> SABR_HEADERS = createSabrHeaders();

    private final SabrManifest manifest;
    private final int trackType;
    private final DataSource dataSource;
    private final SabrStream sabrStream;
    private final SabrSampleDeduplicator sampleDeduplicator;
    /** By the index in the track selection */
    private final RepresentationHolder[] representationHolders;

    private ExoTrackSelection trackSelection;
    /**
     * The format the stream's requests ask for (see selectFormat)
     */
    private Format selectedFormat;
    private int selectedItag;
    /**
     * The time the next media request asks for, C.TIME_UNSET for the one after the last segment received: kept till a segment of the
     * format came
     */
    private long pendingSeekTimeUs = C.TIME_UNSET;
    /**
     * The next init chunk's request isn't sent before (elapsed realtime), see maybeWaitForInit
     */
    private long nextInitLoadTimeMs = C.TIME_UNSET;
    /**
     * The stream's NextRequestPolicy count when the last init chunk's request was made (see SabrStream#getNextRequestPolicyCount)
     */
    private int initRequestPolicyCount;
    /**
     * Of the session the last chunk's request was made with (see SabrManifest#getSessionId): a track loads one chunk at a time, so
     * a failed load is that chunk's
     */
    private int chunkSessionId;
    /**
     * The track ends short of the period's duration, and all of its media came (see maybeEndTrack). A seek or another format forgets
     * it.
     */
    private boolean isTrackEnded;
    /**
     * The media requests answered with no media near the period's end, in a row (see maybeEndTrack)
     */
    private int trackEndAnswers;
    /**
     * The time of the first sample queued, C.TIME_UNSET before it: set once the sample can be read (see SabrStart)
     */
    private volatile long firstSampleTimeUs = C.TIME_UNSET;

    public DefaultSabrChunkSource(SabrManifest manifest, AdaptationSet adaptationSet, ExoTrackSelection trackSelection,
                                  DataSource dataSource) {
        this.manifest = manifest;
        this.trackType = adaptationSet.type;
        this.trackSelection = trackSelection;
        this.dataSource = dataSource;
        this.sabrStream = manifest.getSabrStream(trackType);
        this.sampleDeduplicator = new SabrSampleDeduplicator(sabrStream);
        this.representationHolders = new RepresentationHolder[trackSelection.length()];

        for (int i = 0; i < representationHolders.length; i++) {
            Representation representation = adaptationSet.representations.get(trackSelection.getIndexInTrackGroup(i));
            representationHolders[i] = new RepresentationHolder(representation, trackType, sabrStream);
        }

        selectFormat(trackSelection.getSelectedFormat());
    }

    private static Map<String, String> createSabrHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/x-protobuf");
        headers.put("Accept", "application/vnd.yt-ump");

        return headers;
    }

    private void selectFormat(Format format) {
        FormatSelector formatSelector = new FormatSelector(trackType == C.TRACK_TYPE_VIDEO ? "selected_video" : "selected_audio",
                false, format);
        FormatId formatId = formatSelector.getSelectedFormatId();
        sabrStream.setFormatSelector(formatSelector);
        selectedFormat = format;
        selectedItag = formatId != null ? formatId.getItag() : -1;
    }

    long getFirstSampleTimeUs() {
        return firstSampleTimeUs;
    }

    public void updateTrackSelection(ExoTrackSelection trackSelection) {
        this.trackSelection = trackSelection;
    }

    @Override
    public long getAdjustedSeekPositionUs(long positionUs, SeekParameters seekParameters) {
        return positionUs; // there's no segment index to adjust it with
    }

    @Override
    public void maybeThrowError() {
        // A load's error is the loader's
    }

    /**
     * What is queued stays: where the server goes on from is the last segment received, not the last one kept
     */
    @Override
    public int getPreferredQueueSize(long playbackPositionUs, List<? extends MediaChunk> queue) {
        return queue.size();
    }

    @Override
    public boolean shouldCancelLoad(long playbackPositionUs, Chunk loadingChunk, List<? extends MediaChunk> queue) {
        return false;
    }

    @Override
    public void release() {
        for (RepresentationHolder holder : representationHolders) {
            holder.chunkExtractor.release();
        }
    }

    @Override
    public void getNextChunk(LoadingInfo loadingInfo, long loadPositionUs, List<? extends MediaChunk> queue, ChunkHolder out) {
        // The server asked for the player response again: the requests wait for the new session (see SabrManifest#requestSessionRefresh)
        if (manifest.isSessionRefreshPending()) {
            out.chunk = new SessionWaitChunk(dataSource, trackSelection.getSelectedFormat(), trackSelection.getSelectionReason(),
                    trackSelection.getSelectionData(), manifest);
            return;
        }

        long playbackPositionUs = loadingInfo.playbackPositionUs;
        MediaChunkIterator[] chunkIterators = new MediaChunkIterator[trackSelection.length()];
        Arrays.fill(chunkIterators, MediaChunkIterator.EMPTY);
        trackSelection.updateSelectedTrack(
                playbackPositionUs, loadPositionUs - playbackPositionUs, C.TIME_UNSET, queue, chunkIterators);

        if (queue.isEmpty()) {
            pendingSeekTimeUs = loadPositionUs;
            isTrackEnded = false; // a seek asks for another time: the end found before it isn't known from there
            trackEndAnswers = 0;
            sampleDeduplicator.reset(); // nothing is queued
        }

        // Where the format's media queued ends: the load position is the last chunk's end as its request guessed it
        long mediaEndUs = pendingSeekTimeUs == C.TIME_UNSET || !queue.isEmpty() && sabrStream.hasSegmentStartTime(selectedItag)
                ? sabrStream.getSegmentStartTimeMs(selectedItag) * 1_000L : pendingSeekTimeUs;
        long periodDurationUs = manifest.getDurationUs();

        // Tolerance needed: a track's media is often a fraction of a second shorter than the video. With no segment index, the
        // requests past its end would go on forever.
        if (periodDurationUs != C.TIME_UNSET && mediaEndUs + NEAR_END_TOLERANCE_US >= periodDurationUs || isTrackEnded) {
            out.endOfStream = true;
            return;
        }

        Format format = trackSelection.getSelectedFormat();

        if (!format.equals(selectedFormat)) {
            // Another quality, as the connection allows: it goes on from where the last one's media ends
            selectFormat(format);
            pendingSeekTimeUs = mediaEndUs;
            trackEndAnswers = 0;
            sabrStream.reset(selectedItag);
        }

        RepresentationHolder representationHolder = representationHolders[trackSelection.getSelectedIndex()];

        if (representationHolder.representation.hasInitialization && representationHolder.chunkExtractor.getSampleFormats() == null) {
            out.chunk = newInitializationChunk(representationHolder);
            return;
        }

        if (!queue.isEmpty() && pendingSeekTimeUs != C.TIME_UNSET && sabrStream.hasSegmentStartTime(selectedItag)) {
            pendingSeekTimeUs = C.TIME_UNSET; // the seek landed
        }

        out.chunk = newMediaChunk(representationHolder);
    }

    @Override
    public void onChunkLoadCompleted(Chunk chunk) {
        if (chunk instanceof SessionWaitChunk) {
            return; // it made no request
        }

        if (chunk instanceof InitializationChunk) {
            maybeWaitForInit(representationHolders[trackSelection.indexOf(chunk.trackFormat)]);
        }

        // FIX: the connection broke in the middle of the response, which ended the chunk early (see
        // SabrFragmentedMp4Adapter, SabrMatroskaAdapter). A media network that stalls is left as after a failed load.
        IOException responseError = sabrStream.pollResponseError();

        if (responseError != null && isEndpointConnectionFailure(chunk, responseError)
                && manifest.maybeUseNextCdn(chunk.dataSpec.uri.toString())) {
            Log.w(TAG, "Requesting the rest of the segment on an alternate media network");
        }

        maybeEndTrack(chunk, responseError);
    }

    /**
     * FIX: a track that ends short of the period's duration by more than NEAR_END_TOLERANCE_US (a video's picture is often shorter
     * than its sound) is asked for its next segment, and the server answers with no media: the player waited on its last frame for a
     * renderer with nothing to come.
     * <p>
     * The track ends with the segment its server numbered last, received whole (see isLastSegmentReceived): no request more. Short of
     * that number, END_ANSWERS such answers in a row are the track's end: each request was answered whole (no connection error, no
     * response ended early), by the server the stream still asks (not one that sent it elsewhere), with no media of the format, and
     * the format's last segment ends within a segment (DEFAULT_SEGMENT_DURATION_MS) of the period's end. Not with no segment received
     * since a seek: where the track ends isn't known then. The next getNextChunk tells the end.
     */
    private void maybeEndTrack(Chunk chunk, @Nullable IOException responseError) {
        if (!(chunk instanceof MediaChunk)) {
            return;
        }

        long periodDurationUs = manifest.getDurationUs();

        // Its last segment came, as its server numbered them: its end, with no request more
        if (responseError == null && isLastSegmentReceived() && periodDurationUs != C.TIME_UNSET) {
            isTrackEnded = true;
            Log.d(TAG, "Last segment received: the track ends there, track=" + trackType);
            return;
        }

        String streamUrl = sabrStream.getUrl();

        // Each request's URL is the stream's with its number added (see SabrManifest#getRequestUrl). Anything but a whole answer
        // with no media from the stream's own server ends the row.
        if (responseError != null || sabrStream.getResponseFirstHeader(selectedItag) != null || streamUrl == null
                || !chunk.dataSpec.uri.toString().startsWith(streamUrl)) {
            trackEndAnswers = 0;
            return;
        }

        // None since a seek (see SabrStream#reset): where the track's media ends isn't known
        if (periodDurationUs == C.TIME_UNSET || !sabrStream.hasSegmentStartTime(selectedItag)) {
            return;
        }

        // A video segment's length, about, whatever the track's own (a last one is short, an audio one 10 s): no more of a track
        // is given up than that
        if (periodDurationUs - sabrStream.getSegmentStartTimeMs(selectedItag) * 1_000L > DEFAULT_SEGMENT_DURATION_MS * 1_000L) {
            trackEndAnswers = 0;
            return;
        }

        // One such answer isn't the end yet: in mid-video a request answered with no media brought it when asked again, and the
        // track's last seconds would be given up for that. The same answer to the same request asked again is.
        if (++trackEndAnswers >= END_ANSWERS) {
            isTrackEnded = true;
            Log.d(TAG, "No media near the end: the track ends there, track=" + trackType);
        }
    }

    /**
     * The segment received last of the format is the last its server has (see SabrProcessor#getEndSegmentNumber): its track ends with
     * it, without asking for the next and being answered with no media, twice (see END_ANSWERS), which also left out a track whose end
     * came right after a seek.
     */
    private boolean isLastSegmentReceived() {
        if (!sabrStream.hasSegmentStartTime(selectedItag)) {
            return false;
        }

        MediaHeader lastSegment = sabrStream.getInitializedFormat(selectedItag);
        long endSegmentNumber = sabrStream.getEndSegmentNumber(selectedItag);

        return endSegmentNumber > 0 && lastSegment != null && lastSegment.hasSequenceNumber()
                && lastSegment.getSequenceNumber() >= endSegmentNumber;
    }

    /**
     * @return whether the chunk is dropped and asked for again at once: else the player's error policy decides, as told by its error
     */
    @Override
    public boolean onChunkLoadError(Chunk chunk, boolean cancelable, LoadErrorHandlingPolicy.LoadErrorInfo loadErrorInfo,
                                    LoadErrorHandlingPolicy loadErrorHandlingPolicy) {
        IOException error = loadErrorInfo.exception;
        Throwable cause = error.getCause();

        if (cause instanceof BrokenResponseError) {
            // What the response was, told with the error: its type, and whether it came encoded or short of its length
            ((BrokenResponseError) cause).setResponse(getResponseHeader(chunk, "Content-Type"), getResponseHeader(chunk, "Content-Encoding"),
                    parseLength(getResponseHeader(chunk, "Content-Length")), chunk.bytesLoaded());
        }

        Log.w(TAG, "Chunk load failed: " + error.getMessage());

        // Which media server said it (see SabrStreamError#getHost)
        if (cause instanceof SabrStreamError) {
            ((SabrStreamError) cause).setHost(chunk.dataSpec.uri.getHost());
        }

        // FIX: the server asks for the player response again, e.g. as the session expires about 6 h into a video, or finds the stream's
        // config malformed. The chunk is loaded again with a new session, swapped in while the player plays what it buffered (see
        // SabrManifest#requestSessionRefresh). One that can't be dropped (the player read from it) is failed. Not another protocol
        // error: a fresh session was refused sabr.no_video_selected at once.
        if (cancelable && (cause instanceof SabrReloadPlayerError
                && manifest.requestSessionRefresh(chunkSessionId, ((SabrReloadPlayerError) cause).reloadPlaybackToken)
                || cause instanceof SabrProtocolError && MALFORMED_CONFIG.equals(((SabrProtocolError) cause).type)
                && manifest.requestSessionRefresh(chunkSessionId, null))) {
            Log.w(TAG, "Loading the chunk again with a new SABR session");
            sampleDeduplicator.reset(); // the chunk is discarded with its samples
            return true;
        }

        if (cause instanceof SabrProtocolError) {
            // What was refused, and whether with a session just fetched again: the error is parsed from the response alone
            ((SabrProtocolError) cause).setRequest(manifest.getLastRequest(trackType), manifest.getSessionAgeMs());
        }

        // The server's word (see SabrErrors#isFatal) isn't a transport failure: the same request at full speed gets the same answer.
        // Offline, a failure says nothing about the media network: it isn't left or marked failed.
        if (SabrErrors.isFatal(error) || !cancelable || !isEndpointConnectionFailure(chunk, error) || !ValidatedNetwork.isAvailable()) {
            return false;
        }

        // All formats have the same SABR endpoint: none is given up for another one when it can't be reached
        if (manifest.maybeUseNextCdn(chunk.dataSpec.uri.toString())) {
            Log.w(TAG, "Retrying SABR request on an alternate media network");
            sampleDeduplicator.reset(); // the chunk is discarded with its samples
            return true;
        }

        return false;
    }

    /**
     * The init chunk's request was answered with no init segment, and the server asked to wait: it holds the stream till a moment it
     * names. The chunk source asks for the init segment again as soon as the answer ends (see getNextChunk), and each time gets the
     * same: the next request waits what was asked for. A wait over MAX_INIT_WAIT_MS fails the load instead (see SabrExtractorInput).
     */
    private void maybeWaitForInit(RepresentationHolder representationHolder) {
        if (representationHolder.chunkExtractor.getSampleFormats() != null) {
            return; // the init segment came
        }

        // The wait is the last one asked for: one asked before this request was made isn't its answer's
        int backoffMs = sabrStream.getBackoffTimeMs();

        if (sabrStream.getNextRequestPolicyCount() == initRequestPolicyCount || backoffMs <= 0) {
            return;
        }

        long waitMs = Math.min(backoffMs, MAX_INIT_WAIT_MS);
        nextInitLoadTimeMs = SystemClock.elapsedRealtime() + waitMs;
        Log.d(TAG, "No init segment: the next init request waits " + waitMs + " ms");
    }

    private static boolean isEndpointConnectionFailure(Chunk chunk, IOException error) {
        if (error instanceof InvalidResponseCodeException) {
            return false;
        }

        // FIX: a media network that stalls in the middle of a response (read timeout) is as
        // unusable as one that doesn't answer at all. Retrying the same network keeps stalling.
        return chunk.bytesLoaded() == 0 || hasCause(error, SocketTimeoutException.class);
    }

    /**
     * Of the chunk's response, e.g. "application/vnd.yt-ump" for "Content-Type": null when it had none. The name in any case (OkHttp
     * tells it in lower case).
     */
    @Nullable
    private static String getResponseHeader(Chunk chunk, String name) {
        for (Map.Entry<String, List<String>> header : chunk.getResponseHeaders().entrySet()) {
            if (name.equalsIgnoreCase(header.getKey()) && header.getValue() != null && !header.getValue().isEmpty()) {
                return header.getValue().get(0);
            }
        }

        return null;
    }

    /**
     * -1 for none, or what isn't a number
     */
    private static long parseLength(@Nullable String contentLength) {
        if (contentLength == null) {
            return -1;
        }

        try {
            return Long.parseLong(contentLength.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }

        return false;
    }

    private DataSpec createDataSpec(boolean isInit, long seekTimeUs) {
        chunkSessionId = manifest.getSessionId(); // before the request is made: one swapped in meanwhile is the next one's

        return new DataSpec.Builder()
                .setUri(manifest.getRequestUrl(trackType))
                .setHttpMethod(DataSpec.HTTP_METHOD_POST)
                .setHttpBody(manifest.createVideoPlaybackAbrRequest(trackType, isInit, seekTimeUs).toByteArray())
                .setHttpRequestHeaders(SABR_HEADERS)
                .build();
    }

    private Chunk newInitializationChunk(RepresentationHolder representationHolder) {
        DataSpec dataSpec = createDataSpec(/* isInit= */ true, C.TIME_UNSET);
        Log.d(TAG, "Load init chunk: track=" + trackType + ", rn=" + manifest.getSabrRequestNumber());
        sabrStream.setInitRequest(true); // read up to the init segment only (see SabrExtractorInput)
        initRequestPolicyCount = sabrStream.getNextRequestPolicyCount();

        // The server asked to wait before it's asked again (see maybeWaitForInit). The chunk is loaded now, its request waits.
        DataSource chunkDataSource = dataSource;

        if (nextInitLoadTimeMs != C.TIME_UNSET) {
            chunkDataSource = new DelayedOpenDataSource(dataSource, nextInitLoadTimeMs);
            nextInitLoadTimeMs = C.TIME_UNSET;
        }

        return new InitializationChunk(chunkDataSource, dataSpec, trackSelection.getSelectedFormat(),
                trackSelection.getSelectionReason(), trackSelection.getSelectionData(), representationHolder.chunkExtractor);
    }

    private Chunk newMediaChunk(RepresentationHolder representationHolder) {
        sabrStream.setInitRequest(false);
        // A canceled load's (its call aborted by the seek, "Socket closed"): not the new chunk's, whose completion would take it as its
        // own, and leave the media network for a chunk that came empty
        sabrStream.pollResponseError();

        long seekTimeUs = pendingSeekTimeUs;

        if (seekTimeUs != C.TIME_UNSET) {
            sabrStream.reset(selectedItag);
        }

        // FIX: no media segment of the format received yet: the chunk is given a segment's length. Unset times overflow the buffered
        // duration the player computes from them, and it never loads the video again.
        long durationMs = sabrStream.getSegmentDurationMs(selectedItag);
        durationMs = durationMs > 0 ? durationMs : DEFAULT_SEGMENT_DURATION_MS;
        // The segment that comes holds the time asked for: it starts before it. A seek's first chunk that starts at the reset position
        // is taken by ChunkSampleStream for a reset to a chunk boundary, and the samples before the position would be shown.
        long startTimeUs = seekTimeUs != C.TIME_UNSET ? Math.max(0, seekTimeUs - 1) : sabrStream.getSegmentStartTimeMs(selectedItag) * 1_000L;
        DataSpec dataSpec = createDataSpec(/* isInit= */ false, seekTimeUs);
        Log.d(TAG, "Load media chunk: track=" + trackType + ", rn=" + manifest.getSabrRequestNumber()
                + ", startTimeMs=" + Util.usToMs(startTimeUs) + ", backoffTimeMs=" + sabrStream.getBackoffTimeMs());

        return new ContainerMediaChunk(
                dataSource,
                dataSpec,
                trackSelection.getSelectedFormat(),
                trackSelection.getSelectionReason(),
                trackSelection.getSelectionData(),
                startTimeUs,
                startTimeUs + durationMs * 1_000L,
                /* clippedStartTimeUs= */ seekTimeUs,
                /* clippedEndTimeUs= */ C.TIME_UNSET,
                /* chunkIndex= */ C.INDEX_UNSET,
                /* chunkCount= */ 1,
                /* sampleOffsetUs= */ 0,
                representationHolder.chunkExtractor) {
            @Override
            protected ChunkExtractor.TrackOutputProvider getTrackOutputProvider(BaseMediaChunkOutput output) {
                // FIX: a response that ends mid-segment makes the server send that segment again
                return sampleDeduplicator.wrap(this, output, timeUs -> {
                    if (firstSampleTimeUs == C.TIME_UNSET) {
                        firstSampleTimeUs = timeUs;
                    }
                });
            }
        };
    }

    /**
     * Loaded while a new session is asked for (see SabrManifest#requestSessionRefresh): it makes no request, and ends once the session
     * is in or the ask failed. The next chunk is then made with what there is. A chunk source that gives no chunk isn't asked again
     * until a load ends, and the track would load no more.
     */
    /* package */ static final class SessionWaitChunk extends Chunk {
        private static final long POLL_MS = 50;
        private final SabrManifest manifest;
        private volatile boolean canceled;

        SessionWaitChunk(DataSource dataSource, Format trackFormat, int trackSelectionReason, @Nullable Object trackSelectionData,
                         SabrManifest manifest) {
            super(dataSource, new DataSpec(Uri.EMPTY), C.DATA_TYPE_UNKNOWN, trackFormat, trackSelectionReason, trackSelectionData,
                    C.TIME_UNSET, C.TIME_UNSET);
            this.manifest = manifest;
        }

        @Override
        public void cancelLoad() {
            canceled = true;
        }

        /**
         * Ends early when canceled (the loader interrupts its thread), e.g. by a seek
         */
        @Override
        public void load() throws IOException {
            // It times out (see SabrManifest#isSessionRefreshPending)
            while (!canceled && manifest.isSessionRefreshPending()) {
                sleep(POLL_MS);
            }
        }
    }

    private static void sleep(long timeMs) throws InterruptedIOException {
        try {
            Thread.sleep(timeMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Canceled while waiting");
        }
    }

    /**
     * Opens no earlier than a time (elapsed realtime): an init request the server asked to wait for (see maybeWaitForInit). The wait
     * ends early when the load is canceled (the loader interrupts its thread).
     */
    /* package */ static final class DelayedOpenDataSource implements DataSource {
        private final DataSource upstream;
        private final long openNotBeforeMs;

        DelayedOpenDataSource(DataSource upstream, long openNotBeforeMs) {
            this.upstream = upstream;
            this.openNotBeforeMs = openNotBeforeMs;
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            upstream.addTransferListener(transferListener);
        }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            long waitMs = openNotBeforeMs - SystemClock.elapsedRealtime();

            if (waitMs > 0) {
                sleep(waitMs);
            }

            return upstream.open(dataSpec);
        }

        @Override
        public int read(byte[] buffer, int offset, int readLength) throws IOException {
            return upstream.read(buffer, offset, readLength);
        }

        @Nullable
        @Override
        public Uri getUri() {
            return upstream.getUri();
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return upstream.getResponseHeaders();
        }

        @Override
        public void close() throws IOException {
            upstream.close();
        }
    }

    /** A representation, and what reads its media out of the SABR responses. */
    private static final class RepresentationHolder {
        final Representation representation;
        final ChunkExtractor chunkExtractor;

        RepresentationHolder(Representation representation, int trackType, SabrStream sabrStream) {
            this.representation = representation;
            String containerMimeType = representation.format.containerMimeType;
            boolean isWebm = MimeTypes.VIDEO_WEBM.equals(containerMimeType) || MimeTypes.AUDIO_WEBM.equals(containerMimeType);
            Extractor extractor = isWebm ? new SabrMatroskaAdapter(sabrStream) : new SabrFragmentedMp4Adapter(sabrStream);
            this.chunkExtractor = new BundledChunkExtractor(extractor, trackType, representation.format);
        }
    }
}
