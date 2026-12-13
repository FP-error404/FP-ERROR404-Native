package com.fperror404.app.prank

import java.security.MessageDigest
import java.util.Base64

/** Wire-level constants shared by the M13 server (HP B) and client (HP A). */
internal object M13Protocol {
    const val PORT = 8443
    const val HEADER_TOKEN = "X-M13-Token"
    const val MIN_TOKEN_LENGTH = 24

    /** TLS 1.2 is supported by every Android version this app targets (minSdk 26). */
    const val TLS_PROTOCOL = "TLSv1.2"
}

/**
 * Pairing code shown on HP B and typed/pasted on HP A: `<token>.<certificate pin>`.
 *
 * The token authorises commands. The pin is the full 32-byte SHA-256 digest of the server's
 * per-run self-signed certificate, so HP A only talks to the exact certificate HP B displayed.
 * The code travels out-of-band (copy/paste), not over the network.
 */
internal class M13PairingCode private constructor(
    val token: String,
    private val pin: String,
) {
    val code: String get() = "$token.$pin"

    fun matchesCertificate(certificateDer: ByteArray): Boolean =
        MessageDigest.isEqual(
            pin.toByteArray(Charsets.UTF_8),
            pinOf(certificateDer).toByteArray(Charsets.UTF_8),
        )

    companion object {
        private const val PIN_BYTES = 32
        private const val PIN_CHARS = 43 // 32 bytes in unpadded Base64URL
        private const val MAX_TOKEN_LENGTH = 128
        private val BASE64_URL = Regex("^[A-Za-z0-9_-]+$")

        fun create(token: String, certificateDer: ByteArray): M13PairingCode {
            require(token.length >= M13Protocol.MIN_TOKEN_LENGTH) { "Pairing token is too short." }
            require(BASE64_URL.matches(token)) { "Pairing token must be Base64URL." }
            return M13PairingCode(token, pinOf(certificateDer))
        }

        /** Returns null for anything that is not a well-formed pairing code. */
        fun parse(raw: String): M13PairingCode? {
            val value = raw.trim()
            val separator = value.lastIndexOf('.')
            if (separator <= 0 || separator == value.lastIndex) return null
            val token = value.substring(0, separator)
            val pin = value.substring(separator + 1)
            if (token.length !in M13Protocol.MIN_TOKEN_LENGTH..MAX_TOKEN_LENGTH) return null
            if (!BASE64_URL.matches(token)) return null
            if (pin.length != PIN_CHARS || !BASE64_URL.matches(pin)) return null
            return M13PairingCode(token, pin)
        }

        internal fun pinOf(certificateDer: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(certificateDer)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest.copyOf(PIN_BYTES))
        }
    }
}
