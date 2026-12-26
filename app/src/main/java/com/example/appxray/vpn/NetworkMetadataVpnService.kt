package com.example.appxray.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.nio.ByteBuffer

/**
 * Optional, user-consented VpnService metadata observer.
 *
 * Strictly adheres to Android security boundaries:
 * - Requires explicit VpnService.prepare() consent from the device owner.
 * - Never intercepts TLS payloads, never bypasses certificate pinning, and
 *   never extracts cookies, credentials, passwords, or private tokens.
 * - Parses only IPv4 / TCP / UDP header metadata and unencrypted DNS QNAMEs.
 */
class NetworkMetadataVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        val targetPackage = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)?.takeIf { it.isNotBlank() }
        startMonitoring(targetPackage)
        return START_NOT_STICKY
    }

    private fun startMonitoring(targetPackage: String?) {
        stopMonitoring(stopSelf = false)
        createNotificationChannel()

        val stopIntent = Intent(this, NetworkMetadataVpnService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.vpn_notif_title))
            .setContentText(
                if (targetPackage != null) "Metadata only • Scoped to $targetPackage"
                else getString(R.string.vpn_notif_text)
            )
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .setOngoing(true)
            .build()

        startForeground(NOTIF_ID, notification)

        try {
            val builder = Builder()
                .setSession("Appx Ray Metadata Monitor")
                .addAddress("10.8.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .setMtu(1500)

            // Always exclude Appx Ray itself so Firebase AI stays unaffected
            try {
                if (targetPackage != null && targetPackage != packageName) {
                    builder.addAllowedApplication(targetPackage)
                } else {
                    builder.addDisallowedApplication(packageName)
                }
            } catch (_: Exception) { }

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                NetworkMonitorState.setRunning(false, null, "VPN consent was not granted or revoked.")
                stopSelf()
                return
            }

            NetworkMonitorState.setRunning(
                running = true,
                targetPackage = targetPackage,
                message = "Monitoring metadata only (no TLS decryption). Tap Stop when done to restore normal routing."
            )

            val fd = vpnInterface!!.fileDescriptor
            readerJob = serviceScope.launch {
                val input = FileInputStream(fd)
                val packet = ByteArray(32767)
                while (isActive) {
                    val length = try {
                        input.read(packet)
                    } catch (_: Exception) {
                        break
                    }
                    if (length >= 20) {
                        parseIpv4Metadata(packet, length)
                    }
                }
            }
        } catch (e: Exception) {
            NetworkMonitorState.setRunning(false, null, "VPN failed to start: ${e.message}")
            stopSelf()
        }
    }

    private fun parseIpv4Metadata(packet: ByteArray, length: Int) {
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return
        val headerLen = (packet[0].toInt() and 0x0F) * 4
        if (length < headerLen + 8) return

        val protocolNum = packet[9].toInt() and 0xFF
        val destIp = "${packet[16].toInt() and 0xFF}.${packet[17].toInt() and 0xFF}.${packet[18].toInt() and 0xFF}.${packet[19].toInt() and 0xFF}"
        val buf = ByteBuffer.wrap(packet, headerLen, length - headerLen)
        val srcPort = buf.short.toInt() and 0xFFFF
        val destPort = buf.short.toInt() and 0xFFFF

        val protoName = when (protocolNum) {
            6 -> "TCP"
            17 -> if (destPort == 53 || srcPort == 53) "DNS" else "UDP"
            else -> "IP-$protocolNum"
        }

        val dnsDomain = if (protoName == "DNS" && length > headerLen + 20) {
            parseDnsQueryName(packet, headerLen + 8, length)
        } else {
            null
        }

        NetworkMonitorState.recordObservation(
            protocol = protoName,
            destIp = destIp,
            destPort = destPort,
            domain = dnsDomain,
            bytes = length.toLong()
        )
    }

    private fun parseDnsQueryName(packet: ByteArray, udpStart: Int, totalLen: Int): String? {
        return try {
            var pos = udpStart + 8 + 12 // UDP header (8) + DNS header (12)
            val labels = mutableListOf<String>()
            var guard = 0
            while (pos < totalLen && guard++ < 20) {
                val len = packet[pos].toInt() and 0xFF
                if (len == 0) break
                if ((len and 0xC0) != 0) break // compression pointer
                pos++
                if (pos + len > totalLen) break
                labels.add(String(packet, pos, len, Charsets.US_ASCII))
                pos += len
            }
            labels.takeIf { it.isNotEmpty() }?.joinToString(".")
        } catch (_: Exception) {
            null
        }
    }

    private fun stopMonitoring(stopSelf: Boolean = true) {
        readerJob?.cancel()
        readerJob = null
        try {
            vpnInterface?.close()
        } catch (_: Exception) { }
        vpnInterface = null
        NetworkMonitorState.setRunning(false, null, "Stopped — normal device routing restored.")
        if (stopSelf) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_channel_desc)
            }
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopMonitoring(stopSelf = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.appxray.vpn.START"
        const val ACTION_STOP = "com.example.appxray.vpn.STOP"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        private const val CHANNEL_ID = "appxray_vpn_channel"
        private const val NOTIF_ID = 4102
    }
}
