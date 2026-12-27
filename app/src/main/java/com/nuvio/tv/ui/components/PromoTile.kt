package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.ui.theme.NuvioTheme

/** A see-through tile of the promo art, for the setup's pages and pop-ups; highlighted it is lit and edged in the slogan's colours. */
@Composable
internal fun PromoTile(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val ink = NuvioTheme.colors.TextPrimary
    Surface( // theme-check: ok: the promo art's own tile, for the setup and Setup Sync
        onClick = onClick,
        // TV surfaces take no touch: a finger on the phone goes through mobileTap.
        modifier = modifier.mobileTap(onClick),
        shape = ClickableSurfaceDefaults.shape(TILE_SHAPE),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = TILE_FILL, focusedContainerColor = TILE_FOCUSED, pressedContainerColor = TILE_FOCUSED,
            contentColor = ink, focusedContentColor = ink, pressedContentColor = ink
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, TILE_EDGE), shape = TILE_SHAPE),
            focusedBorder = Border(BorderStroke(3.dp, Brush.linearGradient(PROMO_TEXT)), shape = TILE_SHAPE)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
    ) { content() }
}

/** One answer as a wide [PromoTile]: a plain [icon], the answer in bold and, under it, [note]: what it does. */
@Composable
internal fun PromoChoice(label: String, modifier: Modifier = Modifier, note: String? = null, icon: ImageVector? = null, onClick: () -> Unit) =
    PromoTile(onClick, modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = PROMO_TEXT.first(), modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
        }
    }

/** The promo art's panel, for the windows of the setup and Setup Sync. */
internal val PROMO_PANEL = Brush.linearGradient(listOf(Color(0xFF432082), Color(0xFF1D1038), Color(0xFF122C3C))) // theme-check: ok: the promo art's colours
internal val PROMO_EDGE = Color(0x40B39DFF) // theme-check: ok: the promo art's colours
internal val PROMO_TEXT = listOf(Color(0xFFB39DFF), Color(0xFF7FB0FF), Color(0xFF5CD0EE)) // theme-check: ok: the promo art's slogan
private val TILE_SHAPE = RoundedCornerShape(20.dp) // theme-check: ok: the promo art's tiles
private val TILE_FILL = Color(0x14FFFFFF) // theme-check: ok: the promo art's cards
private val TILE_EDGE = Color(0x1FFFFFFF) // theme-check: ok: the promo art's cards
private val TILE_FOCUSED = Color(0x33B39DFF) // theme-check: ok: the promo art's cards
