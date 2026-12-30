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
)

/**
 * The light in the room at one moment. [left] / [right] / [average]: the picture's colours (from Ambilight),
 * [brightness] / [pulse] 0..1, [house] 0..1 how far the house lights are up (paused), [filmOn] the film lights the room.
 */
data class RoomLight(val left: Color, val right: Color, val average: Color, val brightness: Float, val pulse: Float, val house: Float, val filmOn: Boolean)

/**
 * The watch-party theater, drawn: two rows of five seats, the screen, and the guests as Nuvio Thor's own characters.
 * Seen [front] (from the screen, looking at their faces) or from behind them (the screen ahead). The film's light falls on
 * everyone: faces and tops take its colours, from behind they are rim-lit outlines with shadows cast toward you, and it
 * all dims into film light when the movie plays and warms up when it's paused.
 */
object TheaterScene {
    const val SEATS = 10
    private val WARM = Color(1f, 0.9f, 0.76f)
    private val SEAT = Color(0xFF7A1F2B)
    private val WALL = Color(0xFF14121A)

    /** Where seat [index] is: centre x, the floor line under it, and its size (1 = nearest). */
    data class Spot(val x: Float, val base: Float, val scale: Float, val unit: Float)

    fun spot(index: Int, width: Float, height: Float, front: Boolean): Spot {
        val row = index / 5 // 0: near the screen, 1: further back
        var col = index % 5
        val near = if (front) row == 0 else row == 1 // nearer the camera
        if (front) col = 4 - col // looking back at the audience, their left is our right
        val scale = if (near) 1f else 0.74f
        val (from, to) = if (near) 0.1f to 0.9f else 0.19f to 0.81f
        val x = width * (from + (to - from) * col / 4f)
        val base = height * if (near) 0.96f else if (front) 0.6f else 0.66f
        val unit = min(width * 0.062f, height * 0.085f) * scale
        return Spot(x, base, scale, unit)
    }

    /** The seat under a tap, if any. */
    fun seatAt(point: Offset, width: Float, height: Float, front: Boolean): Int? {
        val order = drawOrder(front).reversed() // nearest first
        return order.firstOrNull { i ->
            val s = spot(i, width, height, front)
            Rect(s.x - 1.6f * s.unit, s.base - 5.2f * s.unit, s.x + 1.6f * s.unit, s.base).contains(point)
        }
    }

    private fun drawOrder(front: Boolean): List<Int> = if (front) (5 until 10) + (0 until 5) else (0 until 5) + (5 until 10)

    fun DrawScope.drawTheater(guests: List<Guest>, light: RoomLight, front: Boolean, now: Long, text: TextMeasurer) {
        val w = size.width
        val h = size.height
        val film = if (light.filmOn) (0.25f + 1.25f * light.brightness) * (1f - 0.55f * light.house) + light.pulse * 0.9f else 0f
        val ambient = if (light.filmOn) 0.12f + 0.68f * light.house else 0.75f
        fun lit(base: Color, filmColor: Color = light.average, amount: Float = film, extra: Float = 0f): Color {
            val a = ambient + extra
            return Color(
                (base.red * (a * WARM.red + filmColor.red * amount)).coerceIn(0f, 1f),
                (base.green * (a * WARM.green + filmColor.green * amount)).coerceIn(0f, 1f),
                (base.blue * (a * WARM.blue + filmColor.blue * amount)).coerceIn(0f, 1f),
            )
        }

        // ---- The room
        drawRect(lit(WALL, amount = film * 0.6f, extra = 0.1f))
        if (!front) {
            // The screen, with the picture's colours across it, and the beam it throws into the room.
            val screen = Rect(w * 0.1f, h * 0.05f, w * 0.9f, h * 0.36f)
            val glow = 0.35f + 0.65f * light.brightness
            val picture = if (light.filmOn && light.house < 0.98f) listOf(light.left, light.average, light.right).map { it.scaled(glow) } else listOf(Color(0xFF2A2A30), Color(0xFF33333A), Color(0xFF2A2A30))
            drawRect(
                Brush.radialGradient(listOf(light.average.copy(alpha = (0.45f * film).coerceIn(0f, 0.6f)), Color.Transparent), Offset(w / 2, screen.bottom), w * 0.75f),
            )
            drawRoundRect(Color.Black, Offset(screen.left - 6f, screen.top - 6f), Size(screen.width + 12f, screen.height + 12f), CornerRadius(8f))
            drawRect(Brush.horizontalGradient(picture, screen.left, screen.right), screen.topLeft, screen.size)
            drawRect(Color.White.copy(alpha = (light.pulse * 0.5f).coerceIn(0f, 0.5f)), screen.topLeft, screen.size)
            // Curtains at the sides.
            val curtain = lit(Color(0xFF5A0F1A), amount = film * 0.5f)
            drawRect(curtain, Offset(0f, 0f), Size(w * 0.08f, h * 0.42f))
            drawRect(curtain, Offset(w * 0.92f, 0f), Size(w * 0.08f, h * 0.42f))
        } else {
            // The back wall behind the audience, its exit signs, and the projector's beam over their heads.
            drawRect(Brush.verticalGradient(listOf(lit(Color(0xFF221C26), amount = film * 0.8f), lit(WALL, amount = film * 0.4f)), 0f, h * 0.5f), Offset.Zero, Size(w, h * 0.5f))
            drawRoundRect(Color(0xFF2BD46A).copy(alpha = 0.9f), Offset(w * 0.06f, h * 0.08f), Size(w * 0.07f, h * 0.035f), CornerRadius(3f))
            drawRoundRect(Color(0xFF2BD46A).copy(alpha = 0.9f), Offset(w * 0.87f, h * 0.08f), Size(w * 0.07f, h * 0.035f), CornerRadius(3f))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), light.average.copy(alpha = 0.4f), Color.Transparent), Offset(w / 2, h * 0.12f), w * 0.09f), w * 0.09f, Offset(w / 2, h * 0.12f))
        }
        // The floor.
        drawRect(lit(Color(0xFF1C1418), amount = film * 0.35f), Offset(0f, h * if (front) 0.5f else 0.42f), Size(w, h))

        val bySeat = guests.associateBy { it.seat }
        for (index in drawOrder(front)) {
            val s = spot(index, w, h, front)
            val guest = bySeat[index]
            if (front) drawFrontSeat(s, guest, light, film, ::lit, now, text) else drawBackSeat(s, guest, light, film, ::lit, now, text)
        }
    }

    // ------------------------------------------------------------------------------------------ from behind

    private fun DrawScope.drawBackSeat(s: Spot, g: Guest?, light: RoomLight, film: Float, lit: (Color, Color, Float, Float) -> Color, now: Long, text: TextMeasurer) {
        val u = s.unit
        val seatColor = lit(SEAT, light.average, film * 0.5f, 0f)
        if (g != null) {
            val pop = popScale(now, g.arrivedAt)
            val bounce = bounce(now, g.reactedAt) * u
            val headC = Offset(s.x, s.base - 4.1f * u * pop - bounce)
            val headR = u * pop
            // Shadow thrown toward us by the screen's light.
            val shadowAlpha = (0.15f + 0.4f * min(film, 1.2f) / 1.2f) * (1f - light.house * 0.6f)
            drawOval(Color.Black.copy(alpha = shadowAlpha.coerceIn(0f, 0.55f)), Offset(s.x - 1.5f * u, s.base - 0.2f * u), Size(3f * u, 1.1f * u))
            // In silhouette: the light is ahead of them.
            val back = 0.45f
            val top = lit(g.look.topColor, light.average, film * back, -0.04f)
            val hair = lit(g.look.hairTint, light.average, film * back, 0f)
            val skin = lit(g.look.skinColor, light.average, film * back, 0f)
            drawRoundRect(top, Offset(s.x - 1.2f * u * pop, s.base - 3.15f * u * pop - bounce), Size(2.4f * u * pop, 2.2f * u * pop), CornerRadius(0.9f * u))
            // Ears, then the back of the head.
            drawCircle(skin, 0.24f * headR, Offset(headC.x - 0.97f * headR, headC.y + 0.1f * headR))
            drawCircle(skin, 0.24f * headR, Offset(headC.x + 0.97f * headR, headC.y + 0.1f * headR))
            drawCircle(skin, headR, headC)
            drawHairBack(g.look, headC, headR, hair, lit(g.look.topColor, light.average, film * back, 0f))
            // Rim light: the picture's left edge on their left side, its right edge on their right.
            if (light.filmOn) {
                val rim = (0.25f + 0.75f * light.brightness + light.pulse).coerceIn(0f, 1f) * (1f - light.house * 0.8f)
                val stroke = Stroke(width = max(2f, 0.16f * u))
                val box = Size(2 * headR, 2 * headR)
                val corner = Offset(headC.x - headR, headC.y - headR)
                drawArc(light.left.vivid().copy(alpha = rim), 185f, 80f, false, corner, box, style = stroke)
                drawArc(light.right.vivid().copy(alpha = rim), 275f, 80f, false, corner, box, style = stroke)
                val sy = s.base - 3.15f * u * pop - bounce + 0.1f * u
                drawLine(light.left.vivid().copy(alpha = rim * 0.8f), Offset(s.x - 1.1f * u * pop, sy + 0.3f * u), Offset(s.x - 0.35f * u, sy), stroke.width)
                drawLine(light.right.vivid().copy(alpha = rim * 0.8f), Offset(s.x + 0.35f * u, sy), Offset(s.x + 1.1f * u * pop, sy + 0.3f * u), stroke.width)
            }
        }
        // The seat back, between us and them.
        drawRoundRect(seatColor, Offset(s.x - 1.45f * u, s.base - 2.25f * u), Size(2.9f * u, 2.25f * u), CornerRadius(0.5f * u))
        drawRoundRect(lit(SEAT, light.average, film * 1.1f, 0.05f), Offset(s.x - 1.45f * u, s.base - 2.25f * u), Size(2.9f * u, 0.22f * u), CornerRadius(0.4f * u))
        if (g != null) {
            nameTag(g, Offset(s.x, s.base - 5.55f * u - bounce(now, g.reactedAt) * u), s.scale, text)
            reaction(g, Offset(s.x, s.base - 6.3f * u), u, now, text)
        }
    }

    private fun DrawScope.drawHairBack(look: TheaterLook, c: Offset, r: Float, hair: Color, beanie: Color) {
        when (look.hair.mod(6)) {
            0 -> drawArc(hair, 160f, 220f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r)) // short
            1 -> { // spiky
                drawArc(hair, 160f, 220f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
                for (k in -2..2) spike(Offset(c.x + k * 0.4f * r, c.y - 0.85f * r + kotlin.math.abs(k) * 0.12f * r), 0.32f * r, 0.55f * r, hair)
            }
            2 -> { // long
                drawCircle(hair, r * 1.02f, c)
                drawRoundRect(hair, Offset(c.x - 1.02f * r, c.y), Size(2.04f * r, 1.55f * r), CornerRadius(0.5f * r))
            }
            3 -> { // bun
                drawArc(hair, 160f, 220f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
                drawCircle(hair, 0.42f * r, Offset(c.x, c.y - 1.05f * r))
            }
            4 -> for (k in 0 until 9) { // curly
                val a = PI * (0.95 + k * 0.137)
                drawCircle(hair, 0.42f * r, Offset(c.x + (0.78f * r * kotlin.math.cos(a)).toFloat(), c.y + (0.78f * r * sin(a)).toFloat()))
            }
            else -> { // beanie, in their top's colour
                drawArc(beanie, 175f, 190f, true, Offset(c.x - 1.04f * r, c.y - 1.06f * r), Size(2.08f * r, 2.08f * r))
                drawCircle(beanie, 0.22f * r, Offset(c.x, c.y - 1.08f * r))
            }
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

    private fun DrawScope.nameTag(g: Guest, bottomCentre: Offset, scale: Float, text: TextMeasurer) {
        val style = TextStyle(color = Color.White, fontSize = (11f + 3f * scale).sp, fontWeight = if (g.me) FontWeight.Bold else FontWeight.Medium)
        val label = text.measure(g.name, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (size.width * 0.22f).toInt().coerceAtLeast(1)))
        val padX = 8f * scale + 4f
        val tagW = label.size.width + 2 * padX
        val tagH = label.size.height + 6f
        val topLeft = Offset(bottomCentre.x - tagW / 2, bottomCentre.y - tagH)
        drawRoundRect(Color.Black.copy(alpha = 0.6f), topLeft, Size(tagW, tagH), CornerRadius(tagH / 2))
        if (g.me) drawRoundRect(g.look.topColor, topLeft, Size(tagW, tagH), CornerRadius(tagH / 2), style = Stroke(2.5f))
        drawText(label, topLeft = Offset(topLeft.x + padX, topLeft.y + 3f))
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
