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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.model.ReconstructionConfig
import com.example.appxray.model.ReconstructionMode
import com.example.appxray.ui.ExportResult
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.SectionHeader
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors

@Composable
fun ReconstructionStudioScreen(
    report: FullAnalysisReport?,
    config: ReconstructionConfig,
    isExporting: Boolean,
    lastExport: ExportResult?,
    onUpdateConfig: ((ReconstructionConfig) -> ReconstructionConfig) -> Unit,
    onExportProjectZip: () -> Unit,
    onShareExport: (ExportResult) -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current

    if (report == null) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyWorkspaceCard(
                title = "Select a Reference App First",
                subtitle = "Reconstruction Studio generates an editable Android Studio project skeleton using your own new identity, package ID, and versioning.",
                actionLabel = "Browse Installed Apps",
                onAction = { onNavigate(AppRoutes.APPS) }
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            NoticeBanner(
                text = "Independent Identity Policy: Original signing certificates are NEVER copied or forged. Structural stubs are explicitly flagged as placeholders requiring manual implementation before release compilation in Android Studio.",
                accent = sem.verified,
                icon = Icons.Rounded.VerifiedUser
            )
        }

        item {
            StudioCard {
                SectionHeader(title = "New Application Identity", subtitle = "Configure standalone branding & versioning")
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Retain original package ID (${report.appSummary.packageName})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = config.retainOriginalIdentity,
                        onCheckedChange = { checked -> onUpdateConfig { it.copy(retainOriginalIdentity = checked) } }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = config.newAppName,
                    onValueChange = { v -> onUpdateConfig { it.copy(newAppName = v) } },
                    label = { Text("New Application Name") },
                    modifier = Modifier.fillMaxWidth().testTag("recon_app_name_input"),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = if (config.retainOriginalIdentity) report.appSummary.packageName else config.newPackageId,
                    onValueChange = { v -> onUpdateConfig { it.copy(newPackageId = v.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '.' || ch == '_' }) } },
                    label = { Text("New Package / Application ID") },
                    enabled = !config.retainOriginalIdentity,
                    modifier = Modifier.fillMaxWidth().testTag("recon_package_id_input"),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = config.description,
                    onValueChange = { v -> onUpdateConfig { it.copy(description = v) } },
                    label = { Text("Application Description") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = config.versionName,
                        onValueChange = { v -> onUpdateConfig { it.copy(versionName = v) } },
                        label = { Text("Version Name") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = config.versionCode.toString(),
                        onValueChange = { v -> onUpdateConfig { it.copy(versionCode = v.toIntOrNull()?.coerceAtLeast(1) ?: 1) } },
                        label = { Text("Version Code") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = config.minSdk.toString(),
                        onValueChange = { v -> onUpdateConfig { it.copy(minSdk = v.toIntOrNull()?.coerceIn(21, 35) ?: 24) } },
                        label = { Text("minSdk") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = config.targetSdk.toString(),
                        onValueChange = { v -> onUpdateConfig { it.copy(targetSdk = v.toIntOrNull()?.coerceIn(28, 36) ?: 35) } },
                        label = { Text("targetSdk") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = config.developerName,
                    onValueChange = { v -> onUpdateConfig { it.copy(developerName = v) } },
                    label = { Text("Developer / Organization Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = config.copyrightInfo,
                    onValueChange = { v -> onUpdateConfig { it.copy(copyrightInfo = v) } },
                    label = { Text("Copyright Notice") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }

        item {
            StudioCard {
                SectionHeader(title = "Reconstruction Mode", subtitle = "Choose what to include in the exported ZIP archive")
                Spacer(Modifier.height(8.dp))
                ReconstructionMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.mode == mode,
                            onClick = { onUpdateConfig { it.copy(mode = mode) } }
                        )
                        Spacer(Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.label, style = MaterialTheme.typography.titleSmall)
                            Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            StudioCard {
                SectionHeader(title = "Build & Desktop Companion Scope")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android Studio project ZIP generation runs directly on-device. Compiling final Debug APK, signed Release APK, or Android App Bundle (AAB) binaries requires running Gradle on an authorised desktop Android Studio environment using your own newly generated signing keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onExportProjectZip,
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth().testTag("export_project_zip_button")
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Building Project ZIP...")
                    } else {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Reconstructed Project ZIP")
                    }
                }
                if (lastExport != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onShareExport(lastExport) },
                        modifier = Modifier.fillMaxWidth().testTag("share_last_export_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share ${lastExport.label} (${formatBytes(lastExport.file.length())})")
                    }
                }
            }
        }
    }
}
