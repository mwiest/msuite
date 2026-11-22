package com.msuite.todo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.add_date
import com.msuite.todo.resources.ic_event
import com.msuite.todo.resources.ic_notes
import com.msuite.todo.resources.new_task
import com.msuite.todo.resources.notes
import com.msuite.todo.resources.save
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** A borderless title, then detail icons (notes, due date, star) with Save at the end; saves only a non-blank title. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTaskSheet(
    initiallyStarred: Boolean,
    onSave: (title: String, notes: String, due: LocalDate?, starred: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var showNotes by rememberSaveable { mutableStateOf(false) }
    var dueIso by rememberSaveable { mutableStateOf<String?>(null) }
    var starred by rememberSaveable { mutableStateOf(initiallyStarred) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val due = dueIso?.let(LocalDate::parse)
    val titleFocus = remember { FocusRequester() }
    val notesFocus = remember { FocusRequester() }

    fun save() {
        if (title.isNotBlank()) onSave(title.trim(), notes.trim(), due, starred)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, dragHandle = null) {
        Column(Modifier.fillMaxWidth().padding(8.dp).imePadding()) {
            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                placeholder = { Text(stringResource(Res.string.new_task)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                colors = transparentFieldColors(),
            )
            if (showNotes) {
                TextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(notesFocus),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = { Text(stringResource(Res.string.notes)) },
                    colors = transparentFieldColors(),
                )
                LaunchedEffect(Unit) { notesFocus.requestFocus() }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DetailIcons(
                    showNotesIcon = !showNotes,
                    due = due,
                    starred = starred,
                    onNotes = { showNotes = true },
                    onPickDate = { picking = true },
                    onClearDate = { dueIso = null },
                    onStar = { starred = it },
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = ::save, enabled = title.isNotBlank()) { Text(stringResource(Res.string.save)) }
            }
        }
    }
    LaunchedEffect(Unit) { titleFocus.requestFocus() }

    if (picking) {
        DueDatePicker(due, onDismiss = { picking = false }) { date ->
            picking = false
            dueIso = date.toString()
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun DetailIcons(
    showNotesIcon: Boolean,
    due: LocalDate?,
    starred: Boolean,
    onNotes: () -> Unit,
    onPickDate: () -> Unit,
    onClearDate: () -> Unit,
    onStar: (Boolean) -> Unit,
) {
    if (showNotesIcon) {
        IconButton(onClick = onNotes) {
            Icon(painterResource(Res.drawable.ic_notes), stringResource(Res.string.notes))
        }
    }
    if (due == null) {
        IconButton(onClick = onPickDate) {
            Icon(painterResource(Res.drawable.ic_event), stringResource(Res.string.add_date))
        }
    } else {
        DueDateChip(due, onPick = onPickDate, onClear = onClearDate)
    }
    StarButton(starred, onStar = onStar)
}
