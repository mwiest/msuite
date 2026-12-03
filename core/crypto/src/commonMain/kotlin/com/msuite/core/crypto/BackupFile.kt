package com.msuite.core.crypto

/** What reading a backup file yielded (decision 0092). */
sealed interface BackupOpen {
    /** The root of generation [keyGen] and the manual [snapshot] (0066) it seals. */
    class Opened(val keyGen: Int, val root: ByteArray, val snapshot: ByteArray) : BackupOpen

    /** The password is wrong, or the file was changed: GCM can't tell which. */
    data object WrongPassword : BackupOpen

    /** Written by a newer format; nothing was derived. */
    data object TooNew : BackupOpen

    /** Not a backup this format wrote: too short, the wrong magic, or an absurd iteration count. */
    data object Unreadable : BackupOpen
}

/**
 * The password-protected backup (decision 0092): a cleartext header, the root sealed under
 * PBKDF2-HMAC-SHA-256 of the password, then the manual snapshot (0066) unchanged. The AAD is the
 * header plus the snapshot's SHA-256, so any changed byte fails the open.
 */
object BackupFile {
    /** OWASP's count for PBKDF2-HMAC-SHA-256; files carry their own, so it can rise (0092). */
    const val ITERATIONS = 600_000

    /** The shortest password [seal] accepts (0092). */
    const val MIN_PASSWORD_LENGTH = 10

    /** Above this a file is refused rather than run: a crafted count would hang the restore. */
    private const val MAX_ITERATIONS = 10_000_000

    private const val FORMAT = 1
    private val MAGIC = "MSBK".encodeToByteArray()
    private const val FORMAT_INDEX = 4
    private const val KEY_GEN_INDEX = FORMAT_INDEX + 1
    private const val ITERATIONS_INDEX = KEY_GEN_INDEX + INT_BYTES
    private const val SALT_INDEX = ITERATIONS_INDEX + INT_BYTES
    private const val HEADER_SIZE = SALT_INDEX + SECRET_SIZE
    private const val TAG_SIZE = 16
    private const val SNAPSHOT_INDEX = HEADER_SIZE + SECRET_SIZE + TAG_SIZE

    /** Whether [bytes] start like a backup rather than an old export (0066's format byte is 1). */
    fun isBackup(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC.size && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    /** Seals [root] of [keyGen] under [password] with a fresh salt, followed by [snapshot]. */
    suspend fun seal(
        keyGen: Int,
        root: ByteArray,
        password: String,
        snapshot: ByteArray,
        iterations: Int = ITERATIONS,
    ): ByteArray {
        require(password.length >= MIN_PASSWORD_LENGTH) { "the password takes $MIN_PASSWORD_LENGTH characters" }
        require(root.size == SECRET_SIZE) { "the root takes $SECRET_SIZE bytes, got ${root.size}" }
        require(iterations in 1..MAX_ITERATIONS) { "iterations out of range: $iterations" }
        val salt = randomSecret()
        val header = MAGIC + byteArrayOf(FORMAT.toByte()) + keyGen.toBigEndian() + iterations.toBigEndian() + salt
        val key = pbkdf2Sha256(password.encodeToByteArray(), salt, iterations)
        return header + AesGcm.seal(key, root, header + sha256(snapshot)) + snapshot
    }

    /** Opens [bytes] with [password]; a newer format is reported before any key derivation. */
    suspend fun open(bytes: ByteArray, password: String): BackupOpen = when {
        bytes.size < SNAPSHOT_INDEX || !isBackup(bytes) -> BackupOpen.Unreadable
        bytes[FORMAT_INDEX] > FORMAT -> BackupOpen.TooNew
        bytes[FORMAT_INDEX].toInt() != FORMAT -> BackupOpen.Unreadable
        bytes.intAt(ITERATIONS_INDEX) !in 1..MAX_ITERATIONS || bytes.intAt(KEY_GEN_INDEX) < 0 -> BackupOpen.Unreadable
        else -> unwrap(bytes, password)
    }

    private suspend fun unwrap(bytes: ByteArray, password: String): BackupOpen {
        val header = bytes.copyOfRange(0, HEADER_SIZE)
        val snapshot = bytes.copyOfRange(SNAPSHOT_INDEX, bytes.size)
        val salt = bytes.copyOfRange(SALT_INDEX, HEADER_SIZE)
        val key = pbkdf2Sha256(password.encodeToByteArray(), salt, bytes.intAt(ITERATIONS_INDEX))
        val root = AesGcm.open(key, bytes.copyOfRange(HEADER_SIZE, SNAPSHOT_INDEX), header + sha256(snapshot))
        return root?.let { BackupOpen.Opened(bytes.intAt(KEY_GEN_INDEX), it, snapshot) } ?: BackupOpen.WrongPassword
    }
}
