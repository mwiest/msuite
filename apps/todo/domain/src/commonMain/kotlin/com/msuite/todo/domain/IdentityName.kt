package com.msuite.todo.domain

import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.model.CellKey
import com.msuite.core.model.CoreFields
import com.msuite.core.model.Value
import com.msuite.core.model.ValueCodec
import com.msuite.core.sync.Replica
import com.msuite.core.sync.identityRecordId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.uuid.Uuid

/** The most characters an identity's name takes; in any script it fits the QR's 255 bytes (0095). */
const val MAX_IDENTITY_NAME_LENGTH = 40

/**
 * The identity's name (decision 0095): a synced cell on the record the current root names, so a
 * rename reaches every linked device and a device's old identity's name never reaches a new one.
 * Empty means unnamed.
 */
class IdentityNames(private val replica: Replica, private val identity: StoredIdentity) {
    /** The name, then again after each change of the data or of the identity. */
    val names: Flow<String> = combine(replica.changes, identity.changes) { _, _ -> current() }
        .distinctUntilChanged()

    suspend fun current(): String {
        val cell = replica.cells(recordId()).find { it.key.fieldId == CoreFields.NAME }
        return (cell?.let { ValueCodec.decode(it.value) } as? Value.Text)?.value.orEmpty()
    }

    /** Renames the identity on every linked device; [name] is trimmed and can't end up blank. */
    suspend fun rename(name: String) {
        replica.write(mapOf(CellKey(recordId(), CoreFields.NAME) to ValueCodec.encode(Value.Text(checked(name)))))
    }

    /** Onboarding: creates a new identity named [name]; a name [rename] refuses creates nothing. */
    suspend fun createIdentity(name: String) {
        checked(name)
        identity.create()
        rename(name)
    }

    private fun checked(name: String): String = name.trim().also {
        require(it.isNotEmpty()) { "an identity's name can't be blank" }
        require(it.length <= MAX_IDENTITY_NAME_LENGTH) { "at most $MAX_IDENTITY_NAME_LENGTH characters" }
    }

    /**
     * Takes [name] from a linking code unless the identity already has one here, which may be a
     * newer rename that arrived first (decision 0095). Returns whether it wrote.
     */
    suspend fun nameIfUnnamed(name: String): Boolean {
        val usable = name.trim().take(MAX_IDENTITY_NAME_LENGTH)
        if (usable.isEmpty() || current().isNotEmpty()) return false
        rename(usable)
        return true
    }

    private suspend fun recordId(): Uuid = identityRecordId(requireNotNull(identity.root(KEY_GEN_V1)))
}
