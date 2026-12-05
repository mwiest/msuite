package com.msuite.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.msuite.todo.domain.MAX_IDENTITY_NAME_LENGTH
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.backup_restore
import com.msuite.todo.resources.ic_mobile_camera
import com.msuite.todo.resources.ic_shield
import com.msuite.todo.resources.identity_name_placeholder
import com.msuite.todo.resources.onboarding_create
import com.msuite.todo.resources.onboarding_finish
import com.msuite.todo.resources.onboarding_have
import com.msuite.todo.resources.onboarding_have_text
import com.msuite.todo.resources.onboarding_intro
import com.msuite.todo.resources.onboarding_name_text
import com.msuite.todo.resources.onboarding_name_title
import com.msuite.todo.resources.onboarding_restore_summary
import com.msuite.todo.resources.onboarding_scan
import com.msuite.todo.resources.onboarding_scan_summary
import com.msuite.todo.resources.onboarding_welcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@Serializable
private data object WelcomeRoute

@Serializable
private data object NameRoute

@Serializable
private data object HaveIdentityRoute

@Serializable
private data object ScanRoute

@Serializable
private data object RestoreRoute

@Serializable
private data object WordsRoute

/**
 * The first start without a root (plans/settings.md, slice 6): create an identity, or take one by
 * linking or restoring. This flow leaves as soon as a root exists, so everything that creates or
 * adopts one runs in [scope], which outlives it.
 */
@Composable
fun OnboardingFlow(container: TodoContainer, shell: ShellServices, scope: CoroutineScope) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = WelcomeRoute) {
        composable<WelcomeRoute> {
            WelcomeScreen(onCreate = { nav.navigate(NameRoute) }, onHave = { nav.navigate(HaveIdentityRoute) })
        }
        composable<NameRoute> {
            NameScreen(back) { name -> scope.launch { container.names.createIdentity(name) } }
        }
        composable<HaveIdentityRoute> {
            HaveIdentityScreen(back, onScan = { nav.navigate(ScanRoute) }, onRestore = { nav.navigate(RestoreRoute) })
        }
        composable<ScanRoute> { LinkToIdentityScreen(container.linking, shell.qr, back, scope) { } }
        composable<RestoreRoute> {
            RestoreBackupScreen(container.backup, scope, back) { nav.navigate(WordsRoute) }
        }
        composable<WordsRoute> { RecoveryScreen(container.linking, shell.clipboard, back, showOwn = false, scope) }
    }
}

@Composable
private fun WelcomeScreen(onCreate: () -> Unit, onHave: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(Res.string.onboarding_welcome), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(Res.string.onboarding_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.onboarding_create))
            }
            OutlinedButton(onClick = onHave, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(Res.string.onboarding_have))
            }
        }
    }
}

@Composable
private fun HaveIdentityScreen(onBack: () -> Unit, onScan: () -> Unit, onRestore: () -> Unit) {
    SettingsScaffold(stringResource(Res.string.onboarding_have), onBack) {
        Text(
            stringResource(Res.string.onboarding_have_text),
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        SettingsRow(
            Res.drawable.ic_mobile_camera,
            stringResource(Res.string.onboarding_scan),
            stringResource(Res.string.onboarding_scan_summary),
            onScan,
        )
        SettingsRow(
            Res.drawable.ic_shield,
            stringResource(Res.string.backup_restore),
            stringResource(Res.string.onboarding_restore_summary),
            onRestore,
        )
    }
}

@Composable
private fun NameScreen(onBack: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val canCreate = name.isNotBlank() && !creating
    val create = {
        if (canCreate) {
            creating = true
            onCreate(name)
        }
    }
    SettingsScaffold(stringResource(Res.string.onboarding_name_title), onBack) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.onboarding_name_text), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_IDENTITY_NAME_LENGTH) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).focusRequester(focus),
                placeholder = { Text(stringResource(Res.string.identity_name_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
            )
            Button(onClick = create, enabled = canCreate, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(stringResource(Res.string.onboarding_finish))
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
