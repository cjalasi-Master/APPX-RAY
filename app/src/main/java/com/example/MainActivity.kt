package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.appxray.ai.configureAppCheck
import com.example.appxray.ui.AppxRayViewModel
import com.example.appxray.ui.navigation.ALL_DRAWER_ITEMS
import com.example.appxray.ui.navigation.AppRoutes
import com.example.appxray.ui.navigation.titleForRoute
import com.example.appxray.ui.screens.AboutScreen
import com.example.appxray.ui.screens.CodeExplorerScreen
import com.example.appxray.ui.screens.ComparisonScreen
import com.example.appxray.ui.screens.DashboardScreen
import com.example.appxray.ui.screens.DatabaseInspectorScreen
import com.example.appxray.ui.screens.ExportCentreScreen
import com.example.appxray.ui.screens.ExtractionCentreScreen
import com.example.appxray.ui.screens.InstalledAppsScreen
import com.example.appxray.ui.screens.NetworkAnalyserScreen
import com.example.appxray.ui.screens.ReconstructionStudioScreen
import com.example.appxray.ui.screens.ServiceAndSecurityScreen
import com.example.appxray.ui.screens.SettingsScreen
import com.example.appxray.vpn.NetworkMetadataVpnService
import com.example.ui.theme.AppxRayTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val vm: AppxRayViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()

            AppxRayTheme(themePreference = settings.themePreference) {
                AppxRayAppShell(vm = vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppxRayAppShell(vm: AppxRayViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val historyRecords by vm.historyRecords.collectAsStateWithLifecycle()
    val vpnState by vm.vpnState.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.DASHBOARD

    var pendingVpnPackage by remember { mutableStateOf<String?>(null) }

    fun navigateTo(route: String) {
        if (route != currentRoute) {
            navController.navigate(route) {
                launchSingleTop = true
                restoreState = true
            }
        }
        scope.launch { drawerState.close() }
    }

    fun launchVpnService(targetPkg: String?) {
        val intent = Intent(context, NetworkMetadataVpnService::class.java).apply {
            action = NetworkMetadataVpnService.ACTION_START
            if (!targetPkg.isNullOrBlank()) {
                putExtra(NetworkMetadataVpnService.EXTRA_TARGET_PACKAGE, targetPkg)
            }
        }
        ContextCompat.startForegroundService(context, intent)
    }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            launchVpnService(pendingVpnPackage)
        } else {
            scope.launch { snackbarHostState.showSnackbar("VPN monitoring consent was declined.") }
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        val prep = VpnService.prepare(context)
        if (prep != null) vpnConsentLauncher.launch(prep)
        else launchVpnService(pendingVpnPackage)
    }

    fun startVpnFlow(targetPkg: String?) {
        pendingVpnPackage = targetPkg
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val prep = VpnService.prepare(context)
        if (prep != null) vpnConsentLauncher.launch(prep)
        else launchVpnService(targetPkg)
    }

    fun stopVpnFlow() {
        context.startService(
            Intent(context, NetworkMetadataVpnService::class.java).apply {
                action = NetworkMetadataVpnService.ACTION_STOP
            }
        )
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importApk(uri) { imported ->
                vm.startAnalysis(imported)
                navigateTo(AppRoutes.EXTRACTION)
            }
        }
    }

    fun launchApkImport() {
        apkPickerLauncher.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
    }

    LaunchedEffect(uiState.statusBanner) {
        val msg = uiState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearBanner()
        }
    }

    val bottomItems = listOf(
        Triple(AppRoutes.DASHBOARD, "Home", Icons.Rounded.Dashboard),
        Triple(AppRoutes.APPS, "Apps", Icons.Rounded.Apps),
        Triple(AppRoutes.CODE_EXPLORER, "Code", Icons.Rounded.Code),
        Triple(AppRoutes.NETWORK, "Network", Icons.Rounded.Hub),
        Triple(AppRoutes.RECONSTRUCTION, "Studio", Icons.Rounded.Build)
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text("Appx Ray", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Text("Inspection & Reconstruction Studio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    var lastGroup = ""
                    ALL_DRAWER_ITEMS.forEach { item ->
                        if (item.group != lastGroup) {
                            lastGroup = item.group
                            Text(
                                text = item.group.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                            )
                        }
                        NavigationDrawerItem(
                            label = { Text(item.label) },
                            selected = currentRoute == item.route,
                            onClick = { navigateTo(item.route) },
                            icon = { Icon(item.icon, contentDescription = null) },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = titleForRoute(currentRoute),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                uiState.activeReport?.let { r ->
                                    Text(
                                        text = "${r.appSummary.appName} • ${r.framework.primaryFramework}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("drawer_menu_button")
                            ) {
                                Icon(Icons.Rounded.Menu, contentDescription = "Open navigation menu")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar {
                            bottomItems.forEach { (route, label, icon) ->
                                NavigationBarItem(
                                    selected = currentRoute == route,
                                    onClick = { navigateTo(route) },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpanded) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            bottomItems.forEach { (route, label, icon) ->
                                NavigationRailItem(
                                    selected = currentRoute == route,
                                    onClick = { navigateTo(route) },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, maxLines = 1) }
                                )
                            }
                        }
                        Spacer(Modifier.width(1.dp))
                    }

                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.DASHBOARD,
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 920.dp)
                            .align(Alignment.Top)
                    ) {
                        composable(AppRoutes.DASHBOARD) {
                            DashboardScreen(
                                uiState = uiState,
                                historyRecords = historyRecords,
                                onNavigate = ::navigateTo,
                                onImportApk = ::launchApkImport,
                                onResumeRecord = { rec ->
                                    vm.reAnalyzeFromHistory(rec)
                                    navigateTo(AppRoutes.EXTRACTION)
                                },
                                onDeleteRecord = vm::deleteHistoryRecord
                            )
                        }
                        composable(AppRoutes.APPS) {
                            InstalledAppsScreen(
                                apps = uiState.installedApps,
                                isLoading = uiState.isLoadingApps,
                                searchQuery = uiState.appSearchQuery,
                                includeSystemApps = settings.includeSystemApps,
                                viewModel = vm,
                                onSearchChange = vm::updateAppSearch,
                                onToggleSystem = vm::setIncludeSystemApps,
                                onRefresh = { vm.refreshInstalledApps(settings.includeSystemApps) },
                                onImportApk = ::launchApkImport,
                                onAnalyzeApp = { app ->
                                    vm.startAnalysis(app)
                                    navigateTo(AppRoutes.EXTRACTION)
                                }
                            )
                        }
                        composable(AppRoutes.EXTRACTION) {
                            ExtractionCentreScreen(
                                report = uiState.activeReport,
                                isAnalyzing = uiState.isAnalyzing,
                                progress = uiState.extractionProgress,
                                onCancel = vm::cancelAnalysis,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.CODE_EXPLORER) {
                            CodeExplorerScreen(
                                report = uiState.activeReport,
                                aiState = uiState.aiState,
                                aiPromptDraft = uiState.aiPromptDraft,
                                onAiPromptChange = vm::updateAiPromptDraft,
                                onAskAi = vm::askAi,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.NETWORK) {
                            NetworkAnalyserScreen(
                                report = uiState.activeReport,
                                vpnState = vpnState,
                                scopeToSelected = uiState.vpnScopeToSelected,
                                onToggleScope = vm::setVpnScopeToSelected,
                                onStartVpn = ::startVpnFlow,
                                onStopVpn = ::stopVpnFlow,
                                onClearVpn = vm::clearVpnEvents,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.SERVICES) {
                            ServiceAndSecurityScreen(
                                report = uiState.activeReport,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.DATABASE) {
                            DatabaseInspectorScreen(
                                report = uiState.activeReport,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.RECONSTRUCTION) {
                            ReconstructionStudioScreen(
                                report = uiState.activeReport,
                                config = uiState.reconstructionConfig,
                                isExporting = uiState.isExporting,
                                lastExport = uiState.lastExport,
                                onUpdateConfig = vm::updateReconstructionConfig,
                                onExportProjectZip = vm::exportProjectZip,
                                onShareExport = vm::shareExport,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.COMPARISON) {
                            ComparisonScreen(
                                analyzedReports = uiState.analyzedReports,
                                baselineKey = uiState.comparisonBaselineKey,
                                targetKey = uiState.comparisonTargetKey,
                                diff = uiState.comparisonDiff,
                                onSelectAndCompare = vm::runComparison,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.EXPORT) {
                            ExportCentreScreen(
                                report = uiState.activeReport,
                                isExporting = uiState.isExporting,
                                lastExport = uiState.lastExport,
                                onExportProjectZip = vm::exportProjectZip,
                                onExportFormat = vm::exportReport,
                                onShareExport = vm::shareExport,
                                onNavigate = ::navigateTo
                            )
                        }
                        composable(AppRoutes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                onSetTheme = vm::setThemePreference,
                                onSetRedact = vm::setRedactSecrets,
                                onSetIncludeSystem = vm::setIncludeSystemApps,
                                onClearHistory = vm::clearHistory,
                                onClearVpn = vm::clearVpnEvents
                            )
                        }
                        composable(AppRoutes.ABOUT) {
                            AboutScreen()
                        }
                    }
                }
            }
        }
    }
}
