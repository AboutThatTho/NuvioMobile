package com.nuvio.tv.livetv.mui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.ui.LiveMemo
import kotlin.math.roundToInt

/*
 * The game card designs with the score on the card (Fade, Stacked, Tiles): what a card says, where everything goes and
 * the drawing. The crests are placed by the card at [FaceFrame.crests]. Laid out left to right on the glass: in Arabic
 * and Hebrew the two teams of Fade and Tiles are handed over swapped ([turned]).
 */

/** Whether a design is drawn here. Gradient and Split draw their own (MuiCardStyles.kt). */
internal val CardStyle.hasFace: Boolean get() = this == CardStyle.FADE || this == CardStyle.STACKED || this == CardStyle.TILES

/** The design's name in Sports settings. */
internal val CardStyle.labelRes: Int
    get() = when (this) {
        CardStyle.SPLIT -> R.string.mui_sports_card_split
        CardStyle.FADE -> R.string.mui_sports_card_fade
        CardStyle.STACKED -> R.string.mui_sports_card_stacked
        CardStyle.TILES -> R.string.mui_sports_card_tiles
        else -> R.string.mui_sports_card_gradient
    }

/** What the design shows beside the crests. [paler]: the side that lost (only once the score is on the card), or -1. */
internal data class FaceFacts(val names: List<String>, val abbrs: List<String>, val scores: List<String>?, val paler: Int = -1) {
    fun turned() = copy(names = names.reversed(), abbrs = abbrs.reversed(), scores = scores?.reversed(), paler = if (paler < 0) -1 else 1 - paler)
}

/** What a cricket score has after the runs, such as " (20 ov)": too long for a card, and the game's page has it. */
private val OVERS = Regex("""\s*\([^)]*\bov\b[^)]*\)""")

internal fun faceFacts(ev: SportsEvent, sides: List<Side>, hideScores: Boolean): FaceFacts {
    val scores = if (ev.hasScore && !hideScores) sides.map { it.score.orEmpty().replace(OVERS, "") } else null
    val paler = if (scores == null || ev.state != GameState.POST || sides[0].winner == sides[1].winner) -1 else if (sides[0].winner) 1 else 0
    return FaceFacts(sides.map { it.team.name }, sides.map { it.team.abbr.ifBlank { it.team.name.trim().substringAfterLast(' ').take(3).uppercase() } }, scores, paler)
}

// ------------------------------------------------------------------ where everything goes

internal class CrestSpot(val x: Float, val y: Float, val size: Float)

/**
 * One design laid out in a card of [w] x [h] pixels. [u] is how many pixels one design unit is (a wide card is 110 units
 * tall). The top is kept free for the time and the league's mark. [scored]: a score is shown.
 */
internal class FaceFrame(val style: CardStyle, val w: Float, val h: Float, val scored: Boolean) {
    val u: Float = minOf(h / 110f, w / 180f)
    private val top = if (h > w) h * 0.45f else 28 * u // A tall card (Home) has the league's mark under the time

    val plates: List<Rect> = when (style) {
        CardStyle.STACKED -> {
            val gap = 4 * u
            val tall = (h - top - 5 * u - gap) / 2f
            listOf(Rect(5 * u, top, w - 5 * u, top + tall), Rect(5 * u, top + tall + gap, w - 5 * u, h - 5 * u))
        }
        CardStyle.TILES -> {
            val each = (w - 15 * u) / 2f
            listOf(Rect(5 * u, top, 5 * u + each, h - 5 * u), Rect(10 * u + each, top, w - 5 * u, h - 5 * u))
        }
        else -> emptyList()
    }

    val crests: List<CrestSpot> = when (style) {
        CardStyle.STACKED -> plates.map { CrestSpot(it.left + 20 * u, it.center.y, 28 * u) }
        CardStyle.TILES -> if (scored) plates.map { CrestSpot(it.center.x - 17 * u, it.center.y - 22 * u, 24 * u) }
        else plates.map { CrestSpot(it.center.x, it.center.y - 8 * u, 48 * u) }
        else -> {
            val size = if (!scored) 60 * u else if (h > w) 32 * u else 44 * u
            val y = if (h > w) (top + h) / 2f else h * 0.6f
            listOf(CrestSpot(w * (if (scored) 0.16f else 0.2f), y, size), CrestSpot(w * (if (scored) 0.84f else 0.8f), y, size))
        }
    }
}

/** Right-to-left screens show the two teams the other way round; Stacked's stay one above the other. */
@Composable
internal fun faceTurned(style: CardStyle): Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl && style != CardStyle.STACKED

// ------------------------------------------------------------------ drawing

private val tones = LiveMemo<Pair<Color, Color>, FaceTones>(48)
private fun rgb(c: Color) = doubleArrayOf(c.red.toDouble(), c.green.toDouble(), c.blue.toDouble())

private val FAINT = Color(0xFFAAB4C5) // theme-check: ok: on the teams' own colours
private val BOX = Color(0x80000000) // theme-check: ok: behind a score, on the teams' own colours
private val INK = Color(0xFFFFFFFF) // theme-check: ok: on the teams' own colours
private const val FACE_PALE = 0.6f

/** One line of text, cut with … when it is wider than the room given. */
private typealias FaceText = (value: String, size: Int, color: Color, maxWidth: Float) -> TextLayoutResult

@Composable
private fun rememberFaceText(): FaceText {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val base = LocalTextStyle.current
    return remember(measurer, base) {
        { value, size, color, maxWidth ->
            measurer.measure(
                value, base.merge(TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold)), // theme-check: ok: follows the card's size
                overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
                constraints = Constraints(maxWidth = maxWidth.roundToInt().coerceAtLeast(1)),
            )
        }
    }
}

/** [size] made smaller until [value] fits [room], but not below [least]. */
private fun FaceText.fitted(value: String, size: Int, least: Int, room: Float): TextLayoutResult {
    var at = size
    while (at > least && this(value, at, INK, 8000f).size.width > room) at--
    return this(value, at, INK, room)
}

/** The card in this [frame]'s design from the two teams' colours, without its crests. */
@Composable
internal fun MuiCardFace(frame: FaceFrame, given: FaceFacts, first: Color, second: Color, modifier: Modifier = Modifier) {
    val turned = faceTurned(frame.style)
    val facts = if (turned) given.turned() else given
    val a = if (turned) second else first
    val b = if (turned) first else second
    val text = rememberFaceText()
    val card = Mui.Card
    val colours = remember(a, b) { tones.get(a to b) { faceTones(rgb(a), rgb(b)) } }
    Canvas(modifier.fillMaxSize()) {
        back(frame, colours, card, facts)
        front(frame, facts, text)
    }
}

/** The two crests of a [MuiCardFace], where its design has them. */
@Composable
internal fun BoxWithConstraintsScope.FaceCrests(frame: FaceFrame, facts: FaceFacts, sides: List<Side>, loadedAt: Float, full: Boolean, window: SportsCrestWindow<Bitmap>) {
    val turned = faceTurned(frame.style)
    if (!full) {
        MovingCrests(window, sides[0].team, sides[1].team, maxHeight * loadedAt, Modifier.matchParentSize()) { side ->
            frame.crests[if (turned) 1 - side else side].let { Offset(it.x, it.y) to it.size }
        }
        return
    }
    frame.crests.forEachIndexed { i, spot ->
        val side = if (turned) 1 - i else i
        with(LocalDensity.current) {
            Box(
                Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset((spot.x - spot.size / 2f).toDp(), (spot.y - spot.size / 2f).toDp())
                    .alpha(if (side == facts.paler) FACE_PALE else 1f),
            ) { MuiTeamLogo(sides[side].team, spot.size.toDp(), halo = true, haloAlpha = 0.26f) }
        }
    }
}

private fun DrawScope.back(f: FaceFrame, t: FaceTones, card: Color, facts: FaceFacts) {
    drawRect(card)
    if (f.plates.isEmpty()) drawRect(
        Brush.horizontalGradient(0f to Color(t.a0), 0.2f to Color(t.a1), 0.46f to card, 0.54f to card, 0.8f to Color(t.b1), 1f to Color(t.b0), startX = 0f, endX = f.w),
    )
    f.plates.forEachIndexed { i, r ->
        val colors = if (i == 0) listOf(Color(t.a0), Color(t.a1)) else listOf(Color(t.b0), Color(t.b1))
        val brush = if (f.style == CardStyle.STACKED) Brush.horizontalGradient(colors, r.left, r.right) else Brush.verticalGradient(colors, r.top, r.bottom)
        drawRoundRect(brush, r.topLeft, r.size, CornerRadius(9 * f.u), alpha = if (i == facts.paler) FACE_PALE else 1f)
    }
}

private fun DrawScope.front(f: FaceFrame, facts: FaceFacts, text: FaceText) {
    val u = f.u
    val k = u / density
    // Letter sizes follow the card: sizes are given for a full-size one.
    fun s(size: Int) = (size * k).roundToInt().coerceAtLeast(8)
    fun at(t: TextLayoutResult, x: Float, y: Float, side: Int = -1) = drawText(t, topLeft = Offset(x, y), alpha = if (side >= 0 && side == facts.paler) FACE_PALE else 1f)
    val scores = facts.scores
    when (f.style) {
        CardStyle.STACKED -> f.plates.forEachIndexed { i, r ->
            var right = r.right - 5 * u
            if (scores != null) {
                val n = text.fitted(scores[i], s(19), s(12), r.width * 0.45f)
                val box = maxOf(n.size.width + 10 * u, 38 * u)
                drawRoundRect(BOX, Offset(right - box, r.center.y - 14 * u), Size(box, 28 * u), CornerRadius(7 * u))
                at(n, right - box / 2f - n.size.width / 2f, r.center.y - n.size.height / 2f, i)
                right -= box + 5 * u
            }
            val from = r.left + 41 * u
            val name = text.fitted(facts.names[i], s(14), s(11), right - from)
            at(name, from, r.center.y - name.size.height / 2f, i)
        }
        CardStyle.TILES -> f.plates.forEachIndexed { i, r ->
            if (scores != null) {
                val label = text(facts.abbrs[i], s(13), INK, r.width / 2f)
                at(label, r.center.x - u, r.center.y - 22 * u - label.size.height / 2f, i)
                val n = text.fitted(scores[i], s(38), s(14), r.width - 8 * u)
                at(n, r.center.x - n.size.width / 2f, r.center.y + 13 * u - n.size.height / 2f, i)
            } else {
                val label = text(facts.abbrs[i], s(12), INK, r.width - 8 * u)
                at(label, r.center.x - label.size.width / 2f, r.center.y + 26 * u - label.size.height / 2f)
            }
        }
        else -> {
            val cy = f.crests[0].y
            if (scores == null) {
                val vs = text("vs", s(17), FAINT, f.w)
                at(vs, (f.w - vs.size.width) / 2f, cy - vs.size.height / 2f)
            } else {
                val dash = text("-", s(16), FAINT, f.w)
                val gap = 4 * u
                // What is left between the two crests, halved.
                val room = (f.crests[1].x - f.crests[0].x - f.crests[0].size - dash.size.width - 4 * gap) / 2f
                val left = text.fitted(scores[0], s(25), s(10), room)
                val right = text.fitted(scores[1], s(25), s(10), room)
                var x = (f.w - left.size.width - right.size.width - dash.size.width - 2 * gap) / 2f
                at(left, x, cy - left.size.height / 2f, 0); x += left.size.width + gap
                at(dash, x, cy - dash.size.height / 2f); x += dash.size.width + gap
                at(right, x, cy - right.size.height / 2f, 1)
            }
        }
    }
}
