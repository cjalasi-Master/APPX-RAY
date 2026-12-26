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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.appxray.model.InstalledAppSummary
import com.example.appxray.ui.AppxRayViewModel
import com.example.appxray.ui.components.AppDrawableIcon
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.ui.theme.LocalAppxRayColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InstalledAppsScreen(
    apps: List<InstalledAppSummary>,
    isLoading: Boolean,
    searchQuery: String,
    includeSystemApps: Boolean,
    viewModel: AppxRayViewModel,
    onSearchChange: (String) -> Unit,
    onToggleSystem: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onImportApk: () -> Unit,
    onAnalyzeApp: (InstalledAppSummary) -> Unit
) {
    val sem = LocalAppxRayColors.current
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }

    val filtered = remember(apps, searchQuery) {
        if (searchQuery.isBlank()) apps
        else {
            val q = searchQuery.lowercase(Locale.US)
            apps.filter {
                it.appName.lowercase(Locale.US).contains(q) ||
                    it.packageName.lowercase(Locale.US).contains(q)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth().testTag("apps_search_input"),
                placeholder = { Text("Search app name or package ID") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = !includeSystemApps,
                        onClick = { onToggleSystem(false) },
                        label = { Text("User Apps") },
                        modifier = Modifier.testTag("filter_user_apps")
                    )
                    FilterChip(
                        selected = includeSystemApps,
                        onClick = { onToggleSystem(true) },
                        label = { Text("Include System") },
                        modifier = Modifier.testTag("filter_system_apps")
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh installed applications")
                    }
                    OutlinedButton(onClick = onImportApk, modifier = Modifier.testTag("import_apk_button")) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("APK")
                    }
                }
            }
            Text(
                text = "Showing ${filtered.size} package(s) visible under Android package visibility rules.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isLoading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Scanning PackageManager...", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        NoticeBanner(
                            text = "No matching installed applications found. Try toggling 'Include System' or use 'Import APK' to inspect an APK file from device storage."
                        )
                    }
                }
                items(filtered, key = { "${it.packageName}|${it.sourceDir}" }) { app ->
                    val icon = remember(app.packageName, app.sourceDir) { viewModel.getAppIcon(app) }
                    StudioCard(onClick = { onAnalyzeApp(app) }) {
                        Row(verticalAlignment = Alignment.Top) {
                            AppDrawableIcon(drawable = icon, contentDescription = "${app.appName} icon")
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (app.splitSourceDirs.isNotEmpty()) {
                                        StatusPill(
                                            text = "${app.splitSourceDirs.size + 1} SPLITS",
                                            color = sem.warning,
                                            containerColor = sem.warningContainer
                                        )
                                    }
                                    if (app.isSystemApp) {
                                        StatusPill(
                                            text = "SYS",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                    }
                                }
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "v${app.versionName} (${app.versionCode}) • ${formatBytes(app.totalSizeBytes)} • API ${app.minSdk}–${app.targetSdk}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${app.architectureLabel} • Installed ${dateFmt.format(Date(app.firstInstallTime))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = { onAnalyzeApp(app) },
                                modifier = Modifier.testTag("analyse_${app.packageName}")
                            ) {
                                Text("Analyse Application")
                            }
                        }
                    }
                }
            }
        }
    }
}
