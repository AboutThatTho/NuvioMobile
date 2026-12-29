package com.nuvio.sabr;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.trackselection.FixedTrackSelection;

import com.nuvio.sabr.manifest.AdaptationSet;
import com.nuvio.sabr.manifest.Representation;
import com.nuvio.sabr.manifest.SabrManifest;
import com.nuvio.sabr.parser.models.FormatSelector;
import com.nuvio.sabr.protos.videostreaming.StreamerContext.ClientInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The manifests, formats and chunk sources the tests share. */
public final class TestManifests {
    public static final String SABR_URL = "https://rr1---sn-primary.googlevideo.com/videoplayback?mn=sn-primary%2Csn-secondary";
    public static final long DURATION_MS = 60_000;

    private TestManifests() {
    }

    public static Format video(int itag, int height) {
        return new Format.Builder().setId(String.valueOf(itag)).setContainerMimeType(MimeTypes.VIDEO_MP4)
                .setSampleMimeType(MimeTypes.VIDEO_H264).setAverageBitrate(height * 1_000).setPeakBitrate(height * 1_000)
                .setWidth(height * 16 / 9).setHeight(height).setFrameRate(30).build();
    }

    public static Format audio(int itag) {
        return new Format.Builder().setId(String.valueOf(itag)).setContainerMimeType(MimeTypes.AUDIO_MP4)
                .setSampleMimeType(MimeTypes.AUDIO_AAC).setAverageBitrate(128_000).setPeakBitrate(128_000).setLanguage("en").build();
    }

    public static AdaptationSet set(int type, boolean hasInitialization, Format... formats) {
        List<Representation> representations = new ArrayList<>();

        for (Format format : formats) {
            representations.add(new Representation(format, hasInitialization));
        }

        return new AdaptationSet(type, null, representations);
    }

    public static SabrManifest manifest(String url, String config, AdaptationSet... sets) {
        return new SabrManifest(DURATION_MS, Arrays.asList(sets), url, config, null, "test", ClientInfo.getDefaultInstance());
    }

    public static DefaultSabrChunkSource source(SabrManifest manifest, AdaptationSet set, int selected) {
        return new DefaultSabrChunkSource(manifest, set, selection(set, selected), new ByteArrayDataSource(new byte[] {0}));
    }

    public static ExoTrackSelection selection(AdaptationSet set, int selected) {
        return new FixedTrackSelection(group(set), selected);
    }

    public static TrackGroup group(AdaptationSet set) {
        Format[] formats = new Format[set.representations.size()];

        for (int i = 0; i < formats.length; i++) {
            formats[i] = set.representations.get(i).format;
        }

        return new TrackGroup(formats);
    }

    public static FormatSelector selector(int type, int itag) {
        return new FormatSelector("selected", false, type == C.TRACK_TYPE_VIDEO ? video(itag, 1080) : audio(itag));
    }
}
