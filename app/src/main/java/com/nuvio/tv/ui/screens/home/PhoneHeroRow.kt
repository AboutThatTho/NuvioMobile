package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/** How long the phone's hero waits for a catalog before it shows Continue Watching instead. */
private const val PHONE_CATALOGS_LATE_MS = 6_000L

/** True once Home has been open long enough for its catalogs to have loaded. */
@Composable
internal fun rememberPhoneCatalogsLate(): State<Boolean> = produceState(false) {
    delay(PHONE_CATALOGS_LATE_MS)
    value = true
}

/**
 * The row the phone's hero shows: the first catalog. Without internet the catalogs never load and their rows hold
 * empty placeholders, so once they are [late] it is Continue Watching, which is saved on the phone.
 */
internal fun pickPhoneHeroRow(rows: List<HeroCarouselRow>, late: Boolean): HeroCarouselRow? {
    fun first(test: (ModernCarouselItem) -> Boolean) =
        rows.firstOrNull { row -> row.items.list.firstOrNull()?.let(test) == true }
    val loading = first { item -> item.payload is ModernPayload.Catalog }
    if (!late || loading?.items?.list?.firstOrNull()?.title?.isNotBlank() == true) return loading
    return first { item -> item.payload is ModernPayload.Catalog && item.title.isNotBlank() }
        ?: first { item -> item.payload is ModernPayload.ContinueWatching }
        ?: loading
}
