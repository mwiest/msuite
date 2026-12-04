package com.msuite.core.crypto

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private const val KEY_GEN = 1
private const val CHECKSUM_BYTES = 4

/** The bytes one QR takes without a name or backend section: the layout of decision 0095. */
private const val PAYLOAD_BYTES = 1 + 4 + SECRET_SIZE + 1 + 1 + CHECKSUM_BYTES

/** The payload of decision 0095, built here from the spec: an independent expression of its layout. */
private suspend fun payload(
    keyGen: Int = KEY_GEN,
    root: ByteArray = root(),
    name: ByteArray = ByteArray(0),
    backendType: Byte = 0,
    section: ByteArray = ByteArray(0),
): ByteArray {
    val prefix = byteArrayOf(2) + keyGen.bigEndian() + root + byteArrayOf(name.size.toByte()) + name +
        byteArrayOf(backendType) + section
    return prefix + sha256(prefix).copyOf(CHECKSUM_BYTES)
}

/** A format-1 payload (record 0072): no name. */
private suspend fun payloadV1(backendType: Byte = 0, section: ByteArray = ByteArray(0)): ByteArray {
    val prefix = byteArrayOf(1) + KEY_GEN.bigEndian() + root() + byteArrayOf(backendType) + section
    return prefix + sha256(prefix).copyOf(CHECKSUM_BYTES)
}

private fun root() = ByteArray(SECRET_SIZE) { it.toByte() }

private fun Int.bigEndian(): ByteArray = ByteArray(4) { (this ushr (8 * (3 - it))).toByte() }

private fun ByteArray.hex(): String = joinToString("") { it.toUByte().toString(16).padStart(2, '0') }

class PairingPayloadTest : StringSpec({
    "a payload round-trips" {
        val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.Manual)
        bytes.size shouldBe PAYLOAD_BYTES
        val parsed = PairingPayload.parse(bytes)
        parsed?.keyGen shouldBe KEY_GEN
        parsed?.root?.hex() shouldBe root().hex()
        parsed?.backendType shouldBe BackendType.Manual.id
        parsed?.backend shouldBe BackendType.Manual
        parsed?.backendSection?.size shouldBe 0
        parsed?.name shouldBe ""
    }

    "a name round-trips, in any script" {
        listOf("Marc", "Familie Müller", "家族 👪").forEach { name ->
            val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.Folder, name = name)
            val parsed = PairingPayload.parse(bytes).shouldNotBeNull()
            parsed.name shouldBe name
            parsed.root.hex() shouldBe root().hex()
            parsed.backend shouldBe BackendType.Folder
        }
    }

    "a name and a backend section are told apart" {
        val url = "https://relay.example"
        val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.Relay, url.encodeToByteArray(), name = "Marc")
        val parsed = PairingPayload.parse(bytes).shouldNotBeNull()
        parsed.name shouldBe "Marc"
        PairingPayload.relayUrl(parsed.backendSection) shouldBe url
    }

    "a format-1 code still reads, unnamed" {
        val parsed = PairingPayload.parse(payloadV1(BackendType.Relay.id.toByte(), "https://r".encodeToByteArray()))
            .shouldNotBeNull()
        parsed.root.hex() shouldBe root().hex()
        parsed.name shouldBe ""
        PairingPayload.relayUrl(parsed.backendSection) shouldBe "https://r"
    }

    "a name longer than 255 UTF-8 bytes is refused" {
        PairingPayload.build(KEY_GEN, root(), BackendType.Manual, name = "a".repeat(255)).shouldNotBeNull()
        shouldThrow<IllegalArgumentException> {
            PairingPayload.build(KEY_GEN, root(), BackendType.Manual, name = "ü".repeat(128))
        }
    }

    "a name that isn't UTF-8 or runs past the payload is rejected" {
        PairingPayload.parse(payload(name = byteArrayOf(0xC3.toByte()))) shouldBe null
        val prefix = byteArrayOf(2) + KEY_GEN.bigEndian() + root() + byteArrayOf(10) + "ab".encodeToByteArray()
        PairingPayload.parse(prefix + prefix.checksum()) shouldBe null
    }

    "the same root and backend always give the same QR bytes" {
        PairingPayload.build(KEY_GEN, root(), BackendType.Manual).hex() shouldBe
            PairingPayload.build(KEY_GEN, root(), BackendType.Manual).hex()
    }

    "the layout is pinned" {
        PairingPayload.build(KEY_GEN, root(), BackendType.Folder, name = "Mé").hex() shouldBe
            "02" + // payload format
            "00000001" + // keyGen
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f" + // root
            "03" + "4dc3a9" + // name: length, UTF-8
            "01" + // backend type: folder
            "79aff44c" // SHA-256 over the 42 bytes above, first 4
    }

    "every single-bit flip is rejected" {
        val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.Manual)
        for (index in bytes.indices) {
            for (bit in 0 until 8) {
                val flipped = bytes.copyOf()
                flipped[index] = (flipped[index].toInt() xor (1 shl bit)).toByte()
                PairingPayload.parse(flipped) shouldBe null
            }
        }
    }

    "a well-checksummed payload from a newer format is rejected, not misread" {
        val prefix = payload().copyOfRange(0, PAYLOAD_BYTES - CHECKSUM_BYTES)
        prefix[0] = 3
        PairingPayload.parse(prefix + prefix.checksum()) shouldBe null
    }

    "an unknown backend type still yields the identity" {
        val parsed = PairingPayload.parse(payload(backendType = 200.toByte(), section = byteArrayOf(1, 2, 3)))
        parsed?.keyGen shouldBe KEY_GEN
        parsed?.root?.hex() shouldBe root().hex()
        parsed?.backendType shouldBe 200
        parsed?.backend shouldBe null
        parsed?.backendSection?.hex() shouldBe "010203"
    }

    "an unknown backend type still yields the name" {
        PairingPayload.parse(payload(name = "Marc".encodeToByteArray(), backendType = 200.toByte()))?.name shouldBe
            "Marc"
    }

    "a relay payload round-trips its URL in the section" {
        val url = "https://relay.example/msuite"
        val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.Relay, url.encodeToByteArray())
        val parsed = PairingPayload.parse(bytes).shouldNotBeNull()

        parsed.backend shouldBe BackendType.Relay
        parsed.backendSection.decodeToString() shouldBe url
        PairingPayload.relayUrl(parsed.backendSection) shouldBe url
    }

    "a relay section that isn't a URL is refused" {
        shouldThrow<IllegalArgumentException> {
            PairingPayload.build(KEY_GEN, root(), BackendType.Relay, "not a url".encodeToByteArray())
        }
        shouldThrow<IllegalArgumentException> {
            PairingPayload.build(KEY_GEN, root(), BackendType.Relay)
        }
        PairingPayload.parse(
            payload(backendType = BackendType.Relay.id.toByte(), section = "ftp://relay".encodeToByteArray()),
        ) shouldBe null
        PairingPayload.parse(payload(backendType = BackendType.Relay.id.toByte())) shouldBe null
    }

    "an S3 payload round-trips its section" {
        val section = S3Section(
            endpoint = "https://0123abcd.r2.cloudflarestorage.com",
            region = "auto",
            bucket = "msuite",
            prefix = "todo-sync",
            accessKeyId = "a".repeat(32),
            secretAccessKey = "b".repeat(64),
        )
        val bytes = PairingPayload.build(KEY_GEN, root(), BackendType.S3, section.encode())
        val parsed = PairingPayload.parse(bytes).shouldNotBeNull()

        parsed.backend shouldBe BackendType.S3
        PairingPayload.s3Section(parsed.backendSection) shouldBe section
    }

    "the S3 section's field numbers are pinned" {
        S3Section("https://e", "r", "b", "p", "AK", "SK").encode().hex() shouldBe
            "0a09" + "68747470733a2f2f65" + // 1: endpoint
            "1201" + "72" + // 2: region
            "1a01" + "62" + // 3: bucket
            "2201" + "70" + // 4: prefix
            "2a02" + "414b" + // 5: access key ID
            "3202" + "534b" // 6: secret
        S3Section("https://e", "r", "b", "", "AK", "SK").encode().hex() shouldBe
            "0a0968747470733a2f2f65120172" + "1a0162" + "2a02414b" + "3202534b"
    }

    "an S3 section from a newer build with an extra field still reads" {
        val section = S3Section("https://e", "r", "b", "", "AK", "SK")
        PairingPayload.s3Section(section.encode() + byteArrayOf(0x3a, 1, 'x'.code.toByte())) shouldBe section
    }

    "an S3 section that isn't usable is refused" {
        val bad = listOf(
            ByteArray(0),
            byteArrayOf(1, 2, 3),
            S3Section("ftp://e", "r", "b", "", "AK", "SK").encode(),
            S3Section("https://e", "r", " ", "", "AK", "SK").encode(),
            S3Section("https://e", "", "b", "", "AK", "SK").encode(),
            S3Section("https://e", "r", "b", "", "", "SK").encode(),
            S3Section("https://e", "r", "b", "", "AK", "").encode(),
        )
        bad.forEach { section ->
            PairingPayload.s3Section(section) shouldBe null
            shouldThrow<IllegalArgumentException> { PairingPayload.build(KEY_GEN, root(), BackendType.S3, section) }
            PairingPayload.parse(payload(backendType = BackendType.S3.id.toByte(), section = section)) shouldBe null
        }
    }

    "an S3 section never prints its secret" {
        S3Section("https://e", "r", "b", "", "AK", "TOPSECRET").toString().contains("TOPSECRET") shouldBe false
    }

    "a type without a section refuses one" {
        shouldThrow<IllegalArgumentException> {
            PairingPayload.build(KEY_GEN, root(), BackendType.Manual, byteArrayOf(1))
        }
        shouldThrow<IllegalArgumentException> {
            PairingPayload.build(KEY_GEN, root(), BackendType.Folder, byteArrayOf(1))
        }
    }

    "a known backend type with a section it doesn't have is rejected" {
        PairingPayload.parse(payload(backendType = BackendType.Manual.id.toByte(), section = byteArrayOf(1))) shouldBe
            null
    }

    "bytes that aren't a payload are rejected" {
        PairingPayload.parse(ByteArray(0)) shouldBe null
        PairingPayload.parse(ByteArray(41)) shouldBe null
        PairingPayload.parse(ByteArray(42)) shouldBe null
        PairingPayload.parse("https://example.com/".encodeToByteArray()) shouldBe null
    }

    "build refuses a negative keyGen and a root that isn't 256 bits" {
        shouldThrow<IllegalArgumentException> { PairingPayload.build(-1, root(), BackendType.Manual) }
        shouldThrow<IllegalArgumentException> { PairingPayload.build(KEY_GEN, ByteArray(16), BackendType.Manual) }
    }
})

private suspend fun ByteArray.checksum(): ByteArray = sha256(this).copyOf(CHECKSUM_BYTES)
