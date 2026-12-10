package com.multipass.lockscreen.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * A deliberate-action button: the confirmation fires only after the user
 * holds through the whole progress run. Used for ending a lockdown early.
 *
 * Deliberately NOT a Material Button with pointerInput stacked on top —
 * the Button's internal click handler and the custom gesture fight over
 * the first touch (the onboarding hold-to-commit bug). A plain Box that
 * owns the whole gesture stream cannot lose that race.
 */
@Composable
fun HoldToConfirm(
    label: String,
    holdingLabel: String = "Keep holding…",
    modifier: Modifier = Modifier,
    onConfirmed: () -> Unit,
) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        val steps = 18
        for (i in 1..steps) {
            delay(50)
            progress = i / steps.toFloat()
        }
        holding = false
        onConfirmed()
    }

    val base = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(base.copy(alpha = 0.30f))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    holding = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            if (event.changes.any { it.isConsumed }) break
                        }
                    } finally {
                        holding = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(52.dp)
                    .background(base),
            )
        }
        Text(
            if (holding) holdingLabel else label,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
