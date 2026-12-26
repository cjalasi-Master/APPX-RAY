package com.example.appxray.engine

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.model.ReconstructionConfig
import com.example.appxray.model.ReconstructionMode
import com.example.appxray.model.VersionComparisonDiff
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates real exportable Android Studio project skeleton ZIP packages
 * and multi-format intelligence reports (ZIP, JSON, CSV, XML, TXT, Markdown, HTML, PDF).
 *
 * Strictly preserves original APKs, never copies signing certificates, and
 * clearly labels reconstructed structural stubs as placeholders.
 */
object ProjectReconstructionEngine {

    private fun exportDir(context: Context): File =
        File(context.cacheDir, "exports").apply { mkdirs() }

    fun exportReconstructedProjectZip(
        context: Context,
        report: FullAnalysisReport,
        config: ReconstructionConfig
    ): File {
        val safeName = ApkSafetyGuard.sanitizeZipFileName(config.newAppName.ifBlank { report.appSummary.appName })
        val outFile = File(exportDir(context), "APPX_RAY_${safeName}_${System.currentTimeMillis()}.zip")
        val targetPkg = if (config.retainOriginalIdentity) {
            report.appSummary.packageName
        } else {
            config.newPackageId.ifBlank { "com.reconstructed.${safeName.lowercase()}" }
        }
        val appTitle = config.newAppName.ifBlank { "${report.appSummary.appName} Reconstructed" }
        val root = "APPX_RAY_EXPORT"

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            // 1. Metadata & Evidence Manifest
            putText("$root/Original_Application/evidence_manifest.json", buildReportJson(report))
            putText("$root/Build_Reports/TECHNICAL_SUMMARY.md", buildMarkdownReport(report, config))
            putText("$root/Build_Reports/SECURITY_AUDIT.md", buildSecurityAuditMarkdown(report))
            putText("$root/Build_Reports/COMPARISON_CHECKLIST.md", buildBuildValidationReport(report, config, targetPkg))

            if (config.mode == ReconstructionMode.FULL_PROJECT ||
                config.mode == ReconstructionMode.NETWORK_SERVICES_ONLY ||
                config.mode == ReconstructionMode.DOCUMENTATION_ONLY
            ) {
                putText("$root/Network_Analysis/endpoints.json", buildEndpointsJson(report))
                putText("$root/API_Endpoints/endpoints.csv", buildEndpointsCsv(report))
                putText("$root/Third_Party_Services/services_sbom.json", buildSbomJson(report))
                putText("$root/Database_Structure/databases.md", buildDatabasesMarkdown(report))
                putText("$root/Manifest/AndroidManifest_decoded.xml", report.manifestXml)
                putText("$root/Manifest/permissions.csv", buildPermissionsCsv(report))
            }

            if (config.mode == ReconstructionMode.FULL_PROJECT ||
                config.mode == ReconstructionMode.ARCHITECTURE_ONLY ||
                config.mode == ReconstructionMode.DOCUMENTATION_ONLY
            ) {
                putText("$root/Architecture_Diagrams/architecture.mmd", buildMermaidArchitecture(report))
                putText("$root/Architecture_Diagrams/network_pathways.mmd", buildMermaidNetwork(report))
                putText("$root/Architecture_Diagrams/screen_to_code.csv", buildScreenToCodeCsv(report))
            }

            if (config.mode == ReconstructionMode.FULL_PROJECT ||
                config.mode == ReconstructionMode.DOCUMENTATION_ONLY
            ) {
                putText("$root/Build_Reports/REPORT.html", buildHtmlReport(report, config))
                putText("$root/Build_Reports/REPORT.xml", buildXmlSummary(report))
            }

            if (config.mode == ReconstructionMode.FULL_PROJECT ||
                config.mode == ReconstructionMode.RESOURCES_ONLY
            ) {
                report.layoutXmlSamples.forEach { (resPath, xml) ->
                    putText("$root/Resources/$resPath", xml)
                }
                putText("$root/Resources/asset_inventory.csv", buildAssetsCsv(report))
            }

            if (config.mode == ReconstructionMode.FULL_PROJECT ||
                config.mode == ReconstructionMode.SOURCE_ONLY
            ) {
                val selectedClasses = report.classes.take(80)
                selectedClasses.forEach { cls ->
                    val pkgPath = if (cls.packageName == "(default)") "" else cls.packageName.replace('.', '/') + "/"
                    val safeSimple = ApkSafetyGuard.sanitizeZipFileName(cls.simpleName)
                    putText(
                        "$root/Decompiled_Code/skeletons/$pkgPath$safeSimple.kt",
                        DexParser.generateStructuralStub(cls)
                    )
                }
            }

            if (config.mode == ReconstructionMode.FULL_PROJECT) {
                val projRoot = "$root/Reconstructed_Project"
                putText("$projRoot/settings.gradle.kts", buildSettingsGradle(appTitle))
                putText("$projRoot/build.gradle.kts", buildRootGradle())
                putText("$projRoot/app/build.gradle.kts", buildAppGradle(targetPkg, config))
                putText("$projRoot/app/src/main/AndroidManifest.xml", buildReconstructedManifest(targetPkg, config, report))
                putText("$projRoot/app/src/main/res/values/strings.xml", buildStringsXml(appTitle, config.description))
                val pkgDir = targetPkg.replace('.', '/')
                putText("$projRoot/app/src/main/java/$pkgDir/MainActivity.kt", buildStarterMainActivity(targetPkg, appTitle, report))
                putText("$projRoot/README.md", buildProjectReadme(appTitle, targetPkg, report, config))
                putText("$projRoot/NOTICE_SIGNING.txt", "This reconstructed template contains NO copied signing keys or certificates.\nGenerate your own independent keystore before publishing a release build.\n")
            }
        }
        return outFile
    }

    fun exportSingleReport(
        context: Context,
        report: FullAnalysisReport,
        format: String, // JSON, CSV, XML, TXT, MD, HTML, PDF
        comparison: VersionComparisonDiff? = null
    ): File {
        val safeName = ApkSafetyGuard.sanitizeZipFileName(report.appSummary.appName)
        val ext = format.lowercase(Locale.US)
        val outFile = File(exportDir(context), "APPX_RAY_${safeName}_${System.currentTimeMillis()}.$ext")
        val cfg = ReconstructionConfig(
            newAppName = report.appSummary.appName,
            newPackageId = report.appSummary.packageName
        )

        if (ext == "pdf") {
            writePdfReport(outFile, report, comparison)
            return outFile
        }

        val text = when (ext) {
            "json" -> buildReportJson(report)
            "csv" -> buildEndpointsCsv(report) + "\n\n" + buildPermissionsCsv(report)
            "xml" -> buildXmlSummary(report)
            "html" -> buildHtmlReport(report, cfg)
            "md" -> buildMarkdownReport(report, cfg) + (comparison?.let { "\n\n" + buildComparisonMarkdown(it) } ?: "")
            else -> buildPlainTextSummary(report, comparison)
        }
        outFile.writeText(text, Charsets.UTF_8)
        return outFile
    }

    private fun writePdfReport(file: File, report: FullAnalysisReport, comparison: VersionComparisonDiff?) {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        var y = 60f
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val titlePaint = Paint().apply { color = Color.rgb(8, 145, 178); textSize = 18f; isFakeBoldText = true }
        val headPaint = Paint().apply { color = Color.rgb(15, 23, 42); textSize = 13f; isFakeBoldText = true }
        val bodyPaint = Paint().apply { color = Color.rgb(51, 65, 85); textSize = 9.5f }

        fun nextPage() {
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            y = 50f
        }

        fun line(text: String, paint: Paint = bodyPaint, step: Float = 14f) {
            if (y > pageHeight - 50f) nextPage()
            canvas.drawText(text.take(98), margin, y, paint)
            y += step
        }

        line("APPX RAY — Technical Intelligence Report", titlePaint, 24f)
        line("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}", bodyPaint, 16f)
        line("Application: ${report.appSummary.appName} (${report.appSummary.packageName})", headPaint, 18f)
        line("Version: ${report.appSummary.versionName} (${report.appSummary.versionCode}) | minSdk ${report.appSummary.minSdk} | targetSdk ${report.appSummary.targetSdk}")
        line("Framework: ${report.framework.primaryFramework} (${report.framework.confidence})")
        line("SHA-256: ${report.extractionManifest.originalApkSha256}")
        line("Architecture: ${report.appSummary.architectureLabel} | DEX files: ${report.dexFiles.size} | Classes: ${report.classes.size}")
        y += 8f

        line("Security Audit (${report.securityFindings.size} findings)", headPaint, 18f)
        report.securityFindings.take(15).forEach {
            line("[${it.severity}] ${it.title}")
        }
        y += 8f

        line("Third-Party SDKs (${report.services.size})", headPaint, 18f)
        report.services.take(18).forEach {
            line("• ${it.name} (${it.provider}) — ${it.status} [${it.licenseHint}]")
        }
        y += 8f

        line("Discovered Network Endpoints (${report.endpoints.size})", headPaint, 18f)
        report.endpoints.take(25).forEach {
            line("• [${it.protocol}] ${it.host} (${it.category} / ${it.provider})")
        }
        y += 8f

        line("Permissions (${report.permissions.size})", headPaint, 18f)
        report.permissions.take(25).forEach {
            line("• [${it.riskLevel}] ${it.shortName} (${it.category})")
        }
        if (comparison != null) {
            y += 8f
            line("Version Comparison: ${comparison.baselineVersion} vs ${comparison.targetVersion}", headPaint, 18f)
            line("Classes +${comparison.addedClasses.size} / -${comparison.removedClasses.size} | Endpoints +${comparison.addedEndpoints.size} / -${comparison.removedEndpoints.size}")
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
    }

    private fun buildMarkdownReport(report: FullAnalysisReport, config: ReconstructionConfig): String = buildString {
        appendLine("# Appx Ray Technical Intelligence Report")
        appendLine()
        appendLine("- **Application:** ${report.appSummary.appName}")
        appendLine("- **Package:** `${report.appSummary.packageName}`")
        appendLine("- **Version:** ${report.appSummary.versionName} (${report.appSummary.versionCode})")
        appendLine("- **Primary Framework:** ${report.framework.primaryFramework} (${report.framework.confidence})")
        appendLine("- **SHA-256:** `${report.extractionManifest.originalApkSha256}`")
        appendLine("- **Target Reconstruction Name:** ${config.newAppName.ifBlank { report.appSummary.appName }}")
        appendLine("- **APK Entries Scanned:** ${report.extractionManifest.totalEntriesScanned}")
        appendLine("- **DEX Files:** ${report.dexFiles.size} | **Parsed Classes:** ${report.classes.size}")
        appendLine("- **Native Libraries:** ${report.nativeLibs.size}")
        appendLine("- **Obfuscation Ratio:** ${report.obfuscation.obfuscationRatioPercent}%")
        appendLine()
        appendLine("## Completeness Assessment")
        report.completeness.forEach {
            appendLine("- **${it.area}:** `${it.status}` (${it.recoveredCount}/${it.totalCount}) — ${it.note}")
        }
        appendLine()
        appendLine("## Security Audit")
        if (report.securityFindings.isEmpty()) appendLine("- No major configuration findings detected.")
        report.securityFindings.forEach {
            appendLine("- **[${it.severity}] ${it.title}** — ${it.recommendation}")
        }
        appendLine()
        appendLine("## Detected SDKs & Services")
        report.services.forEach {
            appendLine("- **${it.name}** (${it.provider}, ${it.category}) — ${it.status} | License: ${it.licenseHint}")
        }
        appendLine()
        appendLine("## Limitations & Boundaries")
        report.extractionManifest.platformLimitations.forEach { appendLine("- $it") }
    }

    private fun buildSecurityAuditMarkdown(report: FullAnalysisReport): String = buildString {
        appendLine("# Security & Configuration Audit — ${report.appSummary.appName}")
        appendLine()
        appendLine("Sensitive credentials and keys are automatically redacted.")
        appendLine()
        report.securityFindings.forEach { f ->
            appendLine("### [${f.severity}] ${f.title} (`${f.id}`)")
            appendLine("- **Category:** ${f.category}")
            appendLine("- **Evidence:** ${f.evidence}")
            appendLine("- **Recommendation:** ${f.recommendation}")
            appendLine()
        }
    }

    private fun buildDatabasesMarkdown(report: FullAnalysisReport): String = buildString {
        appendLine("# Database & Storage Architecture")
        appendLine()
        report.databases.forEach { db ->
            appendLine("## ${db.name} (${db.kind})")
            appendLine("- Location: `${db.location}`")
            appendLine("- Confidence: `${db.confidence}`")
            appendLine("- Details: ${db.details}")
            if (db.tablesOrCollections.isNotEmpty()) {
                appendLine("- Identified tables/keys: ${db.tablesOrCollections.joinToString { "`$it`" }}")
            }
            appendLine()
        }
    }

    private fun buildBuildValidationReport(report: FullAnalysisReport, config: ReconstructionConfig, targetPkg: String): String = buildString {
        appendLine("# Reconstruction Validation & Readiness")
        appendLine("- Target Package ID: `$targetPkg` (differs from original: `${targetPkg != report.appSummary.packageName}`)")
        appendLine("- Signing Key Policy: Independent new keystore required. Original developer certificate is NEVER copied.")
        appendLine("- Gradle Config: Generated (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`).")
        appendLine("- Missing Original Source: All `.kt` files under `Decompiled_Code/skeletons/` are structural placeholders requiring manual implementation before release compilation.")
        appendLine("- Min SDK: ${config.minSdk} | Target SDK: ${config.targetSdk}")
        appendLine("- Note: On-device APK/AAB Gradle compilation requires an authorised desktop Android Studio / Gradle environment.")
    }

    private fun buildComparisonMarkdown(diff: VersionComparisonDiff): String = buildString {
        appendLine("## Version Comparison: ${diff.baselineName} ${diff.baselineVersion} vs ${diff.targetName} ${diff.targetVersion}")
        appendLine("- Added classes: ${diff.addedClasses.size} | Removed classes: ${diff.removedClasses.size}")
        appendLine("- Added permissions: ${diff.addedPermissions.size} | Removed permissions: ${diff.removedPermissions.size}")
        appendLine("- Added endpoints: ${diff.addedEndpoints.size} | Removed endpoints: ${diff.removedEndpoints.size}")
        appendLine("- Added SDKs: ${diff.addedSdks.size} | Removed SDKs: ${diff.removedSdks.size}")
        diff.configChanges.forEach { appendLine("- Config delta: $it") }
    }

    private fun buildPlainTextSummary(report: FullAnalysisReport, comparison: VersionComparisonDiff?): String = buildString {
        appendLine("APPX RAY REPORT")
        appendLine("App: ${report.appSummary.appName} (${report.appSummary.packageName})")
        appendLine("Version: ${report.appSummary.versionName} (${report.appSummary.versionCode})")
        appendLine("SHA-256: ${report.extractionManifest.originalApkSha256}")
        appendLine("Framework: ${report.framework.primaryFramework}")
        appendLine("DEX Files: ${report.dexFiles.size}, Classes: ${report.classes.size}, Native Libs: ${report.nativeLibs.size}")
        appendLine("Endpoints: ${report.endpoints.size}, SDKs: ${report.services.size}, Findings: ${report.securityFindings.size}")
        if (comparison != null) {
            appendLine()
            appendLine("Comparison: +${comparison.addedClasses.size}/-${comparison.removedClasses.size} classes, +${comparison.addedEndpoints.size}/-${comparison.removedEndpoints.size} endpoints")
        }
    }

    private fun buildMermaidArchitecture(report: FullAnalysisReport): String = buildString {
        appendLine("graph TD")
        report.architectureNodes.forEach { node ->
            appendLine("  ${node.id}[\"${node.label.replace("\"", "'")}\"]")
        }
        report.architectureNodes.forEach { node ->
            node.connections.forEach { target ->
                appendLine("  ${node.id} --> $target")
            }
        }
    }

    private fun buildMermaidNetwork(report: FullAnalysisReport): String = buildString {
        appendLine("graph LR")
        appendLine("  APP[\"${report.appSummary.appName}\"] --> NET[\"API / Network Client\"]")
        report.endpoints.take(15).forEachIndexed { idx, ep ->
            val enc = if (ep.isEncrypted) "TLS" else "CLEARTEXT"
            appendLine("  NET -->|${ep.protocol} $enc| E$idx[\"${ep.host}\"]")
        }
    }

    private fun buildEndpointsCsv(report: FullAnalysisReport): String = buildString {
        appendLine("protocol,encrypted,port,host,category,provider,source,confidence,url")
        report.endpoints.forEach {
            appendLine("\"${it.protocol}\",${it.isEncrypted},${it.port},\"${it.host}\",\"${it.category}\",\"${it.provider}\",\"${it.sourceComponent}\",\"${it.confidence}\",\"${it.url.replace("\"", "'")}\"")
        }
    }

    private fun buildPermissionsCsv(report: FullAnalysisReport): String = buildString {
        appendLine("permission,short_name,category,risk_level")
        report.permissions.forEach {
            appendLine("\"${it.name}\",\"${it.shortName}\",\"${it.category}\",\"${it.riskLevel}\"")
        }
    }

    private fun buildScreenToCodeCsv(report: FullAnalysisReport): String = buildString {
        appendLine("screen,ui_control,component_class,service_or_library,target_endpoint,confidence")
        report.screenCodeLinks.forEach {
            appendLine("\"${it.screenName}\",\"${it.uiControl}\",\"${it.componentClass}\",\"${it.serviceOrLibrary}\",\"${it.targetEndpoint.orEmpty()}\",\"${it.confidence}\"")
        }
    }

    private fun buildAssetsCsv(report: FullAnalysisReport): String = buildString {
        appendLine("path,category,compressed_bytes,uncompressed_bytes,duplicate_crc")
        report.entries.forEach {
            appendLine("\"${it.path}\",\"${it.category}\",${it.compressedSize},${it.uncompressedSize},${it.isDuplicateHash}")
        }
    }

    private fun buildSbomJson(report: FullAnalysisReport): String {
        val arr = JSONArray()
        report.services.forEach { s ->
            arr.put(JSONObject().apply {
                put("name", s.name)
                put("provider", s.provider)
                put("category", s.category)
                put("packagePrefix", s.matchedPackagePrefix)
                put("status", s.status)
                put("licenseHint", s.licenseHint)
                put("docsUrl", s.docsUrl)
                put("evidenceCount", s.evidenceCount)
            })
        }
        return JSONObject().apply {
            put("bomFormat", "AppxRay-SBOM")
            put("application", report.appSummary.packageName)
            put("components", arr)
        }.toString(2)
    }

    private fun buildEndpointsJson(report: FullAnalysisReport): String {
        val arr = JSONArray()
        report.endpoints.forEach { e ->
            arr.put(JSONObject().apply {
                put("url", e.url)
                put("host", e.host)
                put("protocol", e.protocol)
                put("port", e.port)
                put("encrypted", e.isEncrypted)
                put("category", e.category)
                put("provider", e.provider)
                put("source", e.sourceComponent)
                put("discoverySource", e.discoverySource)
            })
        }
        return arr.toString(2)
    }

    private fun buildXmlSummary(report: FullAnalysisReport): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        appendLine("<appxrayReport package=\"${report.appSummary.packageName}\" version=\"${report.appSummary.versionName}\">")
        appendLine("  <framework>${report.framework.primaryFramework}</framework>")
        appendLine("  <sha256>${report.extractionManifest.originalApkSha256}</sha256>")
        appendLine("  <summary dexFiles=\"${report.dexFiles.size}\" classes=\"${report.classes.size}\" endpoints=\"${report.endpoints.size}\" sdks=\"${report.services.size}\" findings=\"${report.securityFindings.size}\" />")
        appendLine("</appxrayReport>")
    }

    private fun buildHtmlReport(report: FullAnalysisReport, config: ReconstructionConfig): String = buildString {
        appendLine("<!DOCTYPE html><html><head><meta charset='utf-8'><title>Appx Ray — ${report.appSummary.appName}</title>")
        appendLine("<style>body{font-family:system-ui,sans-serif;background:#070E17;color:#EAF2FA;padding:24px;max-width:960px;margin:auto}h1,h2{color:#22D3EE}table{width:100%;border-collapse:collapse;margin:12px 0}th,td{border:1px solid #233952;padding:8px;text-align:left;font-size:13px}code{color:#34D399}</style></head><body>")
        appendLine("<h1>Appx Ray — ${report.appSummary.appName}</h1>")
        appendLine("<p>Package: <code>${report.appSummary.packageName}</code> | Framework: ${report.framework.primaryFramework} | SHA-256: <code>${report.extractionManifest.originalApkSha256}</code></p>")
        appendLine("<h2>Security Findings (${report.securityFindings.size})</h2><ul>")
        report.securityFindings.forEach { appendLine("<li><b>[${it.severity}]</b> ${it.title} — ${it.recommendation}</li>") }
        appendLine("</ul><h2>Discovered Endpoints (${report.endpoints.size})</h2><table><tr><th>Protocol</th><th>Host</th><th>Category</th><th>Provider</th></tr>")
        report.endpoints.take(60).forEach { appendLine("<tr><td>${it.protocol}</td><td><code>${it.host}</code></td><td>${it.category}</td><td>${it.provider}</td></tr>") }
        appendLine("</table><h2>Detected SDKs (${report.services.size})</h2><ul>")
        report.services.forEach { appendLine("<li><b>${it.name}</b> (${it.provider}) — ${it.licenseHint}</li>") }
        appendLine("</ul><p>Reconstruction target: <code>${config.newPackageId}</code></p></body></html>")
    }

    private fun buildReportJson(report: FullAnalysisReport): String = JSONObject().apply {
        put("tool", report.extractionManifest.toolVersion)
        put("timestampMs", report.extractionManifest.analysisTimestampMs)
        put("sha256", report.extractionManifest.originalApkSha256)
        put("appName", report.appSummary.appName)
        put("packageName", report.appSummary.packageName)
        put("versionName", report.appSummary.versionName)
        put("versionCode", report.appSummary.versionCode)
        put("framework", report.framework.primaryFramework)
        put("obfuscationRatioPercent", report.obfuscation.obfuscationRatioPercent)
        put("dexFileCount", report.dexFiles.size)
        put("parsedClassCount", report.classes.size)
        put("nativeLibCount", report.nativeLibs.size)
        put("endpointCount", report.endpoints.size)
        put("sdkCount", report.services.size)
        put("securityFindingCount", report.securityFindings.size)
        put("endpoints", JSONArray(buildEndpointsJson(report)))
        put("sbom", JSONObject(buildSbomJson(report)))
    }.toString(2)

    private fun buildSettingsGradle(appTitle: String): String = """
        pluginManagement {
            repositories { google(); mavenCentral(); gradlePluginPortal() }
        }
        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories { google(); mavenCentral() }
        }
        rootProject.name = "${appTitle.replace("\"", "")}"
        include(":app")
    """.trimIndent()

    private fun buildRootGradle(): String = """
        plugins {
            id("com.android.application") version "8.9.1" apply false
            id("org.jetbrains.kotlin.android") version "2.1.0" apply false
        }
    """.trimIndent()

    private fun buildAppGradle(targetPkg: String, config: ReconstructionConfig): String = """
        plugins {
            id("com.android.application")
            id("org.jetbrains.kotlin.android")
        }
        android {
            namespace = "$targetPkg"
            compileSdk = ${config.targetSdk}
            defaultConfig {
                applicationId = "$targetPkg"
                minSdk = ${config.minSdk}
                targetSdk = ${config.targetSdk}
                versionCode = ${config.versionCode}
                versionName = "${config.versionName}"
            }
            buildTypes {
                release {
                    isMinifyEnabled = false
                }
            }
        }
        // Note: Review Third_Party_Services/services_sbom.json to add required dependencies.
        dependencies {
            implementation("androidx.core:core-ktx:1.15.0")
            implementation("androidx.appcompat:appcompat:1.7.0")
            implementation("com.google.android.material:material:1.12.0")
        }
    """.trimIndent()

    private fun buildReconstructedManifest(targetPkg: String, config: ReconstructionConfig, report: FullAnalysisReport): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        appendLine("<!-- Reconstructed Manifest Draft by Appx Ray — Review permissions & components before building -->")
        appendLine("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">")
        report.permissions.take(15).forEach {
            appendLine("    <uses-permission android:name=\"${it.name}\" />")
        }
        appendLine("    <application android:label=\"@string/app_name\" android:allowBackup=\"false\">")
        appendLine("        <activity android:name=\".MainActivity\" android:exported=\"true\">")
        appendLine("            <intent-filter>")
        appendLine("                <action android:name=\"android.intent.action.MAIN\" />")
        appendLine("                <category android:name=\"android.intent.category.LAUNCHER\" />")
        appendLine("            </intent-filter>")
        appendLine("        </activity>")
        appendLine("    </application>")
        appendLine("</manifest>")
    }

    private fun buildStringsXml(appTitle: String, desc: String): String = """
        <resources>
            <string name="app_name">${appTitle.replace("&", "&amp;").replace("<", "&lt;")}</string>
            <string name="app_description">${desc.replace("&", "&amp;").replace("<", "&lt;")}</string>
        </resources>
    """.trimIndent()

    private fun buildStarterMainActivity(targetPkg: String, appTitle: String, report: FullAnalysisReport): String = """
        package $targetPkg

        import android.os.Bundle
        import androidx.appcompat.app.AppCompatActivity

        // RECONSTRUCTION PLACEHOLDER
        // Generated by Appx Ray from structural analysis of ${report.appSummary.packageName}
        // Replace with your authorised implementation.
        class MainActivity : AppCompatActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                title = "$appTitle"
            }
        }
    """.trimIndent()

    private fun buildProjectReadme(appTitle: String, targetPkg: String, report: FullAnalysisReport, config: ReconstructionConfig): String = """
        # $appTitle (`$targetPkg`)

        Reconstructed project scaffold generated by **Appx Ray**.
        - Developer: ${config.developerName.ifBlank { "Unspecified" }}
        - Copyright: ${config.copyrightInfo.ifBlank { "Unspecified" }}
        - Analysed Reference Package: `${report.appSummary.packageName}` (${report.appSummary.versionName})
        - Reference APK SHA-256: `${report.extractionManifest.originalApkSha256}`

        ## Important
        - All class skeletons under `../Decompiled_Code/skeletons/` are structural placeholders, NOT original source code.
        - Open this folder in Android Studio on desktop to add your dependencies, implement business logic, generate your own signing keystore, and build Debug/Release APKs or AABs.
    """.trimIndent()
}
