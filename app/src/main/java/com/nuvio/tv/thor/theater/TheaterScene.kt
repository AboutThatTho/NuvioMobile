package com.nuvio.tv.thor.theater

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Someone in a seat. Times are uptime ms. */
data class Guest(
    val id: String,
    val name: String,
    val look: TheaterLook,
    /** 0-14: row * 5 + column; row 0 is the nearest, columns left to right. */
    val seat: Int,
    val me: Boolean,
    val arrivedAt: Long = 0L,
    val reaction: String? = null,
    val reactedAt: Long = 0L,
    /** The party's host (a crown on the name). */
    val host: Boolean = false,
    val status: GuestStatus = GuestStatus.Watching,
    /** Their last chat message, over their head for five seconds from [bubbleAt]. */
    val bubble: String? = null,
    val bubbleAt: Long = 0L,
    /** They threw popcorn at this moment (an arm swings). */
    val throwAt: Long = 0L,
)

/** Watching with everyone, waiting on their player (loading, buffering, catching up), or away in the menus. */
enum class GuestStatus { Watching, Waiting, Away }

/** Popcorn thrown from one seat to another at [at] (uptime ms). */
data class Throw(val from: Int, val to: Int, val at: Long)

/**
 * The film's light as the room takes it: [a] the light falling on heads (the bottom of the picture), [b] the walls'
 * colour (the picture's sides), [k] 0..1 how strong (the square root of the picture's brightness, eased to nothing in
 * dark scenes, x 0.45 with the lights down).
 */
data class FilmLight(
    val a: Color, val b: Color, val k: Float,
    /** The picture's bottom edge, left to right: each stretch lights the room below it. */
    val edge: List<Color> = emptyList(),
    /** 0–1: a bright, nearly neutral picture (white, a pale sky): a softer overhead hotspot and spill. */
    val pale: Float = 0f,
) {
    companion object {
        /** No picture yet: a warm room, as in the design's sunset. */
        val DEFAULT = FilmLight(Color(0xFFFFB458), Color(0xFFC83E56), 0.8f)
    }
}

/** Seen with the controls below (the room 1080 x 900) or as cinema view (the whole 1080 x 1240). */
enum class Framing(val height: Float) { Theater(900f), Cinema(1240f) }

/**
 * The watch-party theater (Nuvio Thor v2 design, pages 01-05, 14 and 15), drawn in the design's own 1080-wide pixels:
 * a dark room below the top screen, which is the only movie screen (nothing here pretends to be one). The film's light
 * pours down from the hinge: a glow overhead, a projector beam with dust in it, curtains and aisle lights down both
 * walls, three rows of seats with cup holders on the seams. The party sits in them seen from behind, the light catching
 * the crowns of their heads and their shoulders and fading to nothing at the neck.
 */
object TheaterScene {
    const val SEATS = 15
    const val W = 1080f

    /** Seats filled as people come: near centre first, then near flanks, middle flanks, middle centre, middle ends; then (9+) everything. */
    private val FILL = listOf(2, 1, 3, 6, 8, 7, 5, 9, 0, 4, 12, 11, 13, 10, 14)
    fun seatFor(order: Int): Int = FILL.getOrElse(order) { order }

    /** Where a seat's person sits: head origin, size, row and column (design units). */
    data class Spot(val x: Float, val y: Float, val k: Float, val row: Int, val col: Int) {
        /** The seat drawn in front, in the person's own units. */
        val seatDy: Float get() = if (row == 0) -30f else 0f
        /** Middle and far tags a little bigger, and never under 30 px of text on screen. */
        val tagScale: Float get() = max(if (row == 0) 1f else 1.12f, 30f / (34f * k))
    }

    fun full(count: Int) = count > 8

    fun spot(index: Int, framing: Framing, count: Int): Spot {
        val row = (index / 5).coerceIn(0, 2)
        val col = index % 5
        val ys: FloatArray; val ks: FloatArray; val pitch: FloatArray
        if (full(count)) {
            if (framing == Framing.Theater) {
                ys = floatArrayOf(706f, 423f, 170f); ks = floatArrayOf(0.84f, 0.70f, 0.56f); pitch = floatArrayOf(200f, 166.7f, 133.3f)
            } else {
                ys = floatArrayOf(960f, 600f, 262f); ks = floatArrayOf(1.0f, 0.84f, 0.67f); pitch = floatArrayOf(238f, 199f, 159f)
            }
        } else if (framing == Framing.Theater) {
            ys = floatArrayOf(648f, 338f, 30f); ks = floatArrayOf(1.34f, 1f, 0.72f); pitch = floatArrayOf(316.24f, 236f, 169.92f)
        } else {
            ys = floatArrayOf(862f, 430f, 100f); ks = floatArrayOf(1.46f, 1.10f, 0.78f); pitch = floatArrayOf(345f, 260f, 184f)
        }
        return Spot(W / 2 + (col - 2) * pitch[row], ys[row], ks[row], row, col)
    }

    /** One person: the audience comes 15% closer; two or three: 12%. The same in drawing and in taps. */
    fun zoom(count: Int) = when (count) {
        1 -> 1.15f // alone: a little closer still
        2, 3 -> 1.12f
        else -> 1f
    }

    /** The person under a tap ([point] in design units). */
    fun guestAt(point: Offset, framing: Framing, guests: List<Guest>): Guest? {
        val z = zoom(guests.size)
        val pivot = Offset(W / 2, framing.height)
        val p = pivot + (point - pivot) / z
        return guests.sortedBy { it.seat / 5 }.firstOrNull { g ->
            val s = spot(g.seat, framing, guests.size)
            Rect(s.x - 100f * s.k, s.y - 165f * s.k, s.x + 100f * s.k, s.y + 150f * s.k).contains(p)
        }
    }

    // ------------------------------------------------------------------------------------------------ shapes

    private fun path(d: String): Path = PathParser().parsePathString(d).toPath()
    private val SHIRT = path("M-93 145Q-94 77 -52 71L-19 61H19L52 71Q94 77 93 145Z")
    private val SEAT = path("M-110 215L-107 146Q-105 116 -79 113Q0 100 79 113Q105 116 107 146L110 215Z")
    private val PIPING = path("M-97 175L-96 145Q-93 125 -72 124Q0 114 72 124Q93 125 96 145L97 175")
    private val BUN = path("M-66 16Q-82 -72 0 -70Q84 -73 66 16L49 -21Q2 -13 -39 -38Z")
    private val SPIKY = path("M-67 11Q-83 -47 -43 -59L-57 -74L-9 -66Q28 -91 66 -71L51 -58Q84 -47 66 10L43 -34L35 -20L21 -33Q-5 -9 -48 -14L-40 -29Z")
    private val SHORT = path("M-66 9Q-77 -67 -38 -66Q-20 -87 17 -72Q45 -81 59 -55Q77 -41 65 9L49 -25Q12 -42 -36 -28L-48 -34Z")
    private val BEARD = path("M-61 24Q-51 47 -25 44Q0 35 25 44Q51 47 61 24Q53 70 0 70Q-53 70 -61 24")
    private val PONY = path("M-65 15Q-81 -81 7 -71Q80 -66 66 17L38 -36Q5 -6 -48 -12Z")
    private val BEANIE = path("M-68 9Q-88 -72 4 -77Q83 -76 67 16L49 -19H-50Z")
    private val KNOT = path("M-68 14Q-75 -77 0 -66Q81 -65 66 15Q46 -30 0 -43Q-33 -17 -54 -23Z")
    private val ARM = path("M65 95Q103 70 105 -8")
    private val SLEEVE = path("M61 99L94 59")
    private val THUMB = path("M99 -6l-12 -13")
    private val HEART = path("M15 2C-18 -24 13 -29 15 -17C23 -32 49 -18 15 2")
    private val CROWN = path("M-57 -145l10 8 6 -11 6 11 10 -8 -4 23h-24Z")
    private val SMILE = path("M-11 34Q0 43 11 34")
    private val BROW_L = path("M-35 -8q9 -5 18 -1")
    private val BROW_R = path("M17 -8q9 -5 18 -1")
    private val HAPPY_L = path("M-34 12q8 -11 16 0")
    private val HAPPY_R = path("M18 12q8 -11 16 0")
    private val SHINE = listOf(path("M-41 -45q9 -10 24 -11"), path("M-14 -45q9 -10 24 -11"), path("M13 -45q9 -10 24 -11"))
    private val CURTAIN = (0 until 7).map { i -> path("M${26 * i} 0h26l-150 550h-55Z") to path("M${26 * i + 22} 0l-152 550") }
    private val BEAM = path("M150 0H930L1200 770H-120Z")
    /** The design's curls: circles round the crown of the head, every 22.5 degrees. */
    private val RING = (0..8).map { i -> val t = PI * i / 8; Offset((-58 * cos(t)).toFloat(), (-44 * sin(t)).toFloat()) }
    private val DUST = run {
        val r = java.util.Random(42)
        List(66) { Offset(130f + r.nextFloat() * 840f, r.nextFloat() * 280f) }
    }

    private val SKIN_INNER = Color(0xFF773129)
    private val INK = Color(0xFF050607)
    private val PAPER = Color(0xFFF6F8FB)
    private val GOLD = Color(0xFFFFC94A)
    private val MOUTH = Color(0xFF501E28)
    private val BLUSH = Color(0xFFE74346)

    private fun vertical(top: Float, bottom: Float, vararg stops: Pair<Float, Color>) =
        Brush.verticalGradient(colorStops = stops, startY = top, endY = bottom)

    /** The film's light on a shape: [FilmLight.a] at the top, gone by halfway (the design's "light"), x [strength]. */
    private fun lightOn(top: Float, bottom: Float, l: FilmLight, strength: Float) = vertical(
        top, bottom,
        0f to l.a.copy(alpha = (0.77f * l.k * strength).coerceIn(0f, 1f)),
        0.5f to l.a.copy(alpha = (0.06f * l.k * strength).coerceIn(0f, 1f)),
        1f to l.b.copy(alpha = 0f),
    )

    private fun cloth(top: Float, bottom: Float) = vertical(top, bottom, 0f to Color.White.copy(alpha = 0.18f), 0.5f to Color.White.copy(alpha = 0f), 1f to Color(0xFF090819).copy(alpha = 0.6f))

    private fun DrawScope.ellipse(cx: Float, cy: Float, rx: Float, ry: Float, color: Color, alpha: Float = 1f) =
        drawOval(color, Offset(cx - rx, cy - ry), Size(2 * rx, 2 * ry), alpha = alpha.coerceIn(0f, 1f))

    private fun DrawScope.ellipse(cx: Float, cy: Float, rx: Float, ry: Float, brush: Brush, alpha: Float = 1f) =
        drawOval(brush, Offset(cx - rx, cy - ry), Size(2 * rx, 2 * ry), alpha = alpha.coerceIn(0f, 1f))

    private fun DrawScope.round(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, alpha: Float = 1f) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r), alpha = alpha.coerceIn(0f, 1f))

    private fun DrawScope.round(x: Float, y: Float, w: Float, h: Float, r: Float, brush: Brush, alpha: Float = 1f) =
        drawRoundRect(brush, Offset(x, y), Size(w, h), CornerRadius(r), alpha = alpha.coerceIn(0f, 1f))

    private fun DrawScope.line(p: Path, color: Color, width: Float, alpha: Float = 1f) =
        drawPath(p, color, alpha = alpha.coerceIn(0f, 1f), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))

    /** An elliptical radial glow (SVG's radialGradient on an ellipse). */
    private fun DrawScope.glow(
        cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float, vararg stops: Pair<Float, Color>,
        blend: androidx.compose.ui.graphics.BlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    ) {
        if (alpha <= 0.003f) return
        withTransform({ translate(cx, cy); scale(1f, ry / rx, Offset.Zero) }) {
            drawCircle(Brush.radialGradient(colorStops = stops, center = Offset.Zero, radius = rx), rx, Offset.Zero, alpha = alpha.coerceIn(0f, 1f), blendMode = blend)
        }
    }

    // ------------------------------------------------------------------------------------------------ the room

    /**
     * Everything: the room, the rows far to near (each person before their own seat back), then popcorn and floating
     * reactions, then name tags and speech bubbles. In design units: the caller scales to the screen.
     */
    fun DrawScope.drawRoom(
        framing: Framing, guests: List<Guest>, light: FilmLight, now: Long, text: TextMeasurer,
        throws: List<Throw> = emptyList(),
        /** Popcorn in hand: friends are outlined to be picked, [pick] (an id) brightest. */
        picking: Boolean = false,
        pick: String? = null,
        /** Idle motion (breathing, gestures); null: still. */
        idle: RoomIdle? = null,
        /** 4D lighting's pulse (Expressive idle motion flinches on a big hit). */
        pulse: Float = 0f,
        /** The system's animations are off: no body motion (reactions, chat and status still show). */
        reducedMotion: Boolean = false,
    ) {
        val h = framing.height
        val l = light
        val kw = 0.22f + 0.78f * l.k
        // The walls: the picture's sides at the top, falling into the dark.
        drawRect(INK, Offset.Zero, Size(W, h))
        // Walls take about a fifth of the film's colour, so a pale picture doesn't turn them grey.
        drawRect(vertical(0f, h, 0f to l.b.copy(alpha = 0.26f * kw), 0.45f to Color(0xFF1A1322), 1f to Color(0xFF080811)), Offset.Zero, Size(W, h))
        drawCarpet(h)
        // The light from the screen above: a soft spill, then each stretch of the picture's bottom edge shining down
        // from the hinge in its own colour (tall beams that blend with their neighbours), brightest at the top.
        glow(540f, -100f, 960f, h * 0.72f, (0.4f - 0.12f * l.pale) * l.k, 0f to l.a, 0.5f to l.b.copy(alpha = 0.3f), 1f to l.b.copy(alpha = 0f))
        val edge = l.edge.ifEmpty { listOf(l.b, l.a, l.a, l.a, l.b) }
        val n = edge.size
        edge.forEachIndexed { i, c ->
            glow(
                (i + 0.5f) * W / n, -60f, 2.1f * W / n, h * 0.78f, 0.6f * l.k,
                0f to c, 0.4f to c.copy(alpha = 0.38f), 0.75f to c.copy(alpha = 0.1f), 1f to c.copy(alpha = 0f),
                blend = androidx.compose.ui.graphics.BlendMode.Screen,
            )
        }
        glow(540f, -100f, 710f, 240f, (0.7f - 0.3f * l.pale) * l.k, 0f to l.a.copy(alpha = 0.9f), 1f to l.a.copy(alpha = 0f))
        // Curtains and aisle lights down both walls.
        for (side in 0..1) {
            withTransform({ if (side == 1) { translate(W, 0f); scale(-1f, 1f, Offset.Zero) } }) {
                val drape = vertical(0f, 550f, 0f to l.b.copy(alpha = 0.25f * kw), 1f to Color(0xFF080610).copy(alpha = 0.8f))
                CURTAIN.forEach { (strip, fold) ->
                    drawPath(strip, drape)
                    line(fold, Color(0x55050607), 6f)
                }
                val aisle = 0.08f + 0.92f * l.k
                for (i in 0 until 10) {
                    val x = 133f - 15f * i; val y = 56f + 49f * i
                    glow(x, y, 65f, 34f, aisle, 0f to l.a, 0.5f to l.b.copy(alpha = 0.42f), 1f to l.b.copy(alpha = 0f))
                    round(x - 22f, y - 6f, 44f, 12f, 6f, Color(0xFF06050B), alpha = 0.9f) // the lamp sits in a dark slot
                    round(x - 18f, y - 3f, 36f, 6f, 3f, lerp(Color(0xFFFFB458), l.a, 0.6f), alpha = 0.3f + 0.7f * aisle)
                }
            }
        }
        // A little of it back up off the floor (about 6%).
        glow(540f, h + 60f, 760f, 240f, 0.06f * l.k, 0f to l.a, 1f to l.a.copy(alpha = 0f))
        // The projector's beam, and dust drifting in it.
        drawPath(BEAM, vertical(0f, 770f, 0f to l.a.copy(alpha = (0.22f * l.k).coerceIn(0f, 1f)), 1f to l.b.copy(alpha = 0f)))
        if (l.k > 0.02f) {
            val drift = (now % 40_000L) / 40_000f
            DUST.forEachIndexed { i, d ->
                val y = (d.y + drift * 280f * (0.6f + (i % 5) * 0.1f)) % 280f
                ellipse(d.x + 6f * sin(now / 2_400f + i), y, 1.7f, 1.7f, PAPER, alpha = 0.35f * l.k)
            }
        }

        // The audience, far row first.
        val z = zoom(guests.size)
        val bySeat = guests.associateBy { it.seat }
        if (!reducedMotion) idle?.update(guests, now, pulse)
        // Popcorn: the thrower's arm swings towards the target; the target ducks as the first kernels land.
        val throwSide = HashMap<Int, Int>()
        val duck = HashMap<Int, Float>()
        throws.forEach { t ->
            val age = now - t.at
            if (age in 0L..520L) throwSide[t.from] = throwSideOf(t, framing, guests.size)
            if (age in 940L..1_240L) {
                val d = if (age < 1_040L) (age - 940L) / 100f else 1f - (age - 1_040L) / 200f
                duck[t.to] = max(duck[t.to] ?: 0f, 9f * sin(PI / 2 * d.coerceIn(0f, 1f)).toFloat())
            }
        }
        val solo = guests.size == 1
        withTransform({ scale(z, z, Offset(W / 2, h)) }) {
            for (row in 2 downTo 0) {
                val rowEmpty = (0 until 5).none { bySeat.containsKey(row * 5 + it) }
                val seatAlpha = if (rowEmpty) (if (solo) 0.45f else 0.64f) else 1f
                // The row's shadows on the floor first, then its people and seats.
                for (col in 0 until 5) {
                    val s = spot(row * 5 + col, framing, guests.size)
                    withTransform({ translate(s.x, s.y + s.seatDy * s.k); scale(s.k, s.k, Offset.Zero) }) {
                        glow(0f, 208f, 123f, 18f, seatAlpha, 0f to Color.Black.copy(alpha = 0.34f), 1f to Color.Black.copy(alpha = 0f))
                    }
                }
                for (col in 0 until 5) {
                    val index = row * 5 + col
                    val s = spot(index, framing, guests.size)
                    val g = bySeat[index]
                    withTransform({ translate(s.x, s.y); scale(s.k, s.k, Offset.Zero) }) {
                        var pose = IdlePose.NONE
                        if (g != null) {
                            val m = if (reducedMotion) Motion() else Motion.of(g, now, throwSide[index] ?: 1, duck[index] ?: 0f)
                            pose = if (reducedMotion) IdlePose.NONE else idle?.pose(g, now, m.active) ?: IdlePose.NONE
                            drawPerson(g, l, m, pose, if (picking && !g.me) (if (g.id == pick) 1f else 0.3f) else 0f)
                        }
                        translate(0f, s.seatDy) {
                            drawSeat(l, seatAlpha)
                            if (g != null && g.me && solo) drawProps(l, pose)
                        }
                    }
                }
            }
            // Particles, then the tags and bubbles above everything.
            throws.forEach { drawPopcorn(it, framing, guests.size, now) }
            guests.forEach { g -> drawFloaters(g, spot(g.seat, framing, guests.size), now, text) }
            guests.sortedBy { -(it.seat / 5) }.forEach { g -> drawTag(g, spot(g.seat, framing, guests.size), now, text) }
            guests.forEach { g -> drawBubble(g, spot(g.seat, framing, guests.size), now, text) }
        }
    }

    /** A cinema seat: a padded back tinted by the room's light, piping, and cup holders on its seams. */
    fun DrawScope.drawSeat(l: FilmLight, alpha: Float = 1f) {
        // The design's stops: #A13D46 → #140E17 at sunset, #505581 → #090A12 by the ocean: the walls' colour, muted.
        val lit = lerp(lerp(l.b, Color(0xFF7A7484), 0.3f), Color.Black, 0.15f)
        val top = lerp(Color(0xFF4A2630), lit, (0.35f + 0.65f * l.k).coerceIn(0f, 1f))
        drawPath(
            SEAT,
            vertical(106f, 215f, 0f to top, 0.333f to lerp(top, Color(0xFF1C0F22), 0.45f), 0.667f to lerp(top, Color(0xFF120C1A), 0.72f), 1f to lerp(top, Color(0xFF0A0A12), 0.9f)),
            alpha = alpha,
        )
        drawPath(SEAT, lightOn(106f, 215f, l, 1f), alpha = 0.45f * alpha) // its top edge: about 35%
        line(PIPING, Color(0xFF160D21), 3f, alpha)
        for (side in listOf(-1f, 1f)) {
            val cx = 111f * side
            round(cx - 16f, 154f, 32f, 70f, 13f, Color(0xFF171320), alpha)
            // The armrest's upper lip catches the light (2 px).
            round(cx - 13f, 155f, 26f, 2f, 1f, lerp(Color(0xFF6A5F78), l.a, 0.5f), (0.25f + 0.5f * l.k) * alpha)
            ellipse(cx, 159f, 16f, 10f, Color(0xFF494050), alpha)
            // The cup holder's inner bevel (2 px), then its dark well.
            drawOval(Color(0xFF6E6478), Offset(cx - 14f, 152f), Size(28f, 14f), alpha = 0.7f * alpha, style = Stroke(2f))
            ellipse(cx, 159f, 12f, 7f, INK, alpha)
        }
    }

    // ------------------------------------------------------------------------------------------------ people

    private fun DrawScope.drawPerson(g: Guest, l: FilmLight, a: Motion, pose: IdlePose, outlined: Float) {
        val alpha = if (g.status == GuestStatus.Away) 0.38f else 1f
        withTransform({
            translate(a.dx + pose.dx, a.dy + pose.dy)
            scale(a.scale, a.scale, Offset(0f, 145f))
        }) {
            if (outlined > 0f) drawOval(GOLD, Offset(-88f, -100f), Size(176f, 186f), alpha = outlined, style = Stroke(if (outlined >= 1f) 9f else 5f))
            // A reaction or throw moves the arms; else an idle gesture may (one arm, or both for a stretch).
            if (a.active) drawAvatar(g.look, front = false, light = l, alpha = alpha, arms = a.arms, armSpread = a.spread, throwSide = a.throwSide, headTilt = pose.tilt)
            else if (pose.side != 0) drawAvatar(g.look, front = false, light = l, alpha = alpha, armSpread = pose.up, throwSide = pose.side, headTilt = pose.tilt, handWave = pose.wave)
            else drawAvatar(g.look, front = false, light = l, alpha = alpha, arms = pose.both, armSpread = if (pose.both > 0f) 1f else 0f, headTilt = pose.tilt)
        }
    }

    /** Which way a throw goes, for both the arm and the kernels: towards the target's seat. */
    fun throwSideOf(t: Throw, framing: Framing, count: Int): Int {
        val a = spot(t.from, framing, count)
        val b = spot(t.to, framing, count)
        return if (b.x < a.x) -1 else 1
    }

    /** Alone: a popcorn tub on the left armrest, a drink on the right, lifted when an idle gesture reaches for them. */
    private fun DrawScope.drawProps(l: FilmLight, pose: IdlePose) {
        val lit = (0.35f + 0.65f * l.k).coerceIn(0f, 1f)
        // The tub: 46 x 52, red and white stripes, popcorn heaped on top.
        val tubLift = if (pose.prop == -1) pose.propLift else 0f
        withTransform({ translate(-111f + 24f * tubLift, 159f - 64f * tubLift) }) {
            val tub = Path().apply { moveTo(-23f, -46f); lineTo(23f, -46f); lineTo(18f, 0f); lineTo(-18f, 0f); close() }
            drawPath(tub, Color(0xFFF4EEE6))
            for (i in 0 until 3) {
                val x = -17f + i * 13f
                drawPath(Path().apply { moveTo(x - 3f, -46f); lineTo(x + 4f, -46f); lineTo(x + 3f, 0f); lineTo(x - 2f, 0f); close() }, Color(0xFFD23B3B))
            }
            listOf(-14f to -50f, -3f to -54f, 9f to -51f, 17f to -47f, -19f to -46f, 3f to -47f).forEach { (x, y) -> ellipse(x, y, 7f, 6f, Color(0xFFFFE9A8)) }
            drawPath(tub, vertical(-52f, 0f, 0f to lerp(Color.White, l.a, 0.5f).copy(alpha = 0.3f * lit), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)))
        }
        // The drink: 30 x 54, a lid and a straw; tipped while sipping.
        val cupLift = if (pose.prop == 1) pose.propLift else 0f
        withTransform({ translate(111f - 24f * cupLift, 159f - 60f * cupLift); rotate(-pose.propTilt * if (pose.prop == 1) 1f else 0f, Offset(0f, -27f)) }) {
            line(Path().apply { moveTo(4f, -54f); lineTo(9f, -68f) }, Color(0xFFE94B6A), 4f)
            drawPath(Path().apply { moveTo(-15f, -50f); lineTo(15f, -50f); lineTo(12f, 0f); lineTo(-12f, 0f); close() }, Color(0xFF3B6FD8))
            round(-17f, -54f, 34f, 6f, 3f, Color(0xFFE8ECF2))
            drawPath(
                Path().apply { moveTo(-15f, -50f); lineTo(15f, -50f); lineTo(12f, 0f); lineTo(-12f, 0f); close() },
                vertical(-54f, 0f, 0f to lerp(Color.White, l.a, 0.5f).copy(alpha = 0.28f * lit), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)),
            )
        }
    }

    private val carpet = HashMap<Int, Path>()

    /** The floor: a dark carpet (#100E19) with a faint staggered dot weave (3 x 2 at 24 x 16, #705169 at 6%), fading out towards the far row. */
    private fun DrawScope.drawCarpet(h: Float) {
        val top = h * 0.3f
        drawRect(vertical(top, h, 0f to Color(0x00100E19), 0.35f to Color(0xFF100E19), 1f to Color(0xFF100E19)), Offset(0f, top), Size(W, h - top))
        val dots = carpet.getOrPut(h.toInt()) {
            Path().apply {
                var y = top; var odd = false
                while (y < h) {
                    var x = if (odd) 12f else 0f
                    while (x < W) { addRect(Rect(x, y, x + 3f, y + 2f)); x += 24f }
                    y += 16f; odd = !odd
                }
            }
        }
        drawPath(dots, vertical(top, h, 0f to Color(0x00705169), 1f to Color(0x0F705169)))
    }

    /** What a reaction does to someone's body right now. */
    private class Motion(
        val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f,
        /** 0 down (hidden behind the seat), 1 straight up. */
        val arms: Float = 0f, val spread: Float = 0f,
        /** Popcorn: the throwing arm (1 right, -1 left), 0 none. */
        val throwSide: Int = 0,
        /** A reaction or throw is playing (idle gestures wait). */
        val active: Boolean = false,
    ) {
        companion object {
            fun of(g: Guest, now: Long, side: Int = 1, duck: Float = 0f): Motion {
                val m = reaction(g, now, side)
                return if (duck > 0f) Motion(m.dx, m.dy + duck, m.scale, m.arms, m.spread, m.throwSide, true) else m
            }

            private fun reaction(g: Guest, now: Long, side: Int): Motion {
                var arrive = 1f
                if (g.arrivedAt > 0L) arrive = ((now - g.arrivedAt) / 420f).coerceIn(0f, 1f)
                val pop = if (arrive < 1f) 0.6f + 0.4f * easeOutBack(arrive) else 1f
                val t = (now - g.reactedAt).toFloat()
                val throwT = (now - g.throwAt).toFloat()
                if (g.reaction == null || g.reactedAt == 0L || t < 0f || t > 1_100f) {
                    return if (g.throwAt > 0L && throwT in 0f..520f) Motion(scale = pop, throwSide = side, spread = sin(PI * throwT / 520f).toFloat(), active = true)
                    else Motion(scale = pop, dy = (1f - arrive) * 30f, active = arrive < 1f)
                }
                return act(when (g.reaction) {
                    // Laugh: three shakes in 600 ms.
                    "😂" -> if (t < 600f) Motion(dx = 7f * sin(2 * PI * 3 * t / 600f).toFloat(), dy = -4f * abs(sin(2 * PI * 3 * t / 600f)).toFloat()) else Motion()
                    // Wow: leans back, towards you, for 420 ms.
                    "😮" -> { val e = bell(t, 420f); Motion(dy = 10f * e, scale = 1f + 0.05f * e) }
                    // Cry: the head drops 14 px.
                    "😭" -> Motion(dy = 14f * bell(t, 750f, hold = 0.6f))
                    // Clap: arms half up, hands meeting twice in 620 ms.
                    "👏" -> if (t < 620f) Motion(arms = 0.55f, spread = (0.5f + 0.5f * cos(2 * PI * 2 * t / 620f)).toFloat()) else Motion()
                    // Fire: arms up in 210 ms, held 420, down in 240.
                    "🔥" -> Motion(arms = when {
                        t < 210f -> easeOut(t / 210f)
                        t < 630f -> 1f
                        t < 870f -> 1f - easeOut((t - 630f) / 240f)
                        else -> 0f
                    }, spread = 1f)
                    else -> Motion()
                })
            }

            private fun act(m: Motion) = Motion(m.dx, m.dy, m.scale, m.arms, m.spread, m.throwSide, true)

            private fun bell(t: Float, d: Float, hold: Float = 0.3f): Float {
                if (t >= d) return 0f
                val p = t / d
                return when {
                    p < 0.25f -> easeOut(p / 0.25f)
                    p < 0.25f + hold -> 1f
                    else -> 1f - easeOut(((p - 0.25f - hold) / (0.75f - hold)).coerceIn(0f, 1f))
                }
            }
        }
    }

    /**
     * One of the characters at its own origin (the centre of the head, 130 x 121 plus ears and hair): from behind for
     * the theater, from the front for My look. [light] null: no film light (only the fabric's shading).
     */
    fun DrawScope.drawAvatar(
        look: TheaterLook, front: Boolean, light: FilmLight?, alpha: Float = 1f,
        arms: Float = 0f, armSpread: Float = 0f, throwSide: Int = 0,
        /** The head turned about the neck (0, 62), degrees. */
        headTilt: Float = 0f,
        /** The raised hand rocking (a wave), degrees. */
        handWave: Float = 0f,
    ) {
        val hair = look.hairTint
        val skin = look.skinColor
        val shirt = look.topColor
        val style = look.style
        val l = if (front) null else light

        // Behind the body: long hair, ponytails, raised arms.
        withTransform({ rotate(headTilt, Offset(0f, 62f)) }) {
            when (style) {
                HairStyle.Curls -> ellipse(0f, 8f, 78f, 84f, hair, alpha)
                HairStyle.Ponytail -> ellipse(50f, 39f, 36f, 78f, hair, alpha)
                else -> Unit
            }
        }
        if (arms > 0.01f || throwSide != 0) {
            for (side in listOf(-1, 1)) {
                val up = if (throwSide != 0) (if (side == throwSide) armSpread else 0f) else arms
                if (up <= 0.01f) continue
                // 160 degrees: hand down behind the seat; 0: straight up as in the design. Clapping brings the hands in.
                val angle = 160f * (1f - up) - (if (throwSide == 0) (1f - armSpread) * 28f else 0f) + handWave
                withTransform({ if (side < 0) scale(-1f, 1f, Offset.Zero); rotate(angle, Offset(62f, 100f)) }) {
                    line(ARM, skin, 25f, alpha)
                    line(SLEEVE, shirt, 46f, alpha)
                    ellipse(107f, -15f, 17f, 22f, skin, alpha)
                    line(THUMB, skin, 9f, alpha)
                }
            }
        }

        // Shoulders, neck, ears, head.
        drawPath(SHIRT, shirt, alpha = alpha)
        drawPath(SHIRT, cloth(61f, 145f), alpha = alpha)
        if (l != null) drawPath(SHIRT, lightOn(61f, 145f, l, 0.72f), alpha = alpha) // shoulders: about 55%
        ellipse(0f, 76f, 43f, 17f, Color(0xFF0E0A23), 0.35f * alpha)
        round(-21f, 32f, 42f, 49f, 15f, skin, alpha)
        withTransform({ rotate(headTilt, Offset(0f, 62f)) }) { drawHead(look, front, l, hair, skin, shirt, style, alpha) }
    }

    private fun DrawScope.drawHead(look: TheaterLook, front: Boolean, l: FilmLight?, hair: Color, skin: Color, shirt: Color, style: HairStyle, alpha: Float) {
        for (side in listOf(-1f, 1f)) {
            ellipse(63f * side, 13f, 15f, 20f, skin, alpha)
            ellipse(66f * side, 14f, 6f, 10f, SKIN_INNER, 0.38f * alpha)
        }
        round(-65f, -55f, 130f, 121f, 52f, skin, alpha)

        if (front) drawFace(look, hair, alpha)
        else {
            // The back of the head is hair, shaded towards the neck.
            round(-67f, -59f, 134f, 112f, 46f, hair, alpha)
            round(-67f, -59f, 134f, 112f, 46f, vertical(-59f, 53f, 0f to Color(0xFF090714).copy(alpha = 0f), 1f to Color(0xFF080611).copy(alpha = 0.65f)), alpha)
        }

        fun fill(p: Path, top: Float, bottom: Float) {
            drawPath(p, hair, alpha = alpha)
            if (l != null) drawPath(p, lightOn(top, bottom, l, 1f), alpha = alpha) else drawPath(p, cloth(top, bottom), alpha = alpha)
        }
        fun blob(cx: Float, cy: Float, rx: Float, ry: Float) {
            ellipse(cx, cy, rx, ry, hair, alpha)
            if (l != null) ellipse(cx, cy, rx, ry, lightOn(cy - ry, cy + ry, l, 1f), alpha) else ellipse(cx, cy, rx, ry, cloth(cy - ry, cy + ry), alpha)
        }
        fun shine() = SHINE.forEach { line(it, Color(0x26F6F8FB), 4f, alpha) }

        when (style) {
            HairStyle.Bun -> { blob(0f, -72f, 36f, 33f); round(-29f, -58f, 58f, 16f, 8f, shirt, alpha); fill(BUN, -73f, 16f); shine() }
            HairStyle.Spiky -> { fill(SPIKY, -82f, 11f); shine() }
            HairStyle.Curls -> { RING.forEach { blob(it.x, it.y - 13f, 29f, 29f) }; ellipse(0f, -43f, 51f, 26f, hair, alpha) }
            HairStyle.Beard, HairStyle.Short -> { fill(SHORT, -80f, 9f); shine() }
            HairStyle.Coils -> { RING.forEach { blob(it.x, it.y - 25f, 21f, 21f) }; ellipse(0f, -43f, 51f, 26f, hair, alpha) }
            HairStyle.Ponytail -> { blob(33f, -72f, 36f, 33f); round(4f, -58f, 58f, 16f, 8f, shirt, alpha); fill(PONY, -78f, 17f); shine() }
            HairStyle.Beanie -> {
                fill(BEANIE, -77f, 16f)
                round(-76f, -50f, 152f, 34f, 14f, lerp(hair, Color.White, 0.22f), alpha)
                ellipse(0f, -84f, 19f, 19f, shirt, alpha)
            }
            HairStyle.TopKnot -> {
                blob(0f, -72f, 36f, 33f); round(-29f, -58f, 58f, 16f, 8f, shirt, alpha); fill(KNOT, -70f, 15f); shine()
                if (!front) ellipse(0f, 46f, 22f, 57f, hair, alpha)
            }
        }
    }

    private fun DrawScope.drawFace(look: TheaterLook, hair: Color, alpha: Float) {
        val eyes = look.eyeStyle
        for (side in listOf(-1f, 1f)) {
            when (eyes) {
                EyeStyle.Happy -> line(if (side < 0) HAPPY_L else HAPPY_R, INK, 5f, alpha)
                EyeStyle.Small -> ellipse(26f * side, 10f, 5f, 5f, INK, alpha)
                EyeStyle.Bold -> {
                    ellipse(26f * side, 11f, 9f, 7f, INK, alpha)
                    drawLine(hair, Offset(37f * side, -9f), Offset(15f * side, -2f), 6f, StrokeCap.Round, alpha = alpha)
                }
                EyeStyle.Dots, EyeStyle.Glasses -> {
                    ellipse(26f * side, 9f, 7f, 10f, INK, alpha)
                    ellipse(26f * side + 2f, 6f, 2f, 2f, PAPER, alpha)
                }
            }
            if (eyes != EyeStyle.Bold) line(if (side < 0) BROW_L else BROW_R, hair, 5f, alpha)
            ellipse(38.48f * side, 26f, 11f, 5f, BLUSH, 0.34f * alpha)
            if (eyes == EyeStyle.Glasses) drawOval(INK, Offset(26f * side - 21f, -10f), Size(42f, 38f), alpha = alpha, style = Stroke(4f))
        }
        if (eyes == EyeStyle.Glasses) drawLine(INK, Offset(-5f, 7f), Offset(5f, 7f), 4f, StrokeCap.Round, alpha = alpha)
        if (look.style == HairStyle.Beard) drawPath(BEARD, hair, alpha = alpha)
        line(SMILE, MOUTH, 4f, alpha)
    }

    // ------------------------------------------------------------------------------------------------ over the audience

    /** Popcorn: a stream of pieces arcing from the thrower to their friend over 780 ms, 32 ms apart. */
    private fun DrawScope.drawPopcorn(t: Throw, framing: Framing, count: Int, now: Long) {
        val a = spot(t.from, framing, count); val b = spot(t.to, framing, count)
        val dir = if (b.x >= a.x) 1f else -1f
        val start = Offset(a.x + 80f * a.k * dir, a.y - 30f * a.k)
        val end = Offset(b.x - 81f * b.k * dir, b.y - 78f * b.k)
        val lift = min(430f, 0.62f * abs(end.x - start.x) + 140f)
        for (i in 0 until 12) {
            val p = (now - t.at - i * 32L) / 780f
            if (p < 0f || p > 1f) continue
            val c = Offset(start.x + (end.x - start.x) * p, start.y + (end.y - start.y) * p - lift * sin(PI * p).toFloat())
            val fade = if (p > 0.9f) (1f - p) / 0.1f else 1f
            ellipse(c.x, c.y - 7f, 8f, 8f, Color(0xFFFFF0AF), fade)
            ellipse(c.x - 6f, c.y + 1f, 8f, 8f, Color(0xFFFFF0AF), fade)
            ellipse(c.x + 7f, c.y + 1f, 8f, 8f, Color(0xFFFFF0AF), fade)
        }
    }

    private fun tagTop(s: Spot) = s.y + s.k * (-3f + s.tagScale * -159f)

    /** The reaction floating up (100 px over 950 ms, fading in the last 240), hearts and tears. */
    private fun DrawScope.drawFloaters(g: Guest, s: Spot, now: Long, text: TextMeasurer) {
        val emoji = g.reaction ?: return
        val t = (now - g.reactedAt).toFloat()
        if (g.reactedAt == 0L || t < 0f || t > 950f) return
        val alpha = if (t > 710f) (950f - t) / 240f else (t / 90f).coerceAtMost(1f)
        val y = tagTop(s) - 52f - 100f * (t / 950f)
        val m = text.measure(emoji, TextStyle(fontSize = (81f / (density * fontScale)).sp))
        drawText(m, topLeft = Offset(s.x - m.size.width / 2f, y - m.size.height / 2f), alpha = alpha.coerceIn(0f, 1f))
        when (emoji) {
            "😍" -> for (i in 0 until 3) {
                val p = (t - i * 300f) / 600f
                if (p !in 0f..1f) continue
                withTransform({ translate(s.x + (i - 1) * 46f * s.k, s.y - 60f * s.k - 140f * p); scale(1.3f * s.k, 1.3f * s.k, Offset.Zero); translate(-15f, 11f) }) {
                    drawPath(HEART, Color(0xFFEF2851), alpha = 1f - p)
                }
            }
            "😭" -> if (t < 750f) for (side in listOf(-1f, 1f)) {
                val p = t / 750f
                ellipse(s.x + 58f * side * s.k, s.y + (10f + 70f * p) * s.k, 6f * s.k, 9f * s.k, Color(0xFF4FC9FF), 1f - p)
            }
            else -> Unit
        }
    }

    /** The name tag: "You" in gold, a crown for the host, a spinner while they wait, faded "· Away". */
    private fun DrawScope.drawTag(g: Guest, s: Spot, now: Long, text: TextMeasurer) {
        val away = g.status == GuestStatus.Away
        val label = if (g.me) "You" else if (away) "${g.name} · Away" else g.name
        val fontPx = if (away) 33f else 34f
        val color = if (g.me) INK else if (away) Color(0xFFA9B2BD) else PAPER
        val m = text.measure(label.take(18), TextStyle(fontSize = (fontPx / (density * fontScale)).sp, fontWeight = FontWeight.Bold, color = color), maxLines = 1)
        val icon = if (g.host || g.status == GuestStatus.Waiting) 40f else 0f
        val w = m.size.width + 44f + icon
        withTransform({ translate(s.x, s.y); scale(s.k, s.k, Offset.Zero); translate(0f, -3f); scale(s.tagScale, s.tagScale, Offset.Zero) }) {
            val left = -w / 2f
            if (g.me) round(left, -159f, w, 52f, 26f, GOLD)
            else {
                round(left, -159f, w, 52f, 26f, Color(0xFF090A14))
                drawRoundRect(Color(0x40FFFFFF), Offset(left, -159f), Size(w, 52f), CornerRadius(26f), style = Stroke(2f))
            }
            if (g.host) translate(left + 12f + 57f, 0f) { drawPath(CROWN, GOLD) }
            else if (g.status == GuestStatus.Waiting) {
                val angle = (now % 900L) / 900f * 360f
                rotate(angle, Offset(left + 34f, -133f)) {
                    drawArc(GOLD, 0f, 270f, false, Offset(left + 22f, -145f), Size(24f, 24f), style = Stroke(5f, cap = StrokeCap.Round))
                }
            }
            drawText(m, topLeft = Offset(left + 22f + icon, -133f - m.size.height / 2f))
        }
    }

    /** Their chat message over their tag for five seconds: dark 42 px on white, the tail pointing at them. */
    private fun DrawScope.drawBubble(g: Guest, s: Spot, now: Long, text: TextMeasurer) {
        val body = g.bubble ?: return
        val t = now - g.bubbleAt
        if (g.bubbleAt == 0L || t !in 0L..5_000L) return
        val alpha = when { t < 160L -> t / 160f; t > 4_760L -> (5_000L - t) / 240f; else -> 1f }
        val m = text.measure(
            body.take(42), TextStyle(fontSize = (42f / (density * fontScale)).sp, fontWeight = FontWeight.Bold, color = INK),
            constraints = Constraints(maxWidth = 640), maxLines = 2,
        )
        val w = m.size.width + 90f
        val h = max(93f, m.size.height + 40f)
        val bottom = tagTop(s) - 41f
        val left = (s.x + 75f - w).coerceIn(16f, W - 16f - w)
        val top = max(8f, bottom - h)
        round(left, top, w, h, 38f, PAPER, alpha)
        val tailX = (s.x - 26f).coerceIn(left + 40f, left + w - 60f)
        drawPath(Path().apply { moveTo(tailX, top + h - 8f); relativeLineTo(40f, 31f); relativeLineTo(-5f, -36f); close() }, PAPER, alpha = alpha)
        drawText(m, topLeft = Offset(left + 45f, top + (h - m.size.height) / 2f), alpha = alpha)
    }

    /** The banner along the top: "Dre paused" with gold pause bars, or what just happened. */
    fun DrawScope.drawBanner(line: String, paused: Boolean, shownFor: Long, text: TextMeasurer) {
        val alpha = (shownFor / 160f).coerceIn(0f, 1f)
        val m = text.measure(line, TextStyle(fontSize = (43f / (density * fontScale)).sp, fontWeight = FontWeight.Bold, color = PAPER), maxLines = 1)
        val icon = if (paused) 58f else 0f
        val w = min(W - 40f, max(392f, m.size.width + 96f + icon))
        val left = (W - w) / 2f
        round(left, 21f, w, 111f, 55f, INK, alpha)
        if (paused) {
            round(left + 48f, 55f, 12f, 42f, 4f, GOLD, alpha)
            round(left + 68f, 55f, 12f, 42f, 4f, GOLD, alpha)
        }
        drawText(m, topLeft = Offset(left + 48f + icon, 76f - m.size.height / 2f), alpha = alpha)
    }

    /** Paused, after the banner has gone: a small pause pill. */
    fun DrawScope.drawPausePill() {
        round(W / 2f - 50f, 26f, 100f, 70f, 35f, INK, 0.85f)
        round(W / 2f - 16f, 44f, 10f, 34f, 4f, GOLD)
        round(W / 2f + 6f, 44f, 10f, 34f, 4f, GOLD)
    }

    private fun easeOut(p: Float) = 1f - (1f - p) * (1f - p)
    private fun easeOutBack(p: Float): Float { val c = 1.7f; val q = p - 1f; return 1f + (c + 1f) * q * q * q + c * q * q }
}
