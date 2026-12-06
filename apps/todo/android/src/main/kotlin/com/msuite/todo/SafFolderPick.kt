package com.msuite.todo

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import com.msuite.core.sync.suiteFolderIn
import com.msuite.todo.domain.FolderPick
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

    override suspend fun pick(): String? {
        val deferred = CompletableDeferred<String?>()
        // Cancel any previous pending pick (user rotation while picker was open)
        pendingPick?.complete(null)
        pendingPick = deferred
        openTree.launch(null)
        val tree = deferred.await() ?: return null
        return withContext(Dispatchers.IO) { suiteFolder(Uri.parse(tree)).toString() }
    }

    /** A document URI inside the picked tree, so the tree's permission covers it. */
    private fun suiteFolder(tree: Uri): Uri {
        val picked = DocumentFile.fromTreeUri(activity, tree) ?: return tree
        val folders = picked.listFiles().filter { it.isDirectory }
        val folder = suiteFolderIn(picked.name, folders.mapNotNull { it.name })?.let { inside ->
            folders.firstOrNull { it.name == inside } ?: picked.createDirectory(inside)
        }
        return folder?.uri ?: tree
    }
}
