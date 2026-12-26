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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.appxray.model.ArchitectureNode
import com.example.appxray.model.ExtractionProgress
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.ui.components.ConfidencePill
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.RecoveryPill
import com.example.appxray.ui.components.SectionHeader
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors

@Composable
fun ExtractionCentreScreen(
    report: FullAnalysisReport?,
    isAnalyzing: Boolean,
    progress: ExtractionProgress?,
    onCancel: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isAnalyzing || progress?.error != null) {
            item {
                StudioCard(borderColor = if (progress?.error != null) sem.danger else MaterialTheme.colorScheme.primary) {
                    Text(
                        text = progress?.stageTitle ?: "Analysing APK...",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = progress?.detail.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isAnalyzing && progress != null) {
                        Spacer(Modifier.height(12.dp))
                        val frac = if (progress.totalSteps > 0) progress.stepIndex.toFloat() / progress.totalSteps else 0f
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Step ${progress.stepIndex} of ${progress.totalSteps}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            OutlinedButton(onClick = onCancel, modifier = Modifier.testTag("cancel_analysis_button")) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }

        if (report == null) {
            if (!isAnalyzing) {
                item {
                    EmptyWorkspaceCard(
                        title = "No Active Extraction",
                        subtitle = "Select an installed application or import an APK file to extract DEX metadata, manifest XML, native ELF libraries, and architecture diagrams.",
                        actionLabel = "Browse Installed Apps",
                        onAction = { onNavigate(AppRoutes.APPS) }
                    )
                }
            }
            return@LazyColumn
        }

        // Evidence Integrity & Identity Card
        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(report.appSummary.appName, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            report.appSummary.packageName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    ConfidencePill(report.framework.confidence)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "v${report.appSummary.versionName} (${report.appSummary.versionCode}) • ${formatBytes(report.extractionManifest.originalApkSizeBytes)} • ${report.appSummary.architectureLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text("SHA-256 (Original APK — Read-Only):", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    report.extractionManifest.originalApkSha256,
                    fontFamily = MonospaceFont,
                    style = MaterialTheme.typography.bodySmall,
                    color = sem.verified
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(report.framework.primaryFramework, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    StatusPill("${report.dexFiles.size} DEX", sem.aiAccent, sem.aiContainer)
                    StatusPill("OBF ${report.obfuscation.obfuscationRatioPercent}%", sem.warning, sem.warningContainer)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onNavigate(AppRoutes.CODE_EXPLORER) }, modifier = Modifier.weight(1f)) {
                        Text("Explore Code")
                    }
                    OutlinedButton(onClick = { onNavigate(AppRoutes.RECONSTRUCTION) }, modifier = Modifier.weight(1f)) {
                        Text("Reconstruct")
                    }
                }
            }
        }

        // Visual Architecture Relationship Diagram
        item {
            SectionHeader(
                title = "Architecture Map",
                subtitle = "Layered visual relationships recovered from manifest & bytecode"
            )
            Spacer(Modifier.height(8.dp))
            ArchitectureDiagramCard(report.architectureNodes)
        }

        // Framework & Obfuscation Report
        item {
            StudioCard {
                SectionHeader(title = "Framework & Obfuscation")
                Spacer(Modifier.height(8.dp))
                Text("Detected stack: ${report.framework.detectedFrameworks.joinToString()}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                report.framework.evidence.forEach {
                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                NoticeBanner(text = report.framework.reconstructionNote, accent = sem.warning, icon = Icons.Rounded.WarningAmber)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Obfuscation analysis: ${report.obfuscation.shortNameClassCount}/${report.obfuscation.totalAnalyzedClasses} classes (${report.obfuscation.obfuscationRatioPercent}%) use shortened identifiers.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                report.obfuscation.indicators.forEach {
                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Signing Certificates
        item {
            SectionHeader(title = "Signing Certificates (${report.signingCerts.size})", subtitle = "Read-only inspection — never copied or forged")
        }
        items(report.signingCerts) { cert ->
            StudioCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = sem.verified)
                    Spacer(Modifier.width(8.dp))
                    Text("${cert.signatureScheme} • ${cert.algorithm}", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text("Subject: ${cert.subject}", style = MaterialTheme.typography.bodySmall)
                Text("Issuer: ${cert.issuer}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Validity: ${cert.validFrom} → ${cert.validUntil}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("SHA-256: ${cert.sha256}", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Completeness Assessment
        item {
            SectionHeader(
                title = "Completeness Assessment",
                subtitle = "Distinguishes recovered data from inferred links and unavailable server code"
            )
            Spacer(Modifier.height(8.dp))
            StudioCard {
                report.completeness.forEachIndexed { idx, item ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.area, style = MaterialTheme.typography.titleSmall)
                            Text("${item.recoveredCount}/${item.totalCount} • ${item.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        RecoveryPill(item.status)
                    }
                }
            }
        }

        // Limitations
        item {
            NoticeBanner(
                text = report.extractionManifest.platformLimitations.joinToString("\n• ", prefix = "• "),
                accent = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ArchitectureDiagramCard(nodes: List<ArchitectureNode>) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val sem = LocalAppxRayColors.current

    StudioCard {
        val nodeColors = mapOf(
            "UI" to primary,
            "Logic" to sem.aiAccent,
            "Data" to sem.verified,
            "Network" to sem.warning,
            "Native" to sem.danger,
            "External" to Color(0xFF38BDF8)
        )
        // Precision connector Canvas header strip showing layer pipeline
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            val count = nodes.size.coerceAtLeast(1)
            val gap = 12.dp.toPx()
            val boxW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(24f)
            val boxH = 34.dp.toPx()
            val topY = (size.height - boxH) / 2f
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            for (i in 0 until count) {
                val x = i * (boxW + gap)
                val color = nodeColors[nodes[i].layer] ?: primary
                if (i < count - 1) {
                    drawLine(
                        color = primary.copy(alpha = 0.55f),
                        start = Offset(x + boxW, size.height / 2f),
                        end = Offset(x + boxW + gap, size.height / 2f),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = dash
                    )
                }
                drawRoundRect(
                    color = surfaceHigh,
                    topLeft = Offset(x, topY),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, topY),
                    size = Size(boxW, 4.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawCircle(
                    color = color,
                    radius = 4.dp.toPx(),
                    center = Offset(x + boxW / 2f, topY + boxH * 0.62f)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        nodes.forEachIndexed { idx, node ->
            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = node.layer.uppercase(),
                    color = nodeColors[node.layer] ?: primary,
                    containerColor = (nodeColors[node.layer] ?: primary).copy(alpha = 0.14f)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(node.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(node.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
