package com.msuite.todo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.msuite.core.crypto.BackendType
import com.msuite.todo.domain.JoinPreview
import com.msuite.todo.domain.JoinResult
import com.msuite.todo.domain.PairingActions
import com.msuite.todo.domain.QrCodes
import com.msuite.todo.domain.QrMatrix
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.cancel
import com.msuite.todo.resources.link_device
import com.msuite.todo.resources.link_device_warning
import com.msuite.todo.resources.link_to_identity
import com.msuite.todo.resources.pair_already
import com.msuite.todo.resources.pair_confirm_body
import com.msuite.todo.resources.pair_confirm_join
import com.msuite.todo.resources.pair_confirm_title
import com.msuite.todo.resources.pair_confirm_title_named
import com.msuite.todo.resources.pair_join_hint
import com.msuite.todo.resources.pair_joined_folder
import com.msuite.todo.resources.pair_joined_no_sync
import com.msuite.todo.resources.pair_joined_relay
import com.msuite.todo.resources.pair_joined_s3
import com.msuite.todo.resources.pair_joined_unknown
import com.msuite.todo.resources.pair_scan
import com.msuite.todo.resources.pair_scan_prompt
import com.msuite.todo.resources.pair_show
import com.msuite.todo.resources.pair_show_hint
import com.msuite.todo.resources.pair_switch_body
import com.msuite.todo.resources.pair_switch_confirm
import com.msuite.todo.resources.pair_switch_s3_body
import com.msuite.todo.resources.pair_switch_s3_confirm
import com.msuite.todo.resources.pair_switch_s3_title
import com.msuite.todo.resources.pair_switch_title
import com.msuite.todo.resources.pair_switched_relay
import com.msuite.todo.resources.pair_switched_s3
import com.msuite.todo.resources.pair_unreadable
import com.msuite.todo.resources.pair_unsupported
import com.msuite.todo.resources.restore_done
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Shows this device's code for another device to scan (decisions 0008, 0072, 0095): a warning
 * first, the code only once asked for, and never stored, since whoever photographs it has the root.
 */
@Composable
fun LinkDeviceScreen(pairing: PairingActions, qr: QrCodes, name: String, onBack: () -> Unit) {
    var code by remember { mutableStateOf<ByteArray?>(null) }
    val scope = rememberCoroutineScope()
    SettingsScaffold(stringResource(Res.string.link_device), onBack) {
        Centered {
            Text(stringResource(Res.string.link_device_warning), style = MaterialTheme.typography.bodyMedium)
            val shown = code
            if (shown == null) {
                Button(onClick = { scope.launch { code = pairing.code() } }, Modifier.padding(top = 16.dp)) {
                    Text(stringResource(Res.string.pair_show))
                }
            } else {
                if (name.isNotEmpty()) {
                    Text(name, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                }
                // White with a wide margin whatever the theme: a scanner needs dark modules on a light quiet zone.
                // Capped so the whole code fits above the fold in portrait; the column centres it.
                Surface(
                    color = Color.White,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.padding(top = 16.dp).widthIn(max = 280.dp),
                ) {
                    QrCode(qr.encode(shown), Modifier.padding(24.dp).fillMaxWidth().aspectRatio(1f))
                }
                Text(
                    stringResource(Res.string.pair_show_hint),
                    Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * Scans another identity's code and links this device to it after the confirm of decision 0033,
 * which names the identity (0095). A link or backend switch that worked ends the screen with
 * [onDone] and its message; a refusal stays here.
 */
@Composable
fun LinkToIdentityScreen(pairing: PairingActions, qr: QrCodes, onBack: () -> Unit, onDone: (StringResource) -> Unit) {
    var scanned by remember { mutableStateOf<Pair<ByteArray, JoinPreview.Ready>?>(null) }
    var switchTo by remember { mutableStateOf<Pair<ByteArray, JoinPreview.SwitchBackend>?>(null) }
    var result by remember { mutableStateOf<JoinResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val finish = { outcome: JoinResult ->
        if (outcome is JoinResult.Joined || outcome is JoinResult.SwitchedBackend) {
            onDone(outcome.label())
        } else {
            result = outcome
        }
    }
    val prompt = stringResource(Res.string.pair_scan_prompt)

    SettingsScaffold(stringResource(Res.string.link_to_identity), onBack) {
        Scan(busy, result) {
            scope.launch {
                busy = true
                result = null
                qr.scan(prompt)?.let { bytes ->
                    when (val preview = pairing.preview(bytes)) {
                        is JoinPreview.Ready -> scanned = bytes to preview
                        is JoinPreview.SwitchBackend -> switchTo = bytes to preview
                        else -> result = preview.message()
                    }
                }
                busy = false
            }
        }
    }

    ConfirmLink(scanned?.second, { scanned = null }) {
        val bytes = scanned?.first ?: return@ConfirmLink
        scanned = null
        scope.launch {
            busy = true
            val linked = pairing.join(bytes)
            busy = false
            finish(linked)
        }
    }

    ConfirmSwitch(switchTo?.second, { switchTo = null }) {
        val bytes = switchTo?.first ?: return@ConfirmSwitch
        switchTo = null
        scope.launch { finish(pairing.switchBackend(bytes)) }
    }
}

/** The camera side, and the outcome of the last attempt. */
@Composable
private fun Scan(busy: Boolean, result: JoinResult?, onScan: () -> Unit) {
    Centered {
        Text(stringResource(Res.string.pair_join_hint), style = MaterialTheme.typography.bodyMedium)
        Button(enabled = !busy, onClick = onScan, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(Res.string.pair_scan))
        }
        result?.let {
            Text(stringResource(it.label()), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

/** Moving a device already linked to that identity to the relay or bucket its code names (0080, 0085). */
@Composable
private fun ConfirmSwitch(switch: JoinPreview.SwitchBackend?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    switch ?: return
    val s3 = switch.backend == BackendType.S3
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (s3) Res.string.pair_switch_s3_title else Res.string.pair_switch_title)) },
        text = {
            Text(stringResource(if (s3) Res.string.pair_switch_s3_body else Res.string.pair_switch_body, switch.target))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(if (s3) Res.string.pair_switch_s3_confirm else Res.string.pair_switch_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

/** The data-shared confirmation of decision 0033, naming the identity when the code does (0095). */
@Composable
private fun ConfirmLink(preview: JoinPreview.Ready?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    preview ?: return
    val title = if (preview.name.isEmpty()) {
        stringResource(Res.string.pair_confirm_title)
    } else {
        stringResource(Res.string.pair_confirm_title_named, preview.name)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(stringResource(Res.string.pair_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.pair_confirm_join))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

/** [matrix] drawn from the top left, one rect per dark module. */
@Composable
private fun QrCode(matrix: QrMatrix, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val module = size.minDimension / matrix.size
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) {
                    drawRect(Color.Black, Offset(x * module, y * module), Size(module, module))
                }
            }
        }
    }
}

/** The same outcome as the matching [JoinResult], so the screens show every message one way. */
internal fun JoinPreview.message(): JoinResult = when (this) {
    is JoinPreview.Ready, is JoinPreview.SwitchBackend -> error("a ready code is confirmed, not reported")
    JoinPreview.AlreadyThisGroup -> JoinResult.AlreadyThisGroup
    JoinPreview.UnsupportedKeyGen -> JoinResult.UnsupportedKeyGen
    JoinPreview.Unreadable -> JoinResult.Unreadable
}

private fun JoinResult.label() = when (this) {
    is JoinResult.Joined -> when (backend) {
        BackendType.Manual -> Res.string.pair_joined_no_sync
        BackendType.Folder -> Res.string.pair_joined_folder
        BackendType.Relay -> Res.string.pair_joined_relay
        BackendType.S3 -> Res.string.pair_joined_s3
        null -> Res.string.pair_joined_unknown
    }

    JoinResult.Restored -> Res.string.restore_done

    is JoinResult.SwitchedBackend ->
        if (backend == BackendType.S3) Res.string.pair_switched_s3 else Res.string.pair_switched_relay

    JoinResult.AlreadyThisGroup -> Res.string.pair_already

    JoinResult.UnsupportedKeyGen -> Res.string.pair_unsupported

    JoinResult.Unreadable -> Res.string.pair_unreadable
}
