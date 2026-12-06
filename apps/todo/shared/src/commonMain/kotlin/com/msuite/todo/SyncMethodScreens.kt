package com.msuite.todo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.LiveSyncActions
import com.msuite.todo.domain.PickedFolder
import com.msuite.todo.domain.RelaySetupError
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.folderPath
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.folder_pick
import com.msuite.todo.resources.folder_pick_hint
import com.msuite.todo.resources.folder_pick_msuite
import com.msuite.todo.resources.folder_pick_same
import com.msuite.todo.resources.folder_pick_unusable
import com.msuite.todo.resources.folder_sync_configured
import com.msuite.todo.resources.ic_check_circle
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
import com.msuite.todo.resources.sync_checking
import com.msuite.todo.resources.sync_connection_works
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/**
 * The shared folder's screen: what to pick, the current folder, and the picker; picking one returns ([onDone]), a
 * folder where no `msuite` folder could be made says so.
 */
@Composable
fun SyncFolderScreen(live: LiveSyncActions, onBack: () -> Unit, onDone: () -> Unit) {
    val backend by live.backend.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var unusable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SyncMethodScaffold(stringResource(Res.string.sync_backend_folder), onBack) {
        Text(
            stringResource(Res.string.folder_pick_hint),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Hint(stringResource(Res.string.folder_pick_same))
        Hint(stringResource(Res.string.folder_pick_msuite))
        (backend as? SyncBackend.Folder)?.uri?.takeIf { it.isNotBlank() }?.let { uri ->
            Text(
                stringResource(Res.string.folder_sync_configured),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                folderPath(uri),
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
                    unusable = picked == PickedFolder.Unusable
                    if (picked is PickedFolder.Folder) onDone()
                }
            },
        ) {
            Text(stringResource(Res.string.folder_pick))
        }
        if (unusable) {
            Text(
                stringResource(Res.string.folder_pick_unusable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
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
    val connecting = remember { mutableStateOf(Connecting.Idle) }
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
        ConnectButton(connecting.value) {
            scope.testAndConnect(connecting, onDone) {
                error = live.connectRelay(url)
                error == null
            }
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

/** What [ConnectButton] is doing: nothing, checking the relay or bucket, or showing that it works. */
internal enum class Connecting { Idle, Checking, Works }

private val WORKS_SHOWN = 1.2.seconds

/** Runs [connect], which checks before it switches; on success shows that it works for a moment, then [onDone]. */
internal fun CoroutineScope.testAndConnect(
    state: MutableState<Connecting>,
    onDone: () -> Unit,
    connect: suspend () -> Boolean,
) = launch {
    state.value = Connecting.Checking
    val works = try {
        connect()
    } finally {
        state.value = Connecting.Idle
    }
    if (works) {
        state.value = Connecting.Works
        delay(WORKS_SHOWN)
        onDone()
    }
}

/** Test and connect, with a line below while it checks and once it works. */
@Composable
internal fun ConnectButton(state: Connecting, onClick: () -> Unit) {
    Button(enabled = state == Connecting.Idle, onClick = onClick) {
        Text(stringResource(Res.string.relay_save))
    }
    if (state == Connecting.Idle) return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        if (state == Connecting.Checking) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                painterResource(Res.drawable.ic_check_circle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(
                if (state ==
                    Connecting.Checking
                ) {
                    Res.string.sync_checking
                } else {
                    Res.string.sync_connection_works
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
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
