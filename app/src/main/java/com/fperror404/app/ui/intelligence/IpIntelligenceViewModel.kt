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

data class IpIntelligenceUiState(
    val input: String = "",
    val isSaving: Boolean = false,
    val message: IpIntelligenceMessage? = null,
    val recentIpAssets: List<AssetReference> = emptyList(),
)

/**
 * M04.2 orchestration:
 * 1. Validate the IP literal locally (M02).
 * 2. Persist the IP before making a network request (M03).
 * 3. Enrich it through the HTTPS provider and persist optional metadata (M04.2).
 * A network failure never rolls back a valid local IP record.
 */
class IpIntelligenceViewModel(
    private val repository: IntelligenceRepository,
    private val ipGeolocationLookup: IpGeolocationLookup,
) : ViewModel() {
    private val input = MutableStateFlow("")
    private val isSaving = MutableStateFlow(false)
    private val message = MutableStateFlow<IpIntelligenceMessage?>(null)

    private val recentIpAssets = repository.observeAssets()
        .map { assets -> assets.filter { it.type == AssetType.IP_ADDRESS } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = emptyList(),
        )

    val uiState: StateFlow<IpIntelligenceUiState> = combine(
        input,
        isSaving,
        message,
        recentIpAssets,
    ) { currentInput, saving, currentMessage, assets ->
        IpIntelligenceUiState(
            input = currentInput,
            isSaving = saving,
            message = currentMessage,
            recentIpAssets = assets,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = IpIntelligenceUiState(),
    )

    fun onInputChanged(value: String) {
        input.value = value
        message.value = null
    }

    fun validateAndSave() {
        if (isSaving.value) return

        val value = input.value.trim()
        when (val result = IpAddressValidator.validate(value)) {
            is IpValidationResult.Invalid -> {
                message.value = IpIntelligenceMessage(
                    type = IpMessageType.ERROR,
                    title = "Invalid IP address",
                    body = validationErrorMessage(result.reason),
                )
                return
            }

            is IpValidationResult.Valid -> {
                isSaving.value = true
                message.value = null
                val canonicalValue = result.address.canonicalValue

                viewModelScope.launch {
                    var localRecordAvailable = false
                    try {
                        val existing = repository.findAsset(
                            type = AssetType.IP_ADDRESS,
                            normalizedValue = canonicalValue,
                        )

                        val asset = if (existing == null) {
                            AssetReference.ip(
                                id = UUID.randomUUID().toString(),
                                input = value,
                            ).also { repository.saveAsset(it) }
                        } else {
                            existing
                        }
                        localRecordAvailable = true

                        if (asset.ipLookupStatus == IpLookupStatus.SUCCESS) {
                            input.value = ""
                            message.value = IpIntelligenceMessage(
                                type = IpMessageType.INFO,
                                title = "Already Enriched",
                                body = "${asset.normalizedValue} already has saved network metadata.",
                            )
                            return@launch
                        }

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
                        input.value = ""

                        message.value = if (metadata != null) {
                            val provider = metadata.isp ?: "Unknown ISP"
                            val country = metadata.country ?: "Unknown country"
                            IpIntelligenceMessage(
                                type = IpMessageType.SUCCESS,
                                title = "Validated & Enriched",
                                body = "${asset.normalizedValue} was saved locally. $provider · $country.",
                            )
                        } else {
                            IpIntelligenceMessage(
                                type = IpMessageType.INFO,
                                title = "Saved Locally · Lookup Unavailable",
                                body = "${asset.normalizedValue} is safe in local history. Check the connection and submit this IP again to retry metadata lookup.",
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        message.value = if (localRecordAvailable) {
                            IpIntelligenceMessage(
                                type = IpMessageType.INFO,
                                title = "Saved Locally",
                                body = "The IP record is stored, but its lookup result could not be saved. Submit this IP again to retry.",
                            )
                        } else {
                            IpIntelligenceMessage(
                                type = IpMessageType.ERROR,
                                title = "Save failed",
                                body = "The local database could not save this IP. Try again.",
                            )
                        }
                    } finally {
                        isSaving.value = false
                    }
                }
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
