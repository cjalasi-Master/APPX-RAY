package com.example.appxray.engine

import com.example.appxray.model.ComponentInfoModel
import com.example.appxray.model.FindingSeverity
import com.example.appxray.model.InstalledAppSummary
import com.example.appxray.model.NetworkEndpoint
import com.example.appxray.model.ObfuscationReport
import com.example.appxray.model.PermissionInfoModel
import com.example.appxray.model.SecurityFinding

object SecurityAuditor {

    fun audit(
        app: InstalledAppSummary,
        components: List<ComponentInfoModel>,
        permissions: List<PermissionInfoModel>,
        endpoints: List<NetworkEndpoint>,
        dexStrings: List<String>,
        obfuscation: ObfuscationReport,
        isDebuggable: Boolean,
        allowsBackup: Boolean,
        usesCleartextTraffic: Boolean,
        hasNetworkSecurityConfig: Boolean
    ): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()

        if (isDebuggable) {
            findings.add(
                SecurityFinding(
                    id = "SEC-DEBUG",
                    title = "Application is debuggable",
                    category = "Manifest",
                    severity = FindingSeverity.CRITICAL,
                    evidence = "android:debuggable=\"true\" in AndroidManifest.xml",
                    recommendation = "Disable debuggable builds for production releases to reduce exposure to runtime inspection."
                )
            )
        }

        if (usesCleartextTraffic) {
            findings.add(
                SecurityFinding(
                    id = "SEC-CLEARTEXT",
                    title = "Cleartext HTTP traffic allowed",
                    category = "Network",
                    severity = FindingSeverity.HIGH,
                    evidence = "android:usesCleartextTraffic=\"true\"",
                    recommendation = "Require HTTPS everywhere and restrict cleartext exceptions via res/xml/network_security_config.xml."
                )
            )
        }

        if (!hasNetworkSecurityConfig) {
            findings.add(
                SecurityFinding(
                    id = "SEC-NSC",
                    title = "No custom Network Security Configuration",
                    category = "Network",
                    severity = FindingSeverity.LOW,
                    evidence = "No android:networkSecurityConfig reference found in manifest.",
                    recommendation = "Define an explicit network_security_config.xml specifying TLS rules and trust anchors."
                )
            )
        }

        if (allowsBackup) {
            findings.add(
                SecurityFinding(
                    id = "SEC-BACKUP",
                    title = "Application backup enabled",
                    category = "Storage",
                    severity = FindingSeverity.MEDIUM,
                    evidence = "android:allowBackup=\"true\"",
                    recommendation = "Exclude sensitive caches/databases via android:dataExtractionRules or disable backup if not needed."
                )
            )
        }

        if (app.targetSdk in 1..33) {
            findings.add(
                SecurityFinding(
                    id = "SEC-TARGET-SDK",
                    title = "Older targetSdkVersion (${app.targetSdk})",
                    category = "Configuration",
                    severity = FindingSeverity.MEDIUM,
                    evidence = "targetSdkVersion=${app.targetSdk}",
                    recommendation = "Target a recent Android API level to benefit from platform security defaults and Play compliance."
                )
            )
        }

        val unguardedExported = components.filter {
            it.exported && it.permission.isNullOrBlank() &&
                !(it.type == "Activity" && it.intentActions.contains("android.intent.action.MAIN"))
        }
        if (unguardedExported.isNotEmpty()) {
            findings.add(
                SecurityFinding(
                    id = "SEC-EXPORTED",
                    title = "${unguardedExported.size} exported component(s) without permission guard",
                    category = "Components",
                    severity = FindingSeverity.MEDIUM,
                    evidence = unguardedExported.take(5).joinToString(", ") { "${it.type}: ${it.name.substringAfterLast('.')}" },
                    recommendation = "Set android:exported=\"false\" on internal components or guard exported ones with explicit permissions."
                )
            )
        }

        val httpEndpoints = endpoints.filter { it.protocol == "HTTP" || it.protocol == "WS" }
        if (httpEndpoints.isNotEmpty()) {
            findings.add(
                SecurityFinding(
                    id = "SEC-HTTP-URLS",
                    title = "${httpEndpoints.size} unencrypted HTTP/WS endpoint reference(s)",
                    category = "Network",
                    severity = FindingSeverity.HIGH,
                    evidence = httpEndpoints.take(4).joinToString(", ") { it.host },
                    recommendation = "Migrate endpoints to HTTPS/WSS to protect transport confidentiality and integrity."
                )
            )
        }

        val highRiskPerms = permissions.filter { it.riskLevel == FindingSeverity.HIGH || it.riskLevel == FindingSeverity.CRITICAL }
        if (highRiskPerms.isNotEmpty()) {
            findings.add(
                SecurityFinding(
                    id = "SEC-PERMS",
                    title = "${highRiskPerms.size} sensitive permission(s) declared",
                    category = "Permissions",
                    severity = FindingSeverity.MEDIUM,
                    evidence = highRiskPerms.take(6).joinToString(", ") { it.shortName },
                    recommendation = "Review whether each sensitive permission is strictly required or replaceable with zero-permission APIs (e.g. Photo Picker, SAF)."
                )
            )
        }

        val secretHitCount = dexStrings.count { ApkSafetyGuard.looksLikeSecretToken(it) }
        if (secretHitCount > 0) {
            findings.add(
                SecurityFinding(
                    id = "SEC-SECRETS",
                    title = "$secretHitCount potential credential/key pattern(s) detected (redacted)",
                    category = "Secrets",
                    severity = FindingSeverity.HIGH,
                    evidence = "Matched key/token pattern in DEX string pool — actual values are strictly redacted and never exported.",
                    recommendation = "Move sensitive secrets to a backend proxy or short-lived attested tokens rather than embedding them in APK bytecode.",
                    redacted = true
                )
            )
        }

        if (dexStrings.any { it.contains("setJavaScriptEnabled") }) {
            findings.add(
                SecurityFinding(
                    id = "SEC-WEBVIEW",
                    title = "WebView JavaScript execution referenced",
                    category = "WebView",
                    severity = FindingSeverity.LOW,
                    evidence = "Reference to WebSettings.setJavaScriptEnabled found in DEX.",
                    recommendation = "Verify WebView loads only trusted HTTPS origins and disables unnecessary file/content access."
                )
            )
        }

        if (obfuscation.hasDynamicClassLoading) {
            findings.add(
                SecurityFinding(
                    id = "SEC-DCL",
                    title = "Dynamic class loading APIs referenced",
                    category = "Integrity",
                    severity = FindingSeverity.INFO,
                    evidence = "DexClassLoader / PathClassLoader references found.",
                    recommendation = "Confirm dynamic loading targets only verified, platform-compliant modules."
                )
            )
        }

        return findings.sortedBy { it.severity.ordinal }
    }
}
