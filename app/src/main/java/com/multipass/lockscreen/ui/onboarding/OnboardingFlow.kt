package com.multipass.lockscreen.ui.onboarding

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.multipass.lockscreen.applock.loadLaunchableApps
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusCatalog
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.ui.common.AppIcon
import com.multipass.lockscreen.ui.common.fmtMin
import com.multipass.lockscreen.ui.common.tierColor
import com.multipass.lockscreen.usage.UsageRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class Pick(
    val pkg: String,
    val label: String,
    val tier: Tier,
    val usedMin: Int,
)

/**
 * First run: show the idea, ask for the two permissions, then ask smart
 * questions about the apps that take the most time. The user's answers become
 * the rule, and the rule is what the block screen shows back to them.
 */
@Composable
fun OnboardingFlow(profile: FocusProfile, rules: RuleStore, onDone: () -> Unit) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(0) }
    var hasUsage by remember { mutableStateOf(UsageRepo.hasAccess(context)) }
    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasUsage = UsageRepo.hasAccess(context)
                hasOverlay = Settings.canDrawOverlays(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    var picks by remember { mutableStateOf<List<Pick>>(emptyList()) }
    val chosen = remember { mutableStateListOf<String>() }
    val drafts = remember { mutableStateMapOf<String, AppRule>() }
    var questionIndex by remember { mutableStateOf(0) }
    val queue = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        picks = withContext(Dispatchers.IO) {
            val usage = UsageRepo.minutesTodayAll(context)
            loadLaunchableApps(context).mapNotNull { app ->
                val tier = runCatching {
                    FocusCatalog.classify(
                        app.packageName,
                        context.packageManager.getApplicationInfo(app.packageName, 0).category,
                    )
                }.getOrDefault(Tier.OTHER)
                if (tier == Tier.ESSENTIAL) return@mapNotNull null
                Pick(app.packageName, app.label, tier, usage[app.packageName] ?: 0)
            }.sortedWith(
                compareBy(
                    { if (it.tier == Tier.BRUTAL) 0 else if (it.tier == Tier.HEAVY) 1 else 2 },
                    { -it.usedMin },
                    { it.label.lowercase() },
                )
            )
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant,
                    )
                )
            )
    ) {
        AnimatedContent(targetState = step, label = "onboarding") { current ->
            when (current) {
                0 -> WelcomeStep(onNext = { step = 1 })
                1 -> AccessStep(
                    hasUsage = hasUsage,
                    hasOverlay = hasOverlay,
                    onUsage = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    onOverlay = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    },
                    onNext = { step = 2 },
                )
                2 -> PickStep(
                    picks = picks,
                    chosen = chosen,
                    onToggle = { pkg ->
                        if (chosen.contains(pkg)) chosen.remove(pkg) else chosen.add(pkg)
                    },
                    onNext = {
                        queue.clear()
                        queue.addAll(chosen)
                        drafts.clear()
                        chosen.forEach { pkg ->
                            val pick = picks.firstOrNull { it.pkg == pkg } ?: return@forEach
                            drafts[pkg] = AppRule(
                                pkg = pick.pkg,
                                label = pick.label,
                                tier = pick.tier,
                                limitMin = FocusCatalog.defaultLimit(pick.tier),
                                createdAt = System.currentTimeMillis(),
                            )
                        }
                        questionIndex = 0
                        step = if (queue.isEmpty()) 4 else 3
                    },
                )
                3 -> {
                    val pkg = queue.getOrNull(questionIndex)
                    if (pkg == null) {
                        step = 4
                    } else {
                        val draft = drafts[pkg] ?: return@AnimatedContent
                        QuestionStep(
                            rule = draft,
                            usedMin = picks.firstOrNull { it.pkg == pkg }?.usedMin ?: 0,
                            index = questionIndex + 1,
                            total = queue.size,
                            onChange = { drafts[pkg] = it },
                            onNext = {
                                if (questionIndex + 1 >= queue.size) step = 4
                                else questionIndex++
                            },
                            onSkip = {
                                if (questionIndex + 1 >= queue.size) step = 4
                                else questionIndex++
                            },
                        )
                    }
                }
                4 -> PlanStep(
                    rules = drafts.values.sortedBy { it.tier },
                    onBack = { step = 3 },
                    onCommit = {
                        drafts.values.forEach { rules.upsert(it) }
                        profile.committed = true
                        step = 5
                    },
                )
                else -> PinStep(
                    onSave = { pin ->
                        val vault = PasswordVault(context.applicationContext)
                        vault.list().filter { it.label.equals("PIN", true) }
                            .forEach { vault.remove(it.id) }
                        vault.add("PIN", pin)
                        GuardService.start(context)
                        onDone()
                    },
                    onSkip = {
                        GuardService.start(context)
                        onDone()
                    },
                )
            }
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(26.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary,
                        )
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Shield,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("MultiPass", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Your time is\nyours.",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 46.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Pick the apps that eat your day. I ask you why, set a short allowance, " +
                "and cover the app when the allowance is gone.",
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )

        val points = listOf(
            "Endless feeds get 5 minutes. Heavy apps get 15.",
            "Chat apps get a work question, so work stays open.",
            "One escape PIN. It is your key, not a stranger's.",
            "No ads, no accounts, no cloud. Everything stays on this phone.",
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 22.dp),
        ) {
            points.forEach { point ->
                Row(verticalAlignment = Alignment.Top) {
                    Text("•", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        point,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }

        Button(
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Show me the apps") }
    }
}

@Composable
private fun AccessStep(
    hasUsage: Boolean,
    hasOverlay: Boolean,
    onUsage: () -> Unit,
    onOverlay: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(26.dp)
            .verticalScrollable(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Two permissions", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "I cannot see which app is open without usage access. I cannot cover an app " +
                "without appear-on-top. Both stay on this phone.",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )

        Text(
            if (hasUsage && hasOverlay) "Both permissions are on."
            else "${if (hasUsage) 1 else 0} of 2 ready",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (hasUsage && hasOverlay) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp),
        )

        PermissionCard(
            title = "Usage access",
            body = "Android gives this from a special settings page. Find MultiPass in the list and turn it on.",
            granted = hasUsage,
            onOpen = onUsage,
            modifier = Modifier.padding(top = 22.dp),
        )
        PermissionCard(
            title = "Appear on top",
            body = "This lets the block screen sit over the app you limited.",
            granted = hasOverlay,
            onOpen = onOverlay,
            modifier = Modifier.padding(top = 12.dp),
        )

        Button(
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 26.dp)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text(if (hasUsage && hasOverlay) "Done, next" else "I will do this later") }

        if (!hasUsage || !hasOverlay) {
            Text(
                "Without both, the guard is off and nothing is blocked.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    body: String,
    granted: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (granted) "On" else "Off",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (granted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                )
            }
            Text(
                body,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (!granted) {
                FilledTonalButton(
                    onClick = onOpen,
                    modifier = Modifier.padding(top = 10.dp),
                ) { Text("Open the setting") }
            }
        }
    }
}

@Composable
private fun PickStep(
    picks: List<Pick>,
    chosen: List<String>,
    onToggle: (String) -> Unit,
    onNext: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "What takes your time?",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(
            "Suggested apps are first. Turn on the ones that waste your day.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(picks, key = { it.pkg }) { pick ->
                val on = chosen.contains(pick.pkg)
                Card(
                    colors = if (on) CardDefaults.cardColors(
                        containerColor = tierColor(pick.tier).copy(alpha = 0.14f)
                    ) else CardDefaults.cardColors(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(pick.pkg)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(pick.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${FocusCatalog.defaultLimit(pick.tier)} min suggested · " +
                                    "${fmtMin(pick.usedMin)} today",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = on, onCheckedChange = { onToggle(pick.pkg) })
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
        Button(
            onClick = onNext,
            enabled = chosen.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                if (chosen.isEmpty()) "Pick at least one app"
                else "Next: ${chosen.size} app${if (chosen.size == 1) "" else "s"}"
            )
        }
    }
}

@Composable
private fun QuestionStep(
    rule: AppRule,
    usedMin: Int,
    index: Int,
    total: Int,
    onChange: (AppRule) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .verticalScrollable(),
    ) {
        Spacer(Modifier.height(30.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(rule.pkg, 56.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(rule.label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${fmtMin(usedMin)} today",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "App $index of $total",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            LinearProgressIndicator(
                progress = { index.toFloat() / total },
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50.dp)),
            )
        }

        if (rule.tier == Tier.MESSAGING) {
            Text(
                "Do you use ${rule.label} for work?",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 26.dp),
            )
            Text(
                "If yes, it stays open in your work hours and I only close it after that.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                AssistChip(
                    onClick = { onChange(rule.copy(workMode = false)) },
                    label = { Text(if (!rule.workMode) "No ✓" else "No") },
                )
                AssistChip(
                    onClick = { onChange(rule.copy(workMode = true)) },
                    label = { Text(if (rule.workMode) "Yes, for work ✓" else "Yes, for work") },
                )
            }
            if (rule.workMode) {
                Text(
                    "Open ${PolicyEngine.clockMin(rule.workStartMin)}–${PolicyEngine.clockMin(rule.workEndMin)}. " +
                        "Change the hours later in Apps.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text("After work, close it fully?", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    AssistChip(
                        onClick = { onChange(rule.copy(quietStartMin = 20 * 60, quietEndMin = 7 * 60)) },
                        label = { Text(if (rule.hasQuiet) "20:00–07:00 ✓" else "20:00–07:00") },
                    )
                    AssistChip(
                        onClick = { onChange(rule.copy(quietStartMin = -1, quietEndMin = -1)) },
                        label = { Text(if (!rule.hasQuiet) "No closed hours ✓" else "No closed hours") },
                    )
                }
            }
        }

        Text(
            "What does ${rule.label} cost you?",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(
            "I show your answer on the block screen. It is harder to argue with yourself.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            listOf("Sleep", "Study", "Focus").forEach { word ->
                FilterChip(
                    selected = rule.reason == word,
                    onClick = { onChange(rule.copy(reason = word)) },
                    label = { Text(word) },
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            listOf("Family", "Health", "My work").forEach { word ->
                FilterChip(
                    selected = rule.reason == word,
                    onClick = { onChange(rule.copy(reason = word)) },
                    label = { Text(word) },
                )
            }
        }

        if (rule.limitMin > 0) {
            Text(
                "When should your ${rule.limitMin} minutes fall?",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 26.dp),
            )
            Text(
                "Outside this window the app is closed, even when minutes are left.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val windows = listOf(
                Triple("Any time", -1, -1),
                Triple("Morning 06–12", 6 * 60, 12 * 60),
                Triple("Lunch 12–15", 12 * 60, 15 * 60),
                Triple("Evening 17–22", 17 * 60, 22 * 60),
            )
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                windows.forEach { (title, start, end) ->
                    val selected = rule.windowStartMin == start && rule.windowEndMin == end
                    AssistChip(
                        onClick = { onChange(rule.copy(windowStartMin = start, windowEndMin = end)) },
                        label = { Text(if (selected) "$title ✓" else title) },
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 26.dp, bottom = 24.dp),
        ) {
            Button(
                onClick = onNext,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Next app") }
            OutlinedButton(
                onClick = onSkip,
                modifier = Modifier.height(50.dp),
            ) { Text("Skip") }
        }
    }
}

@Composable
private fun PlanStep(rules: List<AppRule>, onBack: () -> Unit, onCommit: () -> Unit) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        val steps = 24
        for (i in 1..steps) {
            delay(50)
            progress = i / steps.toFloat()
        }
        onCommit()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "Your plan",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(
            "Read it once. Hold the button below. That is the contract.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
        Text(
            "${rules.size} apps · ${fmtMin(rules.sumOf { it.limitMin })} of daily limits",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rules, key = { it.pkg }) { rule ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(rule.pkg)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(rule.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                summary(rule),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            if (rule.limitMin > 0) "${rule.limitMin} min" else "closed",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = tierColor(rule.tier),
                        )
                    }
                }
            }
            item {
                Text(
                    "Big apps start with 5 minutes. Heavy apps with 15. Change any of it later.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
        )
        HoldToCommit(
            holding = holding,
            onPress = { holding = true },
            onRelease = { holding = false },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 8.dp),
        )
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Go back")
        }
    }
}

/**
 * The contract button.
 *
 * This is deliberately NOT a Material Button. The Button's own click
 * handler and a custom pointer handler used to fight over the first
 * touch, and on some Compose versions the hold gesture lost silently —
 * the user pressed and nothing happened. A plain Box that owns the whole
 * gesture stream cannot lose that race: the first touch is taken with
 * awaitFirstDown, held until every finger is up, and any mid-gesture
 * cancellation resets the hold in the finally block.
 */
@Composable
private fun HoldToCommit(
    holding: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primary)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onPress()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            if (event.changes.any { it.isConsumed }) break
                        }
                    } finally {
                        onRelease()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (holding) "Keep holding…" else "Hold to commit",
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun summary(rule: AppRule): String {
    val parts = mutableListOf<String>()
    if (rule.hasWindow) {
        parts += "${PolicyEngine.clockMin(rule.windowStartMin)}–${PolicyEngine.clockMin(rule.windowEndMin)}"
    }
    if (rule.hasQuiet) {
        parts += "closed ${PolicyEngine.clockMin(rule.quietStartMin)}–${PolicyEngine.clockMin(rule.quietEndMin)}"
    }
    if (rule.workMode) parts += "work hours open"
    if (rule.reason.isNotBlank()) parts += "because: ${rule.reason}"
    if (parts.isEmpty()) parts += "limit only"
    return parts.joinToString(" · ")
}

@Composable
private fun PinStep(onSave: (String) -> Unit, onSkip: () -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length in 4..8 && first == second && first.all { it.isDigit() }

    Column(
        Modifier
            .fillMaxSize()
            .padding(26.dp)
            .verticalScrollable(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Your escape PIN", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "A limited app can open again for 5 minutes if someone knows this PIN. " +
                "That someone should be only you.",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        OutlinedTextField(
            value = first,
            onValueChange = { first = it.filter { c -> c.isDigit() }.take(8) },
            label = { Text("PIN, 4 to 8 digits") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        )
        OutlinedTextField(
            value = second,
            onValueChange = { second = it.filter { c -> c.isDigit() }.take(8) },
            label = { Text("Repeat the PIN") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        Button(
            onClick = { onSave(first) },
            enabled = valid,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Turn the guard on") }
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("Set the PIN later")
        }
    }
}

/** Small modifier helper to keep the steps short. */
@Composable
private fun Modifier.verticalScrollable(): Modifier =
    this.verticalScroll(rememberScrollState())
