package com.msuite.core.crypto

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val PASSWORD = "correct horse"

/** Few rounds keep the tests fast; one test runs the real count. */
private const val FAST = 1_000

/** Offsets of decision 0093's header, written here from the record. */
private const val FORMAT_OFFSET = 4
private const val ITERATIONS_OFFSET = 9
private const val HEADER_BYTES = 4 + 1 + 4 + 4 + SECRET_SIZE

private fun root() = ByteArray(SECRET_SIZE) { (it * 7).toByte() }

private val snapshot = byteArrayOf(1, 2, 3, 4, 5)

private suspend fun sealed(iterations: Int = FAST) = BackupFile.seal(KEY_GEN_V1, root(), PASSWORD, snapshot, iterations)

private fun Int.bigEndian(): ByteArray = ByteArray(4) { (this ushr (8 * (3 - it))).toByte() }

class BackupFileTest : StringSpec({
    "a backup round-trips the root and the snapshot" {
        val opened = BackupFile.open(sealed(), PASSWORD).shouldBeInstanceOf<BackupOpen.Opened>()
        opened.keyGen shouldBe KEY_GEN_V1
        opened.root.toList() shouldBe root().toList()
        opened.snapshot.toList() shouldBe snapshot.toList()
    }

    "the real iteration count is written and read back" {
        val bytes = sealed(BackupFile.ITERATIONS)
        bytes.copyOfRange(ITERATIONS_OFFSET, ITERATIONS_OFFSET + 4).toList() shouldBe
            BackupFile.ITERATIONS.bigEndian().toList()
        BackupFile.open(bytes, PASSWORD).shouldBeInstanceOf<BackupOpen.Opened>()
    }

    "the header starts with the magic and the format, and the salt is fresh per file" {
        val a = sealed()
        a.copyOfRange(0, 4).decodeToString() shouldBe "MSBK"
        a[FORMAT_OFFSET] shouldBe 1.toByte()
        (a.copyOfRange(0, HEADER_BYTES).contentEquals(sealed().copyOfRange(0, HEADER_BYTES))) shouldBe false
    }

    "a wrong password does not open" {
        BackupFile.open(sealed(), "correct horsE") shouldBe BackupOpen.WrongPassword
    }

    "changing any byte fails the open" {
        val bytes = sealed()
        for (i in HEADER_BYTES until bytes.size) {
            val tampered = bytes.copyOf().also { it[i] = (it[i] + 1).toByte() }
            BackupFile.open(tampered, PASSWORD) shouldBe BackupOpen.WrongPassword
        }
        val salted = bytes.copyOf().also { it[HEADER_BYTES - 1] = (it[HEADER_BYTES - 1] + 1).toByte() }
        BackupFile.open(salted, PASSWORD) shouldBe BackupOpen.WrongPassword
    }

    "a newer format is said as such, without a key derivation" {
        val bytes = sealed().also { it[FORMAT_OFFSET] = 2 }
        BackupFile.open(bytes, PASSWORD) shouldBe BackupOpen.TooNew
    }

    "an old export, a short file or an absurd iteration count is unreadable" {
        BackupFile.isBackup(byteArrayOf(1, 0, 0)) shouldBe false
        BackupFile.isBackup(sealed()) shouldBe true
        BackupFile.open(byteArrayOf(1) + ByteArray(80), PASSWORD) shouldBe BackupOpen.Unreadable
        BackupFile.open(sealed().copyOf(HEADER_BYTES + 10), PASSWORD) shouldBe BackupOpen.Unreadable
        val absurd = sealed().also { Int.MAX_VALUE.bigEndian().copyInto(it, ITERATIONS_OFFSET) }
        BackupFile.open(absurd, PASSWORD) shouldBe BackupOpen.Unreadable
        val zero = sealed().also { 0.bigEndian().copyInto(it, ITERATIONS_OFFSET) }
        BackupFile.open(zero, PASSWORD) shouldBe BackupOpen.Unreadable
    }

    "a password shorter than the minimum is refused when sealing" {
        shouldThrow<IllegalArgumentException> {
            BackupFile.seal(KEY_GEN_V1, root(), "a".repeat(BackupFile.MIN_PASSWORD_LENGTH - 1), snapshot, FAST)
        }
    }
})
