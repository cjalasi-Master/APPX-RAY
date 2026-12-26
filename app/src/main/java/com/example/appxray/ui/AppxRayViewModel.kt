package com.example.appxray.ui

import android.app.Application
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.appxray.ai.AiAssistantRepository
import com.example.appxray.data.AnalysisRecordEntity
import com.example.appxray.data.AnalysisRepository
import com.example.appxray.data.AppDatabase
import com.example.appxray.data.SettingsDataStore
import com.example.appxray.data.UserSettings
import com.example.appxray.engine.AnalysisOrchestrator
import com.example.appxray.engine.InstalledAppsRepository
import com.example.appxray.engine.ProjectReconstructionEngine
import com.example.appxray.model.ExtractionProgress
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.model.InstalledAppSummary
import com.example.appxray.model.ReconstructionConfig
import com.example.appxray.model.VersionComparisonDiff
import com.example.appxray.vpn.NetworkMonitorState
import com.example.appxray.vpn.VpnMonitorSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "AppxRayVM"

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String, val promptLabel: String) : AiUiState
    data class Success(val text: String, val promptLabel: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class ExportResult(
    val file: File,
    val label: String,
    val mimeType: String
)

data class AppxRayUiState(
    val installedApps: List<InstalledAppSummary> = emptyList(),
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val selectedApp: InstalledAppSummary? = null,
    val activeReport: FullAnalysisReport? = null,
    val analyzedReports: Map<String, FullAnalysisReport> = emptyMap(),
    val extractionProgress: ExtractionProgress? = null,
    val isAnalyzing: Boolean = false,
    val reconstructionConfig: ReconstructionConfig = ReconstructionConfig(),
    val isExporting: Boolean = false,
    val lastExport: ExportResult? = null,
    val statusBanner: String? = null,
    val comparisonBaselineKey: String? = null,
    val comparisonTargetKey: String? = null,
    val comparisonDiff: VersionComparisonDiff? = null,
    val aiState: AiUiState = AiUiState.Idle,
    val aiPromptDraft: String = "",
    val vpnScopeToSelected: Boolean = true
)

class AppxRayViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    val appsRepo = InstalledAppsRepository(context)
    private val orchestrator = AnalysisOrchestrator(appsRepo)
    private val analysisRepo = AnalysisRepository(AppDatabase.getInstance(context).analysisDao())
    private val settingsStore = SettingsDataStore(context)
    private val aiRepo = AiAssistantRepository()

    private var analysisJob: Job? = null
    private var aiJob: Job? = null
    private val iconCache = mutableMapOf<String, Drawable?>()

    val settings: StateFlow<UserSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val historyRecords: StateFlow<List<AnalysisRecordEntity>> = analysisRepo.allRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vpnState: StateFlow<VpnMonitorSnapshot> = NetworkMonitorState.snapshot

    private val _uiState = MutableStateFlow(AppxRayUiState())
    val uiState: StateFlow<AppxRayUiState> = _uiState.asStateFlow()

    init {
        refreshInstalledApps(includeSystem = false)
    }

    fun getAppIcon(app: InstalledAppSummary): Drawable? {
        val key = "${app.packageName}|${app.sourceDir}"
        return iconCache.getOrPut(key) { appsRepo.getAppIcon(app.packageName, app.sourceDir) }
    }

    fun refreshInstalledApps(includeSystem: Boolean = settings.value.includeSystemApps) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val apps = withContext(Dispatchers.IO) { appsRepo.loadInstalledApps(includeSystem) }
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun updateAppSearch(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun importApk(uri: Uri, onImported: (InstalledAppSummary) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBanner = "Reading imported APK safely...") }
            val imported = withContext(Dispatchers.IO) { appsRepo.importApkFromUri(uri) }
            if (imported != null) {
                _uiState.update {
                    it.copy(
                        selectedApp = imported,
                        statusBanner = "Imported ${imported.appName} (${imported.packageName}). Ready to analyse."
                    )
                }
                onImported(imported)
            } else {
                _uiState.update { it.copy(statusBanner = "Unable to inspect selected file. Ensure it is a valid, accessible APK.") }
            }
        }
    }

    fun startAnalysis(app: InstalledAppSummary) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedApp = app,
                    isAnalyzing = true,
                    extractionProgress = ExtractionProgress(0, 8, "Preparing Engine", "Validating archive safety and access...")
                )
            }
            try {
                val report = orchestrator.analyzeApp(
                    app = app,
                    redactSecrets = settings.value.redactSecrets
                ) { prog ->
                    _uiState.update { it.copy(extractionProgress = prog) }
                }

                val reportKey = "${app.packageName}@${app.versionName}(${app.versionCode})"
                val defaultPkg = "com.reconstructed." + app.packageName.substringAfterLast('.').lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "app" }

                _uiState.update { state ->
                    val updatedMap = state.analyzedReports + (reportKey to report)
                    val baseline = state.comparisonBaselineKey ?: reportKey
                    val target = if (updatedMap.size >= 2) reportKey else state.comparisonTargetKey
                    state.copy(
                        activeReport = report,
                        analyzedReports = updatedMap,
                        isAnalyzing = false,
                        extractionProgress = ExtractionProgress(
                            8, 8, "Analysis Complete",
                            "Scanned ${report.extractionManifest.totalEntriesScanned} entries, ${report.classes.size} classes, ${report.endpoints.size} endpoints.",
                            isComplete = true
                        ),
                        reconstructionConfig = ReconstructionConfig(
                            newAppName = "${app.appName} Studio",
                            newPackageId = defaultPkg,
                            description = "Reconstructed project scaffold derived from authorised inspection of ${app.appName}.",
                            versionName = app.versionName.takeIf { it.isNotBlank() && it != "—" } ?: "1.0.0",
                            versionCode = 1,
                            minSdk = app.minSdk.coerceIn(21, 34),
                            targetSdk = app.targetSdk.coerceIn(28, 36)
                        ),
                        comparisonBaselineKey = baseline,
                        comparisonTargetKey = target,
                        statusBanner = "Completed analysis of ${app.appName}."
                    )
                }

                // Persist snapshot locally in Room
                analysisRepo.saveRecord(
                    AnalysisRecordEntity(
                        packageName = app.packageName,
                        appName = app.appName,
                        versionName = app.versionName,
                        versionCode = app.versionCode,
                        sha256 = report.extractionManifest.originalApkSha256,
                        framework = report.framework.primaryFramework,
                        dexCount = report.dexFiles.size,
                        classCount = report.classes.size,
                        endpointCount = report.endpoints.size,
                        sdkCount = report.services.size,
                        findingCount = report.securityFindings.size,
                        nativeLibCount = report.nativeLibs.size,
                        obfuscationPercent = report.obfuscation.obfuscationRatioPercent,
                        sourceApkPath = app.sourceDir,
                        summaryJson = "{\"framework\":\"${report.framework.primaryFramework}\"}",
                        analyzedAtMs = System.currentTimeMillis()
                    )
                )
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        extractionProgress = null,
                        statusBanner = "Analysis cancelled."
                    )
                }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Analysis failed", e)
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        extractionProgress = ExtractionProgress(0, 8, "Analysis Error", e.localizedMessage ?: "Inspection failed.", error = e.localizedMessage ?: "Inspection failed."),
                        statusBanner = e.localizedMessage ?: "APK inspection failed."
                    )
                }
            }
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
    }

    fun reAnalyzeFromHistory(record: AnalysisRecordEntity) {
        val found = _uiState.value.installedApps.firstOrNull { it.packageName == record.packageName }
        if (found != null) {
            startAnalysis(found)
        } else if (File(record.sourceApkPath).exists()) {
            val summary = InstalledAppSummary(
                appName = record.appName,
                packageName = record.packageName,
                versionName = record.versionName,
                versionCode = record.versionCode,
                isSystemApp = false,
                sourceDir = record.sourceApkPath,
                splitSourceDirs = emptyList(),
                totalSizeBytes = File(record.sourceApkPath).length(),
                firstInstallTime = record.analyzedAtMs,
                lastUpdateTime = record.analyzedAtMs,
                minSdk = 24,
                targetSdk = 35,
                architectureLabel = "Cached APK"
            )
            startAnalysis(summary)
        } else {
            _uiState.update { it.copy(statusBanner = "Original APK is no longer accessible. Re-select or re-import it.") }
        }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch { analysisRepo.deleteRecord(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            analysisRepo.clearHistory()
            _uiState.update { it.copy(statusBanner = "Local analysis history cleared.") }
        }
    }

    fun updateReconstructionConfig(transform: (ReconstructionConfig) -> ReconstructionConfig) {
        _uiState.update { it.copy(reconstructionConfig = transform(it.reconstructionConfig)) }
    }

    fun runComparison(baselineKey: String, targetKey: String) {
        val reports = _uiState.value.analyzedReports
        val b = reports[baselineKey]
        val t = reports[targetKey]
        if (b != null && t != null) {
            val diff = AnalysisOrchestrator.compareReports(b, t)
            _uiState.update {
                it.copy(
                    comparisonBaselineKey = baselineKey,
                    comparisonTargetKey = targetKey,
                    comparisonDiff = diff
                )
            }
        }
    }

    fun exportProjectZip() {
        val report = _uiState.value.activeReport ?: run {
            _uiState.update { it.copy(statusBanner = "Analyse an application before exporting a project.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    ProjectReconstructionEngine.exportReconstructedProjectZip(
                        context = context,
                        report = report,
                        config = _uiState.value.reconstructionConfig
                    )
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExport = ExportResult(file, "Android Studio Project ZIP", "application/zip"),
                        statusBanner = "Exported ${file.name} (${file.length() / 1024} KB)."
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Project export failed", e)
                _uiState.update { it.copy(isExporting = false, statusBanner = "Export failed: ${e.localizedMessage}") }
            }
        }
    }

    fun exportReport(format: String) {
        val report = _uiState.value.activeReport ?: run {
            _uiState.update { it.copy(statusBanner = "Analyse an application before exporting reports.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    ProjectReconstructionEngine.exportSingleReport(
                        context = context,
                        report = report,
                        format = format,
                        comparison = _uiState.value.comparisonDiff
                    )
                }
                val mime = when (format.lowercase()) {
                    "pdf" -> "application/pdf"
                    "json" -> "application/json"
                    "csv" -> "text/csv"
                    "xml" -> "application/xml"
                    "html" -> "text/html"
                    else -> "text/plain"
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExport = ExportResult(file, "$format Report", mime),
                        statusBanner = "Generated ${file.name}."
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Single export failed", e)
                _uiState.update { it.copy(isExporting = false, statusBanner = "Export failed: ${e.localizedMessage}") }
            }
        }
    }

    fun shareExport(result: ExportResult) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = result.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Appx Ray — ${result.label}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share ${result.label}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            _uiState.update { it.copy(statusBanner = "Share failed: ${e.localizedMessage}") }
        }
    }

    fun updateAiPromptDraft(text: String) {
        _uiState.update { it.copy(aiPromptDraft = text) }
    }

    fun askAi(prompt: String, label: String = "Analysis Question") {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _uiState.update { it.copy(aiState = AiUiState.Loading) }
            try {
                val contextHeader = _uiState.value.activeReport?.let { r ->
                    """
                    Active Application Context (static evidence only):
                    - App: ${r.appSummary.appName} (${r.appSummary.packageName} v${r.appSummary.versionName})
                    - Framework: ${r.framework.primaryFramework}
                    - DEX files: ${r.dexFiles.size}, Classes parsed: ${r.classes.size}, Native libs: ${r.nativeLibs.size}
                    - Obfuscation ratio: ${r.obfuscation.obfuscationRatioPercent}%
                    - Top SDKs: ${r.services.take(8).joinToString { it.name }}
                    - Sample endpoints: ${r.endpoints.take(6).joinToString { "${it.protocol} ${it.host}" }}
                    - Security findings: ${r.securityFindings.take(6).joinToString { "[${it.severity}] ${it.title}" }}
                    """.trimIndent() + "\n\n"
                }.orEmpty()

                val buffer = StringBuilder()
                aiRepo.streamExplanation(contextHeader + clean).collect { chunk ->
                    buffer.append(chunk)
                    _uiState.update { it.copy(aiState = AiUiState.Streaming(buffer.toString(), label)) }
                }
                if (buffer.isNotBlank()) {
                    _uiState.update { it.copy(aiState = AiUiState.Success(buffer.toString(), label)) }
                } else {
                    _uiState.update { it.copy(aiState = AiUiState.Error("The AI assistant returned an empty response.")) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI timed out", e)
                _uiState.update { it.copy(aiState = AiUiState.Error("Request timed out after primary and fallback attempts. Please retry.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI call failed", e)
                _uiState.update { it.copy(aiState = AiUiState.Error(e.localizedMessage ?: "AI analysis request failed.")) }
            }
        }
    }

    fun setVpnScopeToSelected(scoped: Boolean) {
        _uiState.update { it.copy(vpnScopeToSelected = scoped) }
    }

    fun clearVpnEvents() {
        NetworkMonitorState.clearEvents()
        viewModelScope.launch { analysisRepo.clearNetworkEvents() }
    }

    fun setThemePreference(pref: com.example.ui.theme.ThemePreference) {
        viewModelScope.launch { settingsStore.setTheme(pref) }
    }

    fun setRedactSecrets(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setRedactSecrets(enabled) }
    }

    fun setIncludeSystemApps(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setIncludeSystemApps(enabled)
            refreshInstalledApps(enabled)
        }
    }
}
