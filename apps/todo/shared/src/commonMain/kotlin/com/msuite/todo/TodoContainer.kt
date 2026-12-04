package com.msuite.todo

import com.msuite.core.sync.FileStore
import com.msuite.core.sync.Replica
import com.msuite.todo.domain.BackupActions
import com.msuite.todo.domain.IdentityNames
import com.msuite.todo.domain.ListCommands
import com.msuite.todo.domain.LiveSyncActions
import com.msuite.todo.domain.PairingActions
import com.msuite.todo.domain.SnapshotFiles
import com.msuite.todo.domain.StoredIdentity
import com.msuite.todo.domain.TaskCommands
import com.msuite.todo.domain.TodoSettings
import com.msuite.todo.domain.TodoState
import com.msuite.todo.domain.todoStates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/** What the screens need, built once from the shell's [Replica] and [settings] (decision 0019). */
class TodoContainer(
    replica: Replica,
    val settings: TodoSettings,
    files: SnapshotFiles,
    identity: StoredIdentity,
    liveSync: LiveSyncActions,
) {
    val lists = ListCommands(replica)
    val tasks = TaskCommands(replica)
    val states: Flow<TodoState> = replica.todoStates()
    val names = IdentityNames(replica, identity)
    val backup = BackupActions(replica, identity, files, settings, onIdentityChanged = liveSync::identityChanged)
    val pairing = PairingActions(
        identity = identity,
        backend = liveSync::pairingBackend,
        onJoined = liveSync::applyJoinedBackend,
        onSwitch = liveSync::applySwitchedBackend,
        onIdentityChanged = liveSync::identityChanged,
        name = names::current,
        onNamed = { names.nameIfUnnamed(it) },
    )
    val live = liveSync
}
