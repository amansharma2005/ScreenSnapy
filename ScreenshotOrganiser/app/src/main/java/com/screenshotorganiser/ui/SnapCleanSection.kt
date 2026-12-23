package com.screenshotorganiser.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.screenshotorganiser.data.ImageTypeClassifier
import com.screenshotorganiser.data.ScreenshotEntity
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private fun imageTypeIcon(imageType: String): ImageVector = when (imageType) {
    "Screenshot", "WhatsApp Screenshot" -> Icons.Outlined.Screenshot
    "WhatsApp Image", "Telegram Image" -> Icons.Outlined.Forum
    "Instagram Image" -> Icons.Outlined.PhotoLibrary
    "Camera Photo" -> Icons.Outlined.PhotoCamera
    "Downloaded Image" -> Icons.Outlined.Download
    "Document Image" -> Icons.Outlined.Description
    else -> Icons.Outlined.Image
}

/**
 * Interactive SnapClean rotational swipe card stack on the Home screen.
 * Uses real MediaStore gallery thumbnails, evidence-based image-type & original capture-date labels,
 * curved rotational drag physics with 3D perspective depth, and safe Keep/Clear/Undo actions.
 */
@Composable
fun SnapCleanSection(
    queue: List<ScreenshotEntity>,
    pendingDeletion: List<ScreenshotEntity>,
    totalLibraryCount: Int,
    canUndo: Boolean,
    isScanning: Boolean,
    onKeep: (ScreenshotEntity) -> Unit,
    onClear: (ScreenshotEntity) -> Unit,
    onUndo: () -> Unit,
    onResetReviewed: () -> Unit,
    onOpenPendingDeletion: () -> Unit,
    onScanNow: () -> Unit,
    onPreviewImage: (ScreenshotEntity) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholdPx = remember(density) { with(density) { 108.dp.toPx() } }

    val topCard = queue.firstOrNull()
    val pendingBytes = remember(pendingDeletion) { pendingDeletion.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } }

    // Shared Animatables bound to the active top card so both drag gestures and Keep/Clear buttons
    // drive the exact same natural curved rotational exit animation.
    val offsetX = remember(topCard?.uri) { Animatable(0f) }
    val offsetY = remember(topCard?.uri) { Animatable(0f) }
    val cardRotation = remember(topCard?.uri) { Animatable(0f) }
    val cardScale = remember(topCard?.uri) { Animatable(1f) }
    val cardAlpha = remember(topCard?.uri) { Animatable(1f) }
    var isAnimating by remember(topCard?.uri) { mutableStateOf(false) }

    fun triggerDecision(item: ScreenshotEntity, isKeep: Boolean) {
        if (isAnimating) return
        isAnimating = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val dir = if (isKeep) 1f else -1f
            val targetX = dir * with(density) { 420.dp.toPx() }
            val targetY = offsetY.value + with(density) { 74.dp.toPx() }
            val targetRot = dir * 24f

            val j1 = launch { offsetX.animateTo(targetX, tween(270, easing = FastOutSlowInEasing)) }
            val j2 = launch { offsetY.animateTo(targetY, tween(270, easing = FastOutSlowInEasing)) }
            val j3 = launch { cardRotation.animateTo(targetRot, tween(270, easing = FastOutSlowInEasing)) }
            val j4 = launch { cardScale.animateTo(0.86f, tween(270, easing = FastOutSlowInEasing)) }
            val j5 = launch { cardAlpha.animateTo(0f, tween(230, easing = FastOutSlowInEasing)) }
            j1.join(); j2.join(); j3.join(); j4.join(); j5.join()

            if (isKeep) onKeep(item) else onClear(item)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Section Header
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("SnapClean", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Swipe through your images. Keep what matters. Clear what doesn't.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StitchColors.OnSurfaceVariant
                )
            }
            if (queue.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder
                ) {
                    Text(
                        "${queue.size} to review",
                        style = MaterialTheme.typography.labelSmall,
                        color = StitchColors.OnSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Pending Deletion Review Pill (safe queue indicator with real recoverable bytes)
        AnimatedVisibility(
            visible = pendingDeletion.isNotEmpty(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFFEF2F2),
                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPendingDeletion)
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Outlined.DeleteSweep,
                            contentDescription = null,
                            tint = StitchColors.Error,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            buildString {
                                append("${pendingDeletion.size} pending deletion")
                                if (pendingBytes > 0L) {
                                    append(" • ")
                                    append(ImageTypeClassifier.formatStorageSize(pendingBytes))
                                }
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = Color(0xFF991B1B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.Error
                    ) {
                        Text(
                            "Review",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        when {
            topCard != null -> {
                val visibleCards = remember(queue) { queue.take(3) }
                val dragProgress = (hypot(offsetX.value, offsetY.value) / thresholdPx).coerceIn(0f, 1f)
                val keepBadgeAlpha = ((offsetX.value - 24f) / (thresholdPx * 0.85f)).coerceIn(0f, 1f)
                val clearBadgeAlpha = ((-offsetX.value - 24f) / (thresholdPx * 0.85f)).coerceIn(0f, 1f)

                // Overlapping 3-Card Rotational Deck
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(332.dp)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    for (index in visibleCards.lastIndex downTo 0) {
                        val item = visibleCards[index]
                        key(item.uri) {
                            val isTop = index == 0
                            if (!isTop) {
                                // Smoothly promote background cards forward as top card drags
                                val baseRot = if (index == 1) 4.6f else -5.4f
                                val targetRot = if (index == 1) 0f else 4.6f
                                val baseScale = if (index == 1) 0.93f else 0.87f
                                val targetScale = if (index == 1) 1.0f else 0.93f
                                val baseTransX = if (index == 1) 14f else -14f
                                val targetTransX = if (index == 1) 0f else 14f
                                val baseTransY = if (index == 1) 10f else 18f
                                val targetTransY = if (index == 1) 0f else 10f
                                val baseAlpha = if (index == 1) 0.95f else 0.86f
                                val targetAlpha = if (index == 1) 1.0f else 0.95f

                                val rot = lerpFloat(baseRot, targetRot, dragProgress)
                                val scl = lerpFloat(baseScale, targetScale, dragProgress)
                                val tx = with(density) { lerpFloat(baseTransX, targetTransX, dragProgress).dp.toPx() }
                                val ty = with(density) { lerpFloat(baseTransY, targetTransY, dragProgress).dp.toPx() }
                                val alp = lerpFloat(baseAlpha, targetAlpha, dragProgress)

                                SnapCleanCardSurface(
                                    item = item,
                                    showLabels = false,
                                    keepAlpha = 0f,
                                    clearAlpha = 0f,
                                    modifier = Modifier
                                        .fillMaxWidth(0.88f)
                                        .fillMaxHeight()
                                        .graphicsLayer {
                                            translationX = tx
                                            translationY = ty
                                            rotationZ = rot
                                            scaleX = scl
                                            scaleY = scl
                                            alpha = alp
                                            cameraDistance = 14f * density.density
                                        }
                                )
                            } else {
                                SnapCleanCardSurface(
                                    item = item,
                                    showLabels = true,
                                    keepAlpha = keepBadgeAlpha,
                                    clearAlpha = clearBadgeAlpha,
                                    modifier = Modifier
                                        .fillMaxWidth(0.88f)
                                        .fillMaxHeight()
                                        .graphicsLayer {
                                            translationX = offsetX.value
                                            translationY = offsetY.value
                                            rotationZ = cardRotation.value
                                            // Subtle 3D tilt around Y axis for physical photo-stack depth
                                            rotationY = (offsetX.value / 34f).coerceIn(-11f, 11f)
                                            scaleX = cardScale.value
                                            scaleY = cardScale.value
                                            alpha = cardAlpha.value
                                            cameraDistance = 14f * density.density
                                        }
                                        .pointerInput(item.uri) {
                                            detectTapGestures(
                                                onTap = {
                                                    if (!isAnimating) onPreviewImage(item)
                                                }
                                            )
                                        }
                                        .pointerInput(item.uri) {
                                            detectDragGestures(
                                                onDragEnd = {
                                                    if (isAnimating) return@detectDragGestures
                                                    val x = offsetX.value
                                                    val y = offsetY.value
                                                    val curvedScore = hypot(x, y * 0.45f)
                                                    when {
                                                        x > thresholdPx * 0.85f || (x > thresholdPx * 0.55f && curvedScore > thresholdPx) ->
                                                            triggerDecision(item, isKeep = true)
                                                        x < -thresholdPx * 0.85f || (x < -thresholdPx * 0.55f && curvedScore > thresholdPx) ->
                                                            triggerDecision(item, isKeep = false)
                                                        else -> {
                                                            scope.launch {
                                                                val springSpec = spring<Float>(
                                                                    dampingRatio = 0.68f,
                                                                    stiffness = Spring.StiffnessMediumLow
                                                                )
                                                                launch { offsetX.animateTo(0f, springSpec) }
                                                                launch { offsetY.animateTo(0f, springSpec) }
                                                                launch { cardRotation.animateTo(0f, springSpec) }
                                                            }
                                                        }
                                                    }
                                                },
                                                onDragCancel = {
                                                    if (isAnimating) return@detectDragGestures
                                                    scope.launch {
                                                        val springSpec = spring<Float>(
                                                            dampingRatio = 0.72f,
                                                            stiffness = Spring.StiffnessMediumLow
                                                        )
                                                        launch { offsetX.animateTo(0f, springSpec) }
                                                        launch { offsetY.animateTo(0f, springSpec) }
                                                        launch { cardRotation.animateTo(0f, springSpec) }
                                                    }
                                                }
                                            ) { change, dragAmount ->
                                                if (isAnimating) return@detectDragGestures
                                                change.consume()
                                                scope.launch {
                                                    val nextX = offsetX.value + dragAmount.x
                                                    val nextY = (offsetY.value + dragAmount.y).coerceIn(-190f, 190f)
                                                    // Natural rotational arc around center responding to drag direction & curve
                                                    val nextRot = (nextX / 17f + (nextX * nextY) / 160_000f)
                                                        .coerceIn(-24f, 24f)
                                                    offsetX.snapTo(nextX)
                                                    offsetY.snapTo(nextY)
                                                    cardRotation.snapTo(nextRot)
                                                }
                                            }
                                        }
                                )
                            }
                        }
                    }
                }

                // Minimal Keep / Undo / Clear Controls matching ScreenSnapy design language
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, StitchColors.Error.copy(alpha = 0.35f)),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = !isAnimating) { triggerDecision(topCard, isKeep = false) }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "Clear",
                                tint = StitchColors.Error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "Clear",
                                style = MaterialTheme.typography.labelLarge,
                                color = StitchColors.Error
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = StitchColors.SurfaceContainerLowest,
                        border = StitchColors.GhostBorder,
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .alpha(if (canUndo) 1f else 0.4f)
                            .clip(CircleShape)
                            .clickable(enabled = canUndo && !isAnimating) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUndo()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Undo,
                                contentDescription = "Undo",
                                tint = StitchColors.OnSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = StitchColors.Primary,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = !isAnimating) { triggerDecision(topCard, isKeep = true) }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 24.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Keep",
                                tint = StitchColors.OnPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "Keep",
                                style = MaterialTheme.typography.labelLarge,
                                color = StitchColors.OnPrimary
                            )
                        }
                    }
                }
            }

            totalLibraryCount == 0 -> {
                // Clean empty state when no images exist on device yet
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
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
                            Icon(Icons.Outlined.Style, null, tint = StitchColors.Primary, modifier = Modifier.size(24.dp))
                        }
                        Text("Ready to tidy up", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Scan your gallery to start reviewing images with SnapClean.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Button(
                            onClick = onScanNow,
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

            else -> {
                // All images reviewed state
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = StitchColors.SurfaceContainerLowest,
                    border = StitchColors.GhostBorder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(StitchColors.Success.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = StitchColors.Success, modifier = Modifier.size(26.dp))
                        }
                        Text("All caught up!", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "You've reviewed all available images.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (canUndo) {
                                Surface(
                                    shape = CircleShape,
                                    color = StitchColors.SurfaceContainerLowest,
                                    border = StitchColors.GhostBorder,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onUndo)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Undo,
                                            contentDescription = "Undo",
                                            tint = StitchColors.OnSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = onResetReviewed,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                Text("Review again", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = onScanNow,
                                enabled = !isScanning,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StitchColors.Primary,
                                    contentColor = StitchColors.OnPrimary
                                )
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isScanning) "Scanning…" else "Refresh",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapCleanCardSurface(
    item: ScreenshotEntity,
    showLabels: Boolean,
    keepAlpha: Float,
    clearAlpha: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dateText = remember(item.dateTakenMillis, item.dateAddedSeconds) {
        ImageTypeClassifier.formatCaptureDate(item.dateTakenMillis, item.dateAddedSeconds)
    }

    // Low-RAM thumbnail request (never decodes full 12MP camera photos in the deck)
    val imageRequest = remember(item.uri) {
        ImageRequest.Builder(context)
            .data(item.uri)
            .size(540, 720)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(140)
            .build()
    }

    val borderColor = when {
        keepAlpha > 0.15f -> StitchColors.Success.copy(alpha = (keepAlpha * 0.85f).coerceIn(0f, 0.85f))
        clearAlpha > 0.15f -> StitchColors.Error.copy(alpha = (clearAlpha * 0.85f).coerceIn(0f, 0.85f))
        else -> Color.White.copy(alpha = 0.65f)
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = StitchColors.SurfaceContainerLowest,
        border = BorderStroke(if (keepAlpha > 0.15f || clearAlpha > 0.15f) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .shadow(
                elevation = if (showLabels) 12.dp else 5.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = Color.Black.copy(alpha = 0.18f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .clip(RoundedCornerShape(26.dp))
    ) {
        Box(Modifier.fillMaxSize().background(StitchColors.SurfaceContainerLow)) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle top scrim so Image Type & Date badges remain legible over bright screenshots
            if (showLabels) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.48f),
                                1f to Color.Transparent
                            )
                        )
                )

                // Top Row: Image Type (top-left) + Original Image Date (top-right)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xC9101016)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageTypeIcon(item.imageType),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    item.imageType.ifBlank { "Other Image" },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Surface(
                        shape = CircleShape,
                        color = Color(0xC9101016)
                    ) {
                        Text(
                            dateText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Green KEEP stamp overlay when dragging right
            if (keepAlpha > 0.02f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(StitchColors.Success.copy(alpha = keepAlpha * 0.14f))
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StitchColors.Success.copy(alpha = 0.92f),
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .alpha(keepAlpha)
                        .graphicsLayer { rotationZ = -10f }
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(
                            "KEEP",
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.2.sp),
                            color = Color.White
                        )
                    }
                }
            }

            // Red CLEAR stamp overlay when dragging left
            if (clearAlpha > 0.02f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(StitchColors.Error.copy(alpha = clearAlpha * 0.16f))
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StitchColors.Error.copy(alpha = 0.92f),
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .alpha(clearAlpha)
                        .graphicsLayer { rotationZ = 10f }
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(
                            "CLEAR",
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.2.sp),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

private fun lerpFloat(start: Float, end: Float, t: Float): Float = start + (end - start) * t

/**
 * Safe Pending Deletion review sheet: shows real recoverable storage size from MediaStore,
 * allows restoring individual/all items, and moves selected items to the device's system
 * Recycle Bin (MediaStore.createTrashRequest) — never permanently deleting from ScreenSnapy.
 */
@Composable
fun PendingDeletionDialog(
    items: List<ScreenshotEntity>,
    onRestoreOne: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onMoveToTrash: (List<String>) -> Unit,
    onPreview: (ScreenshotEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedUris by remember(items) { mutableStateOf(items.map { it.uri }.toSet()) }

    val selectedItems = remember(items, selectedUris) { items.filter { it.uri in selectedUris } }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(28.dp),
            color = StitchColors.Surface
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Pending deletion", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            if (selectedItems.isEmpty()) "Select images to clear or restore"
                            else "${selectedItems.size} selected • ${ImageTypeClassifier.formatStorageSize(selectedBytes)} recoverable",
                            style = MaterialTheme.typography.bodySmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                }

                if (items.isEmpty()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No images pending deletion", style = MaterialTheme.typography.bodyMedium, color = StitchColors.OnSurfaceVariant)
                    }
                } else {
                    // Quick Select / Restore all bar
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                selectedUris = if (selectedUris.size == items.size) emptySet()
                                else items.map { it.uri }.toSet()
                            }
                        ) {
                            Text(if (selectedUris.size == items.size) "Deselect all" else "Select all")
                        }
                        TextButton(onClick = {
                            onRestoreAll()
                            onDismiss()
                        }) {
                            Text("Restore all")
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(items, key = { it.uri }) { item ->
                            val isSelected = item.uri in selectedUris
                            val thumbRequest = remember(item.uri) {
                                ImageRequest.Builder(context)
                                    .data(item.uri)
                                    .size(160, 160)
                                    .build()
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = StitchColors.SurfaceContainerLowest,
                                border = if (isSelected) BorderStroke(1.dp, StitchColors.Error.copy(alpha = 0.4f)) else StitchColors.GhostBorder,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedUris = if (isSelected) selectedUris - item.uri else selectedUris + item.uri
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedUris = if (checked) selectedUris + item.uri else selectedUris - item.uri
                                        }
                                    )
                                    AsyncImage(
                                        model = thumbRequest,
                                        contentDescription = item.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(StitchColors.SurfaceContainerLow)
                                            .clickable { onPreview(item) }
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            item.imageType.ifBlank { "Other Image" },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            buildString {
                                                append(ImageTypeClassifier.formatCaptureDate(item.dateTakenMillis, item.dateAddedSeconds))
                                                if (item.fileSizeBytes > 0L) {
                                                    append(" • ")
                                                    append(ImageTypeClassifier.formatStorageSize(item.fileSizeBytes))
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StitchColors.OnSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(onClick = { onRestoreOne(item.uri) }) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Undo,
                                            contentDescription = "Restore",
                                            tint = StitchColors.OnSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Action: Recycle Bin only (never permanently deletes from ScreenSnapy)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(StitchColors.SurfaceContainerLowest)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Button(
                            onClick = { onMoveToTrash(selectedItems.map { it.uri }) },
                            enabled = selectedItems.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StitchColors.Primary,
                                contentColor = StitchColors.OnPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (selectedItems.isEmpty()) "Move to Recycle Bin"
                                else "Move to Recycle Bin (${selectedItems.size})"
                            )
                        }
                        Text(
                            "Moved to your phone's Recycle Bin — never permanently deleted.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StitchColors.OnSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

