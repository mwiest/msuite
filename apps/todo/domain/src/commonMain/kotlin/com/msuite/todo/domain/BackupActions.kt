package com.msuite.todo.domain

import com.msuite.core.crypto.BackupFile
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.model.MalformedBatch
import com.msuite.core.sync.Backup
import com.msuite.core.sync.BackupRead
import com.msuite.core.sync.IngestResult
import com.msuite.core.sync.ManualSync
import com.msuite.core.sync.Replica
import kotlin.time.Clock
import kotlin.time.Instant

/** Why a new backup password can't be used yet (decision 0092). */
enum class PasswordProblem { TooShort, Mismatch }

/** What is wrong with [password] typed once and again as [confirm], or `null` when nothing is. */
fun passwordProblem(password: String, confirm: String): PasswordProblem? = when {
    password.length < BackupFile.MIN_PASSWORD_LENGTH -> PasswordProblem.TooShort
    password != confirm -> PasswordProblem.Mismatch
    else -> null
}

/** What saving a backup did. */
enum class BackupResult { Saved, Cancelled, WriteFailed }

/** What a picked file is: a backup asks for its password next, an old export is merged at once. */
sealed interface BackupPick {
    data object Cancelled : BackupPick

    /** Not a backup, or an old export of another identity, or a file that couldn't be read. */
    data object Unreadable : BackupPick

    class NeedsPassword(internal val bytes: ByteArray) : BackupPick

    /** An old export (decision 0066), merged without a password. */
    data object Imported : BackupPick

    /** An old export too far in the future to merge now (decision 0067's skew guard). */
    data object Deferred : BackupPick

    /** Written by a newer build. */
    data object TooNew : BackupPick
}

/** What the password opened, checked whole; nothing has changed yet. */
sealed interface BackupCheck {
    data object WrongPassword : BackupCheck

    data object TooNew : BackupCheck

    data object Unreadable : BackupCheck

    /**
     * Ready to restore. [otherIdentity]: this device switches to the backup's. [askDrop]: it also
     * has data of its own, so the user picks merge or drop (decision 0092).
     */
    class Ready(internal val opened: BackupRead.Opened, val otherIdentity: Boolean, val askDrop: Boolean) : BackupCheck
}

/** The Backup row's one line. */
sealed interface BackupSummary {
    data object Never : BackupSummary

    data class Saved(val ago: Elapsed) : BackupSummary
}

fun backupSummary(lastBackup: Instant?, now: Instant): BackupSummary =
    lastBackup?.let { BackupSummary.Saved(elapsedSince(it, now)) } ?: BackupSummary.Never

/**
 * Backup & restore (decision 0092): save the tasks and the identity under a password to a file
 * the user picks, and bring them back. Restoring adopts the backup's identity through
 * [StoredIdentity.adopt], the one place a root is taken (0033). Old exports still import.
 */
class BackupActions(
    private val replica: Replica,
    private val identity: StoredIdentity,
    private val files: SnapshotFiles,
    private val settings: TodoSettings,
    private val clock: Clock = Clock.System,
    iterations: Int = BackupFile.ITERATIONS,
) {
    private val backup = Backup(replica, identity, iterations = iterations)
    private val manual = ManualSync(replica, identity)

    /** Asks where to save, then seals the state under [password]; checked by [passwordProblem] first. */
    suspend fun save(password: String): BackupResult = when (files.export { backup.save(password) }) {
        SnapshotFiles.Outcome.Written -> BackupResult.Saved.also { settings.setLastBackup(clock.now()) }
        SnapshotFiles.Outcome.Cancelled -> BackupResult.Cancelled
        else -> BackupResult.WriteFailed
    }

    /** Asks for a file: a backup needs its password next, an old export merges now. */
    suspend fun pick(): BackupPick = when (val outcome = files.import()) {
        SnapshotFiles.Outcome.Cancelled -> BackupPick.Cancelled

        is SnapshotFiles.Outcome.Read -> if (BackupFile.isBackup(outcome.bytes)) {
            BackupPick.NeedsPassword(outcome.bytes)
        } else {
            importExport(outcome.bytes)
        }

        else -> BackupPick.Unreadable
    }

    /** Opens [picked] with [password] and says what a restore would do; changes nothing. */
    suspend fun check(picked: BackupPick.NeedsPassword, password: String): BackupCheck =
        when (val read = backup.open(picked.bytes, password)) {
            BackupRead.WrongPassword -> BackupCheck.WrongPassword

            BackupRead.TooNew -> BackupCheck.TooNew

            BackupRead.Unreadable -> BackupCheck.Unreadable

            is BackupRead.Opened -> {
                val other = !read.root.contentEquals(identity.root(KEY_GEN_V1))
                BackupCheck.Ready(read, otherIdentity = other, askDrop = other && hasOwnData())
            }
        }

    /** Adopts the backup's identity if it is another, then merges its tasks, or with [drop] replaces this device's. */
    suspend fun restore(ready: BackupCheck.Ready, drop: Boolean) {
        if (ready.otherIdentity) identity.adopt(ready.opened.root)
        backup.restore(ready.opened, dropLocal = drop && ready.askDrop)
    }

    /** A task, or a list besides "My Tasks", which every device creates (decision 0031). */
    private suspend fun hasOwnData(): Boolean {
        val state = projectTodos(replica.cells())
        return state.lists.size > 1 || state.lists.any { state.tasks(it.id).isNotEmpty() }
    }

    private suspend fun importExport(bytes: ByteArray): BackupPick = try {
        when (manual.import(bytes)) {
            IngestResult.Deferred -> BackupPick.Deferred
            IngestResult.TooNew, IngestResult.UnknownKey -> BackupPick.TooNew
            is IngestResult.Merged -> BackupPick.Imported
        }
    } catch (ignored: MalformedBatch) {
        BackupPick.Unreadable
    }
}
