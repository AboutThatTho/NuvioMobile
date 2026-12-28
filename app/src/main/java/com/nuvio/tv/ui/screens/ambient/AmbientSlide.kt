package com.nuvio.tv.ui.screens.ambient

import com.nuvio.tv.domain.model.MetaPreview

data class AmbientSlide(
    val id: String,
    val title: String,
    val backdropUrl: String,
    val logoUrl: String?,
    val genres: List<String>,
    /** What the Home hero landing opens on Play (the standby screen ignores these). */
    val itemId: String = "",
    val apiType: String = "",
    val rating: String? = null,
    val year: String? = null,
    /** The catalog it came from ("Trending this week"): the hero's small line over the title. */
    val catalogName: String? = null,
    /** The title itself, for the hero's Add to Library and Rate buttons. */
    val item: MetaPreview? = null,
    /** One of the viewer's own pictures: shown without a title. */
    val isPhoto: Boolean = false,
    /** A second upright photo, shown to the right of the first so the two fill the screen. */
    val secondPhotoUrl: String? = null
) {
    val metadataLine: String
        get() = listOfNotNull(
            year?.takeIf { it.isNotBlank() },
            genres.joinToString("  •  ").takeIf { it.isNotBlank() }
        ).joinToString("  |  ")
}
