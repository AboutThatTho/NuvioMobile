package com.nuvio.tv.core.tvlink

import android.os.SystemClock
import com.nuvio.tv.youtube.YouTubeProgress

/** A video that comes over from the other screen, phone or TV: the player here goes on where it was, not where this device last left it. */
internal object MovedVideo {
    private var coming: PlayOnTvRequest? = null
    private var at = 0L

    fun comes(what: PlayOnTvRequest) { coming = what; at = SystemClock.elapsedRealtime() }

    /** It plays, so opening it again later goes by what was last watched. */
    fun arrived() { coming = null }

    /** Whether [what], about to open, is the video on its way here. */
    fun isComing(what: PlayOnTvRequest?): Boolean = fresh()?.let { it.kind == what?.kind && it.id == what.id && it.season == what.season && it.episode == what.episode } == true

    /** Where the video about to start goes on; null for one that isn't on its way here. */
    fun startOf(contentId: String?, season: Int?, episode: Int?): Long? = fresh()?.takeIf {
        when (it.kind) {
            PlayOnTvRequest.Kind.NUTUBE -> contentId == YouTubeProgress.ID_PREFIX + it.id
            else -> contentId == it.id && season == it.season && episode == it.episode
        }
    }?.movedAtMs

    private fun fresh() = coming?.takeIf { SystemClock.elapsedRealtime() - at < FRESH_MS }
    /** Finding a source can take a while, or the person picks one. */
    private const val FRESH_MS = 5 * 60_000L
}
