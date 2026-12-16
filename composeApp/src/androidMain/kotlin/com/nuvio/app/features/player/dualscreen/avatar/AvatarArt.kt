package com.nuvio.app.features.player.dualscreen.avatar

// Shared with Nuvio TV Thor (com.nuvio.tv.thor.avatar): the same avatar art on both, so it looks the same everywhere.

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp

/** How the avatar looks right now: the studio and parties make them react. */
enum class AvatarMood { Idle, Happy, Wow, Sleepy }

internal object AvatarPalette {
    val skin = listOf(
        Color(0xFFF8E1D4), Color(0xFFF1CDB4), Color(0xFFE8B996), Color(0xFFDDA37E), Color(0xFFC99A6B),
        Color(0xFFB97F55), Color(0xFFA06A43), Color(0xFF7E4E31), Color(0xFF5E3923), Color(0xFF3E2618),
    )
    val eyes = listOf(
        Color(0xFF6B4226), Color(0xFF3B2416), Color(0xFF8E7340), Color(0xFF4C8C4A),
        Color(0xFF3D7BD9), Color(0xFF8A9AA8), Color(0xFFC98A1E), Color(0xFF8A5CC7),
    )
    val hair = listOf(
        Color(0xFF1C1A1A), Color(0xFF3B2418), Color(0xFF6A4428), Color(0xFF8C3B22), Color(0xFFC8622B), Color(0xFFE3C16F),
        Color(0xFFEDE6D3), Color(0xFF9C9C9C), Color(0xFF2F7FFF), Color(0xFFFF4FA3), Color(0xFF8B54E8), Color(0xFF5FE0B7),
    )
    val tops = listOf(
        Color(0xFF1E2A44), Color(0xFFC8283B), Color(0xFF2F5BD3), Color(0xFF2E6B3F), Color(0xFFE3B232), Color(0xFF3A3D44),
        Color(0xFFEDEDED), Color(0xFFF07A2B), Color(0xFFB39DEB), Color(0xFF1F9C9C), Color(0xFF7A2333), Color(0xFFFF5FA8),
    )
    val backdrops = listOf(
        Color(0xFF2B1B3D) to Color(0xFF0D0A14), Color(0xFFFF8A5B) to Color(0xFF6B2A6E), Color(0xFF2BC0E4) to Color(0xFF15306B),
        Color(0xFF55E6A5) to Color(0xFF1B2B5E), Color(0xFFFF3CAC) to Color(0xFF2B86C5), Color(0xFF6DBE45) to Color(0xFF16351F),
        Color(0xFFFFB3D9) to Color(0xFF8E7BEF), Color(0xFFF7D46B) to Color(0xFF8A5A12), Color(0xFFD6F1FF) to Color(0xFF5C8BC4),
        Color(0xFF3A4A8C) to Color(0xFF05060F),
    )

    fun swatch(feature: AvatarFeature, index: Int): Color? = when (feature) {
        AvatarFeature.Skin -> skin.getOrNull(index)
        AvatarFeature.EyeColor -> eyes.getOrNull(index)
        AvatarFeature.HairColor -> hair.getOrNull(index)
        AvatarFeature.TopColor -> tops.getOrNull(index)
        AvatarFeature.Backdrop -> backdrops.getOrNull(index)?.first
        else -> null
    }
}

private fun Color.shade(f: Float): Color = lerp(this, Color.Black, f)
private fun Color.tint(f: Float): Color = lerp(this, Color.White, f)

/**
 * The avatar, drawn: a big-headed, friendly bust in the spirit of the Xbox 360's avatars. Drawn in a 200 × 240
 * space and scaled to fit, so it is the same everywhere from a party badge to the studio.
 */
@Composable
fun Avatar(
    look: AvatarLook,
    modifier: Modifier = Modifier,
    mood: AvatarMood = AvatarMood.Idle,
    showBackdrop: Boolean = true,
    blink: Boolean = false,
) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 200f
            val sy = size.height / 240f
            val s = minOf(sx, sy)
            val dx = (size.width - 200f * s) / 2f
            val dy = (size.height - 240f * s) / 2f
            if (showBackdrop) drawBackdrop(look)
            withTransform({
                translate(dx, dy)
                scale(s, s, Offset.Zero)
            }) {
                drawAvatar(look, mood, blink)
            }
        }
    }
}

private fun DrawScope.drawBackdrop(look: AvatarLook) {
    val (a, b) = AvatarPalette.backdrops.getOrElse(look.backdrop) { AvatarPalette.backdrops[0] }
    drawRect(Brush.radialGradient(listOf(a, b), center = Offset(size.width * 0.5f, size.height * 0.38f), radius = size.maxDimension * 0.75f))
}

private fun DrawScope.drawAvatar(look: AvatarLook, mood: AvatarMood, blink: Boolean) {
    val skin = AvatarPalette.skin.getOrElse(look.skin) { AvatarPalette.skin[3] }
    val hair = AvatarPalette.hair.getOrElse(look.hairColor) { AvatarPalette.hair[1] }
    val top = AvatarPalette.tops.getOrElse(look.topColor) { AvatarPalette.tops[0] }

    drawBody(look.top, top, skin)
    drawHairBack(look.hair, hair)
    // Neck and ears.
    drawRoundRect(skin.shade(0.12f), topLeft = Offset(84f, 140f), size = Size(32f, 42f), cornerRadius = CornerRadius(10f))
    drawOval(skin.shade(0.06f), topLeft = Offset(46f, 92f), size = Size(18f, 28f))
    drawOval(skin.shade(0.06f), topLeft = Offset(136f, 92f), size = Size(18f, 28f))
    drawOval(skin.shade(0.2f), topLeft = Offset(51f, 99f), size = Size(8f, 14f))
    drawOval(skin.shade(0.2f), topLeft = Offset(141f, 99f), size = Size(8f, 14f))
    // Head, lit from above.
    val head = headPath(look.face)
    drawPath(head, Brush.verticalGradient(listOf(skin.tint(0.08f), skin, skin.shade(0.06f)), startY = 44f, endY = 160f))
    clipPath(head) {
        drawOval(skin.shade(0.1f), topLeft = Offset(40f, 138f), size = Size(120f, 40f), alpha = 0.35f)
    }
    drawCheeks(look.freckles, skin, mood)
    drawEyes(look.eyes, AvatarPalette.eyes.getOrElse(look.eyeColor) { AvatarPalette.eyes[0] }, skin, mood, blink)
    drawBrows(look.brows, hair.shade(0.25f), mood)
    drawNose(look.nose, skin)
    drawFacialHair(look.facialHair, hair)
    drawMouth(look.mouth, skin, mood)
    drawHairFront(look.hair, hair)
    drawGlasses(look.glasses)
    drawHeadwear(look.headwear, top, hair)
}

private fun headPath(face: Int): Path = Path().apply {
    when (face) {
        1 -> addOval(Rect(50f, 48f, 150f, 152f))
        2 -> addRoundRect(RoundRect(Rect(54f, 46f, 146f, 156f), CornerRadius(30f)))
        3 -> {
            moveTo(100f, 158f)
            cubicTo(70f, 150f, 50f, 122f, 52f, 92f)
            cubicTo(54f, 60f, 76f, 44f, 100f, 44f)
            cubicTo(124f, 44f, 146f, 60f, 148f, 92f)
            cubicTo(150f, 122f, 130f, 150f, 100f, 158f)
            close()
        }
        4 -> addOval(Rect(58f, 40f, 142f, 162f))
        5 -> addRoundRect(RoundRect(Rect(54f, 46f, 146f, 156f), CornerRadius(22f)))
        else -> addOval(Rect(54f, 44f, 146f, 158f))
    }
}

private fun DrawScope.drawBody(style: Int, color: Color, skin: Color) {
    val body = Path().apply {
        moveTo(14f, 242f)
        cubicTo(16f, 206f, 34f, 190f, 70f, 180f)
        lineTo(130f, 180f)
        cubicTo(166f, 190f, 184f, 206f, 186f, 242f)
        close()
    }
    val dark = color.shade(0.28f)
    when (style) {
        6 -> { // tank: bare shoulders
            drawPath(body, skin.shade(0.08f))
            drawPath(Path().apply {
                moveTo(56f, 242f); lineTo(62f, 186f); lineTo(80f, 182f); quadraticBezierTo(100f, 204f, 120f, 182f)
                lineTo(138f, 186f); lineTo(144f, 242f); close()
            }, color)
            return
        }
    }
    drawPath(body, Brush.verticalGradient(listOf(color.tint(0.06f), color, color.shade(0.12f)), startY = 180f, endY = 242f))
    when (style) {
        0 -> drawArc(skin.shade(0.12f), 180f, -180f, true, topLeft = Offset(82f, 166f), size = Size(36f, 30f)) // crew neck
        1 -> { // hoodie: hood behind the neck, strings
            drawPath(Path().apply {
                moveTo(64f, 184f); quadraticBezierTo(100f, 160f, 136f, 184f); quadraticBezierTo(100f, 212f, 64f, 184f); close()
            }, dark)
            drawLine(Color.White.copy(alpha = 0.85f), Offset(92f, 196f), Offset(90f, 222f), 2.5f, cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.85f), Offset(108f, 196f), Offset(110f, 222f), 2.5f, cap = StrokeCap.Round)
            drawRoundRect(dark.copy(alpha = 0.5f), topLeft = Offset(76f, 222f), size = Size(48f, 20f), cornerRadius = CornerRadius(6f))
        }
        2 -> { // jacket: open over a tee, lapels
            drawPath(Path().apply { moveTo(84f, 180f); lineTo(100f, 242f); lineTo(116f, 180f); close() }, Color(0xFFEDEDED))
            drawPath(Path().apply { moveTo(70f, 180f); lineTo(86f, 180f); lineTo(98f, 226f); lineTo(82f, 206f); close() }, dark)
            drawPath(Path().apply { moveTo(130f, 180f); lineTo(114f, 180f); lineTo(102f, 226f); lineTo(118f, 206f); close() }, dark)
        }
        3 -> { // sweater: ribbed stripes
            for (i in 0..3) drawRect(dark.copy(alpha = 0.35f), topLeft = Offset(20f, 204f + i * 10f), size = Size(160f, 3f))
            drawArc(skin.shade(0.12f), 180f, -180f, true, topLeft = Offset(84f, 168f), size = Size(32f, 26f))
            drawArc(dark, 0f, 180f, false, topLeft = Offset(82f, 166f), size = Size(36f, 30f), style = Stroke(5f))
        }
        4 -> { // jersey: V neck and a number
            drawPath(Path().apply { moveTo(84f, 180f); lineTo(100f, 200f); lineTo(116f, 180f); close() }, skin.shade(0.12f))
            drawPath(Path().apply { moveTo(80f, 180f); lineTo(100f, 204f); lineTo(120f, 180f) }, Color.White, style = Stroke(4f))
            drawRect(Color.White.copy(alpha = 0.9f), topLeft = Offset(92f, 212f), size = Size(4f, 22f))
            drawRect(Color.White.copy(alpha = 0.9f), topLeft = Offset(102f, 212f), size = Size(10f, 4f))
            drawRect(Color.White.copy(alpha = 0.9f), topLeft = Offset(108f, 212f), size = Size(4f, 22f))
        }
        5 -> { // button shirt: collar points, placket
            drawPath(Path().apply { moveTo(82f, 176f); lineTo(100f, 196f); lineTo(92f, 202f); lineTo(76f, 184f); close() }, color.tint(0.25f))
            drawPath(Path().apply { moveTo(118f, 176f); lineTo(100f, 196f); lineTo(108f, 202f); lineTo(124f, 184f); close() }, color.tint(0.25f))
            drawLine(dark, Offset(100f, 196f), Offset(100f, 242f), 2f)
            for (i in 0..3) drawCircle(color.tint(0.4f), 2f, Offset(104f, 208f + i * 10f))
        }
        7 -> { // turtleneck
            drawRoundRect(color.shade(0.08f), topLeft = Offset(80f, 160f), size = Size(40f, 30f), cornerRadius = CornerRadius(10f))
            for (i in 0..2) drawLine(dark.copy(alpha = 0.5f), Offset(82f, 166f + i * 7f), Offset(118f, 166f + i * 7f), 1.5f)
        }
    }
}

private val LONG_BACK = setOf(7, 8, 9, 12, 15)

private fun DrawScope.drawHairBack(style: Int, color: Color) {
    val dark = color.shade(0.15f)
    when (style) {
        6 -> drawCircle(dark, 66f, Offset(100f, 86f)) // afro
        7 -> drawRoundRect(dark, topLeft = Offset(46f, 60f), size = Size(108f, 128f), cornerRadius = CornerRadius(40f)) // long straight
        8 -> drawRoundRect(dark, topLeft = Offset(46f, 56f), size = Size(108f, 92f), cornerRadius = CornerRadius(36f)) // bob
        9 -> drawPath(Path().apply { // ponytail swinging out
            moveTo(140f, 70f); cubicTo(176f, 80f, 172f, 140f, 156f, 166f); cubicTo(150f, 140f, 152f, 104f, 132f, 88f); close()
        }, dark)
        12 -> for (i in 0 until 9) { // locs
            val x = 50f + i * 12.5f
            drawRoundRect(dark, topLeft = Offset(x, 70f), size = Size(10f, 104f - kotlin.math.abs(i - 4) * 6f), cornerRadius = CornerRadius(5f))
        }
        15 -> for (i in 0 until 7) drawCircle(dark, 20f, Offset(52f + i * 16f, 150f - kotlin.math.abs(i - 3) * 6f)) // long curls
    }
    if (style in LONG_BACK && style != 9) {
        drawRoundRect(dark, topLeft = Offset(46f, 60f), size = Size(108f, 60f), cornerRadius = CornerRadius(40f))
    }
}

private fun DrawScope.drawHairFront(style: Int, color: Color) {
    val hi = color.tint(0.18f)
    val shine = Brush.verticalGradient(listOf(hi, color), startY = 36f, endY = 84f)
    when (style) {
        0 -> Unit // bald
        1 -> drawPath(Path().apply { // short crop
            moveTo(54f, 92f); cubicTo(50f, 50f, 80f, 38f, 100f, 38f); cubicTo(120f, 38f, 150f, 50f, 146f, 92f)
            cubicTo(140f, 72f, 128f, 62f, 100f, 62f); cubicTo(72f, 62f, 60f, 72f, 54f, 92f); close()
        }, shine)
        2 -> drawPath(Path().apply { // buzz
            moveTo(56f, 86f); cubicTo(54f, 54f, 80f, 44f, 100f, 44f); cubicTo(120f, 44f, 146f, 54f, 144f, 86f)
            cubicTo(136f, 66f, 120f, 60f, 100f, 60f); cubicTo(80f, 60f, 64f, 66f, 56f, 86f); close()
        }, color.copy(alpha = 0.75f))
        3 -> drawPath(Path().apply { // spiky
            moveTo(54f, 90f); lineTo(52f, 58f); lineTo(66f, 64f); lineTo(64f, 36f); lineTo(80f, 52f); lineTo(88f, 26f)
            lineTo(100f, 48f); lineTo(114f, 24f); lineTo(120f, 50f); lineTo(138f, 34f); lineTo(136f, 62f); lineTo(150f, 56f)
            lineTo(146f, 90f); cubicTo(138f, 70f, 124f, 64f, 100f, 64f); cubicTo(76f, 64f, 62f, 70f, 54f, 90f); close()
        }, shine)
        4 -> drawPath(Path().apply { // side part
            moveTo(54f, 96f); cubicTo(48f, 50f, 78f, 36f, 104f, 38f); cubicTo(132f, 40f, 152f, 56f, 146f, 96f)
            cubicTo(142f, 74f, 132f, 64f, 118f, 60f); cubicTo(96f, 72f, 70f, 70f, 54f, 96f); close()
        }, shine)
        5 -> { // curly top
            for (i in 0 until 6) drawCircle(color, 14f, Offset(62f + i * 15f, 56f + if (i % 2 == 0) 0f else -6f))
            drawPath(Path().apply { moveTo(54f, 88f); cubicTo(54f, 62f, 146f, 62f, 146f, 88f); lineTo(146f, 60f); lineTo(54f, 60f); close() }, color)
        }
        6 -> { // afro front
            drawPath(Path().apply { moveTo(50f, 92f); cubicTo(44f, 30f, 156f, 30f, 150f, 92f); cubicTo(140f, 66f, 60f, 66f, 50f, 92f); close() }, color)
        }
        7, 12 -> drawPath(Path().apply { // long straight / locs: centre part
            moveTo(50f, 120f); cubicTo(44f, 52f, 80f, 36f, 100f, 40f); cubicTo(120f, 36f, 156f, 52f, 150f, 120f)
            cubicTo(146f, 80f, 128f, 60f, 102f, 56f); lineTo(98f, 56f); cubicTo(72f, 60f, 54f, 80f, 50f, 120f); close()
        }, shine)
        8 -> drawPath(Path().apply { // bob with bangs
            moveTo(50f, 112f); cubicTo(44f, 50f, 80f, 38f, 100f, 38f); cubicTo(120f, 38f, 156f, 50f, 150f, 112f)
            cubicTo(146f, 90f, 144f, 78f, 138f, 76f); lineTo(62f, 76f); cubicTo(56f, 78f, 54f, 90f, 50f, 112f); close()
        }, shine)
        9 -> drawPath(Path().apply { // ponytail: pulled back
            moveTo(54f, 92f); cubicTo(50f, 50f, 82f, 38f, 102f, 40f); cubicTo(126f, 40f, 150f, 54f, 146f, 92f)
            cubicTo(138f, 70f, 120f, 62f, 100f, 62f); cubicTo(78f, 62f, 62f, 70f, 54f, 92f); close()
        }, shine)
        10 -> { // top bun
            drawCircle(color, 18f, Offset(100f, 30f))
            drawCircle(hi, 6f, Offset(94f, 24f), alpha = 0.5f)
            drawPath(Path().apply { moveTo(54f, 90f); cubicTo(50f, 50f, 150f, 50f, 146f, 90f); cubicTo(138f, 66f, 62f, 66f, 54f, 90f); close() }, shine)
        }
        11 -> { // mohawk
            drawPath(Path().apply { moveTo(88f, 70f); lineTo(90f, 20f); lineTo(100f, 30f); lineTo(106f, 14f); lineTo(112f, 70f); close() }, shine)
            drawPath(Path().apply { moveTo(56f, 86f); cubicTo(54f, 54f, 146f, 54f, 144f, 86f); cubicTo(136f, 66f, 64f, 66f, 56f, 86f); close() }, color.copy(alpha = 0.45f))
        }
        13 -> { // waves
            drawPath(Path().apply { moveTo(54f, 88f); cubicTo(52f, 52f, 148f, 52f, 146f, 88f); cubicTo(136f, 64f, 64f, 64f, 54f, 88f); close() }, color)
            for (i in 0..2) drawArc(hi.copy(alpha = 0.5f), 200f, 140f, false, topLeft = Offset(66f, 50f + i * 5f), size = Size(68f, 20f), style = Stroke(2f))
        }
        14 -> drawPath(Path().apply { // fringe
            moveTo(54f, 96f); cubicTo(48f, 46f, 152f, 46f, 146f, 96f); lineTo(140f, 82f); lineTo(128f, 86f); lineTo(118f, 78f)
            lineTo(104f, 86f); lineTo(92f, 78f); lineTo(80f, 86f); lineTo(68f, 80f); lineTo(60f, 90f); close()
        }, shine)
        15 -> { // long curls front
            for (i in 0 until 7) drawCircle(color, 14f, Offset(56f + i * 14.5f, 54f + if (i % 2 == 0) 0f else -5f))
            drawCircle(color, 13f, Offset(52f, 78f))
            drawCircle(color, 13f, Offset(148f, 78f))
        }
    }
}

private fun DrawScope.drawCheeks(style: Int, skin: Color, mood: AvatarMood) {
    val blush = Color(0xFFFF7A8A).copy(alpha = if (mood == AvatarMood.Happy || style == 2) 0.35f else 0.16f)
    drawOval(blush, topLeft = Offset(62f, 118f), size = Size(20f, 11f))
    drawOval(blush, topLeft = Offset(118f, 118f), size = Size(20f, 11f))
    when (style) {
        1 -> listOf(66f to 116f, 72f to 120f, 78f to 115f, 122f to 116f, 128f to 120f, 134f to 115f, 70f to 124f, 130f to 124f)
            .forEach { (x, y) -> drawCircle(skin.shade(0.35f), 1.4f, Offset(x, y)) }
        3 -> {
            drawArc(skin.shade(0.25f), 300f, 90f, false, topLeft = Offset(70f, 124f), size = Size(10f, 10f), style = Stroke(1.6f))
            drawArc(skin.shade(0.25f), 150f, 90f, false, topLeft = Offset(120f, 124f), size = Size(10f, 10f), style = Stroke(1.6f))
        }
    }
}

private fun DrawScope.drawEyes(style: Int, iris: Color, skin: Color, mood: AvatarMood, blink: Boolean) {
    val closed = blink || mood == AvatarMood.Sleepy
    for (side in listOf(-1, 1)) {
        val cx = 100f + side * 20f
        val cy = 102f
        if (closed || style == 7 || (mood == AvatarMood.Happy && style != 5)) {
            // Closed or smiling eyes: a curve.
            val up = !closed
            drawArc(Color(0xFF2A1A12), if (up) 200f else 20f, 140f, false, topLeft = Offset(cx - 9f, cy - 5f), size = Size(18f, 12f), style = Stroke(2.6f, cap = StrokeCap.Round))
            continue
        }
        val w = when (style) { 3, 5 -> 22f; 4 -> 20f; else -> 18f }
        val h = when (style) { 1 -> 11f; 2 -> 9f; 3, 5 -> 18f; 4 -> 8f; else -> 15f } * if (mood == AvatarMood.Wow) 1.25f else 1f
        drawOval(Color.White, topLeft = Offset(cx - w / 2, cy - h / 2), size = Size(w, h))
        val r = when (style) { 5 -> 7.5f; 4 -> 3.6f; else -> 5.2f }
        drawCircle(iris, r, Offset(cx + side * 0.6f, cy + 0.5f))
        drawCircle(Color(0xFF120B08), r * 0.5f, Offset(cx + side * 0.6f, cy + 0.5f))
        drawCircle(Color.White, r * 0.32f, Offset(cx - 1.6f + side * 0.6f, cy - 1.8f))
        if (style == 5) drawCircle(Color.White.copy(alpha = 0.8f), 1.2f, Offset(cx + 2f, cy + 2.5f))
        if (style == 2) drawRect(skin.shade(0.05f), topLeft = Offset(cx - w / 2 - 1f, cy - h / 2 - 1f), size = Size(w + 2f, h * 0.45f))
        drawOval(Color(0xFF2A1A12), topLeft = Offset(cx - w / 2, cy - h / 2), size = Size(w, h), style = Stroke(1.4f))
        if (style == 6) {
            for (i in 0..2) drawLine(Color(0xFF2A1A12), Offset(cx + side * (4f + i * 3f), cy - h / 2 + 1f), Offset(cx + side * (6f + i * 4f), cy - h / 2 - 4f), 1.6f)
        }
    }
}

private fun DrawScope.drawBrows(style: Int, color: Color, mood: AvatarMood) {
    val lift = when (mood) { AvatarMood.Wow -> -6f; AvatarMood.Sleepy -> 2f; else -> 0f } + if (style == 7) -4f else 0f
    val thick = when (style) { 1, 6 -> 5f; 2 -> 2f; else -> 3.4f }
    for (side in listOf(-1, 1)) {
        val cx = 100f + side * 20f
        val y = 86f + lift
        val path = Path().apply {
            when (style) {
                3 -> { moveTo(cx - 10f, y + 3f); quadraticBezierTo(cx, y - 6f, cx + 10f, y + 2f) }
                4 -> { moveTo(cx - side * 10f, y + 3f); lineTo(cx + side * 10f, y - 2f) }
                5 -> { moveTo(cx - 10f, y); lineTo(cx + 10f, y) }
                else -> { moveTo(cx - 10f, y + 2f); quadraticBezierTo(cx, y - 3f, cx + 10f, y + 1f) }
            }
        }
        drawPath(path, color, style = Stroke(thick, cap = StrokeCap.Round))
        if (style == 6) drawPath(path, color.copy(alpha = 0.5f), style = Stroke(thick + 3f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawNose(style: Int, skin: Color) {
    val c = skin.shade(0.22f)
    when (style) {
        1 -> drawPath(Path().apply { moveTo(100f, 104f); lineTo(97f, 122f); quadraticBezierTo(100f, 125f, 104f, 122f) }, c, style = Stroke(2.2f, cap = StrokeCap.Round))
        2 -> drawArc(c, 20f, 140f, false, topLeft = Offset(89f, 112f), size = Size(22f, 12f), style = Stroke(2.4f, cap = StrokeCap.Round))
        3 -> drawPath(Path().apply { moveTo(100f, 104f); lineTo(94f, 122f); lineTo(104f, 122f) }, c, style = Stroke(2.2f, cap = StrokeCap.Round))
        4 -> drawCircle(c.copy(alpha = 0.5f), 7f, Offset(100f, 118f))
        5 -> drawArc(c, 30f, 120f, false, topLeft = Offset(95f, 114f), size = Size(10f, 7f), style = Stroke(2f, cap = StrokeCap.Round))
        else -> {
            drawOval(skin.shade(0.1f), topLeft = Offset(93f, 111f), size = Size(14f, 10f))
            drawCircle(c, 1.6f, Offset(96f, 118f))
            drawCircle(c, 1.6f, Offset(104f, 118f))
        }
    }
}

private fun DrawScope.drawMouth(style: Int, skin: Color, mood: AvatarMood) {
    val lip = Color(0xFF8E3B3B)
    val shape = when (mood) {
        AvatarMood.Happy -> 4
        AvatarMood.Wow -> 6
        AvatarMood.Sleepy -> 3
        else -> style
    }
    when (shape) {
        1 -> { // grin with teeth
            drawPath(Path().apply { moveTo(84f, 132f); quadraticBezierTo(100f, 150f, 116f, 132f); close() }, Color(0xFF5A1E1E))
            drawPath(Path().apply { moveTo(86f, 133f); quadraticBezierTo(100f, 138f, 114f, 133f); lineTo(113f, 136f); quadraticBezierTo(100f, 141f, 87f, 136f); close() }, Color.White)
        }
        2 -> drawPath(Path().apply { moveTo(88f, 136f); quadraticBezierTo(102f, 140f, 114f, 130f) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
        3 -> drawLine(lip, Offset(90f, 136f), Offset(110f, 136f), 3f, cap = StrokeCap.Round)
        4 -> { // big laugh
            drawPath(Path().apply { moveTo(82f, 130f); quadraticBezierTo(100f, 158f, 118f, 130f); close() }, Color(0xFF5A1E1E))
            drawPath(Path().apply { moveTo(84f, 131f); quadraticBezierTo(100f, 136f, 116f, 131f); lineTo(115f, 135f); quadraticBezierTo(100f, 139f, 85f, 135f); close() }, Color.White)
            drawOval(Color(0xFFE76F7E), topLeft = Offset(92f, 142f), size = Size(16f, 7f))
        }
        5 -> { // tongue out
            drawPath(Path().apply { moveTo(86f, 134f); quadraticBezierTo(100f, 144f, 114f, 134f) }, lip, style = Stroke(3f, cap = StrokeCap.Round))
            drawRoundRect(Color(0xFFE76F7E), topLeft = Offset(95f, 137f), size = Size(12f, 11f), cornerRadius = CornerRadius(6f))
        }
        6 -> drawOval(Color(0xFF5A1E1E), topLeft = Offset(93f, 130f), size = Size(14f, 16f))
        7 -> drawArc(lip, 20f, 140f, false, topLeft = Offset(93f, 128f), size = Size(14f, 9f), style = Stroke(2.6f, cap = StrokeCap.Round))
        else -> drawArc(lip, 15f, 150f, false, topLeft = Offset(86f, 124f), size = Size(28f, 16f), style = Stroke(3f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawFacialHair(style: Int, hair: Color) {
    val c = hair.shade(0.1f)
    when (style) {
        1 -> for (i in 0 until 46) { // stubble
            val a = Math.PI * (0.1 + 0.8 * i / 45.0)
            drawCircle(c.copy(alpha = 0.45f), 1.1f, Offset((100 + 38 * kotlin.math.cos(a)).toFloat(), (118 + 34 * kotlin.math.sin(a)).toFloat()))
        }
        2 -> drawPath(Path().apply { moveTo(84f, 130f); quadraticBezierTo(100f, 120f, 116f, 130f); quadraticBezierTo(100f, 126f, 84f, 130f); close() }, c, style = Stroke(5f, cap = StrokeCap.Round))
        3 -> {
            drawRoundRect(c, topLeft = Offset(92f, 142f), size = Size(16f, 14f), cornerRadius = CornerRadius(6f))
            drawPath(Path().apply { moveTo(86f, 130f); quadraticBezierTo(100f, 122f, 114f, 130f) }, c, style = Stroke(4f, cap = StrokeCap.Round))
        }
        4 -> drawPath(Path().apply { // full beard
            moveTo(56f, 104f); cubicTo(58f, 150f, 80f, 168f, 100f, 168f); cubicTo(120f, 168f, 142f, 150f, 144f, 104f)
            cubicTo(136f, 124f, 124f, 128f, 114f, 128f); quadraticBezierTo(100f, 122f, 86f, 128f); cubicTo(76f, 128f, 64f, 124f, 56f, 104f); close()
        }, c)
        5 -> drawPath(Path().apply { moveTo(56f, 104f); cubicTo(58f, 150f, 80f, 164f, 100f, 164f); cubicTo(120f, 164f, 142f, 150f, 144f, 104f) }, c, style = Stroke(5f))
        6 -> drawPath(Path().apply { moveTo(80f, 140f); quadraticBezierTo(80f, 124f, 100f, 126f); quadraticBezierTo(120f, 124f, 120f, 140f) }, c, style = Stroke(5f, cap = StrokeCap.Round))
        7 -> drawRoundRect(c, topLeft = Offset(96f, 142f), size = Size(8f, 8f), cornerRadius = CornerRadius(3f))
    }
}

private fun DrawScope.drawGlasses(style: Int) {
    val frame = Color(0xFF1C1C1C)
    when (style) {
        1 -> {
            drawCircle(frame, 11f, Offset(80f, 102f), style = Stroke(2.6f))
            drawCircle(frame, 11f, Offset(120f, 102f), style = Stroke(2.6f))
            drawLine(frame, Offset(91f, 101f), Offset(109f, 101f), 2.4f)
        }
        2 -> {
            drawRoundRect(frame, topLeft = Offset(67f, 93f), size = Size(26f, 18f), cornerRadius = CornerRadius(3f), style = Stroke(3f))
            drawRoundRect(frame, topLeft = Offset(107f, 93f), size = Size(26f, 18f), cornerRadius = CornerRadius(3f), style = Stroke(3f))
            drawLine(frame, Offset(93f, 100f), Offset(107f, 100f), 2.6f)
        }
        3 -> {
            for (cx in listOf(80f, 120f)) {
                drawPath(Path().apply { moveTo(cx - 13f, 94f); lineTo(cx + 13f, 94f); quadraticBezierTo(cx + 12f, 114f, cx, 114f); quadraticBezierTo(cx - 12f, 114f, cx - 13f, 94f); close() },
                    Brush.verticalGradient(listOf(Color(0xFF6B4A1F).copy(alpha = 0.55f), Color(0xFF2A1A0A).copy(alpha = 0.75f)), startY = 94f, endY = 114f))
                drawPath(Path().apply { moveTo(cx - 13f, 94f); lineTo(cx + 13f, 94f); quadraticBezierTo(cx + 12f, 114f, cx, 114f); quadraticBezierTo(cx - 12f, 114f, cx - 13f, 94f); close() }, Color(0xFFC9A44C), style = Stroke(1.6f))
            }
            drawLine(Color(0xFFC9A44C), Offset(93f, 95f), Offset(107f, 95f), 1.8f)
        }
        4 -> {
            drawRoundRect(Color(0xFF0E0E10), topLeft = Offset(64f, 93f), size = Size(72f, 18f), cornerRadius = CornerRadius(8f))
            drawLine(Color.White.copy(alpha = 0.35f), Offset(70f, 97f), Offset(84f, 97f), 2f)
        }
        5 -> {
            for (side in listOf(-1, 1)) {
                val cx = 100f + side * 20f
                drawPath(Path().apply { moveTo(cx - 12f, 98f); lineTo(cx + side * 14f, 92f); lineTo(cx + 12f * side * -1f + side * 24f, 104f); quadraticBezierTo(cx, 114f, cx - 12f * side, 104f); close() },
                    Color(0xFFB0306A), style = Stroke(2.8f))
            }
            drawLine(Color(0xFFB0306A), Offset(92f, 100f), Offset(108f, 100f), 2.4f)
        }
    }
}

private fun DrawScope.drawHeadwear(style: Int, topColor: Color, hair: Color) {
    when (style) {
        1 -> { // cap
            drawPath(Path().apply { moveTo(52f, 78f); cubicTo(50f, 34f, 150f, 34f, 148f, 78f); close() }, topColor)
            drawPath(Path().apply { moveTo(48f, 78f); lineTo(152f, 78f); quadraticBezierTo(170f, 82f, 172f, 90f); lineTo(48f, 86f); close() }, topColor.shade(0.25f))
            drawCircle(Color.White, 3f, Offset(100f, 40f))
        }
        2 -> { // beanie
            drawPath(Path().apply { moveTo(52f, 84f); cubicTo(48f, 26f, 152f, 26f, 148f, 84f); close() }, topColor)
            drawRoundRect(topColor.shade(0.2f), topLeft = Offset(50f, 72f), size = Size(100f, 16f), cornerRadius = CornerRadius(8f))
            drawCircle(topColor.tint(0.4f), 9f, Offset(100f, 30f))
        }
        3 -> { // headphones
            drawArc(Color(0xFF2B2B30), 180f, 180f, false, topLeft = Offset(50f, 40f), size = Size(100f, 110f), style = Stroke(7f))
            drawRoundRect(Color(0xFF2B2B30), topLeft = Offset(40f, 88f), size = Size(18f, 34f), cornerRadius = CornerRadius(8f))
            drawRoundRect(Color(0xFF2B2B30), topLeft = Offset(142f, 88f), size = Size(18f, 34f), cornerRadius = CornerRadius(8f))
            drawRoundRect(Color(0xFFFF3B5C), topLeft = Offset(43f, 96f), size = Size(12f, 18f), cornerRadius = CornerRadius(5f))
            drawRoundRect(Color(0xFFFF3B5C), topLeft = Offset(145f, 96f), size = Size(12f, 18f), cornerRadius = CornerRadius(5f))
        }
        4 -> drawPath(Path().apply { // crown
            moveTo(66f, 56f); lineTo(70f, 26f); lineTo(84f, 44f); lineTo(100f, 20f); lineTo(116f, 44f); lineTo(130f, 26f); lineTo(134f, 56f); close()
        }, Brush.verticalGradient(listOf(Color(0xFFFFE27A), Color(0xFFD69A12)), startY = 20f, endY = 56f))
        5 -> { // bandana
            drawPath(Path().apply { moveTo(52f, 80f); cubicTo(50f, 40f, 150f, 40f, 148f, 80f); quadraticBezierTo(100f, 70f, 52f, 80f); close() }, topColor)
            drawPath(Path().apply { moveTo(146f, 74f); lineTo(166f, 86f); lineTo(152f, 92f); close() }, topColor.shade(0.2f))
            for (i in 0..4) drawCircle(Color.White.copy(alpha = 0.7f), 2f, Offset(70f + i * 15f, 62f))
        }
        6 -> { // cowboy hat
            drawOval(Color(0xFF7A4E2A), topLeft = Offset(24f, 62f), size = Size(152f, 26f))
            drawPath(Path().apply { moveTo(64f, 70f); cubicTo(62f, 22f, 138f, 22f, 136f, 70f); close() }, Color(0xFF8B5A30))
            drawRect(Color(0xFF3B2414), topLeft = Offset(64f, 60f), size = Size(72f, 8f))
        }
        7 -> drawOval(topColor.shade(0.1f), topLeft = Offset(50f, 34f), size = Size(108f, 42f)) // beret
    }
    @Suppress("UNUSED_VARIABLE") val unused = hair
}
