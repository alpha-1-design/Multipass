package com.multipass.lockscreen.ui.lock

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.multipass.lockscreen.R
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.util.AttemptThrottle
import kotlinx.coroutines.delay

/**
 * The lock overlay. Any one of the registered passwords unlocks.
 */
@Composable
fun LockScreen(
    vault: PasswordVault,
    prefs: AppPrefs,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val throttle = remember { AttemptThrottle() }

    var input by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var lockoutRemaining by remember { mutableStateOf(throttle.remainingSeconds) }

    // Tick the lockout countdown while active
    LaunchedEffect(lockoutRemaining) {
        while (throttle.isActive) {
            delay(1000)
            lockoutRemaining = throttle.remainingSeconds
        }
    }

    fun attemptUnlock(candidate: String) {
        if (throttle.isActive) return
        if (vault.verifyAny(candidate)) {
            throttle.onSuccess()
            prefs.locked = false
            onUnlocked()
        } else {
            throttle.onFailure()
            lockoutRemaining = throttle.remainingSeconds
            showError = true
            input = ""
        }
    }

    val errorColor by animateColorAsState(
        if (showError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.lock_title),
            style = MaterialTheme.typography.displayLarge,
            color = errorColor
        )
        Text(
            text = stringResource(R.string.lock_subtitle, vault.count()),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))

        OutlinedTextField(
            value = input,
            onValueChange = { input = it; showError = false },
            label = { Text(stringResource(R.string.enter_password)) },
            singleLine = true,
            isError = showError,
            enabled = !throttle.isActive,
            visualTransformation = if (visible) VisualTransformation.None
            else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { attemptUnlock(input) }),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = null
                    )
                }
            },
            supportingText = if (showError) {
                { Text(stringResource(R.string.wrong_password)) }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        if (throttle.isActive) {
            Text(
                text = stringResource(R.string.too_many_attempts, lockoutRemaining),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleLarge
            )
        }

        Button(
            onClick = { attemptUnlock(input) },
            enabled = input.isNotEmpty() && !throttle.isActive,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(stringResource(R.string.unlock), style = MaterialTheme.typography.titleLarge)
        }

        if (prefs.biometricsEnabled &&
            BiometricManager.from(context)
                .canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        ) {
            Spacer(Modifier.height(12.dp))
            FilledTonalIconButton(
                onClick = {
                    val prompt = BiometricPrompt(
                        context as FragmentActivity,
                        androidx.core.content.ContextCompat.getMainExecutor(context),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(
                                result: BiometricPrompt.AuthenticationResult
                            ) {
                                prefs.locked = false
                                onUnlocked()
                            }
                        }
                    )
                    prompt.authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle(context.getString(R.string.biometric_title))
                            .setSubtitle(context.getString(R.string.biometric_subtitle))
                            .setNegativeButtonText(context.getString(R.string.use_password))
                            .setAllowedAuthenticators(BIOMETRIC_STRONG)
                            .build()
                    )
                },
                modifier = Modifier.size(64.dp)
            ) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
            }
        }
    }
}
