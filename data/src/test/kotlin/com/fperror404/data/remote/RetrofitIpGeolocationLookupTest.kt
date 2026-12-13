package com.fperror404.data.remote

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

class RetrofitIpGeolocationLookupTest {
    @Test
    fun mapsCountryCityIspAndTimezone() = runBlocking {
        val api = StubApi(
            Response.success(
                IpWhoResponse(
                    success = true,
                    country = "United States",
                    city = "San Jose",
                    connection = IpWhoConnection(isp = "Google LLC"),
                    timezone = IpWhoTimezone(id = "America/Los_Angeles"),
                ),
            ),
        )

        val result = RetrofitIpGeolocationLookup.forTesting(api).lookup("8.8.8.8")

        assertEquals("United States", result.country)
        assertEquals("San Jose", result.city)
        assertEquals("Google LLC", result.isp)
        assertEquals("America/Los_Angeles", result.timezone)
        assertEquals("8.8.8.8", api.lastIp)
    }

    @Test
    fun providerRejectionBecomesAnIoFailure() {
        val api = StubApi(Response.success(IpWhoResponse(success = false, message = "Reserved range")))

        assertThrows(IOException::class.java) {
            runBlocking { RetrofitIpGeolocationLookup.forTesting(api).lookup("203.0.113.10") }
        }
    }

    @Test
    fun invalidIpIsRejectedBeforeAnyRequestIsMade() {
        val api = StubApi(Response.success(IpWhoResponse(success = true)))

        listOf("", "   ", "not-an-ip", "999.1.1.1", "example.com/path", "fe80::1%wlan0").forEach { input ->
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { RetrofitIpGeolocationLookup.forTesting(api).lookup(input) }
            }
        }
        assertEquals(null, api.lastIp)
    }

    @Test
    fun requestUsesTheCanonicalAddress() = runBlocking {
        val api = StubApi(Response.success(IpWhoResponse(success = true, country = "X")))

        RetrofitIpGeolocationLookup.forTesting(api).lookup("  2001:0DB8:0:0:0:0:0:1 ")

        assertEquals("2001:db8::1", api.lastIp)
    }

    private class StubApi(
        private val response: Response<IpWhoResponse>,
    ) : IpWhoApiService {
        var lastIp: String? = null

        override suspend fun lookup(ipAddress: String): Response<IpWhoResponse> {
            lastIp = ipAddress
            return response
        }
    }
}
