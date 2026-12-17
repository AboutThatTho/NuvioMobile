package com.nuvio.app.features.thor.redesign

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay

/**
 * The Nuvio Thor TV look for its own sections (Sports, Anime, Music, Daily Dose): one visual system, with each
 * screen composing its own layout. Sized for a 960 × 540 dp canvas viewed from the couch.
 */
object Thor {
    val Ink = Color(0xFF090B10)
    val Paper = Color(0xFFFFF2D7)
    val Card = Color(0xFF1C212A)
    val CardHi = Color(0xFF262C37)
    val Muted = Color(0xFFD1D6DC)
    val Dim = Color(0xFF8C939E)
    val Line = Color.White.copy(alpha = 0.14f)
    val Live = Color(0xFFFF3B3B)

    /** One accent per section. */
    val SportsAccent = Color(0xFFFF6A3D)
    val AnimeAccent = Color(0xFFFF7329)
    val MusicAccent = Color(0xFFFFB05E)
    val DoseAccent = Color(0xFFEBCB7A)

    val Cut = RoundedCornerShape(10.dp)
    val Soft = RoundedCornerShape(16.dp)

    /** Outer clearance for the page (about 4% of the width), right of the sidebar's collapsed rail. */
    val PageX = 36.dp
    val PageTop = 22.dp

    val Tabular = TextStyle(fontFeatureSettings = "tnum")

    fun parse(hex: String?): Color? =
        hex?.takeIf { it.isNotBlank() }?.let { runCatching { Color(android.graphics.Color.parseColor(if (it.startsWith("#")) it else "#$it")) }.getOrNull() }

    /** A colour that's always the same for the same name, for things with no art. */
    fun colorFor(name: String): Color {
        val palette = listOf(0xFF6D5BD0, 0xFF2E86DE, 0xFF0FB9B1, 0xFF20BF6B, 0xFFE58E26, 0xFFFA8231, 0xFFEB3B5A, 0xFFA55EEA, 0xFF3867D6, 0xFF8854D0)
        return Color(palette[Math.floorMod(name.lowercase().hashCode(), palette.size)])
    }
}

/** Plain text in the Thor type scale. */
@Composable
fun ThorText(
    text: String,
    size: TextUnit = 15.sp,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.Medium,
    lines: Int = 1,
    serif: Boolean = false,
    tracking: TextUnit = TextUnit.Unspecified,
    tabular: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (text.isBlank()) return
    Text(
        text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = size * 1.15f,
        letterSpacing = tracking,
        fontFamily = if (serif) FontFamily.Serif else null,
        style = if (tabular) Thor.Tabular else TextStyle.Default,
    )
}

/** A small uppercase kicker above a title (ON AIR, CONTINUE WATCHING, 01 / TONIGHT'S PICK). */
@Composable
fun Kicker(text: String, color: Color, modifier: Modifier = Modifier) =
    ThorText(text.uppercase(), 13.sp, color, FontWeight.Bold, tracking = 1.6.sp, modifier = modifier)

/**
 * Artwork from the app's image loader, with a short crossfade. [fit] keeps logos undistorted; hero photos crop
 * with the subject biased to the right, where the text isn't. Shows nothing (so what's behind stays) if it fails.
 */
@Composable
fun ThorArt(
    url: String?,
    modifier: Modifier,
    fit: Boolean = false,
    bias: Float = 0.55f,
    fitAlign: Alignment = Alignment.Center,
    onState: (Boolean) -> Unit = {},
) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(260).build() }
    AsyncImage(
        model = request,
        contentDescription = null, // decorative: the title is always spoken next to it
        contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
        alignment = if (fit) fitAlign else BiasAlignment(bias, -0.25f),
        onSuccess = { onState(true) },
        onError = { onState(false) },
        modifier = modifier,
    )
}

/** The scrims that fade a hero image into ink on the left and at the bottom. */
@Composable
fun BoxScope.HeroScrim(left: Float = 0.97f, mid: Float = 0.62f, bottom: Float = 0.9f) {
    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Thor.Ink.copy(alpha = left), 0.46f to Thor.Ink.copy(alpha = mid), 0.78f to Color.Transparent)))
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Thor.Ink.copy(alpha = bottom))))
}

/** The section's title line: name, optional subtitle after a rule, extra controls, and the clock. */
@Composable
fun ThorHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, extra: @Composable RowScope.() -> Unit = {}) {
    val now = rememberNow(15_000L)
    Row(modifier.fillMaxWidth().padding(start = Thor.PageX, end = Thor.PageX, top = Thor.PageTop), verticalAlignment = Alignment.CenterVertically) {
        ThorText(title, 34.sp, Color.White, FontWeight.Black, modifier = Modifier.semantics { contentDescription = title })
        if (subtitle != null) {
            Spacer(Modifier.width(16.dp))
            Box(Modifier.width(1.dp).height(26.dp).background(Thor.Line))
            Spacer(Modifier.width(16.dp))
            ThorText(subtitle, 15.sp, Thor.Muted, FontWeight.Medium, tracking = 2.sp)
        }
        Spacer(Modifier.width(18.dp))
        extra()
        Spacer(Modifier.weight(1f))
        ThorText(clockText(now), 19.sp, Color.White, FontWeight.SemiBold, tabular = true)
    }
}

/** A button: warm white with ink text when focused, card otherwise; [quiet] draws no box until focused. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThorButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    quiet: Boolean = false,
    enabled: Boolean = true,
    state: String? = null,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            focused -> Thor.Paper
            primary -> Thor.Paper.copy(alpha = 0.92f)
            quiet -> Color.Transparent
            else -> Thor.Card
        },
        tween(140), label = "btnBg",
    )
    val fg = if (focused || primary) Thor.Ink else Color.White
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(140), label = "btnScale")
    Row(
        modifier
            .heightIn(min = 46.dp)
            .scale(scale)
            .clip(Thor.Cut)
            .background(bg.copy(alpha = if (enabled) bg.alpha else bg.alpha * 0.5f))
            .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else if (quiet || primary) Color.Transparent else Color.White.copy(alpha = 0.12f), Thor.Cut)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                state?.let { stateDescription = it }
            }
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        ThorText(label, 17.sp, fg, FontWeight.Bold)
    }
}

/** A tab with an underline when selected; selecting on focus is up to the caller. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThorTab(label: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .clip(Thor.Cut)
            .background(if (focused) Thor.Paper else Color.Transparent)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                }
            }
            .semantics { role = Role.Tab; this.selected = selected; contentDescription = label }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ThorText(label, 18.sp, when { focused -> Thor.Ink; selected -> Color.White; else -> Thor.Muted }, if (selected) FontWeight.Bold else FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.width(if (selected) 34.dp else 0.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (focused) Thor.Ink else accent))
    }
}

/** A message in place of content: why it's missing, and what to do about it. */
data class Notice(val text: String, val action: String? = null, val run: (() -> Unit)? = null, val retry: Boolean = false)

@Composable
fun NoticeCard(notice: Notice, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(Thor.Cut).background(Thor.Card).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThorText(notice.text, 16.sp, Thor.Muted, FontWeight.Medium, lines = 3, modifier = Modifier.weight(1f))
        if (notice.action != null && notice.run != null) {
            Spacer(Modifier.width(14.dp))
            ThorButton(notice.action, icon = if (notice.retry) Icons.Default.Refresh else null, onClick = notice.run)
        }
    }
}

/**
 * Remembers which item had focus (by a stable key) and gives it focus back when the screen returns, after Back
 * from a details page or when an overlay closes.
 */
class FocusMemory internal constructor(initial: String?) {
    var last: String? = initial
    private val requesters = HashMap<String, FocusRequester>()
    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }
    fun track(key: String): Modifier = Modifier.focusRequester(requester(key)).onFocusChanged { if (it.isFocused) last = key }
    fun restore(fallback: String? = null): Boolean {
        for (k in listOfNotNull(last, fallback)) {
            val r = requesters[k] ?: continue
            if (runCatching { r.requestFocus() }.isSuccess) return true
        }
        return false
    }
}

@Composable
fun rememberFocusMemory(screen: String): FocusMemory {
    var saved by rememberSaveable(screen) { mutableStateOf<String?>(null) }
    val memory = remember(screen) { FocusMemory(saved) }
    androidx.compose.runtime.DisposableEffect(memory) { onDispose { saved = memory.last } }
    return memory
}

/** Asks for focus on the remembered item once the screen is laid out (and again if the first try was too soon). */
@Composable
fun RestoreFocus(memory: FocusMemory, fallback: String?, ready: Boolean) {
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        repeat(3) {
            delay(80L * (it + 1))
            if (memory.restore(fallback)) return@LaunchedEffect
        }
    }
}

/** A thin horizontal rule. */
@Composable
fun Rule(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Thor.Line))

/** Space of [size] in a row or column. */
@Composable
fun Gap(size: Dp) = Spacer(Modifier.size(size))

/** Up to two initials from a name ("Hot 97" → "H9"), for covers with no art. */
fun initialsOf(name: String): String =
    name.split(' ', '-', '_', '.').filter { it.firstOrNull()?.isLetterOrDigit() == true }.take(2).joinToString("") { it.take(1) }.uppercase().ifBlank { "♪" }


/**
 * A key or token typed (or pasted, from the Google TV app's keyboard) right on the TV, for when the phone page
 * can't reach the TV. What's typed is never shown in full.
 */
@Composable
fun KeyField(hint: String, valid: (String) -> Boolean, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val ok = valid(text.trim())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .clip(Thor.Cut)
                .background(Color.White.copy(alpha = if (focused) 0.14f else 0.07f))
                .border(2.dp, if (focused) Thor.Paper else Color.Transparent, Thor.Cut)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (text.isEmpty()) ThorText(hint, 15.sp, Thor.Dim)
            androidx.compose.foundation.text.BasicTextField(
                value = text,
                onValueChange = { text = it.filterNot { c -> c.isWhitespace() } },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Thor.Paper),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (ok) onSave(text.trim()) }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        Spacer(Modifier.width(10.dp))
        ThorButton(stringResource("Save"), primary = true, enabled = ok) { onSave(text.trim()) }
    }
}

/** The redesign's strings are written in place (the TV keeps them in resources). */
internal fun stringResource(s: String): String = s

internal fun clockText(ms: Long): String = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(ms))

@Composable
internal fun rememberNow(step: Long = 30_000L): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(step) { while (true) { kotlinx.coroutines.delay(step); now = System.currentTimeMillis() } }
    return now
}
