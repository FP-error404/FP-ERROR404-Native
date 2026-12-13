package com.fperror404.app.security

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.security.MessageDigest

/** SHA-256 result for a stream. The input stream is always closed by this function. */
internal data class Sha256DigestResult(
    val hexDigest: String,
    val bytesRead: Long,
)

/**
 * Hashes a stream incrementally so large files are never loaded fully into memory.
 * Call from Dispatchers.IO. Cancellation is checked between read operations.
 */
internal suspend fun calculateSha256(inputStream: InputStream): Sha256DigestResult {
    val coroutineContext = currentCoroutineContext()
    val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
    val buffer = ByteArray(BUFFER_SIZE_BYTES)
    var totalBytesRead = 0L

    inputStream.use { stream ->
        while (true) {
            coroutineContext.ensureActive()
            val bytesRead = stream.read(buffer)
            if (bytesRead < 0) break
            if (bytesRead == 0) continue

            digest.update(buffer, 0, bytesRead)
            totalBytesRead += bytesRead
        }
    }

    val output = StringBuilder(SHA_256_HEX_LENGTH)
    digest.digest().forEach { byte ->
        val value = byte.toInt() and BYTE_MASK
        output.append(HEX_DIGITS[value ushr 4])
        output.append(HEX_DIGITS[value and LOW_NIBBLE_MASK])
    }

    return Sha256DigestResult(
        hexDigest = output.toString(),
        bytesRead = totalBytesRead,
    )
}

private const val SHA_256_ALGORITHM = "SHA-256"
private const val BUFFER_SIZE_BYTES = 64 * 1024
private const val SHA_256_HEX_LENGTH = 64
private const val BYTE_MASK = 0xFF
private const val LOW_NIBBLE_MASK = 0x0F
private const val HEX_DIGITS = "0123456789abcdef"
