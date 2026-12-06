package com.msuite.todo.domain

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class FolderPathTest : StringSpec({
    "a tree URI shows the folder's path" {
        folderPath("content://com.android.externalstorage.documents/tree/primary%3ASync%2Ftodo") shouldBe "Sync/todo"
    }

    "a folder inside the tree shows its own path, decoded as UTF-8" {
        folderPath("content://p/tree/primary%3AAufgaben/document/primary%3AAufgaben%2Fm%C3%BCsuite") shouldBe
            "Aufgaben/müsuite"
    }

    "anything that isn't a tree URI shows as it is" {
        folderPath("/home/me/sync") shouldBe "/home/me/sync"
    }
})
