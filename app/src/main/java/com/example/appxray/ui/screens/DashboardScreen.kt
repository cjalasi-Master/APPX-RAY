package com.example.appxray.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.appxray.data.AnalysisRecordEntity
import com.example.appxray.ui.AppxRayUiState
import com.example.appxray.ui.components.MetricTile
import com.example.appxray.ui.components.SectionHeader
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: AppxRayUiState,
    historyRecords: List<AnalysisRecordEntity>,
    onNavigate: (String) -> Unit,
    onImportApk: () -> Unit,
    onResumeRecord: (AnalysisRecordEntity) -> Unit,
    onDeleteRecord: (Long) -> Unit
) {
    val sem = LocalAppxRayColors.current
    val active = uiState.activeReport
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_scanner_1798302415876)
    } else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Scanner Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_scanner_1798302415876,
                    contentDescription = "Appx Ray studio X-ray schematic banner",
                    placeholder = previewPainter,
                    error = previewPainter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xF0070E17),
                                    Color(0xB8070E17),
                                    Color(0x33070E17)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (active != null) "ACTIVE: ${active.framework.primaryFramework.uppercase()}" else "ON-DEVICE ENGINE READY",
                        color = Color(0xFF22D3EE),
                        containerColor = Color(0xCC0C3547)
                    )
                    Text(
                        text = active?.appSummary?.appName ?: "Inspect & Reconstruct",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = active?.appSummary?.packageName
                            ?: "Real APK, multi-DEX, ELF native, manifest & network analysis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFBBD0E4),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onNavigate(AppRoutes.APPS) },
                            modifier = Modifier.testTag("dashboard_analyse_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF070E17)
                            )
                        ) {
                            Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Select App", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onImportApk,
                            modifier = Modifier.testTag("dashboard_import_apk_button")
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import APK", color = Color.White)
                        }
                    }
                }
            }
        }

        // Studio KPI Grid
        item {
            SectionHeader(
                title = "Inspection Telemetry",
                subtitle = if (active != null) "Metrics from ${active.appSummary.appName}" else "Device inventory & persisted reports"
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    label = "Visible Apps",
                    value = uiState.installedApps.size.toString(),
                    icon = Icons.Rounded.Apps,
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppRoutes.APPS) }
                )
                MetricTile(
                    label = "Saved Scans",
                    value = historyRecords.size.toString(),
                    icon = Icons.Rounded.Memory,
                    accent = sem.verified,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppRoutes.EXTRACTION) }
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    label = "Endpoints Found",
                    value = (active?.endpoints?.size ?: historyRecords.sumOf { it.endpointCount }).toString(),
                    icon = Icons.Rounded.Hub,
                    accent = sem.warning,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppRoutes.NETWORK) }
                )
                MetricTile(
                    label = "SDKs Detected",
                    value = (active?.services?.size ?: historyRecords.sumOf { it.sdkCount }).toString(),
                    icon = Icons.Rounded.Extension,
                    accent = sem.aiAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppRoutes.SERVICES) }
                )
            }
        }

        // Quick Launch Actions
        item {
            SectionHeader(title = "Studio Modules")
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StudioCard(modifier = Modifier.weight(1f), onClick = { onNavigate(AppRoutes.CODE_EXPLORER) }) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = sem.aiAccent)
                        Spacer(Modifier.height(8.dp))
                        Text("Code & AI", style = MaterialTheme.typography.titleMedium)
                        Text("DEX, ELF & Gemini", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StudioCard(modifier = Modifier.weight(1f), onClick = { onNavigate(AppRoutes.RECONSTRUCTION) }) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("Reconstruct", style = MaterialTheme.typography.titleMedium)
                        Text("Export project ZIP", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StudioCard(modifier = Modifier.weight(1f), onClick = { onNavigate(AppRoutes.NETWORK) }) {
                        Icon(Icons.Rounded.Hub, contentDescription = null, tint = sem.verified)
                        Spacer(Modifier.height(8.dp))
                        Text("Network Map", style = MaterialTheme.typography.titleMedium)
                        Text("Endpoints & VPN", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StudioCard(modifier = Modifier.weight(1f), onClick = { onNavigate(AppRoutes.SERVICES) }) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = sem.danger)
                        Spacer(Modifier.height(8.dp))
                        Text("Security Audit", style = MaterialTheme.typography.titleMedium)
                        Text("SDKs & risks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Recent Room History
        item {
            SectionHeader(
                title = "Recent Analyses",
                subtitle = if (historyRecords.isEmpty()) "No saved runs yet — analyse any app to record locally" else "${historyRecords.size} stored in Room database"
            )
        }

        if (historyRecords.isEmpty()) {
            item {
                StudioCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Zero demo or fake records", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Every entry shown here comes directly from your real device APK scans or imported APK files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(historyRecords.take(8), key = { it.id }) { rec ->
                val dateStr = SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date(rec.analyzedAtMs))
                StudioCard(onClick = { onResumeRecord(rec) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rec.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${rec.packageName} • v${rec.versionName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${rec.framework} • ${rec.classCount} cls • ${rec.endpointCount} url • ${rec.findingCount} audit • $dateStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDeleteRecord(rec.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete analysis record", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
