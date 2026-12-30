package com.nuvio.tv.core.player.dvmkv;

import androidx.annotation.Nullable;
import androidx.media3.common.ParserException;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.container.NalUnitUtil;
import java.io.ByteArrayOutputStream;

/**
 * A Dolby Vision track's first full picture, kept so a decoder that stalls after a seek can be
 * started with it. Lives on one track's Format, never shared between source files.
 */
@UnstableApi
public final class DolbyVisionPrimer {

  /** How far past the Tracks element the first picture is looked for. */
  static final int MAX_PEEK_BYTES = 1024 * 1024;

  @Nullable public volatile byte[] idr;
  /** Whether the first video block is still to be looked at. */
  boolean pending = true;

  /** Keeps {@code sample}, the track's first length-delimited HEVC sample, as Annex B. */
  void retain(byte[] sample, int nalUnitLengthFieldLength) throws ParserException {
    idr = convertLengthDelimitedSampleToAnnexB(
        sample, sample.length, nalUnitLengthFieldLength, "V_MPEGH/ISO/HEVC");
  }

  private static byte[] convertLengthDelimitedSampleToAnnexB(
      byte[] sampleLengthDelimitedData, int dataLength, int nalUnitLengthFieldLength, String codecId)
      throws ParserException {
    if (nalUnitLengthFieldLength <= 0 || nalUnitLengthFieldLength > 4) {
      throw ParserException.createForMalformedContainer(
          "Invalid NAL length field size for " + codecId + ": " + nalUnitLengthFieldLength,
          /* cause= */ null);
    }

    ParsableByteArray source = new ParsableByteArray(sampleLengthDelimitedData, dataLength);
    ByteArrayOutputStream output = new ByteArrayOutputStream(dataLength + 64);
    while (source.bytesLeft() > 0) {
      if (source.bytesLeft() < nalUnitLengthFieldLength) {
        throw ParserException.createForMalformedContainer(
            "Truncated NAL length for " + codecId, /* cause= */ null);
      }
      int nalLength = 0;
      for (int i = 0; i < nalUnitLengthFieldLength; i++) {
        nalLength = (nalLength << 8) | source.readUnsignedByte();
      }
      if (nalLength < 0 || source.bytesLeft() < nalLength) {
        throw ParserException.createForMalformedContainer(
            "Invalid NAL length for " + codecId + ": " + nalLength, /* cause= */ null);
      }
      output.write(NalUnitUtil.NAL_START_CODE, 0, NalUnitUtil.NAL_START_CODE.length);
      output.write(source.getData(), source.getPosition(), nalLength);
      source.skipBytes(nalLength);
    }
    return output.toByteArray();
  }
}
