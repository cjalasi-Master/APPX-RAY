package com.example.appxray.engine

import com.example.appxray.model.ApkEntrySummary
import com.example.appxray.model.DatabaseFinding
import com.example.appxray.model.DetectedServiceSdk
import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.EvidenceConfidence
import com.example.appxray.model.NetworkEndpoint

object SdkAndDatabaseDetector {

    private data class SdkRule(
        val name: String,
        val provider: String,
        val category: String,
        val prefix: String,
        val permissions: List<String> = emptyList(),
        val domains: List<String> = emptyList(),
        val configFiles: List<String> = emptyList(),
        val docsUrl: String,
        val license: String
    )

    private val SDK_RULES = listOf(
        SdkRule("Firebase Authentication", "Google", "Authentication", "com.google.firebase.auth", listOf("INTERNET"), listOf("identitytoolkit.googleapis.com"), listOf("google-services.json"), "https://firebase.google.com/docs/auth", "Apache-2.0"),
        SdkRule("Firebase Cloud Firestore", "Google", "Cloud Database", "com.google.firebase.firestore", listOf("INTERNET"), listOf("firestore.googleapis.com"), listOf("google-services.json"), "https://firebase.google.com/docs/firestore", "Apache-2.0"),
        SdkRule("Firebase Realtime DB", "Google", "Cloud Database", "com.google.firebase.database", listOf("INTERNET"), listOf("firebaseio.com"), listOf("google-services.json"), "https://firebase.google.com/docs/database", "Apache-2.0"),
        SdkRule("Firebase Cloud Messaging", "Google", "Push Notifications", "com.google.firebase.messaging", listOf("POST_NOTIFICATIONS", "INTERNET"), listOf("fcm.googleapis.com"), listOf("google-services.json"), "https://firebase.google.com/docs/cloud-messaging", "Apache-2.0"),
        SdkRule("Firebase Analytics", "Google", "Analytics", "com.google.firebase.analytics", listOf("INTERNET", "ACCESS_NETWORK_STATE"), listOf("app-measurement.com"), listOf("google-services.json"), "https://firebase.google.com/docs/analytics", "Google Play Terms"),
        SdkRule("Firebase Crashlytics", "Google", "Crash Reporting", "com.google.firebase.crashlytics", listOf("INTERNET"), listOf("firebasecrashlytics.googleapis.com"), listOf("google-services.json"), "https://firebase.google.com/docs/crashlytics", "Apache-2.0"),
        SdkRule("Firebase AI Logic", "Google", "AI / LLM", "com.google.firebase.ai", listOf("INTERNET"), listOf("firebasevertexai.googleapis.com"), listOf("firebase_applet_config.xml"), "https://firebase.google.com/docs/ai-logic", "Apache-2.0"),
        SdkRule("Firebase App Check", "Google", "Security", "com.google.firebase.appcheck", listOf("INTERNET"), listOf("firebaseappcheck.googleapis.com"), emptyList(), "https://firebase.google.com/docs/app-check", "Apache-2.0"),
        SdkRule("Google Maps SDK", "Google", "Maps & Location", "com.google.android.gms.maps", listOf("ACCESS_FINE_LOCATION", "INTERNET"), listOf("maps.googleapis.com"), emptyList(), "https://developers.google.com/maps/documentation/android-sdk", "Google Maps Terms"),
        SdkRule("Google Play Services", "Google", "Platform SDK", "com.google.android.gms", listOf("INTERNET"), listOf("googleapis.com"), emptyList(), "https://developers.google.com/android", "Google Play Terms"),
        SdkRule("Google Sign-In / Credential Manager", "Google", "Authentication", "com.google.android.libraries.identity", listOf("INTERNET"), listOf("accounts.google.com"), emptyList(), "https://developer.android.com/identity/sign-in", "Apache-2.0"),
        SdkRule("Google Mobile Ads (AdMob)", "Google", "Advertising", "com.google.android.gms.ads", listOf("INTERNET", "AD_ID"), listOf("googlesyndication.com", "doubleclick.net"), emptyList(), "https://developers.google.com/admob/android", "Google Ads Terms"),
        SdkRule("Meta / Facebook SDK", "Meta", "Social / Analytics", "com.facebook", listOf("INTERNET"), listOf("graph.facebook.com"), emptyList(), "https://developers.facebook.com/docs/android", "Meta Platform License"),
        SdkRule("Stripe Payments SDK", "Stripe", "Payments", "com.stripe.android", listOf("INTERNET"), listOf("api.stripe.com"), emptyList(), "https://docs.stripe.com/payments/accept-a-payment?platform=android", "MIT"),
        SdkRule("PayPal SDK", "PayPal", "Payments", "com.paypal", listOf("INTERNET"), listOf("api.paypal.com"), emptyList(), "https://developer.paypal.com/docs/", "Commercial"),
        SdkRule("Flutterwave / Paystack", "Fintech", "Payments", "com.flutterwave", listOf("INTERNET"), listOf("api.flutterwave.com"), emptyList(), "https://developer.flutterwave.com/", "MIT/Commercial"),
        SdkRule("Paystack SDK", "Paystack", "Payments", "co.paystack", listOf("INTERNET"), listOf("api.paystack.co"), emptyList(), "https://paystack.com/docs/", "MIT"),
        SdkRule("OkHttp", "Square", "Networking", "okhttp3", listOf("INTERNET"), emptyList(), emptyList(), "https://square.github.io/okhttp/", "Apache-2.0"),
        SdkRule("Retrofit", "Square", "Networking / REST", "retrofit2", listOf("INTERNET"), emptyList(), emptyList(), "https://square.github.io/retrofit/", "Apache-2.0"),
        SdkRule("Ktor Client", "JetBrains", "Networking", "io.ktor", listOf("INTERNET"), emptyList(), emptyList(), "https://ktor.io/docs/client.html", "Apache-2.0"),
        SdkRule("Room Persistence", "AndroidX", "Local Database", "androidx.room", emptyList(), emptyList(), emptyList(), "https://developer.android.com/training/data-storage/room", "Apache-2.0"),
        SdkRule("Realm Database", "MongoDB", "Local Database", "io.realm", emptyList(), emptyList(), emptyList(), "https://www.mongodb.com/docs/realm/", "Apache-2.0"),
        SdkRule("DataStore Preferences", "AndroidX", "Local Storage", "androidx.datastore", emptyList(), emptyList(), emptyList(), "https://developer.android.com/topic/libraries/architecture/datastore", "Apache-2.0"),
        SdkRule("Jetpack Compose", "AndroidX", "UI Framework", "androidx.compose", emptyList(), emptyList(), emptyList(), "https://developer.android.com/compose", "Apache-2.0"),
        SdkRule("Coil Image Loader", "Coil", "Media / Images", "coil", listOf("INTERNET"), emptyList(), emptyList(), "https://coil-kt.github.io/coil/", "Apache-2.0"),
        SdkRule("Glide Image Loader", "Bumptech", "Media / Images", "com.bumptech.glide", listOf("INTERNET"), emptyList(), emptyList(), "https://bumptech.github.io/glide/", "BSD / Apache-2.0"),
        SdkRule("Lottie Animations", "Airbnb", "Media / UI", "com.airbnb.lottie", emptyList(), emptyList(), emptyList(), "https://airbnb.io/lottie/", "Apache-2.0"),
        SdkRule("Media3 / ExoPlayer", "Google", "Media Streaming", "androidx.media3", listOf("INTERNET"), emptyList(), emptyList(), "https://developer.android.com/media/media3", "Apache-2.0"),
        SdkRule("CameraX", "AndroidX", "Camera / Media", "androidx.camera", listOf("CAMERA"), emptyList(), emptyList(), "https://developer.android.com/media/camera/camerax", "Apache-2.0"),
        SdkRule("Sentry Crash Reporting", "Sentry", "Crash Reporting", "io.sentry", listOf("INTERNET"), listOf("sentry.io"), emptyList(), "https://docs.sentry.io/platforms/android/", "MIT"),
        SdkRule("OneSignal Push", "OneSignal", "Push Notifications", "com.onesignal", listOf("POST_NOTIFICATIONS", "INTERNET"), listOf("onesignal.com"), emptyList(), "https://documentation.onesignal.com/docs/android-sdk-setup", "MIT"),
        SdkRule("Unity Ads", "Unity", "Advertising", "com.unity3d.ads", listOf("INTERNET"), listOf("unityads.unity3d.com"), emptyList(), "https://docs.unity.com/ads/", "Commercial"),
        SdkRule("AppLovin MAX", "AppLovin", "Advertising", "com.applovin", listOf("INTERNET"), listOf("applovin.com"), emptyList(), "https://developers.applovin.com/", "Commercial"),
        SdkRule("Dagger / Hilt DI", "Google", "Dependency Injection", "dagger", emptyList(), emptyList(), emptyList(), "https://dagger.dev/hilt/", "Apache-2.0"),
        SdkRule("Koin DI", "Kotzilla", "Dependency Injection", "org.koin", emptyList(), emptyList(), emptyList(), "https://insert-koin.io/", "Apache-2.0"),
        SdkRule("Kotlin Coroutines", "JetBrains", "Concurrency", "kotlinx.coroutines", emptyList(), emptyList(), emptyList(), "https://kotlinlang.org/docs/coroutines-overview.html", "Apache-2.0"),
        SdkRule("Kotlinx Serialization", "JetBrains", "Serialization", "kotlinx.serialization", emptyList(), emptyList(), emptyList(), "https://github.com/Kotlin/kotlinx.serialization", "Apache-2.0"),
        SdkRule("Moshi JSON", "Square", "Serialization", "com.squareup.moshi", emptyList(), emptyList(), emptyList(), "https://github.com/square/moshi", "Apache-2.0"),
        SdkRule("Gson JSON", "Google", "Serialization", "com.google.gson", emptyList(), emptyList(), emptyList(), "https://github.com/google/gson", "Apache-2.0"),
        SdkRule("WorkManager", "AndroidX", "Background Work", "androidx.work", emptyList(), emptyList(), emptyList(), "https://developer.android.com/topic/libraries/architecture/workmanager", "Apache-2.0"),
        SdkRule("ML Kit", "Google", "On-Device ML", "com.google.mlkit", emptyList(), emptyList(), emptyList(), "https://developers.google.com/ml-kit", "Google Terms"),
        SdkRule("Mapbox Maps", "Mapbox", "Maps & Location", "com.mapbox", listOf("ACCESS_FINE_LOCATION", "INTERNET"), listOf("api.mapbox.com"), emptyList(), "https://docs.mapbox.com/android/", "Mapbox License")
    )

    fun detectServices(
        classes: List<DexClassInfo>,
        typeDescriptors: List<String>,
        entries: List<ApkEntrySummary>,
        endpoints: List<NetworkEndpoint>
    ): List<DetectedServiceSdk> {
        val allTypeNames = (classes.map { it.packageName + "." + it.simpleName } +
            typeDescriptors.map { it.removePrefix("L").removeSuffix(";").replace('/', '.') })
        val entryPaths = entries.map { it.path.lowercase() }
        val endpointHosts = endpoints.map { it.host.lowercase() }

        return SDK_RULES.mapNotNull { rule ->
            val matchCount = allTypeNames.count { it.startsWith(rule.prefix) }
            val domainActive = rule.domains.any { d -> endpointHosts.any { it.contains(d) } }
            val configFound = rule.configFiles.any { cf -> entryPaths.any { it.endsWith(cf.lowercase()) } }

            if (matchCount == 0 && !domainActive && !configFound) return@mapNotNull null

            val status = if (domainActive || matchCount >= 8) "Active Reference" else "SDK Present / Referenced"
            val confidence = if (matchCount >= 3 || (matchCount > 0 && domainActive)) {
                EvidenceConfidence.CONFIRMED
            } else {
                EvidenceConfidence.INFERRED
            }
            DetectedServiceSdk(
                name = rule.name,
                provider = rule.provider,
                category = rule.category,
                matchedPackagePrefix = rule.prefix,
                status = status,
                confidence = confidence,
                requiredPermissions = rule.permissions,
                relatedDomains = rule.domains,
                configFiles = rule.configFiles.filter { cf -> entryPaths.any { it.endsWith(cf.lowercase()) } },
                docsUrl = rule.docsUrl,
                licenseHint = rule.license,
                evidenceCount = matchCount
            )
        }.sortedWith(
            compareByDescending<DetectedServiceSdk> { it.status == "Active Reference" }
                .thenByDescending { it.evidenceCount }
        )
    }

    fun detectDatabases(
        classes: List<DexClassInfo>,
        dexStrings: List<String>,
        entries: List<ApkEntrySummary>
    ): List<DatabaseFinding> {
        val findings = mutableListOf<DatabaseFinding>()

        // 1. Embedded SQLite/DB files in assets/res
        entries.filter {
            val l = it.path.lowercase()
            l.endsWith(".db") || l.endsWith(".sqlite") || l.endsWith(".sqlite3") || l.endsWith(".realm")
        }.take(20).forEach { entry ->
            findings.add(
                DatabaseFinding(
                    name = entry.path.substringAfterLast('/'),
                    kind = "Embedded DB Asset",
                    location = entry.path,
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Bundled database file (${entry.uncompressedSize} bytes). No private user runtime records are accessed.",
                    tablesOrCollections = emptyList()
                )
            )
        }

        // 2. Room Database classes
        val roomClasses = classes.filter {
            it.superClass?.contains("RoomDatabase") == true || it.simpleName.endsWith("Database_Impl")
        }
        roomClasses.take(15).forEach { cls ->
            val tables = dexStrings
                .filter { it.startsWith("CREATE TABLE") && it.length < 200 }
                .mapNotNull { Regex("""CREATE TABLE (?:IF NOT EXISTS )?[`"]?([A-Za-z0-9_]+)[`"]?""").find(it)?.groupValues?.get(1) }
                .distinct()
                .take(20)
            findings.add(
                DatabaseFinding(
                    name = cls.simpleName,
                    kind = "Room Database",
                    location = "${cls.packageName}.${cls.simpleName} (${cls.dexFile})",
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Recovered RoomDatabase subclass definition. Structural analysis only.",
                    tablesOrCollections = tables
                )
            )
        }

        // 3. SQLiteOpenHelper subclasses
        classes.filter { it.superClass?.contains("SQLiteOpenHelper") == true }.take(10).forEach { cls ->
            findings.add(
                DatabaseFinding(
                    name = cls.simpleName,
                    kind = "SQLiteOpenHelper",
                    location = "${cls.packageName}.${cls.simpleName}",
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Direct SQLite helper subclass identified in bytecode.",
                    tablesOrCollections = emptyList()
                )
            )
        }

        // 4. SharedPreferences usage
        val prefNames = dexStrings
            .filter { it.endsWith("_preferences") || it.contains("prefs") || it.contains("settings_store") }
            .filter { it.length in 4..45 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-' } }
            .distinct()
            .take(12)
        if (dexStrings.any { it.contains("SharedPreferences") || it.contains("getSharedPreferences") } || prefNames.isNotEmpty()) {
            findings.add(
                DatabaseFinding(
                    name = "SharedPreferences",
                    kind = "SharedPreferences",
                    location = "DEX bytecode references",
                    confidence = EvidenceConfidence.INFERRED,
                    details = "Local key-value preference references detected. Runtime values are sandboxed and never read.",
                    tablesOrCollections = prefNames
                )
            )
        }

        // 5. DataStore references
        if (classes.any { it.packageName.startsWith("androidx.datastore") }) {
            findings.add(
                DatabaseFinding(
                    name = "Jetpack DataStore",
                    kind = "DataStore",
                    location = "androidx.datastore.*",
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Modern Proto/Preferences DataStore library referenced in package.",
                    tablesOrCollections = emptyList()
                )
            )
        }

        // 6. Firestore / Realtime Database hints
        if (classes.any { it.packageName.startsWith("com.google.firebase.firestore") }) {
            findings.add(
                DatabaseFinding(
                    name = "Cloud Firestore References",
                    kind = "Firestore Ref",
                    location = "com.google.firebase.firestore.*",
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Cloud Firestore SDK detected. Remote database contents cannot be inspected from APK.",
                    tablesOrCollections = emptyList()
                )
            )
        }
        if (classes.any { it.packageName.startsWith("com.google.firebase.database") }) {
            findings.add(
                DatabaseFinding(
                    name = "Firebase Realtime Database",
                    kind = "Realtime DB",
                    location = "com.google.firebase.database.*",
                    confidence = EvidenceConfidence.CONFIRMED,
                    details = "Realtime Database SDK detected. Backend security rules restrict external access.",
                    tablesOrCollections = emptyList()
                )
            )
        }

        return findings
    }
}
