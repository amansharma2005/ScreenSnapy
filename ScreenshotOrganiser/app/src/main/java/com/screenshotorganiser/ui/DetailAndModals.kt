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
import coil.request.ImageRequest
import com.screenshotorganiser.BuildConfig
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.CollectionEntity
import com.screenshotorganiser.data.GalleryAlbum
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.data.ScreenshotScanner
import com.screenshotorganiser.update.AppUpdater
import com.screenshotorganiser.update.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Clean full-screen gallery viewer with pinch-to-zoom, pan, double-tap zoom,
 * and a minimal bottom icon bar (Star, Pin, Collection, Recycle Bin, More).
 */
@Composable
fun GalleryImageViewerDialog(
    item: ScreenshotEntity,
    collections: List<CollectionEntity>,
    memberCollectionIds: List<Long>,
    cloudEnabled: Boolean,
    onDismiss: () -> Unit,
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
            val viewerImageRequest = remember(item.uri) {
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .size(1440, 2560)
                    .build()
            }
            AsyncImage(
                model = viewerImageRequest,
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
    onAutoScanChanged: (Boolean) -> Unit,
    onGalleryFoldersChanged: () -> Unit,
    onPrefsChanged: () -> Unit,
    onUpdateFound: (UpdateInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cloudEnabled by remember { mutableStateOf(prefs.cloudAiEnabled) }
    var wifiOnly by remember { mutableStateOf(prefs.wifiOnlyCloud) }
    var geminiKey by remember { mutableStateOf(prefs.geminiApiKey) }
    var autoScan by remember { mutableStateOf(prefs.autoScanEnabled) }
    var indexingPaused by remember { mutableStateOf(prefs.indexingPaused) }
    var githubRepo by remember { mutableStateOf(prefs.githubRepo) }
    var healthStatus by remember { mutableStateOf<String?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }

    // Auto-fetch all gallery folders/albums present on the user's phone
    var galleryAlbums by remember { mutableStateOf<List<GalleryAlbum>>(emptyList()) }
    var loadingAlbums by remember { mutableStateOf(true) }
    var enabledBuckets by remember { mutableStateOf(prefs.enabledGalleryBuckets) }
    var foldersExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        galleryAlbums = withContext(Dispatchers.IO) {
            ScreenshotScanner(context).listGalleryAlbums()
        }
        loadingAlbums = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StitchColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Settings", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "$totalCount item${if (totalCount == 1) "" else "s"} in library",
                    style = MaterialTheme.typography.bodySmall
                )

                // 1. Scanning Controls (Top)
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

                // 2. Gallery Folders Selection (Middle — properly labeled & expandable)
                val extraEnabledCount = remember(galleryAlbums, enabledBuckets) {
                    galleryAlbums.count { !it.isScreenshotAlbum && it.bucketId in enabledBuckets }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Phone gallery folders", style = MaterialTheme.typography.titleSmall)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.Surface,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { foldersExpanded = !foldersExpanded }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        if (extraEnabledCount == 0) "Screenshots only (Default)"
                                        else "Screenshots + $extraEnabledCount extra folder${if (extraEnabledCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        if (foldersExpanded) "Select folders to include in SnapClean & Library"
                                        else "Tap to include Camera, WhatsApp, or other folders",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Icon(
                                    if (foldersExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (foldersExpanded) "Collapse folders" else "Expand folders",
                                    tint = StitchColors.OnSurfaceVariant
                                )
                            }

                            if (foldersExpanded) {
                                HorizontalDivider(color = StitchColors.OutlineVariant)
                                if (loadingAlbums) {
                                    Text("Loading your phone folders…", style = MaterialTheme.typography.bodySmall)
                                } else if (galleryAlbums.isEmpty()) {
                                    Text("No gallery folders found yet.", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    galleryAlbums.forEach { album ->
                                        val isChecked = album.isScreenshotAlbum || album.bucketId in enabledBuckets
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = !album.isScreenshotAlbum) {
                                                    val next = if (album.bucketId in enabledBuckets) {
                                                        enabledBuckets - album.bucketId
                                                    } else {
                                                        enabledBuckets + album.bucketId
                                                    }
                                                    enabledBuckets = next
                                                    prefs.enabledGalleryBuckets = next
                                                    onGalleryFoldersChanged()
                                                }
                                                .padding(vertical = 2.dp, horizontal = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                enabled = !album.isScreenshotAlbum,
                                                onCheckedChange = { checked ->
                                                    if (!album.isScreenshotAlbum) {
                                                        val next = if (checked) enabledBuckets + album.bucketId else enabledBuckets - album.bucketId
                                                        enabledBuckets = next
                                                        prefs.enabledGalleryBuckets = next
                                                        onGalleryFoldersChanged()
                                                    }
                                                }
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    album.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    buildString {
                                                        append("${album.photoCount} photo${if (album.photoCount == 1) "" else "s"}")
                                                        if (album.isScreenshotAlbum) append(" • Always on")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = StitchColors.OutlineVariant)

                // 3. Cloud Smart Search & API Key (Right before Check for updates)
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

                // 4. App Updates (Last)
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
