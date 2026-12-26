package com.example.appxray.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.SectionHeader
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.appxray.ui.navigation.AppRoutes
import com.example.appxray.vpn.VpnMonitorSnapshot
import com.example.ui.theme.LocalAppxRayColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NetworkAnalyserScreen(
    report: FullAnalysisReport?,
    vpnState: VpnMonitorSnapshot,
    scopeToSelected: Boolean,
    onToggleScope: (Boolean) -> Unit,
    onStartVpn: (String?) -> Unit,
    onStopVpn: () -> Unit,
    onClearVpn: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var protoFilter by remember { mutableStateOf("All") }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Pathways & APIs") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Live VPN Metadata") })
        }

        if (selectedTab == 0) {
            if (report == null) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    EmptyWorkspaceCard(
                        title = "No Endpoints Scanned",
                        subtitle = "Analyse an application to discover static API URLs, WebSocket addresses, CDNs, cloud providers, and network pathways.",
                        actionLabel = "Select Application",
                        onAction = { onNavigate(AppRoutes.APPS) }
                    )
                }
                return@Column
            }

            val filtered = remember(report.endpoints, protoFilter) {
                if (protoFilter == "All") report.endpoints
                else if (protoFilter == "Cleartext") report.endpoints.filter { !it.isEncrypted }
                else report.endpoints.filter { it.protocol.equals(protoFilter, ignoreCase = true) }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SectionHeader(
                        title = "Network Pathway Flow",
                        subtitle = "Static analysis view (${report.endpoints.size} references across ${report.endpoints.map { it.provider }.distinct().size} providers)"
                    )
                    Spacer(Modifier.height(8.dp))
                    StudioCard {
                        val primary = MaterialTheme.colorScheme.primary
                        val mint = sem.verified
                        val amber = sem.warning
                        val indigo = sem.aiAccent
                        Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                            val centers = listOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f).map { Offset(size.width * it, size.height / 2f) }
                            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            for (i in 0 until centers.lastIndex) {
                                drawLine(
                                    color = primary.copy(alpha = 0.6f),
                                    start = centers[i],
                                    end = centers[i + 1],
                                    strokeWidth = 2.5.dp.toPx(),
                                    pathEffect = dash
                                )
                            }
                            centers.forEachIndexed { idx, c ->
                                val col = when (idx) {
                                    0 -> primary
                                    1 -> indigo
                                    2 -> amber
                                    else -> mint
                                }
                                drawCircle(color = col.copy(alpha = 0.25f), radius = 16.dp.toPx(), center = c)
                                drawCircle(color = col, radius = 7.dp.toPx(), center = c)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf("UI", "Logic", "Client", "Gateway", "Cloud").forEach {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("All", "HTTPS", "HTTP", "GraphQL", "WSS", "Firebase", "Cleartext")) { f ->
                            FilterChip(selected = protoFilter == f, onClick = { protoFilter = f }, label = { Text(f) })
                        }
                    }
                }

                items(filtered.take(150), key = { "${it.protocol}:${it.url}" }) { ep ->
                    StudioCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                if (ep.isEncrypted) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (ep.isEncrypted) "Encrypted" else "Unencrypted",
                                tint = if (ep.isEncrypted) sem.verified else sem.danger,
                                modifier = Modifier.size(16.dp)
                            )
                            StatusPill(ep.protocol, if (ep.isEncrypted) sem.verified else sem.danger, if (ep.isEncrypted) sem.verifiedContainer else sem.dangerContainer)
                            StatusPill(ep.category, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            Spacer(Modifier.weight(1f))
                            Text(if (ep.port > 0) ":${ep.port}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(ep.url, fontFamily = MonospaceFont, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Provider: ${ep.provider} • Source: ${ep.sourceComponent} • ${ep.discoverySource}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    NoticeBanner(
                        text = "Consented Metadata-Only Monitor: Uses Android VpnService after explicit consent. Never bypasses TLS, never decrypts HTTPS paths, and never collects passwords, cookies, or tokens. Encrypted DNS (DoH/DoT) and certificate pinning may limit domain visibility. Stop monitoring to restore normal routing.",
                        accent = sem.warning,
                        icon = Icons.Rounded.WarningAmber
                    )
                }
                item {
                    StudioCard(borderColor = if (vpnState.isRunning) sem.verified else MaterialTheme.colorScheme.outlineVariant) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (vpnState.isRunning) "Monitoring Active" else "Monitor Idle",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    vpnState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = if (vpnState.isRunning) "LIVE" else "OFF",
                                color = if (vpnState.isRunning) sem.verified else MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = if (vpnState.isRunning) sem.verifiedContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (report != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Scope to ${report.appSummary.appName} only", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Switch(checked = scopeToSelected, onCheckedChange = onToggleScope, enabled = !vpnState.isRunning)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            if (vpnState.isRunning) {
                                Button(
                                    onClick = onStopVpn,
                                    colors = ButtonDefaults.buttonColors(containerColor = sem.danger),
                                    modifier = Modifier.weight(1f).testTag("stop_vpn_button")
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stop")
                                }
                            } else {
                                Button(
                                    onClick = { onStartVpn(if (scopeToSelected) report?.appSummary?.packageName else null) },
                                    modifier = Modifier.weight(1f).testTag("start_vpn_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Start Monitor")
                                }
                            }
                            OutlinedButton(onClick = onClearVpn) {
                                Text("Clear")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Packets: ${vpnState.totalPacketsObserved} • Bytes: ${formatBytes(vpnState.totalBytesObserved)} • Unique flows: ${vpnState.events.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (vpnState.events.isEmpty()) {
                    item {
                        StudioCard {
                            Text("No runtime observations yet.", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Start monitoring and grant the Android VPN consent dialog to observe real IPv4/TCP/UDP/DNS header metadata.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(vpnState.events, key = { it.id }) { ev ->
                        StudioCard {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(ev.protocol, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                Text(ev.domain ?: "${ev.destinationIp}:${ev.destinationPort}", fontFamily = MonospaceFont, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${ev.hitCount}×", style = MaterialTheme.typography.labelSmall, color = sem.warning)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Dest: ${ev.destinationIp}:${ev.destinationPort} • ${formatBytes(ev.bytesObserved)} • ${timeFmt.format(Date(ev.timestampMs))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
