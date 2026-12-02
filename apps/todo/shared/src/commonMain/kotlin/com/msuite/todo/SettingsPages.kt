package com.msuite.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.SyncActions
import com.msuite.todo.domain.SyncResult
import com.msuite.todo.domain.ThemeMode
import com.msuite.todo.domain.TodoSettings
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.backup
import com.msuite.todo.resources.design
import com.msuite.todo.resources.export
import com.msuite.todo.resources.import_file
import com.msuite.todo.resources.recovery
import com.msuite.todo.resources.recovery_manage
import com.msuite.todo.resources.sync
import com.msuite.todo.resources.sync_cancelled
import com.msuite.todo.resources.sync_deferred
import com.msuite.todo.resources.sync_exported
import com.msuite.todo.resources.sync_failed
import com.msuite.todo.resources.sync_imported
import com.msuite.todo.resources.sync_manual_hint
import com.msuite.todo.resources.sync_too_new
import com.msuite.todo.resources.sync_unknown_key
import com.msuite.todo.resources.sync_write_failed
import com.msuite.todo.resources.theme
import com.msuite.todo.resources.wallpaper_colors
import com.msuite.todo.resources.wallpaper_colors_hint
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun SyncScreen(container: TodoContainer, onBack: () -> Unit) {
    SettingsScaffold(stringResource(Res.string.sync), onBack) {
        SyncBackendSection(container.live)
    }
}

/** The snapshot file (decision 0066) and, below, the recovery words on their own screen. */
@Composable
fun BackupScreen(sync: SyncActions, onBack: () -> Unit, onRecovery: () -> Unit) {
    SettingsScaffold(stringResource(Res.string.backup), onBack) {
        ExportSection(sync)
        HorizontalDivider(Modifier.padding(top = 16.dp))
        SettingsRow(null, stringResource(Res.string.recovery), stringResource(Res.string.recovery_manage), onRecovery)
    }
}

/** The theme and, where the platform has them ([wallpaperAvailable]), the wallpaper's colors. */
@Composable
fun DesignScreen(settings: TodoSettings, wallpaperAvailable: Boolean, onBack: () -> Unit) {
    val theme by settings.themeMode.collectAsState()
    val wallpaper by settings.wallpaperColors.collectAsState()
    SettingsScaffold(stringResource(Res.string.design), onBack) {
        Text(
            stringResource(Res.string.theme),
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        ThemePicker(theme, settings::setThemeMode)
        if (wallpaperAvailable) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(Res.string.wallpaper_colors)) },
                supportingContent = { Text(stringResource(Res.string.wallpaper_colors_hint)) },
                trailingContent = { Switch(checked = wallpaper, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    wallpaper,
                    role = Role.Switch,
                    onValueChange = settings::setWallpaperColors,
                ),
            )
        }
    }
}

@Composable
private fun ExportSection(sync: SyncActions) {
    var result by remember { mutableStateOf<SyncResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // One operation at a time: a second launch would replace the pending picker request, and the
    // call waiting on it would never come back.
    fun run(action: suspend () -> SyncResult) {
        scope.launch {
            busy = true
            result = action()
            busy = false
        }
    }
    Column(Modifier.padding(16.dp)) {
        Text(
            stringResource(Res.string.sync_manual_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = { run(sync::export) }) {
                Text(stringResource(Res.string.export))
            }
            Button(enabled = !busy, onClick = { run(sync::import) }) {
                Text(stringResource(Res.string.import_file))
            }
        }
        result?.let {
            Text(
                stringResource(it.label()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun ThemePicker(theme: ThemeMode, onPick: (ThemeMode) -> Unit) {
    Column(Modifier.selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = mode == theme, role = Role.RadioButton) { onPick(mode) }
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mode == theme, onClick = null)
                Text(stringResource(mode.label()), Modifier.padding(start = 16.dp))
            }
        }
    }
}

private fun SyncResult.label() = when (this) {
    SyncResult.Exported -> Res.string.sync_exported
    SyncResult.Imported -> Res.string.sync_imported
    SyncResult.Cancelled -> Res.string.sync_cancelled
    SyncResult.Deferred -> Res.string.sync_deferred
    SyncResult.TooNew -> Res.string.sync_too_new
    SyncResult.UnknownKey -> Res.string.sync_unknown_key
    SyncResult.WriteFailed -> Res.string.sync_write_failed
    SyncResult.Failed -> Res.string.sync_failed
}
