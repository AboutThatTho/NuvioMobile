package com.nuvio.tv.ui.screens.ambient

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
    val catalogName: String? = null
)
