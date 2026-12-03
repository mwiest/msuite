package com.msuite.core.sync

import com.msuite.core.crypto.BackupFile
import com.msuite.core.crypto.BackupOpen
import com.msuite.core.crypto.BatchEnvelope
import com.msuite.core.crypto.EnvelopeResult
import com.msuite.core.crypto.IdentityProvider
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.model.Batch
import com.msuite.core.model.BatchEncoder
import com.msuite.core.model.MalformedBatch
import com.msuite.core.model.Model
import com.msuite.core.model.ProtoBatchEncoder

/**
 * The AAD context of the snapshot inside a backup, which has no object key (decisions 0071, 0093).
 * The value predates the name: changing it would make every backup unreadable.
 */
const val SNAPSHOT_AAD_CONTEXT = "msuite-manual-v1"

/** What a backup file held, read and checked whole before anything changes (decision 0093). */
sealed interface BackupRead {
    /** The identity's [root] and its tasks, ready for [Backup.restore]. */
    class Opened(val root: ByteArray, internal val batch: Batch) : BackupRead

    /** The password is wrong, or the file was changed. */
    data object WrongPassword : BackupRead

    /** Written by a newer build: a newer file format, data model or root generation. */
    data object TooNew : BackupRead

    /** Not a backup, or one whose contents won't decode. */
    data object Unreadable : BackupRead
}

/**
 * The password-protected backup (decision 0093): a snapshot of every cell and the root, sealed
 * under a password. Adopting the root is the app's: `core` only reads it (0039).
 */
class Backup(
    private val replica: Replica,
    private val identity: IdentityProvider,
    private val encoder: BatchEncoder = ProtoBatchEncoder,
    private val iterations: Int = BackupFile.ITERATIONS,
) {
    /** The whole local state and the root, sealed under [password]. */
    suspend fun save(password: String): ByteArray {
        val root = requireNotNull(identity.root(KEY_GEN_V1)) { "no root to back up" }
        val envelope = BatchEnvelope(encoder, identity::root, KEY_GEN_V1)
        val snapshot = envelope.seal(Batch(Model.DATA_MODEL_VERSION, replica.cells()), SNAPSHOT_AAD_CONTEXT)
        return BackupFile.seal(KEY_GEN_V1, root, password, snapshot, iterations)
    }

    /** Opens [bytes] with [password] and decodes the snapshot; changes nothing. */
    suspend fun open(bytes: ByteArray, password: String): BackupRead =
        when (val file = BackupFile.open(bytes, password)) {
            BackupOpen.WrongPassword -> BackupRead.WrongPassword
            BackupOpen.TooNew -> BackupRead.TooNew
            BackupOpen.Unreadable -> BackupRead.Unreadable
            is BackupOpen.Opened -> snapshot(file)
        }

    private suspend fun snapshot(file: BackupOpen.Opened): BackupRead {
        val envelope = BatchEnvelope(encoder, { if (it == file.keyGen) file.root else null }, file.keyGen)
        return try {
            when (val result = envelope.open(file.snapshot, SNAPSHOT_AAD_CONTEXT)) {
                is EnvelopeResult.Opened -> BackupRead.Opened(file.root, result.batch)
                EnvelopeResult.TooNew, EnvelopeResult.UnknownKeyGen -> BackupRead.TooNew
            }
        } catch (ignored: MalformedBatch) {
            BackupRead.Unreadable
        }
    }

    /**
     * Whether this device's clock can take [opened] now: a backup from a device whose clock ran far
     * ahead is deferred (decision 0040), so check before adopting its root.
     */
    suspend fun accepts(opened: BackupRead.Opened): Boolean = replica.accepts(opened.batch)

    /**
     * Merges [opened]'s tasks in; with [dropLocal], this device's own are deleted first, in one step.
     * [IngestResult.Deferred] when the clock can't take them yet, and then nothing changed.
     */
    suspend fun restore(opened: BackupRead.Opened, dropLocal: Boolean): IngestResult =
        if (dropLocal) replica.replaceWith(opened.batch) else replica.mergeRemote(opened.batch)
}
