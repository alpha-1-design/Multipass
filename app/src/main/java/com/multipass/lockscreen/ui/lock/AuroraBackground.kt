package com.multipass.lockscreen.ui.lock

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

/**
 * Aurora — the living ambient layer behind every lock screen.
 *
 * Four slow, breathing ribbons of light sweep across a deep vertical gradient,
 * plus a field of drifting stardust particles. Rendered with raw Canvas +
 * infinite transitions so it costs almost nothing on entry-level hardware
 * (Tecno Spark 30C / HiOS). The palette is derived from the active Material
 * You scheme so the animation always blends with the chosen wallpaper tint.
 */
@Composable
fun AuroraBackground(
    base: List<Color>,           // vertical gradient stops (top -> bottom)
    accentA: Color,              // ribbon colour 1 (from dynamic scheme)
    accentB: Color,              // ribbon colour 2
    starCount: Int = 46,
    intensity: Float = 1f,       // 0..1 — user "Ambient" slider
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "aurora")

    // Long, gentle master cycle for the ribbons (~24 s loop)
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = "phase"
    )
    // Breathing pulse (scale/alpha swell) ~7 s in and out
    val breathe by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(7_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "breathe"
    )
    // Slow rotation of the whole ribbon system
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(90_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = "spin"
    )
    // Twinkle cycle for stars
    val twinkle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3_500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "twinkle"
    )

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            // ── base wash ──
            drawRect(Brush.verticalGradient(base))

            // ── aurora ribbons ──
            drawRibbons(phase, breathe, spin, accentA, accentB, intensity)

            // ── stardust ──
            drawStardust(phase, twinkle, starCount, intensity)
        }
    }
}

private fun DrawScope.drawRibbons(
    phase: Float, breathe: Float, spinDeg: Float,
    a: Color, b: Color, intensity: Float,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h * 0.42f

    rotate(spinDeg * 0.06f, pivot = Offset(cx, cy)) {
        for (i in 0 until 4) {
            val t = phase * 2f * Math.PI.toFloat() + i * (Math.PI.toFloat() / 2f)
            val yBase = h * (0.30f + 0.12f * i)
            val amp = h * 0.085f * (0.7f + 0.5f * breathe)
            val color = if (i % 2 == 0) a else b
            val alpha = (0.16f + 0.10f * sin(t) + 0.06f * breathe) * intensity

            // build a smooth sine path across the width
            val path = androidx.compose.ui.graphics.Path().apply {
                val steps = 42
                moveTo(-w * 0.1f, yBase + amp * sin(t))
                for (s in 0..steps) {
                    val x = -w * 0.1f + (w * 1.2f) * (s.toFloat() / steps)
                    val k = s.toFloat() / steps
                    val y = yBase +
                        amp * sin(t + k * 5.2f) +
                        (amp * 0.45f) * cos(t * 0.7f + k * 8.4f)
                    lineTo(x, y)
                }
            }
            // soft glow pass + bright core pass
            drawPath(path, color.copy(alpha = alpha * 0.5f), style = Stroke(width = 46f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            drawPath(path, color.copy(alpha = alpha), style = Stroke(width = 16f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }

    // faint dashed orbit ring around the centre for depth
    val r = minOf(w, h) * 0.42f
    drawCircle(
        brush = Brush.sweepGradient(listOf(a.copy(alpha = 0.05f * intensity), b.copy(alpha = 0.12f * intensity), a.copy(alpha = 0.05f * intensity))),
        radius = r, center = Offset(cx, cy),
        style = Stroke(
            width = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 34f), phase * 52f)
        )
    )
}

/** deterministic pseudo-random so particle field is stable across recompositions */
private fun hash(n: Int): Float {
    val x = sin(n * 127.1f) * 43758.5453f
    return x - kotlin.math.floor(x)
}

private fun DrawScope.drawStardust(phase: Float, twinkle: Float, count: Int, intensity: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val sx = hash(i * 3 + 1)
        val sy = hash(i * 3 + 2)
        val sr = hash(i * 3 + 3)
        // drift upward slowly and wrap
        val y = (sy * h - phase * h * (0.06f + 0.10f * sr)) % h
        val x = sx * w + sin(phase * 2f * Math.PI.toFloat() + i) * 6f
        val radius = 0.8f + sr * 2.1f
        val flicker = 0.35f + 0.65f * ((twinkle + sr) % 1f)
        drawCircle(
            color = Color.White.copy(alpha = 0.30f * flicker * intensity),
            radius = radius,
            center = Offset(x, if (y < 0) y + h else y)
        )
    }
}
