package com.nuvio.tv.core.player

import android.view.Display

/**
 * Auto frame rate matching utility.
 * Switches the display refresh rate to match the video frame rate for judder-free playback.
 */
object FrameRateUtils {

    internal const val TAG = "FrameRateUtils"
    internal const val SWITCH_TIMEOUT_MS = 4000L
    internal const val REFRESH_MATCH_MIN_TOLERANCE_HZ = 0.08f
    internal const val NTSC_FILM_FPS = 24000f / 1001f
    internal const val CINEMA_24_FPS = 24f
    internal const val MIN_VALID_VIDEO_FPS = 10f
    internal const val MAX_VALID_VIDEO_FPS = 120f
    internal const val TIMESTAMP_REORDER_MARGIN = 16
    internal val NEXTLIB_HTTP_SCHEMES = setOf("http", "https")
    internal val LIVE_STREAM_EXTENSIONS = listOf(".mpd", ".ism/manifest")
    internal const val MKV_EXTENSION = ".mkv"
    internal const val SWITCH_POLL_INTERVAL_MS = 60L
    internal const val SWITCH_REQUIRED_STABLE_POLLS = 2
    internal const val RESOLUTION_MATCH_MIN_SHORT_SIDE = 720
    internal val CLEAN_REFRESH_MULTIPLES = listOf(3f, 4f, 5f, 6f)
    internal const val REFRESH_ERROR_SLACK = 0.0001f

    data class DisplayModeSwitchResult(
        val appliedMode: Display.Mode
    )

    internal var originalModeId: Int? = null

    private const val FRAME_RATE_CACHE_SIZE = 64
    internal val frameRateCache = object : LinkedHashMap<String, FrameRateDetection>(FRAME_RATE_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FrameRateDetection>?): Boolean {
            return size > FRAME_RATE_CACHE_SIZE
        }
    }

    data class FrameRateDetection(
        val raw: Float,
        val snapped: Float,
        val videoWidth: Int? = null,
        val videoHeight: Int? = null
    )

    internal data class DisplayModeSpec(
        val modeId: Int,
        val width: Int,
        val height: Int,
        val refreshRate: Float
    )

    internal fun Display.Mode.toSpec() = DisplayModeSpec(modeId, physicalWidth, physicalHeight, refreshRate)

    internal val probeHttpClient by lazy {
        com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking.playbackHttpClient.newBuilder()
            .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(14, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Tiny Range used only to pay cold debrid/CDN TTFB before the real head/tail probe. */
    internal const val AFR_CDN_WARMUP_MAX_BYTES = 262_144L // 256 KiB

    // Coroutine cancellation cannot interrupt blocking OkHttp calls; the probe chain polls this
    // between stages and inside download loops so a cancelled preflight stops downloading.
    internal val NEVER_CANCELLED: () -> Boolean = { false }

    internal data class HttpRangeFetchResult(
        val success: Boolean,
        val totalContentLength: Long? = null,
        /** True only when the server honored Range with HTTP 206. */
        val rangeSatisfied: Boolean = false
    )

    // Box types a valid MP4/MOV/fMP4 stream can start with: ftyp/styp (ISO BMFF / DASH),
    // moov/moof/sidx (header or segment first), free/skip/wide/pnot (QuickTime padding),
    // mdat (raw QuickTime with moov at the end), uuid (camera vendor boxes).
    internal val MP4_LEADING_BOX_TYPES = setOf(
        "ftyp", "styp", "moov", "moof", "sidx", "free", "skip", "wide", "mdat", "pnot", "uuid"
    )

    /**
     * Result of walking top-level MP4 boxes looking for the end of 'mdat'.
     * [NeedHeaderAt] means the next box header lies past the bytes currently present in the
     * local probe file (common when a large 'free'/'uuid' precedes 'mdat' and exceeds the
     * 4 MB head window) — caller should Range-peek ~64 bytes at [offset] and resume.
     */
    internal sealed class Mp4MdatWalkResult {
        data class Found(val mdatEnd: Long) : Mp4MdatWalkResult()
        data class NeedHeaderAt(val offset: Long) : Mp4MdatWalkResult()
        data object Failed : Mp4MdatWalkResult()
    }
}
