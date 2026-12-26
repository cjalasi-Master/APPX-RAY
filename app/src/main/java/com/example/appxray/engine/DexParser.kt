package com.example.appxray.engine

import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.DexFileSummary
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DexParseResult(
    val summary: DexFileSummary,
    val strings: List<String>,
    val classes: List<DexClassInfo>,
    val typeDescriptors: List<String>
)

/**
 * Pure-Kotlin Dalvik Executable (.dex) binary parser.
 * Parses DEX headers, string_ids, type_ids, method_ids, field_ids, and class_defs
 * across single- and multi-DEX APKs.
 *
 * Clearly distinguishes recovered structural signatures/metadata from original source code.
 */
object DexParser {
    private const val MAX_STRINGS_EXTRACTED = 25_000
    private const val MAX_CLASSES_PER_DEX = 1_200
    private const val MAX_METHODS_PER_CLASS = 40
    private const val MAX_FIELDS_PER_CLASS = 30

    private const val ACC_PUBLIC = 0x0001
    private const val ACC_PRIVATE = 0x0002
    private const val ACC_PROTECTED = 0x0004
    private const val ACC_STATIC = 0x0008
    private const val ACC_FINAL = 0x0010
    private const val ACC_INTERFACE = 0x0200
    private const val ACC_ABSTRACT = 0x0400
    private const val ACC_ENUM = 0x4000

    fun parse(fileName: String, bytes: ByteArray): DexParseResult? {
        if (bytes.size < 112) return null
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != "dex\n") return null
        val version = String(bytes, 4, 3, Charsets.US_ASCII)

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(8)
        val checksum = buf.int.toUInt().toString(16).padStart(8, '0')
        buf.position(32)
        val fileSize = buf.int.toUInt().toLong()
        buf.position(56)
        val stringIdsSize = buf.int
        val stringIdsOff = buf.int
        val typeIdsSize = buf.int
        val typeIdsOff = buf.int
        val protoIdsSize = buf.int
        buf.int // protoIdsOff
        val fieldIdsSize = buf.int
        val fieldIdsOff = buf.int
        val methodIdsSize = buf.int
        val methodIdsOff = buf.int
        val classDefsSize = buf.int
        val classDefsOff = buf.int

        val summary = DexFileSummary(
            fileName = fileName,
            version = version,
            fileSize = fileSize.coerceAtLeast(bytes.size.toLong()),
            checksum = "0x$checksum",
            stringCount = stringIdsSize.coerceAtLeast(0),
            typeCount = typeIdsSize.coerceAtLeast(0),
            protoCount = protoIdsSize.coerceAtLeast(0),
            fieldCount = fieldIdsSize.coerceAtLeast(0),
            methodCount = methodIdsSize.coerceAtLeast(0),
            classDefCount = classDefsSize.coerceAtLeast(0)
        )

        val safeStringsCount = stringIdsSize.coerceIn(0, MAX_STRINGS_EXTRACTED)
        val strings = readStrings(bytes, buf, stringIdsOff, safeStringsCount)
        val fullStringLookup = { idx: Int ->
            if (idx in strings.indices) {
                strings[idx]
            } else if (idx in 0 until stringIdsSize && stringIdsOff + idx * 4 + 4 <= bytes.size) {
                readSingleString(bytes, buf, stringIdsOff + idx * 4)
            } else {
                ""
            }
        }

        val safeTypeCount = typeIdsSize.coerceIn(0, 40_000)
        val types = ArrayList<String>(safeTypeCount)
        for (i in 0 until safeTypeCount) {
            val pos = typeIdsOff + i * 4
            if (pos + 4 > bytes.size) break
            buf.position(pos)
            val descIdx = buf.int
            types.add(fullStringLookup(descIdx))
        }

        // Parse class_defs (32 bytes each)
        val classes = mutableListOf<DexClassInfo>()
        val classesToRead = classDefsSize.coerceIn(0, MAX_CLASSES_PER_DEX)
        for (i in 0 until classesToRead) {
            val pos = classDefsOff + i * 32
            if (pos + 32 > bytes.size) break
            buf.position(pos)
            val classIdx = buf.int
            val accessFlags = buf.int
            val superIdx = buf.int
            val interfacesOff = buf.int
            buf.int // sourceFileIdx
            buf.int // annotationsOff
            val classDataOff = buf.int
            buf.int // staticValuesOff

            val descriptor = types.getOrNull(classIdx) ?: continue
            if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) continue
            val fqn = descriptor.removePrefix("L").removeSuffix(";").replace('/', '.')
            val lastDot = fqn.lastIndexOf('.')
            val pkg = if (lastDot > 0) fqn.substring(0, lastDot) else "(default)"
            val simple = if (lastDot > 0) fqn.substring(lastDot + 1) else fqn

            val superDesc = if (superIdx >= 0) types.getOrNull(superIdx)?.toReadableClassName() else null
            val interfaces = if (interfacesOff > 0) readInterfaces(bytes, buf, interfacesOff, types) else emptyList()

            val (fields, methods) = if (classDataOff > 0 && classDataOff < bytes.size) {
                readClassData(bytes, buf, classDataOff, fieldIdsOff, fieldIdsSize, methodIdsOff, methodIdsSize, types, fullStringLookup)
            } else {
                emptyList<String>() to emptyList()
            }

            val isObf = isObfuscatedName(simple, pkg)
            val alias = if (isObf) suggestReadableAlias(simple, superDesc, interfaces, methods) else null

            classes.add(
                DexClassInfo(
                    descriptor = descriptor,
                    packageName = pkg,
                    simpleName = simple,
                    superClass = superDesc,
                    interfaces = interfaces,
                    accessFlags = formatFlags(accessFlags),
                    dexFile = fileName,
                    methods = methods,
                    fields = fields,
                    isObfuscatedCandidate = isObf,
                    suggestedAlias = alias
                )
            )
        }

        return DexParseResult(
            summary = summary,
            strings = strings,
            classes = classes,
            typeDescriptors = types
        )
    }

    private fun readStrings(bytes: ByteArray, buf: ByteBuffer, stringIdsOff: Int, count: Int): List<String> {
        val result = ArrayList<String>(count)
        for (i in 0 until count) {
            val pos = stringIdsOff + i * 4
            if (pos + 4 > bytes.size) break
            result.add(readSingleString(bytes, buf, pos))
        }
        return result
    }

    private fun readSingleString(bytes: ByteArray, buf: ByteBuffer, idOffset: Int): String {
        if (idOffset < 0 || idOffset + 4 > bytes.size) return ""
        buf.position(idOffset)
        val dataOff = buf.int
        if (dataOff < 0 || dataOff >= bytes.size) return ""
        var p = dataOff
        // Read ULEB128 utf16_size (skip value, advance pointer)
        var shift = 0
        while (p < bytes.size && shift < 35) {
            val b = bytes[p++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val start = p
        val maxEnd = (start + 2048).coerceAtMost(bytes.size)
        while (p < maxEnd && bytes[p].toInt() != 0) {
            p++
        }
        return if (p > start) String(bytes, start, p - start, Charsets.UTF_8) else ""
    }

    private fun readInterfaces(
        bytes: ByteArray,
        buf: ByteBuffer,
        interfacesOff: Int,
        types: List<String>
    ): List<String> {
        if (interfacesOff + 4 > bytes.size) return emptyList()
        buf.position(interfacesOff)
        val size = buf.int.coerceIn(0, 20)
        val list = mutableListOf<String>()
        for (i in 0 until size) {
            val p = interfacesOff + 4 + i * 2
            if (p + 2 > bytes.size) break
            buf.position(p)
            val typeIdx = buf.short.toInt() and 0xFFFF
            types.getOrNull(typeIdx)?.let { list.add(it.toReadableClassName()) }
        }
        return list
    }

    private fun readClassData(
        bytes: ByteArray,
        buf: ByteBuffer,
        offset: Int,
        fieldIdsOff: Int,
        fieldIdsSize: Int,
        methodIdsOff: Int,
        methodIdsSize: Int,
        types: List<String>,
        stringAt: (Int) -> String
    ): Pair<List<String>, List<String>> {
        var cursor = offset
        fun readUleb(): Int {
            var result = 0
            var shift = 0
            while (cursor < bytes.size && shift < 35) {
                val b = bytes[cursor++].toInt() and 0xFF
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            return result
        }

        val staticFieldsSize = readUleb().coerceIn(0, 500)
        val instanceFieldsSize = readUleb().coerceIn(0, 500)
        val directMethodsSize = readUleb().coerceIn(0, 500)
        val virtualMethodsSize = readUleb().coerceIn(0, 500)

        val fields = mutableListOf<String>()
        var fieldIdx = 0
        for (i in 0 until staticFieldsSize) {
            fieldIdx += readUleb()
            val flags = readUleb()
            if (fields.size < MAX_FIELDS_PER_CLASS) {
                fieldLabel(bytes, buf, fieldIdsOff, fieldIdsSize, fieldIdx, types, stringAt, isStatic = (flags and ACC_STATIC) != 0)?.let {
                    fields.add(it)
                }
            }
        }
        fieldIdx = 0
        for (i in 0 until instanceFieldsSize) {
            fieldIdx += readUleb()
            val flags = readUleb()
            if (fields.size < MAX_FIELDS_PER_CLASS) {
                fieldLabel(bytes, buf, fieldIdsOff, fieldIdsSize, fieldIdx, types, stringAt, isStatic = (flags and ACC_STATIC) != 0)?.let {
                    fields.add(it)
                }
            }
        }

        val methods = mutableListOf<String>()
        var methodIdx = 0
        for (i in 0 until directMethodsSize) {
            methodIdx += readUleb()
            val flags = readUleb()
            readUleb() // codeOff
            if (methods.size < MAX_METHODS_PER_CLASS) {
                methodLabel(bytes, buf, methodIdsOff, methodIdsSize, methodIdx, flags, stringAt)?.let {
                    methods.add(it)
                }
            }
        }
        methodIdx = 0
        for (i in 0 until virtualMethodsSize) {
            methodIdx += readUleb()
            val flags = readUleb()
            readUleb() // codeOff
            if (methods.size < MAX_METHODS_PER_CLASS) {
                methodLabel(bytes, buf, methodIdsOff, methodIdsSize, methodIdx, flags, stringAt)?.let {
                    methods.add(it)
                }
            }
        }
        return fields to methods
    }

    private fun fieldLabel(
        bytes: ByteArray,
        buf: ByteBuffer,
        fieldIdsOff: Int,
        fieldIdsSize: Int,
        fieldIdx: Int,
        types: List<String>,
        stringAt: (Int) -> String,
        isStatic: Boolean
    ): String? {
        if (fieldIdx !in 0 until fieldIdsSize) return null
        val pos = fieldIdsOff + fieldIdx * 8
        if (pos + 8 > bytes.size) return null
        buf.position(pos)
        buf.short // classIdx
        val typeIdx = buf.short.toInt() and 0xFFFF
        val nameIdx = buf.int
        val name = stringAt(nameIdx).ifEmpty { return null }
        val typeName = types.getOrNull(typeIdx)?.toReadableClassName()?.substringAfterLast('.') ?: "Any"
        return "${if (isStatic) "static " else ""}$name: $typeName"
    }

    private fun methodLabel(
        bytes: ByteArray,
        buf: ByteBuffer,
        methodIdsOff: Int,
        methodIdsSize: Int,
        methodIdx: Int,
        flags: Int,
        stringAt: (Int) -> String
    ): String? {
        if (methodIdx !in 0 until methodIdsSize) return null
        val pos = methodIdsOff + methodIdx * 8
        if (pos + 8 > bytes.size) return null
        buf.position(pos)
        buf.short // classIdx
        buf.short // protoIdx
        val nameIdx = buf.int
        val name = stringAt(nameIdx).ifEmpty { return null }
        val mod = when {
            (flags and ACC_PUBLIC) != 0 -> "public "
            (flags and ACC_PRIVATE) != 0 -> "private "
            (flags and ACC_PROTECTED) != 0 -> "protected "
            else -> ""
        }
        return "${mod}${if ((flags and ACC_STATIC) != 0) "static " else ""}$name()"
    }

    private fun formatFlags(flags: Int): String {
        val parts = mutableListOf<String>()
        if ((flags and ACC_PUBLIC) != 0) parts.add("public")
        if ((flags and ACC_ABSTRACT) != 0 && (flags and ACC_INTERFACE) == 0) parts.add("abstract")
        if ((flags and ACC_FINAL) != 0) parts.add("final")
        when {
            (flags and ACC_INTERFACE) != 0 -> parts.add("interface")
            (flags and ACC_ENUM) != 0 -> parts.add("enum")
            else -> parts.add("class")
        }
        return parts.joinToString(" ").ifEmpty { "class" }
    }

    private fun isObfuscatedName(simple: String, pkg: String): Boolean {
        val clean = simple.substringBefore('$')
        if (clean.length <= 2 && clean.all { it.isLetter() || it.isDigit() }) return true
        val pkgParts = pkg.split('.')
        if (pkgParts.size >= 2 && pkgParts.last().length == 1 && pkgParts.first().length <= 2) return true
        return false
    }

    private fun suggestReadableAlias(
        original: String,
        superClass: String?,
        interfaces: List<String>,
        methods: List<String>
    ): String {
        val superSimple = superClass?.substringAfterLast('.').orEmpty()
        return when {
            superSimple.contains("Activity") -> "Screen_${original.uppercase()}"
            superSimple.contains("Fragment") -> "Fragment_${original.uppercase()}"
            superSimple.contains("ViewModel") -> "ViewModel_${original.uppercase()}"
            superSimple.contains("Service") -> "Service_${original.uppercase()}"
            superSimple.contains("BroadcastReceiver") -> "Receiver_${original.uppercase()}"
            superSimple.contains("SQLiteOpenHelper") || superSimple.contains("RoomDatabase") -> "Database_${original.uppercase()}"
            interfaces.any { it.contains("Callback") || it.contains("Listener") } -> "Callback_${original.uppercase()}"
            methods.any { it.contains("onBindViewHolder") } -> "Adapter_${original.uppercase()}"
            methods.any { it.contains("onClick") } -> "ClickHandler_${original.uppercase()}"
            else -> "Component_${original.uppercase()} (inferred)"
        }
    }

    fun generateStructuralStub(cls: DexClassInfo): String = buildString {
        appendLine("// ==================================================================")
        appendLine("// APPX RAY — RECONSTRUCTED BYTECODE STRUCTURAL SKELETON")
        appendLine("// Notice: This is NOT original source code. Method bodies are")
        appendLine("// omitted and marked as placeholders requiring developer review.")
        appendLine("// Source DEX: ${cls.dexFile}")
        appendLine("// Original descriptor: ${cls.descriptor}")
        if (cls.isObfuscatedCandidate && cls.suggestedAlias != null) {
            appendLine("// Suggested alias (heuristic, not original): ${cls.suggestedAlias}")
        }
        appendLine("// ==================================================================")
        if (cls.packageName != "(default)") {
            appendLine("package ${cls.packageName}")
            appendLine()
        }
        val header = buildString {
            append(cls.accessFlags.replace("final ", "").replace("public ", "open "))
            append(" ${cls.simpleName}")
            val supers = mutableListOf<String>()
            if (!cls.superClass.isNullOrBlank() && cls.superClass != "java.lang.Object") {
                supers.add("${cls.superClass.substringAfterLast('.')}()")
            }
            cls.interfaces.forEach { supers.add(it.substringAfterLast('.')) }
            if (supers.isNotEmpty()) append(" : ${supers.joinToString(", ")}")
        }
        appendLine("$header {")
        if (cls.fields.isNotEmpty()) {
            appendLine("    // Recovered field declarations")
            cls.fields.forEach { appendLine("    // var $it") }
            appendLine()
        }
        if (cls.methods.isNotEmpty()) {
            appendLine("    // Recovered method signatures (bodies require manual implementation)")
            cls.methods.forEach { method ->
                val cleanName = method.substringAfterLast(' ').removeSuffix("()")
                val safeName = if (cleanName == "<init>" || cleanName == "<clinit>") "// $cleanName" else "fun $cleanName()"
                if (safeName.startsWith("//")) {
                    appendLine("    $safeName // constructor / static initializer")
                } else {
                    appendLine("    $safeName {")
                    appendLine("        TODO(\"Implement recovered signature: $method\")")
                    appendLine("    }")
                }
            }
        } else {
            appendLine("    // No direct/virtual method metadata recovered in capped scan.")
        }
        appendLine("}")
    }

    private fun String.toReadableClassName(): String =
        removePrefix("L").removeSuffix(";").replace('/', '.')
}
