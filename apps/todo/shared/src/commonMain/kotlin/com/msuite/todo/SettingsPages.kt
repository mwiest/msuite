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
import com.msuite.todo.domain.SyncMethod
import com.msuite.todo.domain.ThemeMode
import com.msuite.todo.domain.TodoSettings
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.design
import com.msuite.todo.resources.sync
import com.msuite.todo.resources.theme
import com.msuite.todo.resources.wallpaper_colors
import com.msuite.todo.resources.wallpaper_colors_hint
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun SyncScreen(container: TodoContainer, onBack: () -> Unit, onDetails: (SyncMethod) -> Unit) {
    SettingsScaffold(stringResource(Res.string.sync), onBack) {
        SyncBackendSection(container.live, onDetails)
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
