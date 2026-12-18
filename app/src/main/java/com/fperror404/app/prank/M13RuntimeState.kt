package com.fperror404.app.prank

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PrankFlags(
    val flashlight: Boolean = false,
    val disco: Boolean = false,
    val sound: Boolean = false,
    val strobe: Boolean = false,
    val fakeLock: Boolean = false,
)

/** In-process state shared by the foreground service and the Compose UI. */
object M13RuntimeState {
    private val _serverRunning = MutableStateFlow(false)
    val serverRunning = _serverRunning.asStateFlow()

    private val _serverAddress = MutableStateFlow("")
    val serverAddress = _serverAddress.asStateFlow()

    /** `<token>.<certificate pin>` shown on HP B and entered on HP A. */
    private val _pairingCode = MutableStateFlow("")
    val pairingCode = _pairingCode.asStateFlow()

    private val _serverMessage = MutableStateFlow("Server belum aktif")
    val serverMessage = _serverMessage.asStateFlow()

    private val _flags = MutableStateFlow(PrankFlags())
    val flags = _flags.asStateFlow()

    internal fun serverStarted(address: String, pairingCode: String) {
        _serverAddress.value = address
        _pairingCode.value = pairingCode
        _serverMessage.value = "Server aktif · heartbeat wajib setiap 2 detik"
        _serverRunning.value = true
    }

    internal fun serverStopped(message: String = "Server berhenti") {
        _serverRunning.value = false
        _serverAddress.value = ""
        _pairingCode.value = ""
        _serverMessage.value = message
        _flags.value = PrankFlags()
    }

    internal fun setMessage(message: String) {
        _serverMessage.value = message
    }

    internal fun setFlags(flags: PrankFlags) {
        _flags.value = flags
    }

    fun dismissFakeLock() {
        _flags.value = _flags.value.copy(fakeLock = false)
    }
}
