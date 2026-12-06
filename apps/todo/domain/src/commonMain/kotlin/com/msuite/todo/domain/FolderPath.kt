package com.msuite.todo.domain

/** A storage-access tree URI's folder (`…/tree/primary%3ASync%2Ftodo` → `Sync/todo`); anything else as it is. */
fun folderPath(uri: String): String {
    val tree = uri.substringAfter("/tree/", missingDelimiterValue = "").substringBefore('/')
    if (tree.isEmpty()) return uri
    return percentDecode(tree).substringAfter(':')
}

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
