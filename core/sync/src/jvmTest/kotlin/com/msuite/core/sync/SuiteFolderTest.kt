package com.msuite.core.sync

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class SuiteFolderTest : StringSpec({
    "a folder named msuite is the suite folder, whatever its case" {
        suiteFolderIn("msuite", emptyList()) shouldBe null
        suiteFolderIn("MSuite", listOf("photos")) shouldBe null
    }

    "a folder that already holds an app's folder is the suite folder, so earlier setups keep working" {
        suiteFolderIn("Sync", listOf("todo", "notes.txt")) shouldBe null
        suiteFolderIn("Shared", listOf("common")) shouldBe null
    }

    "any other folder gets an msuite folder inside" {
        suiteFolderIn("Dropbox", listOf("Photos", "msuite")) shouldBe SUITE_FOLDER
        suiteFolderIn("Sync", emptyList()) shouldBe SUITE_FOLDER
        suiteFolderIn(null, emptyList()) shouldBe SUITE_FOLDER
    }
})
