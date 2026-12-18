package com.fperror404.domain.model.ip

/** Machine-readable reasons why an IP input was rejected. */
enum class IpValidationError {
    EMPTY_INPUT,
    INVALID_IPV4_FORMAT,
    IPV4_OCTET_OUT_OF_RANGE,
    IPV4_LEADING_ZERO,
    INVALID_IPV6_FORMAT,
    IPV6_TOO_FEW_GROUPS,
    IPV6_TOO_MANY_GROUPS,
    IPV6_MULTIPLE_COMPRESSION_MARKERS,
    IPV6_INVALID_COMPRESSION,
    IPV6_ZONE_IDENTIFIER_NOT_SUPPORTED,
}

sealed class IpValidationResult {
    data class Valid(val address: IpAddress) : IpValidationResult()
    data class Invalid(val reason: IpValidationError) : IpValidationResult()
}

/**
 * Strict, DNS-free IP parser implemented using Kotlin/JVM primitives only.
 *
 * Rules:
 * - Leading/trailing whitespace is trimmed.
 * - IPv4 must contain exactly four decimal octets in 0..255.
 * - IPv4 octets with leading zeroes are rejected (except the value "0").
 * - IPv6 accepts compressed and uncompressed forms, uppercase hex, and an
 *   embedded IPv4 tail.
 * - IPv6 zone identifiers (for example "%wlan0") and URL brackets are not
 *   accepted; callers must pass a bare address literal.
 */
object IpAddressValidator {
    fun validate(input: String?): IpValidationResult {
        if (input == null) return invalid(IpValidationError.EMPTY_INPUT)

        val value = input.trim()
        if (value.isEmpty()) return invalid(IpValidationError.EMPTY_INPUT)
        if ('%' in value) {
            return invalid(IpValidationError.IPV6_ZONE_IDENTIFIER_NOT_SUPPORTED)
        }

        return if (':' in value) {
            parseIpv6(value)
        } else {
            when (val ipv4 = parseIpv4(value)) {
                is Ipv4Parse.Valid -> IpValidationResult.Valid(
                    IpAddress(
                        family = IpAddressFamily.IPV4,
                        canonicalValue = ipv4.octets.joinToString("."),
                        addressBytes = ipv4.octets,
                    ),
                )
                is Ipv4Parse.Invalid -> invalid(ipv4.reason)
            }
        }
    }

    fun isValid(input: String?): Boolean = validate(input) is IpValidationResult.Valid

    private fun parseIpv6(original: String): IpValidationResult {
        var value = original

        // IPv4-mapped and other IPv6 forms may carry a dotted-decimal tail.
        if ('.' in value) {
            val lastColon = value.lastIndexOf(':')
            if (lastColon < 0 || lastColon == value.lastIndex) {
                return invalid(IpValidationError.INVALID_IPV6_FORMAT)
            }
            val ipv4Tail = value.substring(lastColon + 1)
            val parsedTail = parseIpv4(ipv4Tail)
            if (parsedTail !is Ipv4Parse.Valid) {
                return invalid(
                    if (parsedTail is Ipv4Parse.Invalid) parsedTail.reason
                    else IpValidationError.INVALID_IPV6_FORMAT,
                )
            }
            val octets = parsedTail.octets
            val firstGroup = ((octets[0] shl 8) or octets[1]).toString(16)
            val secondGroup = ((octets[2] shl 8) or octets[3]).toString(16)
            value = value.substring(0, lastColon + 1) + firstGroup + ":" + secondGroup
        }

        val compressionIndex = value.indexOf("::")
        val hasCompression = compressionIndex >= 0

        if (hasCompression && compressionIndex != value.lastIndexOf("::")) {
            return invalid(IpValidationError.IPV6_MULTIPLE_COMPRESSION_MARKERS)
        }

        val groups: List<Int> = if (hasCompression) {
            val leftText = value.substring(0, compressionIndex)
            val rightText = value.substring(compressionIndex + 2)
            val left = parseIpv6Groups(leftText)
                ?: return invalid(IpValidationError.INVALID_IPV6_FORMAT)
            val right = parseIpv6Groups(rightText)
                ?: return invalid(IpValidationError.INVALID_IPV6_FORMAT)
            val explicitCount = left.size + right.size

            if (explicitCount > 8) {
                return invalid(IpValidationError.IPV6_TOO_MANY_GROUPS)
            }
            if (explicitCount == 8) {
                return invalid(IpValidationError.IPV6_INVALID_COMPRESSION)
            }
            left + List(8 - explicitCount) { 0 } + right
        } else {
            if (value.startsWith(':') || value.endsWith(':')) {
                return invalid(IpValidationError.INVALID_IPV6_FORMAT)
            }
            val explicit = parseIpv6Groups(value)
                ?: return invalid(IpValidationError.INVALID_IPV6_FORMAT)
            when {
                explicit.size < 8 -> return invalid(IpValidationError.IPV6_TOO_FEW_GROUPS)
                explicit.size > 8 -> return invalid(IpValidationError.IPV6_TOO_MANY_GROUPS)
                else -> explicit
            }
        }

        if (groups.size != 8) {
            return invalid(IpValidationError.INVALID_IPV6_FORMAT)
        }

        val canonical = canonicalizeIpv6(groups)
        val bytes = buildList(16) {
            groups.forEach { group ->
                add((group shr 8) and 0xFF)
                add(group and 0xFF)
            }
        }
        return IpValidationResult.Valid(
            IpAddress(
                family = IpAddressFamily.IPV6,
                canonicalValue = canonical,
                addressBytes = bytes,
            ),
        )
    }

    private fun parseIpv6Groups(section: String): List<Int>? {
        if (section.isEmpty()) return emptyList()
        if (section.startsWith(':') || section.endsWith(':')) return null

        val tokens = splitPreservingEmpty(section, ':')
        if (tokens.any { token -> token.isEmpty() || token.length > 4 }) return null

        val result = ArrayList<Int>(tokens.size)
        for (token in tokens) {
            var value = 0
            for (character in token) {
                val digit = hexDigit(character) ?: return null
                value = (value shl 4) or digit
            }
            result += value
        }
        return result
    }

    private fun canonicalizeIpv6(groups: List<Int>): String {
        var bestStart = -1
        var bestLength = 0
        var index = 0

        while (index < groups.size) {
            if (groups[index] != 0) {
                index++
                continue
            }

            val start = index
            while (index < groups.size && groups[index] == 0) index++
            val length = index - start
            // Strictly greater preserves the leftmost run when lengths tie.
            if (length >= 2 && length > bestLength) {
                bestStart = start
                bestLength = length
            }
        }

        val hexGroups = groups.map { it.toString(16) }
        if (bestStart < 0) return hexGroups.joinToString(":")

        val left = hexGroups.subList(0, bestStart).joinToString(":")
        val right = hexGroups.subList(bestStart + bestLength, hexGroups.size).joinToString(":")
        return left + "::" + right
    }

    private fun parseIpv4(value: String): Ipv4Parse {
        val octetStrings = splitPreservingEmpty(value, '.')
        if (octetStrings.size != 4 || octetStrings.any { it.isEmpty() }) {
            return Ipv4Parse.Invalid(IpValidationError.INVALID_IPV4_FORMAT)
        }

        val octets = ArrayList<Int>(4)
        for (part in octetStrings) {
            if (part.any { it !in '0'..'9' }) {
                return Ipv4Parse.Invalid(IpValidationError.INVALID_IPV4_FORMAT)
            }
            if (part.length > 1 && part[0] == '0') {
                return Ipv4Parse.Invalid(IpValidationError.IPV4_LEADING_ZERO)
            }

            var octet = 0
            for (character in part) {
                val digit = character - '0'
                // Check before multiplication to prevent integer overflow on long input.
                if (octet > (255 - digit) / 10) {
                    return Ipv4Parse.Invalid(IpValidationError.IPV4_OCTET_OUT_OF_RANGE)
                }
                octet = octet * 10 + digit
            }
            octets += octet
        }
        return Ipv4Parse.Valid(octets)
    }

    private fun hexDigit(character: Char): Int? = when (character) {
        in '0'..'9' -> character - '0'
        in 'a'..'f' -> character - 'a' + 10
        in 'A'..'F' -> character - 'A' + 10
        else -> null
    }

    private fun splitPreservingEmpty(value: String, delimiter: Char): List<String> {
        val parts = ArrayList<String>()
        var start = 0
        for (index in value.indices) {
            if (value[index] == delimiter) {
                parts += value.substring(start, index)
                start = index + 1
            }
        }
        parts += value.substring(start)
        return parts
    }

    private fun invalid(reason: IpValidationError) = IpValidationResult.Invalid(reason)

    private sealed class Ipv4Parse {
        data class Valid(val octets: List<Int>) : Ipv4Parse()
        data class Invalid(val reason: IpValidationError) : Ipv4Parse()
    }
}
