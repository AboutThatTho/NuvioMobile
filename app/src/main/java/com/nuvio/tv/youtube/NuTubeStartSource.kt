package com.nuvio.tv.youtube

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * A nuTube video from plain streams that goes on partway starts at the first picture of the segment there, a few seconds earlier.
 * The exact place only shows once all before it in the segment is decoded: up to 3.5 s for 4K at 60 frames on a TV box.
 * SABR streams do the same in their own source (SabrStart).
 */
@OptIn(UnstableApi::class)
internal class NuTubeStartSource(source: MediaSource) : WrappingMediaSource(source) {
    private var live = false

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        NuTubeStartPeriod(mediaSource.createPeriod(id, allocator, startPositionUs), mayMove = !live)

    override fun releasePeriod(mediaPeriod: MediaPeriod) = mediaSource.releasePeriod((mediaPeriod as NuTubeStartPeriod).child)

    override fun onChildSourceInfoRefreshed(timeline: Timeline) {
        live = !timeline.isEmpty && timeline.getWindow(0, Timeline.Window()).isLive
        refreshSourceInfo(timeline)
    }

    companion object {
        private val OWN_MANIFEST = Regex("""^http://127\.0\.0\.1:\d+/yt/[^/?]+\.mpd""")

        /** [source], starting at a picture when [url] is a nuTube video's. */
        fun of(url: String, source: MediaSource): MediaSource = if (OWN_MANIFEST.containsMatchIn(url)) NuTubeStartSource(source) else source
    }
}

@OptIn(UnstableApi::class)
internal class NuTubeStartPeriod(val child: MediaPeriod, private val mayMove: Boolean) : MediaPeriod by child, MediaPeriod.Callback {
    private var callback: MediaPeriod.Callback? = null
    private var selected = false
    /** The place to go on from while the start is still open. */
    private var askedUs = C.TIME_UNSET

    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        this.callback = callback
        child.prepare(this, positionUs)
    }

    override fun onPrepared(mediaPeriod: MediaPeriod) { callback?.onPrepared(this) }

    override fun onContinueLoadingRequested(source: MediaPeriod) { callback?.onContinueLoadingRequested(this) }

    override fun selectTracks(
        selections: Array<ExoTrackSelection?>, mayRetainStreamFlags: BooleanArray, streams: Array<SampleStream?>,
        streamResetFlags: BooleanArray, positionUs: Long
    ): Long {
        val picture = selections.any { it != null && MimeTypes.isVideo(it.selectedFormat.sampleMimeType) }
        // Picked again from the same place before the first picture, it stays open: captions are picked right after a video opens.
        val open = !selected || positionUs == askedUs
        askedUs = if (mayMove && open && picture && positionUs > 0) positionUs else C.TIME_UNSET
        selected = true
        return child.selectTracks(selections, mayRetainStreamFlags, streams, streamResetFlags, positionUs)
    }

    /** While the start is open the player may still go back to the first picture. */
    override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) {
        if (askedUs == C.TIME_UNSET) child.discardBuffer(positionUs, toKeyframe)
    }

    override fun readDiscontinuity(): Long {
        val own = child.readDiscontinuity()
        if (askedUs == C.TIME_UNSET || own != C.TIME_UNSET) return own
        // The place itself until the video's index is there.
        val pictureUs = child.getAdjustedSeekPositionUs(askedUs, SeekParameters.PREVIOUS_SYNC)
        val here = pictureUs >= askedUs
        if (here && child.bufferedPositionUs <= askedUs) return C.TIME_UNSET
        val near = askedUs - pictureUs < NEAR_ENOUGH_US
        askedUs = C.TIME_UNSET
        return if (here || near) C.TIME_UNSET else child.seekToUs(pictureUs)
    }

    override fun seekToUs(positionUs: Long): Long {
        askedUs = C.TIME_UNSET
        return child.seekToUs(positionUs)
    }

    private companion object {
        /** Decoding this little is quicker than starting over. */
        const val NEAR_ENOUGH_US = 300_000L
    }
}
