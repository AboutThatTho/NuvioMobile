package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NUVIO_TAB_ROUND
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.spokenHeading

/**
 * The whole of a description on an upright phone, over the full screen: [picture] at the top, fading into the page behind
 * the [title], then the text across the page, its first paragraph brighter as a lead. Back stays at the top as it scrolls.
 */
@Composable
internal fun MobileSynopsisPage(title: String, description: String, picture: String?, onDismiss: () -> Unit) {
    val paragraphs = remember(description) { description.split(BLANK_LINES).map(String::trim).filter(String::isNotEmpty) }
    val page = NuvioTheme.colors.Background
    MobileTouchDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AmbientDialogEffect(onDismiss)
        val clock = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        Box(Modifier.fillMaxSize().background(page)) {
            val scroll = rememberScrollState()
            val tall = mobileDetailPictureHeight()
            if (picture != null) Box(Modifier.fillMaxWidth().height(tall).graphicsLayer { translationY = -scroll.value.toFloat() }) {
                AsyncImage(picture, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to page.copy(alpha = 0.45f), 0.2f to page.copy(alpha = 0f), 0.45f to page.copy(alpha = 0.1f), 0.75f to page.copy(alpha = 0.75f), 1f to page
                        )
                    )
                )
            }
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = NuvioTheme.spacing.xl)) {
                if (picture != null) Spacer(Modifier.height(tall - TITLE_ROOM))
                else {
                    Spacer(Modifier.windowInsetsTopHeight(clock))
                    Spacer(Modifier.height(NUVIO_TAB_ROUND + NuvioTheme.spacing.xl))
                }
                Text(
                    title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.lg).spokenHeading()
                )
                paragraphs.forEachIndexed { index, paragraph ->
                    val lead = index == 0 && paragraphs.size > 1
                    Text(
                        paragraph,
                        style = (if (lead) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge).copy(textDirection = paragraph.contentTextDirection()),
                        color = if (lead) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                        modifier = Modifier.fillMaxWidth().padding(bottom = NuvioTheme.spacing.lg)
                    )
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
            // The text goes away under the clock and Back once it is scrolled there.
            Box(
                Modifier.fillMaxWidth()
                    .graphicsLayer { alpha = ((scroll.value - (if (picture != null) (tall - TITLE_ROOM * 2).toPx() else 0f)) / TITLE_ROOM.toPx()).coerceIn(0f, 1f) }
                    .background(Brush.verticalGradient(0f to page, 0.7f to page, 1f to page.copy(alpha = 0f)))
                    .windowInsetsPadding(clock).height(NUVIO_TAB_ROUND + NuvioTheme.spacing.lg * 2)
            )
            Box(Modifier.windowInsetsPadding(clock).padding(NuvioTheme.spacing.lg)) {
                NuvioRoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onDismiss)
            }
        }
    }
}

private val BLANK_LINES = Regex("\\n\\s*\\n")
/** The room the title takes at the picture's foot. */
private val TITLE_ROOM = 96.dp
