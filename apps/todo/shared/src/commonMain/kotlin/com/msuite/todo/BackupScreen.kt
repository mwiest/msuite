package com.msuite.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.msuite.core.crypto.BackupFile
import com.msuite.todo.domain.BackupActions
import com.msuite.todo.domain.BackupCheck
import com.msuite.todo.domain.BackupPick
import com.msuite.todo.domain.BackupResult
import com.msuite.todo.domain.PasswordProblem
import com.msuite.todo.domain.RestoreMode
import com.msuite.todo.domain.RestoreResult
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.passwordProblem
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.backup
import com.msuite.todo.resources.backup_copy
import com.msuite.todo.resources.backup_deferred
import com.msuite.todo.resources.backup_delete_own
import com.msuite.todo.resources.backup_hint
import com.msuite.todo.resources.backup_keep_own
import com.msuite.todo.resources.backup_merge
import com.msuite.todo.resources.backup_other_text
import com.msuite.todo.resources.backup_other_title
import com.msuite.todo.resources.backup_own_data_text
import com.msuite.todo.resources.backup_own_data_title
import com.msuite.todo.resources.backup_password
import com.msuite.todo.resources.backup_password_again
import com.msuite.todo.resources.backup_password_hint
import com.msuite.todo.resources.backup_password_mismatch
import com.msuite.todo.resources.backup_password_too_short
import com.msuite.todo.resources.backup_restore
import com.msuite.todo.resources.backup_restore_title
import com.msuite.todo.resources.backup_restored
import com.msuite.todo.resources.backup_same_text
import com.msuite.todo.resources.backup_same_title
import com.msuite.todo.resources.backup_save
import com.msuite.todo.resources.backup_save_title
import com.msuite.todo.resources.backup_saved
import com.msuite.todo.resources.backup_switch
import com.msuite.todo.resources.backup_sync_on
import com.msuite.todo.resources.backup_too_new
import com.msuite.todo.resources.backup_unreadable
import com.msuite.todo.resources.backup_working
import com.msuite.todo.resources.backup_write_failed
import com.msuite.todo.resources.backup_wrong_password
import com.msuite.todo.resources.cancel
import com.msuite.todo.resources.onboarding_restore_summary
import com.msuite.todo.resources.onboarding_words
import com.msuite.todo.resources.recovery
import com.msuite.todo.resources.recovery_manage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The dialog the Backup screen has open, if any. */
private sealed interface BackupDialog {
    data object SavePassword : BackupDialog

    class RestorePassword(val picked: BackupPick.NeedsPassword) : BackupDialog

    /** A backup of this device's identity: merge, or cancel. */
    class SameIdentity(val ready: BackupCheck.Ready) : BackupDialog

    /** Another identity's backup: switch to it, copy its tasks only, or cancel. */
    class OtherIdentity(val ready: BackupCheck.Ready) : BackupDialog

    /** After choosing to switch: keep or delete this device's own data, or cancel. */
    class OwnData(val ready: BackupCheck.Ready) : BackupDialog
}

/** The Backup screen's state and steps; one operation runs at a time. */
private class BackupFlow(private val backup: BackupActions, private val scope: CoroutineScope) {
    var dialog by mutableStateOf<BackupDialog?>(null)
    var message by mutableStateOf<StringResource?>(null)
    var busy by mutableStateOf(false)
        private set

    // A second launch would replace the pending picker request, and the first would never return.
    private fun run(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            message = null
            action()
            busy = false
        }
    }

    fun save(password: String) {
        dialog = null
        run { message = backup.save(password).label() }
    }

    fun pick() = run {
        when (val picked = backup.pick()) {
            is BackupPick.NeedsPassword -> dialog = BackupDialog.RestorePassword(picked)
            else -> message = picked.label()
        }
    }

    suspend fun check(picked: BackupPick.NeedsPassword, password: String) = backup.check(picked, password)

    fun checked(checked: BackupCheck) {
        dialog = null
        when {
            checked !is BackupCheck.Ready -> message = checked.label()
            !checked.hasIdentity -> switch(checked)
            checked.otherIdentity -> dialog = BackupDialog.OtherIdentity(checked)
            else -> dialog = BackupDialog.SameIdentity(checked)
        }
    }

    fun switch(ready: BackupCheck.Ready) {
        if (ready.hasOwnData) dialog = BackupDialog.OwnData(ready) else restore(ready, RestoreMode.Switch)
    }

    fun restore(ready: BackupCheck.Ready, mode: RestoreMode) {
        dialog = null
        run {
            message = when (backup.restore(ready, mode)) {
                RestoreResult.Restored -> Res.string.backup_restored
                RestoreResult.Deferred -> Res.string.backup_deferred
            }
        }
    }
}

/**
 * Save a password-protected backup and restore one (decision 0093); below, the recovery words on
 * their own screen. Saving asks for the password first, so the key is derived after the pick.
 */
@Composable
fun BackupScreen(container: TodoContainer, onBack: () -> Unit, onRecovery: () -> Unit) {
    val backend by container.settings.syncBackend.collectAsState()
    val scope = rememberCoroutineScope()
    val flow = remember(container) { BackupFlow(container.backup, scope) }

    SettingsScaffold(stringResource(Res.string.backup), onBack) {
        Column(Modifier.padding(16.dp)) {
            Hint(stringResource(Res.string.backup_hint))
            if (backend !=
                SyncBackend.None
            ) {
                Hint(stringResource(Res.string.backup_sync_on), Modifier.padding(top = 8.dp))
            }
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !flow.busy, onClick = { flow.dialog = BackupDialog.SavePassword }) {
                    Text(stringResource(Res.string.backup_save))
                }
                OutlinedButton(enabled = !flow.busy, onClick = flow::pick) {
                    Text(stringResource(Res.string.backup_restore))
                }
            }
            if (flow.busy) Working(Modifier.padding(top = 16.dp))
            flow.message?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        HorizontalDivider()
        SettingsRow(null, stringResource(Res.string.recovery), stringResource(Res.string.recovery_manage), onRecovery)
    }
    BackupDialogs(flow)
}

/**
 * Onboarding's way back from a backup file: restore only, the recovery key below. [scope] outlives
 * this screen, which leaves as soon as the backup's root is adopted.
 */
@Composable
fun RestoreBackupScreen(backup: BackupActions, scope: CoroutineScope, onBack: () -> Unit, onRecovery: () -> Unit) {
    val flow = remember(backup) { BackupFlow(backup, scope) }
    SettingsScaffold(stringResource(Res.string.backup_restore), onBack) {
        Column(Modifier.padding(16.dp)) {
            Hint(stringResource(Res.string.onboarding_restore_summary))
            Button(enabled = !flow.busy, onClick = flow::pick, modifier = Modifier.padding(top = 16.dp)) {
                Text(stringResource(Res.string.backup_restore))
            }
            if (flow.busy) Working(Modifier.padding(top = 16.dp))
            flow.message?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            TextButton(onClick = onRecovery, modifier = Modifier.padding(top = 16.dp)) {
                Text(stringResource(Res.string.onboarding_words))
            }
        }
    }
    BackupDialogs(flow)
}

@Composable
private fun BackupDialogs(flow: BackupFlow) {
    val close = { flow.dialog = null }
    when (val open = flow.dialog) {
        BackupDialog.SavePassword -> SavePasswordDialog(close, flow::save)

        is BackupDialog.RestorePassword ->
            RestorePasswordDialog({ flow.check(open.picked, it) }, close, flow::checked)

        is BackupDialog.SameIdentity -> ChoiceDialog(
            Res.string.backup_same_title,
            Res.string.backup_same_text,
            listOf(Choice(Res.string.backup_merge) { flow.restore(open.ready, RestoreMode.Merge) }),
            close,
        )

        is BackupDialog.OtherIdentity -> ChoiceDialog(
            Res.string.backup_other_title,
            Res.string.backup_other_text,
            listOf(
                Choice(Res.string.backup_switch) { flow.switch(open.ready) },
                Choice(Res.string.backup_copy) { flow.restore(open.ready, RestoreMode.Merge) },
            ),
            close,
        )

        is BackupDialog.OwnData -> ChoiceDialog(
            Res.string.backup_own_data_title,
            Res.string.backup_own_data_text,
            listOf(
                Choice(Res.string.backup_keep_own) { flow.restore(open.ready, RestoreMode.Switch) },
                Choice(Res.string.backup_delete_own, destructive = true) {
                    flow.restore(open.ready, RestoreMode.SwitchAndDelete)
                },
            ),
            close,
        )

        null -> Unit
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun BackupResult.label(): StringResource? = when (this) {
    BackupResult.Saved -> Res.string.backup_saved
    BackupResult.Cancelled -> null
    BackupResult.WriteFailed -> Res.string.backup_write_failed
}

private fun BackupPick.label(): StringResource? = when (this) {
    BackupPick.Cancelled, is BackupPick.NeedsPassword -> null
    BackupPick.Unreadable -> Res.string.backup_unreadable
}

private fun BackupCheck.label(): StringResource = when (this) {
    BackupCheck.WrongPassword -> Res.string.backup_wrong_password
    BackupCheck.TooNew -> Res.string.backup_too_new
    BackupCheck.Unreadable -> Res.string.backup_unreadable
    is BackupCheck.Ready -> Res.string.backup_restored
}
