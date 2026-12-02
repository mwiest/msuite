package com.msuite.todo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.SyncStatus
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.folder_looks_empty
import com.msuite.todo.resources.folder_sync_failing
import com.msuite.todo.resources.relay_looks_empty
import com.msuite.todo.resources.relay_unreachable
import com.msuite.todo.resources.s3_looks_empty
import com.msuite.todo.resources.s3_unreachable
import com.msuite.todo.resources.sync_backend_folder
import com.msuite.todo.resources.sync_backend_none
import com.msuite.todo.resources.sync_backend_none_hint
import com.msuite.todo.resources.sync_backend_relay
import com.msuite.todo.resources.sync_backend_s3
import com.msuite.todo.resources.sync_confirm_empty
import com.msuite.todo.resources.sync_last_sync
import com.msuite.todo.resources.sync_never_synced
import com.msuite.todo.resources.sync_now
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The active backend at a glance: its name, the last sync or what is wrong, and Sync now. */
@Composable
internal fun StatusCard(
    backend: SyncBackend,
    status: SyncStatus,
    canSync: Boolean,
    onSync: () -> Unit,
    onConfirmEmpty: () -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(backend.label()), style = MaterialTheme.typography.titleMedium)
            if (backend == SyncBackend.None) {
                Text(
                    stringResource(Res.string.sync_backend_none_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                SyncStatusLines(status, backend, onConfirmEmpty)
                Button(enabled = canSync, onClick = onSync, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(Res.string.sync_now))
                }
            }
        }
    }
}

private fun SyncBackend.label(): StringResource = when (this) {
    SyncBackend.None -> Res.string.sync_backend_none
    is SyncBackend.Folder -> Res.string.sync_backend_folder
    is SyncBackend.Relay -> Res.string.sync_backend_relay
    is SyncBackend.S3 -> Res.string.sync_backend_s3
}

@Composable
private fun SyncStatusLines(status: SyncStatus, backend: SyncBackend, onConfirmEmpty: () -> Unit) {
    Text(
        status.lastSync?.let { stringResource(Res.string.sync_last_sync, syncTimeText(it)) }
            ?: stringResource(Res.string.sync_never_synced),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    statusMessage(status, backend)?.let { message ->
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (status.looksEmpty) {
        Text(
            stringResource(
                when (backend) {
                    is SyncBackend.Relay -> Res.string.relay_looks_empty
                    is SyncBackend.S3 -> Res.string.s3_looks_empty
                    else -> Res.string.folder_looks_empty
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
        TextButton(onClick = onConfirmEmpty) {
            Text(stringResource(Res.string.sync_confirm_empty))
        }
    }
}

private fun statusMessage(status: SyncStatus, backend: SyncBackend): StringResource? =
    status.refused?.refusal?.message()
        ?: status.s3Refused?.refusal?.message()
        ?: when {
            !status.failing -> null
            backend is SyncBackend.Relay -> Res.string.relay_unreachable
            backend is SyncBackend.S3 -> Res.string.s3_unreachable
            else -> Res.string.folder_sync_failing
        }
