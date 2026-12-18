package com.fperror404.app.ui.intelligence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.IpLookupStatus
import com.fperror404.domain.model.ip.IpAddressValidator
import com.fperror404.domain.model.ip.IpValidationError
import com.fperror404.domain.model.ip.IpValidationResult
import com.fperror404.domain.repository.IntelligenceRepository
import com.fperror404.domain.service.IpGeolocationLookup
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class IpMessageType {
    SUCCESS,
    INFO,
    ERROR,
}

data class IpIntelligenceMessage(
    val type: IpMessageType,
    val title: String,
    val body: String,
)

/** What the screen may claim about one saved IP. Never says "enriched" unless a lookup succeeded. */
enum class IpAssetStatus {
    /** Stored on this device only; nothing was sent anywhere. */
    LOCAL,

    /** A provider request for this IP is running right now. */
    LOOKUP_PENDING,

    /** The provider answered and the metadata is stored. */
    LOOKUP_SUCCESS,

    /** A lookup was attempted and failed; the IP is still safely stored locally. */
    LOOKUP_FAILED,
}

fun ipAssetStatus(asset: AssetReference, lookupInProgressAssetId: String?): IpAssetStatus = when {
    asset.id == lookupInProgressAssetId -> IpAssetStatus.LOOKUP_PENDING
    asset.ipLookupStatus == IpLookupStatus.SUCCESS -> IpAssetStatus.LOOKUP_SUCCESS
    asset.ipLookupStatus == IpLookupStatus.UNAVAILABLE -> IpAssetStatus.LOOKUP_FAILED
    else -> IpAssetStatus.LOCAL
}

data class IpIntelligenceUiState(
    val input: String = "",
    val isSaving: Boolean = false,
    /** Id of the asset whose provider lookup is running, if any. */
    val lookupInProgressAssetId: String? = null,
    /** Non-null while the "send this IP to ipwho.is?" confirmation is showing. */
    val pendingConsentAsset: AssetReference? = null,
    val message: IpIntelligenceMessage? = null,
    val recentIpAssets: List<AssetReference> = emptyList(),
)

/**
 * M04.2 orchestration, split into two explicit user actions:
 *
 * 1. [saveLocally] validates the IP literal (M02) and stores it in Room (M03). No network.
 * 2. [requestLookup] sends the stored IP to the third-party provider (`ipwho.is`). It only runs
 *    after the user taps LOOKUP and confirms the privacy notice (asked once per screen session).
 *
 * A lookup failure never rolls back the local record.
 */
class IpIntelligenceViewModel(
    private val repository: IntelligenceRepository,
    private val ipGeolocationLookup: IpGeolocationLookup,
) : ViewModel() {
    private data class FormState(
        val input: String = "",
        val isSaving: Boolean = false,
        val lookupInProgressAssetId: String? = null,
        val pendingConsentAsset: AssetReference? = null,
        val message: IpIntelligenceMessage? = null,
    )

    private val formState = MutableStateFlow(FormState())

    /** Session-level consent to send IPs to the provider; reset whenever this ViewModel is recreated. */
    private var lookupConsentGranted = false

    private val recentIpAssets = repository.observeAssets()
        .map { assets -> assets.filter { it.type == AssetType.IP_ADDRESS } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = emptyList(),
        )

    val uiState: StateFlow<IpIntelligenceUiState> = combine(
        formState,
        recentIpAssets,
    ) { current, assets ->
        IpIntelligenceUiState(
            input = current.input,
            isSaving = current.isSaving,
            lookupInProgressAssetId = current.lookupInProgressAssetId,
            pendingConsentAsset = current.pendingConsentAsset,
            message = current.message,
            recentIpAssets = assets,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = IpIntelligenceUiState(),
    )

    fun onInputChanged(value: String) {
        formState.update { it.copy(input = value, message = null) }
    }

    /** Validates and stores the IP on this device. Makes no network request. */
    fun saveLocally() {
        val current = formState.value
        if (current.isSaving) return

        val value = current.input.trim()
        when (val result = IpAddressValidator.validate(value)) {
            is IpValidationResult.Invalid -> {
                formState.update {
                    it.copy(
                        message = IpIntelligenceMessage(
                            type = IpMessageType.ERROR,
                            title = "Invalid IP address",
                            body = validationErrorMessage(result.reason),
                        ),
                    )
                }
            }

            is IpValidationResult.Valid -> {
                formState.update { it.copy(isSaving = true, message = null) }
                val canonicalValue = result.address.canonicalValue

                viewModelScope.launch {
                    try {
                        val existing = repository.findAsset(
                            type = AssetType.IP_ADDRESS,
                            normalizedValue = canonicalValue,
                        )
                        val feedback = if (existing == null) {
                            repository.saveAsset(
                                AssetReference.ip(
                                    id = UUID.randomUUID().toString(),
                                    input = value,
                                ),
                            )
                            IpIntelligenceMessage(
                                type = IpMessageType.SUCCESS,
                                title = "Saved Locally",
                                body = "$canonicalValue is stored on this device. Nothing was sent over the network. " +
                                    "Tap LOOKUP on its card if you want provider metadata.",
                            )
                        } else {
                            IpIntelligenceMessage(
                                type = IpMessageType.INFO,
                                title = "Already Saved",
                                body = "$canonicalValue is already in your local history.",
                            )
                        }
                        formState.update { it.copy(input = "", message = feedback) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        formState.update {
                            it.copy(
                                message = IpIntelligenceMessage(
                                    type = IpMessageType.ERROR,
                                    title = "Save failed",
                                    body = "The local database could not save this IP. Try again.",
                                ),
                            )
                        }
                    } finally {
                        formState.update { it.copy(isSaving = false) }
                    }
                }
            }
        }
    }

    /**
     * Starts a provider lookup for an already saved IP. The first lookup of a session first shows
     * the privacy confirmation; nothing is sent until [confirmLookupConsent] is called.
     */
    fun requestLookup(asset: AssetReference) {
        if (formState.value.lookupInProgressAssetId != null) return
        if (asset.ipLookupStatus == IpLookupStatus.SUCCESS) return

        if (lookupConsentGranted) {
            runLookup(asset)
        } else {
            formState.update { it.copy(pendingConsentAsset = asset) }
        }
    }

    fun confirmLookupConsent() {
        val asset = formState.value.pendingConsentAsset ?: return
        lookupConsentGranted = true
        formState.update { it.copy(pendingConsentAsset = null) }
        runLookup(asset)
    }

    fun dismissLookupConsent() {
        formState.update { it.copy(pendingConsentAsset = null) }
    }

    private fun runLookup(asset: AssetReference) {
        if (formState.value.lookupInProgressAssetId != null) return
        formState.update { it.copy(lookupInProgressAssetId = asset.id, message = null) }

        viewModelScope.launch {
            try {
                // Lookup failure is intentionally isolated from local persistence.
                val metadata = try {
                    ipGeolocationLookup.lookup(asset.normalizedValue)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }

                repository.updateIpGeolocation(
                    assetId = asset.id,
                    metadata = metadata,
                    checkedAt = Instant.now(),
                )

                val feedback = if (metadata != null) {
                    val provider = metadata.isp ?: "Unknown ISP"
                    val country = metadata.country ?: "Unknown country"
                    IpIntelligenceMessage(
                        type = IpMessageType.SUCCESS,
                        title = "Lookup Complete",
                        body = "${asset.normalizedValue}: $provider · $country (via ipwho.is).",
                    )
                } else {
                    IpIntelligenceMessage(
                        type = IpMessageType.INFO,
                        title = "Lookup Failed",
                        body = "${asset.normalizedValue} is still saved locally. Check the connection and tap RETRY.",
                    )
                }
                formState.update { it.copy(message = feedback) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                formState.update {
                    it.copy(
                        message = IpIntelligenceMessage(
                            type = IpMessageType.ERROR,
                            title = "Lookup result not saved",
                            body = "The provider was contacted, but the result could not be stored locally. Try again.",
                        ),
                    )
                }
            } finally {
                formState.update { it.copy(lookupInProgressAssetId = null) }
            }
        }
    }

    private fun validationErrorMessage(reason: IpValidationError): String = when (reason) {
        IpValidationError.EMPTY_INPUT -> "Enter an IPv4 or IPv6 address first."
        IpValidationError.INVALID_IPV4_FORMAT -> "IPv4 must contain exactly four decimal octets."
        IpValidationError.IPV4_OCTET_OUT_OF_RANGE -> "Each IPv4 octet must be between 0 and 255."
        IpValidationError.IPV4_LEADING_ZERO -> "IPv4 octets cannot contain leading zeroes."
        IpValidationError.INVALID_IPV6_FORMAT -> "The IPv6 address format is invalid."
        IpValidationError.IPV6_TOO_FEW_GROUPS -> "The uncompressed IPv6 address must contain eight groups."
        IpValidationError.IPV6_TOO_MANY_GROUPS -> "The IPv6 address contains too many groups."
        IpValidationError.IPV6_MULTIPLE_COMPRESSION_MARKERS -> "IPv6 can contain only one '::' compression marker."
        IpValidationError.IPV6_INVALID_COMPRESSION -> "The IPv6 compression marker must replace at least one group."
        IpValidationError.IPV6_ZONE_IDENTIFIER_NOT_SUPPORTED -> "IPv6 zone identifiers are not supported in this field."
    }

    class Factory(
        private val repository: IntelligenceRepository,
        private val ipGeolocationLookup: IpGeolocationLookup,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(IpIntelligenceViewModel::class.java)) {
                return IpIntelligenceViewModel(repository, ipGeolocationLookup) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
