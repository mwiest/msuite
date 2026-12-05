package com.msuite.todo.domain

import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.crypto.SECRET_SIZE
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first

class IdentityTest : StringSpec({
    "without a stored root there is none, and reading never generates one" {
        val store = MemoryRootStore()
        StoredIdentity(store).root(KEY_GEN_V1).shouldBeNull()
        store.saves shouldBe 0
    }

    "creating generates a root once and stores it" {
        val store = MemoryRootStore()
        val identity = StoredIdentity(store)
        identity.create()
        val root = identity.root(KEY_GEN_V1).shouldNotBeNull()
        root.size shouldBe SECRET_SIZE
        store.saves shouldBe 1
        store.stored?.toList() shouldBe root.toList()
    }

    "creating refuses to replace a root" {
        val stored = ByteArray(SECRET_SIZE) { it.toByte() }
        val identity = StoredIdentity(MemoryRootStore(stored))
        shouldThrow<IllegalStateException> { identity.create() }
        identity.root(KEY_GEN_V1)?.toList() shouldBe stored.toList()
    }

    "creating counts as a change" {
        val identity = StoredIdentity(MemoryRootStore())
        val before = identity.changes.value
        identity.create()
        identity.changes.value shouldBe before + 1
    }

    "the app starts on onboarding without a root and on the tasks with one" {
        StoredIdentity(MemoryRootStore()).start.first() shouldBe StartScreen.Onboarding
        StoredIdentity(MemoryRootStore(ByteArray(SECRET_SIZE))).start.first() shouldBe StartScreen.Tasks
    }

    "creating, adopting or restarting with a root leaves onboarding" {
        val store = MemoryRootStore()
        val created = StoredIdentity(store)
        created.create()
        created.start.first() shouldBe StartScreen.Tasks
        StoredIdentity(store).start.first() shouldBe StartScreen.Tasks

        val adopted = StoredIdentity(MemoryRootStore())
        adopted.adopt(ByteArray(SECRET_SIZE) { 5 })
        adopted.start.first() shouldBe StartScreen.Tasks
    }

    "a stored root is used as is, not regenerated" {
        val stored = ByteArray(SECRET_SIZE) { it.toByte() }
        val store = MemoryRootStore(stored)
        StoredIdentity(store).root(KEY_GEN_V1)?.toList() shouldBe stored.toList()
        store.saves shouldBe 0
    }

    "an unknown keyGen has no root" {
        StoredIdentity(MemoryRootStore()).root(KEY_GEN_V1 + 1).shouldBeNull()
    }

    "the same root comes back across instances over one store" {
        val store = MemoryRootStore()
        StoredIdentity(store).create()
        val first = StoredIdentity(store).root(KEY_GEN_V1).shouldNotBeNull()
        StoredIdentity(store).root(KEY_GEN_V1)?.toList() shouldBe first.toList()
    }

    "adopting a root saves it and reads it back, before and after a restart" {
        val store = MemoryRootStore()
        val identity = StoredIdentity(store)
        identity.create()
        val identityRoot = ByteArray(SECRET_SIZE) { (it + 7).toByte() }

        identity.adopt(identityRoot)

        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
        store.stored?.toList() shouldBe identityRoot.toList()
        StoredIdentity(store).root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
    }

    "adopting a root counts as a change" {
        val identity = StoredIdentity(MemoryRootStore())
        val before = identity.changes.value
        identity.adopt(ByteArray(SECRET_SIZE) { 3 })
        identity.changes.value shouldBe before + 1
    }

    "adopting refuses a root that isn't 256 bits" {
        val identity = StoredIdentity(MemoryRootStore())
        shouldThrow<IllegalArgumentException> { identity.adopt(ByteArray(16)) }
    }
})
