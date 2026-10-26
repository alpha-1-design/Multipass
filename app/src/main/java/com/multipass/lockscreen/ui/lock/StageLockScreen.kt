package com.multipass.lockscreen.ui.lock

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import com.multipass.lockscreen.personal.DailyQuotes
import com.multipass.lockscreen.personal.GreetingStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.intruder.IntruderCamera
import com.multipass.lockscreen.security.QuestionVault
import com.multipass.lockscreen.stages.StagePlan
import com.multipass.lockscreen.stages.StageType
import com.multipass.lockscreen.util.AttemptThrottle
import com.multipass.lockscreen.voice.VoiceVault
import com.multipass.lockscreen.voice.WordRecorder
import com.multipass.lockscreen.wallpaper.WallpaperStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Ultra-clean multi-stage lock screen over the user's chosen wallpaper.
 * Walks StagePlan in order — ALL stages must pass (4..6 of them). On a failed stage,
 * the intruder camera silently takes a burst of tagged photos into the gallery.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StageLockScreen(
    vault: PasswordVault,
    voiceVault: VoiceVault,
    questionVault: QuestionVault,
    prefs: AppPrefs,
    wallpapers: WallpaperStore,
    greeting: GreetingStore,
    plan: StagePlan,
    onUnlocked: () -> Unit,
    onCancelPreview: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val throttle = remember { AttemptThrottle() }
    val recorder = remember { WordRecorder() }
    val intruder = remember { IntruderCamera(context) }
    val camPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or not — capture attempts fail soft either way */ }

    var stageIndex by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showError by remember { mutableStateOf(false) }
    var shake by remember { mutableStateOf(false) }
    var passed by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var lockoutRemaining by remember { mutableStateOf(throttle.remainingSeconds) }
    // one-shot animation triggers (increment to fire)
    var failBurst by remember { mutableStateOf(0) }
    var unlockedFx by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val ambient by animateFloatAsState(
        targetValue = prefs.ambientIntensity / 100f, label = "ambient"
    )

    LaunchedEffect(lockoutRemaining) {
        while (throttle.isActive) { delay(1000); lockoutRemaining = throttle.remainingSeconds }
    }

    fun triggerIntruderSnap(reason: String) {
        if (!prefs.intruderTrapEnabled) return
        camPermission.launch(Manifest.permission.CAMERA)
        intruder.captureBurst(reason) { }
    }

    fun passStage() {
        feedback = "✓"
        showError = false
        passed = true
        input = ""
        if (stageIndex + 1 >= plan.size) {
            unlockedFx = true
            throttle.onSuccess()
            prefs.locked = false
            onUnlocked()
        } else {
            stageIndex++
        }
    }

    fun failStage(reason: String) {
        shake = false
        shake = true
        failBurst++
        throttle.onFailure()
        lockoutRemaining = throttle.remainingSeconds
        showError = true
        feedback = "✕"
        input = ""
        triggerIntruderSnap(reason)
    }

    val current = plan.stages.getOrNull(stageIndex) ?: run {
        // final stage already passed — show the celebration for a beat, then leave
        Box(Modifier.fillMaxSize()) {
            ConfettiBurst(1, listOf(scheme.primary, scheme.tertiary, Color(0xFFFFD166), Color(0xFF7CDB8A)), Modifier.fillMaxSize())
        }
        return
    }
    val errorColor by animateColorAsState(
        if (showError) MaterialTheme.colorScheme.error else Color.White
    )

    val guardianMood = when {
        unlockedFx -> GuardianMood.PASS
        recording -> GuardianMood.LISTENING
        showError || feedback == "✕" -> GuardianMood.FAIL
        else -> GuardianMood.IDLE
    }
    val stageKind = when (current.type) {
        StageType.VOICE -> "voice"; StageType.QUESTION -> "question"
        StageType.BIOMETRIC -> "biometric"; StageType.PIN -> "pin"
        else -> "password"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ── Wallpaper layer (custom image, or deep Material-You gradient fallback) ──
        val bmp = remember(current.id) { wallpapers.loadBitmap() }
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        } else {
            // No wallpaper (or ambient theme overrides it) — living animated canvas
            val stops = when (prefs.ambientTheme) {
                "starfield" -> listOf(Color(0xFF0B1026), Color(0xFF141A3A), Color(0xFF05070F))
                "zen" -> listOf(Color(0xFF10231F), Color(0xFF0B3B2E).copy(alpha = 0.9f), Color(0xFF061210))
                else -> listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f)
                )
            }
            AuroraBackground(
                base = stops,
                accentA = MaterialTheme.colorScheme.primary,
                accentB = MaterialTheme.colorScheme.tertiary,
                starCount = if (prefs.ambientTheme == "zen") 18 else 46,
                intensity = ambient,
                modifier = Modifier.fillMaxSize()
            )
        }

        // ── Fail-glitch shards (one-shot on every wrong attempt) ──
        GlitchShards(
            trigger = failBurst,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxSize()
        )
        // ── Unlock confetti (fires once when the last stage passes) ──
        if (unlockedFx) {
            ConfettiBurst(
                trigger = 1,
                palette = listOf(scheme.primary, scheme.tertiary, Color(0xFFFFD166), Color(0xFF7CDB8A), Color.White),
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── Personal morning hero: clock variants, greeting, quote, focus word ──
            val now = rememberUpdatedClock()
            HeroDisplay(greeting, now)
            Spacer(Modifier.height(24.dp))

            // ── Stage dots (progress) ──
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                plan.stages.forEachIndexed { i, s ->
                    val done = i < stageIndex
                    val active = i == stageIndex
                    Surface(
                        shape = CircleShape,
                        color = when {
                            done -> Color(0xFF7CDB8A)
                            active && showError -> MaterialTheme.colorScheme.error
                            active -> Color.White
                            else -> Color.White.copy(alpha = 0.30f)
                        },
                        modifier = Modifier.size(if (active) 14.dp else 10.dp)
                    ) {}
                    if (!done && !active) Spacer(Modifier.width(0.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Stage ${stageIndex + 1} of ${plan.size}",
                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp
            )

            Spacer(Modifier.weight(1f))

            // ── Stage guardian: animated character + living progress ring ──
            Box(contentAlignment = Alignment.Center) {
                LivingStageRing(
                    total = plan.size,
                    completed = stageIndex,
                    active = !throttle.isActive,
                    accent = scheme.primary,
                    success = Color(0xFF7CDB8A),
                    modifier = Modifier.size(148.dp)
                )
                AnimatedContent(
                    targetState = stageKind,
                    transitionSpec = {
                        (fadeIn(tween(260)) + scaleIn(initialScale = 0.85f, animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy))) togetherWith
                            fadeOut(tween(160))
                    },
                    label = "guardian"
                ) { _ ->
                    StageGuardian(
                        kind = stageKind,
                        mood = guardianMood,
                        accent = scheme.primary,
                        modifier = Modifier.size(104.dp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            // ── Glass card for the current stage (crossfades between stages) ──
            val shakeTransition = remember { Animatable(0f) }
            LaunchedEffect(shake) {
                if (shake) {
                    shakeTransition.animateTo(
                        0f,
                        animationSpec = keyframes {
                            durationMillis = 420
                            0f at 0
                            26f at 60 with LinearEasing
                            -22f at 140 with LinearEasing
                            16f at 220 with LinearEasing
                            -10f at 300 with LinearEasing
                            5f at 370 with LinearEasing
                        }
                    )
                    showError = false
                }
            }
            LaunchedEffect(shake) { if (shake) { delay(420); showError = false } }
            val popScale by animateFloatAsState(
                targetValue = if (passed) 1.03f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "pop"
            )
            LaunchedEffect(passed) { if (passed) { delay(260); passed = false } }
            AnimatedContent(
                targetState = stageIndex,
                transitionSpec = {
                    slideInHorizontally(tween(320)) { it / 8 } + fadeIn(tween(240)) togetherWith
                        slideOutHorizontally(tween(220)) { -it / 8 } + fadeOut(tween(160))
                },
                label = "stageCard"
            ) { _ ->
            ElevatedCard(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = Color.White.copy(alpha = 0.14f)),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .scale(popScale)
                    .offset { IntOffset(with(density) { shakeTransition.value.dp.roundToPx() }, 0) }
                    .border(
                        width = if (showError) 1.4.dp else 0.dp,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(28.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        current.label,
                        color = Color.White, fontWeight = FontWeight.Medium, fontSize = 18.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stageHint(current.type, voiceVault, questionVault),
                        color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp
                    )
                    Spacer(Modifier.height(18.dp))

                    when (current.type) {
                        StageType.PASSWORD, StageType.PIN -> {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it.filter { c -> !it.contains(' ') } },
                                singleLine = true,
                                visualTransformation = if (visible || current.type == StageType.PIN)
                                    PasswordVisualTransformation() else VisualTransformation.None,
                                trailingIcon = {
                                    if (current.type == StageType.PASSWORD) IconButton(
                                        onClick = { visible = !visible }) {
                                        Icon(
                                            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            null, tint = Color.White.copy(alpha = 0.8f))
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (current.type == StageType.PIN)
                                        KeyboardType.NumberPassword else KeyboardType.Password,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(onGo = {
                                    submitTyped(current.type, input, vault, ::passStage) {
                                        failStage("typed credential wrong")
                                    }
                                }),
                                isError = showError,
                                colors = lockFieldColors()
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    submitTyped(current.type, input, vault, ::passStage) {
                                        failStage("typed credential wrong")
                                    }
                                },
                                enabled = input.isNotBlank() && !throttle.isActive,
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White,
                                    contentColor = MaterialTheme.colorScheme.primary)
                            ) { Text(if (stageIndex + 1 == plan.size) "Finish" else "Next") }
                        }

                        StageType.VOICE -> {
                            FilledTonalButton(
                                onClick = {
                                    if (!recording) {
                                        recording = true
                                        feedback = "Listening…"
                                        scopeLaunch {
                                            try {
                                                val pcm = recorder.recordWord(2500)
                                                val (score, ok) = voiceVault.verify(pcm)
                                                if (ok) passStage() else failStage(
                                                    "voice mismatch (${(score * 100).toInt()}%)")
                                            } catch (e: Exception) {
                                                feedback = "Mic error — check permission"
                                            } finally { recording = false }
                                        }
                                    }
                                },
                                enabled = !recording && !throttle.isActive,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.22f),
                                    contentColor = Color.White)
                            ) {
                                Icon(Icons.Default.Mic, null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (recording) "Say your word…" else "Hold to speak")
                            }
                        }

                        StageType.QUESTION -> {
                            val q = questionVault.all().firstOrNull { it.id == current.refId }
                                ?: questionVault.all().firstOrNull()
                            if (q == null) {
                                Text("No questions configured", color = Color.White)
                            } else {
                                Text("“${q.question}”", color = Color.White,
                                    fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp))
                                OutlinedTextField(
                                    value = input, onValueChange = { input = it },
                                    singleLine = true, isError = showError,
                                    colors = lockFieldColors(),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = {
                                        if (q != null && questionVault.verify(q, input)) passStage()
                                        else failStage("secret answer wrong")
                                    })
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        if (q != null && questionVault.verify(q, input)) passStage()
                                        else failStage("secret answer wrong")
                                    },
                                    enabled = input.isNotBlank() && !throttle.isActive,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = MaterialTheme.colorScheme.primary)
                                ) { Text("Answer") }
                            }
                        }

                        StageType.BIOMETRIC -> {
                            Button(
                                onClick = {
                                    val activity = context as? FragmentActivity
                                    if (activity == null) {
                                        feedback = "Biometric unavailable (activity)"
                                        return@Button
                                    }
                                    val mgr = BiometricManager.from(activity)
                                    val can = mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                                    if (can != BiometricManager.BIOMETRIC_SUCCESS) {
                                        feedback = when (can) {
                                            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                                                "No biometric hardware on this device"
                                            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                                                "Biometric hardware unavailable"
                                            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                                                "No fingerprint/face enrolled — add one in system Settings"
                                            else -> "Biometrics not available (code $can)"
                                        }
                                        return@Button
                                    }
                                    val prompt = BiometricPrompt(
                                        activity,
                                        androidx.core.content.ContextCompat.getMainExecutor(activity),
                                        object : BiometricPrompt.AuthenticationCallback() {
                                            override fun onAuthenticationSucceeded(
                                                r: BiometricPrompt.AuthenticationResult
                                            ) = passStage()
                                            override fun onAuthenticationError(
                                                code: Int, msg: CharSequence
                                            ) {
                                                // User cancel should not count as a security failure
                                                if (code == BiometricPrompt.ERROR_USER_CANCELED ||
                                                    code == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                                                ) {
                                                    feedback = msg.toString()
                                                } else {
                                                    failStage("biometric error: $msg")
                                                }
                                            }
                                            override fun onAuthenticationFailed() =
                                                failStage("biometric rejected")
                                        }
                                    )
                                    // BIOMETRIC_STRONG only — no device-PIN bypass.
                                    // Negative button is required when DEVICE_CREDENTIAL is not used.
                                    prompt.authenticate(
                                        BiometricPrompt.PromptInfo.Builder()
                                            .setTitle(current.label)
                                            .setSubtitle("Stage ${stageIndex + 1} of ${plan.size}")
                                            .setAllowedAuthenticators(
                                                BiometricManager.Authenticators.BIOMETRIC_STRONG
                                            )
                                            .setNegativeButtonText("Cancel")
                                            .build()
                                    )
                                },
                                enabled = !throttle.isActive,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(Icons.Default.Fingerprint, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Use fingerprint / face")
                            }
                        }
                    }

                    feedback?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = errorColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }

                    if (throttle.isActive) {
                        Spacer(Modifier.height(8.dp))
                        Text("Too many tries — wait ${lockoutRemaining}s",
                            color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            }

            } // AnimatedContent

            Spacer(Modifier.weight(1f))

            if (onCancelPreview != null) {
                TextButton(onClick = onCancelPreview) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.width(6.dp))
                    Text("Exit preview", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
    }
}

private fun stageHint(
    type: StageType, voiceVault: VoiceVault, questionVault: QuestionVault
): String = when (type) {
    StageType.PASSWORD -> "Any one of your registered passwords works here"
    StageType.PIN -> "Your numeric PIN"
    StageType.VOICE -> "Enrolled word: “${voiceVault.load()?.word ?: "not set"}”"
    StageType.QUESTION -> "Only you should know this"
    StageType.BIOMETRIC -> "Uses the phone's own sensor — nothing leaves the device"
}

private fun submitTyped(
    type: StageType, input: String, vault: PasswordVault,
    pass: () -> Unit, fail: () -> Unit
) {
    when (type) {
        StageType.PIN -> if (vault.verifyPin(input)) pass() else fail()
        else -> if (vault.verifyAny(input)) pass() else fail()
    }
}

@Composable
private fun lockFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = Color.White,
    focusedIndicatorColor = Color.White.copy(alpha = 0.9f),
    unfocusedIndicatorColor = Color.White.copy(alpha = 0.4f),
    focusedLabelColor = Color.White.copy(alpha = 0.8f),
    unfocusedLabelColor = Color.White.copy(alpha = 0.5f),
)

data class ClockInfo(val hour: Int, val minute: Int, val amPm: Boolean, val timeText: String, val dateText: String)

@Composable
private fun rememberUpdatedClock(): ClockInfo {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(10_000) } }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
    val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
    val m = cal.get(java.util.Calendar.MINUTE)
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val timeText = if (is24) String.format("%02d:%02d", h, m)
        else String.format("%d:%02d %s", (h + 11) % 12 + 1, m, if (h < 12) "AM" else "PM")
    val dateText = java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault())
        .format(java.util.Date(now))
    return ClockInfo(h, m, !is24, timeText, dateText)
}

@Composable
private fun HeroDisplay(greeting: GreetingStore, now: ClockInfo) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        when (greeting.clockStyle.value) {
            "minimal" -> Text(
                now.timeText, color = Color.White, fontSize = 34.sp,
                fontWeight = FontWeight.Thin, letterSpacing = 6.sp
            )
            "big" -> Text(
                now.timeText, color = Color.White, fontSize = 76.sp,
                fontWeight = FontWeight.Bold
            )
            else -> Text(
                now.timeText, color = Color.White, fontSize = 58.sp,
                fontWeight = FontWeight.Light
            )
        }
        Text(now.dateText, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)
        Spacer(Modifier.height(10.dp))
        AnimatedContent(
            targetState = greeting.name.value to greeting.greetingStyle.value,
            transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) },
            label = "greeting"
        ) { _ ->
            Text(
                greeting.greetingFor(now.hour),
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium
            )
        }
        if (greeting.focusWord.value.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.16f),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
            ) {
                Text(
                    greeting.focusWord.value.uppercase(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.5.sp
                )
            }
        }
        if (greeting.quoteEnabled.value) {
            val (q, author) = remember(now.dateText) { DailyQuotes.ofToday() }
            Spacer(Modifier.height(12.dp))
            Text(
                "“$q”",
                color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 18.dp)
            )
            Text("— $author", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }
    }
}

private fun scopeLaunch(block: suspend () -> Unit) {
    kotlinx.coroutines.MainScope().launch { block() }
}
