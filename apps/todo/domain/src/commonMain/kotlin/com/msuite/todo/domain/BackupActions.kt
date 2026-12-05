package com.msuite.todo.domain

import com.msuite.core.crypto.BackupFile
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.sync.Backup
import com.msuite.core.sync.BackupRead
import com.msuite.core.sync.IngestResult
import com.msuite.core.sync.Replica
import kotlin.time.Clock
import kotlin.time.Instant

/** Why a new backup password can't be used yet (decision 0093). */
enum class PasswordProblem { TooShort, Mismatch }

/** What is wrong with [password] typed once and again as [confirm], or `null` when nothing is. */
fun passwordProblem(password: String, confirm: String): PasswordProblem? = when {
    password.length < BackupFile.MIN_PASSWORD_LENGTH -> PasswordProblem.TooShort
    password != confirm -> PasswordProblem.Mismatch
    else -> null
}

/** What saving a backup did. */
enum class BackupResult { Saved, Cancelled, WriteFailed }

/** What a picked file is: a backup asks for its password next. */
sealed interface BackupPick {
    data object Cancelled : BackupPick

    /** Not a backup, or a file that couldn't be read. */
    data object Unreadable : BackupPick

    class NeedsPassword(internal val bytes: ByteArray) : BackupPick
}

/** What a restore did. */
enum class RestoreResult {
    Restored,

    /** The backup's device clock ran far ahead of this one's (decision 0040): nothing changed. */
    Deferred,
}

/** How a restore treats this device's identity and data (decision 0093). */
enum class RestoreMode {
    /** Keep this device's identity and merge the backup's tasks into it. */
    Merge,

    /** Take the backup's identity; this device's own tasks come along. */
    Switch,

    /** Take the backup's identity and delete this device's own tasks first. */
    SwitchAndDelete,
}

/** What the password opened, checked whole; nothing has changed yet. */
sealed interface BackupCheck {
    data object WrongPassword : BackupCheck

    data object TooNew : BackupCheck

    data object Unreadable : BackupCheck

    /**
     * Ready to restore. [otherIdentity]: the backup belongs to another identity, so the user may
     * switch to it or only copy its tasks. [hasOwnData]: this device has tasks or lists of its own,
     * which a switch keeps or deletes (decision 0093). Without [hasIdentity] (onboarding), there is
     * nothing to copy into: the restore can only switch.
     */
    class Ready(
        internal val opened: BackupRead.Opened,
        val otherIdentity: Boolean,
        val hasOwnData: Boolean,
        val hasIdentity: Boolean,
    ) : BackupCheck
}

/** The Backup row's one line. */
sealed interface BackupSummary {
    data object Never : BackupSummary

    data class Saved(val ago: Elapsed) : BackupSummary
}

fun backupSummary(lastBackup: Instant?, now: Instant): BackupSummary =
    lastBackup?.let { BackupSummary.Saved(elapsedSince(it, now)) } ?: BackupSummary.Never

/**
 * Backup & restore (decision 0093): save the tasks and the identity under a password to a file
 * the user picks, and bring them back. Restoring adopts the backup's identity through
 * [StoredIdentity.adopt], the one place a root is taken (0033); see [RestoreMode] (0093).
 */
class BackupActions(
    private val replica: Replica,
    private val identity: StoredIdentity,
    private val files: SnapshotFiles,
    private val settings: TodoSettings,
    private val clock: Clock = Clock.System,
    iterations: Int = BackupFile.ITERATIONS,
    private val onIdentityChanged: () -> Unit = {},
) {
    private val backup = Backup(replica, identity, iterations = iterations)

    /** Asks where to save, then seals the state under [password]; checked by [passwordProblem] first. */
    suspend fun save(password: String): BackupResult = when (files.export { backup.save(password) }) {
        SnapshotFiles.Outcome.Written -> BackupResult.Saved.also { settings.setLastBackup(clock.now()) }
        SnapshotFiles.Outcome.Cancelled -> BackupResult.Cancelled
        else -> BackupResult.WriteFailed
    }

    /** Asks for a file; a backup needs its password next. */
    suspend fun pick(): BackupPick = when (val outcome = files.import()) {
        SnapshotFiles.Outcome.Cancelled -> BackupPick.Cancelled

        is SnapshotFiles.Outcome.Read ->
            if (BackupFile.isBackup(outcome.bytes)) BackupPick.NeedsPassword(outcome.bytes) else BackupPick.Unreadable

        else -> BackupPick.Unreadable
    }

    /** Opens [picked] with [password] and says what a restore would do; changes nothing. */
    suspend fun check(picked: BackupPick.NeedsPassword, password: String): BackupCheck =
        when (val read = backup.open(picked.bytes, password)) {
            BackupRead.WrongPassword -> BackupCheck.WrongPassword

            BackupRead.TooNew -> BackupCheck.TooNew

            BackupRead.Unreadable -> BackupCheck.Unreadable

            is BackupRead.Opened -> {
                val own = identity.root(KEY_GEN_V1)
                BackupCheck.Ready(
                    read,
                    otherIdentity = !read.root.contentEquals(own),
                    hasOwnData = hasOwnData(),
                    hasIdentity = own != null,
                )
            }
        }

    /**
     * Restores [ready] as [mode] says. A switch needs another identity: within one identity, newer
     * edits win any merge, so a backup can't roll this device back (decision 0093).
     */
    suspend fun restore(ready: BackupCheck.Ready, mode: RestoreMode): RestoreResult {
        require(mode == RestoreMode.Merge || ready.otherIdentity) { "$mode needs another identity" }
        require(mode != RestoreMode.Merge || ready.hasIdentity) { "no identity to merge into" }
        // Checked before adopting: a deferred restore must not switch the identity either.
        if (!backup.accepts(ready.opened)) return RestoreResult.Deferred
        if (mode != RestoreMode.Merge) identity.adopt(ready.opened.root)
        val merged = backup.restore(ready.opened, dropLocal = mode == RestoreMode.SwitchAndDelete)
        if (mode != RestoreMode.Merge) onIdentityChanged()
        return if (merged == IngestResult.Deferred) RestoreResult.Deferred else RestoreResult.Restored
    }

    /** A task, or a list besides "My Tasks", which every device creates (decision 0031). */
    private suspend fun hasOwnData(): Boolean {
        val state = projectTodos(replica.cells())
        return state.lists.size > 1 || state.lists.any { state.tasks(it.id).isNotEmpty() }
    }
}
