package com.example.appxray.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin Android Binary XML (AXML) decoder.
 * Converts compiled AndroidManifest.xml and res/ *.xml binaries directly
 * into readable, indented XML text without external native binaries.
 */
object BinaryXmlDecoder {
    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103
    private const val RES_XML_CDATA_TYPE = 0x0104

    private const val UTF8_FLAG = 1 shl 8

    private const val TYPE_NULL = 0x00
    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_STRING = 0x03
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_DIMENSION = 0x05
    private const val TYPE_FRACTION = 0x06
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_FIRST_COLOR_INT = 0x1C
    private const val TYPE_LAST_COLOR_INT = 0x1F

    fun decode(bytes: ByteArray): String {
        if (bytes.size < 8) return "<!-- Invalid XML binary: too short (${bytes.size} bytes) -->"
        // If already plain-text XML, return it cleanly
        val head = bytes.copyOfRange(0, minOf(bytes.size, 64)).decodeToString().trimStart()
        if (head.startsWith("<?xml") || head.startsWith("<manifest") || head.startsWith("<")) {
            return bytes.decodeToString()
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.short.toInt() and 0xFFFF
        if (fileType != RES_XML_TYPE) {
            return "<!-- Binary resource format 0x${fileType.toString(16)} (${bytes.size} bytes) -->"
        }
        val headerSize = buf.short.toInt() and 0xFFFF
        buf.int // fileSize
        var offset = headerSize

        var strings = emptyArray<String>()
        val namespaces = mutableMapOf<String, String>() // uri -> prefix
        val pendingNsAttrs = mutableListOf<Pair<String, String>>()
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        var indent = 0
        var iterations = 0

        try {
            while (offset + 8 <= bytes.size && iterations++ < 25_000) {
                buf.position(offset)
                val chunkType = buf.short.toInt() and 0xFFFF
                val chunkHeaderSize = buf.short.toInt() and 0xFFFF
                val chunkSize = buf.int
                if (chunkSize < 8 || offset + chunkSize > bytes.size) break

                when (chunkType) {
                    RES_STRING_POOL_TYPE -> {
                        strings = readStringPool(bytes, offset, chunkHeaderSize, chunkSize)
                    }
                    RES_XML_RESOURCE_MAP_TYPE -> {
                        // Skipped cleanly; names resolved from string pool
                    }
                    RES_XML_START_NAMESPACE_TYPE -> {
                        if (chunkSize >= 24) {
                            buf.position(offset + chunkHeaderSize)
                            val prefixIdx = buf.int
                            val uriIdx = buf.int
                            val prefix = strings.getOrNull(prefixIdx).orEmpty()
                            val uri = strings.getOrNull(uriIdx).orEmpty()
                            if (uri.isNotEmpty()) {
                                namespaces[uri] = prefix
                                pendingNsAttrs.add(prefix to uri)
                            }
                        }
                    }
                    RES_XML_END_NAMESPACE_TYPE -> {
                        if (chunkSize >= 24) {
                            buf.position(offset + chunkHeaderSize)
                            buf.int
                            val uriIdx = buf.int
                            val uri = strings.getOrNull(uriIdx).orEmpty()
                            namespaces.remove(uri)
                        }
                    }
                    RES_XML_START_ELEMENT_TYPE -> {
                        if (chunkSize >= 36) {
                            buf.position(offset + chunkHeaderSize)
                            val nsIdx = buf.int
                            val nameIdx = buf.int
                            val attrStart = buf.short.toInt() and 0xFFFF
                            val attrSize = buf.short.toInt() and 0xFFFF
                            val attrCount = buf.short.toInt() and 0xFFFF
                            val elemName = qualifyName(strings, namespaces, nsIdx, nameIdx)

                            sb.append("  ".repeat(indent.coerceAtMost(12))).append("<").append(elemName)
                            if (pendingNsAttrs.isNotEmpty()) {
                                pendingNsAttrs.forEach { (prefix, uri) ->
                                    val attr = if (prefix.isEmpty()) "xmlns" else "xmlns:$prefix"
                                    sb.append("\n").append("  ".repeat((indent + 1).coerceAtMost(12)))
                                        .append("$attr=\"${escapeXml(uri)}\"")
                                }
                                pendingNsAttrs.clear()
                            }

                            val attrBase = offset + chunkHeaderSize + attrStart
                            val safeAttrSize = if (attrSize >= 20) attrSize else 20
                            for (i in 0 until minOf(attrCount, 128)) {
                                val pos = attrBase + i * safeAttrSize
                                if (pos + 20 > offset + chunkSize) break
                                buf.position(pos)
                                val aNs = buf.int
                                val aName = buf.int
                                val aRawVal = buf.int
                                buf.short // valSize
                                buf.get() // res0
                                val valType = buf.get().toInt() and 0xFF
                                val valData = buf.int

                                val attrKey = qualifyName(strings, namespaces, aNs, aName)
                                val attrValue = formatValue(strings, aRawVal, valType, valData)
                                if (attrCount <= 2) {
                                    sb.append(" $attrKey=\"${escapeXml(attrValue)}\"")
                                } else {
                                    sb.append("\n").append("  ".repeat((indent + 1).coerceAtMost(12)))
                                        .append("$attrKey=\"${escapeXml(attrValue)}\"")
                                }
                            }
                            sb.append(">\n")
                            indent++
                        }
                    }
                    RES_XML_END_ELEMENT_TYPE -> {
                        if (chunkSize >= 24) {
                            indent = (indent - 1).coerceAtLeast(0)
                            buf.position(offset + chunkHeaderSize)
                            val nsIdx = buf.int
                            val nameIdx = buf.int
                            val elemName = qualifyName(strings, namespaces, nsIdx, nameIdx)
                            sb.append("  ".repeat(indent.coerceAtMost(12))).append("</$elemName>\n")
                        }
                    }
                    RES_XML_CDATA_TYPE -> {
                        if (chunkSize >= 20) {
                            buf.position(offset + chunkHeaderSize)
                            val dataIdx = buf.int
                            val text = strings.getOrNull(dataIdx).orEmpty().trim()
                            if (text.isNotEmpty()) {
                                sb.append("  ".repeat(indent.coerceAtMost(12))).append(escapeXml(text)).append("\n")
                            }
                        }
                    }
                }
                offset += chunkSize
            }
        } catch (e: Exception) {
            sb.append("\n<!-- Partial decode warning: ${e.message} -->\n")
        }
        return sb.toString()
    }

    private fun readStringPool(bytes: ByteArray, chunkStart: Int, headerSize: Int, chunkSize: Int): Array<String> {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(chunkStart + 8)
        val stringCount = buf.int
        buf.int // styleCount
        val flags = buf.int
        val stringsStart = buf.int
        buf.int // stylesStart
        val isUtf8 = (flags and UTF8_FLAG) != 0

        if (stringCount <= 0 || stringCount > 100_000) return emptyArray()
        val offsetsPos = chunkStart + headerSize
        val poolDataStart = chunkStart + stringsStart
        val chunkEnd = chunkStart + chunkSize

        return Array(stringCount) { i ->
            val offPos = offsetsPos + i * 4
            if (offPos + 4 > chunkEnd) return@Array ""
            buf.position(offPos)
            val strOffset = buf.int
            val pos = poolDataStart + strOffset
            if (pos < 0 || pos >= chunkEnd) return@Array ""

            if (isUtf8) {
                var p = pos
                // Skip UTF-16 length (1 or 2 bytes)
                if (p >= chunkEnd) return@Array ""
                val u16 = bytes[p].toInt() and 0xFF
                p += if ((u16 and 0x80) != 0) 2 else 1
                if (p >= chunkEnd) return@Array ""
                // Read UTF-8 byte length (1 or 2 bytes)
                val b1 = bytes[p].toInt() and 0xFF
                val len: Int
                if ((b1 and 0x80) != 0 && p + 1 < chunkEnd) {
                    val b2 = bytes[p + 1].toInt() and 0xFF
                    len = ((b1 and 0x7F) shl 8) or b2
                    p += 2
                } else {
                    len = b1
                    p += 1
                }
                val end = (p + len).coerceAtMost(chunkEnd)
                if (end < p) "" else String(bytes, p, end - p, Charsets.UTF_8)
            } else {
                if (pos + 2 > chunkEnd) return@Array ""
                buf.position(pos)
                var len = buf.short.toInt() and 0xFFFF
                var p = pos + 2
                if ((len and 0x8000) != 0 && p + 2 <= chunkEnd) {
                    buf.position(p)
                    val low = buf.short.toInt() and 0xFFFF
                    len = ((len and 0x7FFF) shl 16) or low
                    p += 2
                }
                val byteLen = len * 2
                val end = (p + byteLen).coerceAtMost(chunkEnd)
                if (end < p) "" else String(bytes, p, end - p, Charsets.UTF_16LE)
            }
        }
    }

    private fun qualifyName(
        strings: Array<String>,
        namespaces: Map<String, String>,
        nsIdx: Int,
        nameIdx: Int
    ): String {
        val name = strings.getOrNull(nameIdx).orEmpty().ifEmpty { "item" }
        val nsUri = if (nsIdx >= 0) strings.getOrNull(nsIdx) else null
        val prefix = if (!nsUri.isNullOrEmpty()) namespaces[nsUri] else null
        return if (!prefix.isNullOrEmpty()) "$prefix:$name" else name
    }

    private fun formatValue(
        strings: Array<String>,
        rawValIdx: Int,
        valType: Int,
        valData: Int
    ): String {
        if (rawValIdx in strings.indices) {
            return strings[rawValIdx]
        }
        return when (valType) {
            TYPE_STRING -> strings.getOrNull(valData).orEmpty()
            TYPE_REFERENCE -> "@0x${valData.toUInt().toString(16).padStart(8, '0')}"
            TYPE_ATTRIBUTE -> "?0x${valData.toUInt().toString(16).padStart(8, '0')}"
            TYPE_INT_BOOLEAN -> if (valData != 0) "true" else "false"
            TYPE_INT_DEC -> valData.toString()
            TYPE_INT_HEX -> "0x${valData.toUInt().toString(16)}"
            TYPE_FLOAT -> java.lang.Float.intBitsToFloat(valData).toString()
            TYPE_DIMENSION -> formatComplex(valData, arrayOf("px", "dp", "sp", "pt", "in", "mm"))
            TYPE_FRACTION -> formatComplex(valData, arrayOf("%", "%p"))
            in TYPE_FIRST_COLOR_INT..TYPE_LAST_COLOR_INT -> "#${valData.toUInt().toString(16).padStart(8, '0').uppercase()}"
            TYPE_NULL -> ""
            else -> "0x${valData.toUInt().toString(16)}"
        }
    }

    private fun formatComplex(data: Int, units: Array<String>): String {
        val unitIdx = data and 0x0F
        val mantissa = (data ushr 8) * 1.0
        val radixShifts = floatArrayOf(1f / 128f, 1f / (128f * 256f), 1f / (128f * 65536f), 1f)
        val radix = (data ushr 4) and 0x03
        val value = mantissa * radixShifts.getOrElse(radix) { 1f }
        return "%.1f%s".format(value, units.getOrElse(unitIdx) { "" })
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
