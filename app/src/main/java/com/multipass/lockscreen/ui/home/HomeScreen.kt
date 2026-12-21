package com.multipass.lockscreen.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.ui.common.AppIcon
import com.multipass.lockscreen.ui.common.TierChip
import com.multipass.lockscreen.ui.common.fmtMin
import com.multipass.lockscreen.widget.WidgetUpdater
import com.multipass.lockscreen.ui.common.tierColor
import com.multipass.lockscreen.usage.UsageRepo
import kotlinx.coroutines.delay
import java.util.Calendar

/** Today: what you used, what is left, and a one-tap session. */
@Composable
fun HomeScreen(profile: FocusProfile, rules: RuleStore, onGoApps: () -> Unit) {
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
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            reload++
        }
    }

    val all = remember(reload) { rules.all() }
    val usage = remember(reload) { UsageRepo.minutesTodayAll(context) }
    val usedOf: (String) -> Int = { pkg -> profile.usedMinutes(pkg, usage[pkg] ?: 0) }

    val limited = all
        .filter { it.enabled && it.tier != Tier.ESSENTIAL }
        .sortedByDescending { usedOf(it.pkg) }
    val totalLimit = limited.sumOf { it.limitMin }
    val totalUsed = limited.filter { it.limitMin > 0 }.sumOf { usedOf(it.pkg).coerceAtMost(it.limitMin) }

    val hasUsage = UsageRepo.hasAccess(context)
    val hasOverlay = Settings.canDrawOverlays(context)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = greeting(profile.ownerName),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 22.dp),
            )
            Text(
                text = "You set these rules. I only hold the door.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
        }

        item { HeroCard(totalUsed, totalLimit, limited.size, onGoApps) }

        item { SessionCard(profile = profile, rules = rules, onChanged = { reload++ }) }

        if (!hasUsage || !hasOverlay) {
            item { PermissionCard(hasUsage = hasUsage, hasOverlay = hasOverlay, context = context) }
        }

        item {
            Text(
                "Your apps today",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (limited.isEmpty()) {
            item {
                Card {
                    Column(Modifier.padding(18.dp)) {
                        Text("No limits yet", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Pick the apps that steal your time. I will ask why, then hold them for you.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Button(onClick = onGoApps, modifier = Modifier.padding(top = 12.dp)) {
                            Text("Pick apps")
                        }
                    }
                }
            }
        }

        items(limited, key = { it.pkg }) { rule ->
            AppUsageRow(rule = rule, used = usedOf(rule.pkg))
        }

        item {
            Text(
                "Android lets an app cover another app, not stop it. MultiPass checks every second " +
                    "and covers the app you limited. It is a strong fence, not a jail.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun HeroCard(used: Int, limit: Int, appCount: Int, onGoApps: () -> Unit) {
    val fraction = if (limit > 0) (used.toFloat() / limit).coerceIn(0f, 1f) else 0f
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.surfaceVariant,
                        )
                    )
                )
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LockClock, contentDescription = null)
                Text(
                    "  Time you gave yourself today",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 10.dp)) {
                Text(
                    fmtMin(limit - used),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "  left of ${fmtMin(limit)}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .padding(top = 2.dp),
            )
            Text(
                "Across $appCount app${if (appCount == 1) "" else "s"} with a limit.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
            if (limit == 0) {
                TextButton(onClick = onGoApps) { Text("Set the first limit") }
            }
        }
    }
}

@Composable
private fun SessionCard(profile: FocusProfile, rules: RuleStore, onChanged: () -> Unit) {
    val context = LocalContext.current
    val active = profile.sessionActive()
    val apps = profile.sessionApps()
    Card {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null)
                Text(
                    if (active) "  Session running" else "  Lock the feed",
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (active) {
                val end = profile.sessionEnd()
                Text(
                    "Closed until ${PolicyEngine.clock(end)} · ${apps.size} app${if (apps.size == 1) "" else "s"}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                val label = profile.sessionLabel()
                if (label.isNotBlank()) {
                    Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = {
                        profile.endSession()
                        onChanged()
                        WidgetUpdater.updateAll(context)
                    },
                    modifier = Modifier.padding(top = 12.dp),
                ) { Text("End session") }
            } else {
                Text(
                    "Focus sessions close the heavy apps with no exit. Pick how long.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    listOf(15, 25, 45).forEach { minutes ->
                        FilledTonalButton(
                            onClick = {
                                val targets = rules.all()
                                    .filter {
                                        it.enabled &&
                                            (it.tier == Tier.BRUTAL || it.tier == Tier.HEAVY)
                                    }
                                    .map { it.pkg }
                                    .toSet()
                                profile.startSession(targets, minutes, "Deep focus")
                                GuardService.start(context)
                                onChanged()
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("$minutes min") }
                    }
                }
                Text(
                    "Needs at least one endless-feed or heavy app in your list.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(hasUsage: Boolean, hasOverlay: Boolean, context: Context) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(18.dp)) {
            Text("Two things are off", fontWeight = FontWeight.SemiBold)
            Text(
                "Without both, the block screen cannot see or cover an app.",
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            if (!hasUsage) {
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }) { Text("Give usage access") }
            }
            if (!hasOverlay) {
                Button(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Allow appear on top") }
            }
        }
    }
}

@Composable
private fun AppUsageRow(rule: AppRule, used: Int) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(rule.pkg)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(rule.label, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Text(
                    subtitle(rule, used),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rule.limitMin > 0) {
                    LinearProgressIndicator(
                        progress = { (used.toFloat() / rule.limitMin).coerceIn(0f, 1f) },
                        color = tierColor(rule.tier),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            TierChip(rule.tier)
        }
    }
}

private fun subtitle(rule: AppRule, used: Int): String {
    val parts = mutableListOf<String>()
    if (rule.limitMin > 0) parts += "${used.coerceAtMost(rule.limitMin)} of ${rule.limitMin} min"
    if (rule.hasWindow) {
        parts += "${PolicyEngine.clockMin(rule.windowStartMin)}-${PolicyEngine.clockMin(rule.windowEndMin)}"
    }
    if (rule.hasQuiet) parts += "quiet ${PolicyEngine.clockMin(rule.quietStartMin)}-${PolicyEngine.clockMin(rule.quietEndMin)}"
    if (rule.workMode) parts += "work hours open"
    if (parts.isEmpty()) parts += "Watching only"
    return parts.joinToString(" · ")
}

private fun greeting(name: String): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val part = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Late again"
    }
    return if (name.isBlank()) part else "$part, $name"
}
