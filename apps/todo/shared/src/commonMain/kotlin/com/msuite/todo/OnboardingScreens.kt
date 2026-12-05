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
import com.msuite.todo.resources.identity_name_placeholder
import com.msuite.todo.resources.onboarding_create
import com.msuite.todo.resources.onboarding_finish
import com.msuite.todo.resources.onboarding_intro
import com.msuite.todo.resources.onboarding_name_text
import com.msuite.todo.resources.onboarding_name_title
import com.msuite.todo.resources.onboarding_welcome
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource

@Serializable
private data object WelcomeRoute

@Serializable
private data object NameRoute

/**
 * The first start without a root (plans/settings.md, slice 6). [onCreate] gets the chosen name; the
 * caller creates the identity in a scope that outlives this flow, which leaves once a root exists.
 */
@Composable
fun OnboardingFlow(onCreate: (String) -> Unit) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = WelcomeRoute) {
        composable<WelcomeRoute> { WelcomeScreen(onCreate = { nav.navigate(NameRoute) }) }
        composable<NameRoute> { NameScreen(onBack = { nav.popBackStack() }, onCreate) }
    }
}

@Composable
private fun WelcomeScreen(onCreate: () -> Unit) {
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
        }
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
