package com.nuvio.tv.domain.model

data class AmbientModeSettings(
    val enabled: Boolean = true,
    val timeoutMinutes: Int = DEFAULT_TIMEOUT_MINUTES,
    val catalogKeys: List<String> = emptyList(),
    /** Keep the screensaver allowed while music plays in the background. Off by default. */
    val showDuringMusic: Boolean = false,
    val artworkFrom: Set<AmbientArtworkSource> = AmbientArtworkSource.DEFAULT,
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

/** Where Ambient Mode's movie and TV artwork comes from. The names are saved: don't rename them. */
enum class AmbientArtworkSource {
    CATALOGS, CONTINUE_WATCHING, WATCHLIST, TRENDING_MOVIES, TRENDING_SHOWS;

    companion object {
        val DEFAULT = setOf(CATALOGS)

        /** The saved names, or the catalogs when nothing (known) is chosen: the slideshow always has a source. */
        fun decode(saved: String?): Set<AmbientArtworkSource> =
            saved.orEmpty().split(',').mapNotNull { name -> entries.firstOrNull { it.name == name } }.toSet().ifEmpty { DEFAULT }

        fun encode(sources: Iterable<AmbientArtworkSource>): String = sources.joinToString(",") { it.name }
    }
}
