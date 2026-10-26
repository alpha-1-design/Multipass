package com.multipass.lockscreen.ui.lock

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * ────────────────────────────────────────────────────────────────
 *  GUARDIANS — small animated characters that stand watch over
 *  each security stage. Pure Canvas, no bitmaps, no Rive/Lottie
 *  runtime cost. Each one has an idle animation (bob / spin /
 *  blink / orbit) and reacts to pass & fail states.
 * ────────────────────────────────────────────────────────────────
 */

enum class GuardianMood { IDLE, LISTENING, PASS, FAIL }

/**
 * Picks and draws the right guardian for a stage type.
 * mood drives the reaction animations (green ring burst on PASS,
 * red glitch wobble on FAIL).
 */
@Composable
fun StageGuardian(
    kind: String,             // "password" | "pin" | "voice" | "question" | "biometric"
    mood: GuardianMood,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    when (kind) {
        "voice" -> VoiceSentinel(mood, accent, modifier)
        "question" -> QuestionOracle(mood, accent, modifier)
        "biometric" -> BiometricGolem(mood, accent, modifier)
        "pin" -> NumericSentry(mood, accent, modifier)
        else -> KeyKeeper(mood, accent, modifier)
    }
}

/* Shared breathing transition used by every guardian */
@Composable
private fun guardianPhase(periodMs: Int = 3200): Float {
    val t = rememberInfiniteTransition(label = "guardian")
    val p by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Reverse),
        label = "p"
    )
    return p
}

@Composable
private fun guardianSpin(periodMs: Int = 14_000): Float {
    val t = rememberInfiniteTransition(label = "spin")
    val s by t.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = "s"
    )
    return s
}

/** Mood-driven colour shift for accents/rings */
private fun moodColor(mood: GuardianMood, base: Color): Color = when (mood) {
    GuardianMood.PASS -> Color(0xFF6BE58B)
    GuardianMood.FAIL -> Color(0xFFFF6B6B)
    GuardianMood.LISTENING -> base.copy(alpha = 1f)
    GuardianMood.IDLE -> base
}

/** Expanding celebration/distress ring drawn on state changes */
private fun DrawScope.moodRing(cx: Float, cy: Float, r: Float, mood: GuardianMood, phase: Float) {
    if (mood == GuardianMood.PASS || mood == GuardianMood.FAIL) {
        val col = moodColor(mood, Color.White)
        drawCircle(
            color = col.copy(alpha = 0.55f * (1f - phase)),
            radius = r * (0.9f + 0.5f * phase),
            center = Offset(cx, cy),
            style = Stroke(width = 3f)
        )
    }
}

// ── 1. KEY KEEPER ────────────────────────────────────────────────
// A little round robot with an antenna, bobbing gently; its visor
// scans left-right while idle, locks bright green on PASS.
@Composable
private fun KeyKeeper(mood: GuardianMood, accent: Color, modifier: Modifier) {
    val bob = guardianPhase(2600)
    val spin = guardianSpin(16_000)
    val col = moodColor(mood, accent)
    Canvas(modifier) {
        val cx = size.width / 2f
        val bodyR = size.minDimension * 0.30f
        val cy = size.height / 2f - (bob - 0.5f) * size.minDimension * 0.07f
        val wobble = if (mood == GuardianMood.FAIL) sin(bob * 40f) * 6f else 0f

        // halo ring
        rotate(spin, pivot = Offset(cx, cy)) {
            drawCircle(
                brush = Brush.sweepGradient(listOf(col.copy(alpha = 0.0f), col.copy(alpha = 0.65f))),
                radius = bodyR * 1.55f, center = Offset(cx, cy),
                style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 22f)))
            )
        }

        // antenna
        translate(wobble) {
            drawLine(
                col, Offset(cx, cy - bodyR),
                Offset(cx, cy - bodyR * 1.45f), strokeWidth = 3f, cap = StrokeCap.Round
            )
            drawCircle(color = col, radius = bodyR * 0.12f, center = Offset(cx, cy - bodyR * 1.5f))
        }

        // body
        drawCircle(brush = Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.07f)),
            Offset(cx, cy), bodyR * 1.6f
        ), radius = bodyR, center = Offset(cx + wobble, cy))
        drawCircle(color = col.copy(alpha = 0.85f), radius = bodyR,
            center = Offset(cx + wobble, cy), style = Stroke(width = 2f))

        // visor eye — scanning pupil
        val visorW = bodyR * 1.1f
        val visorH = bodyR * 0.42f
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.55f),
            topLeft = Offset(cx - visorW / 2f + wobble, cy - visorH / 2f),
            size = Size(visorW, visorH),
            androidx.compose.ui.geometry.CornerRadius(visorH / 2f)
        )
        val pupilX = when (mood) {
            GuardianMood.PASS -> cx + wobble
            GuardianMood.FAIL -> cx + wobble + sin(bob * 30f) * visorW * 0.3f
            else -> cx + wobble + sin(bob * PI.toFloat() * 2f) * visorW * 0.28f
        }
        drawCircle(color = col, radius = visorH * 0.30f, center = Offset(pupilX, cy))

        moodRing(cx, cy, bodyR * 1.5f, mood, bob)
    }
}

// ── 2. VOICE SENTINEL ────────────────────────────────────────────
// Concentric sound-wave rings pulsing outward from a mic-core.
// Rings race faster and glow while LISTENING.
@Composable
private fun VoiceSentinel(mood: GuardianMood, accent: Color, modifier: Modifier) {
    val wave = guardianPhase(if (mood == GuardianMood.LISTENING) 1400 else 2800)
    val col = moodColor(mood, accent)
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = size.minDimension * 0.46f

        // outward travelling waves
        for (i in 0 until 3) {
            val p = ((wave + i / 3f) % 1f)
            drawCircle(
                color = col.copy(alpha = 0.5f * (1f - p)),
                radius = maxR * (0.35f + 0.65f * p),
                center = Offset(cx, cy),
                style = Stroke(width = 2.5f)
            )
        }
        // core disc + waveform bars
        drawCircle(brush = Brush.radialGradient(listOf(col.copy(alpha = 0.5f), col.copy(alpha = 0.12f))),
            radius = maxR * 0.3f, center = Offset(cx, cy))
        val bars = 7
        for (b in 0 until bars) {
            val hgt = maxR * (0.12f + 0.22f * abs(sin(wave * PI.toFloat() * 2f + b * 0.9f)))
            val x = cx + (b - bars / 2f) * (maxR * 0.09f)
            drawLine(col, Offset(x, cy - hgt), Offset(x, cy + hgt), strokeWidth = 3f, cap = StrokeCap.Round)
        }
        moodRing(cx, cy, maxR, mood, wave)
    }
}

// ── 3. QUESTION ORACLE ───────────────────────────────────────────
// A floating crystal-ball with a slowly rotating "?" glyph inside
// and two orbiting spark particles.
@Composable
private fun QuestionOracle(mood: GuardianMood, accent: Color, modifier: Modifier) {
    val float = guardianPhase(3400)
    val spin = guardianSpin(10_000)
    val col = moodColor(mood, accent)
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f - (float - 0.5f) * size.minDimension * 0.06f
        val r = size.minDimension * 0.32f

        // orbit sparks
        translate(left = cx, top = cy) {
            for (k in 0 until 2) {
                val a = (spin + k * 180f) * PI.toFloat() / 180f
                drawCircle(color = col.copy(alpha = 0.9f), radius = r * 0.07f,
                    center = Offset(cos(a) * r * 1.45f, sin(a) * r * 0.55f))
            }
        }
        // orb
        drawCircle(brush = Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.30f), col.copy(alpha = 0.10f), Color.Transparent),
            Offset(cx - r * 0.3f, cy - r * 0.3f), r * 1.8f
        ), radius = r, center = Offset(cx, cy))
        drawCircle(color = col.copy(alpha = 0.7f), radius = r, center = Offset(cx, cy), style = Stroke(width = 2f))
        // glint
        drawArc(color = Color.White.copy(alpha = 0.6f), startAngle = 200f, sweepAngle = 50f,
            useCenter = false, topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f),
            style = Stroke(width = 3f, cap = StrokeCap.Round))
        // inner question-mark built from arcs + dot
        val hookR = r * 0.28f
        drawArc(col, startAngle = 20f, sweepAngle = 260f, useCenter = false,
            topLeft = Offset(cx - hookR, cy - hookR * 1.6f), size = Size(hookR * 2f, hookR * 2f),
            style = Stroke(width = r * 0.10f, cap = StrokeCap.Round))
        drawLine(col, Offset(cx, cy + hookR * 0.75f - r * 0.05f), Offset(cx, cy + hookR * 1.15f),
            strokeWidth = r * 0.10f, cap = StrokeCap.Round)
        drawCircle(col, radius = r * 0.06f, center = Offset(cx, cy + hookR * 1.55f))
        moodRing(cx, cy, r * 1.4f, mood, float)
    }
}

// ── 4. BIOMETRIC GOLEM ───────────────────────────────────────────
// A stoic stone face with a fingerprint spiral glowing on its
// forehead; the spiral rotates as it "reads" your print.
@Composable
private fun BiometricGolem(mood: GuardianMood, accent: Color, modifier: Modifier) {
    val pulse = guardianPhase(2200)
    val spin = guardianSpin(20_000)
    val col = moodColor(mood, accent)
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.34f

        // rounded monolith head
        drawRoundRect(brush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))
        ), topLeft = Offset(cx - r * 0.8f, cy - r), size = Size(r * 1.6f, r * 2f),
            androidx.compose.ui.geometry.CornerRadius(r * 0.55f))
        drawRoundRect(color = col.copy(alpha = 0.6f),
            topLeft = Offset(cx - r * 0.8f, cy - r), size = Size(r * 1.6f, r * 2f),
            androidx.compose.ui.geometry.CornerRadius(r * 0.55f), style = Stroke(width = 2f))

        // closed calm eyes
        val eyeY = cy + r * 0.25f
        val openness = if (mood == GuardianMood.LISTENING || mood == GuardianMood.PASS) 1f else 0.25f
        for (sx in listOf(-1f, 1f)) {
            drawLine(Color.White.copy(alpha = 0.85f),
                Offset(cx + sx * r * 0.42f - r * 0.16f, eyeY),
                Offset(cx + sx * r * 0.42f + r * 0.16f, eyeY),
                strokeWidth = r * 0.06f * openness + 2f, cap = StrokeCap.Round)
        }

        // fingerprint spiral on forehead (rotating while listening)
        translate(left = cx, top = cy - r * 0.45f) {
            rotate(if (mood == GuardianMood.LISTENING) spin * 2f else spin * 0.3f) {
                val spiral = Path()
                val turns = 3f
                val steps = 60
                spiral.moveTo(0f, 0f)
                for (s in 1..steps) {
                    val ang = (s.toFloat() / steps) * turns * 2f * PI.toFloat()
                    val rad = (s.toFloat() / steps) * r * 0.34f
                    spiral.lineTo(cos(ang) * rad, sin(ang) * rad * 0.8f)
                }
                drawPath(spiral, color = col.copy(alpha = 0.5f + 0.5f * pulse), style = Stroke(width = 2f, cap = StrokeCap.Round))
            }
        }
        moodRing(cx, cy, r * 1.3f, mood, pulse)
    }
}

// ── 5. NUMERIC SENTRY ────────────────────────────────────────────
// Four tumbling PIN dots orbiting a shield outline; digits flash
// through the shield as you'd expect a keypad sprite to do.
@Composable
private fun NumericSentry(mood: GuardianMood, accent: Color, modifier: Modifier) {
    val orbit = guardianSpin(6_000)
    val pulse = guardianPhase(1800)
    val col = moodColor(mood, accent)
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.34f

        // shield silhouette
        val shield = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r * 0.85f, cy - r * 0.55f)
            lineTo(cx + r * 0.7f, cy + r * 0.45f)
            quadraticBezierTo(cx, cy + r * 1.15f, cx, cy + r * 1.15f)
            quadraticBezierTo(cx, cy + r * 1.15f, cx - r * 0.7f, cy + r * 0.45f)
            lineTo(cx - r * 0.85f, cy - r * 0.55f)
            close()
        }
        drawPath(shield, brush = Brush.verticalGradient(
            listOf(col.copy(alpha = 0.28f), col.copy(alpha = 0.08f))))
        drawPath(shield, color = col.copy(alpha = 0.8f), style = Stroke(width = 2.5f))

        // lock keyhole inside
        drawCircle(color = col, radius = r * 0.16f, center = Offset(cx, cy - r * 0.1f))
        val key = Path().apply {
            moveTo(cx - r * 0.08f, cy)
            lineTo(cx + r * 0.08f, cy)
            lineTo(cx + r * 0.12f, cy + r * 0.42f)
            lineTo(cx - r * 0.12f, cy + r * 0.42f)
            close()
        }
        drawPath(key, color = col)

        // orbiting dots
        for (d in 0 until 4) {
            val a = (orbit + d * 90f) * PI.toFloat() / 180f
            drawCircle(
                color = col.copy(alpha = 0.45f + 0.55f * ((pulse + d * 0.25f) % 1f)),
                radius = r * 0.08f,
                center = Offset(cx + cos(a) * r * 1.35f, cy + sin(a) * r * 0.5f)
            )
        }
        moodRing(cx, cy, r * 1.4f, mood, pulse)
    }
}

private fun abs(f: Float) = if (f < 0f) -f else f
