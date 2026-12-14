package com.msuite.core.sync

import app.cash.sqldelight.db.SqlDriver
import com.msuite.core.model.Batch
import com.msuite.core.model.Cell
import com.msuite.core.model.CellKey
import com.msuite.core.model.DeviceId
import com.msuite.core.model.Hlc
import com.msuite.core.model.PlugId
import com.msuite.core.model.Stamp
import com.msuite.core.storage.LocalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Failed decodes of one key before it is flagged corrupt and stops being fetched (decision 0069). */
const val MAX_DECODE_ATTEMPTS = 3

/** Listings of a plug that may miss a fresh publish before it is sent again (decision 0077). */
const val MAX_CONFIRM_MISSES = 3

/**
 * The device's state, in its database, with its HLC clock. The clock starts from the highest
 * stored HLC, so writes after a restart order after everything stored, even if the wall clock went
 * back. Every operation runs alone (the clock isn't thread-safe), in one transaction, in [context]
 * (the driver blocks; keep it off the UI thread). The replica owns the database: open one per
 * database and write only through it.
 * Apps use [open]; the constructor with an explicit [deviceId] is for tests and the simulator.
 */
@Suppress("TooManyFunctions") // One facade over the store; each function is one operation.
class Replica private constructor(
    private val store: LocalStore,
    val deviceId: DeviceId,
    wallClock: Clock,
    private val context: CoroutineContext,
) : AutoCloseable {
    constructor(
        driver: SqlDriver,
        deviceId: DeviceId,
        wallClock: Clock,
        context: CoroutineContext = Dispatchers.Default,
    ) : this(LocalStore(driver), deviceId, wallClock, context)

    private val clock = HlcClock(wallClock, store.maxHlc() ?: Hlc.ZERO)
    private val mutex = Mutex()
    private val ticks = MutableStateFlow(0L)

    /** Ticks after each committed write or ingest that changed state (decision 0049). */
    val changes: StateFlow<Long> = ticks.asStateFlow()

    /** A local edit: every value gets the same fresh HLC. Returns the stored cells. */
    suspend fun write(values: Map<CellKey, ByteArray>): List<Cell> {
        if (values.isEmpty()) return emptyList()
        return serialized {
            val stamp = Stamp(clock.now(), deviceId)
            val cells = values.map { (key, value) -> Cell(key, value, stamp) }
            store.write(cells)
            // Ticked inside the lock: a caller cancelled on its way out must not store cells that
            // no change tick announces, leaving every collector of `changes` on a stale view.
            ticks.update { it + 1 }
            cells
        }
    }

    /** Merges [batch], fetched from [plug] under [batchKey]; a key ingested before is skipped. */
    suspend fun ingest(plug: PlugId, batchKey: String, batch: Batch): IngestResult = serialized {
        if (store.plugs.isIngested(plug, batchKey)) return@serialized IngestResult.Merged(emptyList())
        mergeLocked(batch, from = plug).also { result ->
            if (result is IngestResult.Merged) store.plugs.markIngested(plug, batchKey)
        }
    }

    /**
     * Records that [batchKey]'s bytes failed to decode; returns true once it is flagged corrupt
     * (decision 0069): after [MAX_DECODE_ATTEMPTS] failures it is not fetched again, the bytes
     * staying in the backend. A failed *fetch* is not a failed decode: a key absent at get time
     * (a list/get race) is skipped and never recorded, so a pruned or briefly missing object is
     * not flagged corrupt.
     */
    suspend fun unreadable(plug: PlugId, batchKey: String): Boolean = serialized {
        if (store.plugs.recordUnreadable(plug, batchKey) < MAX_DECODE_ATTEMPTS) return@serialized false
        store.plugs.markCorrupt(plug, batchKey)
        true
    }

    /** Whether [batchKey] failed to decode too often and must not be fetched again (decision 0069). */
    suspend fun isCorrupt(plug: PlugId, batchKey: String): Boolean = serialized {
        store.plugs.isCorrupt(plug, batchKey)
    }

    /** Merges [batch] with no plug bookkeeping: a restored backup (decision 0093). */
    suspend fun mergeRemote(batch: Batch): IngestResult = serialized { mergeLocked(batch, from = null) }

    /**
     * Deletes every cell and every plug's bookkeeping, then merges [batch], in one transaction: a
     * restore that drops this device's data (decision 0093). Batches already read would otherwise
     * never be fetched again, and their newer cells would stay lost. The clock keeps its state.
     */
    suspend fun replaceWith(batch: Batch): IngestResult = serialized replace@{
        if (!accepted(batch)) return@replace IngestResult.Deferred
        store.clearCells()
        store.forgetAllBut(emptySet())
        ticks.update { it + 1 }
        mergeLocked(batch, from = null)
    }

    /** Whether the clock can take [batch] now, so a merge won't defer it (decision 0040). */
    suspend fun accepts(batch: Batch): Boolean = serialized { accepted(batch) }

    private fun accepted(batch: Batch) = batch.cells.maxOfOrNull { it.stamp.hlc }?.let(clock::accepts) ?: true

    /**
     * Whether [plug] has listed something for this device before: a batch was ingested from it, or
     * every publish to it was confirmed. A publish not yet listed doesn't count (0077).
     */
    suspend fun hasSynced(plug: PlugId): Boolean = serialized {
        store.plugs.ingestedKeys(plug).isNotEmpty() ||
            (store.plugs.watermark(plug) != null && store.unconfirmed.all(plug).isEmpty())
    }

    /** The keys [plug] has ingested; a pull uses the snapshots among them for the span skip (0029). */
    suspend fun ingestedKeys(plug: PlugId): Set<String> = serialized {
        store.plugs.ingestedKeys(plug).toSet()
    }

    /**
     * Whether [plug] needs the recovery snapshot: this device has published before (a watermark)
     * and no publish is waiting to appear (0002, 0077).
     */
    suspend fun canRecover(plug: PlugId): Boolean = serialized {
        store.plugs.watermark(plug) != null && store.unconfirmed.all(plug).isEmpty()
    }

    /** What [plug] hasn't been sent yet, or `null`; after a successful put, call [pushed]. */
    suspend fun delta(plug: PlugId): Batch? = serialized {
        val watermark = store.plugs.watermark(plug)
        buildDelta(store.cells(above = watermark), watermark)
    }

    /**
     * Moves [plug]'s watermark past [delta]. With the object's [key], the publish stays unconfirmed
     * until a listing shows it ([confirm], decision 0077).
     */
    suspend fun pushed(plug: PlugId, delta: Batch, key: String? = null) {
        val hlcHi = delta.hlcHi() ?: return
        serialized {
            if (key != null) store.unconfirmed.record(plug, key, previous = store.plugs.watermark(plug))
            store.plugs.setWatermark(plug, hlcHi)
        }
    }

    /**
     * Checks unconfirmed publishes against [listedKeys] from a successful listing of [plug]. One
     * missing [MAX_CONFIRM_MISSES] times is given up: the watermark goes back to before it, so its
     * cells are sent again. Returns whether that happened (decision 0077).
     */
    suspend fun confirm(plug: PlugId, listedKeys: Set<String>): Boolean = serialized {
        var resend = false
        for (publish in store.unconfirmed.all(plug)) {
            when {
                publish.key in listedKeys -> store.unconfirmed.confirmed(plug, publish.key)

                publish.misses + 1 >= MAX_CONFIRM_MISSES -> {
                    store.rewindWatermark(plug, publish.previous)
                    store.unconfirmed.confirmed(plug, publish.key)
                    resend = true
                }

                else -> store.unconfirmed.missed(plug, publish.key)
            }
        }
        resend
    }

    /** Every cell, or only [recordId]'s cells. */
    suspend fun cells(recordId: Uuid? = null): List<Cell> = serialized {
        if (recordId == null) store.cells() else store.cells(recordId)
    }

    /**
     * Prunes bookkeeping entries for keys no longer in the backend (decision 0002).
     * Removes rows from `ingested_batch` and `unreadable_batch` for keys not in [currentBackendKeys].
     * Returns the number of entries pruned.
     */
    suspend fun prune(plug: PlugId, currentBackendKeys: Set<String>): Int = serialized {
        store.plugs.prune(plug, currentBackendKeys)
    }

    /**
     * Deletes the bookkeeping of every plug not in [keep], for destinations the app no longer
     * remembers; returns the plugs it deleted. Coming back to one later starts it afresh.
     */
    suspend fun forgetAllBut(keep: Set<PlugId>): Set<PlugId> = serialized { store.forgetAllBut(keep) }

    override fun close() = store.close()

    /**
     * Merges under the lock, ticking when something changed. Every plug but [from] gets its
     * watermark moved below the changed cells: a delta sends only cells above it, so a cell older
     * than a plug's watermark that arrived from elsewhere would never reach that plug.
     */
    private fun mergeLocked(batch: Batch, from: PlugId?): IngestResult {
        val result = ingest(batch, store::cell, clock)
        if (result is IngestResult.Merged && result.changes.isNotEmpty()) {
            store.write(result.changes)
            val oldest = result.changes.minOf { it.stamp.hlc }
            val below = if (oldest == Hlc.ZERO) null else Hlc.fromPacked(oldest.packed - 1)
            store.plugs.watermarkedPlugs().filter { it != from }.forEach { store.rewindWatermark(it, below) }
            ticks.update { it + 1 }
        }
        return result
    }

    companion object {
        /** Opens the replica with the device ID stored in the database, created on first open (decision 0058). */
        fun open(
            driver: SqlDriver,
            wallClock: Clock,
            random: Random = Random.Default,
            context: CoroutineContext = Dispatchers.Default,
        ): Replica {
            val store = LocalStore(driver)
            return Replica(store, store.deviceId { DeviceId.random(random) }, wallClock, context)
        }
    }

    private suspend fun <R> serialized(block: () -> R): R = withContext(context) {
        mutex.withLock { store.transaction(block) }
    }
}

/** Moves [plug]'s watermark back to [to] (none when `null`); never forward. */
private fun LocalStore.rewindWatermark(plug: PlugId, to: Hlc?) {
    val current = plugs.watermark(plug) ?: return
    when {
        to == null -> plugs.clearWatermark(plug)
        to < current -> plugs.setWatermark(plug, to)
    }
}
