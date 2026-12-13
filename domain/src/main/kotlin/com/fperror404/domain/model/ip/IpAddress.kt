package com.fperror404.domain.model.ip

/** IP address family supported by the domain validator. */
enum class IpAddressFamily {
    IPV4,
    IPV6,
}

/**
 * Parsed IP address. The canonical representation follows conventional
 * dotted-decimal IPv4 and RFC 5952-style lowercase/compressed IPv6 formatting.
 *
 * Instances can only be created by the validator. Bytes are unsigned values
 * in the range 0..255 and are returned as a defensive copy.
 */
class IpAddress internal constructor(
    val family: IpAddressFamily,
    val canonicalValue: String,
    addressBytes: List<Int>,
) {
    private val storedBytes = addressBytes.toList()

    val addressBytes: List<Int>
        get() = storedBytes.toList()

    init {
        require(canonicalValue.isNotBlank())
        require(storedBytes.all { it in 0..255 })
        require(
            (family == IpAddressFamily.IPV4 && storedBytes.size == 4) ||
                (family == IpAddressFamily.IPV6 && storedBytes.size == 16),
        )
    }

    override fun equals(other: Any?): Boolean =
        other is IpAddress &&
            family == other.family &&
            canonicalValue == other.canonicalValue

    override fun hashCode(): Int = 31 * family.hashCode() + canonicalValue.hashCode()

    override fun toString(): String = canonicalValue
}
