package com.multipass.lockscreen.ui.settings

import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build

import androidx.annotation.RequiresApi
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.multipass.lockscreen.admin.MultipassAdminReceiver
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.LockdownStore
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.service.FocusCallScreeningService
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.service.WebFenceVpnService
import com.multipass.lockscreen.ui.common.HoldToConfirm
import com.multipass.lockscreen.ui.common.fmtRemaining
import com.multipass.lockscreen.util.AttemptThrottle
import com.multipass.lockscreen.usage.UsageRepo
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(profile: FocusProfile, rules: RuleStore) {
    val context = LocalContext.current
    val app = context.applicationContext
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
    val webFenceRunning = remember(reload) { WebFenceVpnService.isRunning(context) }
    val roleManager = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(RoleManager::class.java)
        } else {
            null
        }
    }
    val callRoleHeld = remember(reload, roleManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            roleManager?.callScreeningHeld() == true
        } else {
            false
        }
    }
    var showPin by remember { mutableStateOf(false) }
    val vault = remember { PasswordVault(app) }
    val hasPin = remember(reload) { vault.list().any { it.label.equals("PIN", true) } }
    var name by remember { mutableStateOf(profile.ownerName) }
    var confirmReset by remember { mutableStateOf(false) }

    val dpm = remember {
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    }
    val adminComponent = remember {
        ComponentName(context, MultipassAdminReceiver::class.java)
    }
    val isAdmin = remember(reload) { dpm?.isAdminActive(adminComponent) == true }

    val lockdown = remember { LockdownStore(app) }
    // A ticking clock so the remaining time and the active/inactive switch
    // refresh while this screen is open.
    var lockdownNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            lockdownNow = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val lockdownActive = remember(lockdownNow) { lockdown.active }
    var chosenMinutes by remember { mutableStateOf(60) }
    var lockdownNote by remember { mutableStateOf("") }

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

        Text("Boundaries", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Card {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Web fence", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (webFenceRunning) "DNS is using a family filter."
                            else "Points DNS at 1.1.1.3, which blocks known adult domains by category.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = webFenceRunning,
                        onCheckedChange = { on ->
                            if (on) {
                                val consent = VpnService.prepare(context)
                                if (consent != null) {
                                    context.startActivity(consent)
                                } else {
                                    WebFenceVpnService.start(context)
                                }
                            } else {
                                WebFenceVpnService.stop(context)
                                profile.webFenceEnabled = false
                            }
                            reload++
                        },
                    )
                }
                Text(
                    "Android Private DNS or in-app DoH can bypass this. Turn Private DNS off for the filter to stay in charge.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        Card {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Call shield", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Silences incoming calls during a focus session, or all the time when left on.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = profile.callShieldEnabled,
                        onCheckedChange = {
                            profile.callShieldEnabled = it
                            reload++
                        },
                    )
                }
                if (!callRoleHeld && roleManager != null) {
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                roleManager.requestCallScreening()?.let { context.startActivity(it) }
                            }
                        },
                        modifier = Modifier.padding(top = 10.dp),
                    ) { Text("Make MultiPass the call screening app") }
                } else if (callRoleHeld) {
                    Text(
                        "Call screening is active. Focus sessions block incoming calls; the call shield silences the ring where the phone supports it.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        Text("Escape PIN", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Card {
            Column(Modifier.padding(18.dp)) {
                Text(
                    if (hasPin) "A PIN is set. It opens a limited app for 5 minutes " +
                        "and unlocks the protected screens here."
                    else "No PIN yet. Without it you cannot get into a limited app " +
                        "or the protected screens.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { showPin = true },
                    modifier = Modifier.padding(top = 10.dp)
                ) { Text(if (hasPin) "Change PIN" else "Set PIN") }
            }
        }

        Text("Lockdown", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Card {
            Column(Modifier.padding(18.dp)) {
                if (lockdownActive) {
                    Text("The whole phone is resting", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Until ${PolicyEngine.clock(lockdown.untilMillis)} — " +
                            "${fmtRemaining(lockdown.remainingMillis(lockdownNow))} left. " +
                            "Every app is covered. Reading and the focus videos stay open.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (lockdown.reason.isNotBlank()) {
                        Text(
                            "You told me: \"${lockdown.reason}\"",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    HoldToConfirm(
                        label = "Hold to end the lockdown",
                        holdingLabel = "This ends it early — keep holding…",
                        modifier = Modifier.padding(top = 14.dp),
                        onConfirmed = {
                            lockdown.end()
                            reload++
                        },
                    )
                } else {
                    Text(
                        "For the critical hours — exam week, a deadline, a retreat. " +
                            "Lockdown covers EVERY app on the phone for the whole time. " +
                            "No passes, no per-app escapes. The reading room and the " +
                            "focus videos stay open.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Pick a length",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth(),
                    ) {
                        listOf(30, 60, 180).forEach { m -> DurationChip(m, chosenMinutes) { chosenMinutes = it } }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        listOf(360, 720, 1440).forEach { m -> DurationChip(m, chosenMinutes) { chosenMinutes = it } }
                    }
                    OutlinedTextField(
                        value = lockdownNote,
                        onValueChange = { lockdownNote = it.take(120) },
                        label = { Text("Why? (shown on the block screen)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    Button(
                        onClick = {
                            lockdown.start(chosenMinutes, lockdownNote)
                            GuardService.start(context)
                            if (isAdmin) dpm?.lockNow()
                            lockdownNote = ""
                            reload++
                        },
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text("Start the lockdown") }
                    if (!isAdmin) {
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                                        putExtra(
                                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                            "MultiPass uses screen lock for one thing: switching " +
                                                "the screen off when a lockdown starts. No wipe, " +
                                                "no password rules, nothing else."
                                        )
                                    }
                                )
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) { Text("Also switch the screen off on start") }
                        Text(
                            "Needs device admin. MultiPass uses it for locking the screen " +
                                "at lockdown start — nothing more.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else {
                        Text(
                            "Screen lock ready ✓ — starting a lockdown switches the screen off.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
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
            hasPin = hasPin,
            vault = vault,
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
            text = { Text("All limits and quiet hours are removed. Your PIN stays. " +
                "An active lockdown keeps running until its time is up.") },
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
private fun DurationChip(minutes: Int, chosen: Int, onPick: (Int) -> Unit) {
    val label = when (minutes) {
        30 -> "30 min"
        60 -> "1 hour"
        180 -> "3 hours"
        360 -> "6 hours"
        720 -> "12 hours"
        1440 -> "24 hours"
        else -> "$minutes min"
    }
    FilterChip(
        selected = chosen == minutes,
        onClick = { onPick(minutes) },
        label = { Text(label) },
    )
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

/**
 * Set or change the escape PIN. Changing an existing PIN first asks for the
 * current one — the tab gate protects the screen, but the dialog itself
 * should not trust that.
 */
@Composable
private fun PinDialog(
    hasPin: Boolean,
    vault: PasswordVault,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val throttle = remember { AttemptThrottle(app) }
    var currentOk by remember { mutableStateOf(!hasPin) }
    var current by remember { mutableStateOf("") }
    var currentError by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length in 4..8 && first == second && first.all { it.isDigit() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasPin) "Change your escape PIN" else "Set your escape PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!currentOk) {
                    Text("First, prove it is you. Enter the current PIN.", fontSize = 13.sp)
                    OutlinedTextField(
                        value = current,
                        onValueChange = { value -> current = value.filter { it.isDigit() }.take(8) },
                        label = { Text("Current PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    if (currentError.isNotBlank()) {
                        Text(currentError, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(
                        enabled = current.length >= 4 && !throttle.isActive,
                        onClick = {
                            if (throttle.isActive) {
                                currentError = "Too many tries. Wait ${throttle.remainingSeconds} s."
                            } else if (vault.verifyPin(current)) {
                                throttle.onSuccess()
                                currentOk = true
                            } else {
                                throttle.onFailure()
                                current = ""
                                currentError = if (throttle.isActive)
                                    "Wrong. Wait ${throttle.remainingSeconds} s."
                                else "Wrong PIN. Try again."
                            }
                        },
                    ) { Text("Continue") }
                } else {
                    Text(
                        "4 to 8 digits. Someone who knows this PIN can open a limited app " +
                            "for 5 minutes and reach the protected screens.",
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = currentOk && valid,
                onClick = { onSave(first) },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun RoleManager.callScreeningHeld(): Boolean =
    isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

@RequiresApi(Build.VERSION_CODES.Q)
private fun RoleManager.requestCallScreening(): Intent? =
    createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)

