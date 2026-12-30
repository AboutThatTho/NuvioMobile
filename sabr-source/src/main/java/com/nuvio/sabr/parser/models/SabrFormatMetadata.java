package com.nuvio.sabr.parser.models;

import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;

import java.util.Objects;

/**
 * Carries what a SABR request names a format by through ExoPlayer's track selection: the player's format id may have a suffix.
 */
public final class SabrFormatMetadata implements Metadata.Entry {
    public final int itag;
    /** 0 when not given */
    public final long lastModified;
    @Nullable public final String xTags;
    @Nullable public final String audioTrackId;
    public final boolean isVoiceBoost;

    public SabrFormatMetadata(int itag, long lastModified, @Nullable String xTags, @Nullable String audioTrackId, boolean isVoiceBoost) {
        this.itag = itag;
        this.lastModified = lastModified;
        this.xTags = xTags;
        this.audioTrackId = audioTrackId;
        this.isVoiceBoost = isVoiceBoost;
    }

    /**
     * The format's, null for none
     */
    @Nullable
    public static SabrFormatMetadata of(@Nullable Format format) {
        if (format == null || format.metadata == null) {
            return null;
        }

        for (int i = 0; i < format.metadata.length(); i++) {
            if (format.metadata.get(i) instanceof SabrFormatMetadata) {
                return (SabrFormatMetadata) format.metadata.get(i);
            }
        }

        return null;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }

        if (!(obj instanceof SabrFormatMetadata)) {
            return false;
        }

        SabrFormatMetadata other = (SabrFormatMetadata) obj;

        return itag == other.itag && lastModified == other.lastModified && isVoiceBoost == other.isVoiceBoost
                && Objects.equals(xTags, other.xTags) && Objects.equals(audioTrackId, other.audioTrackId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(itag, lastModified, xTags, audioTrackId, isVoiceBoost);
    }
}
