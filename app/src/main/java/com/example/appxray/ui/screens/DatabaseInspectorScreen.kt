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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.ui.components.ConfidencePill
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors

@Composable
fun DatabaseInspectorScreen(
    report: FullAnalysisReport?,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Data Structures (${report?.databases?.size ?: 0})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Screen-to-Code (${report?.screenCodeLinks?.size ?: 0})") })
        }

        if (report == null) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                EmptyWorkspaceCard(
                    title = "No Storage Map Loaded",
                    subtitle = "Analyse an application to detect Room/SQLite schemas, SharedPreferences, Firestore refs, and screen-to-code pathways.",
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
                        text = "Structural analysis only. Appx Ray never reads private runtime databases or SharedPreferences belonging to another application."
                    )
                }
                if (report.databases.isEmpty()) {
                    item {
                        StudioCard {
                            Text("No Room, SQLite, or cloud DB references detected in scanned bytecode.")
                        }
                    }
                } else {
                    items(report.databases, key = { "${it.kind}:${it.name}:${it.location}" }) { db ->
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = sem.verified, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(db.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                ConfidencePill(db.confidence)
                            }
                            Spacer(Modifier.height(4.dp))
                            StatusPill(db.kind, sem.verified, sem.verifiedContainer)
                            Spacer(Modifier.height(6.dp))
                            Text(db.location, fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(db.details, style = MaterialTheme.typography.bodySmall)
                            if (db.tablesOrCollections.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Tables / Keys: ${db.tablesOrCollections.joinToString()}",
                                    fontFamily = MonospaceFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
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
                        text = "Maps Activity screens to likely handlers, SDK libraries, and endpoint references. Confirmed links have matching DEX bytecode; inferred/unverified links are clearly badged.",
                        accent = sem.aiAccent
                    )
                }
                if (report.screenCodeLinks.isEmpty()) {
                    item {
                        StudioCard { Text("No Activity components identified in decoded manifest.") }
                    }
                } else {
                    items(report.screenCodeLinks, key = { it.componentClass }) { link ->
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(link.screenName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                ConfidencePill(link.confidence)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(link.uiControl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp).padding(horizontal = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(link.serviceOrLibrary, style = MaterialTheme.typography.labelSmall, color = sem.verified, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(link.componentClass, fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!link.targetEndpoint.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Endpoint ref: ${link.targetEndpoint}", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.warning, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
