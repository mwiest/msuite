package com.msuite.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.msuite.core.relay.RelayRefusal
import com.msuite.core.s3.S3Refusal
import com.msuite.todo.domain.LiveSyncActions
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.SyncDetails
import com.msuite.todo.domain.SyncMethod
import com.msuite.todo.domain.syncDetails
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.ic_check
import com.msuite.todo.resources.ic_chevron_right
import com.msuite.todo.resources.relay_forbidden
import com.msuite.todo.resources.relay_full
import com.msuite.todo.resources.relay_too_large
import com.msuite.todo.resources.relay_unauthorized
import com.msuite.todo.resources.s3_bad_credentials
import com.msuite.todo.resources.s3_clock_skew
import com.msuite.todo.resources.s3_forbidden
import com.msuite.todo.resources.s3_no_bucket
import com.msuite.todo.resources.s3_wrong_region
import com.msuite.todo.resources.sync_backend
import com.msuite.todo.resources.sync_backend_folder_desc
import com.msuite.todo.resources.sync_backend_none
import com.msuite.todo.resources.sync_backend_none_desc
import com.msuite.todo.resources.sync_backend_relay_desc
import com.msuite.todo.resources.sync_backend_s3_desc
import com.msuite.todo.resources.sync_details
import com.msuite.todo.resources.sync_details_s3
import com.msuite.todo.resources.sync_not_configured
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Sync screen's content: a status card for the active method (last sync, problems, Sync now),
 * then the methods. The active one is a raised card whose Details row opens its own screen
 * ([onDetails]). Tapping a method with remembered settings switches to it; one without opens its
 * screen, and saving there switches.
 */
@Composable
fun SyncBackendSection(live: LiveSyncActions, onDetails: (SyncMethod) -> Unit) {
    val backend by live.backend.collectAsState()
    val status by live.status.collectAsState()
    val remembered by live.remembered.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    StatusCard(
        backend = backend,
        status = status,
        canSync = !busy && (backend !is SyncBackend.S3 || live.hasS3Secret()),
        onSync = {
            scope.launch {
                busy = true
                live.syncNow()
                busy = false
            }
        },
        onConfirmEmpty = { scope.launch { live.confirmEmpty() } },
    )
    Text(
        stringResource(Res.string.sync_backend),
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    val details = syncDetails(backend, live.hasS3Secret())
    Column(
        Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MethodOption(
            Res.string.sync_backend_none,
            Res.string.sync_backend_none_desc,
            selected = backend == SyncBackend.None,
            details = null,
            onSelect = { live.setBackend(SyncBackend.None) },
            onDetails = {},
        )
        val methods = listOf(
            SyncMethod.Folder to remembered.folder,
            SyncMethod.Relay to remembered.relay,
            SyncMethod.S3 to remembered.s3?.takeIf { live.hasS3Secret() },
        )
        methods.forEach { (method, usable) ->
            MethodOption(
                method.label(),
                method.description(),
                selected = backend.method() == method,
                details = details,
                onSelect = { if (usable == null) onDetails(method) else live.setBackend(usable) },
                onDetails = { onDetails(method) },
            )
        }
    }
}

@Suppress("LongParameterList") // A UI row has one parameter per value and callback.
@Composable
private fun MethodOption(
    label: StringResource,
    description: StringResource,
    selected: Boolean,
    details: SyncDetails?,
    onSelect: () -> Unit,
    onDetails: () -> Unit,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    val option = @Composable {
        ListItem(
            headlineContent = { Text(stringResource(label)) },
            supportingContent = { Text(stringResource(description)) },
            trailingContent = if (selected) {
                { Icon(painterResource(Res.drawable.ic_check), null, tint = MaterialTheme.colorScheme.primary) }
            } else {
                null
            },
            colors = transparent,
            modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        )
    }
    if (!selected) {
        option()
        return
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        option()
        if (details != null) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            ListItem(
                headlineContent = { Text(stringResource(Res.string.sync_details)) },
                supportingContent = {
                    Text(
                        details.text(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (details == SyncDetails.NotConfigured) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), contentDescription = null) },
                colors = transparent,
                modifier = Modifier.clickable(role = Role.Button, onClick = onDetails),
            )
        }
    }
}

@Composable
private fun SyncDetails.text(): String = when (this) {
    SyncDetails.NotConfigured -> stringResource(Res.string.sync_not_configured)
    is SyncDetails.Folder -> path
    is SyncDetails.Relay -> host
    is SyncDetails.S3 -> stringResource(Res.string.sync_details_s3, bucket, host)
}

private fun SyncBackend.method(): SyncMethod? = when (this) {
    SyncBackend.None -> null
    is SyncBackend.Folder -> SyncMethod.Folder
    is SyncBackend.Relay -> SyncMethod.Relay
    is SyncBackend.S3 -> SyncMethod.S3
}

private fun SyncMethod.description() = when (this) {
    SyncMethod.Folder -> Res.string.sync_backend_folder_desc
    SyncMethod.Relay -> Res.string.sync_backend_relay_desc
    SyncMethod.S3 -> Res.string.sync_backend_s3_desc
}

internal fun RelayRefusal.message(): StringResource = when (this) {
    RelayRefusal.Unauthorized -> Res.string.relay_unauthorized
    RelayRefusal.Forbidden -> Res.string.relay_forbidden
    RelayRefusal.NamespaceFull -> Res.string.relay_full
    RelayRefusal.ObjectTooLarge -> Res.string.relay_too_large
}

internal fun S3Refusal.message(): StringResource = when (this) {
    S3Refusal.BadCredentials -> Res.string.s3_bad_credentials
    S3Refusal.Forbidden -> Res.string.s3_forbidden
    S3Refusal.NoSuchBucket -> Res.string.s3_no_bucket
    S3Refusal.WrongRegion -> Res.string.s3_wrong_region
    S3Refusal.ClockSkew -> Res.string.s3_clock_skew
}
