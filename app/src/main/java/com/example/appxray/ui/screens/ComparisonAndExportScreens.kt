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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.appxray.data.UserSettings
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.model.VersionComparisonDiff
import com.example.appxray.ui.ExportResult
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.SectionHeader
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors
import com.example.ui.theme.ThemePreference

@Composable
fun ComparisonScreen(
    analyzedReports: Map<String, FullAnalysisReport>,
    baselineKey: String?,
    targetKey: String?,
    diff: VersionComparisonDiff?,
    onSelectAndCompare: (String, String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    val keys = analyzedReports.keys.toList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (keys.size < 2) {
            item {
                EmptyWorkspaceCard(
                    title = "Analyse Two Apps or Versions",
                    subtitle = "You have ${keys.size} in-memory report(s) in this session. Analyse a second app or imported APK version to compare classes, permissions, endpoints, SDKs, and native libraries.",
                    actionLabel = "Select Application",
                    onAction = { onNavigate(AppRoutes.APPS) }
                )
            }
            return@LazyColumn
        }

        val bKey = baselineKey?.takeIf { it in keys } ?: keys[0]
        val tKey = targetKey?.takeIf { it in keys && it != bKey } ?: keys.first { it != bKey }

        item {
            StudioCard {
                SectionHeader(title = "Select Reports to Compare")
                Spacer(Modifier.height(8.dp))
                Text("Baseline:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                keys.forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = bKey == k, onClick = { onSelectAndCompare(k, tKey) })
                        Text(k, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Target:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                keys.forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = tKey == k, onClick = { onSelectAndCompare(bKey, k) })
                        Text(k, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onSelectAndCompare(bKey, tKey) },
                    modifier = Modifier.fillMaxWidth().testTag("run_comparison_button")
                ) {
                    Text("Compare Selected")
                }
            }
        }

        if (diff != null) {
            item {
                StudioCard {
                    SectionHeader(title = "Diff Summary", subtitle = "${diff.baselineName} vs ${diff.targetName}")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("CLS +${diff.addedClasses.size}/-${diff.removedClasses.size}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        StatusPill("URL +${diff.addedEndpoints.size}/-${diff.removedEndpoints.size}", sem.warning, sem.warningContainer)
                        StatusPill("SDK +${diff.addedSdks.size}/-${diff.removedSdks.size}", sem.verified, sem.verifiedContainer)
                    }
                    if (diff.configChanges.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        diff.configChanges.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (diff.addedPermissions.isNotEmpty() || diff.removedPermissions.isNotEmpty()) {
                item {
                    StudioCard {
                        Text("Permission Changes", style = MaterialTheme.typography.titleSmall)
                        diff.addedPermissions.forEach { Text("+ ${it.substringAfterLast('.')}", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.verified) }
                        diff.removedPermissions.forEach { Text("- ${it.substringAfterLast('.')}", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.danger) }
                    }
                }
            }
            if (diff.addedSdks.isNotEmpty() || diff.removedSdks.isNotEmpty()) {
                item {
                    StudioCard {
                        Text("SDK Changes", style = MaterialTheme.typography.titleSmall)
                        diff.addedSdks.forEach { Text("+ $it", style = MaterialTheme.typography.bodySmall, color = sem.verified) }
                        diff.removedSdks.forEach { Text("- $it", style = MaterialTheme.typography.bodySmall, color = sem.danger) }
                    }
                }
            }
            if (diff.addedEndpoints.isNotEmpty() || diff.removedEndpoints.isNotEmpty()) {
                item {
                    StudioCard {
                        Text("Endpoint Changes", style = MaterialTheme.typography.titleSmall)
                        diff.addedEndpoints.take(15).forEach { Text("+ $it", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.verified) }
                        diff.removedEndpoints.take(15).forEach { Text("- $it", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.danger) }
                    }
                }
            }
        }
    }
}

@Composable
fun ExportCentreScreen(
    report: FullAnalysisReport?,
    isExporting: Boolean,
    lastExport: ExportResult?,
    onExportProjectZip: () -> Unit,
    onExportFormat: (String) -> Unit,
    onShareExport: (ExportResult) -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    if (report == null) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyWorkspaceCard(
                title = "Nothing to Export Yet",
                subtitle = "Run an inspection first to export full structured ZIP project archives and PDF, JSON, CSV, XML, Markdown, HTML, or TXT reports.",
                actionLabel = "Select Application",
                onAction = { onNavigate(AppRoutes.APPS) }
            )
        }
        return
    }

    val formats = listOf(
        "PDF" to "Printable technical summary via Android PdfDocument",
        "JSON" to "Structured evidence manifest, endpoints & SBOM",
        "CSV" to "Spreadsheet-ready endpoints & permissions inventory",
        "XML" to "Machine-readable analysis summary XML",
        "MD" to "Markdown documentation & version diff report",
        "HTML" to "Styled standalone HTML dark-blueprint report",
        "TXT" to "Compact plain-text technical digest"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            StudioCard(borderColor = MaterialTheme.colorScheme.primary) {
                SectionHeader(title = "Full Reconstructed Project", subtitle = "Organised APPX_RAY_EXPORT/ ZIP archive")
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onExportProjectZip,
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth().testTag("export_centre_zip_button")
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Generating...")
                    } else {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Export Complete ZIP Package")
                    }
                }
            }
        }

        if (lastExport != null) {
            item {
                StudioCard(borderColor = sem.verified) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ready to Share", style = MaterialTheme.typography.titleSmall, color = sem.verified)
                            Text("${lastExport.file.name} (${formatBytes(lastExport.file.length())})", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall)
                        }
                        Button(onClick = { onShareExport(lastExport) }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                    }
                }
            }
        }

        items(formats) { (fmt, desc) ->
            StudioCard(onClick = { if (!isExporting) onExportFormat(fmt) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (fmt == "PDF") Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Export $fmt Report", style = MaterialTheme.typography.titleSmall)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { onExportFormat(fmt) }, enabled = !isExporting) {
                        Text(fmt)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSetTheme: (ThemePreference) -> Unit,
    onSetRedact: (Boolean) -> Unit,
    onSetIncludeSystem: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onClearVpn: () -> Unit
) {
    val sem = LocalAppxRayColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            StudioCard {
                SectionHeader(title = "Appearance", subtitle = "Choose studio color theme")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemePreference.DARK to "Blueprint Dark",
                        ThemePreference.LIGHT to "Lab Light",
                        ThemePreference.SYSTEM to "System"
                    ).forEach { (pref, label) ->
                        FilterChip(
                            selected = settings.themePreference == pref,
                            onClick = { onSetTheme(pref) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
        item {
            StudioCard {
                SectionHeader(title = "Analysis & Privacy")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Redact potential secrets", style = MaterialTheme.typography.titleSmall)
                        Text("Masks API key/token patterns inside exported reports & endpoint inventories.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.redactSecrets, onCheckedChange = onSetRedact)
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include system apps by default", style = MaterialTheme.typography.titleSmall)
                        Text("Shows pre-installed system packages alongside user apps.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.includeSystemApps, onCheckedChange = onSetIncludeSystem)
                }
            }
        }
        item {
            StudioCard {
                SectionHeader(title = "Local Storage")
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = sem.danger)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Saved Analysis History")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onClearVpn, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear VPN Metadata Log")
                }
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val sem = LocalAppxRayColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            StudioCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Appx Ray 1.0", style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            NoticeBanner(
                text = stringResource(R.string.legal_notice),
                accent = sem.verified
            )
        }
        item {
            StudioCard {
                SectionHeader(title = "On-Device Capabilities")
                Spacer(Modifier.height(6.dp))
                listOf(
                    "Real PackageManager listing, split APK detection, 32/64-bit ABI & X.509 cert inspection",
                    "Safe SAF APK import with Zip Slip & archive size guardrails",
                    "Pure-Kotlin multidex binary DEX parser & structural skeleton generator",
                    "Pure-Kotlin Android Binary XML (AXML) decoder for AndroidManifest.xml & layouts",
                    "ELF32/ELF64 native .so binary header & JNI export analyzer",
                    "Static endpoint, protocol, cloud provider & 40+ third-party SDK/SBOM detector",
                    "Optional user-consented VpnService metadata-only observer (no TLS interception)",
                    "Defensive security & configuration auditor with automatic secret redaction",
                    "Firebase AI Logic (Gemini) streaming code & architecture explanation assistant",
                    "Android Studio project ZIP reconstruction & PDF/JSON/CSV/XML/MD/HTML/TXT exports"
                ).forEach {
                    Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
        item {
            StudioCard {
                SectionHeader(title = "Technical Boundaries & Desktop Companion")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Appx Ray honestly separates what is reliably recoverable on-device from operations requiring a desktop build/analysis workstation:\n" +
                        "• Full JADX/Fernflower Java decompilation & Ghidra C/C++ native disassembly run best in an authorised desktop companion.\n" +
                        "• Compiling final APKs/AABs from exported project ZIPs requires desktop Gradle/Android Studio with your own signing keystore.\n" +
                        "• Server-side backend code, private databases, and encrypted TLS payloads are outside client-side inspection boundaries.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
