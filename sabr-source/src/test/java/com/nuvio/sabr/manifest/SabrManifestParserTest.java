package com.nuvio.sabr.manifest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;


import androidx.test.ext.junit.runners.AndroidJUnit4;

import androidx.media3.common.C;
import com.nuvio.sabr.protos.videostreaming.StreamerContext.ClientName;
import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

@RunWith(AndroidJUnit4.class)
@Config(sdk = 28)
public class SabrManifestParserTest {
    /**
     * The iOS client's name is "iOS": on a Turkish device its upper case was "İOS" (dotted capital I), which no ClientName is, and
     * every SABR start with it threw
     */
    @Test
    public void theClientNameIsUpperCasedTheSameInAnyLocale() {
        Locale defaultLocale = Locale.getDefault();
        MediaItemFormatInfo.ClientInfo clientInfo = mock(MediaItemFormatInfo.ClientInfo.class);
        when(clientInfo.getClientName()).thenReturn("iOS");
        when(clientInfo.getClientVersion()).thenReturn("test");
        when(clientInfo.getOsName()).thenReturn("iPhone");
        when(clientInfo.getOsVersion()).thenReturn("");

        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            assertEquals(ClientName.IOS, SabrManifestParser.createClientInfo(clientInfo).getClientName());
        } finally {
            Locale.setDefault(defaultLocale);
        }
    }

    /**
     * A video's length is its media's, to the ms: the longest of its formats. Its whole seconds (1972) are past the end
     * (9lKpEOEbr0U), where a stopped video's player didn't get ready
     */
    @Test
    public void aVideoLastsAsLongAsItsLongestFormat() {
        MediaItemFormatInfo formatInfo = videoFormatInfo("1972", false, audio("140", "en", 1_971_719), audio("140", "en", 1_971_792), audio("140", "en", 1_971_741));

        SabrManifest manifest = SabrManifestParser.parse(formatInfo);

        assertEquals(1_971_792, manifest.durationMs);
    }

    /**
     * Formats without a length: the whole seconds, as before
     */
    @Test
    public void aVideoWithoutFormatLengthsLastsItsWholeSeconds() {
        MediaItemFormatInfo formatInfo = videoFormatInfo("1972", false, audio("140", "en", 0), audio("140", "en", -1));

        assertEquals(1_972_000, SabrManifestParser.parse(formatInfo).durationMs);
    }

    /**
     * A finished stream is a video: its length, no live timeline
     */
    @Test
    public void aFinishedStreamIsAVideo() {
        MediaItemFormatInfo formatInfo = videoFormatInfo("2031", false, audio("140", "en", 2_030_910));

        SabrManifest manifest = SabrManifestParser.parse(formatInfo);

        assertEquals(2_030_910, manifest.durationMs);
    }

    /**
     * Named as the DASH manifest names them, so a quality or a sound picked in one is found in the other. The copies of an itag (voice
     * boost, stable volume) are formats of their own.
     */
    @Test
    public void aLanguagesSoundsAreOneSet() {
        MediaFormat drc = audio("140", "en", 60_000);
        when(drc.isDrc()).thenReturn(true);
        MediaFormat voiceBoost = audio("140", "en", 60_000);
        when(voiceBoost.isVb()).thenReturn(true);

        SabrManifest manifest = SabrManifestParser.parse(
                videoFormatInfo("60", false, audio("140", "en", 60_000), drc, voiceBoost, audio("140", "de", 60_000)));

        List<String> ids = new ArrayList<>();
        for (AdaptationSet set : manifest.adaptationSets) {
            assertEquals(C.TRACK_TYPE_AUDIO, set.type);
            for (Representation representation : set.representations) {
                ids.add(representation.format.language + " " + representation.format.id);
            }
        }
        assertEquals(Arrays.asList("en 140", "en 140-drc", "en 140-vb", "de 140"), ids);
    }

    /** It plays by its HLS or DASH manifest. */
    @Test
    public void aLiveStreamHasNoSabrManifest() {
        assertNull(SabrManifestParser.parse(videoFormatInfo("0", true, audio("140", "en", 0))));
    }

    @Test
    public void aVideoWithoutSabrHasNoManifest() {
        MediaItemFormatInfo formatInfo = videoFormatInfo("60", false, audio("140", "en", 60_000));
        when(formatInfo.getServerAbrStreamingUrl()).thenReturn(null);

        assertNull(SabrManifestParser.parse(formatInfo));
    }

    private static MediaFormat audio(String itag, String language, int approxDurationMs) {
        MediaFormat format = mock(MediaFormat.class);
        when(format.getITag()).thenReturn(itag);
        when(format.getLanguage()).thenReturn(language);
        when(format.getMimeType()).thenReturn("audio/mp4; codecs=\"mp4a.40.2\"");
        when(format.getApproxDurationMs()).thenReturn(approxDurationMs);
        when(format.getGlobalSegmentList()).thenReturn(null); // a mock's empty list is an OTF format's
        when(format.getSegmentUrlList()).thenReturn(null);

        return format;
    }

    private static MediaItemFormatInfo videoFormatInfo(String lengthSeconds, boolean isLive, MediaFormat... formats) {
        MediaItemFormatInfo formatInfo = mock(MediaItemFormatInfo.class);
        MediaItemFormatInfo.ClientInfo clientInfo = mock(MediaItemFormatInfo.ClientInfo.class);
        when(clientInfo.getClientName()).thenReturn("WEB");
        when(clientInfo.getClientVersion()).thenReturn("test");
        when(clientInfo.getOsName()).thenReturn("");
        when(clientInfo.getOsVersion()).thenReturn("");
        when(formatInfo.getClientInfo()).thenReturn(clientInfo);
        when(formatInfo.getLengthSeconds()).thenReturn(lengthSeconds);
        when(formatInfo.isLive()).thenReturn(isLive);
        when(formatInfo.getMediaDurationMs()).thenAnswer(invocation ->
                MediaItemFormatInfo.getMediaDurationMs(formatInfo.getAdaptiveFormats(), formatInfo.getLengthSeconds()));
        when(formatInfo.getVideoId()).thenReturn("test");
        when(formatInfo.getServerAbrStreamingUrl()).thenReturn("https://media.example/videoplayback");
        when(formatInfo.getVideoPlaybackUstreamerConfig()).thenReturn("Cg==");
        when(formatInfo.getAdaptiveFormats()).thenReturn(Arrays.asList(formats));

        return formatInfo;
    }
}
