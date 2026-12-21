package com.multipass.lockscreen.ui.apps

import android.app.TimePickerDialog
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.multipass.lockscreen.applock.loadLaunchableApps
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusCatalog
import com.multipass.lockscreen.data.FocusGoal
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.GoalPeriod
import com.multipass.lockscreen.data.GoalStore
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.ui.common.AppIcon
import com.multipass.lockscreen.ui.common.TierChip
import com.multipass.lockscreen.ui.common.fmtMin
import com.multipass.lockscreen.widget.WidgetUpdater
import com.multipass.lockscreen.usage.UsageRepo
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class AppEntry(
    val pkg: String,
    val label: String,
    val tier: Tier,
    val rule: AppRule?,
    val usedMin: Int,
)

enum class Filter { ALL, SUGGESTED, LIMITED, OPEN }

/** Every app on the phone, with the limit editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(profile: FocusProfile, rules: RuleStore, goals: GoalStore) {
    val context = LocalContext.current
    var reload by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.SUGGESTED) }
    var editing by remember { mutableStateOf<AppEntry?>(null) }
    var entries by remember { mutableStateOf<List<AppEntry>>(emptyList()) }

    LaunchedEffect(reload) {
        entries = withContext(Dispatchers.IO) {
            val usage = UsageRepo.minutesTodayAll(context)
            val current = rules.all().associateBy { it.pkg }
            val loaded = loadLaunchableApps(context)
                .map { app ->
                    val category = try {
                        context.packageManager.getApplicationInfo(app.packageName, 0).category
                    } catch (_: Exception) {
                        null
                    }
                    val rule = current[app.packageName]
                    AppEntry(
                        pkg = app.packageName,
                        label = app.label,
                        tier = rule?.tier ?: FocusCatalog.classify(app.packageName, category),
                        rule = rule,
                        usedMin = profile.usedMinutes(app.packageName, usage[app.packageName] ?: 0),
                    )
                }
                .sortedWith(compareBy({ weight(it.tier, it.rule) }, { -it.usedMin }, { it.label.lowercase() }))
            val now = System.currentTimeMillis()
            loaded.forEach { entry ->
                val week = maxOf(
                    profile.weekMinutes(entry.pkg),
                    UsageRepo.minutesInLastDays(context, entry.pkg, 7),
                )
                goals.sync(entry.pkg, entry.usedMin, week, now)
            }
            loaded
        }
    }

    val shown = entries.filter { entry ->
        val matches = entry.label.contains(query, ignoreCase = true) ||
            entry.pkg.contains(query, ignoreCase = true)
        matches && when (filter) {
            Filter.ALL -> true
            Filter.SUGGESTED -> entry.usedMin > 0 || entry.tier == Tier.BRUTAL
            Filter.LIMITED -> entry.rule != null && entry.rule.enabled
            Filter.OPEN -> entry.rule == null && entry.tier != Tier.ESSENTIAL && entry.usedMin > 0
        }
    }

    val stack = entries
        .filter { it.rule != null && it.rule.enabled }
        .ifEmpty {
            entries.filter { it.tier == Tier.BRUTAL || it.tier == Tier.HEAVY || it.usedMin > 0 }
        }
        .take(7)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Apps",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 22.dp, bottom = 2.dp),
        )
        Text(
            "Suggested apps are the ones built to hold you. You decide, not me.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        AppCarousel(stack, profile, goals) { editing = it }

        androidx.compose.material3.Button(
            onClick = {
                profile.startSession(stack.map { it.pkg }.toSet(), 25, "Stack focus")
                GuardService.start(context)
                WidgetUpdater.updateAll(context)
                reload++
            },
            enabled = stack.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        ) {
            Text("Lock this stack · 25 min")
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search apps") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 10.dp),
        ) {
            Filter.entries.forEach { item ->
                FilterChip(
                    selected = filter == item,
                    onClick = { filter = item },
                    label = { Text(filterLabel(item)) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "Nothing here. Scan with a different tab or search.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(shown, key = { it.pkg }) { entry ->
                Card(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editing = entry }
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(entry.pkg)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(entry.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                line(entry),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        TierChip(entry.tier)
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    val editTarget = editing
    if (editTarget != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = sheetState,
        ) {
            Editor(
                entry = editTarget,
                rules = rules,
                goals = goals,
                onSaved = {
                    editing = null
                    reload++
                    WidgetUpdater.updateAll(context)
                },
            )
        }
    }
}

private fun filterLabel(filter: Filter): String = when (filter) {
    Filter.ALL -> "All"
    Filter.SUGGESTED -> "Suggested"
    Filter.LIMITED -> "Limited"
    Filter.OPEN -> "Used today"
}

/**
 * A depth stack of app rules. The front card owns the details; the cards
 * behind it stay visible so several timers can be read without opening each
 * editor. Motion is a spring to the nearest card, with release position
 * projected from velocity — no fixed animation duration.
 */
@Composable
private fun AppCarousel(
    items: List<AppEntry>,
    profile: FocusProfile,
    goals: GoalStore,
    onEdit: (AppEntry) -> Unit,
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val stride = with(density) { 262.dp.toPx() }
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val selected = remember { mutableStateOf(0) }
    val cardSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    LaunchedEffect(items.size, stride) {
        selected.value = selected.value.coerceAtMost(items.lastIndex)
        offset.snapTo(-selected.value * stride)
    }

    Text(
        "Your stack",
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
    )

    Box(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .pointerInput(items.size, stride) {
                var lastDragPx = 0f
                var lastDragAt = 0L
                detectHorizontalDragGestures(
                    onDragStart = { _ ->
                        scope.launch { offset.stop() }
                        lastDragPx = 0f
                        lastDragAt = SystemClock.uptimeMillis()
                    },
                    onDragEnd = {
                        val elapsed = (SystemClock.uptimeMillis() - lastDragAt)
                            .coerceAtLeast(1L)
                        val velocity = lastDragPx * 1000f / elapsed
                        val projected = offset.value + velocity * 0.16f
                        val target = (-projected / stride).roundToInt()
                            .coerceIn(0, items.lastIndex)
                        selected.value = target
                        scope.launch { offset.animateTo(-target * stride, cardSpring) }
                    },
                    onDragCancel = {
                        scope.launch {
                            offset.animateTo(-selected.value * stride, cardSpring)
                        }
                    },
                ) { change, dragAmount ->
                    change.consume()
                    lastDragPx = dragAmount
                    lastDragAt = SystemClock.uptimeMillis()
                    val min = -(items.lastIndex * stride)
                    scope.launch {
                        offset.snapTo((offset.value + dragAmount).coerceIn(min, 0f))
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        items.forEachIndexed { index, entry ->
            val relative = index + offset.value / stride
            val distance = abs(relative)
            val scale = (1f - 0.11f * distance).coerceIn(0.72f, 1f)
            val alpha = (1f - 0.26f * distance).coerceIn(0.22f, 1f)
            val rule = entry.rule

            Card(
                Modifier
                    .width(248.dp)
                    .height(168.dp)
                    .zIndex(10f - distance)
                    .graphicsLayer(
                        translationX = relative * stride,
                        scaleX = scale,
                        scaleY = scale,
                        alpha = alpha,
                    )
                    .clickable {
                        if (selected.value != index) {
                            selected.value = index
                            scope.launch { offset.animateTo(-index * stride, cardSpring) }
                        } else {
                            onEdit(entry)
                        }
                    },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(entry.pkg, 40.dp)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(entry.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                line(entry),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        if ((rule?.limitMin ?: 0) > 0) "${rule!!.limitMin} min/day" else "Daily limit off",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        buildString {
                            if ((rule?.weekLimitMin ?: 0) > 0) {
                                val week = rule!!.weekLimitMin
                                append(if (week >= 60) "${week / 60}h/week" else "${week}m/week")
                            }
                            if (rule != null && rule.days != AppRule.ALL_DAYS) {
                                if (isNotEmpty()) append(" · ")
                                append(PolicyEngine.dayLabel(rule.days))
                            }
                            val goal = goals.get(entry.pkg)
                            if (goal != null) {
                                if (isNotEmpty()) append(" · ")
                                append(
                                    goals.progressText(
                                        goal,
                                        entry.usedMin,
                                        profile.weekMinutes(entry.pkg),
                                    )
                                )
                            }
                            if (isEmpty()) append("Tap to set a timer")
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun weight(tier: Tier, rule: AppRule?): Int = when {
    rule != null && rule.enabled -> 0
    tier == Tier.BRUTAL -> 1
    tier == Tier.HEAVY -> 2
    tier == Tier.MESSAGING -> 3
    tier == Tier.OTHER -> 4
    else -> 5
}

private fun line(entry: AppEntry): String {
    val rule = entry.rule
    if (rule == null) {
        return when (entry.tier) {
            Tier.ESSENTIAL -> "Needed by the phone. Never limited."
            Tier.BRUTAL -> "Endless feed · ${fmtMin(entry.usedMin)} today"
            Tier.HEAVY -> "Heavy app · ${fmtMin(entry.usedMin)} today"
            Tier.MESSAGING -> "Messages · ${fmtMin(entry.usedMin)} today"
            Tier.OTHER -> "No rule · ${fmtMin(entry.usedMin)} today"
        }
    }
    val parts = mutableListOf<String>()
    if (rule.limitMin > 0) parts += "${entry.usedMin.coerceAtMost(rule.limitMin)} of ${rule.limitMin} min"
    if (rule.weekLimitMin > 0) parts += "${rule.weekLimitMin} min / week"
    if (rule.days != AppRule.ALL_DAYS) parts += PolicyEngine.dayLabel(rule.days)
    if (rule.hasWindow) parts += "window ${PolicyEngine.clockMin(rule.windowStartMin)}-${PolicyEngine.clockMin(rule.windowEndMin)}"
    if (rule.hasQuiet) parts += "quiet ${PolicyEngine.clockMin(rule.quietStartMin)}-${PolicyEngine.clockMin(rule.quietEndMin)}"
    if (rule.workMode) parts += "work ${PolicyEngine.clockMin(rule.workStartMin)}-${PolicyEngine.clockMin(rule.workEndMin)}"
    if (!rule.enabled) parts += "paused"
    return if (parts.isEmpty()) "Watching only" else parts.joinToString(" · ")
}

// Editor sheet
@Composable
private fun Editor(
    entry: AppEntry,
    rules: RuleStore,
    goals: GoalStore,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val isMessaging = entry.tier == Tier.MESSAGING
    var goal by remember { mutableStateOf(goals.get(entry.pkg)) }
    var draft by remember {
        mutableStateOf(
            entry.rule ?: AppRule(
                pkg = entry.pkg,
                label = entry.label,
                tier = entry.tier,
                limitMin = FocusCatalog.defaultLimit(entry.tier),
                windowStartMin = if (entry.tier == Tier.BRUTAL) 18 * 60 else -1,
                windowEndMin = if (entry.tier == Tier.BRUTAL) 22 * 60 else -1,
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(entry.pkg, 56.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(entry.label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                TierChip(entry.tier)
            }
        }
        Text(
            FocusCatalog.whyFor(entry.tier),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Used today: ${fmtMin(entry.usedMin)}",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (entry.tier == Tier.ESSENTIAL) {
            Text(
                "This app is needed by the phone. MultiPass keeps it open.",
                fontSize = 14.sp,
            )
            TextButton(onClick = { onSaved() }) { Text("Close") }
            return@Column
        }

        Label("Daily allowance")
        ChipRow(
            options = listOf(0, 5, 10, 15, 30, 60),
            selected = draft.limitMin,
            labelFor = { if (it == 0) "Off" else "$it min" },
        ) { draft = draft.copy(limitMin = it) }

        Label("Weekly budget")
        ChipRow(
            options = listOf(0, 60, 120, 300, 600),
            selected = draft.weekLimitMin,
            labelFor = { if (it == 0) "Off" else if (it < 60) "$it min" else "${it / 60} h" },
        ) { draft = draft.copy(weekLimitMin = it) }

        Label("Goal")
        ChipRow(
            options = listOf(0, 10, 30, 60, 120),
            selected = goal?.targetMin ?: 0,
            labelFor = { if (it == 0) "Off" else "$it min" },
        ) { target ->
            if (target <= 0) {
                goals.remove(entry.pkg)
                goal = null
            } else {
                val next = FocusGoal(
                    pkg = entry.pkg,
                    targetMin = target,
                    period = goal?.period ?: GoalPeriod.DAILY,
                    streak = goal?.streak ?: 0,
                    lastMetKey = goal?.lastMetKey ?: "",
                )
                goals.upsert(next)
                goal = next
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = goal?.period != GoalPeriod.WEEKLY,
                onClick = {
                    val current = goal ?: FocusGoal(entry.pkg, 30, GoalPeriod.DAILY)
                    val next = current.copy(period = GoalPeriod.DAILY)
                    goals.upsert(next)
                    goal = next
                },
                label = { Text("Daily") },
            )
            FilterChip(
                selected = goal?.period == GoalPeriod.WEEKLY,
                onClick = {
                    val current = goal ?: FocusGoal(entry.pkg, 30, GoalPeriod.WEEKLY)
                    val next = current.copy(period = GoalPeriod.WEEKLY)
                    goals.upsert(next)
                    goal = next
                },
                label = { Text("Weekly") },
            )
        }
        Text(
            "A goal is a target, not a cage. Limits stop use; goals track what you want to do.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Label("Allowed days")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { index, name ->
                val bit = 1 shl index
                FilterChip(
                    selected = draft.days and bit != 0,
                    onClick = {
                        draft = draft.copy(days = draft.days xor bit)
                    },
                    label = { Text(name) },
                )
            }
        }
        TextButton(onClick = { draft = draft.copy(days = AppRule.ALL_DAYS) }) {
            Text("Every day")
        }

        Label("When the allowance may be used")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { draft = draft.copy(windowStartMin = -1, windowEndMin = -1) },
                label = { Text(if (draft.hasWindow) "Any time" else "Any time ✓") },
            )
            AssistChip(
                onClick = {
                    pickTime(context, draft.windowStartMin.takeIf { it >= 0 } ?: 18 * 60) { start ->
                        draft = draft.copy(windowStartMin = start)
                    }
                },
                label = { Text("From ${if (draft.hasWindow) PolicyEngine.clockMin(draft.windowStartMin) else "..."}") },
            )
            AssistChip(
                onClick = {
                    pickTime(context, draft.windowEndMin.takeIf { it >= 0 } ?: 22 * 60) { end ->
                        draft = draft.copy(windowEndMin = end)
                    }
                },
                label = { Text("To ${if (draft.hasWindow) PolicyEngine.clockMin(draft.windowEndMin) else "..."}") },
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Quiet hours", fontWeight = FontWeight.Medium)
                Text(
                    if (draft.hasQuiet) {
                        "${PolicyEngine.clockMin(draft.quietStartMin)} to ${PolicyEngine.clockMin(draft.quietEndMin)}, closed"
                    } else "No fixed closed hours.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = draft.hasQuiet,
                onCheckedChange = { on ->
                    draft = if (on) draft.copy(quietStartMin = 22 * 60, quietEndMin = 7 * 60)
                    else draft.copy(quietStartMin = -1, quietEndMin = -1)
                },
            )
        }
        if (draft.hasQuiet) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        pickTime(context, draft.quietStartMin) { draft = draft.copy(quietStartMin = it) }
                    },
                    label = { Text("Starts ${PolicyEngine.clockMin(draft.quietStartMin)}") },
                )
                AssistChip(
                    onClick = {
                        pickTime(context, draft.quietEndMin) { draft = draft.copy(quietEndMin = it) }
                    },
                    label = { Text("Ends ${PolicyEngine.clockMin(draft.quietEndMin)}") },
                )
            }
        }

        if (isMessaging) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("I use this for work", fontWeight = FontWeight.Medium)
                    Text(
                        "Open without limit from ${PolicyEngine.clockMin(draft.workStartMin)} to ${PolicyEngine.clockMin(draft.workEndMin)}.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = draft.workMode,
                    onCheckedChange = { draft = draft.copy(workMode = it) },
                )
            }
            if (draft.workMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { pickTime(context, draft.workStartMin) { draft = draft.copy(workStartMin = it) } },
                        label = { Text("Work ${PolicyEngine.clockMin(draft.workStartMin)}") },
                    )
                    AssistChip(
                        onClick = { pickTime(context, draft.workEndMin) { draft = draft.copy(workEndMin = it) } },
                        label = { Text("to ${PolicyEngine.clockMin(draft.workEndMin)}") },
                    )
                }
            }
        }

        Label("Why this matters to you")
        OutlinedTextField(
            value = draft.reason,
            onValueChange = { draft = draft.copy(reason = it) },
            placeholder = { Text("Sleep, study, the people around me...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Sleep", "Study", "Focus", "Family").forEach { word ->
                AssistChip(
                    onClick = { draft = draft.copy(reason = word) },
                    label = { Text(word) },
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            androidx.compose.material3.Button(
                onClick = {
                    rules.upsert(draft)
                    onSaved()
                },
            ) { Text("Save the rule") }

            if (entry.rule != null) {
                TextButton(
                    onClick = {
                        rules.remove(entry.pkg)
                        onSaved()
                    }
                ) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun Label(value: String) {
    Text(
        value,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChipRow(
    options: List<Int>,
    selected: Int,
    labelFor: (Int) -> String,
    onPick: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onPick(option) },
                label = { Text(labelFor(option)) },
            )
        }
    }
}

private fun pickTime(context: Context, initialMinute: Int, onPick: (Int) -> Unit) {
    val hour = (initialMinute.coerceAtLeast(0) / 60) % 24
    val minute = initialMinute.coerceAtLeast(0) % 60
    TimePickerDialog(
        context,
        { _, h, m -> onPick(h * 60 + m) },
        hour,
        minute,
        true,
    ).show()
}
