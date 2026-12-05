package com.msuite.todo.domain

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.msuite.core.crypto.BatchEnvelope
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.model.Batch
import com.msuite.core.model.DeviceId
import com.msuite.core.model.Model
import com.msuite.core.model.ProtoBatchEncoder
import com.msuite.core.storage.LocalStore
import com.msuite.core.sync.HlcClock
import com.msuite.core.sync.Replica
import com.msuite.core.sync.SNAPSHOT_AAD_CONTEXT
import com.msuite.core.sync.testing.TestClock
import com.russhwolf.settings.MapSettings
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.util.Properties
import kotlin.time.Instant

private const val PASSWORD = "correct horse"
private val root = ByteArray(32) { it.toByte() }
private val otherRoot = ByteArray(32) { (it + 1).toByte() }

/** Files that hand back [outcome] and keep what was written. */
private class FakeFiles(var outcome: SnapshotFiles.Outcome) : SnapshotFiles {
    var written: ByteArray? = null

    override suspend fun export(bytes: suspend () -> ByteArray): SnapshotFiles.Outcome {
        if (outcome is SnapshotFiles.Outcome.Written) written = bytes()
        return outcome
    }

    override suspend fun import(): SnapshotFiles.Outcome = outcome
}

/** One device: its replica, identity, settings and the actions over them. */
private class Device(
    device: Long,
    secret: ByteArray?,
    val files: FakeFiles = FakeFiles(SnapshotFiles.Outcome.Written),
) {
    val clock = TestClock(1_000)
    val replica =
        Replica(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LocalStore.Schema), DeviceId(device), clock)
    val identity = StoredIdentity(MemoryRootStore(secret))
    val settings = TodoSettings(MapSettings())
    var identityChanges = 0
    val actions = BackupActions(replica, identity, files, settings, clock, iterations = 1_000) { identityChanges++ }
    val lists = ListCommands(replica)
    val tasks = TaskCommands(replica)

    suspend fun task(title: String) {
        lists.createMyTasksIfMissing("My Tasks")
        tasks.create(TodoIds.MY_TASKS, title)
    }

    suspend fun titles() = projectTodos(replica.cells()).tasks(TodoIds.MY_TASKS).map { it.title }
}

/** [source]'s backup, as picked on another device. */
private suspend fun backupOf(source: Device): ByteArray {
    source.actions.save(PASSWORD) shouldBe BackupResult.Saved
    return source.files.written!!
}

private suspend fun Device.pickAndCheck(file: ByteArray, password: String = PASSWORD): BackupCheck {
    files.outcome = SnapshotFiles.Outcome.Read(file)
    val picked = actions.pick().shouldBeInstanceOf<BackupPick.NeedsPassword>()
    return actions.check(picked, password)
}

class BackupActionsTest : StringSpec({
    "a password needs ten characters, typed the same twice" {
        passwordProblem("short", "short") shouldBe PasswordProblem.TooShort
        passwordProblem("long enough", "long enougH") shouldBe PasswordProblem.Mismatch
        passwordProblem("long enough", "long enough") shouldBe null
    }

    "saving remembers when, and a cancelled or failed save doesn't" {
        val a = Device(1, root)
        a.settings.lastBackup.value shouldBe null
        a.clock.millis = 5_000
        a.actions.save(PASSWORD) shouldBe BackupResult.Saved
        a.settings.lastBackup.value shouldBe Instant.fromEpochMilliseconds(5_000)

        val b = Device(2, root, FakeFiles(SnapshotFiles.Outcome.Cancelled))
        b.actions.save(PASSWORD) shouldBe BackupResult.Cancelled
        b.files.outcome = SnapshotFiles.Outcome.Failed
        b.actions.save(PASSWORD) shouldBe BackupResult.WriteFailed
        b.settings.lastBackup.value shouldBe null
    }

    "a backup of another identity says so, and whether this device has data of its own" {
        val file = backupOf(Device(1, root).apply { task("Milk") })
        val fresh = Device(2, otherRoot).apply { lists.createMyTasksIfMissing("Meine Aufgaben") }
        val ready = fresh.pickAndCheck(file).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.otherIdentity shouldBe true
        ready.hasIdentity shouldBe true
        ready.hasOwnData shouldBe false
        Device(3, otherRoot).apply { task("Bread") }.pickAndCheck(file)
            .shouldBeInstanceOf<BackupCheck.Ready>().hasOwnData shouldBe true
    }

    "switching takes the backup's identity and keeps or deletes this device's tasks" {
        val file = backupOf(Device(1, root).apply { task("Milk") })

        val keeping = Device(2, otherRoot).apply { task("Bread") }
        keeping.actions.restore(keeping.pickAndCheck(file) as BackupCheck.Ready, RestoreMode.Switch)
        keeping.identity.root(KEY_GEN_V1)!!.toList() shouldBe root.toList()
        keeping.titles() shouldContainExactlyInAnyOrder listOf("Milk", "Bread")

        val deleting = Device(3, otherRoot).apply { task("Bread") }
        deleting.actions.restore(deleting.pickAndCheck(file) as BackupCheck.Ready, RestoreMode.SwitchAndDelete)
        deleting.identity.root(KEY_GEN_V1)!!.toList() shouldBe root.toList()
        deleting.titles() shouldBe listOf("Milk")
        keeping.identityChanges shouldBe 1
        deleting.identityChanges shouldBe 1
    }

    "copying only merges the backup's tasks into this device's identity" {
        val file = backupOf(Device(1, root).apply { task("Milk") })
        val b = Device(2, otherRoot).apply { task("Bread") }
        b.actions.restore(b.pickAndCheck(file) as BackupCheck.Ready, RestoreMode.Merge)
        b.identity.root(KEY_GEN_V1)!!.toList() shouldBe otherRoot.toList()
        b.titles() shouldContainExactlyInAnyOrder listOf("Milk", "Bread")
        b.identityChanges shouldBe 0
    }

    "a device without an identity can only take the backup's" {
        val file = backupOf(Device(1, root).apply { task("Milk") })
        val fresh = Device(2, secret = null).apply { lists.createMyTasksIfMissing("My Tasks") }
        val ready = fresh.pickAndCheck(file).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.hasIdentity shouldBe false
        ready.hasOwnData shouldBe false
        shouldThrow<IllegalArgumentException> { fresh.actions.restore(ready, RestoreMode.Merge) }

        fresh.actions.restore(ready, RestoreMode.Switch) shouldBe RestoreResult.Restored
        fresh.identity.root(KEY_GEN_V1)!!.toList() shouldBe root.toList()
        fresh.titles() shouldBe listOf("Milk")
        fresh.identityChanges shouldBe 1
    }

    "a backup of this device's own identity only merges" {
        val file = backupOf(Device(1, root).apply { task("Milk") })
        val b = Device(2, root).apply { task("Bread") }
        val ready = b.pickAndCheck(file).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.otherIdentity shouldBe false
        shouldThrow<IllegalArgumentException> { b.actions.restore(ready, RestoreMode.SwitchAndDelete) }
        b.titles() shouldBe listOf("Bread")
        b.actions.restore(ready, RestoreMode.Merge) shouldBe RestoreResult.Restored
        b.titles() shouldContainExactlyInAnyOrder listOf("Milk", "Bread")
    }

    "a wrong password or a changed file changes nothing" {
        val file = backupOf(Device(1, root).apply { task("Milk") })
        val b = Device(2, otherRoot).apply { task("Bread") }
        b.pickAndCheck(file, "wrong password") shouldBe BackupCheck.WrongPassword
        val tampered = file.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        b.pickAndCheck(tampered) shouldBe BackupCheck.WrongPassword
        b.identity.root(KEY_GEN_V1)!!.toList() shouldBe otherRoot.toList()
        b.titles() shouldBe listOf("Bread")
    }

    "a backup from a clock far ahead is deferred and changes nothing" {
        val ahead = Device(1, root).apply { clock.millis = HlcClock.MAX_AHEAD.inWholeMilliseconds + 10_000 }
        val file = backupOf(ahead.apply { task("Milk") })
        val b = Device(2, otherRoot).apply { task("Bread") }
        val ready = b.pickAndCheck(file) as BackupCheck.Ready
        b.actions.restore(ready, RestoreMode.SwitchAndDelete) shouldBe RestoreResult.Deferred
        b.identity.root(KEY_GEN_V1)!!.toList() shouldBe otherRoot.toList()
        b.identityChanges shouldBe 0
        b.titles() shouldBe listOf("Bread")
    }

    "an old export is not a backup" {
        val a = Device(1, root).apply { task("Milk") }
        val export = BatchEnvelope(ProtoBatchEncoder, { root })
            .seal(Batch(Model.DATA_MODEL_VERSION, a.replica.cells()), SNAPSHOT_AAD_CONTEXT)
        val b = Device(2, root, FakeFiles(SnapshotFiles.Outcome.Read(export)))
        b.actions.pick() shouldBe BackupPick.Unreadable
        b.titles() shouldBe emptyList()
    }

    "a cancelled or unreadable pick says so" {
        val b = Device(2, root, FakeFiles(SnapshotFiles.Outcome.Cancelled))
        b.actions.pick() shouldBe BackupPick.Cancelled
        b.files.outcome = SnapshotFiles.Outcome.Failed
        b.actions.pick() shouldBe BackupPick.Unreadable
        b.files.outcome = SnapshotFiles.Outcome.Read(byteArrayOf(0x08))
        b.actions.pick() shouldBe BackupPick.Unreadable
    }

    "the Backup row says when the last backup was" {
        val now = Instant.fromEpochMilliseconds(10L * 24 * 60 * 60 * 1000)
        backupSummary(null, now) shouldBe BackupSummary.Never
        backupSummary(now - kotlin.time.Duration.parse("3d"), now) shouldBe BackupSummary.Saved(Elapsed.Days(3))
    }
})
