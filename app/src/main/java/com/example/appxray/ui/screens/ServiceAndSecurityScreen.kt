package com.example.appxray.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.ui.components.ConfidencePill
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.SeverityPill
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors

@Composable
fun ServiceAndSecurityScreen(
    report: FullAnalysisReport?,
    initialTab: Int = 0,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("SDKs & Services (${report?.services?.size ?: 0})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Security Audit (${report?.securityFindings?.size ?: 0})") })
        }

        if (report == null) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                EmptyWorkspaceCard(
                    title = "No Audit Report Yet",
                    subtitle = "Analyse an application to detect embedded SDKs, open-source licenses (SBOM), and defensive security risks.",
                    actionLabel = "Select Application",
                    onAction = { onNavigate(AppRoutes.APPS) }
                )
            }
            return@Column
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    NoticeBanner(
                        text = "Presence of an SDK package prefix does not prove a backend service is active or operational at runtime. License hints are best-effort SBOM references."
                    )
                }
                if (report.services.isEmpty()) {
                    item {
                        StudioCard { Text("No known third-party SDK signatures matched in scanned classes.") }
                    }
                } else {
                    items(report.services, key = { it.name }) { sdk ->
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(sdk.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                ConfidencePill(sdk.confidence)
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(sdk.provider, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                StatusPill(sdk.category, sem.aiAccent, sem.aiContainer)
                                StatusPill(sdk.licenseHint, sem.verified, sem.verifiedContainer)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("Package: ${sdk.matchedPackagePrefix}.* (${sdk.evidenceCount} matches)", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Status: ${sdk.status}", style = MaterialTheme.typography.bodySmall)
                            if (sdk.relatedDomains.isNotEmpty()) {
                                Text("Domains: ${sdk.relatedDomains.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (sdk.requiredPermissions.isNotEmpty()) {
                                Text("Permissions: ${sdk.requiredPermissions.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("Docs: ${sdk.docsUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    NoticeBanner(
                        text = "Defensive configuration audit only. Any detected credential/key patterns are automatically redacted and never reproduced in reports.",
                        accent = sem.verified
                    )
                }
                if (report.securityFindings.isEmpty()) {
                    item {
                        StudioCard(borderColor = sem.verified) {
                            Text("No high-priority configuration issues flagged.", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                } else {
                    items(report.securityFindings, key = { it.id }) { finding ->
                        StudioCard(
                            borderColor = when (finding.severity.name) {
                                "CRITICAL", "HIGH" -> sem.danger.copy(alpha = 0.5f)
                                "MEDIUM" -> sem.warning.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(finding.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                SeverityPill(finding.severity)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("${finding.id} • ${finding.category}" + if (finding.redacted) " • REDACTED" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text("Evidence: ${finding.evidence}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text("Recommendation: ${finding.recommendation}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
