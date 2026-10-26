package com.multipass.lockscreen.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.multipass.lockscreen.R
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordEntry
import com.multipass.lockscreen.data.PasswordVault

/**
 * Setup screen: manage an arbitrary number of password slots (4+ recommended).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    vault: PasswordVault,
    prefs: AppPrefs,
    onUnlockRequest: () -> Unit,
    onLockNow: () -> Unit
) {
    var entries by remember { mutableStateOf(vault.list()) }
    var label by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        snackbarHost = { SnackbarHost(snackbarHost) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (password.length < PasswordVault.MIN_LENGTH) {
                        scope.launch { snackbarHost.showSnackbar(
                            "Password must be at least ${PasswordVault.MIN_LENGTH} characters"
                        ) }
                    } else if (vault.add(label.trim(), password)) {
                        entries = vault.list()
                        label = ""; password = ""
                        keyboard?.hide()
                        scope.launch { snackbarHost.showSnackbar("Password slot added") }
                    } else {
                        scope.launch { snackbarHost.showSnackbar("That password is already registered") }
                    }
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_password)) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Status card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "${entries.size} / ∞ passwords",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = if (entries.size < PasswordVault.RECOMMENDED_MIN_PASSWORDS)
                                stringResource(R.string.recommend_four)
                            else stringResource(R.string.good_coverage),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.slot_label_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.new_password_hint)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                supportingText = {
                    Text(stringResource(R.string.min_length, PasswordVault.MIN_LENGTH))
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            // Biometrics toggle (optional extra unlock method)
            var bioOn by remember { mutableStateOf(prefs.biometricsEnabled) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.height(56.dp)) {
                        Text(
                            stringResource(R.string.biometric_toggle_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            stringResource(R.string.biometric_toggle_subtitle),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    Switch(
                        checked = bioOn,
                        onCheckedChange = {
                            bioOn = it
                            prefs.biometricsEnabled = it
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.saved_passwords),
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(8.dp))

            entries.forEach { entry ->
                PasswordRow(entry) {
                    vault.remove(entry.id)
                    entries = vault.list()
                }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onLockNow,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    enabled = entries.isNotEmpty()
                ) {
                    Text(stringResource(R.string.lock_now))
                }
                FilledTonalButton(
                    onClick = onUnlockRequest,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    enabled = entries.isNotEmpty()
                ) {
                    Text(stringResource(R.string.try_lock_screen))
                }
            }
        }
    }
}

@Composable
private fun PasswordRow(entry: PasswordEntry, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.height(56.dp)) {
                Text(entry.label, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Added ${java.text.DateFormat.getDateInstance().format(entry.createdAt)}",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.delete_slot),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
