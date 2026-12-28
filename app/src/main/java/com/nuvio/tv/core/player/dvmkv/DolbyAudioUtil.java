package com.nuvio.tv.core.player.dvmkv;

import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.ParsableBitArray;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.Ac3Util;

/**
 * Bitstream helpers for detecting Dolby Atmos inside raw Matroska / BDAV audio samples:
 * <ul>
 *   <li>E-AC-3 JOC (Dolby Digital Plus with Dolby Atmos) via syncframe BSI {@code addbsi}
 *       extension type A signaling (ETSI TS 102 366 / ETSI TS 103 420).
 *   <li>Dolby TrueHD with Dolby Atmos via the major sync header's substream count and
 *       {@code substream_info} 16-channel presentation flag.
 * </ul>
 */
@UnstableApi
public final class DolbyAudioUtil {

  /** Result of inspecting a TrueHD sample for Dolby Atmos signaling. */
  public enum TrueHdAtmosResult {
    /** A major sync confirmed Dolby Atmos (4+ substreams or 16-channel presentation bit set). */
    ATMOS,
    /** A major sync confirmed standard TrueHD without Dolby Atmos. */
    PLAIN,
    /** The sample did not contain a complete TrueHD major sync access unit. */
    NO_MAJOR_SYNC
  }

  private static final int AC3_SYNC_BYTE_0 = 0x0B;
  private static final int AC3_SYNC_BYTE_1 = 0x77;
  private static final int MIN_EAC3_HEADER_BYTES = 6;
  private static final int MIN_TRUEHD_MAJOR_SYNC_BYTES = 22;
  private static final int[] BLOCKS_PER_SYNCFRAME_BY_NUMBLKSCOD = {1, 2, 3, 6};

  /**
   * Returns true if any E-AC-3 syncframe in {@code data[offset .. offset + length)} signals Joint
   * Object Coding (Dolby Atmos) via {@code addbsi} extension type A.
   */
  public static boolean isEac3JocSample(byte[] data, int offset, int length) {
    if (data == null || offset < 0 || length < MIN_EAC3_HEADER_BYTES) {
      return false;
    }
    int end = Math.min(data.length, offset + length);
    int pos = offset;
    while (pos + MIN_EAC3_HEADER_BYTES <= end) {
      if ((data[pos] & 0xFF) != AC3_SYNC_BYTE_0 || (data[pos + 1] & 0xFF) != AC3_SYNC_BYTE_1) {
        return false;
      }
      int bsid = (data[pos + 5] & 0xFF) >>> 3;
      if (bsid <= 10 || bsid > 16) {
        // Plain AC-3 (bsid <= 10) or invalid bsid cannot carry E-AC-3 JOC.
        return false;
      }
      int frmsiz = ((data[pos + 2] & 0x07) << 8) | (data[pos + 3] & 0xFF);
      int frameSize = (frmsiz + 1) * 2;
      if (frameSize < MIN_EAC3_HEADER_BYTES) {
        return false;
      }
      int frameLimit = Math.min(end, pos + frameSize);
      if (syncframeHasJoc(data, pos, frameLimit)) {
        return true;
      }
      if (pos + frameSize > end) {
        break;
      }
      pos += frameSize;
    }
    return false;
  }

  /**
   * Inspects TrueHD access units in {@code data[offset .. offset + length)} for a major sync and
   * reports whether it signals Dolby Atmos.
   */
  public static TrueHdAtmosResult detectTrueHdAtmos(byte[] data, int offset, int length) {
    if (data == null || offset < 0 || length < 8) {
      return TrueHdAtmosResult.NO_MAJOR_SYNC;
    }
    int end = Math.min(data.length, offset + length);
    int pos = offset;
    while (pos + 4 <= end) {
      int unitLength = (((data[pos] & 0x0F) << 8) | (data[pos + 1] & 0xFF)) * 2;
      if (unitLength < 4 || pos + unitLength > end) {
        break;
      }
      if (isTrueHdMajorSync(data, pos, unitLength)) {
        return isTrueHdMajorSyncAtmos(data, pos, unitLength)
            ? TrueHdAtmosResult.ATMOS
            : TrueHdAtmosResult.PLAIN;
      }
      pos += unitLength;
    }
    return TrueHdAtmosResult.NO_MAJOR_SYNC;
  }

  /** Returns true when a single TrueHD access unit at {@code offset} is a TrueHD major sync. */
  public static boolean isTrueHdMajorSync(byte[] data, int offset, int unitLength) {
    return data != null
        && offset >= 0
        && unitLength >= MIN_TRUEHD_MAJOR_SYNC_BYTES
        && offset + MIN_TRUEHD_MAJOR_SYNC_BYTES <= data.length
        && (data[offset + 4] & 0xFF) == 0xF8
        && (data[offset + 5] & 0xFF) == 0x72
        && (data[offset + 6] & 0xFF) == 0x6F
        && (data[offset + 7] & 0xFF) == 0xBA;
  }

  /**
   * Returns true when a TrueHD major sync access unit signals Dolby Atmos (4+ substreams or the
   * 16-channel Atmos presentation flag in {@code substream_info}).
   */
  public static boolean isTrueHdMajorSyncAtmos(byte[] data, int offset, int unitLength) {
    if (!isTrueHdMajorSync(data, offset, unitLength)) {
      return false;
    }
    int numSubstreams = (data[offset + 20] & 0xFF) >>> 4;
    int substreamInfo = data[offset + 21] & 0xFF;
    return numSubstreams >= 4 || (substreamInfo & 0x80) != 0;
  }

  private static boolean syncframeHasJoc(byte[] data, int pos, int limit) {
    // Fast path: use Media3's own E-AC-3 syncframe parser first when we have enough bytes.
    if (limit - pos >= 16) {
      try {
        ParsableBitArray bits = new ParsableBitArray(data, limit);
        bits.setPosition(pos * 8);
        Ac3Util.SyncFrameInfo info = Ac3Util.parseAc3SyncframeInfo(bits);
        if (MimeTypes.AUDIO_E_AC3_JOC.equals(info.mimeType)) {
          return true;
        }
      } catch (RuntimeException ignored) {
        // Fall through to the bounds-checked parser below on truncated/unusual frames.
      }
    }
    return parseEac3AddbsiHasJoc(data, pos, limit);
  }

  /**
   * Bounds-checked ETSI TS 102 366 Table E.1.2.2 BSI walk matching FFmpeg's {@code ac3_parser.c}:
   * catches JOC even when {@code addbsil > 1} or reserved bits in {@code addbsi[0]} are non-zero.
   */
  private static boolean parseEac3AddbsiHasJoc(byte[] data, int pos, int limit) {
    ParsableBitArray bits = new ParsableBitArray(data, limit);
    bits.setPosition(pos * 8);
    // syncword (16) + strmtyp (2) + substreamid (3) + frmsiz (11) + fscod (2) + fscod2/numblkscod (2)
    // + acmod (3) + lfeon (1) + bsid (5) + dialnorm (5) = 50 bits minimum
    if (bits.bitsLeft() < 51) {
      return false;
    }
    bits.skipBits(16); // syncword
    int strmtyp = bits.readBits(2);
    bits.skipBits(3 + 11); // substreamid + frmsiz
    int fscod = bits.readBits(2);
    int numblkscod;
    int numBlocks;
    if (fscod == 3) {
      bits.skipBits(2); // fscod2
      numblkscod = 3;
      numBlocks = 6;
    } else {
      numblkscod = bits.readBits(2);
      numBlocks = BLOCKS_PER_SYNCFRAME_BY_NUMBLKSCOD[numblkscod];
    }
    int acmod = bits.readBits(3);
    boolean lfeon = bits.readBit();
    bits.skipBits(5 + 5); // bsid + dialnorm
    if (!skipOptional(bits, 8)) return false; // compre + compr
    if (acmod == 0) {
      if (!skipBitsChecked(bits, 5)) return false; // dialnorm2
      if (!skipOptional(bits, 8)) return false; // compr2e + compr2
    }
    if (strmtyp == 1) {
      if (!skipOptional(bits, 16)) return false; // chanmape + chanmap
    }
    if (bits.bitsLeft() < 1) return false;
    if (bits.readBit()) { // mixmdate
      if (acmod > 2) {
        if (!skipBitsChecked(bits, 2)) return false; // dmixmod
      }
      if ((acmod & 1) != 0 && acmod > 2) {
        if (!skipBitsChecked(bits, 6)) return false; // ltrtcmixlev + lorocmixlev
      }
      if ((acmod & 4) != 0) {
        if (!skipBitsChecked(bits, 6)) return false; // ltrtsurmixlev + lorosurmixlev
      }
      if (lfeon) {
        if (!skipOptional(bits, 5)) return false; // lfemixlevcode + lfemixlevcod
      }
      if (strmtyp == 0) {
        if (!skipOptional(bits, 6)) return false; // pgmscle + pgmscl
        if (acmod == 0) {
          if (!skipOptional(bits, 6)) return false; // pgmscl2e + pgmscl2
        }
        if (!skipOptional(bits, 6)) return false; // extpgmscle + extpgmscl
        if (bits.bitsLeft() < 2) return false;
        int mixdef = bits.readBits(2);
        if (mixdef == 1) {
          if (!skipBitsChecked(bits, 5)) return false;
        } else if (mixdef == 2) {
          if (!skipBitsChecked(bits, 12)) return false;
        } else if (mixdef == 3) {
          if (bits.bitsLeft() < 5) return false;
          int mixdeflen = bits.readBits(5);
          if (bits.bitsLeft() < (mixdeflen + 2) * 8) return false;
          bits.skipBits((mixdeflen + 2) * 8);
        }
        if (acmod < 2) {
          if (!skipOptional(bits, 14)) return false; // paninfoe + paninfo
          if (acmod == 0) {
            if (!skipOptional(bits, 14)) return false; // paninfo2e + paninfo2
          }
        }
        if (bits.bitsLeft() < 1) return false;
        if (bits.readBit()) { // frmmixcfginfoe
          if (numblkscod == 0) {
            if (!skipBitsChecked(bits, 5)) return false;
          } else {
            for (int i = 0; i < numBlocks; i++) {
              if (!skipOptional(bits, 5)) return false;
            }
          }
        }
      }
    }
    if (bits.bitsLeft() < 1) return false;
    if (bits.readBit()) { // infomdate
      if (!skipBitsChecked(bits, 5)) return false; // bsmod + copyrightb + origbs
      if (acmod == 2) {
        if (!skipBitsChecked(bits, 4)) return false; // dsurmod + dheadphonmod
      }
      if (acmod >= 6) {
        if (!skipBitsChecked(bits, 2)) return false; // dsurexmod
      }
      if (!skipOptional(bits, 8)) return false; // audprodie + ...
      if (acmod == 0) {
        if (!skipOptional(bits, 8)) return false; // audprodi2e + ...
      }
      if (fscod < 3) {
        if (!skipBitsChecked(bits, 1)) return false; // sourcefscod
      }
    }
    if (strmtyp == 0 && numblkscod != 3) {
      if (!skipBitsChecked(bits, 1)) return false; // convsync
    }
    if (strmtyp == 2) {
      if (numblkscod == 3) {
        if (!skipBitsChecked(bits, 6)) return false; // blkid + frmsizecod
      } else {
        if (!skipOptional(bits, 6)) return false; // blkid + frmsizecod
      }
    }
    if (bits.bitsLeft() < 1) return false;
    if (!bits.readBit()) { // addbsie
      return false;
    }
    if (bits.bitsLeft() < 6) return false;
    int addbsil = bits.readBits(6);
    if (addbsil < 1 || bits.bitsLeft() < 16) {
      return false;
    }
    int byte0 = bits.readBits(8);
    int complexityIndexTypeA = bits.readBits(8);
    boolean flagExtensionTypeA = (byte0 & 0x01) != 0;
    if (!flagExtensionTypeA) {
      return false;
    }
    return (addbsil == 1 && byte0 == 0x01)
        || (complexityIndexTypeA >= 1 && complexityIndexTypeA <= 16);
  }

  private static boolean skipBitsChecked(ParsableBitArray bits, int count) {
    if (bits.bitsLeft() < count) {
      return false;
    }
    bits.skipBits(count);
    return true;
  }

  private static boolean skipOptional(ParsableBitArray bits, int countIfPresent) {
    if (bits.bitsLeft() < 1) {
      return false;
    }
    if (bits.readBit()) {
      return skipBitsChecked(bits, countIfPresent);
    }
    return true;
  }

  private DolbyAudioUtil() {}
}
