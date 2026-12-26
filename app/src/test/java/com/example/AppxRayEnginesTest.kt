package com.example

import com.example.appxray.engine.ApkSafetyGuard
import com.example.appxray.engine.BinaryXmlDecoder
import com.example.appxray.engine.NativeLibraryInspector
import com.example.appxray.engine.NetworkEndpointAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AppxRayEnginesTest {

    @Test
    fun zipSlipPathsAreRejected() {
        assertFalse(ApkSafetyGuard.isSafeEntryName("../evil.dex"))
        assertFalse(ApkSafetyGuard.isSafeEntryName("res/../../system/bin"))
        assertFalse(ApkSafetyGuard.isSafeEntryName("/absolute/path.xml"))
        assertTrue(ApkSafetyGuard.isSafeEntryName("classes2.dex"))
        assertTrue(ApkSafetyGuard.isSafeEntryName("lib/arm64-v8a/libnative.so"))
    }

    @Test
    fun secretsAreRedactedInReports() {
        val sample = "https://api.example-svc.io/v1?api_key=supersecretvalue123"
        val (redacted, didRedact) = ApkSafetyGuard.redactSecrets(sample)
        assertTrue(didRedact)
        assertFalse(redacted.contains("supersecretvalue123"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun networkAnalyzerClassifiesEndpointsAndProtocols() {
        val endpoints = NetworkEndpointAnalyzer.extractEndpoints(
            dexStrings = listOf(
                "https://api.github.com/repos/test",
                "http://legacy.internal-service.org/data",
                "wss://stream.myservice.io/socket",
                "https://schemas.android.com/apk/res/android"
            ),
            manifestXml = "",
            assetTexts = emptyMap(),
            classes = emptyList(),
            redactSecrets = true
        )
        assertTrue(endpoints.any { it.host == "api.github.com" && it.isEncrypted && it.protocol == "HTTPS" })
        assertTrue(endpoints.any { it.host == "legacy.internal-service.org" && !it.isEncrypted && it.protocol == "HTTP" })
        assertTrue(endpoints.any { it.host == "stream.myservice.io" && it.protocol == "WSS" })
        assertFalse(endpoints.any { it.host == "schemas.android.com" })
    }

    @Test
    fun nativeInspectorDetectsArm64ElfHeader() {
        val bytes = ByteArray(64)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELF64
        bytes[5] = 1 // Little-Endian
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            position(18)
            putShort(183.toShort()) // EM_AARCH64
        }
        val info = NativeLibraryInspector.inspect("lib/arm64-v8a/libsample.so", bytes)
        assertEquals("ELF64", info.elfClass)
        assertEquals("ARM64 (AArch64)", info.architecture)
        assertEquals("arm64-v8a", info.abi)
    }

    @Test
    fun binaryXmlDecoderPassesThroughPlainXml() {
        val xml = "<?xml version=\"1.0\"?><manifest package=\"com.test\" />"
        assertEquals(xml, BinaryXmlDecoder.decode(xml.toByteArray()))
    }
}
