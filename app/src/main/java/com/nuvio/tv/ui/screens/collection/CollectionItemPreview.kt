package com.nuvio.tv.ui.screens.collection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.ImdbRatingSourceLabel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.formatHeroRuntime
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import java.util.Locale

/** Keep the information tied to the current tab and the poster's existing stable focus key. */
internal fun collectionPreviewItem(items: List<MetaPreview>, focusedKey: String?): MetaPreview? {
    val index = focusedKey?.substringAfterLast('_')?.toIntOrNull() ?: -1
    return items.getOrNull(index)?.takeIf { "${it.id}_$index" == focusedKey } ?: items.firstOrNull()
}

/** These details, with the ones that are missing taken from the title's full [meta]. */
internal fun MetaPreview.withMissingFrom(meta: Meta): MetaPreview = copy(
    logo = logo?.takeIf { it.isNotBlank() } ?: meta.logo,
    description = description?.takeIf { it.isNotBlank() } ?: meta.description,
    genres = genres.ifEmpty { meta.genres },
    imdbRating = imdbRating ?: meta.imdbRating,
    releaseInfo = releaseInfo?.takeIf { it.isNotBlank() } ?: meta.releaseInfo,
    runtime = runtime?.takeIf { it.isNotBlank() } ?: meta.runtime
)

/** Non-interactive title information alongside a poster grid (a collection's Tabs, Library). */
@Composable
internal fun CollectionItemPreview(
    item: MetaPreview?,
    showRating: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        if (item == null) return@Column
        var logoFailed by remember(item.logo) { mutableStateOf(false) }
        Box(
            modifier = Modifier.fillMaxWidth().height(NuvioTheme.spacing.huge),
            contentAlignment = Alignment.CenterStart
        ) {
            if (!item.logo.isNullOrBlank()) {
                AsyncImage(
                    model = item.logo,
                    contentDescription = item.name,
                    onError = { logoFailed = true },
                    modifier = Modifier.fillMaxWidth().height(NuvioTheme.spacing.huge),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart
                )
            }
            if (item.logo.isNullOrBlank() || logoFailed) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleLarge.copy(textDirection = item.name.contentTextDirection()),
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val release = remember(item.releaseInfo, item.released) {
            Regex("[0-9]{4}").find(item.releaseInfo.orEmpty())?.value
                ?: Regex("[0-9]{4}").find(item.released.orEmpty())?.value
                ?: item.releaseInfo?.takeIf { it.isNotBlank() }
        }
        val duration = formatHeroRuntime(item.runtime)
        val context = LocalContext.current
        val details = listOfNotNull(release, duration).joinToString(" · ")
        val genres = (listOf(localizedContentType(item.apiType)) +
            item.genres.map { localizedGenreLabel(context, it) }).filter { it.isNotBlank() }
            .joinToString(" · ")
        if (details.isNotBlank()) {
            Text(details, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (genres.isNotBlank()) {
            Text(genres, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        val rating = item.imdbRating?.takeIf { it > 0f }
        if (showRating && rating != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                ImdbRatingSourceLabel(
                    logoModifier = Modifier.size(NuvioTheme.spacing.xl, NuvioTheme.spacing.lg),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    textColor = NuvioTheme.colors.TextSecondary
                )
                Text(String.format(Locale.getDefault(), "%.1f", rating),
                    style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary)
            }
        }
        if (!item.description.isNullOrBlank()) {
            Text(
                text = item.description,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = item.description.contentTextDirection()),
                color = NuvioTheme.colors.TextSecondary,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
