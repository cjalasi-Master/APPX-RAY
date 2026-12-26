package com.example.appxray.engine

import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.EvidenceConfidence
import com.example.appxray.model.NetworkEndpoint
import java.net.URI

object NetworkEndpointAnalyzer {
    private const val MAX_ENDPOINTS = 180

    private val URL_REGEX = Regex("""(?:https?|wss?)://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%\-]{4,240}""")
    private val IPV4_REGEX = Regex("""\b(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b""")

    private val NOISE_HOSTS = setOf(
        "schemas.android.com",
        "www.w3.org",
        "ns.adobe.com",
        "xml.org",
        "apache.org",
        "www.apache.org",
        "schemas.xmlsoap.org",
        "localhost",
        "127.0.0.1",
        "0.0.0.0",
        "example.com",
        "www.example.com"
    )

    fun extractEndpoints(
        dexStrings: List<String>,
        manifestXml: String,
        assetTexts: Map<String, String>,
        classes: List<DexClassInfo>,
        redactSecrets: Boolean = true
    ): List<NetworkEndpoint> {
        val seen = linkedMapOf<String, NetworkEndpoint>()

        fun considerCandidate(raw: String, source: String) {
            if (seen.size >= MAX_ENDPOINTS) return
            val cleaned = raw.trimEnd('.', ',', ';', ')', ']', '"', '\'', '\\', '>')
            val uri = try {
                URI(cleaned)
            } catch (_: Exception) {
                return
            }
            val scheme = uri.scheme?.lowercase() ?: return
            val host = uri.host?.lowercase() ?: return
            if (host in NOISE_HOSTS || host.length < 4 || !host.contains('.')) return
            if (cleaned.contains("%s") && host.contains("%")) return

            val isEncrypted = scheme == "https" || scheme == "wss"
            val defaultPort = when (scheme) {
                "https", "wss" -> 443
                "http", "ws" -> 80
                else -> 0
            }
            val port = if (uri.port > 0) uri.port else defaultPort
            val protocol = when {
                cleaned.lowercase().contains("graphql") -> "GraphQL"
                host.contains("firebase") || host.contains("firestore") -> "Firebase"
                scheme == "wss" -> "WSS"
                scheme == "ws" -> "WS"
                scheme == "https" -> "HTTPS"
                else -> "HTTP"
            }

            val category = classifyCategory(cleaned, host, protocol)
            val provider = identifyProvider(host)
            val (safeUrl, wasRedacted) = if (redactSecrets) ApkSafetyGuard.redactSecrets(cleaned) else cleaned to false
            val key = "${protocol.lowercase()}://$safeUrl"
            if (key !in seen) {
                seen[key] = NetworkEndpoint(
                    url = safeUrl,
                    host = host,
                    protocol = protocol,
                    port = port,
                    isEncrypted = isEncrypted,
                    category = category,
                    provider = provider,
                    sourceComponent = source,
                    discoverySource = "Static Analysis",
                    confidence = if (source == "AndroidManifest.xml") EvidenceConfidence.CONFIRMED else EvidenceConfidence.INFERRED,
                    redacted = wasRedacted
                )
            }
        }

        // 1. Manifest URLs
        URL_REGEX.findAll(manifestXml).forEach { match ->
            considerCandidate(match.value, "AndroidManifest.xml")
        }

        // 2. Asset text/config/JSON/JS URLs
        assetTexts.forEach { (assetPath, text) ->
            URL_REGEX.findAll(text).forEach { match ->
                considerCandidate(match.value, assetPath)
            }
        }

        // 3. DEX strings
        val classHintIndex = classes.take(200).map { it.simpleName }
        dexStrings.forEach { s ->
            if (s.contains("://")) {
                URL_REGEX.findAll(s).forEach { match ->
                    val source = classHintIndex.firstOrNull { clsName ->
                        clsName.length > 4 && (clsName.contains("Api", true) || clsName.contains("Http", true) || clsName.contains("Network", true) || clsName.contains("Service", true))
                    } ?: "DEX String Pool"
                    considerCandidate(match.value, source)
                }
            } else if (seen.size < MAX_ENDPOINTS && s.length in 7..15 && IPV4_REGEX.matches(s.trim())) {
                val ip = s.trim()
                if (!ip.startsWith("127.") && !ip.startsWith("0.") && !ip.startsWith("255.") && !ip.startsWith("224.") && !ip.startsWith("10.0.2.")) {
                    val key = "ip://$ip"
                    if (key !in seen) {
                        seen[key] = NetworkEndpoint(
                            url = ip,
                            host = ip,
                            protocol = "IPv4",
                            port = 0,
                            isEncrypted = false,
                            category = "Hardcoded IP",
                            provider = "Unattributed IP Host",
                            sourceComponent = "DEX String Pool",
                            discoverySource = "Static Analysis",
                            confidence = EvidenceConfidence.UNVERIFIED
                        )
                    }
                }
            }
        }

        return seen.values.sortedWith(
            compareByDescending<NetworkEndpoint> { it.category == "REST API" || it.category == "GraphQL" || it.category == "WebSocket" }
                .thenBy { it.isEncrypted }
                .thenBy { it.host }
        )
    }

    private fun classifyCategory(url: String, host: String, protocol: String): String {
        val lower = url.lowercase()
        return when {
            protocol == "GraphQL" || lower.contains("/graphql") -> "GraphQL"
            protocol == "WS" || protocol == "WSS" -> "WebSocket"
            lower.contains("/api/") || host.startsWith("api.") || host.contains("-api.") -> "REST API"
            host.contains("auth") || lower.contains("/oauth") || lower.contains("/token") -> "Auth Server"
            host.contains("analytics") || host.contains("telemetry") || host.contains("app-measurement") || host.contains("crashlytics") -> "Analytics"
            host.contains("cdn") || host.contains("cloudfront") || host.contains("akamai") || host.contains("fastly") || host.contains("gstatic") -> "CDN"
            host.contains("storage") || host.contains("s3.") || host.contains("blob.core") || host.contains("media") || host.contains("images") -> "Media / Storage"
            host.contains("firebase") || host.contains("googleapis") || host.contains("amazonaws") || host.contains("azure") -> "Cloud Backend"
            host.contains("pay") || host.contains("stripe") || host.contains("flutterwave") || host.contains("safaricom") -> "Payment Gateway"
            host.contains("ads") || host.contains("doubleclick") || host.contains("admob") -> "Advertising"
            else -> "External Link"
        }
    }

    private fun identifyProvider(host: String): String = when {
        host.contains("firebaseio.com") || host.contains("firebaseapp.com") || host.contains("firebase") -> "Google Firebase"
        host.contains("googleapis.com") || host.contains("google.com") || host.contains("gstatic.com") || host.contains("googleusercontent.com") -> "Google Cloud / Services"
        host.contains("doubleclick.net") || host.contains("googlesyndication") -> "Google Ads / AdMob"
        host.contains("amazonaws.com") || host.contains("cloudfront.net") -> "Amazon Web Services"
        host.contains("azure") || host.contains("microsoft.com") || host.contains("windows.net") -> "Microsoft Azure"
        host.contains("facebook.com") || host.contains("fbcdn.net") || host.contains("meta.com") || host.contains("graph.facebook") -> "Meta Platforms"
        host.contains("cloudflare.com") -> "Cloudflare"
        host.contains("stripe.com") -> "Stripe"
        host.contains("paypal.com") -> "PayPal"
        host.contains("sentry.io") -> "Sentry"
        host.contains("onesignal.com") -> "OneSignal"
        host.contains("github.com") || host.contains("githubusercontent.com") -> "GitHub"
        host.contains("mapbox.com") -> "Mapbox"
        host.contains("amplitude.com") -> "Amplitude"
        host.contains("mixpanel.com") -> "Mixpanel"
        else -> host.substringAfterLast("www.")
    }
}
