package com.fperror404.data.remote

import com.google.gson.annotations.SerializedName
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
    @SerializedName("success") val success: Boolean? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("connection") val connection: IpWhoConnection? = null,
    @SerializedName("timezone") val timezone: IpWhoTimezone? = null,
)

internal data class IpWhoConnection(
    @SerializedName("isp") val isp: String? = null,
)

internal data class IpWhoTimezone(
    @SerializedName("id") val id: String? = null,
)
