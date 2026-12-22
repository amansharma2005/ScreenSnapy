package com.screenshotorganiser.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.screenshotorganiser.ai.DuplicateGroup
import com.screenshotorganiser.ai.ScoredScreenshot
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.CategoryCount
import com.screenshotorganiser.data.CollectionEntity
import com.screenshotorganiser.data.ScreenshotEntity
import com.screenshotorganiser.data.SearchHistoryEntity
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
    else -> "Other captures"
}

@Composable
fun HomeTab(
    screenshots: List<ScreenshotEntity>,
    favourites: List<ScreenshotEntity>,
    collections: List<CollectionEntity>,
    collectionCounts: Map<Long, Int>,
    isScanning: Boolean,
    scanMessage: String,
    onSubmitQuickSearch: (String) -> Unit,
    onSeeAllCategories: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSeeAllFavourites: () -> Unit,
    onSeeAllCollections: () -> Unit,
    onSelectCollection: (CollectionEntity) -> Unit,
    onRefresh: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    var quickQuery by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    val latest = screenshots.firstOrNull()
    val shortcutCategories = listOf("Payments", "Programming", "Education", "Shopping", "Travel", "Documents")
    val quickSuggestions = listOf("₹2,500 payment", "Python code error", "Train ticket")

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // AI Smart Search Bar + Suggestions + Latest Capture Hero
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = CircleShape,
                color = StitchColors.SurfaceContainerLowest,
                border = StitchColors.GhostBorder,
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
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (quickQuery.isEmpty()) {
                            Text(
                                "Find ₹2,500 payment, Python error...",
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(StitchColors.Primary)
                            .clickable {
                                onSubmitQuickSearch(quickQuery)
                                quickQuery = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = "Search screenshots",
                            tint = StitchColors.OnPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Suggested Natural-Language Chips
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
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Featured Latest Capture Hero Card
            if (latest != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(224.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(StitchColors.SurfaceContainerLowest)
                        .border(1.dp, StitchColors.OutlineVariant, RoundedCornerShape(24.dp))
                        .clickable { onSelectScreenshot(latest) }
                ) {
                    AsyncImage(
                        model = latest.uri,
                        contentDescription = latest.displayName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.45f to StitchColors.InverseSurface.copy(alpha = 0.35f),
                                    1f to StitchColors.InverseSurface.copy(alpha = 0.90f)
                                )
                            )
                    )
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.InverseSurface.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            "Latest capture",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.InverseOnSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                latest.displayName.substringBeforeLast('.'),
                                style = MaterialTheme.typography.headlineMedium,
                                color = StitchColors.InverseOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(
                                    latest.extractedInfo.ifBlank { latest.category },
                                    formatFullDate(latest.dateAddedSeconds).ifBlank { null }
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = StitchColors.InverseOnSurface.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(StitchColors.SurfaceContainerLowest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.ArrowForward,
                                contentDescription = "Open latest screenshot",
                                tint = StitchColors.OnSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(StitchColors.SurfaceContainerLow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Image, null, tint = StitchColors.OnSurface)
                        }
                        Text("No screenshots found yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (isScanning) scanMessage else "Take a screenshot on this device, then tap Scan now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onRefresh,
                            enabled = !isScanning,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StitchColors.Primary,
                                contentColor = StitchColors.OnPrimary
                            )
                        ) {
                            Text(if (isScanning) "Scanning…" else "Scan now")
                        }
                    }
                }
            }
        }

        // Category Shortcuts
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader("Categories", actionLabel = "See all", onAction = onSeeAllCategories)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                shortcutCategories.forEach { cat ->
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSelectCategory(cat) }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                categoryIcon(cat),
                                contentDescription = null,
                                tint = StitchColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(cat, style = MaterialTheme.typography.labelLarge, color = StitchColors.OnSurface)
                        }
                    }
                }
            }
        }

        // Recently Added (2-column grid)
        if (screenshots.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "Recently added",
                    subtitle = scanMessage,
                    actionLabel = if (isScanning) "Scanning…" else "Scan now",
                    onAction = onRefresh
                )
                TwoColumnGrid(screenshots.take(8)) { item ->
                    StitchScreenshotCard(item = item, onClick = { onSelectScreenshot(item) })
                }
            }
        }

        // Favourites Horizontal Carousel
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
                            imageHeight = 112,
                            modifier = Modifier.width(176.dp),
                            onClick = { onSelectScreenshot(fav) }
                        )
                    }
                }
            }
        }

        // Recent Collections (2-column grid)
        if (collections.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader("Recent collections", actionLabel = "See all", onAction = onSeeAllCollections)
                TwoColumnGrid(collections.take(4)) { col ->
                    val count = collectionCounts[col.id] ?: 0
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectCollection(col) }
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    col.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = StitchColors.OnSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                "$count screenshot${if (count == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall
                            )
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
    val sortedItems = remember(screenshots, selectedCategory) {
        if (selectedCategory == null) screenshots else screenshots.filter { it.category == selectedCategory }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Categories", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Automatically organised by on-device AI and OCR. Tap any category to filter.",
                style = MaterialTheme.typography.bodyMedium,
                color = StitchColors.OnSurfaceVariant
            )
        }

        TwoColumnGrid(ScreenshotIntelligence.ALL_CATEGORIES) { cat ->
            val count = countMap[cat] ?: 0
            val isSelected = selectedCategory == cat
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) StitchColors.SurfaceContainerLow else StitchColors.SurfaceContainerLowest,
                border = if (isSelected) BorderStroke(1.5.dp, StitchColors.Primary) else StitchColors.GhostBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectCategory(if (isSelected) null else cat) }
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(StitchColors.SurfaceContainerLow),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                categoryIcon(cat),
                                contentDescription = null,
                                tint = StitchColors.Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            "$count",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(cat, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(categorySubtitle(cat), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
            }
        }

        // Recently sorted by AI (filtered by tapped category)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(
                title = selectedCategory?.let { "$it screenshots" } ?: "Recently sorted by AI",
                actionLabel = if (selectedCategory != null) "Show all" else null,
                onAction = { onSelectCategory(null) }
            )
            if (sortedItems.isEmpty()) {
                StitchEmptyCard(
                    title = if (selectedCategory != null) "No screenshots in $selectedCategory" else "No screenshots indexed yet",
                    subtitle = "Captured screenshots matching this category will appear here automatically."
                )
            } else {
                TwoColumnGrid(sortedItems) { item ->
                    StitchScreenshotCard(item = item, imageHeight = 128, onClick = { onSelectScreenshot(item) })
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
    results: List<ScoredScreenshot>,
    history: List<SearchHistoryEntity>,
    hindiOcrEnabled: Boolean,
    onToggleHindiOcr: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val defaultSuggestions = listOf("Python indentation error", "Laptop under ₹60,000", "My payment to Rahul")
    val suggestionRows = remember(history) {
        if (history.isNotEmpty()) history.take(3).map { it.query } else defaultSuggestions
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Smart Search", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Combines semantic meaning and OCR text search locally on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = StitchColors.OnSurfaceVariant
            )
        }

        // Unified Search Bar + Suggestions Card (searchbar-with-suggestions)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StitchColors.SurfaceContainerLowest,
                border = StitchColors.GhostBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = StitchColors.Primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "Describe what you're looking for...",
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
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(StitchColors.Primary)
                                .clickable { onCommitQuery(query) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.ArrowForward,
                                contentDescription = "Submit search",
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
                                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                            Icon(
                                Icons.Outlined.NorthWest,
                                contentDescription = null,
                                tint = StitchColors.OnSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (idx < suggestionRows.lastIndex) {
                            HorizontalDivider(color = StitchColors.OutlineVariant)
                        }
                    }
                }
            }

            // Mode filter chips
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = StitchColors.Primary
                ) {
                    Text(
                        "Hybrid AI + OCR",
                        style = MaterialTheme.typography.labelSmall,
                        color = StitchColors.OnPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (hindiOcrEnabled) StitchColors.SurfaceContainerLowest else StitchColors.SurfaceContainerLow,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onToggleHindiOcr(!hindiOcrEnabled) }
                ) {
                    Text(
                        if (hindiOcrEnabled) "English & Hindi" else "English only",
                        style = MaterialTheme.typography.labelSmall,
                        color = StitchColors.OnSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text("Clear history", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Top Matches
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Top matches", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${results.size} result${if (results.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StitchColors.OnSurfaceVariant
                )
            }

            if (results.isEmpty()) {
                StitchEmptyCard(
                    title = "No matching screenshots",
                    subtitle = "Try another natural-language query or capture more screenshots."
                )
            } else {
                results.forEach { scored ->
                    val item = scored.item
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectScreenshot(item) }
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                modifier = Modifier
                                    .width(80.dp)
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StitchColors.SurfaceContainerLow),
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter
                            )
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        if (scored.score >= 0.6) "Semantic match" else "OCR keyword",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (scored.score >= 0.6) StitchColors.Primary else StitchColors.Secondary
                                    )
                                    Text(
                                        formatShortDate(item.dateAddedSeconds),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Text(
                                    item.displayName.substringBeforeLast('.'),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    item.description.ifBlank { item.ocrText.take(100).ifBlank { item.category } },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.extractedInfo.isNotBlank()) {
                                    Text(
                                        item.extractedInfo,
                                        style = StitchMonoStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
fun CollectionsTab(
    collections: List<CollectionEntity>,
    collectionThumbnails: Map<Long, List<String>>,
    allScreenshots: List<ScreenshotEntity>,
    duplicateGroups: List<DuplicateGroup>,
    selectedCollection: CollectionEntity?,
    selectedCollectionItems: List<ScreenshotEntity>,
    onSelectCollection: (CollectionEntity?) -> Unit,
    onCreateCollection: () -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onSaveSuggestedCollection: (String, List<ScreenshotEntity>) -> Unit,
    onOpenDuplicates: () -> Unit,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val suggested = remember(allScreenshots) { ScreenshotIntelligence.suggestCollections(allScreenshots) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        if (selectedCollection != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(selectedCollection.name, style = MaterialTheme.typography.headlineLarge)
                    Text("${selectedCollectionItems.size} screenshots", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        onDeleteCollection(selectedCollection.id)
                        onSelectCollection(null)
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, "Delete collection", tint = StitchColors.OnSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = { onSelectCollection(null) },
                        shape = CircleShape,
                        border = StitchColors.GhostBorder
                    ) { Text("Back") }
                }
            }
            if (selectedCollectionItems.isEmpty()) {
                StitchEmptyCard(
                    title = "No screenshots in this collection yet",
                    subtitle = "Save one from Home by opening any screenshot and tapping Collections."
                )
            } else {
                TwoColumnGrid(selectedCollectionItems) { item ->
                    StitchScreenshotCard(item = item, onClick = { onSelectScreenshot(item) })
                }
            }
            return
        }

        // Header + "+ New" pill CTA
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Collections", style = MaterialTheme.typography.headlineLarge)
                Text("Group screenshots by project or goal", style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = onCreateCollection,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StitchColors.Primary,
                    contentColor = StitchColors.OnPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", style = MaterialTheme.typography.labelLarge)
            }
        }

        // AI-Suggested Smart Collection Card (card-action)
        val topSuggestion = suggested.firstOrNull()
        if (topSuggestion != null) {
            val (title, items) = topSuggestion
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StitchColors.SurfaceContainerLow,
                border = StitchColors.GhostBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Suggested by AI", style = MaterialTheme.typography.labelSmall, color = StitchColors.Primary)
                            Text(title, style = MaterialTheme.typography.titleMedium)
                        }
                        Icon(Icons.Outlined.AutoAwesome, null, tint = StitchColors.Primary, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        "Found ${items.size} related screenshots that belong together.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StitchColors.OnSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = { onSaveSuggestedCollection(title, items) },
                            shape = CircleShape,
                            border = StitchColors.GhostBorder,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = StitchColors.SurfaceContainerLowest,
                                contentColor = StitchColors.Primary
                            )
                        ) {
                            Text("Create collection", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Duplicate Screenshots review card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StitchColors.SurfaceContainerLowest,
            border = StitchColors.GhostBorder,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenDuplicates)
        ) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(StitchColors.SurfaceContainerLow),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.FilterNone, null, tint = StitchColors.Primary, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("Review duplicates", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (duplicateGroups.isEmpty()) "No duplicate screenshots detected"
                        else "${duplicateGroups.size} duplicate group(s) ready to review",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = StitchColors.OnSurfaceVariant)
            }
        }

        // Personal Collections 2-column grid with thumbnail collages
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your collections", style = MaterialTheme.typography.titleMedium)
            if (collections.isEmpty()) {
                StitchEmptyCard(
                    title = "No collections yet",
                    subtitle = "Tap + New above to group screenshots by project or goal."
                )
            } else {
                TwoColumnGrid(collections) { col ->
                    val thumbs = collectionThumbnails[col.id].orEmpty()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectCollection(col) }
                    ) {
                        Column(
                            Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(96.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StitchColors.SurfaceContainerLow)
                                    .padding(4.dp)
                            ) {
                                when {
                                    thumbs.size >= 2 -> Row(
                                        Modifier.fillMaxSize(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AsyncImage(
                                            model = thumbs[0],
                                            contentDescription = null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter
                                        )
                                        AsyncImage(
                                            model = thumbs[1],
                                            contentDescription = null,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter
                                        )
                                    }
                                    thumbs.size == 1 -> AsyncImage(
                                        model = thumbs[0],
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter
                                    )
                                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.FolderSpecial, null, tint = StitchColors.Outline)
                                    }
                                }
                            }
                            Column(
                                Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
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

@Composable
fun FavouritesTab(
    favourites: List<ScreenshotEntity>,
    onSelectScreenshot: (ScreenshotEntity) -> Unit
) {
    val pinned = remember(favourites) { favourites.filter { it.isPinned } }
    val starred = remember(favourites) { favourites.filter { it.isFavourite } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Favourites", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Pinned screenshots, personal notes, and custom tags for quick access.",
                style = MaterialTheme.typography.bodyMedium,
                color = StitchColors.OnSurfaceVariant
            )
        }

        if (pinned.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.PushPin, null, tint = StitchColors.Tertiary, modifier = Modifier.size(18.dp))
                    Text("Pinned", style = MaterialTheme.typography.titleMedium)
                }
                pinned.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectScreenshot(item) }
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                modifier = Modifier
                                    .width(80.dp)
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StitchColors.SurfaceContainerLow),
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        item.displayName.substringBeforeLast('.'),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.Star, null, tint = StitchColors.Tertiary, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    item.notes.ifBlank { item.description.ifBlank { "Pinned for quick access." } },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = StitchColors.SurfaceContainer
                                    ) {
                                        Text(
                                            item.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StitchColors.OnSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (item.extractedInfo.isNotBlank()) {
                                        Text(
                                            item.extractedInfo,
                                            style = StitchMonoStyle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Starred screenshots", style = MaterialTheme.typography.titleMedium)
            if (starred.isEmpty() && pinned.isEmpty()) {
                StitchEmptyCard(
                    title = "No favourites yet",
                    subtitle = "Open any screenshot to pin or star it for quick access."
                )
            } else if (starred.isEmpty()) {
                StitchEmptyCard(
                    title = "No starred screenshots",
                    subtitle = "Tap Star on any screenshot detail view to add it here."
                )
            } else {
                TwoColumnGrid(starred) { item ->
                    StitchScreenshotCard(
                        item = item,
                        showStar = true,
                        imageHeight = 128,
                        onClick = { onSelectScreenshot(item) }
                    )
                }
            }
        }
    }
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
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = StitchColors.Primary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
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
    imageHeight: Int = 144,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StitchColors.SurfaceContainerLowest,
        border = StitchColors.GhostBorder,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imageHeight.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StitchColors.SurfaceContainerLow),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter
                )
                if (item.needsReview && !item.userCorrected) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.InverseSurface.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            "Review",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.InverseOnSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.displayName.substringBeforeLast('.'),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = item.extractedInfo.ifBlank {
                        listOfNotNull(
                            item.category,
                            formatShortDate(item.dateAddedSeconds).ifBlank { null }
                        ).joinToString(" • ")
                    }
                    Text(
                        meta,
                        style = if (item.category == "Programming" && item.extractedInfo.isNotBlank()) StitchMonoStyle
                        else MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showStar || item.isFavourite) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Favourited",
                        tint = StitchColors.Tertiary,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StitchEmptyCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StitchColors.SurfaceContainerLowest,
        border = StitchColors.GhostBorder,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.Image, null, tint = StitchColors.Outline, modifier = Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}
