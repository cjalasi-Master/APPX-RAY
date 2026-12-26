package com.example.appxray.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.example.appxray.model.AppSourceType
import com.example.appxray.model.FindingSeverity
import com.example.appxray.model.InstalledAppSummary
import com.example.appxray.model.PermissionInfoModel
import com.example.appxray.model.SigningCertInfo
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Queries installed applications via PackageManager (respecting Android version
 * visibility rules) and supports safe read-only importing of external APK files via SAF.
 */
class InstalledAppsRepository(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun loadInstalledApps(includeSystem: Boolean = false): List<InstalledAppSummary> {
        val packages: List<PackageInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        return packages.mapNotNull { pkg ->
            val ai = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) return@mapNotNull null
            buildSummary(pkg, ai, isSystem, AppSourceType.INSTALLED)
        }.sortedBy { it.appName.lowercase(Locale.US) }
    }

    fun getAppIcon(packageName: String, apkPath: String? = null): Drawable? {
        return try {
            if (apkPath != null && File(apkPath).exists() && !isInstalled(packageName)) {
                val info = getArchivePackageInfo(apkPath, 0)
                info?.applicationInfo?.apply {
                    sourceDir = apkPath
                    publicSourceDir = apkPath
                }?.loadIcon(pm)
            } else {
                pm.getApplicationIcon(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun importApkFromUri(uri: Uri): InstalledAppSummary? {
        val importDir = File(context.cacheDir, "imported_apks").apply { mkdirs() }
        val targetFile = File(importDir, "import_${System.currentTimeMillis()}.apk")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    val maxBytes = 250L * 1024L * 1024L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) {
                            targetFile.delete()
                            return null
                        }
                        output.write(buf, 0, n)
                    }
                }
            } ?: return null

            val pkgInfo = getArchivePackageInfo(targetFile.absolutePath, 0) ?: run {
                targetFile.delete()
                return null
            }
            val ai = pkgInfo.applicationInfo?.apply {
                sourceDir = targetFile.absolutePath
                publicSourceDir = targetFile.absolutePath
            } ?: return null

            buildSummary(pkgInfo, ai, isSystem = false, sourceType = AppSourceType.IMPORTED_APK)
        } catch (_: Exception) {
            targetFile.delete()
            null
        }
    }

    fun readSigningCertificates(app: InstalledAppSummary): List<SigningCertInfo> {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val pkgInfo: PackageInfo = (if (app.sourceType == AppSourceType.IMPORTED_APK) {
                getArchivePackageInfo(app.sourceDir, flags)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, flags)
            }) ?: return emptyList()

            val certBytesList: List<Pair<ByteArray, String>> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                val sigs = when {
                    signingInfo == null -> emptyArray()
                    signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners ?: emptyArray()
                    else -> signingInfo.signingCertificateHistory ?: emptyArray()
                }
                sigs.map { it.toByteArray() to "v2/v3+ SigningInfo" }
            } else {
                @Suppress("DEPRECATION")
                (pkgInfo.signatures ?: emptyArray()).map { it.toByteArray() to "v1 Legacy Signature" }
            }

            val factory = CertificateFactory.getInstance("X.509")
            certBytesList.mapNotNull { (bytes, scheme) ->
                try {
                    val x509 = factory.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
                    SigningCertInfo(
                        subject = x509.subjectX500Principal.name,
                        issuer = x509.issuerX500Principal.name,
                        serialNumber = x509.serialNumber.toString(16).uppercase(),
                        algorithm = x509.sigAlgName,
                        sha256 = ApkSafetyGuard.sha256Colon(bytes),
                        sha1 = ApkSafetyGuard.sha1Colon(bytes),
                        validFrom = dateFmt.format(x509.notBefore),
                        validUntil = dateFmt.format(x509.notAfter),
                        signatureScheme = scheme
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun readRequestedPermissions(app: InstalledAppSummary): List<PermissionInfoModel> {
        return try {
            val pkgInfo = if (app.sourceType == AppSourceType.IMPORTED_APK) {
                getArchivePackageInfo(app.sourceDir, PackageManager.GET_PERMISSIONS)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            }
            (pkgInfo?.requestedPermissions ?: emptyArray()).distinct().sorted().map { classifyPermission(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun buildSummary(
        pkg: PackageInfo,
        ai: ApplicationInfo,
        isSystem: Boolean,
        sourceType: AppSourceType
    ): InstalledAppSummary {
        val label = try {
            pm.getApplicationLabel(ai).toString().ifBlank { pkg.packageName }
        } catch (_: Exception) {
            pkg.packageName
        }
        val sourceDir = ai.sourceDir.orEmpty()
        val splits = ai.splitSourceDirs?.toList().orEmpty()
        val totalSize = (listOf(sourceDir) + splits)
            .map { File(it) }
            .filter { it.exists() }
            .sumOf { it.length() }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkg.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0
        val arch = detectArchitectureQuick(sourceDir, splits, ai.nativeLibraryDir)
        val installer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && sourceType == AppSourceType.INSTALLED) {
                pm.getInstallSourceInfo(pkg.packageName).installingPackageName
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        return InstalledAppSummary(
            appName = label,
            packageName = pkg.packageName,
            versionName = pkg.versionName ?: "—",
            versionCode = versionCode,
            isSystemApp = isSystem,
            sourceDir = sourceDir,
            splitSourceDirs = splits,
            totalSizeBytes = totalSize,
            firstInstallTime = pkg.firstInstallTime,
            lastUpdateTime = pkg.lastUpdateTime,
            minSdk = minSdk,
            targetSdk = ai.targetSdkVersion,
            architectureLabel = arch,
            sourceType = sourceType,
            installerPackage = installer
        )
    }

    private fun detectArchitectureQuick(sourceDir: String, splits: List<String>, nativeLibDir: String?): String {
        val abis = linkedSetOf<String>()
        if (!nativeLibDir.isNullOrBlank()) {
            val l = nativeLibDir.lowercase()
            if (l.contains("arm64")) abis.add("arm64-v8a")
            else if (l.contains("arm")) abis.add("armeabi-v7a")
            if (l.contains("x86_64")) abis.add("x86_64")
            else if (l.contains("x86")) abis.add("x86")
        }
        if (abis.isEmpty()) {
            (listOf(sourceDir) + splits.take(4)).forEach { path ->
                val f = File(path)
                if (f.exists()) {
                    try {
                        ZipFile(f).use { zip ->
                            val entries = zip.entries()
                            var scanned = 0
                            while (entries.hasMoreElements() && scanned++ < 300) {
                                val name = entries.nextElement().name
                                if (name.startsWith("lib/")) {
                                    val abi = name.removePrefix("lib/").substringBefore('/')
                                    if (abi.isNotBlank()) abis.add(abi)
                                }
                            }
                        }
                    } catch (_: Exception) { }
                }
            }
        }
        return when {
            abis.isEmpty() -> "Pure DEX (64/32)"
            abis.any { it.contains("64") } && abis.any { !it.contains("64") } -> "64/32-bit (${abis.joinToString()})"
            abis.any { it.contains("64") } -> "64-bit (${abis.joinToString()})"
            else -> "32-bit (${abis.joinToString()})"
        }
    }

    private fun getArchivePackageInfo(path: String, flags: Int): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, flags)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isInstalled(packageName: String): Boolean = try {
        pm.getApplicationInfo(packageName, 0)
        true
    } catch (_: Exception) {
        false
    }

    companion object {
        fun classifyPermission(name: String): PermissionInfoModel {
            val shortName = name.substringAfterLast('.')
            val (category, risk, desc) = when (shortName) {
                "INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE" ->
                    Triple("Network", FindingSeverity.INFO, "Allows network connectivity checks or internet access.")
                "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION" ->
                    Triple("Location", FindingSeverity.HIGH, "Accesses approximate, precise, or background device location.")
                "CAMERA" ->
                    Triple("Hardware", FindingSeverity.HIGH, "Accesses device camera hardware.")
                "RECORD_AUDIO" ->
                    Triple("Hardware", FindingSeverity.HIGH, "Records audio via the device microphone.")
                "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS" ->
                    Triple("Identity", FindingSeverity.HIGH, "Reads or writes user contacts / account identifiers.")
                "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "READ_CALL_LOG" ->
                    Triple("Communications", FindingSeverity.CRITICAL, "Sensitive SMS or call log permission.")
                "QUERY_ALL_PACKAGES" ->
                    Triple("Package Visibility", FindingSeverity.HIGH, "Grants visibility into all installed apps.")
                "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE" ->
                    Triple("Storage", FindingSeverity.HIGH, "Broad device storage access.")
                "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO" ->
                    Triple("Media", FindingSeverity.MEDIUM, "Reads shared media collections.")
                "POST_NOTIFICATIONS" ->
                    Triple("Notifications", FindingSeverity.LOW, "Posts notifications to the system shade.")
                "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_SPECIAL_USE" ->
                    Triple("Background", FindingSeverity.LOW, "Runs foreground services visible to the user.")
                "VIBRATE", "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED" ->
                    Triple("System", FindingSeverity.INFO, "Standard device utility or boot receiver permission.")
                "AD_ID" ->
                    Triple("Advertising", FindingSeverity.MEDIUM, "Accesses the advertising identifier.")
                "BIND_VPN_SERVICE" ->
                    Triple("Network", FindingSeverity.HIGH, "VPN service binding permission.")
                else ->
                    Triple("Other", FindingSeverity.LOW, "Application or platform permission.")
            }
            return PermissionInfoModel(name, shortName, category, risk, desc)
        }
    }
}
