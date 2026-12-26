package com.example.appxray.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.appxray.engine.DexParser
import com.example.appxray.model.DexClassInfo
import com.example.appxray.model.FullAnalysisReport
import com.example.appxray.ui.AiUiState
import com.example.appxray.ui.components.CodeBlock
import com.example.appxray.ui.components.EmptyWorkspaceCard
import com.example.appxray.ui.components.MonospaceFont
import com.example.appxray.ui.components.NoticeBanner
import com.example.appxray.ui.components.StatusPill
import com.example.appxray.ui.components.StudioCard
import com.example.appxray.ui.components.formatBytes
import com.example.appxray.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppxRayColors

@Composable
fun CodeExplorerScreen(
    report: FullAnalysisReport?,
    aiState: AiUiState,
    aiPromptDraft: String,
    onAiPromptChange: (String) -> Unit,
    onAskAi: (String, String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val sem = LocalAppxRayColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var inspectedClass by remember { mutableStateOf<DexClassInfo?>(null) }

    val tabs = listOf("DEX Classes", "Manifest XML", "Native (.so)", "Resources", "AI Assistant")

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }

        if (report == null && selectedTab != 4) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                EmptyWorkspaceCard(
                    title = "No Code Loaded",
                    subtitle = "Analyse an installed app or import an APK to inspect multidex class structures, decoded AXML manifests, native ELF libraries, and resources.",
                    actionLabel = "Select Application",
                    onAction = { onNavigate(AppRoutes.APPS) }
                )
            }
            return@Column
        }

        when (selectedTab) {
            0 -> {
                val r = report!!
                val filtered = remember(r.classes, searchQuery) {
                    if (searchQuery.isBlank()) r.classes
                    else {
                        val q = searchQuery.lowercase()
                        r.classes.filter {
                            it.simpleName.lowercase().contains(q) ||
                                it.packageName.lowercase().contains(q) ||
                                it.methods.any { m -> m.lowercase().contains(q) }
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        NoticeBanner(
                            text = "Showing structural DEX metadata (${r.dexFiles.size} DEX file(s), ${r.classes.size} classes parsed). Code views below are reconstructed structural skeletons — NOT original source code.",
                            accent = sem.warning
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth().testTag("code_search_input"),
                            placeholder = { Text("Search class, package, or method") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true
                        )
                    }
                    if (inspectedClass != null) {
                        item {
                            val stub = remember(inspectedClass) { DexParser.generateStructuralStub(inspectedClass!!) }
                            StudioCard(borderColor = MaterialTheme.colorScheme.primary) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(inspectedClass!!.simpleName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { inspectedClass = null }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Close skeleton viewer")
                                    }
                                }
                                CodeBlock(text = stub, title = "${inspectedClass!!.dexFile} • Reconstructed Skeleton")
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        val prompt = "Explain the likely responsibility, relationships, and reconstruction guidance for this reconstructed DEX class skeleton:\n\n$stub"
                                        selectedTab = 4
                                        onAskAi(prompt, inspectedClass!!.simpleName)
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("explain_class_ai_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Explain with AI")
                                }
                            }
                        }
                    }
                    items(filtered.take(150), key = { "${it.dexFile}:${it.descriptor}" }) { cls ->
                        StudioCard(onClick = { inspectedClass = cls }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(cls.simpleName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusPill(cls.dexFile, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                if (cls.isObfuscatedCandidate) {
                                    StatusPill("OBF", sem.warning, sem.warningContainer)
                                }
                            }
                            Text(cls.packageName, fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${cls.accessFlags} • ${cls.methods.size} methods • ${cls.fields.size} fields" +
                                    (cls.suggestedAlias?.let { " • Alias: $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            1 -> {
                val r = report!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("${r.components.size} Components", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            StatusPill("${r.permissions.size} Perms", sem.warning, sem.warningContainer)
                            if (r.kotlinMetadataDetected) StatusPill("Kotlin", sem.verified, sem.verifiedContainer)
                        }
                    }
                    item {
                        CodeBlock(
                            text = r.manifestXml.take(18_000),
                            title = "AndroidManifest.xml (Decoded from AXML)"
                        )
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                selectedTab = 4
                                onAskAi(
                                    "Audit and summarize the key components, entry points, and risks in this decoded AndroidManifest.xml:\n\n${r.manifestXml.take(6000)}",
                                    "Manifest Audit"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ask AI to Explain Manifest")
                        }
                    }
                }
            }

            2 -> {
                val r = report!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        NoticeBanner(
                            text = "ELF32/ELF64 headers and JNI exports are parsed safely without executing native code. Full C/C++ disassembly requires a desktop Ghidra companion.",
                            accent = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (r.nativeLibs.isEmpty()) {
                        item {
                            StudioCard {
                                Text("No native .so libraries found in this APK.", style = MaterialTheme.typography.titleSmall)
                                Text("This package uses pure Dalvik/DEX bytecode.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(r.nativeLibs, key = { it.path }) { lib ->
                            StudioCard {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(lib.fileName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    StatusPill(lib.elfClass, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                }
                                Text("${lib.abi} • ${lib.architecture} • ${formatBytes(lib.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("SHA-256: ${lib.sha256.take(24)}…", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = sem.verified)
                                if (lib.jniExports.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text("JNI Exports (${lib.jniExports.size}): ${lib.jniExports.take(4).joinToString()}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (lib.notableStrings.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("Strings: ${lib.notableStrings.take(4).joinToString()}", fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                val r = report!!
                var catFilter by remember { mutableStateOf("All") }
                val categories = listOf("All", "Layout", "Drawable", "Asset", "Web", "Font", "Media", "Config")
                val filteredEntries = remember(r.entries, catFilter) {
                    if (catFilter == "All") r.entries else r.entries.filter { it.category == catFilter }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text(
                            "${r.entries.size} entries indexed • ${r.duplicateAssetCount} duplicate CRC asset(s) • ${r.webAssetCount} web file(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(categories) { cat ->
                                FilterChip(selected = catFilter == cat, onClick = { catFilter = cat }, label = { Text(cat) })
                            }
                        }
                    }
                    if (r.layoutXmlSamples.isNotEmpty()) {
                        val firstLayout = r.layoutXmlSamples.entries.first()
                        item {
                            CodeBlock(text = firstLayout.value.take(2500), title = "Sample Decoded XML: ${firstLayout.key}")
                        }
                    }
                    items(filteredEntries.take(120), key = { it.path }) { e ->
                        StudioCard {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(e.path, fontFamily = MonospaceFont, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                StatusPill(e.category, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            }
                            Text(
                                "${formatBytes(e.uncompressedSize)} (compressed ${formatBytes(e.compressedSize)})" +
                                    if (e.isDuplicateHash) " • DUPLICATE CRC" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (e.isDuplicateHash) sem.warning else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            4 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        NoticeBanner(
                            text = "AI explanations clearly distinguish recovered static evidence from inferred hypotheses and newly generated replacement suggestions.",
                            accent = sem.aiAccent,
                            icon = Icons.Rounded.AutoAwesome
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val quickPrompts = listOf(
                                "Architecture" to "Summarize the likely architecture, key modules, and missing components of this app based on the static evidence.",
                                "Reconstruction Plan" to "Provide a step-by-step reconstruction plan to rebuild an independent clean Kotlin/Compose equivalent.",
                                "Security Fix" to "Explain the top security audit findings and show modern Android best-practice fixes."
                            )
                            items(quickPrompts) { (label, prompt) ->
                                FilterChip(
                                    selected = false,
                                    onClick = { onAskAi(prompt, label) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = aiPromptDraft,
                            onValueChange = onAiPromptChange,
                            modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input"),
                            label = { Text("Ask about classes, SDKs, APIs, or build errors") },
                            minLines = 2,
                            maxLines = 4
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { onAskAi(aiPromptDraft, "Custom Query") },
                            enabled = aiPromptDraft.isNotBlank() && aiState !is AiUiState.Loading,
                            modifier = Modifier.fillMaxWidth().testTag("ai_send_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ask AI Assistant")
                        }
                    }
                    item {
                        when (aiState) {
                            AiUiState.Idle -> {
                                StudioCard {
                                    Text("Ready to explain", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Tap a quick prompt above, select 'Explain with AI' on any DEX class, or enter your own technical question.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            AiUiState.Loading -> {
                                StudioCard {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Text("Thinking with Gemini...", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            is AiUiState.Streaming -> {
                                StudioCard(borderColor = sem.aiAccent) {
                                    StatusPill("STREAMING • ${aiState.promptLabel}", sem.aiAccent, sem.aiContainer)
                                    Spacer(Modifier.height(8.dp))
                                    Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is AiUiState.Success -> {
                                StudioCard(borderColor = sem.verified) {
                                    StatusPill("AI EXPLANATION • ${aiState.promptLabel}", sem.verified, sem.verifiedContainer)
                                    Spacer(Modifier.height(8.dp))
                                    Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is AiUiState.Error -> {
                                NoticeBanner(text = aiState.message, accent = sem.danger)
                            }
                        }
                    }
                }
            }
        }
    }
}
