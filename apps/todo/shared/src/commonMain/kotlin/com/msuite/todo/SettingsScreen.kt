package com.msuite.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.BackupSummary
import com.msuite.todo.domain.Elapsed
import com.msuite.todo.domain.SyncMethod
import com.msuite.todo.domain.SyncState
import com.msuite.todo.domain.SyncSummary
import com.msuite.todo.domain.ThemeMode
import com.msuite.todo.domain.backupSummary
import com.msuite.todo.domain.syncSummary
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.about_app
import com.msuite.todo.resources.about_summary
import com.msuite.todo.resources.back
import com.msuite.todo.resources.backup
import com.msuite.todo.resources.backup_ago_days
import com.msuite.todo.resources.backup_ago_hours
import com.msuite.todo.resources.backup_ago_just_now
import com.msuite.todo.resources.backup_ago_minutes
import com.msuite.todo.resources.backup_summary_never
import com.msuite.todo.resources.design
import com.msuite.todo.resources.design_summary_wallpaper
import com.msuite.todo.resources.ic_arrow_back
import com.msuite.todo.resources.ic_chevron_right
import com.msuite.todo.resources.ic_cloud
import com.msuite.todo.resources.ic_fingerprint
import com.msuite.todo.resources.ic_info
import com.msuite.todo.resources.ic_palette
import com.msuite.todo.resources.ic_shield
import com.msuite.todo.resources.identity
import com.msuite.todo.resources.identity_summary
import com.msuite.todo.resources.identity_summary_named
import com.msuite.todo.resources.settings
import com.msuite.todo.resources.settings_group_app
import com.msuite.todo.resources.settings_group_data
import com.msuite.todo.resources.sync
import com.msuite.todo.resources.sync_ago_days
import com.msuite.todo.resources.sync_ago_hours
import com.msuite.todo.resources.sync_ago_just_now
import com.msuite.todo.resources.sync_ago_minutes
import com.msuite.todo.resources.sync_backend_folder
import com.msuite.todo.resources.sync_backend_relay
import com.msuite.todo.resources.sync_backend_s3
import com.msuite.todo.resources.sync_state_attention
import com.msuite.todo.resources.sync_state_not_yet
import com.msuite.todo.resources.sync_summary
import com.msuite.todo.resources.sync_summary_off
import com.msuite.todo.resources.theme_dark
import com.msuite.todo.resources.theme_light
import com.msuite.todo.resources.theme_system
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** The settings list: one row per screen, each with a one-line summary of its state. */
@Composable
fun SettingsScreen(
    container: TodoContainer,
    version: String,
    wallpaperAvailable: Boolean,
    onBack: () -> Unit,
    onOpen: (SettingsDestination) -> Unit,
) {
    val theme by container.settings.themeMode.collectAsState()
    val wallpaper by container.settings.wallpaperColors.collectAsState()
    val backend by container.live.backend.collectAsState()
    val status by container.live.status.collectAsState()
    val lastBackup by container.settings.lastBackup.collectAsState()
    val name by container.names.names.collectAsState("")
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(30.seconds)
            value = Clock.System.now()
        }
    }

    SettingsScaffold(stringResource(Res.string.settings), onBack) {
        GroupHeader(stringResource(Res.string.settings_group_data))
        SettingsRow(
            Res.drawable.ic_fingerprint,
            stringResource(Res.string.identity),
            if (name.isEmpty()) {
                stringResource(Res.string.identity_summary)
            } else {
                stringResource(Res.string.identity_summary_named, name)
            },
        ) {
            onOpen(SettingsDestination.Identity)
        }
        SettingsRow(Res.drawable.ic_cloud, stringResource(Res.string.sync), syncSummary(backend, status, now).text()) {
            onOpen(SettingsDestination.Sync)
        }
        SettingsRow(
            Res.drawable.ic_shield,
            stringResource(Res.string.backup),
            backupSummary(lastBackup, now).text(),
        ) {
            onOpen(SettingsDestination.Backup)
        }
        GroupHeader(stringResource(Res.string.settings_group_app))
        val themeName = stringResource(theme.label())
        val design = if (wallpaperAvailable && wallpaper) {
            stringResource(Res.string.design_summary_wallpaper, themeName)
        } else {
            themeName
        }
        SettingsRow(Res.drawable.ic_palette, stringResource(Res.string.design), design) {
            onOpen(SettingsDestination.Design)
        }
        SettingsRow(
            Res.drawable.ic_info,
            stringResource(Res.string.about_app),
            stringResource(Res.string.about_summary, version),
        ) {
            onOpen(SettingsDestination.About)
        }
    }
}

/** A settings screen's frame: a title, a back arrow, and a scrolling column. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(Res.drawable.ic_arrow_back), stringResource(Res.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()), content = content)
    }
}

@Composable
fun GroupHeader(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** A row that opens another screen. */
@Composable
fun SettingsRow(icon: DrawableResource?, title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        leadingContent = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), contentDescription = null) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

fun ThemeMode.label() = when (this) {
    ThemeMode.System -> Res.string.theme_system
    ThemeMode.Light -> Res.string.theme_light
    ThemeMode.Dark -> Res.string.theme_dark
}

@Composable
private fun BackupSummary.text(): String = when (this) {
    BackupSummary.Never -> stringResource(Res.string.backup_summary_never)

    is BackupSummary.Saved -> when (val ago = ago) {
        Elapsed.JustNow -> stringResource(Res.string.backup_ago_just_now)
        is Elapsed.Minutes -> stringResource(Res.string.backup_ago_minutes, ago.count)
        is Elapsed.Hours -> stringResource(Res.string.backup_ago_hours, ago.count)
        is Elapsed.Days -> pluralStringResource(Res.plurals.backup_ago_days, ago.count, ago.count)
    }
}

@Composable
private fun SyncSummary.text(): String = when (this) {
    SyncSummary.Off -> stringResource(Res.string.sync_summary_off)
    is SyncSummary.On -> stringResource(Res.string.sync_summary, stringResource(method.label()), state.text())
}

private fun SyncMethod.label() = when (this) {
    SyncMethod.Folder -> Res.string.sync_backend_folder
    SyncMethod.Relay -> Res.string.sync_backend_relay
    SyncMethod.S3 -> Res.string.sync_backend_s3
}

@Composable
private fun SyncState.text(): String = when (this) {
    SyncState.NeedsAttention -> stringResource(Res.string.sync_state_attention)

    SyncState.NotYet -> stringResource(Res.string.sync_state_not_yet)

    is SyncState.Synced -> when (val ago = ago) {
        Elapsed.JustNow -> stringResource(Res.string.sync_ago_just_now)
        is Elapsed.Minutes -> stringResource(Res.string.sync_ago_minutes, ago.count)
        is Elapsed.Hours -> stringResource(Res.string.sync_ago_hours, ago.count)
        is Elapsed.Days -> pluralStringResource(Res.plurals.sync_ago_days, ago.count, ago.count)
    }
}
