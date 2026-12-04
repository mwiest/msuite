package com.msuite.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import com.msuite.todo.domain.MAX_IDENTITY_NAME_LENGTH
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.cancel
import com.msuite.todo.resources.ic_edit
import com.msuite.todo.resources.ic_mobile_camera
import com.msuite.todo.resources.ic_passkey
import com.msuite.todo.resources.ic_qr_code
import com.msuite.todo.resources.ic_shield
import com.msuite.todo.resources.identity
import com.msuite.todo.resources.identity_devices
import com.msuite.todo.resources.identity_name
import com.msuite.todo.resources.identity_name_hint
import com.msuite.todo.resources.identity_name_placeholder
import com.msuite.todo.resources.identity_name_title
import com.msuite.todo.resources.identity_restore
import com.msuite.todo.resources.identity_restore_header
import com.msuite.todo.resources.identity_restore_summary
import com.msuite.todo.resources.identity_unnamed
import com.msuite.todo.resources.link_device
import com.msuite.todo.resources.link_device_summary
import com.msuite.todo.resources.link_to_identity
import com.msuite.todo.resources.link_to_identity_summary
import com.msuite.todo.resources.save
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The identity's name, and the two ways to link devices (plans/settings.md, decision 0095). */
@Composable
fun IdentityScreen(container: TodoContainer, onBack: () -> Unit, onOpen: (SettingsDestination) -> Unit) {
    val name by container.names.names.collectAsState("")
    var renaming by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    SettingsScaffold(stringResource(Res.string.identity), onBack) {
        ListItem(
            headlineContent = { Text(stringResource(Res.string.identity_name)) },
            supportingContent = { Text(name.ifEmpty { stringResource(Res.string.identity_unnamed) }) },
            leadingContent = { Icon(painterResource(Res.drawable.ic_passkey), contentDescription = null) },
            trailingContent = {
                Icon(painterResource(Res.drawable.ic_edit), stringResource(Res.string.identity_name_title))
            },
            modifier = Modifier.clickable(role = Role.Button) { renaming = true },
        )
        GroupHeader(stringResource(Res.string.identity_devices))
        SettingsRow(
            Res.drawable.ic_qr_code,
            stringResource(Res.string.link_device),
            stringResource(Res.string.link_device_summary),
        ) { onOpen(SettingsDestination.LinkDevice) }
        SettingsRow(
            Res.drawable.ic_mobile_camera,
            stringResource(Res.string.link_to_identity),
            stringResource(Res.string.link_to_identity_summary),
        ) { onOpen(SettingsDestination.LinkToIdentity) }
        GroupHeader(stringResource(Res.string.identity_restore_header))
        SettingsRow(
            Res.drawable.ic_shield,
            stringResource(Res.string.identity_restore),
            stringResource(Res.string.identity_restore_summary),
        ) { onOpen(SettingsDestination.Backup) }
    }

    if (renaming) {
        IdentityNameDialog(name, onDismiss = { renaming = false }) { newName ->
            renaming = false
            scope.launch { container.names.rename(newName) }
        }
    }
}

/** Asks for the identity's name; a blank one is not saved. */
@Composable
private fun IdentityNameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val save = { if (name.isNotBlank()) onSave(name.trim()) else onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.identity_name_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_IDENTITY_NAME_LENGTH) },
                modifier = Modifier.focusRequester(focus),
                placeholder = { Text(stringResource(Res.string.identity_name_placeholder)) },
                supportingText = { Text(stringResource(Res.string.identity_name_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(onClick = save) { Text(stringResource(Res.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
