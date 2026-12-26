package com.example.appxray.engine

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry

/**
 * Security boundary helper for inspecting untrusted APK archives.
 * Enforces Zip Slip path validation, archive size/entry safety caps,
 * cryptographic hashing, and redaction of sensitive credential patterns.
 */
object ApkSafetyGuard {
    const val MAX_ZIP_ENTRIES = 25_000
    const val MAX_SINGLE_ENTRY_BYTES = 28L * 1024L * 1024L // 28 MB safety cap per on-device entry
    const val MAX_DEX_BYTES = 18L * 1024L * 1024L // 18 MB per DEX safety cap for heap safety

    private val SECRET_PATTERNS = listOf(
        Regex("""AIza[0-9A-Za-z\-_]{20,}""") to "AIza[REDACTED]",
        Regex("""sk_live_[0-9A-Za-z]{16,}""") to "sk_live_[REDACTED]",
        Regex("""sk_test_[0-9A-Za-z]{16,}""") to "sk_test_[REDACTED]",
        Regex("""pk_live_[0-9A-Za-z]{16,}""") to "pk_live_[REDACTED]",
        Regex("""AKIA[0-9A-Z]{16}""") to "AKIA[REDACTED]",
        Regex("""ghp_[0-9A-Za-z]{20,}""") to "ghp_[REDACTED]",
        Regex("""eyJ[0-9A-Za-z\-_]+\.[0-9A-Za-z\-_]+\.[0-9A-Za-z\-_]+""") to "[REDACTED_JWT]",
        Regex("""(?i)(bearer\s+)[A-Za-z0-9\-._~+/]+=*""") to "$1[REDACTED]",
        Regex("""(?i)(api[_-]?key|secret|password|client_secret|access_token)\s*[:=]\s*["']?([^"'\s,;]{6,})""") to "$1=[REDACTED]"
    )

    fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.contains('\u0000')) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        val normalized = name.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) return false
        return true
    }

    fun safeChildFile(baseDir: File, relativePath: String): File? {
        if (!isSafeEntryName(relativePath)) return null
        val target = File(baseDir, relativePath)
        val baseCanonical = baseDir.canonicalPath
        val targetCanonical = target.canonicalPath
        return if (targetCanonical == baseCanonical ||
            targetCanonical.startsWith(baseCanonical + File.separator)
        ) {
            target
        } else {
            null
        }
    }

    fun sanitizeZipFileName(raw: String): String {
        return raw.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifEmpty { "export" }
    }

    fun readEntryBytesSafely(stream: InputStream, entry: ZipEntry, maxBytes: Long = MAX_SINGLE_ENTRY_BYTES): ByteArray? {
        if (entry.size > maxBytes) return null
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().toHex()
    }

    fun sha1Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().toHex()
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).toHex()

    fun sha256Colon(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }

    fun sha1Colon(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString(":") { "%02X".format(it) }

    fun redactSecrets(input: String): Pair<String, Boolean> {
        var current = input
        var redacted = false
        for ((pattern, replacement) in SECRET_PATTERNS) {
            if (pattern.containsMatchIn(current)) {
                current = pattern.replace(current, replacement)
                redacted = true
            }
        }
        return current to redacted
    }

    fun looksLikeSecretToken(input: String): Boolean {
        return SECRET_PATTERNS.any { (pattern, _) -> pattern.containsMatchIn(input) }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
