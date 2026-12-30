package com.nuvio.sabr.manifest;

import androidx.media3.common.util.Util;

import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import com.nuvio.sabr.GoogleVideoHosts;
import com.nuvio.sabr.parser.SabrStream;
import com.nuvio.sabr.parser.misc.EnabledTrackTypes;
import com.nuvio.sabr.parser.misc.Utils;
import com.nuvio.sabr.parser.models.FormatSelector;
import com.nuvio.sabr.parser.models.SabrFormatMetadata;
import com.nuvio.sabr.protos.misc.FormatId;
import com.nuvio.sabr.protos.videostreaming.BufferedRange;
import com.nuvio.sabr.protos.videostreaming.ClientAbrState;
import com.nuvio.sabr.protos.videostreaming.MediaHeader;
import com.nuvio.sabr.protos.videostreaming.StreamerContext;
import com.nuvio.sabr.protos.videostreaming.StreamerContext.ClientInfo;
import com.nuvio.sabr.protos.videostreaming.TimeRange;
import com.nuvio.sabr.protos.videostreaming.VideoPlaybackAbrRequest;
import com.google.protobuf.ByteString;
import com.liskovsoft.sharedutils.mylogger.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Represents a SABR media presentation
 */
public class SabrManifest {
    private static final String TAG = SabrManifest.class.getSimpleName();

    /**
     * The duration of the presentation in milliseconds, or {@link C#TIME_UNSET} if not known.
     */
    public final long durationMs;

    /**
     * Its video and audio formats: those of a set are copies of the same content.
     */
    public final List<AdaptationSet> adaptationSets;

    /**
     * A new session asked for (see requestSessionRefresh) and not given in this long: it failed
     */
    @VisibleForTesting
    static final long SESSION_REFRESH_TIMEOUT_MS = 30_000;
    /**
     * Asked for again this soon after a new session was swapped in: it didn't help
     */
    @VisibleForTesting
    static final long MIN_SESSION_LIFETIME_MS = 60_000;
    private final String videoId;
    /**
     * The streams' session: replaced when they're fetched again (see refreshSession, requestSessionRefresh)
     */
    private SabrCdnSelector cdnSelector;
    private volatile String videoPlaybackUstreamerConfig;
    @Nullable private ByteString decodedUstreamerConfig;
    private volatile String poToken;
    private final ClientInfo clientInfo;
    private final Map<Integer, SabrStream> sabrStreams;
    private int sabrRequestNumber = -1;
    private final FormatSelector emptySelector;
    @Nullable private SessionRefresher sessionRefresher;
    /**
     * Of the session in use: the next one's is one more (see getSessionId)
     */
    private int sessionId;
    /**
     * When the session in use was swapped in (SystemClock#elapsedRealtime), -1 for the first one
     */
    private long sessionStartMs = -1;
    /**
     * How the session in use came, one of the SESSION_ constants (see describeRequest). A refusal 38-95 ms into a new session
     * (0CW972QK, H8ZP1GPV) didn't come again with sessions the app asked for in a burst of seeks on the emulator (2026-11-23): the
     * server's asks, with their reload token, were the difference left.
     */
    private volatile String sessionOrigin = SESSION_FIRST;
    /**
     * Of the session being asked for (see requestSessionRefresh)
     */
    private String pendingSessionOrigin;
    static final String SESSION_FIRST = "first";
    static final String SESSION_ASKED = "server-asked";
    static final String SESSION_ASKED_WITH_TOKEN = "server-asked with a token";
    static final String SESSION_REFETCHED = "refetched";
    /**
     * When the new session being asked for was (SystemClock#elapsedRealtime), -1 for none
     */
    private long sessionRefreshStartMs = -1;
    /**
     * A new session was asked for and not had, or didn't help: the next ask for one fails the stream, which the app reloads with the
     * video. Not after another one was swapped in (see refreshSession).
     */
    private boolean isSessionRefreshFailed;
    /**
     * Of each track, its last request (see describeRequest): what one the server refused asked for (see SabrProtocolError#setRequest).
     * Made on the loading threads.
     */
    private final Map<Integer, String> lastRequests = new ConcurrentHashMap<>();

    /**
     * Asks for the player response again when the server asks for it (see SabrReloadPlayerError), e.g. as the session expires about
     * 6 h into a video
     */
    public interface SessionRefresher {
        /**
         * Called on the playback thread, once per ask: the player response is fetched on another thread, and its session given to
         * the callback.
         *
         * @param reloadPlaybackToken the server's, for the player request (see ReloadPlayerResponse), null if it gave none
         */
        void refresh(@Nullable String reloadPlaybackToken, SessionCallback callback);
    }

    public interface SessionCallback {
        /**
         * On any thread
         *
         * @param session null when there's none (e.g. the fetch failed)
         * @return whether it was swapped in: not one of another client, without the stream's formats, or late
         */
        boolean onSession(@Nullable SabrSession session);
    }

    public SabrManifest(
            long durationMs,
            List<AdaptationSet> adaptationSets,
            String serverAbrStreamingUrl,
            String videoPlaybackUstreamerConfig,
            @Nullable String poToken,
            String videoId,
            ClientInfo clientInfo) {
        this.durationMs = durationMs;
        this.adaptationSets = adaptationSets;
        this.videoId = videoId;
        this.cdnSelector = new SabrCdnSelector(serverAbrStreamingUrl);
        this.videoPlaybackUstreamerConfig = videoPlaybackUstreamerConfig;
        this.clientInfo = clientInfo;
        this.poToken = poToken;
        this.sabrStreams = new HashMap<>();
        this.emptySelector = new FormatSelector("ignored", true);
    }

    /**
     * The video with its tracks named or ordered another way. Before it's played: the streams' state isn't copied.
     */
    public SabrManifest copyWithAdaptationSets(List<AdaptationSet> adaptationSets) {
        return new SabrManifest(durationMs, adaptationSets, cdnSelector.getCurrentUrl(), videoPlaybackUstreamerConfig, poToken, videoId,
                clientInfo);
    }

    public final long getDurationUs() {
        return Util.msToUs(durationMs);
    }

    public final String getVideoId() {
        return videoId;
    }

    public synchronized SabrStream getSabrStream(int trackType) {
        SabrStream sabrStream = sabrStreams.get(trackType);

        if (sabrStream != null) {
            return sabrStream;
        }

        sabrStream = new SabrStream(
                cdnSelector.getCurrentUrl(),
                videoPlaybackUstreamerConfig,
                clientInfo,
                -1,
                -1,
                -1,
                poToken,
                false,
                videoId,
                durationMs
        );
        SabrStream redirected = sabrStream;
        sabrStream.setOnRedirected((fromUrl, toUrl) -> followRedirect(redirected, fromUrl, toUrl));

        sabrStreams.put(trackType, sabrStream);

        return sabrStream;
    }

    /**
     * A track's stream was redirected (see SabrStream#processSabrRedirect): the other tracks' streams still at the URL it was sent from
     * go there too. Each walked the same redirect chain on its own before, a request each: WE0VWJ64 12:55:02, the audio hung on a host
     * the video had already been sent away from. One elsewhere by now (its own redirect, a move to the next host) stays where it is.
     * On the redirected track's loader thread.
     */
    private synchronized void followRedirect(SabrStream redirected, @Nullable String fromUrl, String toUrl) {
        if (fromUrl == null) {
            return;
        }

        for (SabrStream sabrStream : sabrStreams.values()) {
            if (sabrStream != redirected && fromUrl.equals(sabrStream.getUrl()) && sabrStream.acceptsUrl(toUrl)) {
                Log.d(TAG, "The other track follows the redirect: %s", toUrl);
                sabrStream.setServerAbrStreamingUrl(toUrl);
            }
        }
    }

    /**
     * Moves all active SABR streams to the next media network advertised by the
     * signed URL. A failure from an earlier in-flight request is also retryable
     * after another track has already advanced the selector.
     */
    public synchronized boolean maybeUseNextCdn(String failedUrl) {
        if (!cdnSelector.maybeAdvance(failedUrl)) {
            return !cdnSelector.isCandidate(failedUrl) && maybeLeaveRedirectTarget(failedUrl);
        }

        String nextUrl = cdnSelector.getCurrentUrl();

        for (SabrStream sabrStream : sabrStreams.values()) {
            sabrStream.setServerAbrStreamingUrl(nextUrl);
        }

        return true;
    }

    /**
     * The failed host is one a redirect sent a stream to: the streams still there go on elsewhere (see
     * SabrCdnSelector#leaveRedirectTarget). None there any more (the other track's failure moved them, or a redirect): asked again where
     * its stream is now, as a stale failure of the signed URL's host is (see SabrCdnSelector#maybeAdvance).
     */
    private boolean maybeLeaveRedirectTarget(String failedUrl) {
        String failedHost = GoogleVideoHosts.getHost(failedUrl);

        if (failedHost == null) {
            return false;
        }

        List<SabrStream> onFailedHost = new ArrayList<>();

        for (SabrStream sabrStream : sabrStreams.values()) {
            if (failedHost.equalsIgnoreCase(GoogleVideoHosts.getHost(sabrStream.getUrl()))) {
                onFailedHost.add(sabrStream);
            }
        }

        if (onFailedHost.isEmpty()) {
            return true;
        }

        String nextUrl = cdnSelector.leaveRedirectTarget(failedUrl);

        if (nextUrl == null) {
            return false;
        }

        Log.w(TAG, "The host a redirect sent the stream to failed, going on at %s", GoogleVideoHosts.getHost(nextUrl));
        boolean isMoved = false;

        for (SabrStream sabrStream : onFailedHost) {
            if (sabrStream.acceptsUrl(nextUrl)) {
                sabrStream.setServerAbrStreamingUrl(nextUrl);
                isMoved = true;
            }
        }

        // None could go there (e.g. a live stream's of another broadcast): the load's error goes to the player's policy, as before, not
        // asked again at once of the same host
        return isMoved;
    }

    public synchronized void setSessionRefresher(@Nullable SessionRefresher refresher) {
        sessionRefresher = refresher;
    }

    /**
     * Of the session the requests are made with now: a request answered with an ask for a new one tells which it was made with (see
     * requestSessionRefresh)
     */
    public synchronized int getSessionId() {
        return sessionId;
    }

    /**
     * The server asked for the player response again (see ReloadPlayerResponse): it sends no media with this session. A new one is
     * asked for (see SessionRefresher), and swapped in while the player plays what it buffered. Before, the player was failed and
     * the app reloaded the video with it: the playback stopped for about 3 s, and the audio output was closed and opened again
     * (SmartTube #6478, about 6 h into a long video).
     *
     * @param requestSessionId of the session the request was made with (see getSessionId)
     * @return whether the requests wait for the new session, or are made with one already in: false when there's no new one to
     * have here (no refresher, or one failed or didn't help), and the stream fails as before
     */
    public boolean requestSessionRefresh(int requestSessionId, @Nullable String reloadPlaybackToken) {
        SessionRefresher refresher;
        int refreshedSessionId;

        synchronized (this) {
            if (requestSessionId != sessionId) {
                // Made with the session before: the next request has the new one
                return true;
            }

            if (isSessionRefreshPending()) {
                return true; // the other track asked for it
            }

            if (sessionRefresher == null || isSessionRefreshFailed) {
                return false;
            }

            long nowMs = SystemClock.elapsedRealtime();

            if (sessionStartMs != -1 && nowMs - sessionStartMs < MIN_SESSION_LIFETIME_MS) {
                Log.e(TAG, "Asked for a new session %s ms after the last one: it didn't help", nowMs - sessionStartMs);
                isSessionRefreshFailed = true;
                return false;
            }

            Log.d(TAG, "Asking for a new session of %s", videoId);
            sessionRefreshStartMs = nowMs;
            pendingSessionOrigin = reloadPlaybackToken != null && !reloadPlaybackToken.isEmpty() ? SESSION_ASKED_WITH_TOKEN : SESSION_ASKED;
            refresher = sessionRefresher;
            refreshedSessionId = sessionId;
        }

        // Not holding the lock: the callback may come at once
        try {
            refresher.refresh(reloadPlaybackToken, session -> onSessionRefreshed(refreshedSessionId, session));
        } catch (RuntimeException e) {
            Log.e(TAG, "Session refresh failed to start: %s", e.getMessage());
            onSessionRefreshed(refreshedSessionId, null);
        }

        synchronized (this) {
            return !isSessionRefreshFailed;
        }
    }

    /**
     * A new session is asked for and not given yet (see requestSessionRefresh): the requests wait for it. One not given in
     * SESSION_REFRESH_TIMEOUT_MS failed.
     */
    public synchronized boolean isSessionRefreshPending() {
        if (sessionRefreshStartMs == -1) {
            return false;
        }

        if (SystemClock.elapsedRealtime() - sessionRefreshStartMs >= SESSION_REFRESH_TIMEOUT_MS) {
            Log.e(TAG, "No new session in %s ms", SESSION_REFRESH_TIMEOUT_MS);
            sessionRefreshStartMs = -1;
            isSessionRefreshFailed = true;
            return false;
        }

        return true;
    }

    /**
     * @param refreshedSessionId of the session in use when the new one was asked for
     * @return whether the session was swapped in
     */
    private synchronized boolean onSessionRefreshed(int refreshedSessionId, @Nullable SabrSession session) {
        if (refreshedSessionId != sessionId || sessionRefreshStartMs == -1) {
            Log.w(TAG, "A new session came after the ask for it timed out, or after another one was swapped in");
            return false;
        }

        sessionRefreshStartMs = -1;
        String rejection = session != null ? getRejection(session) : "none came";

        if (rejection != null) {
            Log.e(TAG, "No new session: %s", rejection);
            isSessionRefreshFailed = true;
            return false;
        }

        refreshSession(session.serverAbrStreamingUrl, session.videoPlaybackUstreamerConfig, session.poToken);
        sessionOrigin = pendingSessionOrigin != null ? pendingSessionOrigin : SESSION_ASKED;

        return true;
    }

    /**
     * @return why the streams can't go on with the session, null when they can
     */
    @Nullable
    private String getRejection(SabrSession session) {
        if (session.clientInfo.getClientName() != clientInfo.getClientName()) {
            return String.format("of the client %s, not %s", session.clientInfo.getClientName(), clientInfo.getClientName());
        }

        for (SabrStream sabrStream : sabrStreams.values()) {
            if (!sabrStream.acceptsUrl(session.serverAbrStreamingUrl)) {
                return "of another broadcast";
            }

            for (FormatId formatId : sabrStream.getFormatSelector().formatIds) {
                if (!session.itags.contains(formatId.getItag())) {
                    return String.format("without the format %s", formatId.getItag());
                }
            }
        }

        return null;
    }

    /**
     * The streams fetched again as the server asked (see
     * requestSessionRefresh). The next request of each track goes to their URL with their config and poToken, while the media buffered
     * plays on. A request under way keeps the old ones, and one answered with an ask for a new session is made again with this one.
     * What the server said of the streams so far (e.g. the playback cookie, the formats initialized) stays.
     */
    public synchronized void refreshSession(String serverAbrStreamingUrl, String videoPlaybackUstreamerConfig, @Nullable String poToken) {
        cdnSelector = new SabrCdnSelector(serverAbrStreamingUrl);
        this.videoPlaybackUstreamerConfig = videoPlaybackUstreamerConfig;
        decodedUstreamerConfig = null;
        this.poToken = poToken;
        String url = cdnSelector.getCurrentUrl();

        for (SabrStream sabrStream : sabrStreams.values()) {
            sabrStream.setServerAbrStreamingUrl(url);
            sabrStream.setPoToken(poToken);
        }

        sessionId++;
        sessionStartMs = SystemClock.elapsedRealtime();
        // Asked for by the server, it's set after this (see onSessionRefreshed)
        sessionOrigin = SESSION_REFETCHED;
        // The requests waiting for a new session (see requestSessionRefresh) go on with this one: the one asked for is dropped when it
        // comes (see onSessionRefreshed)
        sessionRefreshStartMs = -1;
        isSessionRefreshFailed = false;
        Log.d(TAG, "New session swapped in: %s", url);
    }

    public ClientInfo getClientInfo() {
        return clientInfo;
    }

    public int getSabrRequestNumber() {
        return sabrRequestNumber;
    }

    public synchronized String getRequestUrl(int trackType) {
        SabrStream activeStream = sabrStreams.get(trackType);

        if (activeStream == null) {
            throw new IllegalStateException("Active SabrStream not found for track type " + trackType);
        }

        return Utils.updateQuery(activeStream.getUrl(), "rn", ++sabrRequestNumber);
    }

    private synchronized ByteString getDecodedUstreamerConfig() {
        if (decodedUstreamerConfig == null) {
            decodedUstreamerConfig = ByteString.copyFrom(Base64.decode(videoPlaybackUstreamerConfig, Base64.URL_SAFE));
        }
        return decodedUstreamerConfig;
    }

    public VideoPlaybackAbrRequest createVideoPlaybackAbrRequest(int trackType, boolean isInit) {
        return createVideoPlaybackAbrRequest(trackType, isInit, C.TIME_UNSET);
    }

    public VideoPlaybackAbrRequest createVideoPlaybackAbrRequest(int trackType, boolean isInit, long seekTimeUs) {
        SabrStream activeStream = sabrStreams.get(trackType);

        if (activeStream == null) {
            throw new IllegalStateException("Active SabrStream not found for track type " + trackType);
        }

        Format selectedVideoFormat = getFormatSelector(C.TRACK_TYPE_VIDEO).getSelectedFormat();
        Format selectedAudioFormat = getFormatSelector(C.TRACK_TYPE_AUDIO).getSelectedFormat();
        int height = trackType == C.TRACK_TYPE_VIDEO && selectedVideoFormat != null
                ? selectedVideoFormat.height : -1;
        int bandwidthEstimate = trackType == C.TRACK_TYPE_VIDEO && selectedVideoFormat != null
                ? selectedVideoFormat.bitrate : selectedAudioFormat != null ? selectedAudioFormat.bitrate : -1;

        FormatId formatId = getFormatSelector(trackType).getSelectedFormatId();
        long startTimeMs = isInit ? 0 : seekTimeUs != C.TIME_UNSET
                ? seekTimeUs / 1_000 : activeStream.getSegmentStartTimeMs(formatId != null ? formatId.getItag() : -1);

        ClientAbrState.Builder clientAbrStateBuilder = ClientAbrState.newBuilder()
                .setSabrForceMaxNetworkInterruptionDurationMs(0)
                .setPlaybackRate(1)
                .setPlayerTimeMs(startTimeMs)
                .setClientViewportIsFlexible(false)
                .setBandwidthEstimate(bandwidthEstimate)
                .setDrcEnabled(false)
                .setEnabledTrackTypesBitfield(height != -1 ? EnabledTrackTypes.VIDEO_ONLY : EnabledTrackTypes.AUDIO_ONLY);

        if (height != -1) {
            clientAbrStateBuilder
                    .setStickyResolution(height)
                    .setLastManualSelectedResolution(height);
        }

        SabrFormatMetadata audioMetadata = SabrFormatMetadata.of(selectedAudioFormat);

        // Voice boost is opt-in. Tell the server when the user has picked it.
        if (audioMetadata != null && audioMetadata.isVoiceBoost) {
            clientAbrStateBuilder.setEnableVoiceBoost(true);
        }

        if (trackType == C.TRACK_TYPE_AUDIO && audioMetadata != null && !TextUtils.isEmpty(audioMetadata.audioTrackId)) {
            clientAbrStateBuilder.setAudioTrackId(audioMetadata.audioTrackId);
        }

        ClientAbrState clientAbrState = clientAbrStateBuilder.build();

        Pair<List<BufferedRange>, FormatId> bufferRanges = addBufferingInfoToAbrRequest(trackType);

        List<FormatId> selectedFormats = createSelectedFormatIds(trackType);

        if (isInit) {
            selectedFormats.clear();
        }

        if (bufferRanges.second != null) {
            selectedFormats.add(0, bufferRanges.second);
        }

        VideoPlaybackAbrRequest request = VideoPlaybackAbrRequest.newBuilder()
                .setClientAbrState(clientAbrState)
                .addAllPreferredVideoFormatIds(getFormatSelector(C.TRACK_TYPE_VIDEO).formatIds)
                .addAllPreferredAudioFormatIds(getFormatSelector(C.TRACK_TYPE_AUDIO).formatIds)
                .addAllPreferredSubtitleFormatIds(getFormatSelector(C.TRACK_TYPE_TEXT).formatIds)
                .addAllSelectedFormatIds(selectedFormats)
                .addAllBufferedRanges(bufferRanges.first)
                .setVideoPlaybackUstreamerConfig(getDecodedUstreamerConfig())
                .setStreamerContext(createStreamerContext(trackType))
                .build();

        lastRequests.put(trackType, describeRequest(request, isInit, getSessionId(), sessionOrigin));

        return request;
    }

    /**
     * The track's last request (see describeRequest), null for none yet
     */
    @Nullable
    public String getLastRequest(int trackType) {
        return lastRequests.get(trackType);
    }

    /**
     * How long ago the session in use was swapped in (see refreshSession), -1 for the stream's first one
     */
    public synchronized long getSessionAgeMs() {
        return sessionStartMs == -1 ? -1 : SystemClock.elapsedRealtime() - sessionStartMs;
    }

    /**
     * The formats a request names, for a refusal's diagnostics: e.g. "init, video 248, audio 251:drc, selected none, session 1 (server-asked)"
     */
    static String describeRequest(VideoPlaybackAbrRequest request, boolean isInit, int sessionId, String sessionOrigin) {
        return (isInit ? "init" : "media")
                + ", video " + describeFormats(request.getPreferredVideoFormatIdsList())
                + ", audio " + describeFormats(request.getPreferredAudioFormatIdsList())
                + ", selected " + describeFormats(request.getSelectedFormatIdsList())
                + ", session " + sessionId + " (" + sessionOrigin + ")";
    }

    /**
     * How the session in use came: first, server-asked (with a token or not), or refetched (see describeRequest)
     */
    public String getSessionOrigin() {
        return sessionOrigin;
    }

    private static String describeFormats(List<FormatId> formats) {
        if (formats.isEmpty()) {
            return "none";
        }

        StringBuilder result = new StringBuilder();

        for (FormatId format : formats) {
            if (result.length() > 0) {
                result.append(' ');
            }

            result.append(format.getItag());

            if (format.hasXtags() && !format.getXtags().isEmpty()) {
                result.append(':').append(format.getXtags());
            }
        }

        return result.toString();
    }

    /**
     * Adds buffering information to the ABR request for all active formats.<br/><br/>
     *
     * NOTE:
     * On the web, mobile, and TV clients, buffered ranges in combination to player time is what dictates the segments you get.
     * In our case, we are cheating a bit by abusing the player time field (in clientAbrState), setting it to the exact start
     * time value of the segment we want, while YouTube simply uses the actual player time.<br/><br/>
     *
     * We don't have to fully replicate this behavior for two reasons:
     * 1. The SABR server will only send so much segments for a given player time. That means players like Shaka would
     * not be able to buffer more than what the server thinks is enough. It would behave like YouTube's.
     * 2. We don't have to know what segment a buffered range starts/ends at. It is easy to do in Shaka, but not in other players.
     *
     * @return The format to discard (if any) - typically formats that are active but not currently requested.
     */
    private Pair<List<BufferedRange>, FormatId> addBufferingInfoToAbrRequest(int trackType) {
        SabrStream activeStream = sabrStreams.get(trackType);

        if (activeStream == null) {
            throw new IllegalStateException("Active SabrStream not found for track type " + trackType);
        }

        FormatId audioFormat = getFormatSelector(C.TRACK_TYPE_AUDIO).getSelectedFormatId();
        FormatId videoFormat = getFormatSelector(C.TRACK_TYPE_VIDEO).getSelectedFormatId();

        FormatId formatToDiscard = null;
        List<BufferedRange> bufferedRanges = new ArrayList<>();

        FormatId currentFormat = trackType == C.TRACK_TYPE_VIDEO ? videoFormat : audioFormat;
        int currentFormatKey = currentFormat != null ? currentFormat.getItag() : -1;

        for (FormatId activeFormat : new FormatId[]{videoFormat, audioFormat}) {
            if (activeFormat == null) {
                continue;
            }

            int activeFormatKey = activeFormat.getItag();
            boolean shouldDiscard = currentFormatKey != activeFormatKey;
            MediaHeader initializedFormat = getInitializedFormat(activeFormatKey);

            BufferedRange bufferedRange = shouldDiscard ? createFullBufferRange(activeFormat) : createPartialBufferRange(initializedFormat);

            if (bufferedRange != null) {
                bufferedRanges.add(bufferedRange);

                if (shouldDiscard) {
                    formatToDiscard = activeFormat;
                }
            }
        }

        return new Pair<>(bufferedRanges, formatToDiscard);
    }

    private @Nullable MediaHeader getInitializedFormat(int iTag) {
        MediaHeader initializedFormat = null;

        for (SabrStream sabrStream : sabrStreams.values()) {
            MediaHeader mediaHeader = sabrStream.getInitializedFormat(iTag);

            if (mediaHeader != null) {
                initializedFormat = mediaHeader;
                break;
            }
        }

        return initializedFormat;
    }

    private @NonNull FormatSelector getFormatSelector(int trackType) {
        SabrStream sabrStream = sabrStreams.get(trackType);

        if (sabrStream == null) {
            return emptySelector;
        }

        return sabrStream.getFormatSelector();
    }

    /**
     * Creates a bogus buffered range for a format. Used when we want to signal to the server to not send any
     * segments for this format.
     * @param format - The format to create a full buffer range for.
     * @return A BufferedRange object indicating the entire format is buffered.
     */
    private BufferedRange createFullBufferRange(@NonNull FormatId format) {
        // [MAX, MAX], not [0, MAX]: with that one the server sent the other track's media headers with no format metadata before them,
        // and the init chunk failed (Initialized format not found).
        return BufferedRange.newBuilder()
                .setFormatId(format)
                .setDurationMs(Integer.MAX_VALUE)
                .setStartTimeMs(0)
                .setStartSegmentIndex(Integer.MAX_VALUE)
                .setEndSegmentIndex(Integer.MAX_VALUE)
                .setTimeRange(TimeRange.newBuilder()
                        .setDurationTicks(Integer.MAX_VALUE)
                        .setStartTicks(0)
                        .setTimescale(1_000)
                        .build())
                .build();
    }

    /**
     * Creates a buffered range representing a partially buffered format.
     * @param initializedFormat - The format with initialization data.
     * @return A BufferedRange object with segment information, or null if no metadata is available.
     */
    private BufferedRange createPartialBufferRange(MediaHeader initializedFormat) {
        if (initializedFormat == null) {
            return null;
        }

        int sequenceNumber = initializedFormat.hasSequenceNumber() ? initializedFormat.getSequenceNumber() : 1;

        TimeRange timeRange = initializedFormat.hasTimeRange() ? initializedFormat.getTimeRange() : null;
        int timeScale = timeRange != null && timeRange.hasTimescale() ? timeRange.getTimescale() : 1_000;
        long startMs = initializedFormat.hasStartMs() ? initializedFormat.getStartMs() : 0;
        long durationMs = initializedFormat.hasDurationMs() ? initializedFormat.getDurationMs() : 0;
        return BufferedRange.newBuilder()
                .setFormatId(initializedFormat.getFormatId())
                .setStartSegmentIndex(sequenceNumber) // should be the real start position
                .setEndSegmentIndex(sequenceNumber) // should be the real start position
                .setStartTimeMs(0) // not used
                .setDurationMs(durationMs)
                .setTimeRange(TimeRange.newBuilder()
                        .setTimescale(timeScale)
                        .setStartTicks(0) // not used
                        .setDurationTicks(durationMs)
                        .build())
                .build();
    }

    private List<FormatId> createSelectedFormatIds(int trackType) {
        FormatSelector formatSelector = getFormatSelector(trackType);

        return new ArrayList<>(formatSelector.formatIds);
    }

    private StreamerContext createStreamerContext(int trackType) {
        SabrStream activeStream = sabrStreams.get(trackType);

        if (activeStream == null) {
            throw new IllegalStateException("Active SabrStream not found for track type " + trackType);
        }

        return activeStream.createStreamerContext();
    }
}
