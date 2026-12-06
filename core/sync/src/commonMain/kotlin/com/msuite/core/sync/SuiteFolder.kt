package com.msuite.core.sync

/** The folder all msuite apps share; each app keeps its data in its own folder inside (`todo/`, `common/`). */
const val SUITE_FOLDER = "msuite"

/** Folder names an app of the suite writes into the suite folder; `common` holds suite-wide data. */
val SUITE_APP_FOLDERS = setOf("todo", "notes", "contacts", "calendar", "common")

/**
 * The folder to create or reuse inside a picked folder named [name] that holds [children], or `null`
 * when the picked folder already is the suite folder: named [SUITE_FOLDER], or holding an app's folder.
 */
fun suiteFolderIn(name: String?, children: Collection<String>): String? {
    val isSuiteFolder = name.equals(SUITE_FOLDER, ignoreCase = true) || children.any { it in SUITE_APP_FOLDERS }
    return if (isSuiteFolder) null else SUITE_FOLDER
}
