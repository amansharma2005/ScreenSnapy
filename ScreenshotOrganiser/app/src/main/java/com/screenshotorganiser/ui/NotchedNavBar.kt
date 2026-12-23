package com.screenshotorganiser.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating pill shape with a smooth concave cubic-Bezier cradle in the top center
 * so the raised SmartSearch AI circle sits half inside the bar.
 */
private fun notchedTabBarShape(
    notchRadiusPx: Float,
    notchDepthPx: Float,
    shoulderPx: Float
): Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val cornerR = h / 2f
    val midX = w / 2f
    val halfNotch = notchRadiusPx + shoulderPx

    // Start at top-left after the left pill arc
    moveTo(cornerR, 0f)
    // Flat top to the left lip of the center cradle
    lineTo((midX - halfNotch).coerceAtLeast(cornerR), 0f)

    // Smooth U-shaped concave cradle around the center SmartSearch circle
    cubicTo(
        x1 = midX - notchRadiusPx - shoulderPx * 0.12f,
        y1 = 0f,
        x2 = midX - notchRadiusPx + shoulderPx * 0.22f,
        y2 = notchDepthPx,
        x3 = midX,
        y3 = notchDepthPx
    )
    cubicTo(
        x1 = midX + notchRadiusPx - shoulderPx * 0.22f,
        y1 = notchDepthPx,
        x2 = midX + notchRadiusPx + shoulderPx * 0.12f,
        y2 = 0f,
        x3 = (midX + halfNotch).coerceAtMost(w - cornerR),
        y3 = 0f
    )

    // Flat top to right pill cap
    lineTo(w - cornerR, 0f)
    // Right semicircular end cap
    arcTo(
        rect = Rect(left = w - h, top = 0f, right = w, bottom = h),
        startAngleDegrees = -90f,
        sweepAngleDegrees = 180f,
        forceMoveTo = false
    )
    // Flat bottom edge back to left end cap
    lineTo(cornerR, h)
    // Left semicircular end cap
    arcTo(
        rect = Rect(left = 0f, top = 0f, right = h, bottom = h),
        startAngleDegrees = 90f,
        sweepAngleDegrees = 180f,
        forceMoveTo = false
    )
    close()
}

data class NavBarTabItem(
    val index: Int,
    val shortLabel: String,
    val contentDescription: String,
    val filledIcon: ImageVector,
    val outlinedIcon: ImageVector
)

/**
 * Interactive Dribbble-inspired floating notched tab bar:
 * - Sculpted floating white pill with a smooth curved center cradle
 * - Half-raised matte-black SmartSearch AI circle nestled into the center cradle
 * - Spring-animated sliding pill indicator with subtle elastic stretch & icon pop
 * - Full horizontal finger-slide gesture across the bar to smoothly scrub between tabs
 */
@Composable
fun SculptedSlidingNavBar(
    activeIndex: Int, // 0=Home, 1=Categories, 2=SmartSearch(center), 3=Collections, 4=Favourites
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val barHeight: Dp = 66.dp
    val fabSize: Dp = 58.dp
    val totalHeight: Dp = 88.dp // 22dp raised above the 66dp bar = half-in, half-out
    val centerGapWidth: Dp = 74.dp
    val horizontalInset: Dp = 6.dp

    val leftTabs = remember {
        listOf(
            NavBarTabItem(0, "Home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
            NavBarTabItem(1, "Topics", "Categories", Icons.Filled.GridView, Icons.Outlined.GridView)
        )
    }
    val rightTabs = remember {
        listOf(
            NavBarTabItem(3, "Lists", "Collections", Icons.Filled.FolderSpecial, Icons.Outlined.FolderSpecial),
            NavBarTabItem(4, "Saved", "Favourites", Icons.Filled.Star, Icons.Outlined.StarOutline)
        )
    }

    var barWidthPx by remember { mutableFloatStateOf(0f) }
    val centerGapPx = with(density) { centerGapWidth.toPx() }
    val insetPx = with(density) { horizontalInset.toPx() }

    // Computes exact center X (in px) of each of the 4 outer tab slots
    fun slotCenterX(tabIdx: Int, totalW: Float): Float {
        if (totalW <= 0f) return 0f
        val usable = (totalW - insetPx * 2f - centerGapPx).coerceAtLeast(4f)
        val slotW = usable / 4f
        return when (tabIdx) {
            0 -> insetPx + slotW * 0.5f
            1 -> insetPx + slotW * 1.5f
            3 -> insetPx + slotW * 2.5f + centerGapPx
            4 -> insetPx + slotW * 3.5f + centerGapPx
            else -> totalW / 2f
        }
    }

    fun slotWidthPx(totalW: Float): Float {
        if (totalW <= 0f) return 0f
        return ((totalW - insetPx * 2f - centerGapPx).coerceAtLeast(4f)) / 4f
    }

    // Maps any finger X coordinate along the bar to tab index 0..4
    fun xToTabIndex(x: Float, totalW: Float): Int {
        if (totalW <= 0f) return activeIndex
        val mid = totalW / 2f
        val halfCenter = centerGapPx * 0.52f
        if (x in (mid - halfCenter)..(mid + halfCenter)) return 2
        val usable = (totalW - insetPx * 2f - centerGapPx).coerceAtLeast(4f)
        val slotW = usable / 4f
        return when {
            x < insetPx + slotW -> 0
            x < mid - halfCenter -> 1
            x < mid + halfCenter + slotW -> 3
            else -> 4
        }
    }

    val isCenterActive = activeIndex == 2
    var lastOuterIndex by remember { mutableIntStateOf(if (activeIndex == 2) 0 else activeIndex) }
    if (activeIndex != 2) lastOuterIndex = activeIndex

    val indicatorX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityBoost by remember { mutableFloatStateOf(0f) }

    // Keep indicator synced smoothly with target outer tab whenever selection or width changes
    LaunchedEffect(lastOuterIndex, barWidthPx, isDragging) {
        if (barWidthPx <= 0f || isDragging) return@LaunchedEffect
        val targetX = slotCenterX(lastOuterIndex, barWidthPx)
        if (indicatorX.value == 0f) {
            indicatorX.snapTo(targetX)
        } else {
            indicatorX.animateTo(
                targetValue = targetX,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = 420f
                )
            )
        }
    }

    // Subtle horizontal stretch while sliding/moving between tabs
    val targetCenterX = slotCenterX(lastOuterIndex, barWidthPx)
    val motionDist = if (barWidthPx > 0f) abs(indicatorX.value - targetCenterX) / barWidthPx else 0f
    val stretchScaleX by animateFloatAsState(
        targetValue = (1f + (motionDist * 0.32f) + dragVelocityBoost).coerceIn(1f, 1.18f),
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label = "pill_stretch"
    )
    val pillAlpha by animateFloatAsState(
        targetValue = if (isCenterActive) 0f else 1f,
        animationSpec = tween(180),
        label = "pill_alpha"
    )
    val pillScale by animateFloatAsState(
        targetValue = if (isCenterActive) 0.65f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "pill_scale"
    )

    // Center raised black SmartSearch AI button animation
    val centerScale by animateFloatAsState(
        targetValue = if (isCenterActive) 1.09f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
        label = "center_ai_scale"
    )
    val centerElevation by animateDpAsState(
        targetValue = if (isCenterActive) 14.dp else 9.dp,
        animationSpec = tween(200),
        label = "center_ai_elev"
    )

    val barShape = remember(density) {
        with(density) {
            notchedTabBarShape(
                notchRadiusPx = 35.dp.toPx(),
                notchDepthPx = 41.dp.toPx(),
                shoulderPx = 15.dp.toPx()
            )
        }
    }

    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val currentOnSelect by rememberUpdatedState(onSelectIndex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .pointerInput(Unit) {
                var lastDraggedTab = -1
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        val idx = xToTabIndex(startOffset.x, barWidthPx)
                        lastDraggedTab = idx
                        if (idx != currentActiveIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnSelect(idx)
                        }
                        if (idx != 2 && barWidthPx > 0f) {
                            scope.launch {
                                val minX = slotCenterX(0, barWidthPx)
                                val maxX = slotCenterX(4, barWidthPx)
                                indicatorX.snapTo(startOffset.x.coerceIn(minX, maxX))
                            }
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        dragVelocityBoost = 0f
                        lastDraggedTab = -1
                        if (barWidthPx > 0f) {
                            val snapIdx = if (currentActiveIndex == 2) lastOuterIndex else currentActiveIndex
                            scope.launch {
                                indicatorX.animateTo(
                                    slotCenterX(snapIdx, barWidthPx),
                                    spring(dampingRatio = 0.68f, stiffness = 420f)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragVelocityBoost = 0f
                        lastDraggedTab = -1
                    }
                ) { change, dragAmount ->
                    change.consume()
                    if (barWidthPx <= 0f) return@detectHorizontalDragGestures
                    val x = change.position.x.coerceIn(0f, barWidthPx)
                    dragVelocityBoost = (abs(dragAmount) / 65f).coerceIn(0f, 0.14f)

                    val idx = xToTabIndex(x, barWidthPx)
                    if (idx != lastDraggedTab) {
                        lastDraggedTab = idx
                        if (idx != currentActiveIndex) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnSelect(idx)
                        }
                    }
                    if (idx != 2) {
                        val minX = slotCenterX(0, barWidthPx)
                        val maxX = slotCenterX(4, barWidthPx)
                        scope.launch {
                            indicatorX.snapTo(x.coerceIn(minX, maxX))
                        }
                    }
                }
            }
    ) {
        // Sculpted Floating White Pill Bar with Curved Center Cradle
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(barHeight)
                .shadow(
                    elevation = 14.dp,
                    shape = barShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.18f)
                )
                .onSizeChanged { barWidthPx = it.width.toFloat() },
            shape = barShape,
            color = StitchColors.SurfaceContainerLowest,
            border = BorderStroke(1.dp, StitchColors.OutlineVariant.copy(alpha = 0.9f))
        ) {
            Box(Modifier.fillMaxSize()) {
                // Smooth Spring-Sliding Pill Highlight behind the active outer tab
                val slotW = slotWidthPx(barWidthPx)
                if (slotW > 0f) {
                    val pillW = (slotW * 0.92f).coerceAtLeast(with(density) { 54.dp.toPx() })
                    val pillWdp = with(density) { pillW.toDp() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(pillWdp)
                            .height(52.dp)
                            .graphicsLayer {
                                translationX = indicatorX.value - pillW / 2f
                                scaleX = pillScale * stretchScaleX
                                scaleY = pillScale
                                alpha = pillAlpha
                            }
                            .clip(CircleShape)
                            .background(StitchColors.Primary)
                    )
                }

                // 4 Outer Tabs (2 left of cradle, 2 right of cradle)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalInset),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    leftTabs.forEach { tab ->
                        OuterNavTabSlot(
                            item = tab,
                            selected = activeIndex == tab.index,
                            onClick = {
                                if (activeIndex != tab.index) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectIndex(tab.index)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.width(centerGapWidth))

                    rightTabs.forEach { tab ->
                        OuterNavTabSlot(
                            item = tab,
                            selected = activeIndex == tab.index,
                            onClick = {
                                if (activeIndex != tab.index) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectIndex(tab.index)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Half-Raised Center Matte-Black SmartSearch AI Circle nestled inside the curved cradle
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
                .size(fabSize)
                .graphicsLayer {
                    scaleX = centerScale
                    scaleY = centerScale
                }
                .shadow(
                    elevation = centerElevation,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSelectIndex(2)
                },
            shape = CircleShape,
            color = StitchColors.Primary,
            border = if (isCenterActive) {
                BorderStroke(2.5.dp, Color.White)
            } else {
                BorderStroke(1.5.dp, Color.White.copy(alpha = 0.22f))
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedThreeStarIcon(
                    tint = Color.White,
                    size = if (isCenterActive) 26.dp else 24.dp
                )
            }
        }
    }
}

@Composable
private fun OuterNavTabSlot(
    item: NavBarTabItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentTint by animateColorAsState(
        targetValue = if (selected) StitchColors.OnPrimary else StitchColors.OnSurfaceVariant,
        animationSpec = tween(180),
        label = "outer_tab_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.96f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 480f),
        label = "outer_tab_icon_scale"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (selected) item.filledIcon else item.outlinedIcon,
            contentDescription = item.contentDescription,
            tint = contentTint,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.shortLabel,
            color = contentTint,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

