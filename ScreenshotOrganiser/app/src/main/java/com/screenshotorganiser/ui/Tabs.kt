package com.screenshotorganiser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.screenshotorganiser.R
import com.screenshotorganiser.ai.DuplicateGroup
import com.screenshotorganiser.ai.ScoredScreenshot
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.CategoryCount
import com.screenshotorganiser.data.CollectionEntity
import com.screenshotorganiser.data.ImageTypeClassifier
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.data.SearchHistoryEntity
import com.screenshotorganiser.worker.ScreenshotIndexer
import com.screenshotorganiser.worker.SyncProgressState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val shortDateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
private val fullDateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

private fun formatShortDate(epochSeconds: Long): String =
    if (epochSeconds > 0) shortDateFmt.format(Date(epochSeconds * 1000L)) else ""

private fun formatFullDate(epochSeconds: Long): String =
    if (epochSeconds > 0) fullDateFmt.format(Date(epochSeconds * 1000L)) else ""

fun categoryIcon(category: String): ImageVector = when (category) {
    "Payments" -> Icons.Outlined.Payments
    "Programming" -> Icons.Outlined.Code
    "Education" -> Icons.Outlined.School
    "Shopping" -> Icons.Outlined.ShoppingBag
    "Travel" -> Icons.Outlined.Train
    "Documents" -> Icons.Outlined.Description
    "Conversations" -> Icons.Outlined.Forum
    "Social Media" -> Icons.Outlined.Share
    "Entertainment" -> Icons.Outlined.Movie
    "Work" -> Icons.Outlined.WorkOutline
    "Personal" -> Icons.Outlined.BookmarkBorder
    else -> Icons.Outlined.Image
}

fun categorySubtitle(category: String): String = when (category) {
    "Payments" -> "UPI, bank receipts"
    "Programming" -> "Code, errors, docs"
    "Education" -> "Notes, timetables"
    "Shopping" -> "Products, deals"
    "Travel" -> "Tickets, bookings"
    "Documents" -> "Certificates, IDs"
    "Conversations" -> "Chats, emails"
    "Social Media" -> "Posts, reels"
    "Entertainment" -> "Movies, music"
    "Work" -> "Meetings, reports"
    "Personal" -> "Ideas, reminders"
    else -> "Other screenshots"
}

@Composable
private fun StaticTabHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(StitchColors.Surface)
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (onBack != null) {
                Surface(
                    shape = CircleShape,
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = StitchColors.OnSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}

@Composable
private fun SyncQueueBanner(
    syncState: SyncProgressState,
    queuedCloudCount: Int,
    cloudEnabled: Boolean,
    onRetrySync: () -> Unit
) {
    val showRunning = syncState.isRunning && syncState.total > 0
    val showQueued = !syncState.isRunning && cloudEnabled && (syncState.isQuotaPaused || (queuedCloudCount > 0 && syncState.resumeAtMillis > System.currentTimeMillis()))

    AnimatedVisibility(
        visible = showRunning || showQueued,
        enter = fadeIn(tween(200)) + expandVertically(),
        exit = fadeOut(tween(180)) + shrinkVertically()
    ) {
        if (showRunning) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = StitchColors.SurfaceContainerLowest,
                border = StitchColors.GhostBorder,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AnimatedThreeStarIcon(tint = StitchColors.Primary, size = 18.dp)
                            Text(syncState.statusText, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            "${syncState.current}/${syncState.total}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (syncState.current.toFloat() / syncState.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                        color = StitchColors.Primary,
                        trackColor = StitchColors.SurfaceContainerLow
                    )
                }
            }
        } else if (showQueued) {
            val resumeText = ScreenshotIndexer.formatResumeTime(syncState.resumeAtMillis)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = StitchColors.WarningContainer,
                border = BorderStroke(1.dp, StitchColors.WarningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = StitchColors.OnWarningContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "$queuedCloudCount screenshot${if (queuedCloudCount == 1) "" else "s"} in queue",
                            style = MaterialTheme.typography.titleSmall,
                            color = StitchColors.OnWarningContainer
                        )
                        Text(
                            if (resumeText.isNotEmpty()) "Limit reached • Auto-resumes around $resumeText"
                            else "Waiting for limit to reset — will resume automatically",
                            style = MaterialTheme.typography.bodySmall,
                            color = StitchColors.OnWarningContainer.copy(alpha = 0.85f)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.OnWarningContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onRetrySync)
                    ) {
                        Text(
                            "Retry",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeTab(
    screenshots: List<ScreenshotEntity>,
    snapCleanQueue: List<ScreenshotEntity>,
    pendingDeletion: List<ScreenshotEntity>,
    duplicateUris: Set<String>,
    canUndoSnapClean: Boolean,
    categoryCounts: List<CategoryCount>,
    favourites: List<ScreenshotEntity>,
    collections: List<CollectionEntity>,
    collectionCounts: Map<Long, Int>,
    duplicateCount: Int,
    syncState: SyncProgressState,
    queuedCloudCount: Int,
    cloudEnabled: Boolean,
    hideBrandDuringSplash: Boolean,
    onHeaderAnchorMeasured: (HeaderAnchor) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onSubmitQuickSearch: (String) -> Unit,
    onSeeAllCategories: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSeeAllFavourites: () -> Unit,
    onSeeAllCollections: () -> Unit,
    onSelectCollection: (CollectionEntity) -> Unit,
    onSnapCleanKeep: (ScreenshotEntity) -> Unit,
    onSnapCleanClear: (ScreenshotEntity) -> Unit,
    onSnapCleanUndo: () -> Unit,
    onSnapCleanReset: () -> Unit,
    onOpenPendingDeletion: () -> Unit,
    onRefresh: () -> Unit,
    onRetryQueuedSync: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    var quickQuery by remember { mutableStateOf("") }
    var anchor by remember { mutableStateOf(HeaderAnchor()) }
    val latest = remember(screenshots) {
        screenshots.firstOrNull { it.imageType in ImageTypeClassifier.CLOUD_ELIGIBLE_TYPES } ?: screenshots.firstOrNull()
    }
    val countMap = remember(categoryCounts) { categoryCounts.associate { it.category to it.count } }
    val shortcutCategories = listOf("Payments", "Shopping", "Education", "Travel", "Programming", "Documents")
    val quickSuggestions = listOf("₹2,500 payment", "Laptop deal", "Train ticket", "Study notes")

    Column(Modifier.fillMaxSize()) {
        // Static Home Header with top-left ScreenSnapy Logo + Title + Tagline (matching Storyboard Frame 5)
        Row(
            Modifier
                .fillMaxWidth()
                .background(StitchColors.Surface)
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .alpha(if (hideBrandDuringSplash) 0f else 1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0A0E2A),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(42.dp)
                        .onGloballyPositioned { coords ->
                            val next = anchor.copy(
                                logoTopLeft = coords.positionInRoot(),
                                logoSizePx = coords.size.width
                            )
                            if (next != anchor) {
                                anchor = next
                                onHeaderAnchorMeasured(next)
                            }
                        }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.screensnapy_logo_mark),
                        contentDescription = "ScreenSnapy logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .onGloballyPositioned { coords ->
                            val next = anchor.copy(textTopLeft = coords.positionInRoot())
                            if (next != anchor) {
                                anchor = next
                                onHeaderAnchorMeasured(next)
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        "ScreenSnapy",
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 24.sp, lineHeight = 28.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Capture Anything. Find Everything.",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (duplicateCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenDuplicates)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BadgedBox(badge = { Badge { Text("$duplicateCount") } }) {
                                Icon(Icons.Outlined.FilterNone, "Duplicates", modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSettings)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = StitchColors.OnSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = 8.dp, bottom = 116.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Live Upload / Limit-Queue Status Banner
                SyncQueueBanner(
                    syncState = syncState,
                    queuedCloudCount = queuedCloudCount,
                    cloudEnabled = cloudEnabled,
                    onRetrySync = onRetryQueuedSync
                )

                // Modern Elevated Search Pill + Quick Chips + Hero Card
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = StitchColors.OnSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.weight(1f)) {
                                if (quickQuery.isEmpty()) {
                                    Text(
                                        "Find payment, ticket, product…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StitchColors.OnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = quickQuery,
                                    onValueChange = { quickQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = StitchColors.OnSurface),
                                    cursorBrush = SolidColor(StitchColors.Primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        onSubmitQuickSearch(quickQuery)
                                        quickQuery = ""
                                    }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(StitchColors.Primary)
                                    .clickable {
                                        onSubmitQuickSearch(quickQuery)
                                        quickQuery = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedThreeStarIcon(tint = StitchColors.OnPrimary, size = 20.dp)
                            }
                        }
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickSuggestions.forEach { label ->
                            Surface(
                                shape = CircleShape,
                                color = StitchColors.SurfaceContainerLowest,
                                border = StitchColors.GhostBorder,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSubmitQuickSearch(label) }
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StitchColors.OnSurface,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // SnapClean Rotational Swipe Card Stack (Primary Home Hero Position)
                SnapCleanSection(
                    queue = snapCleanQueue,
                    pendingDeletion = pendingDeletion,
                    duplicateUris = duplicateUris,
                    totalLibraryCount = screenshots.size,
                    canUndo = canUndoSnapClean,
                    isScanning = syncState.isRunning,
                    onKeep = onSnapCleanKeep,
                    onClear = onSnapCleanClear,
                    onUndo = onSnapCleanUndo,
                    onResetReviewed = onSnapCleanReset,
                    onOpenPendingDeletion = onOpenPendingDeletion,
                    onScanNow = onRefresh,
                    onPreviewImage = onSelectScreenshot
                )

                // Category Pill Strip with live counts
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("Categories", actionLabel = "See all", onAction = onSeeAllCategories)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        shortcutCategories.forEach { cat ->
                            val cnt = countMap[cat] ?: 0
                            Surface(
                                shape = CircleShape,
                                color = StitchColors.SurfaceContainerLowest,
                                border = StitchColors.GhostBorder,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSelectCategory(cat) }
                            ) {
                                Row(
                                    Modifier.padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Icon(categoryIcon(cat), null, tint = StitchColors.Primary, modifier = Modifier.size(17.dp))
                                    Text(cat, style = MaterialTheme.typography.labelLarge, color = StitchColors.OnSurface)
                                    if (cnt > 0) {
                                        Surface(
                                            shape = CircleShape,
                                            color = StitchColors.SurfaceContainerLow
                                        ) {
                                            Text(
                                                "$cnt",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StitchColors.OnSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Featured Latest Screenshot Hero Card (below SnapClean & Categories)
                if (latest != null) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(236.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .clickable { onSelectScreenshot(latest) }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            FadeInAsyncImage(
                                uri = latest.uri,
                                contentDescription = latest.displayName,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.Black.copy(alpha = 0.08f),
                                            0.45f to StitchColors.InverseSurface.copy(alpha = 0.30f),
                                            1f to StitchColors.InverseSurface.copy(alpha = 0.92f)
                                        )
                                    )
                            )
                            Surface(
                                shape = CircleShape,
                                color = StitchColors.InverseSurface.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(14.dp)
                            ) {
                                Text(
                                    "Latest screenshot",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StitchColors.InverseOnSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                            Row(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        latest.category,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = StitchColors.InverseOnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        listOfNotNull(
                                            latest.sourceApp.ifBlank { null },
                                            formatFullDate(latest.dateAddedSeconds).ifBlank { null }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StitchColors.InverseOnSurface.copy(alpha = 0.85f),
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = "Open",
                                        tint = StitchColors.OnSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(StitchColors.SurfaceContainerLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Image, null, tint = StitchColors.OnSurface, modifier = Modifier.size(26.dp))
                            }
                            Text("No screenshots yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (syncState.isRunning) syncState.statusText
                                else "Take a screenshot on your phone, then tap Scan now.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StitchColors.OnSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = onRefresh,
                                enabled = !syncState.isRunning,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StitchColors.Primary,
                                    contentColor = StitchColors.OnPrimary
                                )
                            ) {
                                Text(if (syncState.isRunning) "Scanning…" else "Scan now")
                            }
                        }
                    }
                }

                // Recently Added 2-Column Modern Gallery
                if (screenshots.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Recently added",
                            subtitle = "${screenshots.size} screenshot${if (screenshots.size == 1) "" else "s"}",
                            actionLabel = if (syncState.isRunning) "Scanning…" else "Refresh",
                            onAction = onRefresh
                        )
                        TwoColumnGrid(screenshots.take(10)) { item ->
                            StitchScreenshotCard(item = item, imageHeight = 160, onClick = { onSelectScreenshot(item) })
                        }
                    }
                }

                // Favourites Carousel
                if (favourites.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader("Favourites", actionLabel = "See all", onAction = onSeeAllFavourites)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            favourites.take(6).forEach { fav ->
                                StitchScreenshotCard(
                                    item = fav,
                                    showStar = true,
                                    imageHeight = 124,
                                    modifier = Modifier.width(172.dp),
                                    onClick = { onSelectScreenshot(fav) }
                                )
                            }
                        }
                    }
                }

                // Recent Collections
                if (collections.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader("Recent collections", actionLabel = "See all", onAction = onSeeAllCollections)
                        TwoColumnGrid(collections.take(4)) { col ->
                            val count = collectionCounts[col.id] ?: 0
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = StitchColors.SurfaceContainerLowest,
                                border = StitchColors.GhostBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onSelectCollection(col) }
                            ) {
                                Column(
                                    Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            col.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.Outlined.ChevronRight, null, tint = StitchColors.OnSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                    Text("$count screenshot${if (count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoriesTab(
    screenshots: List<ScreenshotEntity>,
    categoryCounts: List<CategoryCount>,
    selectedCategory: String?,
    onSelectCategory: (String?) -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val countMap = remember(categoryCounts) { categoryCounts.associate { it.category to it.count } }

    BackHandler(enabled = selectedCategory != null) { onSelectCategory(null) }

    AnimatedContent(
        targetState = selectedCategory,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
        label = "category_drilldown"
    ) { activeCat ->
        if (activeCat != null) {
            val filtered = remember(screenshots, activeCat) {
                screenshots.filter { it.category == activeCat }
            }
            Column(Modifier.fillMaxSize()) {
                StaticTabHeader(
                    title = activeCat,
                    subtitle = "${filtered.size} screenshot${if (filtered.size == 1) "" else "s"}",
                    onBack = { onSelectCategory(null) }
                )
                ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp)
                            .padding(top = 8.dp, bottom = 116.dp)
                    ) {
                        if (filtered.isEmpty()) {
                            StitchEmptyCard(
                                title = "No screenshots in $activeCat",
                                subtitle = "Screenshots for $activeCat will appear here automatically."
                            )
                        } else {
                            TwoColumnGrid(filtered) { item ->
                                StitchScreenshotCard(
                                    item = item,
                                    showCategoryPill = false,
                                    imageHeight = 164,
                                    onClick = { onSelectScreenshot(item) }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                StaticTabHeader(
                    title = "Categories",
                    subtitle = "Automatically sorted for you. Tap any card to open."
                )
                ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp)
                            .padding(top = 8.dp, bottom = 116.dp)
                    ) {
                        TwoColumnGrid(ScreenshotIntelligence.ALL_CATEGORIES) { cat ->
                            val count = countMap[cat] ?: 0
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = StitchColors.SurfaceContainerLowest,
                                border = StitchColors.GhostBorder,
                                shadowElevation = if (count > 0) 1.dp else 0.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onSelectCategory(cat) }
                            ) {
                                Column(
                                    Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(13.dp))
                                                .background(if (count > 0) StitchColors.Primary else StitchColors.SurfaceContainerLow),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                categoryIcon(cat),
                                                null,
                                                tint = if (count > 0) StitchColors.OnPrimary else StitchColors.OnSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = StitchColors.SurfaceContainerLow
                                        ) {
                                            Text(
                                                "$count",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StitchColors.OnSurface,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(cat, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(categorySubtitle(cat), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchTab(
    query: String,
    onQueryChange: (String) -> Unit,
    onCommitQuery: (String) -> Unit,
    isSearching: Boolean,
    results: List<ScoredScreenshot>,
    history: List<SearchHistoryEntity>,
    onClearHistory: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val defaultSuggestions = listOf("My payment to Rahul", "Laptop under ₹60,000", "Train ticket")
    val suggestionRows = remember(history) {
        if (history.isNotEmpty()) history.take(3).map { it.query } else defaultSuggestions
    }
    val filterPills = listOf("All", "Payments", "Shopping", "Education", "Travel", "Programming")
    var activeFilter by remember { mutableStateOf("All") }

    val displayedResults = remember(results, activeFilter) {
        if (activeFilter == "All") results else results.filter { it.item.category == activeFilter }
    }

    Column(Modifier.fillMaxSize()) {
        StaticTabHeader(
            title = "Smart Search",
            subtitle = "Search in any language — just describe what you remember."
        )

        ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = 8.dp, bottom = 116.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedThreeStarIcon(tint = StitchColors.Primary, size = 21.dp)
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Describe what you're looking for…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StitchColors.OnSurfaceVariant
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = StitchColors.OnSurface),
                                    cursorBrush = SolidColor(StitchColors.Primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { onCommitQuery(query) }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Outlined.Close, "Clear", modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(StitchColors.Primary)
                                    .clickable { onCommitQuery(query) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = "Search",
                                    tint = StitchColors.OnPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = StitchColors.OutlineVariant)

                        suggestionRows.forEachIndexed { idx, sug ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onQueryChange(sug)
                                        onCommitQuery(sug)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    sug,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StitchColors.OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Outlined.NorthWest, null, tint = StitchColors.OnSurfaceVariant, modifier = Modifier.size(15.dp))
                            }
                            if (idx < suggestionRows.lastIndex) {
                                HorizontalDivider(color = StitchColors.OutlineVariant)
                            }
                        }
                    }
                }

                // Quick category filter pills
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filterPills.forEach { pill ->
                        val selected = activeFilter == pill
                        Surface(
                            shape = CircleShape,
                            color = if (selected) StitchColors.Primary else StitchColors.SurfaceContainerLowest,
                            border = if (selected) null else StitchColors.GhostBorder,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { activeFilter = pill }
                        ) {
                            Text(
                                pill,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) StitchColors.OnPrimary else StitchColors.OnSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                if (history.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onClearHistory) {
                            Text("Clear recent searches", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isSearching) "Searching…" else "Results", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${displayedResults.size} found",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                    }

                    if (displayedResults.isEmpty()) {
                        StitchEmptyCard(
                            title = "No matching screenshots",
                            subtitle = "Try describing it in different words or another language."
                        )
                    } else {
                        TwoColumnGrid(displayedResults.map { it.item }) { item ->
                            StitchScreenshotCard(item = item, imageHeight = 156, onClick = { onSelectScreenshot(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionsTab(
    collections: List<CollectionEntity>,
    collectionThumbnails: Map<Long, List<String>>,
    allScreenshots: List<ScreenshotEntity>,
    duplicateGroups: List<DuplicateGroup>,
    selectedCollection: CollectionEntity?,
    selectedCollectionItems: List<ScreenshotEntity>,
    onSelectCollection: (CollectionEntity?) -> Unit,
    onCreateCollection: () -> Unit,
    onRequestDeleteCollection: (CollectionEntity) -> Unit,
    onSaveSuggestedCollection: (String, List<ScreenshotEntity>) -> Unit,
    onOpenDuplicates: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val suggested = remember(allScreenshots) { ScreenshotIntelligence.suggestCollections(allScreenshots) }

    BackHandler(enabled = selectedCollection != null) { onSelectCollection(null) }

    AnimatedContent(
        targetState = selectedCollection,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
        label = "collection_drilldown"
    ) { activeCol ->
        if (activeCol != null) {
            Column(Modifier.fillMaxSize()) {
                StaticTabHeader(
                    title = activeCol.name,
                    subtitle = "${selectedCollectionItems.size} screenshot${if (selectedCollectionItems.size == 1) "" else "s"}",
                    onBack = { onSelectCollection(null) }
                ) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onRequestDeleteCollection(activeCol) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.DeleteOutline, "Delete collection", tint = StitchColors.Error, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp)
                            .padding(top = 8.dp, bottom = 116.dp)
                    ) {
                        if (selectedCollectionItems.isEmpty()) {
                            StitchEmptyCard(
                                title = "No screenshots in this collection yet",
                                subtitle = "Open any screenshot and tap the Collection icon to add it here."
                            )
                        } else {
                            TwoColumnGrid(selectedCollectionItems) { item ->
                                StitchScreenshotCard(item = item, imageHeight = 160, onClick = { onSelectScreenshot(item) })
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                StaticTabHeader(
                    title = "Collections",
                    subtitle = "Group screenshots by project or goal"
                ) {
                    Button(
                        onClick = onCreateCollection,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StitchColors.Primary,
                            contentColor = StitchColors.OnPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New", style = MaterialTheme.typography.labelLarge)
                    }
                }

                ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp)
                            .padding(top = 8.dp, bottom = 116.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        val topSuggestion = suggested.firstOrNull()
                        if (topSuggestion != null) {
                            val (title, items) = topSuggestion
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = StitchColors.SurfaceContainerLowest,
                                border = StitchColors.GhostBorder,
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text("Suggested for you", style = MaterialTheme.typography.labelSmall, color = StitchColors.Primary)
                                            Text(title, style = MaterialTheme.typography.titleMedium)
                                        }
                                        AnimatedThreeStarIcon(tint = StitchColors.Primary, size = 20.dp)
                                    }
                                    Text(
                                        "Found ${items.size} related screenshots that fit together.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Button(
                                            onClick = { onSaveSuggestedCollection(title, items) },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = StitchColors.Primary,
                                                contentColor = StitchColors.OnPrimary
                                            )
                                        ) { Text("Create collection", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = StitchColors.SurfaceContainerLowest,
                            border = StitchColors.GhostBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onOpenDuplicates)
                        ) {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(StitchColors.SurfaceContainerLow),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.FilterNone, null, tint = StitchColors.Primary, modifier = Modifier.size(19.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("Duplicate screenshots", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        if (duplicateGroups.isEmpty()) "No duplicates found"
                                        else "${duplicateGroups.size} group(s) ready to review",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Icon(Icons.Outlined.ChevronRight, null, tint = StitchColors.OnSurfaceVariant)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Your collections", style = MaterialTheme.typography.titleMedium)
                            if (collections.isEmpty()) {
                                StitchEmptyCard(
                                    title = "No collections yet",
                                    subtitle = "Tap + New above to group your screenshots."
                                )
                            } else {
                                TwoColumnGrid(collections) { col ->
                                    val thumbs = collectionThumbnails[col.id].orEmpty()
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = StitchColors.SurfaceContainerLowest,
                                        border = StitchColors.GhostBorder,
                                        shadowElevation = 1.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { onSelectCollection(col) }
                                    ) {
                                        Column(
                                            Modifier.padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .height(106.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(StitchColors.SurfaceContainerLow)
                                                    .padding(4.dp)
                                            ) {
                                                when {
                                                    thumbs.size >= 2 -> Row(
                                                        Modifier.fillMaxSize(),
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        FadeInAsyncImage(
                                                            uri = thumbs[0],
                                                            contentDescription = null,
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .clip(RoundedCornerShape(10.dp))
                                                        )
                                                        FadeInAsyncImage(
                                                            uri = thumbs[1],
                                                            contentDescription = null,
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                                .clip(RoundedCornerShape(10.dp))
                                                        )
                                                    }
                                                    thumbs.size == 1 -> FadeInAsyncImage(
                                                        uri = thumbs[0],
                                                        contentDescription = null,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .clip(RoundedCornerShape(10.dp))
                                                    )
                                                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Outlined.FolderSpecial, null, tint = StitchColors.Outline)
                                                    }
                                                }
                                            }
                                            Column(
                                                Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(col.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${thumbs.size} screenshot${if (thumbs.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FavouritesTab(
    favourites: List<ScreenshotEntity>,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val pinned = remember(favourites) { favourites.filter { it.isPinned } }
    val starred = remember(favourites) { favourites.filter { it.isFavourite } }

    Column(Modifier.fillMaxSize()) {
        StaticTabHeader(
            title = "Favourites",
            subtitle = "Your pinned and starred screenshots for quick access."
        )

        ScrollEdgeFadeBox(modifier = Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = 8.dp, bottom = 116.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (pinned.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.PushPin, null, tint = StitchColors.Tertiary, modifier = Modifier.size(18.dp))
                            Text("Pinned", style = MaterialTheme.typography.titleMedium)
                        }
                        TwoColumnGrid(pinned) { item ->
                            StitchScreenshotCard(item = item, showStar = item.isFavourite, imageHeight = 152, onClick = { onSelectScreenshot(item) })
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Starred screenshots", style = MaterialTheme.typography.titleMedium)
                    if (starred.isEmpty() && pinned.isEmpty()) {
                        StitchEmptyCard(
                            title = "No favourites yet",
                            subtitle = "Open any screenshot and tap Star or Pin to keep it here."
                        )
                    } else if (starred.isEmpty()) {
                        StitchEmptyCard(
                            title = "No starred screenshots",
                            subtitle = "Tap Star on any screenshot to add it here."
                        )
                    } else {
                        TwoColumnGrid(starred) { item ->
                            StitchScreenshotCard(item = item, showStar = true, imageHeight = 152, onClick = { onSelectScreenshot(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FadeInAsyncImage(
    uri: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val request = remember(uri) {
        ImageRequest.Builder(context)
            .data(uri)
            .crossfade(220)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = Alignment.TopCenter
    )
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (actionLabel != null && onAction != null) {
            Surface(
                shape = CircleShape,
                color = StitchColors.SurfaceContainerLow,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = StitchColors.Primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun <T> TwoColumnGrid(
    items: List<T>,
    content: @Composable (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(2).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.weight(1f)) { content(rowItems[0]) }
                if (rowItems.size > 1) {
                    Box(Modifier.weight(1f)) { content(rowItems[1]) }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun StitchScreenshotCard(
    item: ScreenshotEntity,
    showStar: Boolean = false,
    showCategoryPill: Boolean = true,
    imageHeight: Int = 152,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = StitchColors.SurfaceContainerLowest,
        border = StitchColors.GhostBorder,
        shadowElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            Modifier.padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                FadeInAsyncImage(
                    uri = item.uri,
                    contentDescription = item.displayName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imageHeight.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StitchColors.SurfaceContainerLow)
                )
                if (showCategoryPill) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.InverseSurface.copy(alpha = 0.76f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            item.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    listOfNotNull(
                        item.sourceApp.ifBlank { null },
                        formatShortDate(item.dateAddedSeconds).ifBlank { null }
                    ).joinToString(" • ").ifBlank { item.category },
                    style = MaterialTheme.typography.bodySmall,
                    color = StitchColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showStar || item.isFavourite) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Starred",
                        tint = StitchColors.Tertiary,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StitchEmptyCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = StitchColors.SurfaceContainerLowest,
        border = StitchColors.GhostBorder,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StitchColors.SurfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Image, null, tint = StitchColors.OnSurfaceVariant, modifier = Modifier.size(24.dp))
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}
