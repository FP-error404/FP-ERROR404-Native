package com.fperror404.domain.model.ip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpAddressValidatorTest {
    @Test
    fun `accepts IPv4 boundaries and canonical decimal notation`() {
        assertValid("0.0.0.0", "0.0.0.0", IpAddressFamily.IPV4)
        assertValid("255.255.255.255", "255.255.255.255", IpAddressFamily.IPV4)
        assertValid("192.0.2.10", "192.0.2.10", IpAddressFamily.IPV4)
    }

    @Test
    fun `trims only surrounding whitespace`() {
        assertValid("  192.0.2.1\n", "192.0.2.1", IpAddressFamily.IPV4)
    }

    @Test
    fun `rejects null and blank input`() {
        assertInvalid(null, IpValidationError.EMPTY_INPUT)
        assertInvalid("", IpValidationError.EMPTY_INPUT)
        assertInvalid("   ", IpValidationError.EMPTY_INPUT)
    }

    @Test
    fun `rejects IPv4 with wrong number of octets`() {
        assertInvalid("192.0.2", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid("192.0.2.1.5", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid("192..2.1", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid(".192.0.2.1", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid("192.0.2.1.", IpValidationError.INVALID_IPV4_FORMAT)
    }

    @Test
    fun `rejects IPv4 octets above 255`() {
        assertInvalid("256.0.0.1", IpValidationError.IPV4_OCTET_OUT_OF_RANGE)
        assertInvalid("192.999.2.1", IpValidationError.IPV4_OCTET_OUT_OF_RANGE)
    }

    @Test
    fun `rejects negative signed and non-decimal IPv4 octets`() {
        assertInvalid("-1.0.0.1", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid("+1.0.0.1", IpValidationError.INVALID_IPV4_FORMAT)
        assertInvalid("0xC0.0.2.1", IpValidationError.INVALID_IPV4_FORMAT)
    }

    @Test
    fun `rejects extremely long IPv4 octets without integer overflow`() {
        assertInvalid(
            "999999999999999999999999999999999999.0.0.1",
            IpValidationError.IPV4_OCTET_OUT_OF_RANGE,
        )
    }

    @Test
    fun `rejects IPv4 leading zeroes`() {
        assertInvalid("192.000.2.1", IpValidationError.IPV4_LEADING_ZERO)
        assertInvalid("010.0.0.1", IpValidationError.IPV4_LEADING_ZERO)
    }

    @Test
    fun `accepts full IPv6 and canonicalizes hexadecimal case`() {
        assertValid(
            "2001:0DB8:0000:0000:0000:0000:0000:0001",
            "2001:db8::1",
            IpAddressFamily.IPV6,
        )
    }

    @Test
    fun `accepts compressed IPv6 forms`() {
        assertValid("::", "::", IpAddressFamily.IPV6)
        assertValid("::1", "::1", IpAddressFamily.IPV6)
        assertValid("2001:db8::", "2001:db8::", IpAddressFamily.IPV6)
        assertValid("2001:db8::1", "2001:db8::1", IpAddressFamily.IPV6)
    }

    @Test
    fun `uses the leftmost longest zero run when canonicalizing`() {
        assertValid(
            "2001:0:0:1:0:0:1:1",
            "2001::1:0:0:1:1",
            IpAddressFamily.IPV6,
        )
    }

    @Test
    fun `does not compress a single zero group`() {
        assertValid(
            "2001:db8:0:1:2:3:4:5",
            "2001:db8:0:1:2:3:4:5",
            IpAddressFamily.IPV6,
        )
    }

    @Test
    fun `accepts embedded IPv4 tail`() {
        assertValid("::ffff:192.0.2.1", "::ffff:c000:201", IpAddressFamily.IPV6)
    }

    @Test
    fun `rejects malformed embedded IPv4 tail`() {
        assertInvalid("::ffff:192.0.2.999", IpValidationError.IPV4_OCTET_OUT_OF_RANGE)
        assertInvalid("::ffff:192.0.2", IpValidationError.INVALID_IPV4_FORMAT)
    }

    @Test
    fun `rejects IPv6 with too few or too many groups`() {
        assertInvalid("1:2:3:4:5:6:7", IpValidationError.IPV6_TOO_FEW_GROUPS)
        assertInvalid("1:2:3:4:5:6:7:8:9", IpValidationError.IPV6_TOO_MANY_GROUPS)
    }

    @Test
    fun `rejects compression that does not replace a group`() {
        assertInvalid(
            "1:2:3:4:5:6:7:8::",
            IpValidationError.IPV6_INVALID_COMPRESSION,
        )
    }

    @Test
    fun `rejects too many groups even when compression is present`() {
        assertInvalid(
            "1:2:3:4:5:6:7:8:9::",
            IpValidationError.IPV6_TOO_MANY_GROUPS,
        )
    }

    @Test
    fun `rejects multiple compression markers`() {
        assertInvalid("1::2::3", IpValidationError.IPV6_MULTIPLE_COMPRESSION_MARKERS)
    }

    @Test
    fun `rejects malformed colon separators`() {
        assertInvalid("1:2:3:", IpValidationError.INVALID_IPV6_FORMAT)
        assertInvalid(":1:2:3", IpValidationError.INVALID_IPV6_FORMAT)
        assertInvalid("1:::2", IpValidationError.IPV6_MULTIPLE_COMPRESSION_MARKERS)
        assertInvalid("1::2:", IpValidationError.INVALID_IPV6_FORMAT)
    }

    @Test
    fun `rejects invalid IPv6 group characters and lengths`() {
        assertInvalid("gggg:0:0:0:0:0:0:1", IpValidationError.INVALID_IPV6_FORMAT)
        assertInvalid("10000:0:0:0:0:0:0:1", IpValidationError.INVALID_IPV6_FORMAT)
    }

    @Test
    fun `rejects zone identifiers and bracketed URL literals`() {
        assertInvalid("fe80::1%wlan0", IpValidationError.IPV6_ZONE_IDENTIFIER_NOT_SUPPORTED)
        assertInvalid("[2001:db8::1]", IpValidationError.INVALID_IPV6_FORMAT)
    }

    @Test
    fun `returns unsigned address bytes`() {
        val result = IpAddressValidator.validate("255.128.0.1") as IpValidationResult.Valid
        assertEquals(listOf(255, 128, 0, 1), result.address.addressBytes)
    }

    @Test
    fun `isValid agrees with validate result`() {
        assertTrue(IpAddressValidator.isValid("127.0.0.1"))
        assertFalse(IpAddressValidator.isValid("127.0.0.999"))
    }

    private fun assertValid(
        input: String,
        canonical: String,
        family: IpAddressFamily,
    ) {
        val result = IpAddressValidator.validate(input)
        assertTrue("Expected valid input '$input', got $result", result is IpValidationResult.Valid)
        val address = (result as IpValidationResult.Valid).address
        assertEquals(canonical, address.canonicalValue)
        assertEquals(family, address.family)
        assertEquals(if (family == IpAddressFamily.IPV4) 4 else 16, address.addressBytes.size)
    }

    private fun assertInvalid(input: String?, expected: IpValidationError) {
        val result = IpAddressValidator.validate(input)
        assertTrue("Expected '$input' to be invalid, got $result", result is IpValidationResult.Invalid)
        assertEquals(expected, (result as IpValidationResult.Invalid).reason)
    }
}
