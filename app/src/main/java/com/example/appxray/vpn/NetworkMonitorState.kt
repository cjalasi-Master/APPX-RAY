package com.example.appxray.vpn

import com.example.appxray.model.LiveNetworkEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

data class VpnMonitorSnapshot(
    val isRunning: Boolean = false,
    val targetPackage: String? = null,
    val startedAtMs: Long = 0L,
    val totalPacketsObserved: Long = 0L,
    val totalBytesObserved: Long = 0L,
    val events: List<LiveNetworkEvent> = emptyList(),
    val statusMessage: String = "Idle — user consent required before monitoring."
)

object NetworkMonitorState {
    private val idCounter = AtomicLong(1L)
    private val _snapshot = MutableStateFlow(VpnMonitorSnapshot())
    val snapshot: StateFlow<VpnMonitorSnapshot> = _snapshot.asStateFlow()

    fun setRunning(running: Boolean, targetPackage: String?, message: String) {
        _snapshot.update {
            it.copy(
                isRunning = running,
                targetPackage = if (running) targetPackage else it.targetPackage,
                startedAtMs = if (running) System.currentTimeMillis() else 0L,
                statusMessage = message
            )
        }
    }

    fun recordObservation(
        protocol: String,
        destIp: String,
        destPort: Int,
        domain: String?,
        bytes: Long
    ) {
        _snapshot.update { current ->
            val key = "$protocol|$destIp|$destPort|${domain.orEmpty()}"
            val existingIdx = current.events.indexOfFirst {
                "${it.protocol}|${it.destinationIp}|${it.destinationPort}|${it.domain.orEmpty()}" == key
            }
            val updatedList = if (existingIdx >= 0) {
                current.events.toMutableList().apply {
                    val old = this[existingIdx]
                    this[existingIdx] = old.copy(
                        timestampMs = System.currentTimeMillis(),
                        bytesObserved = old.bytesObserved + bytes,
                        hitCount = old.hitCount + 1
                    )
                }.sortedByDescending { it.timestampMs }
            } else {
                val newEvent = LiveNetworkEvent(
                    id = idCounter.getAndIncrement(),
                    timestampMs = System.currentTimeMillis(),
                    protocol = protocol,
                    destinationIp = destIp,
                    destinationPort = destPort,
                    domain = domain,
                    bytesObserved = bytes,
                    hitCount = 1,
                    isEncryptedPort = destPort == 443 || destPort == 853
                )
                (listOf(newEvent) + current.events).take(150)
            }
            current.copy(
                totalPacketsObserved = current.totalPacketsObserved + 1,
                totalBytesObserved = current.totalBytesObserved + bytes,
                events = updatedList
            )
        }
    }

    fun clearEvents() {
        _snapshot.update {
            it.copy(
                totalPacketsObserved = 0L,
                totalBytesObserved = 0L,
                events = emptyList()
            )
        }
    }
}
