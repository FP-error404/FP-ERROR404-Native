package com.fperror404.app.traffic

import kotlinx.coroutines.isActive
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import com.fperror404.app.MainActivity
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A local VPN scoped to the device's own system DNS server IP addresses only: [Builder.addRoute]
 * is called just for those specific /32 addresses, so no other destination's traffic is ever
 * captured, and no other device's traffic can be, since VpnService only ever sees this phone's own
 * packets.
 *
 * `addRoute` works on whole IP addresses, not ports — Android's VpnService API has no way to route
 * "only port 53 of this IP". That means ANY traffic to the DNS server's IP is captured here, not
 * just DNS, which is why this service handles more than UDP/53:
 * - **UDP, port 53** — the actual DNS traffic this service exists for: check [DnsBlocklist], and
 *   either answer REFUSED locally or relay to the real upstream resolver and relay its answer back.
 *   An allowed query's bytes **do leave the device** over the network, exactly as they would
 *   without this service running — only a blocked query's bytes never leave.
 * - **UDP, any other port** — transparently relayed both ways with no inspection (e.g. DNS-over-
 *   HTTPS-over-UDP/QUIC to the same IP). Nothing is blocked here; this exists only so such traffic
 *   does not silently vanish into the tunnel.
 * - **TCP** — a new connection (SYN) gets an immediate RST back, so it fails fast and cleanly
 *   instead of hanging until the client's own timeout. This service does not proxy TCP (DoH/DoT
 *   over TCP to this same IP will not work while it is running); see the in-app EXPERIMENTAL
 *   notice and the README for this known limitation.
 * - **Anything else** (other protocols, IPv4 options, non-SYN TCP with no connection to answer) —
 *   dropped.
 *
 * IMPORTANT — not yet verified on a device or emulator: this file could not be built or run in the
 * development environment that produced it (no Android device/emulator access). [DnsPacketCodec],
 * [DnsQuestionReader], [IpPacketInspector], and [TcpResetBuilder] are unit-tested in isolation, but
 * the tun read/write loop below — the only genuinely Android-specific, untestable-without-a-device
 * part — has not been exercised. Test this on a real device before relying on it, and watch Logcat
 * for `TrafficShield` on first run.
 */
class TrafficShieldVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val blocklist = TrafficShieldPolicy.blocklist
    private var tunnel: ParcelFileDescriptor? = null
    private var loopJob: Job? = null

    /** Serialises writes into the tunnel now that relays complete on worker threads. */
    private val outputLock = Any()

    /** Bounds concurrent upstream relays; surplus UDP packets are dropped and the client retries. */
    private val relaySlots = Semaphore(MAX_CONCURRENT_RELAYS)

    /** Sockets currently waiting on an upstream reply, closed on stop so no relay outlives the tunnel. */
    private val activeRelaySockets: MutableSet<DatagramSocket> = ConcurrentHashMap.newKeySet<DatagramSocket>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel("Stopped by user")
                return START_NOT_STICKY
            }
            else -> {
                // Must come first: the system gives a service started with startForegroundService()
                // only a few seconds to call startForeground(), and a VPN has to outlive the screen.
                if (!promoteToForeground()) return START_NOT_STICKY
                startTunnel()
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopTunnel("System revoked VPN permission")
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTunnel() {
        if (tunnel != null) return
        try {
            val dnsServers = systemDnsServers()
            if (dnsServers.isEmpty()) {
                abortStart("No system DNS server found to protect.")
                return
            }

            val builder = Builder()
                .setSession("FP-ERROR404 Traffic Shield")
                .addAddress(TUNNEL_ADDRESS, 32)
            dnsServers.forEach { server -> builder.addRoute(server.hostAddress ?: return@forEach, 32) }
            val established = builder.establish()
            if (established == null) {
                abortStart("VPN permission was not granted.")
                return
            }
            tunnel = established
            TrafficShieldRuntimeState.started()
            loopJob = serviceScope.launch { runLoop(established) }
        } catch (error: Exception) {
            abortStart("Could not start: ${error.message ?: "unknown error"}")
        }
    }

    /** Start failed after the service was promoted: report it, drop the notification, stop. */
    private fun abortStart(message: String) {
        TrafficShieldRuntimeState.stopped(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Runs this service as a foreground service with an ongoing notification and a STOP action.
     * Android 14+ requires a declared type; a VPN app qualifies for `systemExempted`. Returns false
     * (after reporting the reason in the UI state) when the system refuses, so no tunnel is built
     * that the system could kill the moment the screen is left.
     */
    private fun promoteToForeground(): Boolean {
        createNotificationChannel()
        val notification = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (error: Exception) {
            TrafficShieldRuntimeState.stopped("Could not run in the foreground: ${error.message ?: "unknown error"}")
            stopSelf()
            false
        }
    }

    private fun buildNotification(): Notification {
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            Intent(this, TrafficShieldVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPendingIntent = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("M17 · Traffic Shield")
            .setContentText("Filtering this phone's DNS lookups (IPv4 only, experimental)")
            .setContentIntent(openPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "STOP VPN", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "M17 Traffic Shield",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shown while Traffic Shield is running, with a STOP VPN button"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun stopTunnel(message: String? = null) {
        loopJob?.cancel()
        loopJob = null
        activeRelaySockets.forEach { socket -> runCatching { socket.close() } }
        try {
            tunnel?.close()
        } catch (_: IOException) {
            // Already closed.
        }
        tunnel = null
        TrafficShieldRuntimeState.stopped(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Reads packets from the tunnel. Anything that needs the network (allowed DNS queries and other
     * UDP) is relayed on a child coroutine, so a slow or silent resolver can no longer stall the
     * packets queued behind it. Blocked-domain answers and TCP resets are local and stay inline.
     */
    private suspend fun runLoop(descriptor: ParcelFileDescriptor) = coroutineScope {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(PACKET_BUFFER_SIZE)

        try {
            while (true) {
                val length = try {
                    input.read(buffer)
                } catch (_: IOException) {
                    break // tunnel closed
                }
                if (length <= 0) continue

                val packet = IpPacketInspector.inspect(buffer, length) ?: continue
                when {
                    packet.protocol == IpPacketInspector.PROTOCOL_UDP && packet.destPort == DNS_PORT ->
                        handleDnsQuery(this, output, buffer, length, packet)

                    packet.protocol == IpPacketInspector.PROTOCOL_UDP ->
                        handleOtherUdp(this, output, buffer, length, packet)

                    packet.protocol == IpPacketInspector.PROTOCOL_TCP &&
                        (packet.tcpFlags and IpPacketInspector.TCP_FLAG_SYN) != 0 &&
                        (packet.tcpFlags and IpPacketInspector.TCP_FLAG_ACK) == 0 ->
                        handleTcpSyn(output, packet)

                    else -> Unit // non-SYN TCP and anything else: nothing this service can safely do
                }
            }
        } finally {
            // stopTunnel() cancels this job first, so still active means an unexpected exit.
            if (isActive) stopTunnel("Tunnel stopped unexpectedly")
        }
    }

    private fun handleDnsQuery(
        scope: CoroutineScope,
        output: FileOutputStream,
        buffer: ByteArray,
        length: Int,
        packet: InspectedPacket,
    ) {
        // Copied before any coroutine is launched: `buffer` is reused for the next packet.
        val dnsMessage = buffer.copyOfRange(packet.transportPayloadOffset, length)
        val domain = DnsQuestionReader.readQuestionName(dnsMessage)

        if (domain != null && blocklist.isBlocked(domain)) {
            TrafficShieldRuntimeState.recordQuery(domain, TrafficShieldQueryOutcome.BLOCKED)
            val refused = buildRefusedResponse(dnsMessage) ?: return
            writeUdpResponse(output, packet, refused)
            return
        }

        launchRelay(scope) {
            val response = relayUdpToUpstream(packet, dnsMessage) { candidate ->
                DnsResponseValidator.isMatchingResponse(dnsMessage, candidate)
            } ?: return@launchRelay
            if (domain != null) TrafficShieldRuntimeState.recordQuery(domain, TrafficShieldQueryOutcome.ALLOWED)
            writeUdpResponse(output, packet, response)
        }
    }

    /** No blocklist check, no payload inspection: relayed exactly as a normal network path would. */
    private fun handleOtherUdp(
        scope: CoroutineScope,
        output: FileOutputStream,
        buffer: ByteArray,
        length: Int,
        packet: InspectedPacket,
    ) {
        val payload = buffer.copyOfRange(packet.transportPayloadOffset, length)
        launchRelay(scope) {
            val response = relayUdpToUpstream(packet, payload, port = packet.destPort) ?: return@launchRelay
            writeUdpResponse(output, packet, response, sourcePort = packet.destPort)
        }
    }

    private fun handleTcpSyn(output: FileOutputStream, packet: InspectedPacket) {
        val reset = TcpResetBuilder.buildResetSegment(packet)
        val response = DnsPacketCodec.buildIpv4Packet(
            protocol = IpPacketInspector.PROTOCOL_TCP,
            sourceAddress = packet.destAddress,
            destAddress = packet.sourceAddress,
            transportSegment = reset,
        )
        writeToTunnel(output, response)
    }

    /**
     * Runs [work] on a worker, limited to [MAX_CONCURRENT_RELAYS] at once. When every slot is busy
     * the packet is dropped, which is ordinary UDP behaviour; resolvers and apps retry.
     */
    private fun launchRelay(scope: CoroutineScope, work: () -> Unit) {
        if (!relaySlots.tryAcquire()) return
        scope.launch {
            try {
                work()
            } catch (_: Exception) {
                // One failed relay must never cancel the read loop or its sibling relays.
            } finally {
                relaySlots.release()
            }
        }
    }

    /**
     * protect() excludes this socket from the tunnel, so the real query can actually reach the
     * network. The socket is connected to the resolver, so the kernel already discards datagrams
     * from any other source address/port; [accept] additionally lets the caller reject a datagram
     * from the right source that is not the answer (wrong DNS transaction ID, for example). Rejected
     * datagrams are ignored and the wait continues until the overall deadline.
     */
    private fun relayUdpToUpstream(
        packet: InspectedPacket,
        payload: ByteArray,
        port: Int = DNS_PORT,
        accept: (ByteArray) -> Boolean = { true },
    ): ByteArray? {
        val socket = try {
            DatagramSocket()
        } catch (_: IOException) {
            return null
        }
        activeRelaySockets.add(socket)
        return try {
            // protect() reports failure through its return value. If the socket could not be
            // excluded from the tunnel, the query would loop back into it, so fail explicitly.
            if (!protect(socket)) throw IOException("protect() refused the relay socket")
            socket.connect(InetAddress.getByAddress(packet.destAddress), port)
            socket.send(DatagramPacket(payload, payload.size))

            val deadline = SystemClock.elapsedRealtime() + UPSTREAM_TIMEOUT_MILLIS
            val receiveBuffer = ByteArray(PACKET_BUFFER_SIZE)
            var accepted: ByteArray? = null
            while (accepted == null) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                socket.soTimeout = remaining.toInt()
                val datagram = DatagramPacket(receiveBuffer, receiveBuffer.size)
                socket.receive(datagram)
                val data = receiveBuffer.copyOfRange(0, datagram.length)
                if (accept(data)) accepted = data
            }
            accepted
        } catch (_: IOException) {
            null
        } finally {
            activeRelaySockets.remove(socket)
            socket.close()
        }
    }

    private fun writeUdpResponse(
        output: FileOutputStream,
        request: InspectedPacket,
        payload: ByteArray,
        sourcePort: Int = DNS_PORT,
    ) {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(
            sourceAddress = request.destAddress,
            destAddress = request.sourceAddress,
            sourcePort = sourcePort,
            destPort = request.sourcePort,
            payload = payload,
        )
        writeToTunnel(output, packet)
    }

    private fun writeToTunnel(output: FileOutputStream, packet: ByteArray) {
        try {
            synchronized(outputLock) { output.write(packet) }
        } catch (_: IOException) {
            // Tunnel closed mid-write; the loop will exit on its next read.
        }
    }

    /** Copies the question back with QR=1, RCODE=5 (REFUSED), and zero answer/authority/additional counts. */
    private fun buildRefusedResponse(query: ByteArray): ByteArray? {
        if (query.size < 12) return null
        val response = query.copyOf()
        response[2] = (response[2].toInt() or 0x80).toByte() // QR = 1 (response)
        response[3] = ((response[3].toInt() and 0xF0) or 0x05).toByte() // RCODE = 5 REFUSED
        response[6] = 0; response[7] = 0 // ANCOUNT = 0
        response[8] = 0; response[9] = 0 // NSCOUNT = 0
        response[10] = 0; response[11] = 0 // ARCOUNT = 0
        return response
    }

    private fun systemDnsServers(): List<java.net.InetAddress> {
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        val network = connectivityManager.activeNetwork ?: return emptyList()
        val linkProperties = connectivityManager.getLinkProperties(network) ?: return emptyList()
        return linkProperties.dnsServers.filterIsInstance<Inet4Address>()
    }

    companion object {
        const val ACTION_STOP = "com.fperror404.app.traffic.STOP"
        private const val CHANNEL_ID = "m17_traffic_shield"
        private const val NOTIFICATION_ID = 1704
        private const val STOP_REQUEST_CODE = 1705
        private const val OPEN_REQUEST_CODE = 1706
        private const val TUNNEL_ADDRESS = "10.111.222.1"
        private const val DNS_PORT = 53
        private const val PACKET_BUFFER_SIZE = 4096
        private const val UPSTREAM_TIMEOUT_MILLIS = 5_000
        private const val MAX_CONCURRENT_RELAYS = 32
    }
}
