package com.multipass.lockscreen.ui.apps

import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.multipass.lockscreen.applock.loadLaunchableApps
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusCatalog
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.ui.common.AppIcon
import com.multipass.lockscreen.ui.common.TierChip
import com.multipass.lockscreen.ui.common.fmtMin
import com.multipass.lockscreen.usage.UsageRepo
import kotlinx.coroutines.Dispatchers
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
fun AppsScreen(profile: FocusProfile, rules: RuleStore) {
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
            loadLaunchableApps(context)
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

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                line(entry, profile),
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
                profile = profile,
                rules = rules,
                onSaved = {
                    editing = null
                    reload++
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

private fun weight(tier: Tier, rule: AppRule?): Int = when {
    rule != null && rule.enabled -> 0
    tier == Tier.BRUTAL -> 1
    tier == Tier.HEAVY -> 2
    tier == Tier.MESSAGING -> 3
    tier == Tier.OTHER -> 4
    else -> 5
}

private fun line(entry: AppEntry, profile: FocusProfile): String {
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
    profile: FocusProfile,
    rules: RuleStore,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val isMessaging = entry.tier == Tier.MESSAGING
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
