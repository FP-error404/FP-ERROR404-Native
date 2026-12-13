package com.fperror404.data.remote

import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.ip.IpAddressValidator
import com.fperror404.domain.model.ip.IpValidationResult
import com.fperror404.domain.service.IpGeolocationLookup
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** HTTPS implementation backed by ipwho.is. Network failures are returned to the caller as exceptions. */
class RetrofitIpGeolocationLookup private constructor(
    private val api: IpWhoApiService,
) : IpGeolocationLookup {

    override suspend fun lookup(ipAddress: String): IpGeolocation {
        // Same validator as the domain layer, so this boundary never accepts input the domain rejects.
        val validated = when (val result = IpAddressValidator.validate(ipAddress)) {
            is IpValidationResult.Valid -> result.address
            is IpValidationResult.Invalid ->
                throw IllegalArgumentException("Not a valid IP address (${result.reason}).")
        }

        val response = api.lookup(validated.canonicalValue)
        if (!response.isSuccessful) {
            val message = when (response.code()) {
                429 -> "The IP lookup provider rate limit has been reached."
                in 500..599 -> "The IP lookup provider is temporarily unavailable."
                else -> "The IP lookup request failed with HTTP ${response.code()}."
            }
            throw IOException(message)
        }

        val body = response.body() ?: throw IOException("The IP lookup provider returned an empty response.")
        if (body.success != true) {
            throw IOException(body.message?.takeIf(String::isNotBlank) ?: "The provider could not locate this IP address.")
        }

        val metadata = IpGeolocation(
            country = body.country.cleanOrNull(),
            city = body.city.cleanOrNull(),
            isp = body.connection?.isp.cleanOrNull(),
            timezone = body.timezone?.id.cleanOrNull(),
        )
        return metadata
    }

    companion object {
        private const val BASE_URL = "https://ipwho.is/"

        /** Creates the production client with bounded network timeouts. */
        fun create(): RetrofitIpGeolocationLookup {
            val httpClient = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(httpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()

            return RetrofitIpGeolocationLookup(retrofit.create(IpWhoApiService::class.java))
        }

        internal fun forTesting(api: IpWhoApiService): RetrofitIpGeolocationLookup =
            RetrofitIpGeolocationLookup(api)
    }
}

private fun String?.cleanOrNull(): String? = this
    ?.trim()
    ?.takeIf(String::isNotEmpty)
