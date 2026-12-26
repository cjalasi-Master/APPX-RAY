package com.example.appxray.engine

import com.example.appxray.model.NativeLibInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin ELF32/ELF64 binary header & string analyzer for native `.so` libraries.
 * Safely inspects headers without loading or executing untrusted native code.
 */
object NativeLibraryInspector {
    private const val MAX_JNI_EXPORTS = 40
    private const val MAX_STRINGS = 30

    fun inspect(path: String, bytes: ByteArray): NativeLibInfo {
        val parts = path.split('/')
        val abi = if (parts.size >= 3 && parts[0] == "lib") parts[1] else "unknown"
        val fileName = parts.lastOrNull() ?: path
        val sha256 = ApkSafetyGuard.sha256Hex(bytes)

        var elfClass = "Not ELF"
        var architecture = "Unknown"
        var endianness = "Unknown"

        if (bytes.size >= 20 &&
            bytes[0] == 0x7F.toByte() &&
            bytes[1] == 'E'.code.toByte() &&
            bytes[2] == 'L'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            elfClass = when (bytes[4].toInt()) {
                1 -> "ELF32"
                2 -> "ELF64"
                else -> "Unknown"
            }
            val isLittle = bytes[5].toInt() == 1
            endianness = if (isLittle) "Little-Endian" else "Big-Endian"
            val buf = ByteBuffer.wrap(bytes).order(
                if (isLittle) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            )
            buf.position(18)
            val machine = buf.short.toInt() and 0xFFFF
            architecture = when (machine) {
                3 -> "x86 (32-bit)"
                40 -> "ARM (armeabi-v7a)"
                62 -> "x86_64 (64-bit)"
                183 -> "ARM64 (AArch64)"
                243 -> "RISC-V"
                else -> "Machine ID $machine"
            }
        }

        val (jniExports, notableStrings) = scanPrintableTokens(bytes)

        return NativeLibInfo(
            path = path,
            fileName = fileName,
            abi = abi,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256,
            elfClass = elfClass,
            architecture = architecture,
            endianness = endianness,
            jniExports = jniExports,
            notableStrings = notableStrings
        )
    }

    private fun scanPrintableTokens(bytes: ByteArray): Pair<List<String>, List<String>> {
        val jni = linkedSetOf<String>()
        val notable = linkedSetOf<String>()
        val limit = minOf(bytes.size, 2 * 1024 * 1024) // Cap scan at 2 MB per .so for responsive mobile UX
        val sb = StringBuilder()

        for (i in 0 until limit) {
            val c = bytes[i].toInt() and 0xFF
            if (c in 32..126) {
                sb.append(c.toChar())
            } else {
                if (sb.length >= 6) {
                    val token = sb.toString()
                    when {
                        token.startsWith("Java_") && jni.size < MAX_JNI_EXPORTS -> jni.add(token)
                        token.startsWith("JNI_OnLoad") && jni.size < MAX_JNI_EXPORTS -> jni.add(token)
                        notable.size < MAX_STRINGS && isNotableNativeString(token) -> {
                            val (safe, _) = ApkSafetyGuard.redactSecrets(token.take(120))
                            notable.add(safe)
                        }
                    }
                }
                sb.setLength(0)
            }
            if (jni.size >= MAX_JNI_EXPORTS && notable.size >= MAX_STRINGS) break
        }
        return jni.toList() to notable.toList()
    }

    private fun isNotableNativeString(s: String): Boolean {
        val lower = s.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("lib") && lower.endsWith(".so") ||
            lower.contains("flutter") ||
            lower.contains("hermes") ||
            lower.contains("unity") ||
            lower.contains("openssl") ||
            lower.contains("boringssl") ||
            lower.contains("sqlite") ||
            lower.contains("cronet") ||
            lower.contains("dart")
    }
}
