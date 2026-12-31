package com.nuvio.tv.thor.theater

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Someone in a seat. [arrivedAt] / [reaction]: uptime ms, for the pop-in and the emoji over their head. */
data class Guest(
    val id: String,
    val name: String,
    val look: TheaterLook,
    val seat: Int,
    val me: Boolean,
    val arrivedAt: Long = 0L,
    val reaction: String? = null,
    val reactedAt: Long = 0L,
    /** The party's host (a crown on the name). */
    val host: Boolean = false,
    val status: GuestStatus = GuestStatus.Watching,
    /** Their last chat message, shown over their head for a few seconds from [bubbleAt]. */
    val bubble: String? = null,
    val bubbleAt: Long = 0L,
    /** They threw popcorn at this moment (their arm swings). */
    val throwAt: Long = 0L,
)

/** Watching with everyone, waiting on their player (loading, buffering, catching up), or away in the menus. */
enum class GuestStatus { Watching, Waiting, Away }

/** Popcorn thrown from one seat to another at [at] (uptime ms). */
data class Throw(val from: Int, val to: Int, val at: Long)

/**
 * The light in the room at one moment. [left] / [right] / [average]: the picture's colours (from Ambilight),
 * [brightness] / [pulse] 0..1, [house] 0..1 how far the house lights are up (paused), [filmOn] the film lights the room.
 */
data class RoomLight(val left: Color, val right: Color, val average: Color, val brightness: Float, val pulse: Float, val house: Float, val filmOn: Boolean)

/**
 * The watch-party theater on the Thor's bottom screen, seen from behind the audience: rows of seats rising toward the
 * top screen, which is the cinema's screen, the party in the row along the bottom with the backs of their heads to you,
 * everyone looking up at it. The film's light comes down from the top edge into the dark room (its left edge's colour on
 * the left, its right edge's on the right), strongest on the rows nearest the screen. It lights the tops of heads,
 * shoulders and seat tops, throws their shadows down onto the seat backs, shows in the haze, flashes with the picture,
 * and gives way to the warm house lights when the film is paused. (Seen from the front only in the My look preview.)
 */
object TheaterScene {
    /** Three rows of five: 0-4 along the bottom (the party's row), 5-9 and 10-14 rising toward the screen. */
    const val SEATS = 15
    private val WARM = Color(1f, 0.88f, 0.72f)
    private val SEAT = Color(0xFF7A1F2B)
    private val WALL = Color(0xFF0E0C12)
    private val ROW_BASE = floatArrayOf(0.985f, 0.745f, 0.56f)
    private val ROW_SCALE = floatArrayOf(1f, 0.76f, 0.57f)
    private val ROW_FROM = floatArrayOf(0.12f, 0.2f, 0.27f)
    /** Rows nearer the screen catch more of its light. */
    private val ROW_LIGHT = floatArrayOf(1f, 1.15f, 1.3f)

    /** Where seat [index] is: centre x, the floor line under it, its size (1 = nearest) and its row. */
    data class Spot(val x: Float, val base: Float, val scale: Float, val unit: Float, val row: Int = 0)

    fun spot(index: Int, width: Float, height: Float, front: Boolean): Spot {
        val row = (index / 5).coerceIn(0, 2)
        var col = index % 5
        if (front) col = 4 - col // facing them, their left is our right
        val from = ROW_FROM[row]
        val x = width * (from + (1f - 2 * from) * col / 4f)
        val base = height * if (front) 0.96f else ROW_BASE[row]
        val scale = ROW_SCALE[row]
        val unit = min(width * 0.058f, height * 0.052f) * scale
        return Spot(x, base, scale, unit, row)
    }

    /** The seat under a tap, if any (nearest rows first). */
    fun seatAt(point: Offset, width: Float, height: Float, front: Boolean): Int? =
        (0 until SEATS).firstOrNull { i ->
            val s = spot(i, width, height, front)
            Rect(s.x - 1.6f * s.unit, s.base - 5.4f * s.unit, s.x + 1.6f * s.unit, s.base).contains(point)
        }

    fun DrawScope.drawTheater(
        guests: List<Guest>, light: RoomLight, front: Boolean, now: Long, text: TextMeasurer,
        throws: List<Throw> = emptyList(),
        /** The bottom of the picture on the top screen, mirrored: it spills down into the room as the projector's light. */
        picture: androidx.compose.ui.graphics.ImageBitmap? = null,
    ) {
        val w = size.width
        val h = size.height
        val film = if (light.filmOn) (0.25f + 1.25f * light.brightness) * (1f - 0.6f * light.house) + light.pulse * 0.6f else 0f
        val ambient = if (light.filmOn) 0.1f + 0.7f * light.house else 0.75f
        fun lit(base: Color, filmColor: Color = light.average, amount: Float = film, extra: Float = 0f): Color {
            val a = ambient + extra
            return Color(
                (base.red * (a * WARM.red + filmColor.red * amount)).coerceIn(0f, 1f),
                (base.green * (a * WARM.green + filmColor.green * amount)).coerceIn(0f, 1f),
                (base.blue * (a * WARM.blue + filmColor.blue * amount)).coerceIn(0f, 1f),
            )
        }
        if (front) {
            drawRect(lit(Color(0xFF221C26), amount = film * 0.6f, extra = 0.1f))
            for (i in 0 until 5) drawFrontSeat(spot(i, w, h, true), guests.firstOrNull { it.seat == i }, light, film, ::lit, now, text)
            return
        }

        // ---- The dark room, and the screen's light pouring down from the top edge.
        val room = lit(WALL, amount = film * 0.35f, extra = 0.05f)
        drawRect(room)
        val beam = (0.18f + 0.55f * min(film, 1.6f) / 1.6f).coerceIn(0f, 0.75f) * (1f - 0.7f * light.house)
        if (picture != null && light.filmOn) {
            // The film itself, soft and fading as it falls into the room.
            val spill = (h * 0.55f).toInt().coerceAtLeast(1)
            drawImage(
                picture,
                srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                srcSize = androidx.compose.ui.unit.IntSize(picture.width, picture.height),
                dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), spill),
                alpha = (0.5f * (1f - 0.8f * light.house)).coerceIn(0f, 1f),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            )
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, room.copy(alpha = 0.6f), room), 0f, spill.toFloat()), Offset.Zero, Size(w, spill.toFloat()))
        }
        if (light.filmOn) {
            drawRect(Brush.verticalGradient(listOf(light.average.copy(alpha = beam), light.average.copy(alpha = beam * 0.35f), Color.Transparent), 0f, h * 0.75f), Offset.Zero, Size(w, h * 0.75f))
            drawRect(Brush.radialGradient(listOf(light.left.vivid().copy(alpha = beam * 0.8f), Color.Transparent), Offset(w * 0.15f, -h * 0.05f), w * 0.75f))
            drawRect(Brush.radialGradient(listOf(light.right.vivid().copy(alpha = beam * 0.8f), Color.Transparent), Offset(w * 0.85f, -h * 0.05f), w * 0.75f))
            // The screen's lower edge glowing just above the frame.
            drawRect(Brush.horizontalGradient(listOf(light.left, light.average, light.right).map { it.vivid().copy(alpha = (0.35f + 0.6f * beam).coerceAtMost(1f)) }), Offset.Zero, Size(w, h * 0.012f))
            // Haze drifting in the light.
            for (k in 0 until 26) {
                val seed = k * 7919
                val x = ((seed % 1000) / 1000f * w + now * (0.004f + (k % 5) * 0.002f)) % w
                val y = ((seed / 1000 % 1000) / 1000f * h * 0.6f + sin(now / 2400.0 + k).toFloat() * 14f).coerceAtLeast(0f)
                val mote = lerp(light.left, light.right, x / w).vivid()
                drawCircle(mote.copy(alpha = beam * 0.35f * (1f - y / (h * 0.65f)).coerceIn(0f, 1f)), 1.6f + (k % 3), Offset(x, y))
            }
            val flashAlpha = (light.pulse * 0.25f).coerceIn(0f, 0.25f)
            if (flashAlpha > 0f) drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = flashAlpha), Color.White.copy(alpha = flashAlpha * 0.4f), Color.Transparent), 0f, h * 0.9f), Offset.Zero, Size(w, h * 0.9f))
        }
        // Wall lights at the sides: warm and bright with the house lights up, a faint glow while the film plays.
        val sconce = 0.15f + 0.85f * light.house
        for (x in listOf(w * 0.03f, w * 0.97f)) for (y in listOf(h * 0.2f, h * 0.42f)) {
            drawCircle(Brush.radialGradient(listOf(WARM.copy(alpha = 0.55f * sconce), Color.Transparent), Offset(x, y), w * 0.12f), w * 0.12f, Offset(x, y))
            drawRoundRect(WARM.copy(alpha = 0.4f + 0.6f * sconce), Offset(x - 5f, y - 12f), Size(10f, 24f), CornerRadius(5f))
        }
        // Step lights along the aisles, one per row.
        for (x in listOf(w * 0.035f, w * 0.965f)) for (row in 0 until 3) {
            drawCircle(Color(0xFFFFB347).copy(alpha = 0.8f), 3.5f * ROW_SCALE[row] + 1f, Offset(x, h * ROW_BASE[row] - 6f))
        }

        val bySeat = guests.associateBy { it.seat }
        for (row in 2 downTo 0) for (col in 0 until 5) {
            val i = row * 5 + col
            drawBackSeat(spot(i, w, h, false), bySeat[i], light, film * ROW_LIGHT[row], ::lit, now, text, w)
        }
        // Popcorn in the air: an arc from the thrower's head to the target's, then a scatter.
        for (t in throws) {
            val from = spot(t.from, w, h, false)
            val to = spot(t.to, w, h, false)
            val a = Offset(from.x, from.base - 4.6f * from.unit)
            val b = Offset(to.x, to.base - 4.6f * to.unit)
            val p = (now - t.at) / 750f
            if (p < 0f || p > 1.5f) continue
            for (k in 0 until 6) {
                val jitter = (k - 2.5f) * 0.11f
                val q = (p - k * 0.03f).coerceIn(0f, 1f)
                val pos = if (p <= 1f) {
                    val arc = (0.9f + kotlin.math.abs(b.x - a.x) / w) * 2.4f * from.unit
                    Offset(a.x + (b.x - a.x) * q + jitter * from.unit, a.y + (b.y - a.y) * q - arc * 4f * q * (1f - q))
                } else {
                    // Landed: bouncing off and falling away.
                    val f = (p - 1f) / 0.5f
                    Offset(b.x + jitter * 3f * to.unit * f, b.y - to.unit * 0.6f * sin(f * PI).toFloat() + to.unit * 1.8f * f * f)
                }
                val alpha = if (p > 1f) (1f - (p - 1f) / 0.5f).coerceIn(0f, 1f) else 1f
                val r = 0.13f * from.unit * (0.8f + 0.2f * (k % 3))
                drawCircle(Color(0xFFFFF4D6).copy(alpha = alpha), r, pos)
                drawCircle(Color(0xFFF2C14E).copy(alpha = alpha * 0.8f), r * 0.55f, Offset(pos.x + r * 0.3f, pos.y + r * 0.25f))
            }
        }
    }

    // ------------------------------------------------------------------------------------------ from behind

    private fun DrawScope.drawBackSeat(s: Spot, g: Guest?, light: RoomLight, film: Float, lit: (Color, Color, Float, Float) -> Color, now: Long, text: TextMeasurer, w: Float) {
        val u = s.unit
        // The light where this seat is: the screen's left colour on the left of the room, its right colour on the right.
        val here = lerp(light.left, light.right, (s.x / w).coerceIn(0f, 1f))
        val rim = if (light.filmOn) ((0.3f + 0.7f * light.brightness + light.pulse) * ROW_LIGHT[s.row]).coerceIn(0f, 1f) * (1f - light.house * 0.75f) else 0f
        val stroke = Stroke(width = max(2f, 0.15f * u))
        var layer = false
        if (g != null) {
            // Away in the menus: shown faded.
            if (g.status == GuestStatus.Away) {
                drawContext.canvas.saveLayer(Rect(s.x - 3f * u, s.base - 8f * u, s.x + 3f * u, s.base), androidx.compose.ui.graphics.Paint().apply { alpha = 0.42f })
                layer = true
            }
            val pop = popScale(now, g.arrivedAt)
            val bounce = bounce(now, g.reactedAt) * u
            // Alive: breathing, and now and then a glance to the side.
            val phase = g.seat * 1.7
            val breath = sin(now / 1500.0 + phase).toFloat() * 0.035f * u
            var sway = sin(now / 5300.0 + phase * 2).toFloat().let { if (kotlin.math.abs(it) > 0.75f) it * 0.13f * u else it * 0.04f * u }
            // The emote they're doing.
            val et = if (g.reaction != null && g.reactedAt > 0L) (now - g.reactedAt) / 2_200f else 2f
            val emote = if (et in 0f..1f) g.reaction else null
            val env = if (emote != null) sin((et * PI).toFloat()).coerceAtLeast(0f) else 0f
            var lift = 0f
            var grow = 1f
            when (emote) {
                "😂" -> sway += sin(et * 46f) * 0.14f * u * env
                "😮" -> { lift = -0.32f * u * env; grow = 1f + 0.07f * env }
                "😭" -> lift = -0.38f * u * env
            }
            // Looking up: the head tipped back a little, the neck showing.
            val headC = Offset(s.x + sway, s.base - 4.25f * u * pop - bounce - breath - lift)
            val headR = 1.02f * u * pop * grow
            val back = 0.55f
            val top = lit(g.look.topColor, here, film * back, -0.03f)
            val hair = lit(g.look.hairTint, here, film * back, 0f)
            val skin = lit(g.look.skinColor, here, film * back, 0f)
            val shoulderY = s.base - 3.3f * u * pop - bounce - breath * 0.5f
            drawRoundRect(skin, Offset(headC.x - 0.32f * u * pop, headC.y + 0.4f * headR), Size(0.64f * u * pop, (shoulderY - headC.y).coerceAtLeast(0f)), CornerRadius(0.2f * u))
            drawRoundRect(top, Offset(s.x - 1.25f * u * pop, shoulderY), Size(2.5f * u * pop, 2.4f * u * pop), CornerRadius(0.95f * u))
            // Arms, when the emote calls for them: cheering, clapping, throwing popcorn.
            val throwT = if (g.throwAt > 0L) (now - g.throwAt) / 420f else 2f
            val lShoulder = Offset(s.x - 0.95f * u * pop, shoulderY + 0.35f * u)
            val rShoulder = Offset(s.x + 0.95f * u * pop, shoulderY + 0.35f * u)
            when {
                throwT in 0f..1f -> {
                    val back2 = 1f - throwT
                    arm(rShoulder, Offset(s.x + (1.2f + 0.5f * back2) * u, headC.y - (0.4f + 1.4f * throwT) * u), top, skin, u)
                }
                emote == "🔥" -> {
                    val wave = sin(et * 30f) * 0.18f * u
                    arm(lShoulder, Offset(s.x - 1.55f * u + wave, headC.y - 1.35f * u * env), top, skin, u)
                    arm(rShoulder, Offset(s.x + 1.55f * u - wave, headC.y - 1.35f * u * env), top, skin, u)
                }
                emote == "👏" -> {
                    val gap = 0.16f * u + kotlin.math.abs(sin(et * 24f)) * 0.38f * u
                    arm(lShoulder, Offset(s.x - gap, headC.y - 1.3f * u * env), top, skin, u)
                    arm(rShoulder, Offset(s.x + gap, headC.y - 1.3f * u * env), top, skin, u)
                }
            }
            drawCircle(skin, 0.24f * headR, Offset(headC.x - 0.97f * headR, headC.y + 0.12f * headR))
            drawCircle(skin, 0.24f * headR, Offset(headC.x + 0.97f * headR, headC.y + 0.12f * headR))
            drawHairBack(g.look, headC, headR, hair, skin, lit(g.look.topColor, here, film * back, 0f))
            if (rim > 0f) {
                // The screen's light from above: a soft glow over the top of the head and shoulders, a bright rim at the edge.
                val glowColor = here.vivid()
                clipPath(Path().apply { addOval(Rect(headC, headR)) }) {
                    drawRect(Brush.verticalGradient(listOf(glowColor.copy(alpha = rim * 0.75f), glowColor.copy(alpha = rim * 0.2f), Color.Transparent), headC.y - headR, headC.y + 0.4f * headR),
                        Offset(headC.x - headR, headC.y - headR), Size(2 * headR, 1.4f * headR))
                }
                val shoulders = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(Offset(s.x - 1.25f * u * pop, shoulderY), Size(2.5f * u * pop, 2.4f * u * pop)), CornerRadius(0.95f * u))) }
                clipPath(shoulders) {
                    drawRect(Brush.verticalGradient(listOf(glowColor.copy(alpha = rim * 0.6f), Color.Transparent), shoulderY, shoulderY + 0.9f * u),
                        Offset(s.x - 1.3f * u, shoulderY), Size(2.6f * u, 0.9f * u))
                }
                val box = Size(2 * headR, 2 * headR)
                val corner = Offset(headC.x - headR, headC.y - headR)
                drawArc(lerp(light.left, here, 0.5f).vivid().copy(alpha = rim * 0.9f), 200f, 72f, false, corner, box, style = stroke)
                drawArc(lerp(here, light.right, 0.5f).vivid().copy(alpha = rim * 0.9f), 268f, 72f, false, corner, box, style = stroke)
            }
            // Hearts rising, tears falling.
            if (emote == "😍") for (k in 0 until 3) {
                val q = ((et * 1.6f - k * 0.22f)).coerceIn(0f, 1f)
                if (q > 0f) heart(Offset(headC.x + (k - 1) * 0.7f * u + sin(q * 9f + k) * 0.15f * u, headC.y - headR - q * 2.2f * u), 0.32f * u, Color(0xFFFF4F8B).copy(alpha = 1f - q))
            }
            if (emote == "😭") for (k in 0 until 4) {
                val q = ((et * 2.2f - k * 0.25f) % 1f).coerceIn(0f, 1f)
                val side = if (k % 2 == 0) -1f else 1f
                drawCircle(Color(0xFF7FC4FF).copy(alpha = (1f - q) * env), 0.1f * u, Offset(headC.x + side * 1.05f * headR, headC.y + 0.3f * headR + q * 1.2f * u))
            }
        }
        // The seat back, between us and them, its top edge catching the screen's light; their shadow falls on it.
        val seatTop = s.base - 2.35f * u
        drawRoundRect(lit(SEAT, here, film * 0.45f, 0f), Offset(s.x - 1.5f * u, seatTop), Size(3f * u, 2.35f * u + 4f), CornerRadius(0.55f * u))
        if (g != null && light.filmOn) {
            val shade = (0.12f + 0.3f * rim).coerceAtMost(0.4f)
            val centre = Offset(s.x, seatTop + 0.2f * u)
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = shade), Color.Black.copy(alpha = shade * 0.4f), Color.Transparent), centre, 1.1f * u),
                Offset(s.x - 1.1f * u, seatTop - 0.15f * u), Size(2.2f * u, 0.9f * u))
        }
        drawRoundRect(lit(SEAT, here, film * 1.25f, 0.06f), Offset(s.x - 1.5f * u, seatTop), Size(3f * u, 0.2f * u), CornerRadius(0.4f * u))
        if (rim > 0f) drawRoundRect(here.vivid().copy(alpha = rim * 0.45f), Offset(s.x - 1.4f * u, seatTop), Size(2.8f * u, 0.07f * u), CornerRadius(0.1f * u))
        // Arm rests between seats.
        drawRoundRect(lit(Color(0xFF2A2026), here, film * 0.5f, 0f), Offset(s.x + 1.47f * u, s.base - 1.25f * u), Size(0.22f * u, 1.25f * u), CornerRadius(0.08f * u))
        if (g != null) {
            val tagBottom = Offset(s.x, s.base - 5.6f * u - bounce(now, g.reactedAt) * u)
            val tagTop = nameTag(g, tagBottom, s.scale, text)
            if (g.status == GuestStatus.Waiting) spinner(Offset(tagBottom.x, tagTop - 0.45f * u), 0.28f * u, now)
            reaction(g, Offset(s.x, s.base - 6.4f * u), u, now, text)
            bubble(g, Offset(s.x, tagTop - (if (g.status == GuestStatus.Waiting) 0.9f else 0.2f) * u), now, text)
        }
        if (layer) drawContext.canvas.restore()
    }

    private fun DrawScope.arm(shoulder: Offset, hand: Offset, sleeve: Color, skin: Color, u: Float) {
        drawLine(sleeve, shoulder, hand, strokeWidth = 0.42f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(skin, 0.24f * u, hand)
    }

    private fun DrawScope.heart(c: Offset, r: Float, color: Color) {
        drawCircle(color, r * 0.55f, Offset(c.x - r * 0.45f, c.y))
        drawCircle(color, r * 0.55f, Offset(c.x + r * 0.45f, c.y))
        drawPath(Path().apply { moveTo(c.x - r, c.y + r * 0.12f); lineTo(c.x, c.y + r * 1.1f); lineTo(c.x + r, c.y + r * 0.12f); close() }, color)
    }

    /** Waiting on their player: a turning ring. */
    private fun DrawScope.spinner(c: Offset, r: Float, now: Long) {
        val start = (now % 900L) / 900f * 360f
        drawCircle(Color.Black.copy(alpha = 0.55f), r * 1.5f, c)
        drawArc(Color(0xFFFFC94A), start, 260f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(r * 0.35f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }

    /** Their last chat message, in a speech bubble over their head. */
    private fun DrawScope.bubble(g: Guest, bottomCentre: Offset, now: Long, text: TextMeasurer) {
        val words = g.bubble ?: return
        val age = now - g.bubbleAt
        if (g.bubbleAt == 0L || age !in 0L..5_000L) return
        val alpha = when {
            age < 200L -> age / 200f
            age > 4_400L -> (5_000L - age) / 600f
            else -> 1f
        }.coerceIn(0f, 1f)
        val layout = text.measure(
            words, TextStyle(color = Color(0xFF16141A), fontSize = 12.sp, fontWeight = FontWeight.Medium),
            overflow = TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = (size.width * 0.36f).toInt().coerceAtLeast(1)),
        )
        val pad = 8f
        val bw = layout.size.width + 2 * pad
        val bh = layout.size.height + 2 * pad
        val left = (bottomCentre.x - bw / 2).coerceIn(4f, size.width - bw - 4f)
        val top = bottomCentre.y - bh - 8f
        drawRoundRect(Color.White.copy(alpha = alpha), Offset(left, top), Size(bw, bh), CornerRadius(10f))
        drawPath(Path().apply {
            moveTo(bottomCentre.x - 7f, top + bh - 1f); lineTo(bottomCentre.x, top + bh + 8f); lineTo(bottomCentre.x + 7f, top + bh - 1f); close()
        }, Color.White.copy(alpha = alpha))
        drawText(layout, topLeft = Offset(left + pad, top + pad), alpha = alpha)
    }

    private fun DrawScope.drawHairBack(look: TheaterLook, c: Offset, r: Float, hair: Color, skin: Color, beanie: Color) {
        val style = look.hair.mod(6)
        drawCircle(hair, r, c)
        if (style != 2) {
            clipPath(Path().apply { addOval(Rect(c, r)) }) {
                drawRoundRect(skin, Offset(c.x - 0.34f * r, c.y + 0.62f * r), Size(0.68f * r, 0.5f * r), CornerRadius(0.2f * r))
            }
        }
        when (style) {
            1 -> for (k in -2..2) spike(Offset(c.x + k * 0.4f * r, c.y - 0.85f * r + kotlin.math.abs(k) * 0.12f * r), 0.32f * r, 0.55f * r, hair)
            2 -> drawRoundRect(hair, Offset(c.x - 1.02f * r, c.y), Size(2.04f * r, 1.55f * r), CornerRadius(0.5f * r)) // long
            3 -> drawCircle(hair, 0.42f * r, Offset(c.x, c.y - 1.05f * r)) // bun
            4 -> for (k in 0 until 9) { // curly
                val a = PI * (0.95 + k * 0.137)
                drawCircle(hair, 0.42f * r, Offset(c.x + (0.78f * r * kotlin.math.cos(a)).toFloat(), c.y + (0.78f * r * sin(a)).toFloat()))
            }
            5 -> { // beanie, in their top's colour
                drawArc(beanie, 175f, 190f, true, Offset(c.x - 1.04f * r, c.y - 1.06f * r), Size(2.08f * r, 2.08f * r))
                drawCircle(beanie, 0.22f * r, Offset(c.x, c.y - 1.08f * r))
            }
            else -> Unit
        }
    }

    // ------------------------------------------------------------------------------------------ from the screen

    private fun DrawScope.drawFrontSeat(s: Spot, g: Guest?, light: RoomLight, film: Float, lit: (Color, Color, Float, Float) -> Color, now: Long, text: TextMeasurer) {
        val u = s.unit
        // The seat back behind them, with the shadow they cast on it.
        drawRoundRect(lit(SEAT, light.average, film * 0.9f, 0f), Offset(s.x - 1.5f * u, s.base - 4.2f * u), Size(3f * u, 4.2f * u), CornerRadius(0.6f * u))
        if (g == null) {
            drawRoundRect(lit(SEAT, light.average, film * 0.7f, -0.03f), Offset(s.x - 1.5f * u, s.base - 1.3f * u), Size(3f * u, 1.3f * u), CornerRadius(0.4f * u))
            return
        }
        val pop = popScale(now, g.arrivedAt)
        val bounce = bounce(now, g.reactedAt) * u
        val headC = Offset(s.x, s.base - 3.55f * u * pop - bounce)
        val headR = u * pop
        val shadow = ((0.2f + 0.45f * min(film, 1.2f) / 1.2f) * (1f - light.house * 0.7f)).coerceIn(0f, 0.6f)
        drawOval(Color.Black.copy(alpha = shadow), Offset(headC.x - 0.9f * headR + 0.15f * u, headC.y - 0.7f * headR - 0.2f * u), Size(1.9f * headR, 1.9f * headR))

        // Lit from the screen: their left (our right) takes the picture's left edge, their right its right edge.
        val wash = Brush.horizontalGradient(
            listOf(light.right.vivid().copy(alpha = (0.32f * film).coerceIn(0f, 0.55f)), Color.Transparent, light.left.vivid().copy(alpha = (0.32f * film).coerceIn(0f, 0.55f))),
            headC.x - 1.3f * u, headC.x + 1.3f * u,
        )
        val bloom = Color.White.copy(alpha = (light.pulse * 0.45f).coerceIn(0f, 0.45f))

        // Body.
        val bodyTop = Offset(s.x - 1.15f * u * pop, s.base - 2.55f * u * pop - bounce)
        val bodySize = Size(2.3f * u * pop, 2.45f * u * pop)
        drawRoundRect(lit(g.look.topColor, light.average, film, 0f), bodyTop, bodySize, CornerRadius(0.85f * u))
        drawRoundRect(wash, bodyTop, bodySize, CornerRadius(0.85f * u))
        // Arm rests and the seat front, over the bottom of them.
        drawRoundRect(lit(SEAT, light.average, film * 0.8f, -0.02f), Offset(s.x - 1.5f * u, s.base - 1.05f * u), Size(3f * u, 1.05f * u), CornerRadius(0.4f * u))

        // Head.
        val skin = lit(g.look.skinColor, light.average, film, 0.04f)
        val hair = lit(g.look.hairTint, light.average, film, 0f)
        drawHairFrontBack(g.look, headC, headR, hair)
        drawCircle(skin, headR, headC)
        val head = Path().apply { addOval(Rect(headC, headR)) }
        clipPath(head) {
            drawRect(wash, Offset(headC.x - headR, headC.y - headR), Size(2 * headR, 2 * headR))
            drawRect(bloom, Offset(headC.x - headR, headC.y - headR), Size(2 * headR, 2 * headR))
        }
        drawFace(g, headC, headR, now)
        drawHairFront(g.look, headC, headR, hair, lit(g.look.topColor, light.average, film, 0f))

        nameTag(g, Offset(s.x, headC.y - 1.75f * headR), s.scale, text)
        reaction(g, Offset(s.x, headC.y - 2.4f * headR), u, now, text)
    }

    private fun DrawScope.drawHairFrontBack(look: TheaterLook, c: Offset, r: Float, hair: Color) {
        when (look.hair.mod(6)) {
            2 -> drawRoundRect(hair, Offset(c.x - 1.12f * r, c.y - 0.6f * r), Size(2.24f * r, 2.05f * r), CornerRadius(0.6f * r)) // long, behind the face
            3 -> drawCircle(hair, 0.42f * r, Offset(c.x, c.y - 1.08f * r))
            else -> Unit
        }
    }

    private fun DrawScope.drawHairFront(look: TheaterLook, c: Offset, r: Float, hair: Color, beanie: Color) {
        val box = Offset(c.x - r, c.y - r)
        when (look.hair.mod(6)) {
            0 -> drawArc(hair, 185f, 170f, true, box, Size(2 * r, 1.5f * r))
            1 -> {
                drawArc(hair, 185f, 170f, true, box, Size(2 * r, 1.4f * r))
                for (k in -2..2) spike(Offset(c.x + k * 0.38f * r, c.y - 0.82f * r + kotlin.math.abs(k) * 0.1f * r), 0.3f * r, 0.5f * r, hair)
            }
            2 -> drawArc(hair, 180f, 180f, true, box, Size(2 * r, 1.6f * r))
            3 -> drawArc(hair, 185f, 170f, true, box, Size(2 * r, 1.25f * r))
            4 -> for (k in 0 until 8) {
                val a = PI * (1.05 + k * 0.13)
                drawCircle(hair, 0.36f * r, Offset(c.x + (0.82f * r * kotlin.math.cos(a)).toFloat(), c.y + (0.82f * r * sin(a)).toFloat()))
            }
            else -> {
                drawArc(beanie, 180f, 180f, true, Offset(c.x - 1.05f * r, c.y - 1.08f * r), Size(2.1f * r, 1.75f * r))
                drawRoundRect(beanie.scaled(0.85f), Offset(c.x - 1.06f * r, c.y - 0.32f * r), Size(2.12f * r, 0.3f * r), CornerRadius(0.15f * r))
                drawCircle(beanie, 0.2f * r, Offset(c.x, c.y - 1.1f * r))
            }
        }
    }

    private fun DrawScope.drawFace(g: Guest, c: Offset, r: Float, now: Long) {
        val ink = Color(0xFF231A16)
        val reacting = g.reaction != null && now - g.reactedAt < 2_000
        val ey = c.y + 0.08f * r
        val ex = 0.36f * r
        when (if (reacting && g.reaction == "😮") 2 else g.look.eyes.mod(4)) {
            0 -> { drawCircle(ink, 0.11f * r, Offset(c.x - ex, ey)); drawCircle(ink, 0.11f * r, Offset(c.x + ex, ey)) }
            1 -> for (x in listOf(c.x - ex, c.x + ex)) drawArc(ink, 200f, 140f, false, Offset(x - 0.15f * r, ey - 0.08f * r), Size(0.3f * r, 0.25f * r), style = Stroke(0.07f * r))
            2 -> for (x in listOf(c.x - ex, c.x + ex)) {
                drawCircle(Color.White, 0.17f * r, Offset(x, ey)); drawCircle(ink, 0.09f * r, Offset(x, ey))
            }
            else -> for (x in listOf(c.x - ex, c.x + ex)) drawLine(ink, Offset(x - 0.13f * r, ey), Offset(x + 0.13f * r, ey), 0.07f * r)
        }
        // Cheeks.
        drawCircle(Color(0xFFE86A6A).copy(alpha = 0.28f), 0.13f * r, Offset(c.x - 0.58f * r, c.y + 0.32f * r))
        drawCircle(Color(0xFFE86A6A).copy(alpha = 0.28f), 0.13f * r, Offset(c.x + 0.58f * r, c.y + 0.32f * r))
        val my = c.y + 0.45f * r
        when {
            reacting && (g.reaction == "😮" || g.reaction == "😂") -> drawOval(ink, Offset(c.x - 0.14f * r, my - 0.1f * r), Size(0.28f * r, 0.26f * r))
            reacting && g.reaction == "😭" -> drawArc(ink, 200f, 140f, false, Offset(c.x - 0.2f * r, my), Size(0.4f * r, 0.25f * r), style = Stroke(0.07f * r))
            else -> drawArc(ink, 20f, 140f, false, Offset(c.x - 0.22f * r, my - 0.18f * r), Size(0.44f * r, 0.3f * r), style = Stroke(0.07f * r))
        }
    }

    // ------------------------------------------------------------------------------------------ shared

    private fun DrawScope.spike(at: Offset, half: Float, tall: Float, color: Color) {
        drawPath(Path().apply { moveTo(at.x - half, at.y + 0.2f * tall); lineTo(at.x, at.y - tall); lineTo(at.x + half, at.y + 0.2f * tall); close() }, color)
    }

    /** The name over their head (a crown for the host); returns the tag's top. */
    private fun DrawScope.nameTag(g: Guest, bottomCentre: Offset, scale: Float, text: TextMeasurer): Float {
        val style = TextStyle(color = Color.White, fontSize = (11f + 3f * scale).sp, fontWeight = if (g.me) FontWeight.Bold else FontWeight.Medium)
        val label = text.measure((if (g.host) "👑 " else "") + g.name, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (size.width * 0.22f).toInt().coerceAtLeast(1)))
        val padX = 8f * scale + 4f
        val tagW = label.size.width + 2 * padX
        val tagH = label.size.height + 6f
        val topLeft = Offset(bottomCentre.x - tagW / 2, bottomCentre.y - tagH)
        drawRoundRect(Color.Black.copy(alpha = 0.6f), topLeft, Size(tagW, tagH), CornerRadius(tagH / 2))
        if (g.me) drawRoundRect(g.look.topColor, topLeft, Size(tagW, tagH), CornerRadius(tagH / 2), style = Stroke(2.5f))
        drawText(label, topLeft = Offset(topLeft.x + padX, topLeft.y + 3f))
        return topLeft.y
    }

    private fun DrawScope.reaction(g: Guest, from: Offset, u: Float, now: Long, text: TextMeasurer) {
        val emoji = g.reaction ?: return
        val t = (now - g.reactedAt) / 2_200f
        if (t !in 0f..1f) return
        val layout = text.measure(emoji, TextStyle(fontSize = (22f + 10f * (1f - t)).sp))
        val y = from.y - t * 2.2f * u - layout.size.height
        drawText(layout, topLeft = Offset(from.x - layout.size.width / 2f, y), alpha = (1f - t * t).coerceIn(0f, 1f))
    }

    /** A little hop while they react. */
    private fun bounce(now: Long, at: Long): Float {
        val t = (now - at) / 700f
        if (at == 0L || t !in 0f..1f) return 0f
        return (sin(t * PI * 3).toFloat().coerceAtLeast(0f)) * 0.35f * (1f - t)
    }

    /** Someone who just arrived pops into their seat. */
    private fun popScale(now: Long, at: Long): Float {
        val t = (now - at) / 550f
        if (at == 0L || t >= 1f) return 1f
        if (t <= 0f) return 0.01f
        return (1f + 0.18f * sin(t * PI).toFloat()) * min(1f, t * 2.2f)
    }

    private fun Color.scaled(f: Float) = Color((red * f).coerceIn(0f, 1f), (green * f).coerceIn(0f, 1f), (blue * f).coerceIn(0f, 1f), alpha)

    /** Screen colours made a little stronger, so the light on them reads. */
    private fun Color.vivid(): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), hsv)
        hsv[1] = (hsv[1] * 1.3f).coerceAtMost(1f)
        hsv[2] = (hsv[2] * 1.2f).coerceIn(0.35f, 1f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    internal fun mix(a: Color, b: Color, t: Float) = lerp(a, b, t)
}
