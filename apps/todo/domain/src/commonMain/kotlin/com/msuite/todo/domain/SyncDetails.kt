package com.msuite.todo.domain

/** The chosen sync method's one line on the Sync screen: where it syncs. */
sealed interface SyncDetails {
    data object NotConfigured : SyncDetails

    data class Folder(val path: String) : SyncDetails

    data class Relay(val host: String) : SyncDetails

    data class S3(val bucket: String, val host: String) : SyncDetails
}

/** [backend]'s details, `null` with sync off; S3 without its secret ([hasS3Secret]) can't sync. */
fun syncDetails(backend: SyncBackend, hasS3Secret: Boolean): SyncDetails? = when (backend) {
    SyncBackend.None -> null

    is SyncBackend.Folder ->
        if (backend.uri.isBlank()) SyncDetails.NotConfigured else SyncDetails.Folder(folderPath(backend.uri))

    is SyncBackend.Relay ->
        if (backend.url.isBlank()) SyncDetails.NotConfigured else SyncDetails.Relay(host(backend.url))

    is SyncBackend.S3 ->
        if (!hasS3Secret || backend.bucket.isBlank()) {
            SyncDetails.NotConfigured
        } else {
            SyncDetails.S3(backend.bucket, host(backend.endpoint))
        }
}

/** A storage-access tree URI's folder (`…/tree/primary%3ASync%2Ftodo` → `Sync/todo`); anything else as it is. */
private fun folderPath(uri: String): String {
    val tree = uri.substringAfter("/tree/", missingDelimiterValue = "").substringBefore('/')
    if (tree.isEmpty()) return uri
    return percentDecode(tree).substringAfter(':')
}

private fun host(url: String): String = url.substringAfter("://").substringBefore('/')

private const val HEX = 16
private const val ESCAPE_LENGTH = 3

private fun percentDecode(text: String): String {
    val bytes = ArrayList<Byte>(text.length)
    var i = 0
    while (i < text.length) {
        val escaped = text.takeIf { it[i] == '%' }?.substring(i + 1, minOf(i + ESCAPE_LENGTH, text.length))
        val byte = escaped?.takeIf { it.length == 2 }?.toIntOrNull(HEX)
        if (byte != null) {
            bytes += byte.toByte()
            i += ESCAPE_LENGTH
        } else {
            bytes += text[i].toString().encodeToByteArray().asList()
            i++
        }
    }
    return bytes.toByteArray().decodeToString()
}
