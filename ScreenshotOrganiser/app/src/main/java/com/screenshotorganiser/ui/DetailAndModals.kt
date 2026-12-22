package com.screenshotorganiser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.screenshotorganiser.BuildConfig
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.DuplicateGroup
import com.screenshotorganiser.ai.MobileNetV4Engine
import com.screenshotorganiser.ai.ModelStatus
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.ai.VisualMatch
import com.screenshotorganiser.data.CollectionEntity
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.update.AppUpdater
import com.screenshotorganiser.update.UpdateInfo
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ScreenshotDetailDialog(
    item: ScreenshotEntity,
    collections: List<CollectionEntity>,
    memberCollectionIds: List<Long>,
    cloudEnabled: Boolean,
    onDismiss: () -> Unit,
    onFindSimilar: () -> Unit,
    onToggleFavourite: (Boolean) -> Unit,
    onTogglePin: (Boolean) -> Unit,
    onChangeCategory: (String) -> Unit,
    onSaveTagsAndNotes: (String, String) -> Unit,
    onToggleCollection: (Long, Boolean) -> Unit,
    onCloudEnrich: suspend () -> String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tagsText by remember(item.uri, item.tags) { mutableStateOf(item.tags) }
    var notesText by remember(item.uri, item.notes) { mutableStateOf(item.notes) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var showCollectionPicker by remember { mutableStateOf(false) }
    var enriching by remember { mutableStateOf(false) }
    var enrichStatus by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = StitchColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.displayName.substringBeforeLast('.'),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AsyncImage(
                        model = item.uri,
                        contentDescription = item.displayName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 320.dp)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                }

                // Action pills
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = item.isFavourite,
                        onClick = { onToggleFavourite(!item.isFavourite) },
                        shape = CircleShape,
                        label = { Text(if (item.isFavourite) "Starred" else "Star") },
                        leadingIcon = {
                            Icon(
                                if (item.isFavourite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    FilterChip(
                        selected = item.isPinned,
                        onClick = { onTogglePin(!item.isPinned) },
                        shape = CircleShape,
                        label = { Text(if (item.isPinned) "Pinned" else "Pin") },
                        leadingIcon = {
                            Icon(
                                if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    AssistChip(
                        onClick = onFindSimilar,
                        shape = CircleShape,
                        label = { Text("Find Similar") },
                        leadingIcon = { Icon(Icons.Outlined.ImageSearch, null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = { showCollectionPicker = !showCollectionPicker },
                        shape = CircleShape,
                        label = { Text("Collections (${memberCollectionIds.size})") },
                        leadingIcon = { Icon(Icons.Outlined.FolderSpecial, null, modifier = Modifier.size(18.dp)) }
                    )
                    if (cloudEnabled) {
                        AssistChip(
                            onClick = {
                                if (!enriching) {
                                    scope.launch {
                                        enriching = true
                                        enrichStatus = onCloudEnrich()
                                        enriching = false
                                    }
                                }
                            },
                            shape = CircleShape,
                            label = { Text(if (enriching) "Enriching…" else "Cloud AI Enrich") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                }

                if (enrichStatus != null) {
                    Text(enrichStatus!!, style = MaterialTheme.typography.labelSmall, color = StitchColors.Primary)
                }

                if (showCollectionPicker) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Add to collection", style = MaterialTheme.typography.titleSmall)
                            if (collections.isEmpty()) {
                                Text(
                                    "No collections yet. Create one in the Collections tab.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                collections.forEach { col ->
                                    val isMember = col.id in memberCollectionIds
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { onToggleCollection(col.id, !isMember) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isMember,
                                            onCheckedChange = { onToggleCollection(col.id, it) }
                                        )
                                        Text(col.name, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Category", style = MaterialTheme.typography.labelSmall, color = StitchColors.OnSurfaceVariant)
                                Text(
                                    item.category + if (item.userCorrected) " (Edited)" else "",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val pct = (item.confidence * 100f).roundToInt()
                                val metaParts = buildList {
                                    if (item.sourceApp.isNotBlank()) add("Source: ${item.sourceApp}")
                                    if (item.contentType.isNotBlank()) add(item.contentType)
                                    if (item.confidence > 0f) add("$pct% confidence")
                                    if (item.needsReview && !item.userCorrected) add("Needs review")
                                }
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        metaParts.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.needsReview && !item.userCorrected) StitchColors.Error else StitchColors.OnSurfaceVariant
                                    )
                                }
                            }
                            Box {
                                OutlinedButton(
                                    onClick = { categoryExpanded = true },
                                    shape = CircleShape,
                                    border = StitchColors.GhostBorder
                                ) {
                                    Text("Change")
                                }
                                DropdownMenu(
                                    expanded = categoryExpanded,
                                    onDismissRequest = { categoryExpanded = false }
                                ) {
                                    ScreenshotIntelligence.ALL_CATEGORIES.forEach { cat ->
                                        DropdownMenuItem(
                                            text = { Text(cat) },
                                            onClick = {
                                                categoryExpanded = false
                                                onChangeCategory(cat)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (item.description.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("AI Description", style = MaterialTheme.typography.labelSmall, color = StitchColors.OnSurfaceVariant)
                                Text(item.description, style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        if (item.extractedInfo.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Extracted Details", style = MaterialTheme.typography.labelSmall, color = StitchColors.OnSurfaceVariant)
                                Text(item.extractedInfo, style = StitchMonoStyle, color = StitchColors.Primary)
                            }
                        }

                        OutlinedTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            label = { Text("Custom tags (comma-separated)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = notesText,
                            onValueChange = { notesText = it },
                            label = { Text("Personal notes") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            minLines = 2
                        )

                        Button(
                            onClick = {
                                onSaveTagsAndNotes(tagsText.trim(), notesText.trim())
                                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Save tags & notes")
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted OCR Text", style = MaterialTheme.typography.titleSmall)
                            if (item.ocrText.isNotBlank()) {
                                TextButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("OCR Text", item.ocrText))
                                    Toast.makeText(context, "OCR text copied", Toast.LENGTH_SHORT).show()
                                }) { Text("Copy") }
                            }
                        }
                        Text(
                            if (item.ocrText.isBlank()) {
                                if (item.ocrDone) "No readable text detected." else "Pending OCR analysis…"
                            } else item.ocrText,
                            style = StitchMonoStyle
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsDialog(
    prefs: PreferencesStore,
    totalCount: Int,
    indexedCount: Int,
    duplicateGroupCount: Int,
    onAutoScanChanged: (Boolean) -> Unit,
    onPrefsChanged: () -> Unit,
    onUpdateFound: (UpdateInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var cloudEnabled by remember { mutableStateOf(prefs.cloudAiEnabled) }
    var serverUrl by remember { mutableStateOf(prefs.cloudServerUrl) }
    var hindiOcr by remember { mutableStateOf(prefs.hindiOcrEnabled) }
    var autoScan by remember { mutableStateOf(prefs.autoScanEnabled) }
    var indexingPaused by remember { mutableStateOf(prefs.indexingPaused) }
    var visualThreshold by remember { mutableFloatStateOf(prefs.visualSimilarityThreshold) }
    var pHashThreshold by remember { mutableIntStateOf(prefs.pHashDuplicateThreshold) }
    var githubRepo by remember { mutableStateOf(prefs.githubRepo) }
    var modelStatus by remember { mutableStateOf(MobileNetV4Engine.status) }
    var healthStatus by remember { mutableStateOf<String?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Settings & Privacy", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "$indexedCount / $totalCount screenshots indexed • $duplicateGroupCount duplicate groups",
                    style = MaterialTheme.typography.bodySmall
                )

                // MobileNetV4 Model Status & Retry
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StitchColors.SurfaceContainerLow,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("On-Device Vision (MobileNetV4-Conv-S)", style = MaterialTheme.typography.titleSmall)
                        val statusLine = when (val s = modelStatus) {
                            is ModelStatus.Ready -> "Ready • ${s.modelVersion} (${s.sha256Short}…)" +
                                if (s.lastLatencyMs > 0) " • ${s.lastLatencyMs}ms" else ""
                            is ModelStatus.Fallback -> "Fallback mode: ${s.reason}"
                            ModelStatus.Uninitialized -> "Lazy (loads on first scan)"
                        }
                        Text(statusLine, style = StitchMonoStyle)
                        if (modelStatus !is ModelStatus.Ready) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        modelStatus = MobileNetV4Engine.ensureInitialized(prefs.appContext, forceRetry = true)
                                    }
                                },
                                shape = CircleShape,
                                border = StitchColors.GhostBorder
                            ) { Text("Verify & load model") }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pause AI indexing", style = MaterialTheme.typography.titleSmall)
                        Text("Stop background OCR & vision processing", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = indexingPaused, onCheckedChange = {
                        indexingPaused = it
                        prefs.indexingPaused = it
                        onPrefsChanged()
                    })
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Visual similarity threshold: ${(visualThreshold * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = visualThreshold,
                        onValueChange = {
                            visualThreshold = it
                            prefs.visualSimilarityThreshold = it
                            onPrefsChanged()
                        },
                        valueRange = 0.55f..0.95f
                    )
                    Text(
                        "pHash duplicate tolerance: $pHashThreshold bits",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = pHashThreshold.toFloat(),
                        onValueChange = {
                            pHashThreshold = it.roundToInt()
                            prefs.pHashDuplicateThreshold = pHashThreshold
                            onPrefsChanged()
                        },
                        valueRange = 2f..14f,
                        steps = 11
                    )
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto background scan", style = MaterialTheme.typography.titleSmall)
                        Text("Periodically index new screenshots", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = autoScan, onCheckedChange = {
                        autoScan = it
                        prefs.autoScanEnabled = it
                        onAutoScanChanged(it)
                        onPrefsChanged()
                    })
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("English & Hindi OCR", style = MaterialTheme.typography.titleSmall)
                        Text("On-device ML Kit Latin + Devanagari", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = hindiOcr, onCheckedChange = {
                        hindiOcr = it
                        prefs.hindiOcrEnabled = it
                        onPrefsChanged()
                    })
                }

                HorizontalDivider(color = StitchColors.OutlineVariant)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Optional Cloud AI", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Opt-in only. Sends extracted OCR text only — never raw images.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(checked = cloudEnabled, onCheckedChange = {
                        cloudEnabled = it
                        prefs.cloudAiEnabled = it
                        onPrefsChanged()
                    })
                }

                if (cloudEnabled) {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            prefs.cloudServerUrl = it
                            onPrefsChanged()
                        },
                        label = { Text("FastAPI Server URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                healthStatus = "Testing…"
                                val res = CloudAiClient.checkHealth(serverUrl)
                                healthStatus = res.fold(
                                    onSuccess = { "Connected (provider: $it)" },
                                    onFailure = { "Unreachable: ${it.message}" }
                                )
                            }
                        },
                        shape = CircleShape,
                        border = StitchColors.GhostBorder
                    ) { Text("Test connection") }
                    if (healthStatus != null) {
                        Text(healthStatus!!, style = StitchMonoStyle, color = StitchColors.Primary)
                    }
                }

                HorizontalDivider(color = StitchColors.OutlineVariant)

                Text("App Updates (v${BuildConfig.VERSION_NAME})", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = {
                        githubRepo = it
                        prefs.githubRepo = it
                        onPrefsChanged()
                    },
                    label = { Text("GitHub Repo (owner/repo)") },
                    placeholder = { Text("username/ScreenshotOrganiser") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            updateStatus = "Checking GitHub Releases…"
                            val res = AppUpdater.checkForUpdate(githubRepo, BuildConfig.VERSION_NAME)
                            res.fold(
                                onSuccess = { info ->
                                    if (info != null) {
                                        updateStatus = "Update v${info.versionName} available!"
                                        onUpdateFound(info)
                                    } else {
                                        updateStatus = "You're on the latest version (v${BuildConfig.VERSION_NAME})."
                                    }
                                },
                                onFailure = { updateStatus = it.message ?: "Check failed" }
                            )
                        }
                    },
                    shape = CircleShape,
                    border = StitchColors.GhostBorder
                ) { Text("Check for updates") }
                if (updateStatus != null) {
                    Text(updateStatus!!, style = StitchMonoStyle, color = StitchColors.Primary)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) { Text("Done") }
        }
    )
}

@Composable
fun DuplicatesDialog(
    groups: List<DuplicateGroup>,
    onRequestDelete: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedUris = remember { mutableStateMapOf<String, Boolean>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Duplicate Screenshots (${groups.size})", style = MaterialTheme.typography.headlineMedium) },
        text = {
            if (groups.isEmpty()) {
                Text("No exact or visually similar duplicates found.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Select copies to remove. Android will ask your explicit permission before deleting.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    groups.forEach { group ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StitchColors.SurfaceContainerLow,
                            border = StitchColors.GhostBorder
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "${group.reason} (${group.items.size} copies)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                group.items.forEachIndexed { idx, item ->
                                    val checked = selectedUris[item.uri] == true
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedUris[item.uri] = !checked },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { selectedUris[item.uri] = it }
                                        )
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = item.displayName,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(item.displayName, maxLines = 1, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                            Text(
                                                if (idx == 0) "Newest copy" else "Older copy",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StitchColors.OnSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val toDelete = selectedUris.filterValues { it }.keys.toList()
            if (toDelete.isNotEmpty()) {
                Button(
                    onClick = {
                        onRequestDelete(toDelete)
                        onDismiss()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = StitchColors.Error)
                ) { Text("Delete (${toDelete.size})") }
            } else {
                Button(onClick = onDismiss, shape = CircleShape) { Text("Close") }
            }
        },
        dismissButton = {
            if (selectedUris.any { it.value }) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun CreateCollectionDialog(
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("New Collection", style = MaterialTheme.typography.headlineMedium) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Collection name") },
                placeholder = { Text("e.g. GATE 2027 Prep") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onCreate(name.trim())
                        onDismiss()
                    }
                },
                shape = CircleShape
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UpdateAvailableDialog(
    update: UpdateInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Update available: v${update.versionName}", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val sizeMb = if (update.apkSizeBytes > 0) " (%.1f MB)".format(update.apkSizeBytes / 1_048_576f) else ""
                Text(
                    "Current: v${BuildConfig.VERSION_NAME} → New: v${update.versionName}$sizeMb",
                    style = StitchMonoStyle
                )
                Text(update.releaseNotes, style = MaterialTheme.typography.bodySmall)
                if (downloading) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = StitchColors.Primary,
                        trackColor = StitchColors.SurfaceContainer
                    )
                    Text(
                        "Downloading ${(progress * 100).toInt()}%…",
                        style = StitchMonoStyle,
                        color = StitchColors.OnSurfaceVariant
                    )
                }
                if (statusText != null) {
                    Text(statusText!!, style = MaterialTheme.typography.bodySmall, color = StitchColors.Primary)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !downloading,
                shape = CircleShape,
                onClick = {
                    scope.launch {
                        downloading = true
                        statusText = null
                        val res = AppUpdater.downloadApk(context, update.apkUrl) { p -> progress = p }
                        downloading = false
                        res.fold(
                            onSuccess = { file ->
                                val launched = AppUpdater.installApk(context, file)
                                if (launched) {
                                    onDismiss()
                                } else {
                                    statusText = "Enable 'Allow from this source', then tap Update now again."
                                }
                            },
                            onFailure = { statusText = "Download error: ${it.message}" }
                        )
                    }
                }
            ) { Text(if (downloading) "Downloading…" else "Update now") }
        },
        dismissButton = {
            if (!downloading) {
                TextButton(onClick = onDismiss) { Text("Later") }
            }
        }
    )
}

@Composable
fun SimilarScreenshotsDialog(
    source: ScreenshotEntity,
    matches: List<VisualMatch>,
    threshold: Float,
    onSelect: (ScreenshotEntity) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Visually Similar (${matches.size})", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Model: ${source.modelVersion.ifBlank { "not indexed" }} • Threshold ≥ ${(threshold * 100).roundToInt()}%",
                    style = StitchMonoStyle
                )
                if (matches.isEmpty()) {
                    Text(
                        "No visually similar screenshots found above ${(threshold * 100).roundToInt()}%. You can adjust the threshold in Settings.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    matches.forEach { match ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StitchColors.SurfaceContainerLow,
                            border = StitchColors.GhostBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDismiss()
                                    onSelect(match.item)
                                }
                        ) {
                            Row(
                                Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = match.item.uri,
                                    contentDescription = match.item.displayName,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        match.item.displayName.substringBeforeLast('.'),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1
                                    )
                                    Text(
                                        listOfNotNull(
                                            match.item.category,
                                            match.item.sourceApp.ifBlank { null }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = StitchColors.Primary
                                ) {
                                    Text(
                                        "${(match.similarity * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StitchColors.OnPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) { Text("Close") }
        }
    )
}
