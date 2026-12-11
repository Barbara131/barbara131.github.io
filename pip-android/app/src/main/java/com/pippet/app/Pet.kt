package com.pippet.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

private val BodyC = Color(0xFF2F6BFF)
private val DarkC = Color(0xFF1D4ED8)
private val BellyC = Color(0xFFE0EAFF)
private val OutlineC = Color(0xFF0B1B3F)
private val CheekC = Color(0xFFFF9FB2)
private val TongueC = Color(0xFFFF7A93)

/**
 * Pip, drawn on a 120 x 120 grid with a thick outline so it stands out on any background.
 * Four faces: HAPPY (on track), CURIOUS (you've been here a while), WORRIED (too long), SLEEPY (time to go off).
 * When [talking] is true the mouth opens and closes as if speaking.
 */
@Composable
fun PipPet(mood: Mood, level: Int, modifier: Modifier = Modifier, talking: Boolean = false) {
    val stage = stageOf(level)
    val t = rememberInfiniteTransition(label = "pip")
    val b by t.animateFloat(1f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
    val talk by t.animateFloat(0f, 1f, infiniteRepeatable(tween(170), RepeatMode.Reverse), label = "talk")
    val blink by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3600)), label = "blink")
    val bounce by t.animateFloat(0f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bounce")
    val open = if (talking) talk else -1f
    val shut = blink > 0.96f && mood != Mood.SLEEPY
    Canvas(modifier) {
        val u = size.minDimension / 120f
        val s = floatArrayOf(0.86f, 0.94f, 1f)[stage]
        val hop = if (mood == Mood.HAPPY || talking) -4f * bounce else 0f
        withTransform({
            translate(left = (size.width - 120 * u) / 2, top = (size.height - 120 * u) / 2)
            scale(u, u, pivot = Offset.Zero)
        }) {
            drawOval(Color(0x260F172A), topLeft = Offset(60 - 30 * s, 107f), size = Size(60 * s, 9f))
            withTransform({
                translate(top = hop)
                scale(s * b, s / b, pivot = Offset(60f, 110f))
            }) { drawPip(mood, stage, open, shut) }
        }
    }
}

private fun path(block: Path.() -> Unit) = Path().apply(block)
private fun DrawScope.oval(c: Color, cx: Float, cy: Float, rx: Float, ry: Float) =
    drawOval(c, topLeft = Offset(cx - rx, cy - ry), size = Size(rx * 2, ry * 2))
private fun DrawScope.line(p: Path, w: Float, c: Color = OutlineC) =
    drawPath(p, c, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
private fun DrawScope.filled(p: Path, c: Color, outline: Float = 4.5f) {
    drawPath(p, c)
    line(p, outline)
}

private val body = path {
    moveTo(60f, 20f)
    cubicTo(87f, 20f, 104f, 41f, 104f, 68f)
    cubicTo(104f, 95f, 87f, 108f, 60f, 108f)
    cubicTo(33f, 108f, 16f, 95f, 16f, 68f)
    cubicTo(16f, 41f, 33f, 20f, 60f, 20f)
    close()
}

private fun DrawScope.drawPip(m: Mood, stage: Int, open: Float, shut: Boolean) {
    // tail and ears grow with level
    if (stage == 2) filled(path {
        moveTo(96f, 90f); quadraticBezierTo(118f, 86f, 113f, 62f); quadraticBezierTo(111f, 54f, 104f, 57f)
        quadraticBezierTo(108f, 73f, 92f, 79f); close()
    }, DarkC)
    val droop = m == Mood.SLEEPY || m == Mood.WORRIED
    if (stage >= 1) {
        val ears = if (droop) path {
            moveTo(28f, 44f); lineTo(14f, 26f); quadraticBezierTo(30f, 24f, 42f, 32f); close()
            moveTo(92f, 44f); lineTo(106f, 26f); quadraticBezierTo(90f, 24f, 78f, 32f); close()
        } else path {
            moveTo(30f, 40f); lineTo(25f, 10f); quadraticBezierTo(39f, 15f, 47f, 29f); close()
            moveTo(90f, 40f); lineTo(95f, 10f); quadraticBezierTo(81f, 15f, 73f, 29f); close()
        }
        filled(ears, DarkC)
    } else {
        // baby tuft
        line(path { moveTo(56f, 21f); quadraticBezierTo(58f, 10f, 66f, 12f) }, 4.5f)
    }
    // feet behind the body
    filled(path { addOval(androidx.compose.ui.geometry.Rect(32f, 100f, 54f, 112f)) }, DarkC, 4f)
    filled(path { addOval(androidx.compose.ui.geometry.Rect(66f, 100f, 88f, 112f)) }, DarkC, 4f)
    filled(body, BodyC, 5f)
    line(path { moveTo(29f, 52f); cubicTo(32f, 38f, 43f, 28f, 57f, 26f) }, 6f, Color(0x80FFFFFF))
    oval(BellyC, 60f, 88f, 24f, 15f)
    oval(CheekC.copy(alpha = .75f), 34f, 72f, 7f, 4.5f)
    oval(CheekC.copy(alpha = .75f), 86f, 72f, 7f, 4.5f)

    fun eyes(r: Float, y: Float) {
        if (shut) { line(path { moveTo(41f, y); lineTo(53f, y); moveTo(67f, y); lineTo(79f, y) }, 4.5f); return }
        drawCircle(OutlineC, r, Offset(47f, y)); drawCircle(OutlineC, r, Offset(73f, y))
        drawCircle(Color.White, r * .38f, Offset(47f + r * .35f, y - r * .4f))
        drawCircle(Color.White, r * .38f, Offset(73f + r * .35f, y - r * .4f))
    }

    when (m) {
        Mood.HAPPY -> {
            if (shut) eyes(7f, 57f)
            else line(path { moveTo(39f, 60f); quadraticBezierTo(47f, 49f, 55f, 60f); moveTo(65f, 60f); quadraticBezierTo(73f, 49f, 81f, 60f) }, 5f)
        }
        Mood.CURIOUS -> {
            eyes(7.5f, 58f)
            line(path { moveTo(38f, 45f); quadraticBezierTo(46f, 40f, 54f, 44f) }, 4f) // one raised brow
        }
        Mood.WORRIED -> {
            eyes(6.5f, 60f)
            line(path { moveTo(38f, 49f); lineTo(52f, 45f); moveTo(82f, 49f); lineTo(68f, 45f) }, 4f)
            drawPath(path { moveTo(90f, 50f); quadraticBezierTo(95f, 58f, 90f, 62f); quadraticBezierTo(85f, 58f, 90f, 50f); close() }, Color(0xFF9CC7FF))
        }
        Mood.SLEEPY -> {
            line(path { moveTo(39f, 58f); quadraticBezierTo(47f, 65f, 55f, 58f); moveTo(65f, 58f); quadraticBezierTo(73f, 65f, 81f, 58f) }, 5f)
            line(path { moveTo(96f, 22f); lineTo(106f, 22f); lineTo(96f, 32f); lineTo(106f, 32f) }, 3.5f, DarkC)
            line(path { moveTo(108f, 8f); lineTo(115f, 8f); lineTo(108f, 15f); lineTo(115f, 15f) }, 3f, DarkC)
        }
    }

    // mouth
    if (open >= 0f) {
        val h = 3f + 9f * open
        filled(path { addOval(androidx.compose.ui.geometry.Rect(52f, 72f, 68f, 72f + h)) }, OutlineC, 3f)
        if (h > 7f) oval(TongueC, 60f, 72f + h * .72f, 5f, h * .22f)
        return
    }
    when (m) {
        Mood.HAPPY -> {
            filled(path { moveTo(50f, 72f); quadraticBezierTo(60f, 86f, 70f, 72f); close() }, OutlineC, 3f)
            oval(TongueC, 60f, 78f, 5f, 2.6f)
        }
        Mood.CURIOUS -> filled(path { addOval(androidx.compose.ui.geometry.Rect(56f, 72f, 64f, 80f)) }, OutlineC, 3f)
        Mood.WORRIED -> line(path { moveTo(51f, 79f); quadraticBezierTo(55f, 74f, 60f, 78f); quadraticBezierTo(65f, 82f, 69f, 76f) }, 4f)
        Mood.SLEEPY -> oval(OutlineC, 60f, 77f, 4.5f, 5.5f)
    }
}
