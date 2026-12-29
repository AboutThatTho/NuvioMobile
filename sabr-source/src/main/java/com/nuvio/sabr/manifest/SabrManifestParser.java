package com.nuvio.sabr.manifest;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.MimeTypes;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.youtubeapi.formatbuilders.mpdbuilder.MediaFormatComparator;
import com.liskovsoft.youtubeapi.formatbuilders.utils.ITagUtils;
import com.liskovsoft.youtubeapi.formatbuilders.utils.MediaFormatUtils;
import com.nuvio.sabr.parser.models.SabrFormatMetadata;
import com.nuvio.sabr.protos.videostreaming.StreamerContext.ClientInfo;
import com.nuvio.sabr.protos.videostreaming.StreamerContext.ClientName;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Makes the SABR manifest of a video or a finished stream from its player response. A live stream is played by its HLS or DASH
 * manifest, and captions by a DASH manifest of their own.
 */
public final class SabrManifestParser {
    private static final String NULL_INDEX_RANGE = "0-0";
    /**
     * Copies of one itag (voice boost, stable volume), or two codecs of the same bitrate, are formats of their own: a set ordered by
     * the engine's comparator alone keeps one of them
     */
    private static final Comparator<MediaFormat> FORMAT_ORDER = createFormatOrder();

    private SabrManifestParser() {
    }

    private static Comparator<MediaFormat> createFormatOrder() {
        Comparator<MediaFormat> byQuality = new MediaFormatComparator();

        return (left, right) -> {
            int result = byQuality.compare(left, right);
            return result != 0 ? result : createId(left).compareTo(createId(right));
        };
    }

    /**
     * @return null when the video has no SABR stream, or none of its formats is known
     */
    @Nullable
    public static SabrManifest parse(@NonNull MediaItemFormatInfo formatInfo) {
        if (formatInfo.isLive() || formatInfo.getServerAbrStreamingUrl() == null || formatInfo.getVideoPlaybackUstreamerConfig() == null
                || formatInfo.getClientInfo() == null || formatInfo.getAdaptiveFormats() == null) {
            return null;
        }

        ClientInfo clientInfo;

        try {
            clientInfo = createClientInfo(formatInfo.getClientInfo());
        } catch (RuntimeException e) {
            return null; // not a client the requests know (see ClientName)
        }

        List<AdaptationSet> adaptationSets = parseAdaptationSets(formatInfo.getAdaptiveFormats());

        if (adaptationSets.isEmpty()) {
            return null;
        }

        return new SabrManifest(
                getDurationMs(formatInfo),
                adaptationSets,
                formatInfo.getServerAbrStreamingUrl(),
                formatInfo.getVideoPlaybackUstreamerConfig(),
                formatInfo.getPoToken(),
                formatInfo.getVideoId(),
                clientInfo);
    }

    /**
     * Its media's, to the ms (see MediaItemFormatInfo#getMediaDurationMs()). Its whole seconds (lengthSeconds) are rounded: past the
     * end, or short of it.
     */
    private static long getDurationMs(MediaItemFormatInfo formatInfo) {
        long lenSeconds = Helpers.parseLong(formatInfo.getLengthSeconds());

        if (lenSeconds <= 0) {
            return C.TIME_UNSET;
        }

        long durationMs = formatInfo.getMediaDurationMs();

        return durationMs > 0 ? durationMs : lenSeconds * 1_000;
    }

    private static List<AdaptationSet> parseAdaptationSets(List<MediaFormat> formats) {
        // The videos of a container are one set, and the sounds of a container and language: high quality first
        Set<MediaFormat> mp4Videos = new TreeSet<>(FORMAT_ORDER);
        Set<MediaFormat> webmVideos = new TreeSet<>(FORMAT_ORDER);
        Map<String, Set<MediaFormat>> mp4Audios = new LinkedHashMap<>();
        Map<String, Set<MediaFormat>> webmAudios = new LinkedHashMap<>();

        for (MediaFormat format : formats) {
            // An OTF format's segment list isn't for SABR
            if (!MediaFormatUtils.isDash(format) || format.getGlobalSegmentList() != null) {
                continue;
            }

            String mimeType = MediaFormatUtils.extractMimeType(format);

            if (mimeType == null) {
                continue;
            }

            switch (mimeType) {
                case MediaFormatUtils.MIME_MP4_VIDEO:
                    mp4Videos.add(format);
                    break;
                case MediaFormatUtils.MIME_WEBM_VIDEO:
                    webmVideos.add(format);
                    break;
                case MediaFormatUtils.MIME_MP4_AUDIO:
                    addAudio(mp4Audios, format);
                    break;
                case MediaFormatUtils.MIME_WEBM_AUDIO:
                    addAudio(webmAudios, format);
                    break;
            }
        }

        List<AdaptationSet> result = new ArrayList<>();
        addAdaptationSets(result, C.TRACK_TYPE_VIDEO, Collections.singletonList(mp4Videos));
        addAdaptationSets(result, C.TRACK_TYPE_VIDEO, Collections.singletonList(webmVideos));
        addAdaptationSets(result, C.TRACK_TYPE_AUDIO, mp4Audios.values());
        addAdaptationSets(result, C.TRACK_TYPE_AUDIO, webmAudios.values());

        return result;
    }

    private static void addAudio(Map<String, Set<MediaFormat>> audios, MediaFormat format) {
        String language = format.getLanguage() != null ? format.getLanguage() : "default";
        Set<MediaFormat> formats = audios.get(language);

        if (formats == null) {
            formats = new TreeSet<>(FORMAT_ORDER);
            audios.put(language, formats);
        }

        formats.add(format);
    }

    private static void addAdaptationSets(List<AdaptationSet> result, int type, Collection<Set<MediaFormat>> formatSets) {
        for (Set<MediaFormat> formats : formatSets) {
            if (formats.isEmpty()) {
                continue;
            }

            List<Representation> representations = new ArrayList<>(formats.size());

            for (MediaFormat format : formats) {
                representations.add(new Representation(createFormat(type, format), hasInitialization(format)));
            }

            result.add(new AdaptationSet(type, formats.iterator().next().getLanguage(), representations));
        }
    }

    private static boolean hasInitialization(MediaFormat format) {
        return format.getSegmentUrlList() != null || format.getIndex() != null && !NULL_INDEX_RANGE.equals(format.getIndex());
    }

    private static Format createFormat(int type, MediaFormat mediaFormat) {
        String codecs = MediaFormatUtils.extractCodecs(mediaFormat);
        Format.Builder builder = new Format.Builder()
                .setId(createId(mediaFormat))
                .setContainerMimeType(MediaFormatUtils.extractMimeType(mediaFormat))
                .setCodecs(codecs)
                .setAverageBitrate(Helpers.parseInt(mediaFormat.getBitrate(), Format.NO_VALUE))
                .setPeakBitrate(Helpers.parseInt(mediaFormat.getBitrate(), Format.NO_VALUE))
                .setLanguage(mediaFormat.getLanguage())
                .setMetadata(new Metadata(new SabrFormatMetadata(
                        Helpers.parseInt(mediaFormat.getITag()),
                        Helpers.parseLong(mediaFormat.getLmt()),
                        mediaFormat.getXtags(),
                        mediaFormat.getAudioTrackId(),
                        mediaFormat.isVb())));

        if (type == C.TRACK_TYPE_VIDEO) {
            builder.setSampleMimeType(MimeTypes.getVideoMediaMimeType(codecs))
                    .setWidth(mediaFormat.getWidth())
                    .setHeight(mediaFormat.getHeight())
                    .setFrameRate(Helpers.parseFloat(mediaFormat.getFps(), Format.NO_VALUE));
        } else {
            builder.setSampleMimeType(MimeTypes.getAudioMediaMimeType(codecs))
                    .setSampleRate(Helpers.parseInt(ITagUtils.getAudioRateByTag(mediaFormat.getITag()), Format.NO_VALUE));
        }

        return builder.build();
    }

    /**
     * As the engine's DASH manifest names its representations (see YouTubeMPDBuilder#createRepresentationId)
     */
    private static String createId(MediaFormat format) {
        return format.getITag() + (format.isVb() ? "-vb" : "") + (format.isDrc() ? "-drc" : "");
    }

    /**
     * Of the formats fetched again for a new session (see SabrManifest#requestSessionRefresh): null when they have no SABR stream
     */
    @Nullable
    public static SabrSession parseSession(@Nullable MediaItemFormatInfo formatInfo) {
        if (formatInfo == null || formatInfo.getServerAbrStreamingUrl() == null || formatInfo.getVideoPlaybackUstreamerConfig() == null
                || formatInfo.getClientInfo() == null || formatInfo.getAdaptiveFormats() == null) {
            return null;
        }

        ClientInfo clientInfo;

        try {
            clientInfo = createClientInfo(formatInfo.getClientInfo());
        } catch (RuntimeException e) {
            return null; // not a client the requests know (see ClientName)
        }

        Set<Integer> itags = new HashSet<>();

        for (MediaFormat format : formatInfo.getAdaptiveFormats()) {
            int itag = Helpers.parseInt(format.getITag());

            if (itag > 0) {
                itags.add(itag);
            }
        }

        return new SabrSession(formatInfo.getServerAbrStreamingUrl(), formatInfo.getVideoPlaybackUstreamerConfig(),
                formatInfo.getPoToken(), clientInfo, itags);
    }

    /**
     * Of the SABR requests (see StreamerContext)
     */
    public static ClientInfo createClientInfo(MediaItemFormatInfo.ClientInfo clientInfo) {
        ClientInfo.Builder builder = ClientInfo.newBuilder()
                .setClientName(ClientName.valueOf(clientInfo.getClientName().toUpperCase(Locale.ROOT)))
                .setClientVersion(clientInfo.getClientVersion())
                .setOsName(clientInfo.getOsName())
                .setOsVersion(clientInfo.getOsVersion());

        // The device its player request said it runs on (e.g. ANDROID_XR's Galaxy XR): the stream is asked as the same one
        if (clientInfo.getDeviceMake() != null) {
            builder.setDeviceMake(clientInfo.getDeviceMake());
        }

        if (clientInfo.getDeviceModel() != null) {
            builder.setDeviceModel(clientInfo.getDeviceModel());
        }

        if (clientInfo.getAndroidSdkVersion() > 0) {
            builder.setAndroidSdkVersion(clientInfo.getAndroidSdkVersion());
        }

        return builder.build();
    }
}
