package com.msuite.todo.domain

import com.msuite.core.crypto.BackendType
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.crypto.LinkPayload
import com.msuite.core.crypto.RecoveryWords

/** The backend descriptor this device puts in its QR (record 0072): type plus its section. */
data class LinkBackend(val type: BackendType, val section: ByteArray = ByteArray(0))

/** What a scanned code or a typed recovery key did, for the screen's message (step 7). */
sealed interface LinkResult {
    /** The identity's root is this device's from now on; [backend] is the identity's transport. */
    data class Linked(
        val backend: BackendType?,
        val backendSection: ByteArray = ByteArray(0),
    ) : LinkResult

    /**
     * The words adopted the identity's root (record 0073). They carry no backend, so the device's
     * transport is whatever it already had.
     */
    data object Restored : LinkResult

    /** This device was already linked to the identity and now uses the code's [backend] (record 0080). */
    data class SwitchedBackend(val backend: BackendType) : LinkResult

    /** This device already holds that root — the QR or words were its own. */
    data object AlreadyThisIdentity : LinkResult

    /** A root generation this build doesn't hold (decision 0008). */
    data object UnsupportedKeyGen : LinkResult

    /** Not a link payload, or words that don't encode a root (records 0072, 0073). */
    data object Unreadable : LinkResult
}

/** What a read code or typed words would do, before the user confirms that data is shared (0033). */
sealed interface LinkPreview {
    /**
     * A different identity this build can link to; the UI asks for confirmation next. [name] is
     * the code's name, empty for an unnamed one or for recovery words (decision 0095).
     */
    data class Ready(val name: String) : LinkPreview

    /** This device already holds that root — the QR or words were its own. */
    data object AlreadyThisIdentity : LinkPreview

    /**
     * A code of this device's identity naming another relay or bucket; the UI offers to switch to it.
     * [target] is what the user recognizes: the relay URL, or the bucket and its endpoint.
     */
    data class SwitchBackend(val backend: BackendType, val target: String) : LinkPreview

    /** A root generation this build doesn't hold (decision 0008). */
    data object UnsupportedKeyGen : LinkPreview

    /** Not a link payload, or words that don't encode a root (records 0072, 0073). */
    data object Unreadable : LinkPreview
}

/**
 * Linking a device by QR (decisions 0008, 0033, 0072) and restoring from the recovery words
 * (decision 0011, record 0073). Both paths end in [StoredIdentity.adopt], so there is one place
 * that takes an identity's root. Neither path touches the stored data: a linking device keeps its lists
 * and tasks and shares them (0033) — the app only has to say so before it links.
 */
class LinkActions(
    private val identity: StoredIdentity,
    private val backend: () -> LinkBackend,
    private val onLinked: (BackendType?, ByteArray) -> Unit = { _, _ -> },
    private val onSwitch: (BackendType, ByteArray) -> Boolean = { _, _ -> false },
    private val onIdentityChanged: () -> Unit = {},
    private val name: suspend () -> String = { "" },
    private val onNamed: suspend (String) -> Unit = {},
) {

    /** The bytes this device shows as its QR, or `null` when it holds no root yet. */
    suspend fun code(): ByteArray? = identity.root(KEY_GEN_V1)?.let {
        val descriptor = backend()
        LinkPayload.build(KEY_GEN_V1, it, descriptor.type, descriptor.section, name())
    }

    /** The 24 recovery words for this device's root, or `null` when it holds none (record 0073). */
    suspend fun words(): List<String>? = identity.root(KEY_GEN_V1)?.let { RecoveryWords.encode(it) }

    /**
     * Reads a scanned [code] without adopting it, so the UI can refuse a bad code before it asks
     * the user to share the device's data (0033).
     */
    suspend fun preview(code: ByteArray): LinkPreview {
        val payload = LinkPayload.parse(code) ?: return LinkPreview.Unreadable
        val switch = switchable(payload)
        return when {
            payload.keyGen != KEY_GEN_V1 -> LinkPreview.UnsupportedKeyGen
            switch != null -> switch
            else -> previewRoot(payload.root, payload.name)
        }
    }

    /**
     * Moves this device to the relay or bucket a code of its own identity names. Only those are
     * offered: a folder or manual code carries no setup, and would only turn this device's sync off.
     */
    suspend fun switchBackend(code: ByteArray): LinkResult {
        val payload = LinkPayload.parse(code)?.takeIf { it.keyGen == KEY_GEN_V1 }
        val switch = payload?.let(::switchable)
        return when {
            payload == null || switch == null -> LinkResult.Unreadable
            onSwitch(switch.backend, payload.backendSection) -> LinkResult.SwitchedBackend(switch.backend)
            else -> LinkResult.AlreadyThisIdentity
        }
    }

    /** The relay or bucket a code of this device's own identity names, when it isn't the one in use. */
    private fun switchable(payload: LinkPayload): LinkPreview.SwitchBackend? {
        val section = payload.backendSection
        val offer = when (payload.backend) {
            BackendType.Relay -> LinkPayload.relayUrl(section)?.let {
                LinkPreview.SwitchBackend(BackendType.Relay, it)
            }

            BackendType.S3 -> LinkPayload.s3Section(section)
                ?.let { LinkPreview.SwitchBackend(BackendType.S3, "${it.bucket} (${it.endpoint})") }

            BackendType.Manual, BackendType.Folder, null -> null
        }
        val current = backend()
        val inUse = current.type == payload.backend && current.section.contentEquals(section)
        return offer.takeIf { payload.root.contentEquals(identity.root(KEY_GEN_V1)) && !inUse }
    }

    /** Reads typed [words] without adopting them: the camera-less confirm step (0033, 0073). */
    suspend fun preview(words: List<String>): LinkPreview =
        RecoveryWords.decode(words)?.let { previewRoot(it, name = "") } ?: LinkPreview.Unreadable

    /** Adopts the identity's root a scanned [code] carries; the caller confirms the share first (0033). */
    suspend fun link(code: ByteArray): LinkResult {
        val payload = LinkPayload.parse(code) ?: return LinkResult.Unreadable
        return if (payload.keyGen == KEY_GEN_V1) {
            adopt(payload.root) {
                if (payload.name.isNotBlank()) onNamed(payload.name)
                onLinked(payload.backend, payload.backendSection)
                LinkResult.Linked(payload.backend, payload.backendSection)
            }
        } else {
            LinkResult.UnsupportedKeyGen
        }
    }

    /** Adopts the root [words] encode: the camera-less path, with no transport to learn (0073). */
    suspend fun restore(words: List<String>): LinkResult = RecoveryWords.decode(words)?.let {
        adopt(it) {
            onIdentityChanged()
            LinkResult.Restored
        }
    } ?: LinkResult.Unreadable

    private fun previewRoot(root: ByteArray, name: String): LinkPreview =
        if (root.contentEquals(identity.root(KEY_GEN_V1))) LinkPreview.AlreadyThisIdentity else LinkPreview.Ready(name)

    private suspend fun adopt(root: ByteArray, linked: suspend () -> LinkResult): LinkResult =
        if (root.contentEquals(identity.root(KEY_GEN_V1))) {
            LinkResult.AlreadyThisIdentity
        } else {
            identity.adopt(root)
            linked()
        }
}
