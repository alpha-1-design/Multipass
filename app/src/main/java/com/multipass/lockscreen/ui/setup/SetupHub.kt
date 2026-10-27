package com.multipass.lockscreen.ui.setup

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.loadStagePlan
import com.multipass.lockscreen.data.saveStagePlan
import com.multipass.lockscreen.security.QuestionVault
import com.multipass.lockscreen.stages.StageConfig
import com.multipass.lockscreen.stages.StagePlan
import com.multipass.lockscreen.stages.StageType
import com.multipass.lockscreen.voice.VoiceVault
import com.multipass.lockscreen.voice.WordRecorder
import com.multipass.lockscreen.wallpaper.WallpaperStore
import kotlinx.coroutines.launch

/**
 * Command-centre shown after unlock. Tabs: Stages · Passwords · Voice · Questions · Look.
 * Everything the user asked to configure lives here, Material 3 style.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupHub(
    vault: PasswordVault,
    voiceVault: VoiceVault,
    questionVault: QuestionVault,
    prefs: AppPrefs,
    wallpapers: WallpaperStore,
    greeting: com.multipass.lockscreen.personal.GreetingStore,
    appLock: com.multipass.lockscreen.applock.AppLockStore,
    onLockNow: () -> Unit,
    onPreviewLock: () -> Unit,
) {
    val tabs = listOf("Apps", "Stages", "Passwords", "Voice", "Questions", "Look", "Help")
    var selected by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("MultiPass", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onPreviewLock) { Icon(Icons.Default.Visibility, "Preview lock") }
                    IconButton(onClick = onLockNow) { Icon(Icons.Default.Lock, "Lock now") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp))
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = selected) {
                tabs.forEachIndexed { i, t ->
                    Tab(selected = i == selected, onClick = { selected = i }, text = { Text(t) })
                }
            }
            when (selected) {
                0 -> AppsTab(appLock)
                1 -> StagesTab(prefs, questionVault, snackbar, scope)
                2 -> PasswordsTab(vault, snackbar, scope)
                3 -> VoiceTab(voiceVault, snackbar, scope)
                4 -> QuestionsTab(questionVault, snackbar, scope)
                5 -> LookTab(wallpapers, greeting, prefs, snackbar, scope)
                6 -> HelpTab()
            }
        }
    }
}

// ────────────────────────────── Stages tab ──────────────────────────────

@Composable
private fun StagesTab(prefs: AppPrefs, questions: QuestionVault, snack: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope) {
    var plan by remember { mutableStateOf(prefs.loadStagePlan()) }
    var editing by remember { mutableStateOf<StageConfig?>(null) }

    fun persist(p: StagePlan) {
        if (!p.isValid()) {
            scope.launch { snack.showSnackbar("Need ${StageType.MIN_STAGES}–${StageType.MAX_STAGES} stages, each type only once") }
            return
        }
        plan = p; prefs.saveStagePlan(p)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                "Your phone walks every stage in order before it opens. " +
                "Use ${StageType.MIN_STAGES}–${StageType.MAX_STAGES} stages (4+ recommended). Arrows reorder, trash removes.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(plan.stages, key = { it.id }) { stage ->
            val idx = plan.stages.indexOf(stage)
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(iconFor(stage.type), null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${idx + 1}. ${stage.label}", fontWeight = FontWeight.Medium)
                        Text(stage.type.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(enabled = idx > 0, onClick = {
                        val m = plan.stages.toMutableList(); m.add(idx - 1, m.removeAt(idx)); persist(StagePlan(m))
                    }) { Icon(Icons.Default.ArrowUpward, "Move up") }
                    IconButton(enabled = idx < plan.stages.lastIndex, onClick = {
                        val m = plan.stages.toMutableList(); m.add(idx + 1, m.removeAt(idx)); persist(StagePlan(m))
                    }) { Icon(Icons.Default.ArrowDownward, "Move down") }
                    IconButton(onClick = { editing = stage }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton(enabled = plan.stages.size > StageType.MIN_STAGES, onClick = {
                        persist(StagePlan(plan.stages.filterNot { it.id == stage.id }))
                    }) { Icon(Icons.Default.DeleteOutline, "Remove") }
                }
            }
        }
        item {
            FilledTonalButton(
                enabled = plan.stages.size < StageType.MAX_STAGES,
                onClick = { editing = StageConfig(newId(), StageType.PASSWORD, "New stage") }
            ) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp))
                Text("Add stage (${plan.stages.size}/${StageType.MAX_STAGES})")
            }
        }
    }

    editing?.let { stage ->
        StageEditor(
            stage = stage,
            questions = questions,
            isNew = plan.stages.none { it.id == stage.id },
            onDismiss = { editing = null },
            onSave = { saved ->
                val m = plan.stages.toMutableList()
                val i = m.indexOfFirst { it.id == saved.id }
                if (i >= 0) m[i] = saved else m.add(saved)
                persist(StagePlan(m)); editing = null
            }
        )
    }
}

@Composable
private fun StageEditor(
    stage: StageConfig, questions: QuestionVault, isNew: Boolean,
    onDismiss: () -> Unit, onSave: (StageConfig) -> Unit
) {
    var label by remember { mutableStateOf(stage.label) }
    var type by remember { mutableStateOf(stage.type) }
    var refId by remember { mutableStateOf(stage.refId ?: questions.all().firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add stage" else "Edit stage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = label, onValueChange = { label = it },
                    singleLine = true, label = { Text("Label shown on lock screen") },
                    modifier = Modifier.fillMaxWidth())
                Text("Type", style = MaterialTheme.typography.labelLarge)
                FlowRowTypes(types = StageType.entries.toList(), selected = type) { type = it }
                if (type == StageType.QUESTION) {
                    Text("Which question?", style = MaterialTheme.typography.labelLarge)
                    questions.all().forEach { q ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = refId == q.id, onClick = { refId = q.id })
                            Text(q.question)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(stage.copy(label = label, type = type, refId = refId)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FlowRowTypes(types: List<StageType>, selected: StageType, onPick: (StageType) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        types.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { t ->
                    FilterChip(
                        selected = t == selected,
                        onClick = { onPick(t) },
                        label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }
    }
}

// ────────────────────────────── Passwords tab ──────────────────────────────

@Composable
private fun PasswordsTab(vault: PasswordVault, snack: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope) {
    var entries by remember { mutableStateOf(vault.list()) }
    var showAdd by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            val n = entries.size
            val ok = n >= PasswordVault.RECOMMENDED_MIN_PASSWORDS
            Card(colors = CardDefaults.cardColors(
                containerColor = if (ok) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Password slots: $n", fontWeight = FontWeight.Bold)
                    Text(if (ok) "Great — you have ${if (n > 4) "$n shared passwords" else "the recommended 4"}."
                         else "Add at least ${PasswordVault.RECOMMENDED_MIN_PASSWORDS} so family/backup paths exist. Any one unlocks the PASSWORD stage.")
                }
            }
        }
        items(entries, key = { it.id }) { e ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Key, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.label, fontWeight = FontWeight.Medium)
                        Text(java.text.DateFormat.getDateInstance().format(java.util.Date(e.createdAt)),
                            style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { vault.remove(e.id); entries = vault.list() }) {
                        Icon(Icons.Default.DeleteOutline, "Delete")
                    }
                }
            }
        }
        item {
            FilledTonalButton(onClick = { showAdd = true }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Add password")
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New password slot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it },
                        label = { Text("Label (e.g. Personal / Work / PIN)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pass, onValueChange = { pass = it },
                        label = { Text("Password (min ${PasswordVault.MIN_LENGTH} chars)") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vault.add(label, pass)) {
                        entries = vault.list(); showAdd = false; label = ""; pass = ""
                        scope.launch { snack.showSnackbar("Password slot added") }
                    } else scope.launch { snack.showSnackbar("Too short or duplicate") }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// ────────────────────────────── Voice tab ──────────────────────────────

@Composable
private fun VoiceTab(voiceVault: VoiceVault, snack: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope) {
    val context = LocalContext.current
    val recorder = remember { WordRecorder() }
    var word by remember { mutableStateOf(voiceVault.load()?.word ?: "") }
    var samples by remember { mutableStateOf(voiceVault.load()?.templates?.size ?: 0) }
    var recordingNow by remember { mutableStateOf(false) }
    var micPermission by remember { mutableStateOf(false) }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micPermission = granted
    }
    LaunchedEffect(Unit) { askMic.launch(Manifest.permission.RECORD_AUDIO) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Record your secret word 3 times. On the lock screen you speak it and an offline " +
            "voiceprint match (MFCC cosine similarity) decides — nothing is sent anywhere.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = word, onValueChange = { word = it },
            label = { Text("Secret word (say exactly this)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        AssistChip(onClick = {}, label = { Text("Samples recorded: $samples / 3") })

        Button(
            enabled = word.isNotBlank() && !recordingNow && samples < 3,
            onClick = {
                recordingNow = true
                scope.launch {
                    try {
                        val pcm = recorder.recordWord(2500)
                        val existing = (voiceVault.load()?.templates ?: emptyList()) +
                            com.multipass.lockscreen.voice.Mfcc.features(pcm)
                        voiceVault.save(word, existing)
                        samples = existing.size
                        snack.showSnackbar("Sample ${existing.size} captured")
                    } catch (e: Exception) {
                        snack.showSnackbar("Mic error: ${e.message}")
                    } finally { recordingNow = false }
                }
            }
        ) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(8.dp))
           Text(if (recordingNow) "Listening… say “$word”" else "Record sample (${samples + 1}/3)") }

        if (samples > 0) {
            OutlinedButton(onClick = { voiceVault.clear(); samples = 0 }) {
                Icon(Icons.Default.RestartAlt, null); Spacer(Modifier.width(8.dp)); Text("Start over")
            }
        }
    }
}

// ────────────────────────────── Questions tab ──────────────────────────────

@Composable
private fun QuestionsTab(questions: QuestionVault, snack: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope) {
    var list by remember { mutableStateOf(questions.all()) }
    var showAdd by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Only YOU should know these answers — childhood street, pet's old name, " +
                 "whatever feels un-guessable. Answers are salted + hashed, never stored as text.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(list, key = { it.id }) { entry ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(entry.question, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    IconButton(onClick = { questions.remove(entry.id); list = questions.all() }) {
                        Icon(Icons.Default.DeleteOutline, "Delete")
                    }
                }
            }
        }
        item {
            FilledTonalButton(onClick = { showAdd = true }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Add question")
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New secret question") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = q, onValueChange = { q = it },
                        label = { Text("Question") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = a, onValueChange = { a = it },
                        label = { Text("Your answer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (questions.add(q, a)) {
                        list = questions.all(); showAdd = false; q = ""; a = ""
                        scope.launch { snack.showSnackbar("Question saved") }
                    } else scope.launch { snack.showSnackbar("Fill both fields") }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// ────────────────────────────── Look tab ──────────────────────────────

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun LookTab(
    wallpapers: WallpaperStore, greeting: com.multipass.lockscreen.personal.GreetingStore,
    prefs: AppPrefs, snack: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope
) {
    val context = LocalContext.current
    var hasCustom by remember { mutableStateOf(wallpapers.hasCustom) }
    var downloading by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val ok = wallpapers.import(context, uri)
            hasCustom = ok
            scope.launch { snack.showSnackbar(if (ok) "Wallpaper set" else "Couldn’t read that image") }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── My morning display ──
        Text("My morning display", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = greeting.name.value, onValueChange = { greeting.update(newName = it) },
            label = { Text("Your name (shown in the greeting)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)
        )
        OutlinedTextField(
            value = greeting.focusWord.value, onValueChange = { greeting.update(newFocus = it) },
            label = { Text("Focus word for today (e.g. BUILD, REST, FOCUS)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)
        )
        ListItem(
            headlineContent = { Text("Quote of the day") },
            supportingContent = { Text("A fresh hand-picked thought each morning") },
            leadingContent = { Icon(Icons.Default.FormatQuote, null) },
            trailingContent = { Switch(checked = greeting.quoteEnabled.value,
                onCheckedChange = { greeting.update(newQuote = it) }) }
        )
        Text("Clock style", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("classic" to "Classic", "minimal" to "Minimal", "big" to "Big & Bold").forEach { (k, lbl) ->
                FilterChip(
                    selected = greeting.clockStyle.value == k,
                    onClick = { greeting.update(newClock = k) },
                    label = { Text(lbl) }, shape = RoundedCornerShape(14.dp)
                )
            }
        }
        Text("Greeting", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Auto", "morning" to "Morning", "evening" to "Evening", "night" to "Night").forEach { (k, lbl) ->
                FilterChip(
                    selected = greeting.greetingStyle.value == k,
                    onClick = { greeting.update(newGreeting = k) },
                    label = { Text(lbl) }, shape = RoundedCornerShape(14.dp)
                )
            }
        }

        HorizontalDivider()

        // ── Living animation themes ──
        Text("Living lock screen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Animated guardians and ambient motion stand watch over every stage. Pick a mood — or dial it down to a pure static screen.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var ambientTheme by remember { mutableStateOf(prefs.ambientTheme) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "aurora" to Triple("Aurora", "Ribbons of light, stardust & guardian characters", Icons.Default.AutoAwesome),
                "starfield" to Triple("Starfield", "Deep-space drift with twinkling constellations", Icons.Default.Star),
                "zen" to Triple("Zen", "Minimal breathing glow — calm and battery-friendly", Icons.Default.Bedtime),
            ).forEach { (key, info) ->
                val (title, desc, icon) = info
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (ambientTheme == key) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = if (ambientTheme == key) androidx.compose.foundation.BorderStroke(
                        1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.fillMaxWidth().clickable {
                        ambientTheme = key; prefs.ambientTheme = key
                    }
                ) {
                    ListItem(
                        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(desc) },
                        leadingContent = { Icon(icon, null) },
                        trailingContent = if (ambientTheme == key) {
                            { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                    )
                }
            }
        }
        var intensityF by remember { mutableStateOf(prefs.ambientIntensity / 100f) }
        Text("Animation intensity", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = intensityF,
            onValueChange = { intensityF = it },
            onValueChangeFinished = { prefs.ambientIntensity = (intensityF * 100).toInt() },
            valueRange = 0f..1f,
            steps = 4,
        )
        Text(
            when {
                intensityF < 0.05f -> "Pure static — no motion at all"
                intensityF < 0.5f -> "Subtle motion, maximum battery"
                intensityF < 0.85f -> "Balanced — guardians fully alive"
                else -> "Full spectacle"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        // ── Wallpaper ──
        Text("Lock-screen wallpaper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Pick your own photo, or choose from the curated collection below — every image is auto-cropped for your screen and blends with the glass card layout.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }, shape = RoundedCornerShape(18.dp)) {
            Icon(Icons.Default.Image, null); Spacer(Modifier.width(8.dp)); Text("Pick my own photo")
        }
        if (hasCustom) {
            OutlinedButton(onClick = { wallpapers.clear(); hasCustom = false }, shape = RoundedCornerShape(18.dp)) {
                Icon(Icons.Default.Close, null); Spacer(Modifier.width(8.dp)); Text("Use Material You gradient instead")
            }
        }

        Text("Curated from the web", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            items(wallpapers.curated) { wp ->
                val metrics = androidx.compose.ui.platform.LocalConfiguration.current
                Card(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.width((metrics.screenWidthDp * 0.42f).dp)
                        .height((metrics.screenHeightDp * 0.5f).dp),
                    onClick = {
                        downloading = wp.title
                        scope.launch {
                            val ok = wallpapers.importFromWeb(wp)
                            downloading = null
                            hasCustom = ok
                            snack.showSnackbar(if (ok) "“${wp.title}” set as your lock wallpaper"
                                else "Download failed — check connection")
                        }
                    }
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(wp, modifier = Modifier.matchParentSize())
                        Surface(
                            color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f),
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(wp.title, color = androidx.compose.ui.graphics.Color.White,
                                    style = MaterialTheme.typography.labelLarge, maxLines = 2)
                                Text(wp.author, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (downloading == wp.title) {
                            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center
                            ) { CircularProgressIndicator(color = androidx.compose.ui.graphics.Color.White) }
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        val appPrefs = remember { com.multipass.lockscreen.data.AppPrefs(context) }
        var trap by remember { mutableStateOf(appPrefs.intruderTrapEnabled) }
        ListItem(
            headlineContent = { Text("Intruder photo trap") },
            supportingContent = { Text("Snap 4 tagged photos into Gallery → “MultiPass Intruders” on every failed stage.") },
            leadingContent = { Icon(Icons.Default.PhotoCamera, null) },
            trailingContent = { Switch(checked = trap, onCheckedChange = { trap = it; appPrefs.intruderTrapEnabled = it }) }
        )
    }
}

/** Lightweight loader for the curated grid — no external image lib needed. */
@Composable
private fun AsyncImage(wp: WallpaperStore.WebWallpaper, modifier: Modifier = Modifier) {
    var bmp by remember(wp.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(wp.id) {
        bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val url = java.net.URL("https://picsum.photos/id/${wp.id}/240/520")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 10_000; conn.readTimeout = 15_000
                conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = wp.title,
            contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
            LinearProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }
}

// ────────────────────────────── helpers ──────────────────────────────

private fun newId() = java.util.UUID.randomUUID().toString().take(8)

@Composable
private fun iconFor(type: StageType) = when (type) {
    StageType.PASSWORD -> Icons.Default.Key
    StageType.PIN -> Icons.Default.Pin
    StageType.VOICE -> Icons.Default.Mic
    StageType.QUESTION -> Icons.Default.HelpOutline
    StageType.BIOMETRIC -> Icons.Default.Fingerprint
}


// ────────────────────────────── Help / phone App Lock ──────────────────────────────

/**
 * Explains that MultiPass is an in-app lock, and how to use Tecno/HiOS App Lock
 * so sensitive apps are protected when the phone is unlocked.
 */
@Composable
private fun HelpTab() {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("What MultiPass is", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "MultiPass is an app locker. It can protect other apps on your phone with a multi-stage unlock " +
                "(password, voice, secret question, biometric).",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "It is NOT your phone’s system lock screen. Android does not allow normal apps to replace the " +
                "screen that appears after you press the power button. Keep a normal PIN/fingerprint for that.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text("How to protect other apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "1. Open the Apps tab in MultiPass.\n" +
                "2. Tap Open Accessibility settings and turn MultiPass ON.\n" +
                "3. Turn on App Lock in MultiPass.\n" +
                "4. Toggle the apps you want protected (WhatsApp, Gallery, etc.).\n" +
                "5. When someone opens a protected app, MultiPass asks for your stages.\n" +
                "6. After a successful unlock, that app stays usable for about 3 minutes.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text("Permissions you will see", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Accessibility: required so MultiPass can notice when a protected app opens. " +
                "Android shows a strong warning for every app locker — that is normal.\n\n" +
                "Microphone / camera: only for voice unlock and the optional intruder photo feature.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text("Tecno / HiOS tip", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "You can still use the phone’s built-in App Lock " +
                "(Settings → Password & security → App Lock) together with MultiPass. " +
                "System App Lock is harder to bypass; MultiPass adds multi-stage checks.",
            style = MaterialTheme.typography.bodyMedium
        )

        FilledTonalButton(
            onClick = {
                try {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    )
                } catch (_: Exception) {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Open Accessibility settings") }

        Text(
            "If something feels wrong: make sure at least one password is enrolled, stages are set, " +
                "Accessibility is ON, App Lock is ON, and the target app is toggled in the Apps list.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ────────────────────────────── Apps (app locker) ──────────────────────────────

@Composable
private fun AppsTab(appLock: com.multipass.lockscreen.applock.AppLockStore) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(appLock.enabled) }
    var locked by remember { mutableStateOf(appLock.lockedPackages()) }
    val apps = remember {
        com.multipass.lockscreen.applock.loadLaunchableApps(context)
    }
    val a11yOn = remember {
        val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE)
            as android.view.accessibility.AccessibilityManager
        am.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC
        ).any { it.id.contains("AppLockAccessibilityService") }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Protect other apps", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "This is the main feature: lock WhatsApp, Gallery, and other apps behind MultiPass. " +
                "It does not replace your phone’s lock screen after the power button.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "When a protected app opens, MultiPass asks for your multi-stage unlock. " +
                "You must enable the MultiPass Accessibility service first (button below).",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(Modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("App Lock", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (a11yOn) "Accessibility service: ON"
                            else "Accessibility service: OFF — enable below",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled && a11yOn,
                        onCheckedChange = {
                            enabled = it
                            appLock.enabled = it
                        },
                        enabled = a11yOn
                    )
                }
                if (!a11yOn) {
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Open Accessibility settings") }
                    Text(
                        "Find MultiPass → turn ON. Android will show a system warning; that is normal for app lockers.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        "After unlock, the app stays usable for about 3 minutes, then MultiPass can ask again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text("Choose apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        apps.forEach { app ->
            val on = app.packageName in locked
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(app.label, fontWeight = FontWeight.Medium)
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = on,
                    onCheckedChange = { checked ->
                        val next = locked.toMutableSet()
                        if (checked) next.add(app.packageName) else next.remove(app.packageName)
                        locked = next
                        appLock.setLockedPackages(next)
                    }
                )
            }
        }
    }
}
