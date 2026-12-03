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
import com.msuite.core.model.ProtoBatchEncoder

/** What a backup file held, read and checked whole before anything changes (decision 0092). */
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
 * The password-protected backup (decision 0092): the manual snapshot (0066) and the root, sealed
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
        val snapshot = ManualSync(replica, identity, encoder).export()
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
            when (val result = envelope.open(file.snapshot, MANUAL_AAD_CONTEXT)) {
                is EnvelopeResult.Opened -> BackupRead.Opened(file.root, result.batch)
                EnvelopeResult.TooNew, EnvelopeResult.UnknownKeyGen -> BackupRead.TooNew
            }
        } catch (ignored: MalformedBatch) {
            BackupRead.Unreadable
        }
    }

    /** Merges [opened]'s tasks in; with [dropLocal], this device's own are deleted first, in one step. */
    suspend fun restore(opened: BackupRead.Opened, dropLocal: Boolean): IngestResult =
        if (dropLocal) replica.replaceWith(opened.batch) else replica.mergeRemote(opened.batch)
}
