package com.msuite.todo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.msuite.core.design.MsuiteTheme
import com.msuite.todo.domain.StartScreen
import com.msuite.todo.domain.SyncMethod
import com.msuite.todo.domain.ThemeMode
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.my_tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Serializable
private data object TasksRoute

@Serializable
private data object SettingsRoute

@Serializable
private data object IdentityRoute

@Serializable
private data object LinkDeviceRoute

@Serializable
private data object LinkToIdentityRoute

@Serializable
private data object RecoveryRoute

@Serializable
private data object SyncRoute

@Serializable
private data object SyncFolderRoute

@Serializable
private data object SyncRelayRoute

@Serializable
private data object SyncS3Route

@Serializable
private data object BackupRoute

@Serializable
private data object DesignRoute

@Serializable
private data object AboutRoute

/** The screens the settings list and its sub-screens open. */
enum class SettingsDestination { Identity, LinkDevice, LinkToIdentity, Sync, Backup, Recovery, Design, About }

/**
 * The whole ToDo UI over [container]; [version] is shown in About, [shell] is the platform half.
 * Platform shells (apps/todo/android) only host it.
 */
@Composable
fun TodoApp(container: TodoContainer, version: String, shell: ShellServices) {
    val myTasks = stringResource(Res.string.my_tasks)
    LaunchedEffect(container) {
        container.lists.createMyTasksIfMissing(myTasks)
        container.tasks.migrateDone()
    }
    val theme by container.settings.themeMode.collectAsState()
    val dark = when (theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val wallpaper by container.settings.wallpaperColors.collectAsState()
    // Outlives the onboarding, which leaves as soon as the root exists.
    val appScope = rememberCoroutineScope()
    val start by remember(container) { container.identity.start.flowOn(Dispatchers.Default) }.collectAsState(null)

    MsuiteTheme(dark, shell.wallpaperColors?.takeIf { wallpaper }?.invoke(dark)) {
        when (start) {
            null -> Unit
            StartScreen.Onboarding -> OnboardingFlow(container, shell, appScope)
            StartScreen.Tasks -> MainNavigation(container, version, shell)
        }
    }
}

@Composable
private fun MainNavigation(container: TodoContainer, version: String, shell: ShellServices) {
    CompositionLocalProvider(LocalIs24HourTime provides shell.is24HourTime) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        Box(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = TasksRoute) {
                composable<TasksRoute> { TasksScreen(container) { nav.navigate(SettingsRoute) } }
                val open = { destination: SettingsDestination -> nav.navigate(destination.route()) }
                composable<SettingsRoute> {
                    SettingsScreen(container, version, shell.wallpaperColors != null, { nav.popBackStack() }, open)
                }
                composable<SyncRoute> {
                    SyncScreen(container, { nav.popBackStack() }) { method ->
                        nav.navigate(
                            when (method) {
                                SyncMethod.Folder -> SyncFolderRoute
                                SyncMethod.Relay -> SyncRelayRoute
                                SyncMethod.S3 -> SyncS3Route
                            },
                        )
                    }
                }
                val back = { nav.popBackStack() }
                composable<SyncFolderRoute> { SyncFolderScreen(container.live, { back() }) { back() } }
                composable<SyncRelayRoute> { SyncRelayScreen(container.live, { back() }) { back() } }
                composable<SyncS3Route> { SyncS3Screen(container.live, { back() }) { back() } }
                composable<BackupRoute> {
                    BackupScreen(container, { nav.popBackStack() }) { open(SettingsDestination.Recovery) }
                }
                composable<DesignRoute> {
                    DesignScreen(container.settings, shell.wallpaperColors != null) { nav.popBackStack() }
                }
                composable<AboutRoute> { AboutScreen(version) { nav.popBackStack() } }
                composable<IdentityRoute> { IdentityScreen(container, { nav.popBackStack() }, open) }
                composable<LinkDeviceRoute> {
                    val name by container.names.names.collectAsState("")
                    LinkDeviceScreen(container.linking, shell.qr, name) { nav.popBackStack() }
                }
                composable<LinkToIdentityRoute> {
                    LinkToIdentityScreen(container.linking, shell.qr, onBack = { nav.popBackStack() }) { message ->
                        nav.popBackStack()
                        scope.launch { snackbar.showSnackbar(getString(message)) }
                    }
                }
                composable<RecoveryRoute> {
                    RecoveryScreen(container.linking, shell.clipboard, onBack = { nav.popBackStack() })
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
}

private fun SettingsDestination.route(): Any = when (this) {
    SettingsDestination.Identity -> IdentityRoute
    SettingsDestination.LinkDevice -> LinkDeviceRoute
    SettingsDestination.LinkToIdentity -> LinkToIdentityRoute
    SettingsDestination.Sync -> SyncRoute
    SettingsDestination.Backup -> BackupRoute
    SettingsDestination.Recovery -> RecoveryRoute
    SettingsDestination.Design -> DesignRoute
    SettingsDestination.About -> AboutRoute
}
