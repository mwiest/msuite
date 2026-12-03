package com.msuite.core.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.msuite.core.crypto.BackupFile
import com.msuite.core.crypto.BatchEnvelope
import com.msuite.core.crypto.IdentityProvider
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.model.Batch
import com.msuite.core.model.CellKey
import com.msuite.core.model.DeviceId
import com.msuite.core.model.FieldId
import com.msuite.core.model.Model
import com.msuite.core.model.PlugId
import com.msuite.core.model.ProtoBatchEncoder
import com.msuite.core.storage.LocalStore
import com.msuite.core.sync.testing.TestClock
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.util.Properties
import kotlin.uuid.Uuid

private const val PASSWORD = "correct horse"
private val record = Uuid.random()
private val root = ByteArray(32) { it.toByte() }
private val otherRoot = ByteArray(32) { (it + 1).toByte() }

private fun key(field: Int) = CellKey(record, FieldId(field))

private fun replica(device: Long, wallMillis: Long = 1_000) = Replica(
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LocalStore.Schema),
    DeviceId(device),
    TestClock(wallMillis),
)

private fun identity(secret: ByteArray) = IdentityProvider { keyGen -> if (keyGen == KEY_GEN_V1) secret else null }

/** Few PBKDF2 rounds keep the tests fast; the count's own test lives in core/crypto. */
private fun backup(replica: Replica, secret: ByteArray = root) = Backup(replica, identity(secret), iterations = 1_000)

class BackupTest : StringSpec({
    "a backup restores the root and the tasks on a device with another root" {
        val a = replica(1)
        a.write(mapOf(key(1) to byteArrayOf(1)))
        val file = backup(a).save(PASSWORD)

        val b = replica(2)
        val opened = backup(b, otherRoot).open(file, PASSWORD).shouldBeInstanceOf<BackupRead.Opened>()
        opened.root.toList() shouldBe root.toList()
        b.cells() shouldBe emptyList()

        backup(b, otherRoot).restore(opened, dropLocal = false)
        b.cells() shouldContainExactlyInAnyOrder a.cells()
    }

    "merging keeps this device's cells, dropping replaces them" {
        val a = replica(1)
        a.write(mapOf(key(1) to byteArrayOf(1)))
        val file = backup(a).save(PASSWORD)

        val merged = replica(2).apply { write(mapOf(key(2) to byteArrayOf(2))) }
        backup(merged, otherRoot).run { restore(open(file, PASSWORD) as BackupRead.Opened, dropLocal = false) }
        merged.cells().map { it.key } shouldContainExactlyInAnyOrder listOf(key(1), key(2))

        val dropped = replica(3).apply { write(mapOf(key(1) to byteArrayOf(3), key(2) to byteArrayOf(3))) }
        backup(dropped, otherRoot).run { restore(open(file, PASSWORD) as BackupRead.Opened, dropLocal = true) }
        dropped.cells() shouldContainExactlyInAnyOrder a.cells()
    }

    "dropping forgets what every plug has read, so sync starts afresh (0093)" {
        val a = replica(1).apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val file = backup(a).save(PASSWORD)
        val plug = PlugId("folder")
        val b = replica(2)
        b.ingest(plug, "k1", Batch(Model.DATA_MODEL_VERSION, a.cells()))
        b.hasSynced(plug) shouldBe true

        backup(b, otherRoot).run { restore(open(file, PASSWORD) as BackupRead.Opened, dropLocal = true) }
        b.ingestedKeys(plug) shouldBe emptySet()
        b.hasSynced(plug) shouldBe false
    }

    "merging keeps what the plugs have read" {
        val a = replica(1).apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val file = backup(a).save(PASSWORD)
        val plug = PlugId("folder")
        val b = replica(2)
        b.ingest(plug, "k1", Batch(Model.DATA_MODEL_VERSION, a.cells()))
        backup(b, otherRoot).run { restore(open(file, PASSWORD) as BackupRead.Opened, dropLocal = false) }
        b.ingestedKeys(plug) shouldBe setOf("k1")
    }

    "a wrong password or a changed byte changes nothing" {
        val a = replica(1).apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val file = backup(a).save(PASSWORD)
        val b = replica(2)
        backup(b).open(file, "wrong password") shouldBe BackupRead.WrongPassword
        val tampered = file.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        backup(b).open(tampered, PASSWORD) shouldBe BackupRead.WrongPassword
        b.cells() shouldBe emptyList()
    }

    "a snapshot from a newer data model is too new" {
        val a = replica(1).apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val newer = BatchEnvelope(ProtoBatchEncoder, { root })
            .seal(Batch(Model.DATA_MODEL_VERSION + 1, a.cells()), SNAPSHOT_AAD_CONTEXT)
        val file = BackupFile.seal(KEY_GEN_V1, root, PASSWORD, newer, iterations = 1_000)
        backup(replica(2)).open(file, PASSWORD) shouldBe BackupRead.TooNew
    }

    "a sealed snapshot that won't decode is unreadable" {
        val file = BackupFile.seal(KEY_GEN_V1, root, PASSWORD, byteArrayOf(1, 2, 3), iterations = 1_000)
        backup(replica(2)).open(file, PASSWORD) shouldBe BackupRead.Unreadable
    }

    "a backup from a clock far ahead changes nothing, not even with drop" {
        val ahead = replica(1, HlcClock.MAX_AHEAD.inWholeMilliseconds + 10_000)
            .apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val file = backup(ahead).save(PASSWORD)
        val b = replica(2).apply { write(mapOf(key(2) to byteArrayOf(2))) }
        val mine = b.cells()
        val opened = backup(b, otherRoot).open(file, PASSWORD).shouldBeInstanceOf<BackupRead.Opened>()
        backup(b, otherRoot).accepts(opened) shouldBe false

        backup(b, otherRoot).restore(opened, dropLocal = true) shouldBe IngestResult.Deferred
        backup(b, otherRoot).restore(opened, dropLocal = false) shouldBe IngestResult.Deferred
        b.cells() shouldBe mine
    }

    "an old export, the bare snapshot, is not a backup" {
        val a = replica(1).apply { write(mapOf(key(1) to byteArrayOf(1))) }
        val export = BatchEnvelope(ProtoBatchEncoder, { root })
            .seal(Batch(Model.DATA_MODEL_VERSION, a.cells()), SNAPSHOT_AAD_CONTEXT)
        BackupFile.isBackup(export) shouldBe false
        backup(replica(2)).open(export, PASSWORD) shouldBe BackupRead.Unreadable
    }
})
