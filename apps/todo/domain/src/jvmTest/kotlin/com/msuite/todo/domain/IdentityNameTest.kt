package com.msuite.todo.domain

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.msuite.core.crypto.SECRET_SIZE
import com.msuite.core.model.CoreFields
import com.msuite.core.model.DeviceId
import com.msuite.core.model.Value
import com.msuite.core.model.ValueCodec
import com.msuite.core.storage.LocalStore
import com.msuite.core.sync.Replica
import com.msuite.core.sync.identityRecordId
import com.msuite.core.sync.testing.TestClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.yield
import java.util.Properties

private val identityRoot = ByteArray(SECRET_SIZE) { it.toByte() }
private val other = ByteArray(SECRET_SIZE) { (it + 9).toByte() }

private class NamedDevice(root: ByteArray? = identityRoot) {
    val replica = Replica(
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LocalStore.Schema),
        DeviceId(1),
        TestClock(1_000),
    )
    val identity = StoredIdentity(MemoryRootStore(root))
    val names = IdentityNames(replica, identity)
}

class IdentityNameTest : StringSpec({
    "an identity starts unnamed" {
        NamedDevice().names.current() shouldBe ""
    }

    "a rename is trimmed and read back from the record the root names" {
        val device = NamedDevice()
        device.names.rename("  Marc ")

        device.names.current() shouldBe "Marc"
        val cell = device.replica.cells(identityRecordId(identityRoot)).single()
        cell.key.fieldId shouldBe CoreFields.NAME
        ValueCodec.decode(cell.value) shouldBe Value.Text("Marc")
    }

    "a rename refuses a blank name and one over the limit" {
        val names = NamedDevice().names
        shouldThrow<IllegalArgumentException> { names.rename("  ") }
        shouldThrow<IllegalArgumentException> { names.rename("a".repeat(MAX_IDENTITY_NAME_LENGTH + 1)) }
        names.rename("a".repeat(MAX_IDENTITY_NAME_LENGTH))
    }

    "the name record shows no list or task" {
        val device = NamedDevice()
        device.names.rename("Marc")
        projectTodos(device.replica.cells()).lists shouldBe emptyList()
    }

    "after linking elsewhere the old name stays behind" {
        val device = NamedDevice()
        device.names.rename("Phone")

        device.identity.adopt(other)

        device.names.current() shouldBe ""
    }

    "naming an unnamed identity writes, a named one is kept" {
        val names = NamedDevice().names
        names.nameIfUnnamed("Marc") shouldBe true
        names.current() shouldBe "Marc"

        names.nameIfUnnamed("Family") shouldBe false
        names.current() shouldBe "Marc"
    }

    "creating a named identity makes a root and names it" {
        val device = NamedDevice(root = null)
        device.names.createIdentity("  Family ")

        device.identity.start.first() shouldBe StartScreen.Tasks
        device.names.current() shouldBe "Family"
    }

    "a blank or too long name creates no identity" {
        val device = NamedDevice(root = null)
        shouldThrow<IllegalArgumentException> { device.names.createIdentity(" ") }
        shouldThrow<IllegalArgumentException> {
            device.names.createIdentity("a".repeat(MAX_IDENTITY_NAME_LENGTH + 1))
        }
        device.identity.start.first() shouldBe StartScreen.Onboarding
    }

    "the flow re-reads after a rename and after the identity changes" {
        val device = NamedDevice()
        val seen = async(Dispatchers.Unconfined) { device.names.names.take(3).toList() }
        yield()
        device.names.rename("Marc")
        device.identity.adopt(other)

        seen.await() shouldContainExactly listOf("", "Marc", "")
    }
})
