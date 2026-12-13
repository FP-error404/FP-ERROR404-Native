package com.fperror404.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AssetReferenceTest {
    @Test
    fun `creates a valid domain asset reference`() {
        val asset = AssetReference(
            id = "asset-domain-001",
            type = AssetType.DOMAIN,
            value = "example.com",
            normalizedValue = "example.com",
        )
        assertEquals(AssetType.DOMAIN, asset.type)
    }

    @Test
    fun `creates a valid IP asset reference`() {
        val asset = AssetReference.ip("asset-ip-001", "192.0.2.10")
        assertEquals("192.0.2.10", asset.normalizedValue)
        assertEquals(AssetType.IP_ADDRESS, asset.type)
    }

    @Test
    fun `normalizes IPv6 through the factory`() {
        val asset = AssetReference.ip("asset-ip-002", "2001:0DB8:0000:0000:0000:0000:0000:0001")
        assertEquals("2001:db8::1", asset.normalizedValue)
    }


    @Test
    fun `requires metadata and timestamp for successful IP lookup`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference(
                id = "asset-ip-invalid-state",
                type = AssetType.IP_ADDRESS,
                value = "192.0.2.30",
                normalizedValue = "192.0.2.30",
                ipLookupStatus = IpLookupStatus.SUCCESS,
            )
        }
    }

    @Test
    fun `rejects invalid IP asset`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference.ip("asset-ip-003", "999.1.1.1")
        }
    }

    @Test
    fun `rejects non-canonical normalized IP`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference(
                id = "asset-ip-004",
                type = AssetType.IP_ADDRESS,
                value = "2001:db8::1",
                normalizedValue = "2001:0db8::1",
            )
        }
    }

    @Test
    fun `rejects blank asset id`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference(" ", AssetType.DOMAIN, "example.com", "example.com")
        }
    }

    @Test
    fun `rejects blank value`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference("asset-1", AssetType.DOMAIN, " ", "example.com")
        }
    }

    @Test
    fun `rejects blank normalized value`() {
        assertThrows(IllegalArgumentException::class.java) {
            AssetReference("asset-1", AssetType.DOMAIN, "example.com", "")
        }
    }
}
