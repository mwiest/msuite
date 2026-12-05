package com.msuite.todo.domain

import com.msuite.core.crypto.BackendType
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.crypto.LinkPayload
import com.msuite.core.crypto.RecoveryWords
import com.msuite.core.crypto.S3Section
import com.msuite.core.crypto.SECRET_SIZE
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private val identityRoot = ByteArray(SECRET_SIZE) { it.toByte() }
private val other = ByteArray(SECRET_SIZE) { (it + 9).toByte() }

/** Actions over a device that holds [stored], or no root when `null`. */
private fun actions(stored: ByteArray? = null) =
    LinkActions(StoredIdentity(MemoryRootStore(stored)), backend = { LinkBackend(BackendType.Manual) })

class LinkActionsTest : StringSpec({
    "a device's own code carries its root and the manual transport" {
        val payload = LinkPayload.parse(actions(identityRoot).code().shouldNotBeNull()).shouldNotBeNull()

        payload.root.toList() shouldBe identityRoot.toList()
        payload.keyGen shouldBe KEY_GEN_V1
        payload.backend shouldBe BackendType.Manual
    }

    "a relay's code carries its URL and linking reports it" {
        val url = "https://relay.example"
        val source = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            { LinkBackend(BackendType.Relay, url.encodeToByteArray()) },
        )
        val code = source.code().shouldNotBeNull()
        val payload = LinkPayload.parse(code).shouldNotBeNull()
        payload.backend shouldBe BackendType.Relay
        payload.backendSection.decodeToString() shouldBe url

        var linkedType: BackendType? = null
        var linkedSection: ByteArray? = null
        val identity = StoredIdentity(MemoryRootStore(other))
        val target = LinkActions(
            identity,
            { LinkBackend(BackendType.Manual) },
            onLinked = { type, section ->
                linkedType = type
                linkedSection = section
            },
        )

        target.link(code) shouldBe LinkResult.Linked(BackendType.Relay, url.encodeToByteArray())
        linkedType shouldBe BackendType.Relay
        linkedSection?.decodeToString() shouldBe url
        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
    }

    "linking adopts the scanned root" {
        val identity = StoredIdentity(MemoryRootStore(other))
        identity.root(KEY_GEN_V1)?.toList() shouldBe other.toList()

        LinkActions(identity, backend = {
            LinkBackend(BackendType.Manual)
        }).link(actions(identityRoot).code().shouldNotBeNull()) shouldBe
            LinkResult.Linked(BackendType.Manual)

        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
    }

    "a device without an identity previews a code, then takes its root and name" {
        val code = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.Manual) },
            name = { "Family" },
        ).code().shouldNotBeNull()
        val identity = StoredIdentity(MemoryRootStore())
        var named: String? = null
        val linking = LinkActions(identity, { LinkBackend(BackendType.Manual) }, onNamed = { named = it })

        linking.preview(code) shouldBe LinkPreview.Ready("Family")
        linking.link(code) shouldBe LinkResult.Linked(BackendType.Manual)

        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
        named shouldBe "Family"
    }

    "a preview reads another identity's code without adopting anything" {
        val identity = StoredIdentity(MemoryRootStore(other))
        val linking = LinkActions(identity, backend = { LinkBackend(BackendType.Manual) })
        val code = actions(identityRoot).code().shouldNotBeNull()

        linking.preview(code) shouldBe LinkPreview.Ready("")

        identity.root(KEY_GEN_V1)?.toList() shouldBe other.toList()
    }

    "a device's code carries its identity's name, and the preview reads it" {
        val source = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.Manual) },
            name = { "Marc" },
        )
        val code = source.code().shouldNotBeNull()
        LinkPayload.parse(code)?.name shouldBe "Marc"

        actions(other).preview(code) shouldBe LinkPreview.Ready("Marc")
    }

    "linking hands the code's name over after adopting, and an unnamed code none" {
        val named = mutableListOf<String>()
        val identity = StoredIdentity(MemoryRootStore(other))
        val target = LinkActions(
            identity,
            backend = { LinkBackend(BackendType.Manual) },
            onNamed = {
                identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
                named += it
            },
        )
        val named1 = LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.Manual, name = "Marc")

        target.link(named1) shouldBe LinkResult.Linked(BackendType.Manual)
        named shouldBe listOf("Marc")

        LinkActions(StoredIdentity(MemoryRootStore(other)), { LinkBackend(BackendType.Manual) }, onNamed = {
            named += it
        }).link(LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.Manual))
        named shouldBe listOf("Marc")
    }

    "a preview reports the codes that link would refuse" {
        val linking = actions(identityRoot)

        linking.preview(linking.code().shouldNotBeNull()) shouldBe LinkPreview.AlreadyThisIdentity
        linking.preview(LinkPayload.build(KEY_GEN_V1 + 1, other, BackendType.Manual)) shouldBe
            LinkPreview.UnsupportedKeyGen
        linking.preview(byteArrayOf(1, 2, 3)) shouldBe LinkPreview.Unreadable
    }

    "a code of this identity with another relay offers to switch to it, without touching the root" {
        val url = "https://relay.example"
        val code = LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.Relay, url.encodeToByteArray())
        val store = MemoryRootStore(identityRoot)
        var switched: String? = null
        val linking = LinkActions(
            StoredIdentity(store),
            backend = { LinkBackend(BackendType.Manual) },
            onSwitch = { type, section ->
                switched = "$type ${section.decodeToString()}"
                true
            },
        )
        val saves = store.saves

        linking.preview(code) shouldBe LinkPreview.SwitchBackend(BackendType.Relay, url)
        linking.switchBackend(code) shouldBe LinkResult.SwitchedBackend(BackendType.Relay)

        switched shouldBe "Relay $url"
        store.saves shouldBe saves
    }

    "a code of this identity with another bucket offers to switch to it; the same bucket is just this identity" {
        val section = S3Section("https://acc.r2.cloudflarestorage.com", "auto", "msuite", "", "AKID", "SECRET")
        val code = LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.S3, section.encode())
        var switched: BackendType? = null
        val linking = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.Manual) },
            onSwitch = { type, _ ->
                switched = type
                true
            },
        )

        linking.preview(code) shouldBe
            LinkPreview.SwitchBackend(BackendType.S3, "msuite (https://acc.r2.cloudflarestorage.com)")
        linking.switchBackend(code) shouldBe LinkResult.SwitchedBackend(BackendType.S3)
        switched shouldBe BackendType.S3

        val onBucket = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.S3, section.encode()) },
        )
        onBucket.preview(code) shouldBe LinkPreview.AlreadyThisIdentity
    }

    "a code of this identity with the same relay, or none, is just this identity" {
        val url = "https://relay.example".encodeToByteArray()
        val onRelay = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.Relay, url) },
            onSwitch = { _, _ -> error("nothing to switch") },
        )

        onRelay.preview(LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.Relay, url)) shouldBe
            LinkPreview.AlreadyThisIdentity
        onRelay.preview(LinkPayload.build(KEY_GEN_V1, identityRoot, BackendType.Folder)) shouldBe
            LinkPreview.AlreadyThisIdentity
    }

    "a switch the backend refuses, or a code of another identity, changes nothing" {
        val relayCode = LinkPayload.build(
            KEY_GEN_V1,
            identityRoot,
            BackendType.Relay,
            "http://relay".encodeToByteArray(),
        )
        val linking = LinkActions(
            StoredIdentity(MemoryRootStore(identityRoot)),
            backend = { LinkBackend(BackendType.Manual) },
            onSwitch = { _, _ -> false },
        )

        linking.switchBackend(relayCode) shouldBe LinkResult.AlreadyThisIdentity
        linking.switchBackend(
            LinkPayload.build(KEY_GEN_V1, other, BackendType.Relay, "https://r".encodeToByteArray()),
        ) shouldBe
            LinkResult.Unreadable
    }

    "scanning one's own code changes nothing and writes nothing" {
        val store = MemoryRootStore(identityRoot)
        val linking = LinkActions(StoredIdentity(store), backend = { LinkBackend(BackendType.Manual) })
        val code = linking.code().shouldNotBeNull()
        val saves = store.saves

        linking.link(code) shouldBe LinkResult.AlreadyThisIdentity

        store.saves shouldBe saves
    }

    "a code from a newer app, or from nothing at all, is refused" {
        val linking = actions(identityRoot)

        linking.link(LinkPayload.build(KEY_GEN_V1 + 1, other, BackendType.Manual)) shouldBe
            LinkResult.UnsupportedKeyGen
        linking.link(byteArrayOf(1, 2, 3)) shouldBe LinkResult.Unreadable
    }

    "a device shows its root as the 24 recovery words" {
        actions(identityRoot).words() shouldBe RecoveryWords.encode(identityRoot)
    }

    "the words restore the root a code would have carried" {
        val identity = StoredIdentity(MemoryRootStore(other))

        LinkActions(identity, backend = {
            LinkBackend(BackendType.Manual)
        }).restore(RecoveryWords.encode(identityRoot)) shouldBe
            LinkResult.Restored

        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
    }

    "restoring on a device with no data adopts the words' root" {
        val identity = StoredIdentity(MemoryRootStore())

        LinkActions(identity, backend = {
            LinkBackend(BackendType.Manual)
        }).restore(RecoveryWords.encode(identityRoot)) shouldBe
            LinkResult.Restored

        identity.root(KEY_GEN_V1)?.toList() shouldBe identityRoot.toList()
    }

    "restoring words of another identity tells sync, and one's own words don't" {
        var changes = 0
        val linking = LinkActions(
            StoredIdentity(MemoryRootStore(other)),
            backend = { LinkBackend(BackendType.Manual) },
            onIdentityChanged = { changes++ },
        )
        linking.restore(RecoveryWords.encode(identityRoot)) shouldBe LinkResult.Restored
        changes shouldBe 1
        linking.restore(RecoveryWords.encode(identityRoot)) shouldBe LinkResult.AlreadyThisIdentity
        changes shouldBe 1
    }

    "restoring one's own words changes nothing" {
        val store = MemoryRootStore()
        val linking = LinkActions(StoredIdentity(store), backend = { LinkBackend(BackendType.Manual) })

        linking.restore(RecoveryWords.encode(identityRoot)) shouldBe LinkResult.Restored
        val saves = store.saves
        linking.restore(RecoveryWords.encode(identityRoot)) shouldBe LinkResult.AlreadyThisIdentity

        store.saves shouldBe saves
    }

    "typed words are previewed before they are restored" {
        val identity = StoredIdentity(MemoryRootStore(other))
        val linking = LinkActions(identity, backend = { LinkBackend(BackendType.Manual) })

        linking.preview(RecoveryWords.encode(identityRoot)) shouldBe LinkPreview.Ready("")
        linking.preview(RecoveryWords.encode(other)) shouldBe LinkPreview.AlreadyThisIdentity
        linking.preview(listOf("abandon")) shouldBe LinkPreview.Unreadable

        identity.root(KEY_GEN_V1)?.toList() shouldBe other.toList()
    }

    "words that don't encode a root are refused" {
        val linking = actions(identityRoot)

        linking.restore(listOf("abandon")) shouldBe LinkResult.Unreadable
        linking.restore(RecoveryWords.encode(identityRoot).map { "notaword" }) shouldBe LinkResult.Unreadable
        linking.restore(List(24) { "abandon" }) shouldBe LinkResult.Unreadable
    }
})
