package com.nuvio.tv.core.player.dvmkv;

import android.util.SparseArray;
import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Log;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.ExtractorInput;
import java.io.IOException;
import java.util.Arrays;

/**
 * Early peek scanner, which also keeps a {@link DolbyVisionPrimer} for the video tracks that want
 * one, and bitstream refiner for Matroska audio tracks whose container CodecID does
 * not distinguish sub-formats:
 * <ul>
 *   <li>{@code A_EAC3}: distinguishes Dolby Digital Plus with Dolby Atmos ({@code audio/eac3-joc})
 *       from plain E-AC-3.
 *   <li>{@code A_TRUEHD}: attaches {@link DolbyAtmosMetadata} when a major sync signals Atmos
 *       (keeping {@code audio/truehd} for passthrough).
 *   <li>{@code A_DTS} / {@code A_DTS/EXPRESS} / {@code A_DTS/LOSSLESS}: distinguishes core DTS,
 *       DTS-HD (MA / HRA / Express), and DTS:X.
 * </ul>
 */
@UnstableApi
final class MatroskaEarlyAudioAnalyzer {

  private static final String TAG = "MatroskaEarlyAudio";

  private static final int ID_CLUSTER = 0x1F43B675;
  private static final int ID_BLOCK_GROUP = 0xA0;
  private static final int ID_BLOCK = 0xA1;
  private static final int ID_SIMPLE_BLOCK = 0xA3;

  private static final int LACING_XIPH = 1;
  private static final int LACING_FIXED_SIZE = 2;
  private static final int LACING_EBML = 3;

  private static final int MAX_EARLY_SCAN_BYTES = 8 * 1024 * 1024;
  private static final int MAX_EARLY_FRAME_BYTES = 256 * 1024;
  private static final int INITIAL_SCAN_BUFFER_BYTES = 64 * 1024;
  private static final int CONTENT_COMPRESSION_ZLIB = 0;

  static final String CODEC_ID_E_AC3 = "A_EAC3";
  static final String CODEC_ID_TRUEHD = "A_TRUEHD";
  static final String CODEC_ID_DTS = "A_DTS";
  static final String CODEC_ID_DTS_EXPRESS = "A_DTS/EXPRESS";
  static final String CODEC_ID_DTS_LOSSLESS = "A_DTS/LOSSLESS";

  static final class RefinementResult {
    final Format format;
    final boolean resolved;

    RefinementResult(Format format, boolean resolved) {
      this.format = format;
      this.resolved = resolved;
    }
  }

  private final SparseArray<MatroskaExtractor.Track> tracks;
  private byte[] scanBuffer = new byte[INITIAL_SCAN_BUFFER_BYTES];
  private int scanFilled = 0;

  private MatroskaEarlyAudioAnalyzer(SparseArray<MatroskaExtractor.Track> tracks) {
    this.tracks = tracks;
  }

  /**
   * Best-effort refinement of pending audio track formats (and Dolby Vision primers) before {@code finishTracksElement()}
   * publishes formats. The input must sit right after the Tracks element. Never consumes input and
   * always resets the peek position; the scan buffer is released once this call returns.
   */
  static void analyzeEarly(ExtractorInput input, SparseArray<MatroskaExtractor.Track> tracks) {
    if (!needsEarlyScan(tracks, /* cursor= */ 0)) {
      return;
    }
    MatroskaEarlyAudioAnalyzer analyzer = new MatroskaEarlyAudioAnalyzer(tracks);
    try {
      input.resetPeekPosition();
      analyzer.scanElementSequence(input, 0, MAX_EARLY_SCAN_BYTES);
    } catch (IOException | RuntimeException e) {
      Log.w(TAG, "Early audio analysis aborted, keeping provisional format: " + e.getMessage());
    } finally {
      try {
        input.resetPeekPosition();
      } catch (RuntimeException ignored) {
        // Nothing to reset.
      }
    }
  }

  /**
   * Refines an audio track's {@link Format} from a single sample (optionally prefixed with
   * Matroska header-stripped bytes).
   */
  static RefinementResult refineSample(
      String codecId,
      Format format,
      byte[] sampleData,
      int offset,
      int length,
      @Nullable byte[] strippedBytes) {
    byte[] combined = prependStrippedBytes(sampleData, offset, length, strippedBytes);
    int sampleOffset = combined == sampleData ? offset : 0;
    int sampleLength = combined == sampleData ? length : combined.length;

    if (CODEC_ID_E_AC3.equals(codecId)) {
      if (DolbyAudioUtil.isEac3JocSample(combined, sampleOffset, sampleLength)) {
        Format updated =
            MimeTypes.AUDIO_E_AC3_JOC.equals(format.sampleMimeType)
                ? format
                : format.buildUpon().setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC).build();
        return new RefinementResult(updated, /* resolved= */ true);
      }
      return new RefinementResult(format, /* resolved= */ true);
    }

    if (CODEC_ID_TRUEHD.equals(codecId)) {
      DolbyAudioUtil.TrueHdAtmosResult result =
          DolbyAudioUtil.detectTrueHdAtmos(combined, sampleOffset, sampleLength);
      if (result == DolbyAudioUtil.TrueHdAtmosResult.ATMOS) {
        return new RefinementResult(DolbyAtmosMetadata.attach(format), /* resolved= */ true);
      }
      if (result == DolbyAudioUtil.TrueHdAtmosResult.PLAIN) {
        return new RefinementResult(format, /* resolved= */ true);
      }
      return new RefinementResult(format, /* resolved= */ false);
    }

    if (CODEC_ID_DTS.equals(codecId)
        || CODEC_ID_DTS_EXPRESS.equals(codecId)
        || CODEC_ID_DTS_LOSSLESS.equals(codecId)) {
      byte[] frameBytes =
          sampleOffset == 0 && sampleLength == combined.length
              ? combined
              : Arrays.copyOfRange(combined, sampleOffset, sampleOffset + sampleLength);
      Format updated = format;
      if (!CODEC_ID_DTS_LOSSLESS.equals(codecId)) {
        String mimeType = DtsUtil.sniffDtsAudioMimeType(frameBytes);
        if (mimeType == null) {
          // An empty or cut frame says nothing about the track: look at the next one.
          return new RefinementResult(format, /* resolved= */ false);
        }
        if (!mimeType.equals(updated.sampleMimeType)) {
          updated = updated.buildUpon().setSampleMimeType(mimeType).build();
        }
      }
      updated = DtsStreamType.refineFormat(updated, frameBytes, 0, frameBytes.length);
      return new RefinementResult(updated, /* resolved= */ true);
    }

    return new RefinementResult(format, /* resolved= */ true);
  }

  private static byte[] prependStrippedBytes(
      byte[] sampleData, int offset, int length, @Nullable byte[] strippedBytes) {
    if (strippedBytes == null || strippedBytes.length == 0) {
      return sampleData;
    }
    byte[] combined = new byte[strippedBytes.length + length];
    System.arraycopy(strippedBytes, 0, combined, 0, strippedBytes.length);
    System.arraycopy(sampleData, offset, combined, strippedBytes.length, length);
    return combined;
  }

  private static boolean isEarlyAnalyzable(MatroskaExtractor.Track track) {
    return track.waitingForAudioAnalysis
        && track.format != null
        && !track.hasContentEncryption
        && track.contentCompressionAlgorithm != CONTENT_COMPRESSION_ZLIB;
  }

  private static boolean needsEarlyScan(
      SparseArray<MatroskaExtractor.Track> tracks, int cursor) {
    for (int i = 0; i < tracks.size(); i++) {
      MatroskaExtractor.Track track = tracks.valueAt(i);
      if (isEarlyAnalyzable(track)
          || (cursor < DolbyVisionPrimer.MAX_PEEK_BYTES
              && track.primer != null
              && track.primer.pending)) {
        return true;
      }
    }
    return false;
  }

  private boolean ensureScanBytes(ExtractorInput input, int length) throws IOException {
    if (length <= scanFilled) {
      return true;
    }
    if (length > MAX_EARLY_SCAN_BYTES) {
      return false;
    }
    if (scanBuffer.length < length) {
      int newSize = scanBuffer.length;
      while (newSize < length) {
        newSize = Math.min(MAX_EARLY_SCAN_BYTES, newSize * 2);
      }
      scanBuffer = Arrays.copyOf(scanBuffer, newSize);
    }
    int needed = length - scanFilled;
    if (!input.peekFully(scanBuffer, scanFilled, needed, /* allowEndOfInput= */ true)) {
      return false;
    }
    scanFilled = length;
    return true;
  }

  private void scanElementSequence(ExtractorInput input, int cursor, int sequenceEnd)
      throws IOException {
    while (cursor < sequenceEnd && needsEarlyScan(tracks, cursor)) {
      if (!ensureScanBytes(input, cursor + 1)) {
        return;
      }
      int idLength = ebmlVintLength(scanBuffer[cursor] & 0xFF);
      if (idLength == 0 || idLength > 4 || !ensureScanBytes(input, cursor + idLength + 1)) {
        return;
      }
      long id = readEbmlElementId(cursor, idLength);
      int sizeOffset = cursor + idLength;
      int sizeLength = ebmlVintLength(scanBuffer[sizeOffset] & 0xFF);
      if (sizeLength == 0 || !ensureScanBytes(input, sizeOffset + sizeLength)) {
        return;
      }
      long dataSize = readEbmlVintValue(sizeOffset, sizeLength);
      boolean unknownSize = dataSize == (1L << (7 * sizeLength)) - 1;
      int dataStart = sizeOffset + sizeLength;
      long dataEndLong = unknownSize ? Long.MAX_VALUE : (long) dataStart + dataSize;
      int dataEnd = dataEndLong > sequenceEnd ? sequenceEnd : (int) dataEndLong;

      if (id == ID_CLUSTER || id == ID_BLOCK_GROUP) {
        scanElementSequence(input, dataStart, dataEnd);
        if (unknownSize || dataEndLong > sequenceEnd) {
          return;
        }
        cursor = dataEnd;
      } else if (id == ID_SIMPLE_BLOCK || id == ID_BLOCK) {
        analyzeAudioBlock(input, dataStart, dataEnd, dataEndLong > sequenceEnd);
        if (unknownSize || dataEndLong > sequenceEnd) {
          return;
        }
        cursor = dataEnd;
      } else {
        if (unknownSize || dataEndLong > sequenceEnd) {
          return;
        }
        cursor = dataEnd;
      }
    }
  }

  private void analyzeAudioBlock(
      ExtractorInput input, int dataStart, int dataEnd, boolean truncatedToBudget)
      throws IOException {
    if (dataEnd <= dataStart || !ensureScanBytes(input, Math.min(dataEnd, dataStart + 8))) {
      return;
    }
    int trackNumberLength = ebmlVintLength(scanBuffer[dataStart] & 0xFF);
    if (trackNumberLength == 0 || dataStart + trackNumberLength + 3 > dataEnd) {
      return;
    }
    int trackNumber = (int) readEbmlVintValue(dataStart, trackNumberLength);
    MatroskaExtractor.Track track = tracks.get(trackNumber);
    if (track != null && track.primer != null) {
      retainPrimer(input, track, dataStart + trackNumberLength, dataEnd);
      return;
    }
    if (track == null || !isEarlyAnalyzable(track)) {
      return;
    }
    int pos = dataStart + trackNumberLength;
    int flags = scanBuffer[pos + 2] & 0xFF;
    pos += 3; // Skip 2-byte relative timecode and flags byte.

    int lacing = (flags & 0x06) >> 1;
    int firstFrameSize = dataEnd - pos;
    if (lacing != 0) {
      if (pos >= dataEnd || !ensureScanBytes(input, pos + 1)) {
        return;
      }
      int laceCountMinusOne = scanBuffer[pos++] & 0xFF;
      int frameCount = laceCountMinusOne + 1;
      firstFrameSize = dataEnd - pos;
      switch (lacing) {
        case LACING_XIPH: {
          int parsedFirst = 0;
          for (int i = 0; i < laceCountMinusOne; i++) {
            int laceSize = 0;
            int value;
            do {
              if (pos >= dataEnd || !ensureScanBytes(input, pos + 1)) {
                return;
              }
              value = scanBuffer[pos++] & 0xFF;
              laceSize += value;
            } while (value == 0xFF);
            if (i == 0) {
              parsedFirst = laceSize;
            }
          }
          if (laceCountMinusOne > 0) {
            firstFrameSize = parsedFirst;
          }
          break;
        }
        case LACING_FIXED_SIZE: {
          if (truncatedToBudget) {
            // Fixed-size lacing divides the true block payload evenly; avoid guessing if truncated.
            firstFrameSize = Math.min(dataEnd - pos, MAX_EARLY_FRAME_BYTES);
          } else {
            firstFrameSize = (dataEnd - pos) / frameCount;
          }
          break;
        }
        case LACING_EBML: {
          int parsedFirst = 0;
          for (int i = 0; i < laceCountMinusOne; i++) {
            if (pos >= dataEnd || !ensureScanBytes(input, pos + 1)) {
              return;
            }
            int sizeLen = ebmlVintLength(scanBuffer[pos] & 0xFF);
            if (sizeLen == 0 || pos + sizeLen > dataEnd || !ensureScanBytes(input, pos + sizeLen)) {
              return;
            }
            if (i == 0) {
              parsedFirst = (int) Math.min(MAX_EARLY_FRAME_BYTES, readEbmlVintValue(pos, sizeLen));
            }
            pos += sizeLen;
          }
          if (laceCountMinusOne > 0) {
            firstFrameSize = parsedFirst;
          }
          break;
        }
        default:
          return;
      }
    }

    int available = Math.min(dataEnd - pos, firstFrameSize);
    int frameLength = Math.min(available, MAX_EARLY_FRAME_BYTES);
    if (frameLength <= 0 || !ensureScanBytes(input, pos + frameLength)) {
      return;
    }

    RefinementResult result =
        refineSample(
            track.codecId,
            track.format,
            scanBuffer,
            pos,
            frameLength,
            track.sampleStrippedBytes);
    track.format = result.format;
    if (result.resolved) {
      track.waitingForAudioAnalysis = false;
      track.audioAnalysisRemainingSamples = 0;
    } else if (track.audioAnalysisRemainingSamples > 0) {
      track.audioAnalysisRemainingSamples--;
      if (track.audioAnalysisRemainingSamples == 0) {
        track.waitingForAudioAnalysis = false;
      }
    }
  }

  /** Keeps the first video block for {@link DolbyVisionPrimer}, unless it is laced or too large. */
  private void retainPrimer(
      ExtractorInput input, MatroskaExtractor.Track track, int headerStart, int dataEnd)
      throws IOException {
    DolbyVisionPrimer primer = track.primer;
    if (primer == null || !primer.pending) {
      return;
    }
    primer.pending = false;
    int flags = scanBuffer[headerStart + 2] & 0xFF;
    int pos = headerStart + 3; // Skip 2-byte relative timecode and flags byte.
    if ((flags & 0x06) == 0
        && pos < dataEnd
        && dataEnd <= DolbyVisionPrimer.MAX_PEEK_BYTES
        && ensureScanBytes(input, dataEnd)) {
      primer.retain(Arrays.copyOfRange(scanBuffer, pos, dataEnd), track.nalUnitLengthFieldLength);
    }
  }

  private static int ebmlVintLength(int firstByte) {
    int mask = 0x80;
    for (int length = 1; length <= 8; length++) {
      if ((firstByte & mask) != 0) {
        return length;
      }
      mask >>= 1;
    }
    return 0;
  }

  private long readEbmlElementId(int offset, int length) {
    long value = 0;
    for (int i = 0; i < length; i++) {
      value = (value << 8) | (scanBuffer[offset + i] & 0xFF);
    }
    return value;
  }

  private long readEbmlVintValue(int offset, int length) {
    long value = scanBuffer[offset] & (0xFF >>> length);
    for (int i = 1; i < length; i++) {
      value = (value << 8) | (scanBuffer[offset + i] & 0xFF);
    }
    return value;
  }
}
