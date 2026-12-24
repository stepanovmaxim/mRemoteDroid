package com.mremotedroid.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.freerdp.freerdpcore.presentation.SessionIntents
import com.mremotedroid.app.R
import com.mremotedroid.app.data.backup.BackupCrypto
import com.mremotedroid.app.data.backup.BackupManager
import com.mremotedroid.app.data.repo.ConnectionRepository
import com.mremotedroid.app.data.settings.AppSettings
import com.mremotedroid.app.security.BiometricGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, repo: ConnectionRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val backup = remember { BackupManager(context, repo, settings) }

    // re-read after a restored backup changed them
    var generation by remember { mutableStateOf(0) }
    var biometric by remember { mutableStateOf(settings.biometricLock) }
    var certificates by remember(generation) { mutableStateOf(SessionIntents.isCheckCertificates(context)) }
    var screenOn by remember(generation) { mutableStateOf(SessionIntents.isKeepScreenOn(context)) }
    var reachability by remember(generation) { mutableStateOf(settings.showReachability) }
    var scale by remember(generation) { mutableStateOf(SessionIntents.getDesktopScale(context)) }

    var scaleDialog by remember { mutableStateOf(false) }
    var createDialog by remember { mutableStateOf(false) }
    var restoreDialog by remember { mutableStateOf(false) }
    // kept in memory only: a password must not end up in the saved state
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }

    fun unlocked(subtitle: Int, then: () -> Unit) {
        if (!settings.biometricLock || activity == null) return then()
        BiometricGate.authenticate(
            activity = activity,
            title = resources.getString(R.string.unlock_title),
            subtitle = resources.getString(subtitle),
            onSuccess = then,
            onFailure = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        )
    }

    fun run(block: suspend () -> String) {
        working = true
        scope.launch {
            result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: BackupCrypto.WrongPasswordException) {
                resources.getString(R.string.backup_wrong_password)
            } catch (_: BackupCrypto.NotABackupException) {
                resources.getString(R.string.backup_not_a_backup)
            } catch (e: Exception) {
                resources.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
            }
            password = ""
            working = false
            generation++
        }
    }

    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && password.isNotEmpty()) run {
            backup.create(uri, password)
            resources.getString(R.string.backup_done)
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && password.isNotEmpty()) run {
            resources.getString(R.string.backup_restored, backup.restore(uri, password))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Section(R.string.settings_security)
            SwitchRow(R.string.menu_biometric, R.string.settings_biometric_hint, biometric) { on ->
                if (on) {
                    settings.biometricLock = true
                    biometric = true
                } else {
                    unlocked(R.string.settings_biometric_off) {
                        settings.biometricLock = false
                        biometric = false
                    }
                }
            }
            SwitchRow(R.string.settings_certificates, R.string.settings_certificates_hint, certificates) {
                SessionIntents.setCheckCertificates(context, it)
                certificates = it
            }
            HorizontalDivider()

            Section(R.string.settings_sessions)
            ActionRow(
                stringResource(R.string.menu_default_scale),
                if (scale == 0) stringResource(R.string.scale_auto) else "$scale%"
            ) { scaleDialog = true }
            SwitchRow(R.string.settings_screen_on, R.string.settings_screen_on_hint, screenOn) {
                SessionIntents.setKeepScreenOn(context, it)
                screenOn = it
            }
            SwitchRow(R.string.menu_reachability, R.string.settings_reachability_hint, reachability) {
                settings.showReachability = it
                reachability = it
            }
            HorizontalDivider()

            Section(R.string.settings_backup)
            ActionRow(stringResource(R.string.backup_create), stringResource(R.string.backup_create_hint)) {
                unlocked(R.string.backup_create) { createDialog = true }
            }
            ActionRow(stringResource(R.string.backup_restore), stringResource(R.string.backup_restore_hint)) {
                unlocked(R.string.backup_restore) { restoreDialog = true }
            }
        }
    }

    if (scaleDialog) {
        ScaleDialog(scale, onDismiss = { scaleDialog = false }) {
            SessionIntents.setDesktopScale(context, it)
            scale = it
            scaleDialog = false
        }
    }
    if (createDialog) {
        BackupPasswordDialog(create = true, onDismiss = { createDialog = false }) {
            password = it
            createDialog = false
            createFile.launch("mRemoteDroid-${LocalDate.now()}.mrdbackup")
        }
    }
    if (restoreDialog) {
        BackupPasswordDialog(create = false, onDismiss = { restoreDialog = false }) {
            password = it
            restoreDialog = false
            openFile.launch(arrayOf("*/*"))
        }
    }
    if (working) {
        AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.backup_working))
                }
            },
            confirmButton = {}
        )
    }
    result?.let { text ->
        AlertDialog(
            onDismissRequest = { result = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { result = null }) { Text(stringResource(R.string.action_ok)) } }
        )
    }
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SwitchRow(title: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowText(stringResource(title), stringResource(hint), Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ActionRow(title: String, hint: String, onClick: () -> Unit) {
    RowText(title, hint, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp))
}

@Composable
private fun RowText(title: String, hint: String, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ScaleDialog(current: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var selected by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_default_scale)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.default_scale_hint), style = MaterialTheme.typography.bodySmall)
                SessionIntents.SCALE_OPTIONS.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = option },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == option, onClick = { selected = option })
                        Text(if (option == 0) stringResource(R.string.scale_auto) else "$option%")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun BackupPasswordDialog(create: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = create && password.length < MIN_PASSWORD
    val mismatch = create && repeat != password

    @Composable
    fun Field(value: String, label: Int, error: String?, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (create) R.string.backup_create else R.string.backup_restore)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (create) R.string.backup_password_hint else R.string.backup_restore_warning),
                    style = MaterialTheme.typography.bodySmall
                )
                Field(
                    password, R.string.file_password,
                    stringResource(R.string.backup_password_short, MIN_PASSWORD).takeIf { tooShort && password.isNotEmpty() }
                ) { password = it }
                if (create) {
                    Field(
                        repeat, R.string.backup_password_repeat,
                        stringResource(R.string.backup_password_mismatch).takeIf { mismatch && repeat.isNotEmpty() }
                    ) { repeat = it }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty() && !tooShort && !mismatch) {
                Text(stringResource(if (create) R.string.export_save_file else R.string.backup_choose_file))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

private const val MIN_PASSWORD = 8
