package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.discover.sync.discoverRatingFromTracker
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.domain.model.DiscoverFeature
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel

/** A title's rating as Nuvio keeps it: the thumb Discover learns from and, when it was given with the stars, the score. */
internal class DetailRate(
    val rating: DiscoverRating?,
    val score: Int?,
    private val save: (DiscoverRating?, score: Int?, TrackingProviderId?) -> Unit
) {
    /** Keeps [score] out of 10 and the thumb it stands for; null takes both away. [provider]: the tracker that already took it. */
    fun scored(score: Int?, provider: TrackingProviderId?) {
        val thumb = score?.let { discoverRatingFromTracker(it.toDouble()) }
        if (thumb != null || rating != null) save(thumb, score, provider)
    }
}

/** [DetailRate] for [title], also kept under [aliasId]; null when rating is off. */
@Composable
internal fun rememberDetailRate(title: DiscoverTitle, aliasId: String?, viewModel: DiscoverRatingViewModel = hiltViewModel()): DetailRate? {
    if (!DiscoverFeature.available) return null
    val profile = viewModel.profile.collectAsStateWithLifecycle().value
    if (!profile.settings.ratingsEnabled) return null
    val aliases = setOfNotNull(aliasId?.takeIf(String::isNotBlank)) - title.id
    val entry = profile.ratings[title.id] ?: aliases.firstNotNullOfOrNull(profile.ratings::get)
    return DetailRate(entry?.rating, entry?.score) { rating, score, scoredOn ->
        viewModel.setRatingMerging(title, aliases, rating, scoredOn, score)
    }
}

/** The tracker's score, or the one Nuvio keeps when no tracker does; null when the title can't be rated. */
internal fun TrackingRatingState.orKept(kept: DetailRate?): TrackingRatingState? = when {
    isAvailable -> this
    kept != null -> TrackingRatingState(provider = null, rating = kept.score?.toDouble())
    else -> null
}
