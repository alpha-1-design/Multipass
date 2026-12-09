package com.multipass.lockscreen.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.usage.UsageRepo

@Composable
fun SettingsScreen(profile: FocusProfile, rules: RuleStore) {
    val context = LocalContext.current
    var reload by remember { mutableStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reload++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val hasUsage = UsageRepo.hasAccess(context)
    val hasOverlay = Settings.canDrawOverlays(context)
    var showPin by remember { mutableStateOf(false) }
    val vault = remember { PasswordVault(context.applicationContext) }
    val hasPin = remember(reload) { vault.list().any { it.label.equals("PIN", true) } }
    var name by remember { mutableStateOf(profile.ownerName) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "Settings",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 22.dp),
        )

        Card {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Guard is on", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Watch the app in front and close limited apps.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = profile.guardEnabled,
                        onCheckedChange = { on ->
                            profile.guardEnabled = on
                            if (on) GuardService.start(context) else GuardService.stop(context)
                            reload++
                        },
                    )
                }
            }
        }

        Text("Access", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        AccessRow(
            title = "Usage access",
            detail = "Lets MultiPass see which app is in front. It is the only way to know.",
            granted = hasUsage,
            action = "Open",
            onOpen = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
        )
        AccessRow(
            title = "Appear on top",
            detail = "Lets the block screen draw over the app you limited.",
            granted = hasOverlay,
            action = "Open",
            onOpen = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            },
        )
        AccessRow(
            title = "Battery not optimised",
            detail = "Some phones kill the guard in the background. Turn this off for MultiPass.",
            granted = true,
            action = "Battery settings",
            onOpen = {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            },
        )

        Text("Escape PIN", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Card {
            Column(Modifier.padding(18.dp)) {
                Text(
                    if (hasPin) "A PIN is set. It opens a limited app for 5 minutes."
                    else "No PIN yet. Without it you cannot get into a limited app.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { showPin = true },
                    modifier = Modifier.padding(top = 10.dp)
                ) { Text(if (hasPin) "Change PIN" else "Set PIN") }
            }
        }

        Text("You", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                profile.ownerName = it
            },
            label = { Text("Your name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("The plan", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Card {
            Column(Modifier.padding(18.dp)) {
                Text(
                    "${rules.all().count { it.enabled }} app${if (rules.all().count { it.enabled } == 1) "" else "s"} under a rule.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { confirmReset = true },
                    modifier = Modifier.padding(top = 10.dp),
                ) { Text("Delete all rules and start again") }
            }
        }

        Text(
            "MultiPass sees app names and use time. It never reads your messages, " +
                "your screen, or your files. Your PIN is stored as a salted hash.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 28.dp),
        )
    }

    if (showPin) {
        PinDialog(
            onDismiss = { showPin = false },
            onSave = { pin ->
                vault.list().filter { it.label.equals("PIN", true) }
                    .forEach { vault.remove(it.id) }
                vault.add("PIN", pin)
                showPin = false
                reload++
            },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Start again?") },
            text = { Text("All limits and quiet hours are removed. Your PIN stays.") },
            confirmButton = {
                TextButton(onClick = {
                    rules.all().forEach { rules.remove(it.pkg) }
                    profile.endSession()
                    profile.committed = false
                    profile.onboardingDone = false
                    confirmReset = false
                    reload++
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Keep") }
            },
        )
    }
}

@Composable
private fun AccessRow(
    title: String,
    detail: String,
    granted: Boolean,
    action: String,
    onOpen: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "$title${if (granted) " ✓" else ""}",
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                )
                Text(
                    detail,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onOpen) { Text(action) }
        }
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length in 4..8 && first == second && first.all { it.isDigit() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set your escape PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "4 to 8 digits. Someone who knows this PIN can open a limited app for 5 minutes.",
                    fontSize = 13.sp,
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { value ->
                        first = value.filter { it.isDigit() }.take(8)
                    },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(
                    value = second,
                    onValueChange = { value ->
                        second = value.filter { it.isDigit() }.take(8)
                    },
                    label = { Text("Repeat PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(first) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
