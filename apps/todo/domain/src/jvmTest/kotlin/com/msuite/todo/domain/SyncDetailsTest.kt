package com.msuite.todo.domain

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

private val bucket = SyncBackend.S3("https://s3.eu-central-1.amazonaws.com/", "eu-central-1", "tasks", "", "key")

class SyncDetailsTest : StringSpec({
    "sync off has no details" {
        syncDetails(SyncBackend.None, hasS3Secret = false) shouldBe null
    }

    "a folder shows its path from the picker" {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3ASync%2Ftodo"
        syncDetails(SyncBackend.Folder(uri), hasS3Secret = false) shouldBe SyncDetails.Folder("Sync/todo")
    }

    "a folder URI with a document part still shows the tree's path, decoded as UTF-8" {
        val uri = "content://p/tree/primary%3AAufgaben%20f%C3%BCr%20mich/document/primary%3AAufgaben"
        syncDetails(SyncBackend.Folder(uri), hasS3Secret = false) shouldBe SyncDetails.Folder("Aufgaben für mich")
    }

    "a folder that isn't a tree URI shows as it is" {
        syncDetails(SyncBackend.Folder("/home/me/sync"), hasS3Secret = false) shouldBe
            SyncDetails.Folder("/home/me/sync")
    }

    "a relay shows its host, port included" {
        syncDetails(SyncBackend.Relay("https://relay.example.com:8443/base"), hasS3Secret = false) shouldBe
            SyncDetails.Relay("relay.example.com:8443")
    }

    "a bucket shows its name and host" {
        syncDetails(bucket, hasS3Secret = true) shouldBe SyncDetails.S3("tasks", "s3.eu-central-1.amazonaws.com")
    }

    "a method missing what it needs is not configured" {
        listOf(
            syncDetails(SyncBackend.Folder(""), hasS3Secret = true),
            syncDetails(SyncBackend.Relay(""), hasS3Secret = true),
            syncDetails(bucket, hasS3Secret = false),
            syncDetails(bucket.copy(bucket = ""), hasS3Secret = true),
        ).forEach { it shouldBe SyncDetails.NotConfigured }
    }
})
