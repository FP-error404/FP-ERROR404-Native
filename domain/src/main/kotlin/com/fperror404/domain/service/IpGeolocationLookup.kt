package com.fperror404.domain.service

import com.fperror404.domain.model.IpGeolocation

/** Looks up approximate network/geolocation metadata for an already validated IP literal. */
interface IpGeolocationLookup {
    /** Throws when the provider is unreachable, rejects the IP, or returns an invalid response. */
    suspend fun lookup(ipAddress: String): IpGeolocation
}
