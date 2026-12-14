package com.msuite.todo

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.LiveSyncActions
import com.msuite.todo.domain.SyncBackend
import com.msuite.todo.domain.Task
import com.msuite.todo.domain.TodoIds
import com.msuite.todo.domain.TodoList
import com.msuite.todo.domain.TodoSettings
import com.msuite.todo.domain.TodoState
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.app_title
import com.msuite.todo.resources.done_header
import com.msuite.todo.resources.hide_done
import com.msuite.todo.resources.ic_add
import com.msuite.todo.resources.ic_expand_less
import com.msuite.todo.resources.ic_expand_more
import com.msuite.todo.resources.ic_settings
import com.msuite.todo.resources.ic_star
import com.msuite.todo.resources.new_list
import com.msuite.todo.resources.new_task
import com.msuite.todo.resources.no_lists
import com.msuite.todo.resources.no_starred
import com.msuite.todo.resources.no_tasks
import com.msuite.todo.resources.save
import com.msuite.todo.resources.settings
import com.msuite.todo.resources.show_done
import com.msuite.todo.resources.starred_view
import com.msuite.todo.resources.task_title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

/** The lists as tabs (decision 0061), after the starred view (decision 0091), and the selected one's tasks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(app: TodoContainer, onSettings: () -> Unit) {
    val state = remember(app) { app.states }.collectAsState(initial = null).value ?: return
    val scope = rememberCoroutineScope()
    val lastList by app.settings.lastList.collectAsState()
    val starredView = lastList == TodoIds.STARRED_VIEW
    val selected = if (starredView) null else state.selected(lastList)
    // The starred view adds starred tasks to My Tasks, or the first list if it's gone.
    val addTo = if (starredView) state.selected(TodoIds.MY_TASKS) else selected
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var listDialog by rememberSaveable { mutableStateOf<ListDialog?>(null) }
    val reveal = remember { mutableStateOf<Uuid?>(null) }

    Scaffold(
        topBar = {
            TasksTopBar(selected, state.lists, onSettings, onDialog = { listDialog = it }) { to ->
                scope.launch { app.lists.move(id, to) }
            }
        },
        floatingActionButton = {
            if (addTo != null) {
                FloatingActionButton(onClick = { adding = true }) {
                    Icon(painterResource(Res.drawable.ic_add), stringResource(Res.string.new_task))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ListTabs(state.lists, selected, starredView, onSelect = { app.settings.setLastList(it) }) {
                listDialog = ListDialog.Create
            }
            val shown = shownTasks(state, starredView, selected)
            if (shown == null) {
                Centered(stringResource(Res.string.no_lists))
            } else {
                Tasks(shown, app, reveal) { editingId = it.toString() }
            }
        }
    }

    if (adding && addTo != null) {
        NewTaskSheet(
            initiallyStarred = starredView,
            onSave = { title, notes, due, starred ->
                adding = false
                scope.launch { reveal.value = app.tasks.create(addTo.id, title, notes, due, starred) }
            },
            onDismiss = { adding = false },
        )
    }

    // Gone when deleted, also elsewhere; the sheet closes with it.
    val editing = state.lists.flatMap { state.tasks(it.id) }.firstOrNull { it.id.toString() == editingId }
    if (editing != null) TaskEditorSheet(editing, app, scope) { editingId = null }

    listDialog?.let { ListDialogs(it, app, state, selected, scope) { listDialog = null } }
}

/**
 * The create, rename or delete [dialog]. Its commands run in [scope], the screen's: closing the dialog
 * disposes this composable, and a scope created here would be cancelled with it, dropping the write.
 */
@Suppress("LongParameterList") // The screen's own state; splitting it up would only move the parameters.
@Composable
private fun ListDialogs(
    dialog: ListDialog,
    app: TodoContainer,
    state: TodoState,
    selected: TodoList?,
    scope: CoroutineScope,
    onClose: () -> Unit,
) {
    when (dialog) {
        ListDialog.Create -> ListNameDialog("", onDismiss = onClose, onSave = { name ->
            scope.launch { app.settings.setLastList(app.lists.create(name)) }
            onClose()
        })

        else -> ListDialogHost(dialog, selected, selected?.let { state.tasks(it.id).size } ?: 0, run = { command ->
            scope.launch { app.lists.command() }
        }, onClose = onClose)
    }
}

/** The tasks a tab shows; only a real list's can be reordered. */
private class ShownTasks(val tasks: List<Task>, val empty: StringResource, val reorderable: Boolean)

/** `null` when there is no list at all. */
private fun shownTasks(state: TodoState, starredView: Boolean, selected: TodoList?): ShownTasks? = when {
    starredView -> ShownTasks(state.starred(), Res.string.no_starred, reorderable = false)
    selected == null -> null
    else -> ShownTasks(state.tasks(selected.id), Res.string.no_tasks, reorderable = true)
}

@Composable
private fun Tasks(shown: ShownTasks, app: TodoContainer, reveal: MutableState<Uuid?>, onOpen: (Uuid) -> Unit) {
    val scope = rememberCoroutineScope()
    if (shown.tasks.isEmpty()) {
        SyncOnPull(app.live) { Centered(stringResource(shown.empty)) }
        return
    }
    val move: (Uuid, Int) -> Unit = { id, to -> scope.launch { app.tasks.move(id, to) } }
    SyncOnPull(app.live) {
        TaskList(shown.tasks, reveal, app.settings, move.takeIf { shown.reorderable }) { task, handle ->
            TaskRow(
                task,
                handle,
                onOpen = { onOpen(task.id) },
                onDone = { done ->
                    scope.launch {
                        // The row plays its completion first; here, so leaving the screen doesn't drop the write.
                        if (done) delay(COMPLETE_MILLIS.toLong())
                        app.tasks.setDone(task.id, done)
                    }
                },
                onStar = { scope.launch { app.tasks.setStarred(task.id, it) } },
            )
        }
    }
}

/**
 * Open tasks, then done ones (decisions 0065, 0088). With [onMove], a long-press drag reorders the open ones,
 * written once when the drag ends (decision 0063); done tasks don't move and collapse under their header.
 * Scrolls to [reveal] once it shows, then clears it.
 */
@Composable
private fun TaskList(
    tasks: List<Task>,
    reveal: MutableState<Uuid?>,
    settings: TodoSettings,
    onMove: ((Uuid, Int) -> Unit)?,
    row: @Composable (Task, Modifier) -> Unit,
) {
    val (open, done) = tasks.partition { !it.done }
    var order by remember(open) { mutableStateOf(open) }
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        order = order.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    val collapsed by settings.doneCollapsed.collectAsState()
    LaunchedEffect(reveal.value, order) {
        val index = order.indexOfFirst { it.id == reveal.value }
        if (index >= 0) {
            listState.animateScrollToItem(index)
            reveal.value = null
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 8.dp)) {
        items(order, key = { it.id.toString() }) { task ->
            if (onMove == null) {
                row(task, Modifier.animateItem())
                return@items
            }
            ReorderableItem(reorder, key = task.id.toString()) { dragging ->
                val elevation by animateDpAsState(if (dragging) 4.dp else 0.dp)
                Surface(shadowElevation = elevation) {
                    row(
                        task,
                        Modifier.longPressDraggableHandle(onDragStopped = {
                            val to = order.indexOf(task)
                            if (to != open.indexOf(task)) onMove(task.id, to)
                        }),
                    )
                }
            }
        }
        if (done.isNotEmpty()) {
            item(key = DONE_HEADER) {
                DoneHeader(done.size, collapsed, Modifier.animateItem()) { settings.setDoneCollapsed(!collapsed) }
            }
        }
        if (!collapsed) items(done, key = { it.id.toString() }) { task -> row(task, Modifier.animateItem()) }
    }
}

@Composable
private fun DoneHeader(count: Int, collapsed: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(
            role = Role.Button,
            onClick = onToggle,
        ).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.done_header, count),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            painterResource(if (collapsed) Res.drawable.ic_expand_more else Res.drawable.ic_expand_less),
            stringResource(if (collapsed) Res.string.show_done else Res.string.hide_done),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ListTabs(
    lists: List<TodoList>,
    selected: TodoList?,
    starredView: Boolean,
    onSelect: (Uuid) -> Unit,
    onNew: () -> Unit,
) {
    val index = if (starredView) 0 else lists.indexOf(selected) + 1
    // The star tab is a square at the row's start; the others keep the default minimum width.
    val wide = Modifier.widthIn(min = TabRowDefaults.ScrollableTabRowMinTabWidth)
    PrimaryScrollableTabRow(selectedTabIndex = index.coerceAtLeast(0), edgePadding = 8.dp, minTabWidth = 0.dp) {
        Tab(
            selected = starredView,
            onClick = { onSelect(TodoIds.STARRED_VIEW) },
            modifier = Modifier.width(STAR_TAB_SIZE),
            icon = { Icon(painterResource(Res.drawable.ic_star), stringResource(Res.string.starred_view)) },
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        lists.forEach { list ->
            Tab(
                selected = list == selected,
                onClick = { onSelect(list.id) },
                modifier = wide,
                text = { Text(list.title) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Tab(
            selected = false,
            onClick = onNew,
            modifier = wide,
            icon = { Icon(painterResource(Res.drawable.ic_add), stringResource(Res.string.new_list)) },
        )
    }
}

private const val DONE_HEADER = "done-header"
private val STAR_TAB_SIZE = 48.dp

/** Pulling down syncs now, while a sync method is chosen; otherwise [content] alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SyncOnPull(live: LiveSyncActions, content: @Composable () -> Unit) {
    val backend by live.backend.collectAsState()
    if (backend == SyncBackend.None) {
        content()
        return
    }
    var syncing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = syncing,
        onRefresh = {
            scope.launch {
                syncing = true
                try {
                    live.syncNow()
                } finally {
                    syncing = false
                }
            }
        },
    ) { content() }
}

/** [text] centred, in a scrollable list so that a pull down still reaches [SyncOnPull]. */
@Composable
private fun Centered(text: String) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TasksTopBar(
    selected: TodoList?,
    lists: List<TodoList>,
    onSettings: () -> Unit,
    onDialog: (ListDialog) -> Unit,
    onMove: TodoList.(Int) -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(Res.string.app_title)) },
        actions = {
            IconButton(onClick = onSettings) {
                Icon(painterResource(Res.drawable.ic_settings), stringResource(Res.string.settings))
            }
            if (selected != null) {
                ListMenu(selected, lists.indexOf(selected), lists.size, onDialog) { selected.onMove(it) }
            }
        },
    )
}
