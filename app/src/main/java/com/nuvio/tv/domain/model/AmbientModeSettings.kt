package com.nuvio.tv.domain.model

data class AmbientModeSettings(
    val enabled: Boolean = true,
    val timeoutMinutes: Int = DEFAULT_TIMEOUT_MINUTES,
    val catalogKeys: List<String> = emptyList(),
    /** Keep the screensaver allowed while music plays in the background. Off by default. */
    val showDuringMusic: Boolean = false,
    val artwork: AmbientArtworkSources = AmbientArtworkSources(),
    val slideHoldSeconds: Int = DEFAULT_SLIDE_HOLD_SECONDS,
    /** Opt in to normal system screen timeout and standby instead of holding the display awake. */
    val allowTvSleep: Boolean = false,
    /** Show the device's own pictures instead of catalog artwork. */
    val usePhotos: Boolean = false,
    /** The picture folder to show, or null for every picture on the device. */
    val photoAlbumId: String? = null
) {
    companion object {
        const val DEFAULT_TIMEOUT_MINUTES = 5
        const val MAX_CATALOGS = 3
        const val DEFAULT_SLIDE_HOLD_SECONDS = 10
        val SLIDE_HOLD_OPTIONS_SECONDS = listOf(10, 30, 60, 90, 180)
        val TIMEOUT_OPTIONS_MINUTES = listOf(1, 2, 5, 10, 15, 30)
    }
}

/** Counts are opt-in; zero disables a source. Existing profiles retain their catalog slideshow. */
data class AmbientArtworkSources(
    val includeCatalogs: Boolean = true,
    val continueWatchingCount: Int = 0,
    val watchlistCount: Int = 0,
    val trendingMovieCount: Int = 0,
    val trendingTvCount: Int = 0,
    val trendingPeriod: AmbientTrendingPeriod = AmbientTrendingPeriod.WEEK
) {
    val hasPersonalSources: Boolean
        get() = continueWatchingCount > 0 || watchlistCount > 0

    companion object {
        val COUNT_OPTIONS = listOf(0, 3, 5, 10)
        fun validCount(count: Int?): Int = count?.takeIf { it in COUNT_OPTIONS } ?: 0
    }
}

enum class AmbientTrendingPeriod(val apiValue: String) {
    DAY("day"), WEEK("week");

    companion object {
        fun fromApi(value: String?): AmbientTrendingPeriod =
            entries.firstOrNull { it.apiValue == value } ?: WEEK
    }
}
