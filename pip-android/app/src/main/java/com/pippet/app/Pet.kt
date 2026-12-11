package com.pippet.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight

private val BodyC = Color(0xFFFF7657)
private val DarkC = Color(0xFFE85D40)
private val BellyC = Color(0xFFFFB39E)
private val MouthC = Color(0xFF9B2C2C)

/** Pip, drawn on a 120 x 120 grid. Grows ears at level 3 and a tail at level 6. */
@Composable
fun PipPet(mood: Mood, level: Int, modifier: Modifier = Modifier) {
    val stage = stageOf(level)
    val t = rememberInfiniteTransition(label = "breathe")
    val b by t.animateFloat(1f, 1.03f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "b")
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.minDimension / 120f
            val s = floatArrayOf(0.8f, 0.92f, 1f)[stage]
            withTransform({
                translate(left = (size.width - 120 * u) / 2, top = (size.height - 120 * u) / 2)
                scale(u, u, pivot = Offset.Zero)
            }) {
                drawOval(Color(0x2A000000), topLeft = Offset(60 - 30 * s, 105f), size = Size(60 * s, 10f))
                withTransform({ scale(s * b, s / b, pivot = Offset(60f, 108f)) }) { drawPip(mood, stage) }
            }
        }
        if (mood == Mood.SLEEP) Text("z z", Modifier.align(Alignment.TopEnd), fontWeight = FontWeight.Bold, color = Ink)
    }
}

private fun path(block: Path.() -> Unit) = Path().apply(block)
private fun DrawScope.oval(c: Color, cx: Float, cy: Float, rx: Float, ry: Float) =
    drawOval(c, topLeft = Offset(cx - rx, cy - ry), size = Size(rx * 2, ry * 2))
private fun DrawScope.stroke(p: Path, w: Float, c: Color = Ink) =
    drawPath(p, c, style = Stroke(width = w, cap = StrokeCap.Round))

private fun DrawScope.drawPip(m: Mood, stage: Int) {
    if (stage == 2) drawPath(path {
        moveTo(96f, 88f); quadraticBezierTo(116f, 84f, 112f, 64f); quadraticBezierTo(110f, 56f, 104f, 58f)
        quadraticBezierTo(108f, 72f, 92f, 78f); close()
    }, DarkC)
    if (stage >= 1) {
        drawPath(path {
            moveTo(30f, 40f); lineTo(26f, 14f); quadraticBezierTo(38f, 18f, 46f, 30f); close()
            moveTo(90f, 40f); lineTo(94f, 14f); quadraticBezierTo(82f, 18f, 74f, 30f); close()
        }, DarkC)
        drawPath(path {
            moveTo(31f, 33f); lineTo(29f, 20f); quadraticBezierTo(35f, 23f, 39f, 29f); close()
            moveTo(89f, 33f); lineTo(91f, 20f); quadraticBezierTo(85f, 23f, 81f, 29f); close()
        }, BellyC)
    }
    drawPath(path {
        moveTo(60f, 22f)
        cubicTo(86f, 22f, 102f, 42f, 102f, 68f)
        cubicTo(102f, 94f, 86f, 106f, 60f, 106f)
        cubicTo(34f, 106f, 18f, 94f, 18f, 68f)
        cubicTo(18f, 42f, 34f, 22f, 60f, 22f)
        close()
    }, BodyC)
    stroke(path { moveTo(30f, 52f); cubicTo(33f, 38f, 44f, 28f, 58f, 27f) }, 5f, Color(0x73FFFFFF))
    oval(BellyC, 60f, 86f, 23f, 16f)
    oval(Color(0x73FF4F7A), 38f, 68f, 6f, 4f)
    oval(Color(0x73FF4F7A), 82f, 68f, 6f, 4f)

    when (m) {
        Mood.HAPPY -> {
            stroke(path { moveTo(41f, 58f); quadraticBezierTo(48f, 50f, 55f, 58f); moveTo(65f, 58f); quadraticBezierTo(72f, 50f, 79f, 58f) }, 4f)
            drawPath(path { moveTo(53f, 71f); quadraticBezierTo(60f, 79f, 67f, 71f); close() }, MouthC)
        }
        Mood.OK -> {
            drawCircle(Ink, 5.5f, Offset(48f, 57f)); drawCircle(Ink, 5.5f, Offset(72f, 57f))
            drawCircle(Color.White, 1.8f, Offset(50f, 55f)); drawCircle(Color.White, 1.8f, Offset(74f, 55f))
            stroke(path { moveTo(54f, 71f); quadraticBezierTo(60f, 76f, 66f, 71f) }, 3f)
        }
        Mood.SLEEPY -> {
            stroke(path { moveTo(41f, 57f); lineTo(55f, 57f); moveTo(65f, 57f); lineTo(79f, 57f) }, 4f)
            stroke(path { moveTo(43f, 60f); quadraticBezierTo(48f, 64f, 53f, 60f); moveTo(67f, 60f); quadraticBezierTo(72f, 64f, 77f, 60f) }, 2.5f)
            oval(MouthC, 60f, 74f, 4f, 5f)
        }
        Mood.SLEEP -> {
            stroke(path { moveTo(41f, 57f); quadraticBezierTo(48f, 64f, 55f, 57f); moveTo(65f, 57f); quadraticBezierTo(72f, 64f, 79f, 57f) }, 4f)
            stroke(path { moveTo(56f, 73f); quadraticBezierTo(60f, 75f, 64f, 73f) }, 3f)
        }
        Mood.SAD -> {
            stroke(path { moveTo(40f, 49f); lineTo(52f, 53f); moveTo(80f, 49f); lineTo(68f, 53f) }, 3f)
            drawCircle(Ink, 5f, Offset(48f, 59f)); drawCircle(Ink, 5f, Offset(72f, 59f))
            drawPath(path { moveTo(80f, 64f); quadraticBezierTo(83f, 70f, 80f, 73f); quadraticBezierTo(77f, 70f, 80f, 64f); close() }, Color(0xFF6CC4FF))
            stroke(path { moveTo(53f, 76f); quadraticBezierTo(60f, 70f, 67f, 76f) }, 3f)
        }
    }
    oval(DarkC, 44f, 105f, 10f, 5f)
    oval(DarkC, 76f, 105f, 10f, 5f)
}
