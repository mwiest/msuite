package com.msuite.todo.domain

import com.msuite.core.crypto.IdentityProvider
import com.msuite.core.crypto.KEY_GEN_V1
import com.msuite.core.crypto.SECRET_SIZE
import com.msuite.core.crypto.randomSecret
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.concurrent.Volatile

/**
 * Where the identity's root is kept at rest (decision 0039). The shell wraps it with a non-exportable
 * Android KeyStore key; a web build would use its own implementation (decision 0012). `core` never
 * sees the platform code.
 */
interface RootStore {
    /** The stored root, or `null` before the first run. */
    fun load(): ByteArray?

    /** Persists the root, wrapped (decision 0039). */
    fun save(root: ByteArray)
}

/** What the app opens on: onboarding until this device has an identity's root. */
enum class StartScreen { Onboarding, Tasks }

/**
 * The identity's root, read from [store] (decisions 0008, 0039): none until onboarding [create]s
 * one or takes one by [adopt]. One root per device for v1; rotation adds generations later (0008).
 */
class StoredIdentity(private val store: RootStore) : IdentityProvider {
    // Lazy so the KeyStore unwrap stays off the constructor; [create] and [adopt] swap in a resolved one.
    @Volatile
    private var secret: Lazy<ByteArray?> = lazy { store.load() }

    private val count = MutableStateFlow(0)

    /** Counts [create]s and [adopt]s, so what the root keys (the identity's name, 0095) is read again. */
    val changes: StateFlow<Int> = count.asStateFlow()

    /** Where the app starts, again after each change; it may unwrap the root, so collect off the main thread. */
    val start: Flow<StartScreen> = changes
        .map { if (root(KEY_GEN_V1) == null) StartScreen.Onboarding else StartScreen.Tasks }
        .distinctUntilChanged()

    override fun root(keyGen: Int): ByteArray? = secret.value?.takeIf { keyGen == KEY_GEN_V1 }

    /** Generates a new identity's root; refuses when there is one, which it would orphan. */
    fun create() {
        check(root(KEY_GEN_V1) == null) { "this device already has an identity" }
        val root = randomSecret()
        store.save(root)
        secret = lazyOf(root)
        count.value += 1
    }

    /**
     * Takes [root] as the identity's (decision 0033): saved at rest and read from then on, by the sync
     * actions already holding this instance. The `deviceId` and the stored data are untouched —
     * they were never keyed by the root.
     */
    fun adopt(root: ByteArray) {
        require(root.size == SECRET_SIZE) { "the root takes $SECRET_SIZE bytes, got ${root.size}" }
        store.save(root)
        secret = lazyOf(root)
        count.value += 1
    }
}
