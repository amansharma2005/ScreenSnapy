package com.screenshotorganiser.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.screenshotorganiser.BuildConfig
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.DuplicateGroup
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.ai.VisualMatch
import com.screenshotorganiser.data.CollectionEntity
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.update.AppUpdater
import com.screenshotorganiser.update.UpdateInfo
import kotlinx.coroutines.launch

/**
 * Clean full-screen gallery viewer with pinch-to-zoom, pan, double-tap zoom,
 * and a minimal bottom icon bar (Star, Pin, Find Similar, Collection, Delete, More).
 */
@Composable
fun GalleryImageViewerDialog(
    item: ScreenshotEntity,
    collections: List<CollectionEntity>,
    memberCollectionIds: List<Long>,
    cloudEnabled: Boolean,
    onDismiss: () -> Unit,
    onFindSimilar: () -> Unit,
    onToggleFavourite: (Boolean) -> Unit,
    onTogglePin: (Boolean) -> Unit,
    onChangeCategory: (String) -> Unit,
    onToggleCollection: (Long, Boolean) -> Unit,
    onRequestDelete: () -> Unit,
    onCloudEnrich: suspend () -> String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var showCollectionPicker by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var enriching by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0D))
            .pointerInput(Unit) {}
    ) {
        // Zoomable full-size image
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .pointerInput(item.uri) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(item.uri) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        if (nextScale > 1f) {
                            val maxX = (size.width * (nextScale - 1f)) / 2f
                            val maxY = (size.height * (nextScale - 1f)) / 2f
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                        } else {
                            offset = Offset.Zero
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }

        // Clean top bar
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0x88141416))
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Box {
                IconButton(
                    onClick = { showMoreMenu = true },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0x88141416))
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options", tint = Color.White)
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Move to category (${item.category})") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileMove, null) },
                        onClick = {
                            showMoreMenu = false
                            showCategoryPicker = true
                        }
                    )
                    if (cloudEnabled) {
                        DropdownMenuItem(
                            text = { Text(if (enriching) "Refreshing…" else "Refresh with Cloud") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                            onClick = {
                                showMoreMenu = false
                                if (!enriching) {
                                    scope.launch {
                                        enriching = true
                                        val msg = onCloudEnrich()
                                        enriching = false
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Bottom gallery icon action bar — sits cleanly above system gesture / navigation bar
        Surface(
            shape = CircleShape,
            color = Color(0xE6141416),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GalleryActionIcon(
                        icon = if (item.isFavourite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Star",
                        highlighted = item.isFavourite,
                        onClick = { onToggleFavourite(!item.isFavourite) }
                    )
                    GalleryActionIcon(
                        icon = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = "Pin",
                        highlighted = item.isPinned,
                        onClick = { onTogglePin(!item.isPinned) }
                    )
                    GalleryActionIcon(
                        icon = Icons.Outlined.ImageSearch,
                        contentDescription = "Find similar",
                        onClick = onFindSimilar
                    )
                    GalleryActionIcon(
                        icon = Icons.Outlined.FolderSpecial,
                        contentDescription = "Add to collection",
                        highlighted = memberCollectionIds.isNotEmpty(),
                        onClick = { showCollectionPicker = true }
                    )
                    GalleryActionIcon(
                        icon = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete",
                        tint = Color(0xFFFF8A80),
                        onClick = onRequestDelete
                    )
                }
            }

            if (showCollectionPicker) {
                AlertDialog(
                    onDismissRequest = { showCollectionPicker = false },
                    containerColor = StitchColors.SurfaceContainerLowest,
                    shape = RoundedCornerShape(24.dp),
                    title = { Text("Add to collection", style = MaterialTheme.typography.headlineMedium) },
                    text = {
                        if (collections.isEmpty()) {
                            Text("No collections yet. Create one in the Collections tab.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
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
                    },
                    confirmButton = {
                        Button(onClick = { showCollectionPicker = false }, shape = CircleShape) { Text("Done") }
                    }
                )
            }

            if (showCategoryPicker) {
                AlertDialog(
                    onDismissRequest = { showCategoryPicker = false },
                    containerColor = StitchColors.SurfaceContainerLowest,
                    shape = RoundedCornerShape(24.dp),
                    title = { Text("Move to category", style = MaterialTheme.typography.headlineMedium) },
                    text = {
                        Column(
                            Modifier
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            ScreenshotIntelligence.ALL_CATEGORIES.forEach { cat ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onChangeCategory(cat)
                                            showCategoryPicker = false
                                            Toast.makeText(context, "Moved to $cat", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(categoryIcon(cat), null, tint = StitchColors.Primary, modifier = Modifier.size(18.dp))
                                    Text(
                                        cat,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (cat == item.category) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showCategoryPicker = false }) { Text("Cancel") }
                    }
                )
            }
        }
}

@Composable
private fun GalleryActionIcon(
    icon: ImageVector,
    contentDescription: String,
    highlighted: Boolean = false,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (highlighted) Color.White else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (highlighted) StitchColors.OnSurface else tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineMedium) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium, color = StitchColors.OnSurfaceVariant) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = StitchColors.Error)
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SettingsDialog(
    prefs: PreferencesStore,
    totalCount: Int,
    duplicateGroupCount: Int,
    onAutoScanChanged: (Boolean) -> Unit,
    onPrefsChanged: () -> Unit,
    onUpdateFound: (UpdateInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var cloudEnabled by remember { mutableStateOf(prefs.cloudAiEnabled) }
    var wifiOnly by remember { mutableStateOf(prefs.wifiOnlyCloud) }
    var geminiKey by remember { mutableStateOf(prefs.geminiApiKey) }
    var autoScan by remember { mutableStateOf(prefs.autoScanEnabled) }
    var indexingPaused by remember { mutableStateOf(prefs.indexingPaused) }
    var githubRepo by remember { mutableStateOf(prefs.githubRepo) }
    var healthStatus by remember { mutableStateOf<String?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Settings", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "$totalCount screenshots • $duplicateGroupCount duplicate group${if (duplicateGroupCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto scan screenshots", style = MaterialTheme.typography.titleSmall)
                        Text("Automatically organise new screenshots", style = MaterialTheme.typography.bodySmall)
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
                        Text("Pause scanning", style = MaterialTheme.typography.titleSmall)
                        Text("Temporarily stop organising in background", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = indexingPaused, onCheckedChange = {
                        indexingPaused = it
                        prefs.indexingPaused = it
                        onPrefsChanged()
                    })
                }

                HorizontalDivider(color = StitchColors.OutlineVariant)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cloud Smart Search", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Optional. Helps understand searches in any language.",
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
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Wi-Fi only", style = MaterialTheme.typography.titleSmall)
                            Text("Avoid using mobile data", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = wifiOnly, onCheckedChange = {
                            wifiOnly = it
                            prefs.wifiOnlyCloud = it
                            onAutoScanChanged(autoScan)
                            onPrefsChanged()
                        })
                    }
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = {
                            geminiKey = it
                            prefs.geminiApiKey = it
                            onPrefsChanged()
                        },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("Paste key (saved on phone only)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                healthStatus = "Testing…"
                                val res = CloudAiClient.testApiKey(geminiKey, prefs.geminiModel)
                                healthStatus = res.fold(
                                    onSuccess = { "Connected — ready to use" },
                                    onFailure = { "Invalid key or no internet" }
                                )
                            }
                        },
                        shape = CircleShape,
                        border = StitchColors.GhostBorder
                    ) { Text("Test connection") }
                    if (healthStatus != null) {
                        Text(healthStatus!!, style = MaterialTheme.typography.bodySmall, color = StitchColors.Primary)
                    }
                }

                HorizontalDivider(color = StitchColors.OutlineVariant)

                Text("App updates (v${BuildConfig.VERSION_NAME})", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = {
                        githubRepo = it
                        prefs.githubRepo = it
                        onPrefsChanged()
                    },
                    label = { Text("Update source") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            updateStatus = "Checking for updates…"
                            val res = AppUpdater.checkForUpdate(githubRepo, BuildConfig.VERSION_NAME)
                            res.fold(
                                onSuccess = { info ->
                                    if (info != null) {
                                        updateStatus = "Version ${info.versionName} available"
                                        onUpdateFound(info)
                                    } else {
                                        updateStatus = "You're up to date (v${BuildConfig.VERSION_NAME})"
                                    }
                                },
                                onFailure = { updateStatus = "Could not check right now" }
                            )
                        }
                    },
                    shape = CircleShape,
                    border = StitchColors.GhostBorder
                ) { Text("Check for updates") }
                if (updateStatus != null) {
                    Text(updateStatus!!, style = MaterialTheme.typography.bodySmall, color = StitchColors.Primary)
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
    var pendingConfirm by remember { mutableStateOf<List<String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Duplicate screenshots (${groups.size})", style = MaterialTheme.typography.headlineMedium) },
        text = {
            if (groups.isEmpty()) {
                Text("No duplicate screenshots found.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Select copies you want to remove.",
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
                                            Text(item.category, maxLines = 1, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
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
                    onClick = { pendingConfirm = toDelete },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = StitchColors.Error)
                ) { Text("Recycle Bin (${toDelete.size})") }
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

    if (pendingConfirm != null) {
        ConfirmDeleteDialog(
            title = "Move ${pendingConfirm!!.size} image${if (pendingConfirm!!.size == 1) "" else "s"} to Recycle Bin?",
            message = "Selected images will be moved to your phone's Recycle Bin and will not be permanently deleted.",
            confirmLabel = "Move to Recycle Bin",
            onConfirm = {
                onRequestDelete(pendingConfirm!!)
                onDismiss()
            },
            onDismiss = { pendingConfirm = null }
        )
    }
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
        title = { Text("New collection", style = MaterialTheme.typography.headlineMedium) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Collection name") },
                placeholder = { Text("e.g. Exam Prep") },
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
                        style = MaterialTheme.typography.bodySmall,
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
                                if (launched) onDismiss()
                                else statusText = "Allow installing updates for ScreenSnapy, then tap Update now again."
                            },
                            onFailure = { statusText = "Download failed. Please try again." }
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
    matches: List<VisualMatch>,
    onSelect: (ScreenshotEntity) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Similar screenshots (${matches.size})", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (matches.isEmpty()) {
                    Text("No visually similar screenshots found.", style = MaterialTheme.typography.bodySmall)
                } else {
                    TwoColumnGrid(matches.map { it.item }) { item ->
                        StitchScreenshotCard(
                            item = item,
                            imageHeight = 112,
                            onClick = {
                                onDismiss()
                                onSelect(item)
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) { Text("Close") }
        }
    )
}
