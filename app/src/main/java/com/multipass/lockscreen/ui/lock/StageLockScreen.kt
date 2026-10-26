package com.multipass.lockscreen.ui.lock

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
    plan: StagePlan,
    onUnlocked: () -> Unit,
    onCancelPreview: (() -> Unit)? = null,
) {
    val context = LocalContext.current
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
    var recording by remember { mutableStateOf(false) }
    var lockoutRemaining by remember { mutableStateOf(throttle.remainingSeconds) }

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
        input = ""
        if (stageIndex + 1 >= plan.size) {
            throttle.onSuccess()
            prefs.locked = false
            onUnlocked()
        } else {
            stageIndex++
        }
    }

    fun failStage(reason: String) {
        throttle.onFailure()
        lockoutRemaining = throttle.remainingSeconds
        showError = true
        feedback = "✕"
        input = ""
        triggerIntruderSnap(reason)
    }

    val current = plan.stages.getOrNull(stageIndex) ?: return
    val errorColor by animateColorAsState(
        if (showError) MaterialTheme.colorScheme.error else Color.White
    )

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
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── Clock header: ultra clean ──
            val timeText = rememberUpdatedTime()
            Text(timeText.first, color = Color.White, fontSize = 58.sp, fontWeight = FontWeight.Light)
            Text(timeText.second, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)
            Spacer(Modifier.height(28.dp))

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

            // ── Glass card for the current stage ──
            ElevatedCard(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = Color.White.copy(alpha = 0.14f)),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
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
                                    if (activity == null) { failStage("no activity"); return@Button }
                                    val prompt = BiometricPrompt(activity,
                                        androidx.core.content.ContextCompat.getMainExecutor(activity),
                                        object : BiometricPrompt.AuthenticationCallback() {
                                            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = passStage()
                                            override fun onAuthenticationError(e: Int, msg: CharSequence) { feedback = msg.toString() }
                                            override fun onAuthenticationFailed() = failStage("biometric rejected")
                                        })
                                    prompt.authenticate(
                                        BiometricPrompt.PromptInfo.Builder()
                                            .setTitle(current.label)
                                            .setSubtitle("Stage ${stageIndex + 1} of ${plan.size}")
                                            .setAllowedAuthenticators(
                                                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                                            .build())
                                },
                                enabled = !throttle.isActive,
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White,
                                    contentColor = MaterialTheme.colorScheme.primary)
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

@Composable
private fun rememberUpdatedTime(): Pair<String, String> {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(10_000) } }
    val d = java.util.Date(now)
    val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(d)
    val date = java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(d)
    return time to date
}

private fun scopeLaunch(block: suspend () -> Unit) {
    kotlinx.coroutines.MainScope().launch { block() }
}
