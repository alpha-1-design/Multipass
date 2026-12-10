package com.multipass.lockscreen.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.util.AttemptThrottle

/**
 * The lock in front of everything that could undo the plan: the guard
 * switch, the rules, the PIN itself. Only the user's own PIN opens it.
 *
 * If no PIN exists yet, the gate opens on its own — otherwise a person
 * without a PIN could never reach the screen that creates one.
 */
@Composable
fun PinGate(title: String, onUnlock: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val vault = remember { PasswordVault(app) }
    val throttle = remember { AttemptThrottle(app) }
    val hasPin = remember { vault.list().any { it.label.equals("PIN", true) } }

    var entry by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(hasPin) { if (!hasPin) onUnlock() }
    if (!hasPin) return

    fun submit() {
        if (throttle.isActive) {
            error = "Too many tries. Wait ${throttle.remainingSeconds} s."
            return
        }
        if (entry.length < 4) {
            error = "At least 4 digits."
            return
        }
        if (vault.verifyPin(entry)) {
            throttle.onSuccess()
            onUnlock()
        } else {
            throttle.onFailure()
            entry = ""
            error = if (throttle.isActive) "Wrong. Wait ${throttle.remainingSeconds} s."
                    else "Wrong PIN. Try again."
        }
    }

    fun press(key: String) {
        if (throttle.isActive) {
            error = "Too many tries. Wait ${throttle.remainingSeconds} s."
            return
        }
        when (key) {
            "⌫" -> if (entry.isNotEmpty()) entry = entry.dropLast(1)
            "OK" -> submit()
            else -> if (entry.length < 8) {
                entry += key
                // Six digits or more finish themselves, like the block
                // screen keypad. Shorter PINs need the OK key.
                if (entry.length >= 6) submit()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            "Enter your PIN to continue",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            if (entry.isEmpty()) "· · · ·" else "●".repeat(entry.length),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 24.dp),
        )
        if (error.isNotBlank()) {
            Text(
                error,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("⌫", "0", "OK"),
        )
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { key ->
                        val isAction = key == "OK" || key == "⌫"
                        Box(
                            Modifier
                                .size(width = 74.dp, height = 60.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { press(key) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                key,
                                fontSize = if (isAction) 15.sp else 22.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
