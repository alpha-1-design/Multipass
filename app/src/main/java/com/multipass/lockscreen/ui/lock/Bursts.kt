package com.multipass.lockscreen.ui.lock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.runtime.getValue
import kotlin.math.cos
import kotlin.math.sin

/**
 * One-shot celebratory confetti burst — fires when the final stage
 * passes. 90 pieces, physics-lite (gravity + spin + fade), rendered
 * on a single Canvas so it stays smooth on entry-level GPUs.
 */
@Composable
fun ConfettiBurst(
    trigger: Int,                     // increment to fire; 0 = never fired yet
    palette: List<Color>,
    modifier: Modifier = Modifier,
) {
    if (trigger == 0) return
    val progress = remember(trigger) { Animatable(0f) }
    // deterministic piece seeds
    val pieces = remember(trigger) {
        List(90) { i ->
            BurstPiece(
                angle = (i * 137.5f).mod(360f) * Math.PI.toFloat() / 180f,
                speed = 0.35f + frac(i * 7.1f) * 0.65f,
                size = 4f + frac(i * 3.7f) * 8f,
                spin = frac(i * 11.3f) * 720f - 360f,
                colorIdx = i % palette.size,
                elongated = frac(i * 5.9f) > 0.5f,
                delayFrac = frac(i * 2.3f) * 0.15f,
            )
        }
    }
    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1600, easing = LinearOutSlowInEasing))
    }
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height * 0.42f
        val g = size.height * 0.9f
        pieces.forEach { p ->
            val local = ((progress.value - p.delayFrac) / (1f - p.delayFrac)).coerceIn(0f, 1f)
            if (local <= 0f) return@forEach
            val t = local
            val dist = p.speed * minOf(size.width, size.height) * 0.85f * t
            val x = cx + cos(p.angle) * dist
            val y = cy + sin(p.angle) * dist * 0.55f + g * t * t * 0.45f
            val alpha = (1f - t * t).coerceIn(0f, 1f)
            drawPiece(x, y, p.size, p.spin * t, palette[p.colorIdx].copy(alpha = alpha), p.elongated)
        }
    }
}

private data class BurstPiece(
    val angle: Float, val speed: Float, val size: Float, val spin: Float,
    val colorIdx: Int, val elongated: Boolean, val delayFrac: Float,
)

private fun DrawScope.drawPiece(x: Float, y: Float, s: Float, rotDeg: Float, c: Color, long: Boolean) {
    withTransform({
        translate(x, y); rotate(rotDeg)
    }) {
        if (long) drawRect(c, Offset(-s * 0.25f, -s), Size(s * 0.5f, s * 2f))
        else drawCircle(c, radius = s * 0.5f)
    }
}

private fun frac(f: Float) = f - kotlin.math.floor(f)

/**
 * Distress shards — angular red/white fragments that scatter outward
 * on every failed attempt (the visual "glitch" moment).
 */
@Composable
fun GlitchShards(
    trigger: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    if (trigger == 0) return
    val progress = remember(trigger) { Animatable(0f) }
    val shards = remember(trigger) {
        List(26) { i ->
            Triple(
                (i * 155f).mod(360f) * Math.PI.toFloat() / 180f,   // angle
                0.5f + frac(i * 9.3f) * 0.5f,                       // speed
                10f + frac(i * 4.1f) * 26f,                         // length
            )
        }
    }
    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(520, easing = LinearOutSlowInEasing))
    }
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        shards.forEachIndexed { i, (a, sp, len) ->
            val d = sp * size.minDimension * 0.5f * progress.value
            val alpha = (1f - progress.value) * (if (i % 3 == 0) 0.9f else 0.5f)
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(cx + cos(a) * d * 0.6f, cy + sin(a) * d * 0.6f),
                end = Offset(cx + cos(a) * (d * 0.6f + len), cy + sin(a) * (d * 0.6f + len)),
                strokeWidth = 2.5f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

/**
 * LivingStageRing — animated progress ring around the current stage
 * guardian. Arc segments fill clockwise as stages are completed,
 * with a soft rotating highlight on the active segment.
 */
@Composable
fun LivingStageRing(
    total: Int,
    completed: Int,
    active: Boolean,
    accent: Color,
    success: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "ring")
    val sweep by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart),
        label = "sweep"
    )
    val filled = animateFloatAsState(
        targetValue = if (total == 0) 0f else completed.toFloat() / total,
        animationSpec = tween(700, easing = LinearOutSlowInEasing),
        label = "fill"
    )
    Canvas(modifier) {
        val r = size.minDimension * 0.44f
        val c = Offset(size.width / 2f, size.height / 2f)
        // track
        drawCircle(color = Color.White.copy(alpha = 0.14f), radius = r, center = c,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f))
        // completed arc — gradient approximated with two stacked arcs
        if (filled.value > 0f) {
            drawArc(
                color = accent.copy(alpha = 0.9f),
                startAngle = -90f, sweepAngle = 360f * filled.value, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            drawArc(
                color = success.copy(alpha = 0.95f),
                startAngle = -90f, sweepAngle = 360f * filled.value * 0.6f, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
        // rotating scanner highlight while waiting for input
        if (active) {
            drawArc(
                color = Color.White.copy(alpha = 0.55f),
                startAngle = sweep, sweepAngle = 40f, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
        // tick marks per stage
        for (t in 0 until total) {
            val a = (-90f + 360f * t / total) * Math.PI.toFloat() / 180f
            val p1 = Offset(c.x + cos(a) * (r - 9f), c.y + sin(a) * (r - 9f))
            val p2 = Offset(c.x + cos(a) * (r + 9f), c.y + sin(a) * (r + 9f))
            drawLine(Color.White.copy(alpha = if (t < completed) 0.9f else 0.25f), p1, p2, 3f)
        }
    }
}
