package com.fperror404.app.traffic

/**
 * Decides whether a datagram read from an upstream resolver is a plausible answer to a specific
 * query before [TrafficShieldVpnService] writes it back into the tunnel. A blind off-path sender
 * would have to guess the 16-bit transaction ID *and* repeat the exact question section.
 */
internal object DnsResponseValidator {
    private const val HEADER_BYTES = 12
    private const val QR_BIT = 0x80
    private const val MAX_LABEL_BYTES = 63

    fun isMatchingResponse(query: ByteArray, response: ByteArray): Boolean {
        if (query.size < HEADER_BYTES || response.size < HEADER_BYTES) return false
        // Transaction ID.
        if (query[0] != response[0] || query[1] != response[1]) return false
        // QR bit: this must be a response, not another query.
        if ((response[2].toInt() and QR_BIT) == 0) return false
        // Same number of questions.
        if (query[4] != response[4] || query[5] != response[5]) return false

        val questionCount = ((query[4].toInt() and 0xFF) shl 8) or (query[5].toInt() and 0xFF)
        if (questionCount == 0) return true
        val queryEnd = questionSectionEnd(query, questionCount) ?: return false
        val responseEnd = questionSectionEnd(response, questionCount) ?: return false
        if (queryEnd != responseEnd) return false
        for (index in HEADER_BYTES until queryEnd) {
            if (asciiLower(query[index]) != asciiLower(response[index])) return false
        }
        return true
    }

    /**
     * Offset just past the question section, or null if it is malformed or uses name compression
     * (which a question section never legitimately needs).
     */
    private fun questionSectionEnd(message: ByteArray, questionCount: Int): Int? {
        var offset = HEADER_BYTES
        repeat(questionCount) {
            while (true) {
                if (offset >= message.size) return null
                val length = message[offset].toInt() and 0xFF
                if (length == 0) {
                    offset += 1
                    break
                }
                if (length > MAX_LABEL_BYTES) return null // compression pointer or reserved bits
                offset += 1 + length
            }
            offset += 4 // QTYPE + QCLASS
            if (offset > message.size) return null
        }
        return offset
    }

    private fun asciiLower(value: Byte): Int {
        val unsigned = value.toInt() and 0xFF
        return if (unsigned in 0x41..0x5A) unsigned + 0x20 else unsigned
    }
}
