package com.msuite.core.sync

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class IdentityRecordTest : StringSpec({
    "the identity record's ID is pinned to the root" {
        val root = ByteArray(32) { it.toByte() }
        // HKDF-SHA256(root, no salt, "msuite-identity-record-v1"), first 16 bytes, computed outside Kotlin.
        identityRecordId(root).toString() shouldBe "4ce113af-5404-764e-cb32-80c6d5129aaf"
    }

    "another root names another record, and neither is the group id" {
        val root = ByteArray(32) { it.toByte() }
        val other = ByteArray(32) { (it + 1).toByte() }
        identityRecordId(other) shouldNotBe identityRecordId(root)
        identityRecordId(root).toHexString() shouldNotBe groupId(root)
    }
})
