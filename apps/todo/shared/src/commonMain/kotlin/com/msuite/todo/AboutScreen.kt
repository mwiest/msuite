package com.msuite.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.about_app
import com.msuite.todo.resources.about_summary
import com.msuite.todo.resources.app_name
import com.msuite.todo.resources.author
import com.msuite.todo.resources.license
import com.msuite.todo.resources.license_name
import com.msuite.todo.resources.source_code
import com.msuite.todo.resources.third_party
import com.msuite.todo.resources.third_party_licenses
import org.jetbrains.compose.resources.stringResource

private const val AUTHOR = "Marc Wiest"
private const val SOURCE_URL = "https://github.com/mwiest/msuite"
private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"

@Composable
fun AboutScreen(version: String, onBack: () -> Unit) {
    val uris = LocalUriHandler.current
    SettingsScaffold(stringResource(Res.string.about_app), onBack) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(Res.string.about_summary, version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            AboutRow(stringResource(Res.string.author), AUTHOR)
            AboutRow(stringResource(Res.string.license), stringResource(Res.string.license_name)) {
                uris.openUri(LICENSE_URL)
            }
            AboutRow(stringResource(Res.string.source_code), SOURCE_URL.removePrefix("https://")) {
                uris.openUri(SOURCE_URL)
            }
            AboutRow(stringResource(Res.string.third_party), stringResource(Res.string.third_party_licenses))
        }
    }
}

/** A label above its value; with [onClick], the value is a link. */
@Composable
private fun AboutRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else Color.Unspecified,
        )
    }
}
