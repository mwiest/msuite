package com.msuite.todo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.LiveSyncActions
import com.msuite.todo.domain.RelaySetupError
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.SyncDetails
import com.msuite.todo.domain.syncDetails
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.folder_pick
import com.msuite.todo.resources.folder_pick_hint
import com.msuite.todo.resources.folder_sync_configured
import com.msuite.todo.resources.relay_identity_id
import com.msuite.todo.resources.relay_identity_id_hint
import com.msuite.todo.resources.relay_probe_unreachable
import com.msuite.todo.resources.relay_save
import com.msuite.todo.resources.relay_url
import com.msuite.todo.resources.relay_url_hint
import com.msuite.todo.resources.relay_url_insecure
import com.msuite.todo.resources.relay_url_invalid
import com.msuite.todo.resources.sync_backend_folder
import com.msuite.todo.resources.sync_backend_relay
import com.msuite.todo.resources.sync_backend_relay_hint
import com.msuite.todo.resources.sync_backend_s3
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The shared folder's screen: what to pick, the current folder, and the picker; picking one returns ([onDone]). */
@Composable
fun SyncFolderScreen(live: LiveSyncActions, onBack: () -> Unit, onDone: () -> Unit) {
    val backend by live.backend.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SyncMethodScaffold(stringResource(Res.string.sync_backend_folder), onBack) {
        Hint(stringResource(Res.string.folder_pick_hint))
        val folder = (backend as? SyncBackend.Folder)?.let { syncDetails(it, hasS3Secret = false) }
        if (folder is SyncDetails.Folder) {
            Text(stringResource(Res.string.folder_sync_configured), style = MaterialTheme.typography.bodyMedium)
            Text(
                folder.path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Button(
            enabled = !busy,
            onClick = {
                scope.launch {
                    busy = true
                    val picked = live.pickFolder()
                    busy = false
                    if (picked) onDone()
                }
            },
        ) {
            Text(stringResource(Res.string.folder_pick))
        }
    }
}

/**
 * The relay's screen: its address and the group ID for the operator's allowlist. Only https is accepted unless this
 * is a debug build; connecting returns ([onDone]).
 */
@Composable
fun SyncRelayScreen(live: LiveSyncActions, onBack: () -> Unit, onDone: () -> Unit) {
    var url by remember { mutableStateOf(live.remembered.value.relay?.url.orEmpty()) }
    var error by remember { mutableStateOf<RelaySetupError?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val groupId by produceState<String?>(initialValue = null, key1 = live) { value = live.groupId() }
    SyncMethodScaffold(stringResource(Res.string.sync_backend_relay), onBack) {
        Hint(stringResource(Res.string.sync_backend_relay_hint))
        OutlinedTextField(
            value = url,
            onValueChange = {
                url = it
                error = null
            },
            label = { Text(stringResource(Res.string.relay_url)) },
            supportingText = { Text(stringResource(error.message())) },
            isError = error != null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            enabled = !busy,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        error = live.connectRelay(url)
                    } finally {
                        busy = false
                    }
                    if (error == null) onDone()
                }
            },
        ) {
            Text(stringResource(Res.string.relay_save))
        }
        groupId?.let {
            Text(
                stringResource(Res.string.relay_identity_id, it),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(Res.string.relay_identity_id_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The bucket's screen, around [S3Details]; saving returns ([onDone]). */
@Composable
fun SyncS3Screen(live: LiveSyncActions, onBack: () -> Unit, onDone: () -> Unit) {
    val backend by live.backend.collectAsState()
    val remembered by live.remembered.collectAsState()
    SyncMethodScaffold(stringResource(Res.string.sync_backend_s3), onBack) {
        S3Details(initial = remembered.s3Draft(), backend = backend, live = live, onSaved = onDone)
    }
}

@Composable
private fun SyncMethodScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    SettingsScaffold(title, onBack) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

private fun RelaySetupError?.message() = when (this) {
    RelaySetupError.Invalid, RelaySetupError.Unsupported -> Res.string.relay_url_invalid
    RelaySetupError.Insecure -> Res.string.relay_url_insecure
    RelaySetupError.Unreachable -> Res.string.relay_probe_unreachable
    is RelaySetupError.Refused -> refusal.message()
    null -> Res.string.relay_url_hint
}
