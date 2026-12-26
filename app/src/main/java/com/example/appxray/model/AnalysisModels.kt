package com.example.appxray.model

enum class AppSourceType { INSTALLED, IMPORTED_APK }

enum class FindingSeverity { CRITICAL, HIGH, MEDIUM, LOW, INFO }

enum class EvidenceConfidence { CONFIRMED, INFERRED, UNVERIFIED }

enum class RecoveryStatus {
    FULLY_RECOVERED,
    PARTIALLY_RECOVERED,
    IDENTIFIED_ONLY,
    RECONSTRUCTED_PLACEHOLDER,
    INFERRED,
    UNAVAILABLE
}

data class SigningCertInfo(
    val subject: String,
    val issuer: String,
    val serialNumber: String,
    val algorithm: String,
    val sha256: String,
    val sha1: String,
    val validFrom: String,
    val validUntil: String,
    val signatureScheme: String
)

data class InstalledAppSummary(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sourceDir: String,
    val splitSourceDirs: List<String>,
    val totalSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val architectureLabel: String,
    val sourceType: AppSourceType = AppSourceType.INSTALLED,
    val installerPackage: String? = null
)

data class ComponentInfoModel(
    val name: String,
    val type: String, // Activity, Service, Receiver, Provider
    val exported: Boolean,
    val permission: String?,
    val intentActions: List<String> = emptyList(),
    val categoryNames: List<String> = emptyList(),
    val schemes: List<String> = emptyList()
)

data class PermissionInfoModel(
    val name: String,
    val shortName: String,
    val category: String,
    val riskLevel: FindingSeverity,
    val description: String
)

data class ApkEntrySummary(
    val path: String,
    val category: String, // DEX, Native, Layout, Drawable, Asset, Manifest, Config, Web, Font, Media, Other
    val compressedSize: Long,
    val uncompressedSize: Long,
    val isDuplicateHash: Boolean = false,
    val crc32: Long = 0L
)

data class DexFileSummary(
    val fileName: String,
    val version: String,
    val fileSize: Long,
    val checksum: String,
    val stringCount: Int,
    val typeCount: Int,
    val protoCount: Int,
    val fieldCount: Int,
    val methodCount: Int,
    val classDefCount: Int
)

data class DexClassInfo(
    val descriptor: String,
    val packageName: String,
    val simpleName: String,
    val superClass: String?,
    val interfaces: List<String>,
    val accessFlags: String,
    val dexFile: String,
    val methods: List<String>,
    val fields: List<String>,
    val isObfuscatedCandidate: Boolean,
    val suggestedAlias: String?,
    val referencedUrls: List<String> = emptyList()
)

data class NativeLibInfo(
    val path: String,
    val fileName: String,
    val abi: String,
    val sizeBytes: Long,
    val sha256: String,
    val elfClass: String, // ELF32, ELF64, Unknown
    val architecture: String, // ARM, ARM64 (AArch64), x86, x86_64
    val endianness: String,
    val jniExports: List<String>,
    val notableStrings: List<String>
)

data class FrameworkDetection(
    val primaryFramework: String,
    val confidence: EvidenceConfidence,
    val detectedFrameworks: List<String>,
    val evidence: List<String>,
    val reconstructionNote: String
)

data class ObfuscationReport(
    val obfuscationRatioPercent: Int,
    val shortNameClassCount: Int,
    val totalAnalyzedClasses: Int,
    val hasDynamicClassLoading: Boolean,
    val hasReflectionUsage: Boolean,
    val hasEncryptedOrPackedAssets: Boolean,
    val indicators: List<String>,
    val renamedSuggestionsCount: Int
)

data class NetworkEndpoint(
    val url: String,
    val host: String,
    val protocol: String, // HTTPS, HTTP, WSS, WS, GraphQL, IPv4, Firebase
    val port: Int,
    val isEncrypted: Boolean,
    val category: String, // REST API, GraphQL, WebSocket, CDN, Auth, Analytics, Media, Cloud, External Link
    val provider: String,
    val sourceComponent: String,
    val discoverySource: String, // Static Analysis / Runtime Observed
    val confidence: EvidenceConfidence,
    val redacted: Boolean = false
)

data class DetectedServiceSdk(
    val name: String,
    val provider: String,
    val category: String,
    val matchedPackagePrefix: String,
    val status: String, // Active Reference / SDK Present Only
    val confidence: EvidenceConfidence,
    val requiredPermissions: List<String>,
    val relatedDomains: List<String>,
    val configFiles: List<String>,
    val docsUrl: String,
    val licenseHint: String,
    val evidenceCount: Int
)

data class DatabaseFinding(
    val name: String,
    val kind: String, // Room, SQLite, SharedPreferences, Firestore Ref, Realtime DB, DataStore, Embedded DB File
    val location: String,
    val confidence: EvidenceConfidence,
    val details: String,
    val tablesOrCollections: List<String>
)

data class SecurityFinding(
    val id: String,
    val title: String,
    val category: String,
    val severity: FindingSeverity,
    val evidence: String,
    val recommendation: String,
    val redacted: Boolean = false
)

data class ScreenCodeLink(
    val screenName: String,
    val uiControl: String,
    val componentClass: String,
    val serviceOrLibrary: String,
    val targetEndpoint: String?,
    val confidence: EvidenceConfidence
)

data class CompletenessItem(
    val area: String,
    val status: RecoveryStatus,
    val recoveredCount: Int,
    val totalCount: Int,
    val note: String
)

data class ArchitectureNode(
    val id: String,
    val label: String,
    val layer: String, // UI, Logic, Data, Network, Native, External
    val detail: String,
    val connections: List<String>
)

data class ExtractionManifest(
    val toolVersion: String,
    val analysisTimestampMs: Long,
    val originalApkSha256: String,
    val originalApkSha1: String,
    val originalApkSizeBytes: Long,
    val splitCount: Int,
    val totalEntriesScanned: Int,
    val skippedOversizedEntries: Int,
    val redactionEnabled: Boolean,
    val platformLimitations: List<String>
)

data class FullAnalysisReport(
    val appSummary: InstalledAppSummary,
    val signingCerts: List<SigningCertInfo>,
    val manifestXml: String,
    val components: List<ComponentInfoModel>,
    val permissions: List<PermissionInfoModel>,
    val entries: List<ApkEntrySummary>,
    val duplicateAssetCount: Int,
    val dexFiles: List<DexFileSummary>,
    val classes: List<DexClassInfo>,
    val nativeLibs: List<NativeLibInfo>,
    val framework: FrameworkDetection,
    val obfuscation: ObfuscationReport,
    val endpoints: List<NetworkEndpoint>,
    val services: List<DetectedServiceSdk>,
    val databases: List<DatabaseFinding>,
    val securityFindings: List<SecurityFinding>,
    val screenCodeLinks: List<ScreenCodeLink>,
    val architectureNodes: List<ArchitectureNode>,
    val completeness: List<CompletenessItem>,
    val layoutXmlSamples: Map<String, String>,
    val extractionManifest: ExtractionManifest,
    val kotlinMetadataDetected: Boolean,
    val hasNetworkSecurityConfig: Boolean,
    val isDebuggable: Boolean,
    val allowsBackup: Boolean,
    val usesCleartextTraffic: Boolean,
    val dynamicFeatureHint: List<String>,
    val webAssetCount: Int
)

data class ReconstructionConfig(
    val newAppName: String = "",
    val newPackageId: String = "",
    val description: String = "",
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val developerName: String = "",
    val copyrightInfo: String = "",
    val minSdk: Int = 24,
    val targetSdk: Int = 35,
    val mode: ReconstructionMode = ReconstructionMode.FULL_PROJECT,
    val retainOriginalIdentity: Boolean = false
)

enum class ReconstructionMode(val label: String, val description: String) {
    FULL_PROJECT("Full Reconstruction", "Gradle project, manifest draft, resources, structural stubs, docs & reports"),
    SOURCE_ONLY("Source Skeletons Only", "Reconstructed Java/Kotlin class & method stubs with placeholder notices"),
    RESOURCES_ONLY("Resources & Assets", "Decoded XML layouts, asset inventory, and safe copied resources"),
    ARCHITECTURE_ONLY("Architecture Blueprint", "Mermaid diagrams, screen-to-code map, and module overview"),
    NETWORK_SERVICES_ONLY("Network & Services Config", "Endpoints, third-party SDK inventory, SBOM & security rules"),
    DOCUMENTATION_ONLY("Technical Documentation", "Complete Markdown, HTML, JSON, CSV & XML documentation package")
}

data class ExtractionProgress(
    val stepIndex: Int,
    val totalSteps: Int,
    val stageTitle: String,
    val detail: String,
    val isComplete: Boolean = false,
    val error: String? = null
)

data class LiveNetworkEvent(
    val id: Long,
    val timestampMs: Long,
    val protocol: String, // TCP, UDP, DNS
    val destinationIp: String,
    val destinationPort: Int,
    val domain: String?,
    val bytesObserved: Long,
    val hitCount: Int,
    val isEncryptedPort: Boolean
)

data class VersionComparisonDiff(
    val baselineName: String,
    val baselineVersion: String,
    val targetName: String,
    val targetVersion: String,
    val addedClasses: List<String>,
    val removedClasses: List<String>,
    val addedPermissions: List<String>,
    val removedPermissions: List<String>,
    val addedEndpoints: List<String>,
    val removedEndpoints: List<String>,
    val addedSdks: List<String>,
    val removedSdks: List<String>,
    val addedNativeLibs: List<String>,
    val removedNativeLibs: List<String>,
    val configChanges: List<String>
)
