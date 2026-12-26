package com.example.appxray.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.ui.graphics.vector.ImageVector

object AppRoutes {
    const val DASHBOARD = "dashboard"
    const val APPS = "installed_apps"
    const val EXTRACTION = "extraction_centre"
    const val CODE_EXPLORER = "code_explorer"
    const val NETWORK = "network_analyser"
    const val SERVICES = "service_detector"
    const val DATABASE = "database_inspector"
    const val RECONSTRUCTION = "reconstruction_studio"
    const val COMPARISON = "comparison"
    const val EXPORT = "export_centre"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
}

data class DrawerItem(
    val route: String,
    val label: String,
    val group: String,
    val icon: ImageVector
)

val ALL_DRAWER_ITEMS = listOf(
    DrawerItem(AppRoutes.DASHBOARD, "Dashboard", "Inspect", Icons.Rounded.Dashboard),
    DrawerItem(AppRoutes.APPS, "Installed Applications", "Inspect", Icons.Rounded.Apps),
    DrawerItem(AppRoutes.EXTRACTION, "Extraction Centre", "Inspect", Icons.Rounded.Memory),
    DrawerItem(AppRoutes.CODE_EXPLORER, "Code & AI Explorer", "Analyse", Icons.Rounded.Code),
    DrawerItem(AppRoutes.NETWORK, "Network Analyser", "Analyse", Icons.Rounded.Hub),
    DrawerItem(AppRoutes.SERVICES, "Services & Security", "Analyse", Icons.Rounded.Extension),
    DrawerItem(AppRoutes.DATABASE, "Database & Screen Map", "Analyse", Icons.Rounded.Storage),
    DrawerItem(AppRoutes.RECONSTRUCTION, "Reconstruction Studio", "Rebuild", Icons.Rounded.Build),
    DrawerItem(AppRoutes.COMPARISON, "Application Comparison", "Rebuild", Icons.Rounded.CompareArrows),
    DrawerItem(AppRoutes.EXPORT, "Export Centre", "Rebuild", Icons.Rounded.Download),
    DrawerItem(AppRoutes.SETTINGS, "Settings", "System", Icons.Rounded.Settings),
    DrawerItem(AppRoutes.ABOUT, "About & Boundaries", "System", Icons.Rounded.Info)
)

fun titleForRoute(route: String): String =
    ALL_DRAWER_ITEMS.firstOrNull { it.route == route }?.label ?: "Appx Ray"
