package com.msuite.todo.domain

import com.msuite.core.relay.RelayRefusal
import com.msuite.core.relay.RelayRefused
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val now = Instant.parse("2026-12-02T12:00:00Z")
private val folder = SyncBackend.Folder("content://folder")

private fun syncedAgo(ago: Duration) = SyncStatus(lastSync = now - ago, pendingChanges = 0)

class SettingsSummaryTest : StringSpec({
    "sync off reads as off, whatever the status says" {
        syncSummary(SyncBackend.None, syncedAgo(1.minutes), now) shouldBe SyncSummary.Off
    }

    "each backend names its method" {
        val status = SyncStatus(lastSync = null, pendingChanges = 0)
        syncSummary(folder, status, now) shouldBe SyncSummary.On(SyncMethod.Folder, SyncState.NotYet)
        syncSummary(SyncBackend.Relay("https://r"), status, now) shouldBe
            SyncSummary.On(SyncMethod.Relay, SyncState.NotYet)
        syncSummary(SyncBackend.S3("https://s3", "auto", "b", "", "key"), status, now) shouldBe
            SyncSummary.On(SyncMethod.S3, SyncState.NotYet)
    }

    "a failing, refused or seemingly empty backend needs attention, even after a sync" {
        listOf(
            syncedAgo(1.minutes).copy(failing = true),
            syncedAgo(1.minutes).copy(refused = RelayRefused(RelayRefusal.Forbidden, status = 403)),
            syncedAgo(1.minutes).copy(looksEmpty = true),
        ).forEach { syncSummary(folder, it, now) shouldBe SyncSummary.On(SyncMethod.Folder, SyncState.NeedsAttention) }
    }

    "the last sync reads as how long ago, rounded down" {
        mapOf(
            0.seconds to Elapsed.JustNow,
            59.seconds to Elapsed.JustNow,
            1.minutes to Elapsed.Minutes(1),
            59.minutes to Elapsed.Minutes(59),
            1.hours to Elapsed.Hours(1),
            23.hours + 59.minutes to Elapsed.Hours(23),
            1.days to Elapsed.Days(1),
            400.days to Elapsed.Days(400),
        ).forEach { (ago, elapsed) ->
            syncSummary(folder, syncedAgo(ago), now) shouldBe
                SyncSummary.On(SyncMethod.Folder, SyncState.Synced(elapsed))
        }
    }

    "a last sync in the future, from a clock set back, reads as just now" {
        elapsedSince(now + 5.minutes, now) shouldBe Elapsed.JustNow
    }
})
