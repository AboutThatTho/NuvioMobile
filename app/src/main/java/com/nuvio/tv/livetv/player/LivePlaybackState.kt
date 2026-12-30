package com.nuvio.tv.livetv.player

/** What the Live TV player is doing now. */
data class LivePlaybackState(
    val channelKey: String? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val error: String? = null,
    val reconnectAttempt: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** The stream's pixel-shape flag (1 = square pixels). */
    val pixelRatio: Float = 1f,
    /** Non-null while an archive (catch-up) program is playing instead of the live stream. */
    val catchupTitle: String? = null,
    /**
     * You paused it (play/pause), as opposed to it just not playing yet: between channels and
     * while reconnecting it isn't playing either, and that must not count as paused.
     */
    val userPaused: Boolean = false,
    /** First-frame evidence for observers; reset with the rest of the state on channel changes. */
    val hasRenderedVideoFrame: Boolean = false
) {
    /** [key] is playing as it airs: not one of its past shows. */
    fun playsLive(key: String): Boolean = channelKey == key && catchupTitle == null
}

/** One sound track or subtitle to pick from. */
data class LiveTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
    /** Closed captions inside the video: which kind ([LiveCaptions.CC1]…), or null for subtitles. */
    val kind: String? = null,
    /** The track's language code ("en", "es"…), if it says. */
    val language: String? = null,
    /** Audio channels (2 stereo, 6 for 5.1), 0 if unknown. */
    val channels: Int = 0
)
