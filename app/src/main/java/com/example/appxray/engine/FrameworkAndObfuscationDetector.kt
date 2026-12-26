package com.example.appxray.engine

import com.example.appxray.model.ApkEntrySummary
import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.EvidenceConfidence
import com.example.appxray.model.FrameworkDetection
import com.example.appxray.model.NativeLibInfo
import com.example.appxray.model.ObfuscationReport

object FrameworkAndObfuscationDetector {

    fun detectFramework(
        entries: List<ApkEntrySummary>,
        nativeLibs: List<NativeLibInfo>,
        classes: List<DexClassInfo>,
        dexStrings: List<String>,
        kotlinMetadataDetected: Boolean
    ): FrameworkDetection {
        val paths = entries.map { it.path.lowercase() }
        val libNames = nativeLibs.map { it.fileName.lowercase() }.toSet()
        val evidence = mutableListOf<String>()
        val detected = mutableListOf<String>()

        // Flutter / Dart
        val isFlutter = "libflutter.so" in libNames ||
            "libapp.so" in libNames ||
            paths.any { it.contains("flutter_assets/") }
        if (isFlutter) {
            detected.add("Flutter / Dart")
            if ("libflutter.so" in libNames) evidence.add("Found native library libflutter.so")
            if ("libapp.so" in libNames) evidence.add("Found AOT snapshot libapp.so")
            if (paths.any { it.contains("flutter_assets/") }) evidence.add("Found assets/flutter_assets/ bundle")
        }

        // React Native
        val isReactNative = "libreactnativejni.so" in libNames ||
            "libhermes.so" in libNames ||
            "libjsc.so" in libNames ||
            paths.any { it.endsWith("index.android.bundle") }
        if (isReactNative) {
            detected.add("React Native")
            if ("libhermes.so" in libNames) evidence.add("Found Hermes JS engine (libhermes.so)")
            if (paths.any { it.endsWith("index.android.bundle") }) evidence.add("Found assets/index.android.bundle")
        }

        // Unity
        val isUnity = "libunity.so" in libNames ||
            "libil2cpp.so" in libNames ||
            paths.any { it.contains("assets/bin/data/") }
        if (isUnity) {
            detected.add("Unity (IL2CPP / Mono)")
            if ("libunity.so" in libNames) evidence.add("Found libunity.so")
            if ("libil2cpp.so" in libNames) evidence.add("Found libil2cpp.so")
        }

        // Xamarin / .NET MAUI
        val isXamarin = "libmonodroid.so" in libNames ||
            "libmonosgen-2.0.so" in libNames ||
            paths.any { it.startsWith("assemblies/") && it.endsWith(".dll") }
        if (isXamarin) {
            detected.add("Xamarin / .NET MAUI")
            evidence.add("Found Mono runtime or assemblies/*.dll")
        }

        // Cordova / Capacitor / Hybrid WebView
        val isCordova = paths.any { it.contains("assets/www/cordova.js") || it.contains("assets/www/index.html") }
        val isCapacitor = paths.any { it.contains("assets/public/index.html") || it.contains("capacitor.config.json") }
        if (isCapacitor) {
            detected.add("Capacitor (Hybrid Web)")
            evidence.add("Found Capacitor public web bundle")
        } else if (isCordova) {
            detected.add("Apache Cordova (Hybrid Web)")
            evidence.add("Found assets/www/cordova.js or index.html")
        }

        // Jetpack Compose
        val hasCompose = classes.any { it.packageName.startsWith("androidx.compose") } ||
            dexStrings.any { it.contains("androidx.compose.runtime") }
        if (hasCompose) {
            detected.add("Jetpack Compose")
            evidence.add("Detected androidx.compose bytecode references")
        }

        // Native Kotlin vs Java
        if (kotlinMetadataDetected || classes.any { it.packageName.startsWith("kotlin.") }) {
            detected.add("Native Kotlin")
            evidence.add("Detected Kotlin metadata / kotlin.* stdlib classes")
        } else if (classes.isNotEmpty()) {
            detected.add("Native Java / JVM")
            evidence.add("Standard Dalvik bytecode without Kotlin metadata detected")
        }

        val primary = when {
            isFlutter -> "Flutter / Dart"
            isReactNative -> "React Native"
            isUnity -> "Unity"
            isXamarin -> "Xamarin / .NET MAUI"
            isCapacitor -> "Capacitor"
            isCordova -> "Cordova"
            hasCompose -> "Native Kotlin (Compose)"
            kotlinMetadataDetected -> "Native Kotlin"
            else -> "Native Java"
        }

        val reconstructionNote = when (primary) {
            "Flutter / Dart" -> "Dart AOT logic inside libapp.so cannot be reconstructed back to original Dart source on-device. Use asset extraction and desktop Dart snapshot inspection tools where authorised."
            "React Native" -> "JS bundle (index.android.bundle) may be Hermes bytecode or minified JS. Native Android shell and manifest can be inspected normally."
            "Unity" -> "C# game code compiled via IL2CPP into libil2cpp.so cannot be reconstructed into original Unity project scenes on-device."
            "Xamarin / .NET MAUI" -> "Managed .NET assemblies require desktop IL tooling for full inspection; Android manifest and resources remain accessible."
            "Capacitor", "Cordova" -> "Web assets (HTML/CSS/JS) inside assets/ are directly inspectable alongside the native Android bridge shell."
            else -> "DEX structural metadata, manifest, and resources are recovered. Original Kotlin/Java source comments, lambdas, and local variable names are not retained in compiled DEX."
        }

        val confidence = if (evidence.size >= 2 || isFlutter || isReactNative || isUnity) {
            EvidenceConfidence.CONFIRMED
        } else {
            EvidenceConfidence.INFERRED
        }

        return FrameworkDetection(
            primaryFramework = primary,
            confidence = confidence,
            detectedFrameworks = detected.distinct(),
            evidence = evidence.ifEmpty { listOf("Standard APK package layout") },
            reconstructionNote = reconstructionNote
        )
    }

    fun analyzeObfuscation(
        classes: List<DexClassInfo>,
        dexStrings: List<String>,
        entries: List<ApkEntrySummary>
    ): ObfuscationReport {
        val total = classes.size
        val shortCount = classes.count { it.isObfuscatedCandidate }
        val ratio = if (total > 0) ((shortCount * 100.0) / total).toInt().coerceIn(0, 100) else 0

        val hasDynamicLoading = dexStrings.any {
            it.contains("dalvik/system/DexClassLoader") ||
                it.contains("dalvik/system/PathClassLoader") ||
                it.contains("InMemoryDexClassLoader")
        }
        val hasReflection = dexStrings.any {
            it.contains("java/lang/reflect/Method") ||
                it.contains("Class.forName") ||
                it.contains("getDeclaredMethod")
        }
        val hasPackedAssets = entries.any {
            val l = it.path.lowercase()
            l.endsWith(".enc") || l.endsWith(".dat") || l.endsWith(".bin") && it.uncompressedSize > 50_000
        }

        val indicators = mutableListOf<String>()
        if (ratio >= 40) indicators.add("High ratio ($ratio%) of short/renamed class names suggests R8/ProGuard minification.")
        else if (ratio >= 15) indicators.add("Moderate ratio ($ratio%) of short class identifiers detected (partial R8/ProGuard).")
        else indicators.add("Low ratio ($ratio%) of shortened class names; package structure appears mostly readable.")

        if (hasDynamicLoading) indicators.add("Dynamic class loading APIs referenced (DexClassLoader / PathClassLoader).")
        if (hasReflection) indicators.add("Java reflection API references detected.")
        if (hasPackedAssets) indicators.add("Large binary/opaque asset files (.bin/.dat/.enc) detected.")

        val renamedSuggestions = classes.count { it.suggestedAlias != null }

        return ObfuscationReport(
            obfuscationRatioPercent = ratio,
            shortNameClassCount = shortCount,
            totalAnalyzedClasses = total,
            hasDynamicClassLoading = hasDynamicLoading,
            hasReflectionUsage = hasReflection,
            hasEncryptedOrPackedAssets = hasPackedAssets,
            indicators = indicators,
            renamedSuggestionsCount = renamedSuggestions
        )
    }
}
