package com.fperror404.app.security

import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class Sha256StreamHasherTest {
    @Test
    fun calculatesKnownSha256DigestAndByteCount() = runBlocking {
        val input = ByteArrayInputStream("hello world".toByteArray())

        val result = calculateSha256(input)

        assertEquals(
            "b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9",
            result.hexDigest,
        )
        assertEquals(11L, result.bytesRead)
    }

    @Test
    fun calculatesEmptyFileDigest() = runBlocking {
        val result = calculateSha256(ByteArrayInputStream(byteArrayOf()))

        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            result.hexDigest,
        )
        assertEquals(0L, result.bytesRead)
    }
}
