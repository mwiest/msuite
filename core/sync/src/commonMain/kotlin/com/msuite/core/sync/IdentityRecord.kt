package com.msuite.core.sync

import com.msuite.core.crypto.hkdf
import kotlin.uuid.Uuid

/** HKDF info that turns the root into the identity record's ID (decision 0095). */
const val IDENTITY_RECORD_INFO = "msuite-identity-record-v1"

/**
 * The record holding the identity's name (`CoreFields.NAME`, decision 0095): the first 128 bits of
 * `HKDF-SHA256(root, "msuite-identity-record-v1")`. Keyed by the root, so a device's old identity's
 * name never merges into a new one's.
 */
suspend fun identityRecordId(root: ByteArray): Uuid =
    Uuid.fromByteArray(hkdf(root, ByteArray(0), IDENTITY_RECORD_INFO, Uuid.SIZE_BYTES))
