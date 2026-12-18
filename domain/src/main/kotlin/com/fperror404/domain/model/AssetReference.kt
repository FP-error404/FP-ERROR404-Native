package com.fperror404.domain.model

import com.fperror404.domain.model.ip.IpAddressValidator
import com.fperror404.domain.model.ip.IpValidationResult
import java.time.Instant

/** The kind of asset represented by an [AssetReference]. */
enum class AssetType {
    IP_ADDRESS,
    DOMAIN,
    URL,
    ORGANIZATION,
    /** An installed Android app (M15 APK Intelligence), identified by its package name. */
    APPLICATION,
}

/**
 * Stable, platform-independent reference to an asset being investigated.
 *
 * IP assets are validated at construction time. [normalizedValue] for an IP
 * must be the canonical value produced by [IpAddressValidator]. Other asset
 * types receive only generic non-blank validation in M02.
 */
data class AssetReference(
    val id: String,
    val type: AssetType,
    val value: String,
    val normalizedValue: String,
    val ipGeolocation: IpGeolocation? = null,
    val ipLookupStatus: IpLookupStatus = IpLookupStatus.NOT_REQUESTED,
    val ipLookupAt: Instant? = null,
) {
    init {
        require(id.isNotBlank()) { "Asset id must not be blank." }
        require(value.isNotBlank()) { "Asset value must not be blank." }
        require(normalizedValue.isNotBlank()) {
            "Normalized asset value must not be blank."
        }

        if (type == AssetType.IP_ADDRESS) {
            val result = IpAddressValidator.validate(value)
            require(result is IpValidationResult.Valid) {
                "Invalid IP address asset: ${(result as? IpValidationResult.Invalid)?.reason}."
            }
            require(normalizedValue == result.address.canonicalValue) {
                "IP normalizedValue must use the canonical IP representation."
            }
        } else {
            require(ipGeolocation == null && ipLookupStatus == IpLookupStatus.NOT_REQUESTED && ipLookupAt == null) {
                "Only IP assets can contain geolocation metadata."
            }
        }

        when (ipLookupStatus) {
            IpLookupStatus.NOT_REQUESTED -> require(ipGeolocation == null && ipLookupAt == null) {
                "An unrequested IP lookup cannot contain metadata or a lookup timestamp."
            }
            IpLookupStatus.SUCCESS -> require(ipGeolocation != null && ipLookupAt != null) {
                "A successful IP lookup must contain metadata and a lookup timestamp."
            }
            IpLookupStatus.UNAVAILABLE -> require(ipGeolocation == null && ipLookupAt != null) {
                "An unavailable IP lookup must have a timestamp and no metadata."
            }
        }
    }

    companion object {
        /** Creates a validated IP asset and derives its canonical normalized value. */
        fun ip(id: String, input: String): AssetReference {
            val result = IpAddressValidator.validate(input)
            require(result is IpValidationResult.Valid) {
                "Invalid IP address: ${(result as? IpValidationResult.Invalid)?.reason}."
            }
            val address = result.address
            return AssetReference(
                id = id,
                type = AssetType.IP_ADDRESS,
                value = input,
                normalizedValue = address.canonicalValue,
            )
        }
    }
}
