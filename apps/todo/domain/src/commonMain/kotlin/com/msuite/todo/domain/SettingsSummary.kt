package com.msuite.todo.domain

import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

enum class SyncMethod { Folder, Relay, S3 }

/** How long ago something happened, coarse enough for a one-line summary. */
sealed interface Elapsed {
    data object JustNow : Elapsed

    data class Minutes(val count: Int) : Elapsed

    data class Hours(val count: Int) : Elapsed

    data class Days(val count: Int) : Elapsed
}

sealed interface SyncState {
    /** Failing, refused, or waiting for the user to confirm an empty backend. */
    data object NeedsAttention : SyncState

    /** On, but no sync has worked since the app started or the backend changed. */
    data object NotYet : SyncState

    data class Synced(val ago: Elapsed) : SyncState
}

/** The Sync row's one line on the settings list. */
sealed interface SyncSummary {
    data object Off : SyncSummary

    data class On(val method: SyncMethod, val state: SyncState) : SyncSummary
}

fun syncSummary(backend: SyncBackend, status: SyncStatus, now: Instant): SyncSummary {
    val method = when (backend) {
        SyncBackend.None -> return SyncSummary.Off
        is SyncBackend.Folder -> SyncMethod.Folder
        is SyncBackend.Relay -> SyncMethod.Relay
        is SyncBackend.S3 -> SyncMethod.S3
    }
    val troubled = status.failing || status.refused != null || status.s3Refused != null || status.looksEmpty
    val state = when {
        troubled -> SyncState.NeedsAttention
        status.lastSync == null -> SyncState.NotYet
        else -> SyncState.Synced(elapsedSince(status.lastSync, now))
    }
    return SyncSummary.On(method, state)
}

fun elapsedSince(then: Instant, now: Instant): Elapsed {
    val ago = now - then
    return when {
        ago < 1.minutes -> Elapsed.JustNow
        ago < 1.hours -> Elapsed.Minutes(ago.inWholeMinutes.toInt())
        ago < 1.days -> Elapsed.Hours(ago.inWholeHours.toInt())
        else -> Elapsed.Days(ago.inWholeDays.toInt())
    }
}
