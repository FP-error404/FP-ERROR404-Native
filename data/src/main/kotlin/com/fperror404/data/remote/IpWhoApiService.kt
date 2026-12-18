package com.fperror404.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/** Retrofit contract for the HTTPS ipwho.is free endpoint. */
internal interface IpWhoApiService {
    @GET("{ipAddress}")
    suspend fun lookup(
        @Path(value = "ipAddress", encoded = true) ipAddress: String,
    ): Response<IpWhoResponse>
}

internal data class IpWhoResponse(
    val success: Boolean? = null,
    val message: String? = null,
    val country: String? = null,
    val city: String? = null,
    val connection: IpWhoConnection? = null,
    val timezone: IpWhoTimezone? = null,
)

internal data class IpWhoConnection(
    val isp: String? = null,
)

internal data class IpWhoTimezone(
    val id: String? = null,
)
