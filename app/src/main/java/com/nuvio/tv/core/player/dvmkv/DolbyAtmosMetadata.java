package com.nuvio.tv.core.player.dvmkv;

import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;

/**
 * Marks a track whose audio bitstream carries Dolby Atmos metadata when the Media3 MIME type alone
 * does not distinguish it (e.g. Dolby TrueHD with Atmos, which keeps {@link MimeTypes#AUDIO_TRUEHD}
 * for Android/IEC passthrough compatibility).
 */
@UnstableApi
public enum DolbyAtmosMetadata implements Metadata.Entry {
  INSTANCE;

  /** Returns true when {@code format} signals Dolby Atmos via E-AC-3 JOC MIME or this entry. */
  public static boolean isAtmos(@Nullable Format format) {
    if (format == null) {
      return false;
    }
    if (MimeTypes.AUDIO_E_AC3_JOC.equals(format.sampleMimeType)) {
      return true;
    }
    if (format.metadata == null) {
      return false;
    }
    for (int i = 0; i < format.metadata.length(); i++) {
      if (format.metadata.get(i) instanceof DolbyAtmosMetadata) {
        return true;
      }
    }
    return false;
  }

  /** Returns {@code format} with {@link #INSTANCE} attached, or {@code format} if already set. */
  public static Format attach(Format format) {
    if (format.metadata != null) {
      for (int i = 0; i < format.metadata.length(); i++) {
        if (format.metadata.get(i) instanceof DolbyAtmosMetadata) {
          return format;
        }
      }
    }
    Metadata metadata =
        format.metadata == null
            ? new Metadata(INSTANCE)
            : format.metadata.copyWithAppendedEntries(INSTANCE);
    return format.buildUpon().setMetadata(metadata).build();
  }
}
