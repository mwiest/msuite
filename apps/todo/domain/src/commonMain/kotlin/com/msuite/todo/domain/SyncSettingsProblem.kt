package com.msuite.todo.domain

/**
 * Whether the chosen method's settings need the user: something it needs is missing (S3 without
 * its secret, [hasS3Secret]) or the relay or bucket refused them. An unreachable backend is not a
 * settings problem; the status card reports it.
 */
fun syncSettingsProblem(backend: SyncBackend, status: SyncStatus, hasS3Secret: Boolean): Boolean {
    val incomplete = when (backend) {
        SyncBackend.None -> false
        is SyncBackend.Folder -> backend.uri.isBlank()
        is SyncBackend.Relay -> backend.url.isBlank()
        is SyncBackend.S3 -> !hasS3Secret || backend.bucket.isBlank()
    }
    return incomplete || status.refused != null || status.s3Refused != null
}
