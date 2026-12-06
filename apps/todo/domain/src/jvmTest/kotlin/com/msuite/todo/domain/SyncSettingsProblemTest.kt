package com.msuite.todo.domain

import com.msuite.core.relay.RelayRefusal
import com.msuite.core.relay.RelayRefused
import com.msuite.core.s3.S3Refusal
import com.msuite.core.s3.S3Refused
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

private val bucket = SyncBackend.S3("https://s3.example", "auto", "tasks", "", "key")
private val fine = SyncStatus(lastSync = null, pendingChanges = 0)

class SyncSettingsProblemTest : StringSpec({
    "set-up methods have no settings problem, and neither has sync off" {
        listOf(
            SyncBackend.None,
            SyncBackend.Folder("content://folder"),
            SyncBackend.Relay("https://relay.example"),
            bucket,
        ).forEach { syncSettingsProblem(it, fine, hasS3Secret = true) shouldBe false }
    }

    "a method missing what it needs has a settings problem" {
        listOf(
            syncSettingsProblem(SyncBackend.Folder(""), fine, hasS3Secret = true),
            syncSettingsProblem(SyncBackend.Relay(""), fine, hasS3Secret = true),
            syncSettingsProblem(bucket, fine, hasS3Secret = false),
            syncSettingsProblem(bucket.copy(bucket = ""), fine, hasS3Secret = true),
        ).forEach { it shouldBe true }
    }

    "a refusal is a settings problem; an unreachable backend is not" {
        val relay = SyncBackend.Relay("https://relay.example")
        syncSettingsProblem(
            relay,
            fine.copy(failing = true, refused = RelayRefused(RelayRefusal.Unauthorized, status = 401)),
            hasS3Secret = true,
        ) shouldBe true
        syncSettingsProblem(
            bucket,
            fine.copy(failing = true, s3Refused = S3Refused(S3Refusal.BadCredentials, status = 403, code = null)),
            hasS3Secret = true,
        ) shouldBe true
        syncSettingsProblem(relay, fine.copy(failing = true), hasS3Secret = true) shouldBe false
    }
})
