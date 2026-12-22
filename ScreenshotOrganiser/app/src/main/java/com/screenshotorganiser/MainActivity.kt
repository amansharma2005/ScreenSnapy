package com.screenshotorganiser

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.DuplicateDetector
import com.screenshotorganiser.ai.ScoredScreenshot
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.ai.VisualMatch
import com.screenshotorganiser.ai.VisualSimilarityEngine
import com.screenshotorganiser.data.*
import com.screenshotorganiser.ui.*
import com.screenshotorganiser.update.AppUpdater
import com.screenshotorganiser.update.UpdateInfo
import com.screenshotorganiser.worker.ScreenshotIndexer
import com.screenshotorganiser.worker.SyncProgressState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val imagePermission = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    private var pendingTrashUris: List<String> = emptyList()

    private val permissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            setContent {
                StitchTheme {
                    val updateStatusBar: (Boolean) -> Unit = { darkBg ->
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = !darkBg
                            isAppearanceLightNavigationBars = !darkBg
                        }
                    }
                    if (granted) ScreenSnapyApp(::requestSafeTrash, updateStatusBar)
                    else PermissionScreen { permissionLauncher.launch(imagePermission) }
                }
            }
        }

    private val trashLauncher: ActivityResultLauncher<IntentSenderRequest> =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && pendingTrashUris.isNotEmpty()) {
                val uris = pendingTrashUris
                lifecycleScope.launch(Dispatchers.IO) {
                    DatabaseProvider.get(this@MainActivity).screenshotDao().deleteByUris(uris)
                }
                Toast.makeText(
                    this,
                    "Moved ${uris.size} image${if (uris.size == 1) "" else "s"} to Recycle Bin",
                    Toast.LENGTH_SHORT
                ).show()
            }
            pendingTrashUris = emptyList()
        }

    private fun requestSafeTrash(uriStrings: List<String>) {
        if (uriStrings.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                pendingTrashUris = uriStrings
                // Moves directly into Android system Recycle Bin (synced with My Files / Photos / Gallery) — never permanent delete
                val pi = MediaStore.createTrashRequest(contentResolver, uriStrings.map(Uri::parse), true)
                trashLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                pendingTrashUris = emptyList()
                Toast.makeText(this, "Could not move selected items to Recycle Bin", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Moving to Recycle Bin requires Android 11+", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val granted = ContextCompat.checkSelfPermission(this, imagePermission) == PackageManager.PERMISSION_GRANTED
        val willPlaySplash = granted && !SplashSessionState.hasPlayed
        // Match dark splash background immediately on cold boot (zero white flash), then switch to light bars for Home
        enableEdgeToEdge(
            statusBarStyle = if (willPlaySplash) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = if (willPlaySplash) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !willPlaySplash
            isAppearanceLightNavigationBars = !willPlaySplash
        }

        setContent {
            StitchTheme {
                val updateStatusBar: (Boolean) -> Unit = { darkBg ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkBg
                        isAppearanceLightNavigationBars = !darkBg
                    }
                }
                if (granted) ScreenSnapyApp(::requestSafeTrash, updateStatusBar)
                else PermissionScreen { permissionLauncher.launch(imagePermission) }
            }
        }
    }
}

@Composable
private fun PermissionScreen(onAllow: () -> Unit) {
    Surface(
        Modifier
            .fillMaxSize()
            .background(StitchColors.Surface)
            .systemBarsPadding(),
        color = StitchColors.Surface
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(StitchColors.SurfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Image, null, tint = StitchColors.Primary, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("Welcome to ScreenSnapy", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Allow photo access so ScreenSnapy can automatically organise your screenshots.",
                style = MaterialTheme.typography.bodyMedium,
                color = StitchColors.OnSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onAllow,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StitchColors.Primary,
                    contentColor = StitchColors.OnPrimary
                )
            ) { Text("Allow access") }
        }
    }
}

private enum class NavTab(val label: String) {
    Home("Home"),
    Categories("Categories"),
    Search("Smart Search"),
    Collections("Collections"),
    Favourites("Favourites")
}

@Composable
private fun ScreenSnapyApp(
    onRequestSafeTrash: (List<String>) -> Unit,
    onDarkSystemBarsChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val db = remember { DatabaseProvider.get(context) }
    val dao = remember { db.screenshotDao() }
    val colDao = remember { db.collectionDao() }
    val historyDao = remember { db.searchHistoryDao() }
    val prefs = remember { PreferencesStore(context) }
    val scope = rememberCoroutineScope()

    var showSplash by remember { mutableStateOf(!SplashSessionState.hasPlayed) }
    var headerAnchor by remember { mutableStateOf(HeaderAnchor()) }

    val screenshots by dao.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    val snapCleanQueue by dao.observeSnapCleanQueue().collectAsStateWithLifecycle(initialValue = emptyList())
    val pendingDeletion by dao.observePendingDeletion().collectAsStateWithLifecycle(initialValue = emptyList())
    val queuedCloudCount by dao.observeQueuedCloudCount().collectAsStateWithLifecycle(initialValue = 0)
    val favourites by dao.observeFavourites().collectAsStateWithLifecycle(initialValue = emptyList())
    val categoryCounts by dao.observeCategoryCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val collections by colDao.observeCollections().collectAsStateWithLifecycle(initialValue = emptyList())
    val allCollectionItems by colDao.observeAllItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val searchHistory by historyDao.observeRecent().collectAsStateWithLifecycle(initialValue = emptyList())

    var snapCleanUndoStack by remember { mutableStateOf<List<String>>(emptyList()) }
    var showPendingDeletion by remember { mutableStateOf(false) }

    var activeTab by remember { mutableStateOf(NavTab.Home) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var selectedScreenshotUri by remember { mutableStateOf<String?>(null) }
    var memberCollectionIds by remember { mutableStateOf<List<Long>>(emptyList()) }

    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<ScoredScreenshot>>(emptyList()) }

    var prefsVersion by remember { mutableIntStateOf(0) }
    val liveSyncState by ScreenshotIndexer.progress.collectAsStateWithLifecycle()
    val syncState = remember(liveSyncState, prefsVersion) {
        if (liveSyncState.isRunning || liveSyncState.isQuotaPaused) {
            liveSyncState
        } else {
            val cooldown = prefs.cloudCooldownUntilMillis
            if (cooldown > System.currentTimeMillis()) {
                liveSyncState.copy(isQuotaPaused = true, resumeAtMillis = cooldown)
            } else liveSyncState
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    var showDuplicates by remember { mutableStateOf(false) }
    var showCreateCollection by remember { mutableStateOf(false) }
    var similarMatches by remember { mutableStateOf<List<VisualMatch>?>(null) }
    var pendingDeleteScreenshot by remember { mutableStateOf<ScreenshotEntity?>(null) }
    var pendingDeleteCollection by remember { mutableStateOf<CollectionEntity?>(null) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    val pHashThreshold = remember(prefsVersion) { prefs.pHashDuplicateThreshold }
    val cloudEnabled = remember(prefsVersion) { prefs.cloudAiEnabled }
    val geminiApiKey = remember(prefsVersion) { prefs.geminiApiKey }
    val geminiModel = remember(prefsVersion) { prefs.geminiModel }

    val duplicateGroups = remember(screenshots, pHashThreshold) {
        DuplicateDetector.findDuplicateGroups(screenshots, similarityThreshold = pHashThreshold)
    }
    val duplicateUris = remember(duplicateGroups) {
        duplicateGroups.flatMapTo(HashSet()) { grp -> grp.items.map { it.uri } }
    }

    val collectionThumbnails = remember(allCollectionItems) {
        allCollectionItems.groupBy({ it.collectionId }, { it.screenshotUri })
    }
    val collectionCounts = remember(collectionThumbnails) {
        collectionThumbnails.mapValues { it.value.size }
    }

    val selectedCollectionItems by remember(selectedCollection) {
        selectedCollection?.let { colDao.observeScreenshotsInCollection(it.id) }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    fun runScan(ignoreCooldown: Boolean = false) {
        ScreenshotIndexer.triggerScanAsync(context, ignoreCooldown = ignoreCooldown)
    }

    fun commitSearch(q: String) {
        if (q.isNotBlank()) {
            scope.launch(Dispatchers.IO) {
                historyDao.deleteByQuery(q.trim())
                historyDao.insert(SearchHistoryEntity(query = q.trim()))
            }
        }
    }

    // Defer initial scan & update check until after splash completes so the animation stays silky-smooth
    LaunchedEffect(showSplash) {
        if (!showSplash) {
            ScreenshotIndexer.schedulePeriodic(context, prefs.autoScanEnabled)
            runScan(ignoreCooldown = false)
            if (prefs.githubRepo.isNotBlank()) {
                AppUpdater.checkForUpdate(prefs.githubRepo, BuildConfig.VERSION_NAME)
                    .onSuccess { if (it != null) availableUpdate = it }
            }
        }
    }

    // Auto-fetch newly captured screenshots & photos in real time (MediaStore observer + ON_RESUME)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, showSplash) {
        if (showSplash) return@DisposableEffect onDispose {}

        val mainHandler = Handler(Looper.getMainLooper())
        val debouncedScan = Runnable { runScan(ignoreCooldown = false) }
        val mediaObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                mainHandler.removeCallbacks(debouncedScan)
                mainHandler.postDelayed(debouncedScan, 700L)
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainHandler.removeCallbacks(debouncedScan)
                mainHandler.postDelayed(debouncedScan, 250L)
            }
        }

        context.contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaObserver
        )
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            mainHandler.removeCallbacks(debouncedScan)
            context.contentResolver.unregisterContentObserver(mediaObserver)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    LaunchedEffect(searchQuery, screenshots, cloudEnabled, geminiApiKey) {
        if (searchQuery.isBlank()) {
            isSearching = false
            searchResults = screenshots.map { ScoredScreenshot(it, 1.0) }
        } else {
            isSearching = true
            searchResults = withContext(Dispatchers.IO) {
                val fts = ScreenshotIntelligence.buildFtsQuery(searchQuery)
                val ftsMatches = if (fts.isNotEmpty()) {
                    runCatching { dao.searchFts(fts).map { it.uri }.toSet() }.getOrDefault(emptySet())
                } else emptySet()
                val localResults = ScreenshotIntelligence.hybridSearch(searchQuery, screenshots, ftsMatches)

                if (cloudEnabled && geminiApiKey.isNotBlank() &&
                    ScreenshotIntelligence.needsCloudQueryParsing(searchQuery, localResults.size)
                ) {
                    val parsed = CloudAiClient.parseQuery(geminiApiKey, geminiModel, searchQuery).getOrNull()
                    if (parsed != null) {
                        val cloudFiltered = ScreenshotIntelligence.applyStructuredFilters(parsed, screenshots)
                        if (cloudFiltered.isNotEmpty()) return@withContext cloudFiltered
                    }
                }
                localResults
            }
            isSearching = false
        }
    }

    LaunchedEffect(selectedScreenshotUri) {
        memberCollectionIds = selectedScreenshotUri?.let { uri ->
            withContext(Dispatchers.IO) { colDao.getCollectionIdsForScreenshot(uri) }
        } ?: emptyList()
    }

    val selectedScreenshot = remember(selectedScreenshotUri, screenshots) {
        screenshots.firstOrNull { it.uri == selectedScreenshotUri }
    }

    LaunchedEffect(selectedScreenshot != null, showSplash) {
        if (!showSplash) {
            onDarkSystemBarsChanged(selectedScreenshot != null)
        }
    }

    // Root container properly inset below status bar (clock/battery clearly visible) and above nav bar
    Surface(Modifier.fillMaxSize(), color = StitchColors.Surface) {
        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "tab_crossfade",
                modifier = Modifier.fillMaxSize()
            ) { tab ->
                when (tab) {
                    NavTab.Home -> HomeTab(
                        screenshots = screenshots,
                        snapCleanQueue = snapCleanQueue,
                        pendingDeletion = pendingDeletion,
                        duplicateUris = duplicateUris,
                        canUndoSnapClean = snapCleanUndoStack.isNotEmpty(),
                        categoryCounts = categoryCounts,
                        favourites = favourites,
                        collections = collections,
                        collectionCounts = collectionCounts,
                        duplicateCount = duplicateGroups.size,
                        syncState = syncState,
                        queuedCloudCount = queuedCloudCount,
                        cloudEnabled = cloudEnabled && geminiApiKey.isNotBlank(),
                        hideBrandDuringSplash = showSplash,
                        onHeaderAnchorMeasured = { headerAnchor = it },
                        onOpenSettings = { showSettings = true },
                        onOpenDuplicates = { showDuplicates = true },
                        onSubmitQuickSearch = { q ->
                            searchQuery = q
                            commitSearch(q)
                            activeTab = NavTab.Search
                        },
                        onSeeAllCategories = {
                            selectedCategory = null
                            activeTab = NavTab.Categories
                        },
                        onSelectCategory = { cat ->
                            selectedCategory = cat
                            activeTab = NavTab.Categories
                        },
                        onSeeAllFavourites = { activeTab = NavTab.Favourites },
                        onSeeAllCollections = {
                            selectedCollection = null
                            activeTab = NavTab.Collections
                        },
                        onSelectCollection = { col ->
                            selectedCollection = col
                            activeTab = NavTab.Collections
                        },
                        onSnapCleanKeep = { item ->
                            snapCleanUndoStack = (snapCleanUndoStack + item.uri).takeLast(30)
                            scope.launch(Dispatchers.IO) { dao.setCleanStatus(item.uri, "KEPT") }
                        },
                        onSnapCleanClear = { item ->
                            snapCleanUndoStack = (snapCleanUndoStack + item.uri).takeLast(30)
                            scope.launch(Dispatchers.IO) { dao.setCleanStatus(item.uri, "PENDING_DELETE") }
                        },
                        onSnapCleanUndo = {
                            val lastUri = snapCleanUndoStack.lastOrNull() ?: return@HomeTab
                            snapCleanUndoStack = snapCleanUndoStack.dropLast(1)
                            scope.launch(Dispatchers.IO) { dao.setCleanStatus(lastUri, "UNREVIEWED") }
                        },
                        onSnapCleanReset = {
                            snapCleanUndoStack = emptyList()
                            scope.launch(Dispatchers.IO) { dao.resetKeptForReview() }
                        },
                        onOpenPendingDeletion = { showPendingDeletion = true },
                        onRefresh = { runScan(ignoreCooldown = false) },
                        onRetryQueuedSync = { runScan(ignoreCooldown = true) },
                        onSelectScreenshot = { selectedScreenshotUri = it.uri }
                    )

                    NavTab.Categories -> CategoriesTab(
                        screenshots = screenshots,
                        categoryCounts = categoryCounts,
                        selectedCategory = selectedCategory,
                        onSelectCategory = { selectedCategory = it },
                        onSelectScreenshot = { selectedScreenshotUri = it.uri }
                    )

                    NavTab.Search -> SearchTab(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onCommitQuery = ::commitSearch,
                        isSearching = isSearching,
                        results = searchResults,
                        history = searchHistory,
                        onClearHistory = { scope.launch(Dispatchers.IO) { historyDao.clearAll() } },
                        onSelectScreenshot = { selectedScreenshotUri = it.uri }
                    )

                    NavTab.Collections -> CollectionsTab(
                        collections = collections,
                        collectionThumbnails = collectionThumbnails,
                        allScreenshots = screenshots,
                        duplicateGroups = duplicateGroups,
                        selectedCollection = selectedCollection,
                        selectedCollectionItems = selectedCollectionItems,
                        onSelectCollection = { selectedCollection = it },
                        onCreateCollection = { showCreateCollection = true },
                        onRequestDeleteCollection = { col -> pendingDeleteCollection = col },
                        onSaveSuggestedCollection = { title, items ->
                            scope.launch(Dispatchers.IO) {
                                val id = colDao.create(CollectionEntity(name = title))
                                items.forEach { colDao.addItem(CollectionItemCrossRef(id, it.uri)) }
                            }
                        },
                        onOpenDuplicates = { showDuplicates = true },
                        onSelectScreenshot = { selectedScreenshotUri = it.uri }
                    )

                    NavTab.Favourites -> FavouritesTab(
                        favourites = favourites,
                        onSelectScreenshot = { selectedScreenshotUri = it.uri }
                    )
                }
            }

            // Floating Matte-Obsidian Pill Navigation Dock
            FloatingPillNavBar(
                activeTab = activeTab,
                onSelect = { activeTab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            )
        }

        // Premium 5-Frame Cold-Launch Splash Overlay (full-screen, flies logo into Home header)
        if (showSplash) {
            ScreenSnapySplashOverlay(
                headerAnchor = headerAnchor,
                onDarkBackgroundChanged = onDarkSystemBarsChanged,
                onFinished = { showSplash = false }
            )
        }

        // Full-Screen Zoomable Gallery Viewer
        if (selectedScreenshot != null) {
            GalleryImageViewerDialog(
                item = selectedScreenshot,
                collections = collections,
                memberCollectionIds = memberCollectionIds,
                cloudEnabled = cloudEnabled && geminiApiKey.isNotBlank() &&
                    selectedScreenshot.imageType in ImageTypeClassifier.CLOUD_ELIGIBLE_TYPES,
                onDismiss = { selectedScreenshotUri = null },
                onFindSimilar = {
                    val target = selectedScreenshot
                    scope.launch {
                        val candidates = withContext(Dispatchers.IO) {
                            dao.getOtherScreenshots(target.uri)
                        }
                        similarMatches = VisualSimilarityEngine.findSimilar(
                            target = target,
                            candidates = candidates
                        )
                    }
                },
                onToggleFavourite = { fav ->
                    scope.launch(Dispatchers.IO) { dao.setFavourite(selectedScreenshot.uri, fav) }
                },
                onTogglePin = { pin ->
                    scope.launch(Dispatchers.IO) { dao.setPinned(selectedScreenshot.uri, pin) }
                },
                onChangeCategory = { cat ->
                    scope.launch(Dispatchers.IO) { dao.updateCategoryManual(selectedScreenshot.uri, cat) }
                },
                onToggleCollection = { colId, add ->
                    scope.launch(Dispatchers.IO) {
                        if (add) colDao.addItem(CollectionItemCrossRef(colId, selectedScreenshot.uri))
                        else colDao.removeItem(colId, selectedScreenshot.uri)
                        memberCollectionIds = colDao.getCollectionIdsForScreenshot(selectedScreenshot.uri)
                    }
                },
                onRequestDelete = {
                    pendingDeleteScreenshot = selectedScreenshot
                },
                onCloudEnrich = {
                    val res = CloudAiClient.analyzeImage(
                        context = context,
                        apiKey = geminiApiKey,
                        model = geminiModel,
                        uriString = selectedScreenshot.uri,
                        displayName = selectedScreenshot.displayName,
                        ocrHint = selectedScreenshot.ocrText
                    )
                    res.fold(
                        onSuccess = { g ->
                            val refinedType = ImageTypeClassifier.classify(
                                selectedScreenshot.relativePath,
                                selectedScreenshot.displayName,
                                selectedScreenshot.mimeType,
                                g.sourceApp,
                                g.category
                            )
                            withContext(Dispatchers.IO) {
                                dao.updateAnalysis(
                                    uri = selectedScreenshot.uri,
                                    ocrText = g.ocrText,
                                    modelVersion = g.modelVersion,
                                    category = g.category,
                                    tags = g.tags,
                                    description = g.description,
                                    extractedInfo = g.extractedInfo,
                                    sourceApp = g.sourceApp,
                                    contentType = g.contentType,
                                    confidence = g.confidence,
                                    needsReview = g.needsReview,
                                    sha256 = selectedScreenshot.sha256,
                                    pHash = selectedScreenshot.pHash,
                                    cloudEnriched = true,
                                    analyzedAtMillis = System.currentTimeMillis(),
                                    searchKeywords = g.searchKeywords,
                                    imageType = refinedType
                                )
                            }
                            "Updated to ${g.category}"
                        },
                        onFailure = { "Limit reached or offline — try again later" }
                    )
                }
            )
        }

        if (pendingDeleteScreenshot != null) {
            ConfirmDeleteDialog(
                title = "Move to Recycle Bin?",
                message = "This image will be moved to your phone's Recycle Bin and will not be permanently deleted.",
                confirmLabel = "Move to Recycle Bin",
                onConfirm = {
                    val uri = pendingDeleteScreenshot!!.uri
                    selectedScreenshotUri = null
                    onRequestSafeTrash(listOf(uri))
                },
                onDismiss = { pendingDeleteScreenshot = null }
            )
        }

        if (pendingDeleteCollection != null) {
            val col = pendingDeleteCollection!!
            ConfirmDeleteDialog(
                title = "Delete \"${col.name}\"?",
                message = "Only the collection will be removed. Your screenshots stay safe on your phone.",
                onConfirm = {
                    scope.launch(Dispatchers.IO) { colDao.delete(col.id) }
                    if (selectedCollection?.id == col.id) selectedCollection = null
                },
                onDismiss = { pendingDeleteCollection = null }
            )
        }

        if (showSettings) {
            SettingsDialog(
                prefs = prefs,
                totalCount = screenshots.size,
                duplicateGroupCount = duplicateGroups.size,
                onAutoScanChanged = { enabled -> ScreenshotIndexer.schedulePeriodic(context, enabled) },
                onPrefsChanged = { prefsVersion++ },
                onUpdateFound = { info ->
                    showSettings = false
                    availableUpdate = info
                },
                onDismiss = { showSettings = false }
            )
        }

        if (showPendingDeletion) {
            PendingDeletionDialog(
                items = pendingDeletion,
                onRestoreOne = { uri ->
                    scope.launch(Dispatchers.IO) { dao.setCleanStatus(uri, "UNREVIEWED") }
                },
                onRestoreAll = {
                    val uris = pendingDeletion.map { it.uri }
                    scope.launch(Dispatchers.IO) {
                        uris.forEach { dao.setCleanStatus(it, "UNREVIEWED") }
                    }
                },
                onMoveToTrash = { uris ->
                    onRequestSafeTrash(uris)
                },
                onPreview = { item ->
                    selectedScreenshotUri = item.uri
                },
                onDismiss = { showPendingDeletion = false }
            )
        }

        if (showDuplicates) {
            DuplicatesDialog(
                groups = duplicateGroups,
                onRequestDelete = onRequestSafeTrash,
                onDismiss = { showDuplicates = false }
            )
        }

        if (showCreateCollection) {
            CreateCollectionDialog(
                onCreate = { name ->
                    scope.launch(Dispatchers.IO) { colDao.create(CollectionEntity(name = name)) }
                },
                onDismiss = { showCreateCollection = false }
            )
        }

        if (availableUpdate != null) {
            UpdateAvailableDialog(
                update = availableUpdate!!,
                onDismiss = { availableUpdate = null }
            )
        }

        if (similarMatches != null) {
            SimilarScreenshotsDialog(
                matches = similarMatches!!,
                onSelect = { selectedScreenshotUri = it.uri },
                onDismiss = { similarMatches = null }
            )
        }
    }
}

@Composable
private fun FloatingPillNavBar(
    activeTab: NavTab,
    onSelect: (NavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = StitchColors.InverseSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        shadowElevation = 12.dp
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val bgColor by animateColorAsState(
                    targetValue = if (selected) StitchColors.SurfaceContainerLowest else Color.Transparent,
                    animationSpec = tween(180),
                    label = "nav_pill_bg"
                )
                val tint by animateColorAsState(
                    targetValue = if (selected) StitchColors.OnSurface else StitchColors.InverseOnSurface.copy(alpha = 0.68f),
                    animationSpec = tween(180),
                    label = "nav_pill_tint"
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(bgColor)
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    if (tab == NavTab.Search) {
                        AnimatedThreeStarIcon(tint = tint, size = 22.dp)
                    } else {
                        val icon = when (tab) {
                            NavTab.Home -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                            NavTab.Categories -> if (selected) Icons.Filled.GridView else Icons.Outlined.GridView
                            NavTab.Collections -> if (selected) Icons.Filled.FolderSpecial else Icons.Outlined.FolderSpecial
                            NavTab.Favourites -> if (selected) Icons.Filled.Star else Icons.Outlined.StarOutline
                            NavTab.Search -> Icons.Outlined.AutoAwesome
                        }
                        Icon(
                            icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
