package com.example.appxray.engine

import com.example.appxray.model.ApkEntrySummary
import com.example.appxray.model.ArchitectureNode
import com.example.appxray.model.CompletenessItem
import com.example.appxray.model.ComponentInfoModel
import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.DexFileSummary
import com.example.appxray.model.EvidenceConfidence
import com.example.appxray.model.ExtractionManifest
import com.example.appxray.model.ExtractionProgress
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.model.InstalledAppSummary
import com.example.appxray.model.NativeLibInfo
import com.example.appxray.model.RecoveryStatus
import com.example.appxray.model.ScreenCodeLink
import com.example.appxray.model.VersionComparisonDiff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

class AnalysisOrchestrator(
    private val appsRepo: InstalledAppsRepository
) {
    suspend fun analyzeApp(
        app: InstalledAppSummary,
        redactSecrets: Boolean = true,
        onProgress: (ExtractionProgress) -> Unit
    ): FullAnalysisReport = withContext(Dispatchers.IO) {
        val totalSteps = 8
        val baseApk = File(app.sourceDir)
        require(baseApk.exists() && baseApk.canRead()) {
            "Cannot access APK file at ${app.sourceDir}. Check Android storage or package visibility restrictions."
        }

        // Step 1: Integrity Hashing & Signing Certificates
        onProgress(ExtractionProgress(1, totalSteps, "Integrity & Certificates", "Computing SHA-256 / SHA-1 hashes and X.509 signing info..."))
        val sha256 = ApkSafetyGuard.sha256Hex(baseApk)
        val sha1 = ApkSafetyGuard.sha1Hex(baseApk)
        val certs = appsRepo.readSigningCertificates(app)
        val permissions = appsRepo.readRequestedPermissions(app)
        currentCoroutineContext().ensureActive()

        // Step 2: Safe Archive Enumeration (Base + Split APKs)
        onProgress(ExtractionProgress(2, totalSteps, "Scanning APK Archives", "Enumerating entries across base APK and ${app.splitSourceDirs.size} split(s)..."))
        val entries = mutableListOf<ApkEntrySummary>()
        val seenCrcs = mutableMapOf<Long, Int>()
        var skippedOversized = 0
        val dexResults = mutableListOf<DexParseResult>()
        val nativeLibs = mutableListOf<NativeLibInfo>()
        var manifestXml = "<!-- AndroidManifest.xml not found -->"
        val layoutXmlSamples = linkedMapOf<String, String>()
        val assetTexts = linkedMapOf<String, String>()
        var kotlinMetadataDetected = false
        val dynamicHints = mutableListOf<String>()
        var webAssetCount = 0
        var hasNetworkSecConfig = false

        val allApkFiles = (listOf(app.sourceDir) + app.splitSourceDirs)
            .map { File(it) }
            .filter { it.exists() && it.canRead() }
            .distinctBy { it.absolutePath }

        for (apkFile in allApkFiles) {
            currentCoroutineContext().ensureActive()
            val isSplit = apkFile.absolutePath != baseApk.absolutePath
            val splitPrefix = if (isSplit) "[${apkFile.name}] " else ""
            if (isSplit) dynamicHints.add("Split APK detected: ${apkFile.name} (${apkFile.length() / 1024} KB)")

            try {
                ZipFile(apkFile).use { zip ->
                    val zipEntries = zip.entries()
                    var count = 0
                    while (zipEntries.hasMoreElements() && count < ApkSafetyGuard.MAX_ZIP_ENTRIES) {
                        val ze = zipEntries.nextElement()
                        if (ze.isDirectory) continue
                        if (!ApkSafetyGuard.isSafeEntryName(ze.name)) continue
                        count++

                        val path = splitPrefix + ze.name
                        val lower = ze.name.lowercase()
                        val category = classifyEntry(lower)
                        if (category == "Web") webAssetCount++
                        if (lower.contains("network_security_config")) hasNetworkSecConfig = true
                        if (lower.contains("kotlin/") || lower.endsWith(".kotlin_module")) kotlinMetadataDetected = true

                        val crc = ze.crc
                        val isDup = crc != 0L && (seenCrcs[crc] ?: 0) >= 1 && ze.size > 256
                        if (crc != 0L && ze.size > 256) seenCrcs[crc] = (seenCrcs[crc] ?: 0) + 1

                        entries.add(
                            ApkEntrySummary(
                                path = path,
                                category = category,
                                compressedSize = ze.compressedSize.coerceAtLeast(0),
                                uncompressedSize = ze.size.coerceAtLeast(0),
                                isDuplicateHash = isDup,
                                crc32 = crc
                            )
                        )

                        // Decode base AndroidManifest.xml
                        if (!isSplit && ze.name == "AndroidManifest.xml") {
                            zip.getInputStream(ze).use { stream ->
                                val bytes = ApkSafetyGuard.readEntryBytesSafely(stream, ze, 4L * 1024 * 1024)
                                if (bytes != null) {
                                    manifestXml = BinaryXmlDecoder.decode(bytes)
                                } else skippedOversized++
                            }
                        }

                        // Decode sample layout & config XMLs (up to 15)
                        if (!isSplit && layoutXmlSamples.size < 15 &&
                            (lower.startsWith("res/layout") || lower.startsWith("res/xml/")) &&
                            lower.endsWith(".xml")
                        ) {
                            zip.getInputStream(ze).use { stream ->
                                val bytes = ApkSafetyGuard.readEntryBytesSafely(stream, ze, 512L * 1024)
                                if (bytes != null) {
                                    layoutXmlSamples[ze.name] = BinaryXmlDecoder.decode(bytes)
                                }
                            }
                        }

                        // Parse text assets (JSON, HTML, JS, properties, config) up to 12 files
                        if (assetTexts.size < 12 &&
                            (lower.startsWith("assets/") || lower.startsWith("res/raw/")) &&
                            (lower.endsWith(".json") || lower.endsWith(".html") || lower.endsWith(".js") ||
                                lower.endsWith(".xml") || lower.endsWith(".properties") || lower.endsWith(".txt"))
                        ) {
                            zip.getInputStream(ze).use { stream ->
                                val bytes = ApkSafetyGuard.readEntryBytesSafely(stream, ze, 512L * 1024)
                                if (bytes != null) {
                                    assetTexts[path] = bytes.decodeToString()
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                dynamicHints.add("Partial read issue on archive: ${apkFile.name}")
            }
        }
        currentCoroutineContext().ensureActive()

        // Step 3: Multi-DEX Extraction & Bytecode Parsing
        onProgress(ExtractionProgress(3, totalSteps, "Parsing DEX Bytecode", "Decoding multidex headers, class hierarchies, methods, and string pools..."))
        for (apkFile in allApkFiles) {
            currentCoroutineContext().ensureActive()
            try {
                ZipFile(apkFile).use { zip ->
                    val dexEntries = zip.entries().toList()
                        .filter { !it.isDirectory && ApkSafetyGuard.isSafeEntryName(it.name) && it.name.endsWith(".dex") }
                        .sortedBy { it.name }
                        .take(8) // Cap at 8 DEX files for responsive on-device memory usage

                    for (ze in dexEntries) {
                        currentCoroutineContext().ensureActive()
                        zip.getInputStream(ze).use { stream ->
                            val bytes = ApkSafetyGuard.readEntryBytesSafely(stream, ze, ApkSafetyGuard.MAX_DEX_BYTES)
                            if (bytes != null) {
                                DexParser.parse(ze.name, bytes)?.let { dexResults.add(it) }
                            } else {
                                skippedOversized++
                            }
                        }
                    }
                }
            } catch (_: Exception) { }
        }

        val allDexSummaries: List<DexFileSummary> = dexResults.map { it.summary }
        val allClasses: List<DexClassInfo> = dexResults.flatMap { it.classes }.take(3_000)
        val allStrings: List<String> = dexResults.flatMap { it.strings }
        val allTypes: List<String> = dexResults.flatMap { it.typeDescriptors }
        if (!kotlinMetadataDetected) {
            kotlinMetadataDetected = allStrings.any { it.contains("Lkotlin/Metadata;") || it.contains("kotlin.Metadata") }
        }

        // Step 4: Native Library ELF Inspection
        onProgress(ExtractionProgress(4, totalSteps, "Inspecting Native Libraries", "Analyzing ELF32/ELF64 headers, architectures, and JNI exports..."))
        for (apkFile in allApkFiles) {
            currentCoroutineContext().ensureActive()
            try {
                ZipFile(apkFile).use { zip ->
                    val soEntries = zip.entries().toList()
                        .filter { !it.isDirectory && ApkSafetyGuard.isSafeEntryName(it.name) && it.name.startsWith("lib/") && it.name.endsWith(".so") }
                        .take(20)
                    for (ze in soEntries) {
                        zip.getInputStream(ze).use { stream ->
                            val bytes = ApkSafetyGuard.readEntryBytesSafely(stream, ze, 12L * 1024 * 1024)
                            if (bytes != null) {
                                nativeLibs.add(NativeLibraryInspector.inspect(ze.name, bytes))
                            } else {
                                skippedOversized++
                            }
                        }
                    }
                }
            } catch (_: Exception) { }
        }

        // Step 5: Parse Manifest Components & Flags
        onProgress(ExtractionProgress(5, totalSteps, "Mapping Architecture", "Extracting Activities, Services, Receivers, Providers, and screen links..."))
        val components = parseComponentsFromManifest(manifestXml, app.packageName)
        val isDebuggable = manifestXml.contains("android:debuggable=\"true\"")
        val allowsBackup = !manifestXml.contains("android:allowBackup=\"false\"")
        val usesCleartext = manifestXml.contains("android:usesCleartextTraffic=\"true\"")
        if (manifestXml.contains("android:networkSecurityConfig=")) hasNetworkSecConfig = true

        // Step 6: Framework, Obfuscation, Network Endpoints
        onProgress(ExtractionProgress(6, totalSteps, "Discovering Network Pathways", "Detecting frameworks, obfuscation markers, API endpoints, and protocols..."))
        val framework = FrameworkAndObfuscationDetector.detectFramework(entries, nativeLibs, allClasses, allStrings, kotlinMetadataDetected)
        val obfuscation = FrameworkAndObfuscationDetector.analyzeObfuscation(allClasses, allStrings, entries)
        val endpoints = NetworkEndpointAnalyzer.extractEndpoints(allStrings, manifestXml, assetTexts, allClasses, redactSecrets)
        currentCoroutineContext().ensureActive()

        // Step 7: SDKs, Databases, Security Audit
        onProgress(ExtractionProgress(7, totalSteps, "Auditing SDKs & Security", "Scanning third-party SDKs, storage architecture, and configuration risks..."))
        val services = SdkAndDatabaseDetector.detectServices(allClasses, allTypes, entries, endpoints)
        val databases = SdkAndDatabaseDetector.detectDatabases(allClasses, allStrings, entries)
        val securityFindings = SecurityAuditor.audit(
            app = app,
            components = components,
            permissions = permissions,
            endpoints = endpoints,
            dexStrings = allStrings,
            obfuscation = obfuscation,
            isDebuggable = isDebuggable,
            allowsBackup = allowsBackup,
            usesCleartextTraffic = usesCleartext,
            hasNetworkSecurityConfig = hasNetworkSecConfig
        )

        // Step 8: Build Architecture Graph, Screen-to-Code Links & Completeness
        onProgress(ExtractionProgress(8, totalSteps, "Finalizing Intelligence Report", "Building architecture graph, screen-to-code map, and evidence manifest..."))
        val screenCodeLinks = buildScreenCodeLinks(components, allClasses, services, endpoints)
        val architectureNodes = buildArchitectureNodes(app, components, services, databases, endpoints, nativeLibs)
        val completeness = buildCompletenessAssessment(allDexSummaries, allClasses, entries, manifestXml, nativeLibs, endpoints, services, skippedOversized)

        val limitations = listOf(
            "Compiled DEX bytecode does not preserve original source comments, variable names, or Kotlin coroutine bodies; skeletons are structural representations.",
            "On-device analysis applies memory-safety caps (up to 8 DEX files / 18 MB each, 20 native libraries). Use an authorised desktop JADX/Ghidra companion for full decompilation of huge APKs.",
            "Static endpoint discovery identifies referenced strings only; runtime encrypted HTTPS paths and server-side backend databases remain inaccessible.",
            "Original APK is never modified and signing certificates are never copied or forged."
        )

        val manifest = ExtractionManifest(
            toolVersion = "Appx Ray 1.0 (On-Device Engine)",
            analysisTimestampMs = System.currentTimeMillis(),
            originalApkSha256 = sha256,
            originalApkSha1 = sha1,
            originalApkSizeBytes = baseApk.length(),
            splitCount = app.splitSourceDirs.size,
            totalEntriesScanned = entries.size,
            skippedOversizedEntries = skippedOversized,
            redactionEnabled = redactSecrets,
            platformLimitations = limitations
        )

        FullAnalysisReport(
            appSummary = app,
            signingCerts = certs,
            manifestXml = manifestXml,
            components = components,
            permissions = permissions,
            entries = entries.take(1_500),
            duplicateAssetCount = entries.count { it.isDuplicateHash },
            dexFiles = allDexSummaries,
            classes = allClasses,
            nativeLibs = nativeLibs,
            framework = framework,
            obfuscation = obfuscation,
            endpoints = endpoints,
            services = services,
            databases = databases,
            securityFindings = securityFindings,
            screenCodeLinks = screenCodeLinks,
            architectureNodes = architectureNodes,
            completeness = completeness,
            layoutXmlSamples = layoutXmlSamples,
            extractionManifest = manifest,
            kotlinMetadataDetected = kotlinMetadataDetected,
            hasNetworkSecurityConfig = hasNetworkSecConfig,
            isDebuggable = isDebuggable,
            allowsBackup = allowsBackup,
            usesCleartextTraffic = usesCleartext,
            dynamicFeatureHint = dynamicHints,
            webAssetCount = webAssetCount
        )
    }

    private fun classifyEntry(lower: String): String = when {
        lower == "androidmanifest.xml" -> "Manifest"
        lower.endsWith(".dex") -> "DEX"
        lower.startsWith("lib/") && lower.endsWith(".so") -> "Native"
        lower.startsWith("res/layout") -> "Layout"
        lower.startsWith("res/drawable") || lower.startsWith("res/mipmap") -> "Drawable"
        lower.startsWith("res/font") || lower.endsWith(".ttf") || lower.endsWith(".otf") -> "Font"
        lower.endsWith(".html") || lower.endsWith(".css") || lower.endsWith(".js") -> "Web"
        lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".mp4") || lower.endsWith(".ogg") -> "Media"
        lower.startsWith("assets/") -> "Asset"
        lower.startsWith("meta-inf/") || lower.endsWith(".properties") -> "Config"
        else -> "Other"
    }

    private fun parseComponentsFromManifest(xml: String, packageName: String): List<ComponentInfoModel> {
        val result = mutableListOf<ComponentInfoModel>()
        val tagRegex = Regex("""<(activity|activity-alias|service|receiver|provider)\b([\s\S]*?)>([\s\S]*?)</\1>""")
        val nameRegex = Regex("""android:name="([^"]+)"""")
        val exportedRegex = Regex("""android:exported="(true|false)"""")
        val permRegex = Regex("""android:permission="([^"]+)"""")
        val actionRegex = Regex("""<action\s+android:name="([^"]+)"""")
        val catRegex = Regex("""<category\s+android:name="([^"]+)"""")
        val schemeRegex = Regex("""android:scheme="([^"]+)"""")

        tagRegex.findAll(xml).forEach { match ->
            val rawType = match.groupValues[1]
            val attrs = match.groupValues[2]
            val body = match.groupValues[3]
            val rawName = nameRegex.find(attrs)?.groupValues?.get(1) ?: return@forEach
            val fullName = when {
                rawName.startsWith(".") -> "$packageName$rawName"
                !rawName.contains(".") -> "$packageName.$rawName"
                else -> rawName
            }
            val actions = actionRegex.findAll(body).map { it.groupValues[1] }.distinct().toList()
            val cats = catRegex.findAll(body).map { it.groupValues[1] }.distinct().toList()
            val schemes = schemeRegex.findAll(body).map { it.groupValues[1] }.distinct().toList()
            val explicitExported = exportedRegex.find(attrs)?.groupValues?.get(1)
            val exported = when (explicitExported) {
                "true" -> true
                "false" -> false
                else -> actions.isNotEmpty()
            }
            val perm = permRegex.find(attrs)?.groupValues?.get(1)
            val typeLabel = when (rawType) {
                "activity", "activity-alias" -> "Activity"
                "service" -> "Service"
                "receiver" -> "Receiver"
                "provider" -> "Provider"
                else -> rawType
            }
            result.add(ComponentInfoModel(fullName, typeLabel, exported, perm, actions, cats, schemes))
        }
        return result.take(150)
    }

    private fun buildScreenCodeLinks(
        components: List<ComponentInfoModel>,
        classes: List<DexClassInfo>,
        services: List<com.example.appxray.model.DetectedServiceSdk>,
        endpoints: List<com.example.appxray.model.NetworkEndpoint>
    ): List<ScreenCodeLink> {
        val links = mutableListOf<ScreenCodeLink>()
        val activities = components.filter { it.type == "Activity" }.take(12)
        val firstApi = endpoints.firstOrNull { it.category == "REST API" || it.category == "GraphQL" || it.category == "Cloud Backend" }?.url
        val authEndpoint = endpoints.firstOrNull { it.category == "Auth Server" }?.url
        val netLib = services.firstOrNull { it.category.contains("Networking") }?.name ?: "Standard HTTP / SDK"

        activities.forEach { act ->
            val simple = act.name.substringAfterLast('.')
            val matchedClass = classes.firstOrNull { it.simpleName == simple }
            val lower = simple.lowercase()
            val (uiHint, targetUrl, svc) = when {
                lower.contains("login") || lower.contains("auth") || lower.contains("sign") ->
                    Triple("Sign-In / Auth Flow", authEndpoint ?: firstApi, services.firstOrNull { it.category == "Authentication" }?.name ?: netLib)
                lower.contains("pay") || lower.contains("checkout") ->
                    Triple("Payment / Checkout Trigger", endpoints.firstOrNull { it.category == "Payment Gateway" }?.url, services.firstOrNull { it.category == "Payments" }?.name ?: netLib)
                lower.contains("map") || lower.contains("loc") ->
                    Triple("Map / Location View", endpoints.firstOrNull { it.host.contains("map") }?.url, services.firstOrNull { it.category.contains("Maps") }?.name ?: "Location Services")
                act.intentActions.contains("android.intent.action.MAIN") ->
                    Triple("App Entry / Launcher", firstApi, services.firstOrNull()?.name ?: "Android Framework")
                else ->
                    Triple("Screen Lifecycle / Action", null, netLib)
            }
            links.add(
                ScreenCodeLink(
                    screenName = simple,
                    uiControl = uiHint,
                    componentClass = act.name,
                    serviceOrLibrary = svc,
                    targetEndpoint = targetUrl,
                    confidence = if (matchedClass != null) EvidenceConfidence.INFERRED else EvidenceConfidence.UNVERIFIED
                )
            )
        }
        return links
    }

    private fun buildArchitectureNodes(
        app: InstalledAppSummary,
        components: List<ComponentInfoModel>,
        services: List<com.example.appxray.model.DetectedServiceSdk>,
        databases: List<com.example.appxray.model.DatabaseFinding>,
        endpoints: List<com.example.appxray.model.NetworkEndpoint>,
        nativeLibs: List<NativeLibInfo>
    ): List<ArchitectureNode> {
        val nodes = mutableListOf<ArchitectureNode>()
        val activities = components.filter { it.type == "Activity" }
        val bgServices = components.filter { it.type == "Service" || it.type == "Receiver" }
        nodes.add(
            ArchitectureNode(
                id = "ui",
                label = "UI Layer (${activities.size} Activities)",
                layer = "UI",
                detail = activities.take(3).joinToString { it.name.substringAfterLast('.') }.ifEmpty { "Single-activity / Compose host" },
                connections = listOf("logic")
            )
        )
        nodes.add(
            ArchitectureNode(
                id = "logic",
                label = "App Logic (${app.appName})",
                layer = "Logic",
                detail = "${bgServices.size} Service(s)/Receiver(s), ${components.count { it.type == "Provider" }} Provider(s)",
                connections = listOfNotNull("data", "network", if (nativeLibs.isNotEmpty()) "native" else null)
            )
        )
        nodes.add(
            ArchitectureNode(
                id = "data",
                label = "Local Storage (${databases.size})",
                layer = "Data",
                detail = databases.take(3).joinToString { it.name }.ifEmpty { "Standard Android storage" },
                connections = emptyList()
            )
        )
        nodes.add(
            ArchitectureNode(
                id = "network",
                label = "Network Client (${services.count { it.category.contains("Network") || it.category.contains("Cloud") }})",
                layer = "Network",
                detail = "${endpoints.size} static endpoint ref(s) discovered",
                connections = listOf("external")
            )
        )
        if (nativeLibs.isNotEmpty()) {
            nodes.add(
                ArchitectureNode(
                    id = "native",
                    label = "Native Layer (${nativeLibs.size} .so)",
                    layer = "Native",
                    detail = nativeLibs.map { it.abi }.distinct().joinToString(),
                    connections = emptyList()
                )
            )
        }
        nodes.add(
            ArchitectureNode(
                id = "external",
                label = "External Services (${endpoints.map { it.provider }.distinct().size})",
                layer = "External",
                detail = endpoints.map { it.provider }.distinct().take(3).joinToString().ifEmpty { "No external hosts identified" },
                connections = emptyList()
            )
        )
        return nodes
    }

    private fun buildCompletenessAssessment(
        dexFiles: List<DexFileSummary>,
        classes: List<DexClassInfo>,
        entries: List<ApkEntrySummary>,
        manifestXml: String,
        nativeLibs: List<NativeLibInfo>,
        endpoints: List<com.example.appxray.model.NetworkEndpoint>,
        services: List<com.example.appxray.model.DetectedServiceSdk>,
        skipped: Int
    ): List<CompletenessItem> = listOf(
        CompletenessItem(
            area = "AndroidManifest.xml",
            status = if (manifestXml.contains("<manifest")) RecoveryStatus.FULLY_RECOVERED else RecoveryStatus.UNAVAILABLE,
            recoveredCount = if (manifestXml.contains("<manifest")) 1 else 0,
            totalCount = 1,
            note = "Decoded directly from compiled AXML binary."
        ),
        CompletenessItem(
            area = "DEX Headers & Structure",
            status = if (dexFiles.isNotEmpty() && skipped == 0) RecoveryStatus.PARTIALLY_RECOVERED else if (dexFiles.isNotEmpty()) RecoveryStatus.PARTIALLY_RECOVERED else RecoveryStatus.UNAVAILABLE,
            recoveredCount = classes.size,
            totalCount = dexFiles.sumOf { it.classDefCount }.coerceAtLeast(classes.size),
            note = "Class/method signatures recovered; original source bodies & comments are not in compiled DEX."
        ),
        CompletenessItem(
            area = "Resources & Assets Inventory",
            status = RecoveryStatus.FULLY_RECOVERED,
            recoveredCount = entries.size,
            totalCount = entries.size,
            note = "Complete archive listing with CRC duplicate checks and layout XML decoding."
        ),
        CompletenessItem(
            area = "Native Binaries (.so)",
            status = if (nativeLibs.isEmpty()) RecoveryStatus.IDENTIFIED_ONLY else RecoveryStatus.PARTIALLY_RECOVERED,
            recoveredCount = nativeLibs.size,
            totalCount = entries.count { it.category == "Native" }.coerceAtLeast(nativeLibs.size),
            note = "ELF headers and JNI exports parsed; full C/C++ decompilation requires desktop Ghidra."
        ),
        CompletenessItem(
            area = "Network Endpoints (Static)",
            status = if (endpoints.isNotEmpty()) RecoveryStatus.INFERRED else RecoveryStatus.IDENTIFIED_ONLY,
            recoveredCount = endpoints.size,
            totalCount = endpoints.size,
            note = "Derived from static string pools & manifests. Runtime encrypted traffic requires consented observation."
        ),
        CompletenessItem(
            area = "Third-Party SDK Inventory",
            status = if (services.isNotEmpty()) RecoveryStatus.FULLY_RECOVERED else RecoveryStatus.IDENTIFIED_ONLY,
            recoveredCount = services.size,
            totalCount = services.size,
            note = "Signature-matched against bytecode packages, configs, and endpoint domains."
        ),
        CompletenessItem(
            area = "Backend & Server Logic",
            status = RecoveryStatus.UNAVAILABLE,
            recoveredCount = 0,
            totalCount = 1,
            note = "Remote server source code and private databases are outside the APK boundary."
        )
    )

    companion object {
        fun compareReports(baseline: FullAnalysisReport, target: FullAnalysisReport): VersionComparisonDiff {
            val bClasses = baseline.classes.map { "${it.packageName}.${it.simpleName}" }.toSet()
            val tClasses = target.classes.map { "${it.packageName}.${it.simpleName}" }.toSet()
            val bPerms = baseline.permissions.map { it.name }.toSet()
            val tPerms = target.permissions.map { it.name }.toSet()
            val bEnds = baseline.endpoints.map { it.url }.toSet()
            val tEnds = target.endpoints.map { it.url }.toSet()
            val bSdks = baseline.services.map { it.name }.toSet()
            val tSdks = target.services.map { it.name }.toSet()
            val bLibs = baseline.nativeLibs.map { "${it.abi}/${it.fileName}" }.toSet()
            val tLibs = target.nativeLibs.map { "${it.abi}/${it.fileName}" }.toSet()

            val cfg = mutableListOf<String>()
            if (baseline.appSummary.minSdk != target.appSummary.minSdk) {
                cfg.add("minSdk: ${baseline.appSummary.minSdk} -> ${target.appSummary.minSdk}")
            }
            if (baseline.appSummary.targetSdk != target.appSummary.targetSdk) {
                cfg.add("targetSdk: ${baseline.appSummary.targetSdk} -> ${target.appSummary.targetSdk}")
            }
            if (baseline.isDebuggable != target.isDebuggable) {
                cfg.add("debuggable: ${baseline.isDebuggable} -> ${target.isDebuggable}")
            }
            if (baseline.usesCleartextTraffic != target.usesCleartextTraffic) {
                cfg.add("usesCleartextTraffic: ${baseline.usesCleartextTraffic} -> ${target.usesCleartextTraffic}")
            }
            if (baseline.framework.primaryFramework != target.framework.primaryFramework) {
                cfg.add("framework: ${baseline.framework.primaryFramework} -> ${target.framework.primaryFramework}")
            }
            if (baseline.appSummary.totalSizeBytes != target.appSummary.totalSizeBytes) {
                val deltaKb = (target.appSummary.totalSizeBytes - baseline.appSummary.totalSizeBytes) / 1024
                cfg.add("APK size delta: ${if (deltaKb >= 0) "+" else ""}${deltaKb} KB")
            }

            return VersionComparisonDiff(
                baselineName = baseline.appSummary.appName,
                baselineVersion = "${baseline.appSummary.versionName} (${baseline.appSummary.versionCode})",
                targetName = target.appSummary.appName,
                targetVersion = "${target.appSummary.versionName} (${target.appSummary.versionCode})",
                addedClasses = (tClasses - bClasses).sorted().take(80),
                removedClasses = (bClasses - tClasses).sorted().take(80),
                addedPermissions = (tPerms - bPerms).sorted(),
                removedPermissions = (bPerms - tPerms).sorted(),
                addedEndpoints = (tEnds - bEnds).sorted().take(60),
                removedEndpoints = (bEnds - tEnds).sorted().take(60),
                addedSdks = (tSdks - bSdks).sorted(),
                removedSdks = (bSdks - tSdks).sorted(),
                addedNativeLibs = (tLibs - bLibs).sorted(),
                removedNativeLibs = (bLibs - tLibs).sorted(),
                configChanges = cfg
            )
        }
    }
}
