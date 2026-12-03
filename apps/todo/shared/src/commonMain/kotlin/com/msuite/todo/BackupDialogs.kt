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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.msuite.core.crypto.BackupFile
import com.msuite.todo.domain.BackupActions
import com.msuite.todo.domain.BackupCheck
import com.msuite.todo.domain.BackupPick
import com.msuite.todo.domain.BackupResult
import com.msuite.todo.domain.PasswordProblem
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.passwordProblem
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.backup
import com.msuite.todo.resources.backup_delete_own
import com.msuite.todo.resources.backup_hint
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
import com.msuite.todo.resources.backup_save
import com.msuite.todo.resources.backup_save_title
import com.msuite.todo.resources.backup_saved
import com.msuite.todo.resources.backup_sync_on
import com.msuite.todo.resources.backup_too_new
import com.msuite.todo.resources.backup_unreadable
import com.msuite.todo.resources.backup_working
import com.msuite.todo.resources.backup_write_failed
import com.msuite.todo.resources.backup_wrong_password
import com.msuite.todo.resources.cancel
import com.msuite.todo.resources.recovery
import com.msuite.todo.resources.recovery_manage
import com.msuite.todo.resources.restore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** PBKDF2 takes a moment on purpose (0093): say so rather than look stuck. */
@Composable
internal fun Working(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(Res.string.backup_working), Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun PasswordField(value: String, label: String, enabled: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The new password, typed twice (decision 0093). */
@Composable
internal fun SavePasswordDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<PasswordProblem?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.backup_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.backup_password_hint, BackupFile.MIN_PASSWORD_LENGTH))
                PasswordField(password, stringResource(Res.string.backup_password)) {
                    password = it
                    shown = null
                }
                PasswordField(confirm, stringResource(Res.string.backup_password_again)) {
                    confirm = it
                    shown = null
                }
                shown?.let {
                    Text(
                        when (it) {
                            PasswordProblem.TooShort ->
                                stringResource(Res.string.backup_password_too_short, BackupFile.MIN_PASSWORD_LENGTH)

                            PasswordProblem.Mismatch -> stringResource(Res.string.backup_password_mismatch)
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                shown = passwordProblem(password, confirm)
                if (shown == null) onSave(password)
            }) { Text(stringResource(Res.string.backup_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The backup's password; a wrong one keeps the dialog open to try again. */
@Composable
internal fun RestorePasswordDialog(
    check: suspend (String) -> BackupCheck,
    onDismiss: () -> Unit,
    onChecked: (BackupCheck) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(Res.string.backup_restore_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordField(password, stringResource(Res.string.backup_password), enabled = !busy) {
                    password = it
                    wrong = false
                }
                if (wrong) {
                    Text(
                        stringResource(Res.string.backup_wrong_password),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (busy) Working()
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && password.isNotEmpty(), onClick = {
                scope.launch {
                    busy = true
                    val checked = check(password)
                    busy = false
                    if (checked == BackupCheck.WrongPassword) wrong = true else onChecked(checked)
                }
            }) { Text(stringResource(Res.string.restore)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

/** One way out of a [ChoiceDialog]; a [destructive] one is shown in the error color. */
internal class Choice(val label: StringResource, val destructive: Boolean = false, val onClick: () -> Unit)

/** A question with its [choices] stacked, longest German labels included, and Cancel always last. */
@Composable
internal fun ChoiceDialog(title: StringResource, text: StringResource, choices: List<Choice>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                choices.forEach { choice ->
                    TextButton(onClick = choice.onClick) {
                        Text(
                            stringResource(choice.label),
                            color = if (choice.destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        },
    )
}
