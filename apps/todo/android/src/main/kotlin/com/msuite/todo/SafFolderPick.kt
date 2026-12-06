package com.msuite.todo

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import com.msuite.core.sync.suiteFolderIn
import com.msuite.todo.domain.FolderPick
import com.msuite.todo.domain.PickedFolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SAF-backed [FolderPick]: uses the system folder picker to let the user choose a sync folder.
 * The result is the suite folder: the picked one if it is that already, else `msuite/` inside it
 * ([suiteFolderIn]). Below it: `{appId}/{groupId}/{name}` (handled by FolderPlug).
 *
 * Takes persistable URI permissions so the folder remains accessible across app restarts.
 * Verified for Dropbox (docs/testing.md, two-device check): grants persist across process death
 * and device reboots; the fallback catch is only for providers that genuinely don't support
 * persistable permissions.
 */
class SafFolderPick(private val activity: ComponentActivity) : FolderPick {
    private var pendingPick: CompletableDeferred<String?>? = null

    private val openTree =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                // Take persistable permissions so we can access the folder after restart.
                // If a provider genuinely doesn't support this, we still return the URI so
                // the current session works; the folder will need re-picking after restart.
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                try {
                    activity.contentResolver.takePersistableUriPermission(uri, flags)
                } catch (e: SecurityException) {
                    android.util.Log.w("SafFolderPick", "Provider doesn't support persistable permissions", e)
                }
                pendingPick?.complete(uri.toString())
                pendingPick = null
            } else {
                pendingPick?.complete(null)
                pendingPick = null
            }
        }

    override suspend fun pick(): PickedFolder? {
        val deferred = CompletableDeferred<String?>()
        // Cancel any previous pending pick (user rotation while picker was open)
        pendingPick?.complete(null)
        pendingPick = deferred
        openTree.launch(null)
        val tree = deferred.await() ?: return null
        return withContext(Dispatchers.IO) { suiteFolder(Uri.parse(tree)) }
    }

    /** The picked tree, or a document URI inside it (so the tree's permission covers it); never a non-suite root. */
    private fun suiteFolder(tree: Uri): PickedFolder {
        val picked = DocumentFile.fromTreeUri(activity, tree) ?: return PickedFolder.Unusable
        val folders = picked.listFiles().filter { it.isDirectory }
        val inside = suiteFolderIn(picked.name, folders.mapNotNull { it.name })
        val folder = if (inside ==
            null
        ) {
            picked
        } else {
            folders.firstOrNull { it.name == inside } ?: picked.createDirectory(inside)
        }
        return folder?.let { PickedFolder.Folder(it.uri.toString()) } ?: PickedFolder.Unusable
    }
}
