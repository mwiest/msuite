package com.msuite.todo.domain

/**
 * Picking a synced folder: the platform half of the folder plug (decision 0042). The shell
 * implements it with SAF's folder picker on Android; the UI calls [pick] to show the picker.
 * Returns the suite folder, or `null` if the user cancelled.
 */
interface FolderPick {
    suspend fun pick(): PickedFolder?
}

sealed interface PickedFolder {
    /** The suite folder's URI string. */
    data class Folder(val uri: String) : PickedFolder

    /** No suite folder could be had there: the `msuite` folder couldn't be created. */
    data object Unusable : PickedFolder
}
