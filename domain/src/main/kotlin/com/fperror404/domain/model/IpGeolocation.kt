package com.fperror404.domain.model

/** Geo/network metadata returned by an external IP intelligence provider. */
data class IpGeolocation(
    val country: String? = null,
    val city: String? = null,
    val isp: String? = null,
    val timezone: String? = null,
) {
    init {
        require(listOf(country, city, isp, timezone).any { !it.isNullOrBlank() }) {
            "At least one IP geolocation field must be available."
        }
    }
}

/** Persisted state of the optional external lookup for an IP asset. */
enum class IpLookupStatus {
    NOT_REQUESTED,
    SUCCESS,
    UNAVAILABLE,
}
