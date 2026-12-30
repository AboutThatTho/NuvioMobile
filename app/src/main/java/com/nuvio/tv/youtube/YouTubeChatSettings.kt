package com.nuvio.tv.youtube

import com.nuvio.tv.ui.components.NuvioMenuRow
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.R

/** How the in-player live chat looks. Kept in [YouTubeSettings], applied as the viewer changes it. */
data class ChatAppearance(
    val position: String = "center_end",
    val size: String = "medium",
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val nameColor: Int = 0xFF9BB8FF.toInt(),
    val backgroundOpacity: Int = 60
)

private val POSITIONS = listOf(
    "top_start", "top_center", "top_end",
    "center_start", "center", "center_end",
    "bottom_start", "bottom_center", "bottom_end"
)
private val SIZES = listOf("small", "medium", "large")
private val COLORS = listOf(
    0xFFFFFFFF.toInt(),
    0xFFD0D0D0.toInt(),
    0xFFFFE066.toInt(),
    0xFF7FE3FF.toInt(),
    0xFF8CFF9E.toInt(),
    0xFFFF9B9B.toInt()
)
private val OPACITIES = listOf(0, 25, 50, 75, 90)

fun loadChatAppearance(context: Context) = ChatAppearance(
    position = YouTubeSettings.chatPosition(context),
    size = YouTubeSettings.chatSize(context),
    textColor = YouTubeSettings.chatTextColor(context),
    nameColor = YouTubeSettings.chatNameColor(context),
    backgroundOpacity = YouTubeSettings.chatBackgroundOpacity(context)
)

fun saveChatAppearance(appearance: ChatAppearance, context: Context) {
    YouTubeSettings.setChatPosition(context, appearance.position)
    YouTubeSettings.setChatSize(context, appearance.size)
    YouTubeSettings.setChatTextColor(context, appearance.textColor)
    YouTubeSettings.setChatNameColor(context, appearance.nameColor)
    YouTubeSettings.setChatBackgroundOpacity(context, appearance.backgroundOpacity)
}

@Composable
fun chatPositionLabel(value: String): String = when (value) {
    "top_start" -> stringResource(R.string.nutube_pos_top_left)
    "top_center" -> stringResource(R.string.nutube_pos_top_center)
    "top_end" -> stringResource(R.string.nutube_pos_top_right)
    "center_start" -> stringResource(R.string.nutube_pos_middle_left)
    "center" -> stringResource(R.string.nutube_pos_center)
    "center_end" -> stringResource(R.string.nutube_pos_middle_right)
    "bottom_start" -> stringResource(R.string.nutube_pos_bottom_left)
    "bottom_center" -> stringResource(R.string.nutube_pos_bottom_center)
    else -> stringResource(R.string.nutube_pos_bottom_right)
}

@Composable
fun chatSizeLabel(value: String): String = when (value) {
    "small" -> stringResource(R.string.nutube_size_small)
    "large" -> stringResource(R.string.nutube_size_large)
    else -> stringResource(R.string.nutube_size_medium)
}

@Composable
fun chatColorLabel(value: Int): String = when (value) {
    COLORS[0] -> stringResource(R.string.nutube_colour_white)
    COLORS[1] -> stringResource(R.string.nutube_colour_light_grey)
    COLORS[2] -> stringResource(R.string.nutube_colour_yellow)
    COLORS[3] -> stringResource(R.string.nutube_colour_cyan)
    COLORS[4] -> stringResource(R.string.nutube_colour_green)
    else -> stringResource(R.string.nutube_colour_red)
}

private fun nextPosition(value: String) = POSITIONS[(POSITIONS.indexOf(value).coerceAtLeast(0) + 1) % POSITIONS.size]
private fun nextSize(value: String) = SIZES[(SIZES.indexOf(value).coerceAtLeast(0) + 1) % SIZES.size]
private fun nextColor(value: Int) = COLORS[(COLORS.indexOf(value).coerceAtLeast(0) + 1) % COLORS.size]
private fun nextOpacity(value: Int) = OPACITIES[(OPACITIES.indexOf(value).coerceAtLeast(0) + 1) % OPACITIES.size]

/**
 * The chat's menu over the player: write a message, change how the chat looks, hide it. The chat itself stays
 * visible so every change is seen immediately. A row of its look cycles when pressed, which keeps it to one remote action.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun YouTubeChatSettingsPanel(
    appearance: ChatAppearance,
    onChange: (ChatAppearance) -> Unit,
    onWrite: () -> Unit,
    onHide: () -> Unit,
    onClose: () -> Unit
) {
    NuvioDialog(
        onDismiss = onClose,
        title = stringResource(R.string.nutube_live_chat),
        subtitle = stringResource(R.string.nutube_changes_now),
        containerBrush = androidx.compose.ui.graphics.SolidColor(
            NuTubeColors.Shade.copy(alpha = 0.70f)
        ),
        containerBorderColor = NuTubeColors.OnImage.copy(alpha = 0.16f)
    ) {
        Column(
            // Room for the highlighted row, which grows a little: the scroll clips at its edges.
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.skin.parts.menuGap)
        ) {
            NuvioMenuRow(stringResource(R.string.nutube_chat_write), onWrite)
            CycleRow(stringResource(R.string.nutube_position), chatPositionLabel(appearance.position)) {
                onChange(appearance.copy(position = nextPosition(appearance.position)))
            }
            CycleRow(stringResource(R.string.nutube_size), chatSizeLabel(appearance.size)) {
                onChange(appearance.copy(size = nextSize(appearance.size)))
            }
            CycleRow(stringResource(R.string.nutube_text_colour), chatColorLabel(appearance.textColor)) {
                onChange(appearance.copy(textColor = nextColor(appearance.textColor)))
            }
            CycleRow(stringResource(R.string.nutube_name_colour), chatColorLabel(appearance.nameColor)) {
                onChange(appearance.copy(nameColor = nextColor(appearance.nameColor)))
            }
            CycleRow(stringResource(R.string.nutube_background), "${appearance.backgroundOpacity}%") {
                onChange(appearance.copy(backgroundOpacity = nextOpacity(appearance.backgroundOpacity)))
            }
            NuvioMenuRow(stringResource(R.string.nutube_label_chat_hide), onHide)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CycleRow(label: String, value: String, onCycle: () -> Unit) {
    NuvioMenuRow(label, onCycle, value = value)
}
