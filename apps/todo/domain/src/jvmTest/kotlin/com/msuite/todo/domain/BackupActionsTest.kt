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
import com.msuite.core.sync.MANUAL_AAD_CONTEXT
import com.msuite.core.sync.ManualSync
import com.msuite.core.sync.Replica
import com.msuite.core.sync.testing.TestClock
import com.russhwolf.settings.MapSettings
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
private class Device(device: Long, secret: ByteArray, val files: FakeFiles = FakeFiles(SnapshotFiles.Outcome.Written)) {
    val clock = TestClock(1_000)
    val replica =
        Replica(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LocalStore.Schema), DeviceId(device), clock)
    val identity = StoredIdentity(MemoryRootStore(secret))
    val settings = TodoSettings(MapSettings())
    val actions = BackupActions(replica, identity, files, settings, clock, iterations = 1_000)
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

    "a restore on a fresh device adopts the identity without asking" {
        val a = Device(1, root).apply { task("Milk") }
        val b = Device(2, otherRoot).apply { lists.createMyTasksIfMissing("Meine Aufgaben") }
        val ready = b.pickAndCheck(backupOf(a)).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.otherIdentity shouldBe true
        ready.askDrop shouldBe false

        b.actions.restore(ready, drop = false)
        b.identity.root(KEY_GEN_V1)!!.toList() shouldBe root.toList()
        b.titles() shouldBe listOf("Milk")
    }

    "a device with its own tasks is asked, and merges or drops them" {
        val file = backupOf(Device(1, root).apply { task("Milk") })

        val merging = Device(2, otherRoot).apply { task("Bread") }
        val ready = merging.pickAndCheck(file).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.askDrop shouldBe true
        merging.actions.restore(ready, drop = false)
        merging.titles() shouldContainExactlyInAnyOrder listOf("Milk", "Bread")

        val dropping = Device(3, otherRoot).apply { task("Bread") }
        dropping.actions.restore(dropping.pickAndCheck(file) as BackupCheck.Ready, drop = true)
        dropping.titles() shouldBe listOf("Milk")
        dropping.identity.root(KEY_GEN_V1)!!.toList() shouldBe root.toList()
    }

    "a backup of this device's own identity merges without asking" {
        val a = Device(1, root).apply { task("Milk") }
        val file = backupOf(a)
        val b = Device(2, root).apply { task("Bread") }
        val ready = b.pickAndCheck(file).shouldBeInstanceOf<BackupCheck.Ready>()
        ready.otherIdentity shouldBe false
        ready.askDrop shouldBe false
        b.actions.restore(ready, drop = false)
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

    "an old export still imports, without a password" {
        val a = Device(1, root).apply { task("Milk") }
        val export = ManualSync(a.replica, a.identity).export()
        val b = Device(2, root, FakeFiles(SnapshotFiles.Outcome.Read(export)))
        b.actions.pick() shouldBe BackupPick.Imported
        b.titles() shouldBe listOf("Milk")

        val foreign = Device(3, otherRoot, FakeFiles(SnapshotFiles.Outcome.Read(export)))
        foreign.actions.pick() shouldBe BackupPick.Unreadable
    }

    "an old export from the far future or a newer build says so" {
        val ahead = Device(1, root).apply { clock.millis = HlcClock.MAX_AHEAD.inWholeMilliseconds + 10_000 }
        ahead.task("Milk")
        val b =
            Device(2, root, FakeFiles(SnapshotFiles.Outcome.Read(ManualSync(ahead.replica, ahead.identity).export())))
        b.actions.pick() shouldBe BackupPick.Deferred

        val newer = BatchEnvelope(ProtoBatchEncoder, { root })
            .seal(Batch(Model.DATA_MODEL_VERSION + 1, ahead.replica.cells()), MANUAL_AAD_CONTEXT)
        b.files.outcome = SnapshotFiles.Outcome.Read(newer)
        b.actions.pick() shouldBe BackupPick.TooNew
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
