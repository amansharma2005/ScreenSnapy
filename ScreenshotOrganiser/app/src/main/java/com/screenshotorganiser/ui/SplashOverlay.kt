package com.screenshotorganiser.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenshotorganiser.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Cold-launch-only process state: ensures the branded splash plays once per cold start
 * and never replays on recomposition, background resume, or configuration change.
 */
object SplashSessionState {
    @Volatile
    var hasPlayed: Boolean = false
}

data class HeaderAnchor(
    val logoTopLeft: Offset = Offset.Zero,
    val logoSizePx: Int = 0,
    val textTopLeft: Offset = Offset.Zero
) {
    val isMeasured: Boolean get() = logoSizePx > 0
}

private fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/**
 * 5-Frame Storyboard Branded Splash Screen & Coordinated Logo-to-Header Transition (~2.7s):
 * - Frame 1 (0.0-0.5s): Dark navy/purple wave background, logo & brand fade + scale in at center.
 * - Frame 2 (0.5-1.5s): Subtle glowing halo ring, gentle pulse, sparkle twinkle, 3-pill loader.
 * - Frame 3 (1.5-2.0s): Blue-purple tilted orbit sweep + sparkle movement, slight tighten.
 * - Frame 4 (2.0-2.65s): Logo and brand name physically travel & morph into exact top-left Home header.
 * - Frame 5 (2.65s+): Seamless hand-off to live Home screen with zero layout jump.
 */
@Composable
fun ScreenSnapySplashOverlay(
    headerAnchor: HeaderAnchor,
    onDarkBackgroundChanged: (Boolean) -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val reducedMotion = remember { isReducedMotionEnabled(context) }

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var textBlockWidthPx by remember { mutableIntStateOf(0) }

    // Coordinated animation channels
    val introAlpha = remember { Animatable(0f) }
    val introScale = remember { Animatable(0.78f) }
    val glowPulse = remember { Animatable(0f) }      // 0..1 halo & pulse intensity (Frame 2)
    val orbitProgress = remember { Animatable(0f) }  // 0..1 blue-purple orbit sweep (Frame 3)
    val loaderStep = remember { mutableIntStateOf(0) }
    val transitionT = remember { Animatable(0f) }    // 0 = center splash, 1 = docked in Home header (Frame 4)
    val overlayFade = remember { Animatable(1f) }    // Final seamless hand-off fade

    LaunchedEffect(Unit) {
        onDarkBackgroundChanged(true)

        if (reducedMotion) {
            introAlpha.snapTo(1f)
            introScale.snapTo(1f)
            delay(260)
            onDarkBackgroundChanged(false)
            overlayFade.animateTo(0f, tween(200))
            SplashSessionState.hasPlayed = true
            onFinished()
            return@LaunchedEffect
        }

        // Frame 1 (0.0 - 0.5s): Smooth fade-in and scale-up
        val f1a = launch { introAlpha.animateTo(1f, tween(460, easing = FastOutSlowInEasing)) }
        val f1b = launch { introScale.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
        f1a.join(); f1b.join()

        // Frame 2 (0.5 - 1.5s): Glowing halo, gentle pulse, sparkle, 3-pill loader
        loaderStep.intValue = 1
        val pulseJob = launch {
            glowPulse.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            introScale.animateTo(1.06f, tween(280, easing = FastOutSlowInEasing))
            introScale.animateTo(1.0f, tween(280, easing = FastOutSlowInEasing))
        }
        delay(520)
        loaderStep.intValue = 2
        pulseJob.join()

        // Frame 3 (1.5 - 2.0s): Blue-purple orbit & sparkle highlight + slight logo tighten
        val orbitJob = launch {
            orbitProgress.animateTo(1f, tween(520, easing = LinearEasing))
        }
        val tightenJob = launch {
            delay(240)
            introScale.animateTo(0.92f, tween(260, easing = FastOutSlowInEasing))
        }
        orbitJob.join(); tightenJob.join()

        // Frame 4 (2.0 - 2.65s): Coordinated flight into exact Home header logo + title position
        val bgSwitchJob = launch {
            delay(260)
            onDarkBackgroundChanged(false)
        }
        val glowOutJob = launch {
            glowPulse.animateTo(0f, tween(220))
        }
        val flyJob = launch {
            transitionT.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
        }
        bgSwitchJob.join(); glowOutJob.join(); flyJob.join()

        // Frame 5 (2.65 - 2.75s): Crisp seamless hand-off
        overlayFade.animateTo(0f, tween(110))
        SplashSessionState.hasPlayed = true
        onFinished()
    }

    val t = transitionT.value
    val bgAlpha = ((1f - t * 1.18f).coerceIn(0f, 1f)) * overlayFade.value
    val ribbonTrailAlpha = (sin(t * PI).toFloat() * 0.55f) * overlayFade.value

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSize = it }
            .graphicsLayer { alpha = overlayFade.value }
    ) {
        // Dark Navy / Deep Purple Animated Wave Background (Frames 1-3, clears in Frame 4)
        if (bgAlpha > 0.005f || ribbonTrailAlpha > 0.005f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                if (bgAlpha > 0.005f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color(0xFF060618),
                            0.52f to Color(0xFF100B2E),
                            0.82f to Color(0xFF211258),
                            1.0f to Color(0xFF31197E)
                        ),
                        alpha = bgAlpha
                    )
                    // Subtle center radial aura behind logo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x557C3AED), Color.Transparent),
                            center = Offset(w * 0.5f, h * 0.42f),
                            radius = w * 0.55f
                        ),
                        alpha = bgAlpha * (0.45f + 0.55f * glowPulse.value)
                    )
                    // Signature sweeping purple wave ribbon at bottom (matches storyboard Frames 1-3)
                    val wave1 = Path().apply {
                        moveTo(0f, h * 0.88f)
                        cubicTo(w * 0.28f, h * 0.78f, w * 0.62f, h * 0.90f, w, h * 0.72f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(
                        path = wave1,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0x444F46E5), Color(0x889333EA), Color(0x666D28D9)),
                            start = Offset(0f, h * 0.9f),
                            end = Offset(w, h * 0.7f)
                        ),
                        alpha = bgAlpha
                    )
                    val wave2 = Path().apply {
                        moveTo(0f, h * 0.94f)
                        cubicTo(w * 0.38f, h * 0.85f, w * 0.72f, h * 0.95f, w, h * 0.82f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(
                        path = wave2,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0x553B82F6), Color(0x997C3AED)),
                            start = Offset(0f, h),
                            end = Offset(w, h * 0.8f)
                        ),
                        alpha = bgAlpha * 0.85f
                    )
                }

                // Soft translucent lavender sweep trail during Frame 4 flight
                if (ribbonTrailAlpha > 0.005f) {
                    val trail = Path().apply {
                        moveTo(w * 0.14f, h * 0.08f)
                        cubicTo(w * 0.46f, h * 0.16f, w * 0.65f, h * 0.34f, w * 0.52f, h * 0.46f)
                        cubicTo(w * 0.40f, h * 0.32f, w * 0.30f, h * 0.20f, w * 0.10f, h * 0.12f)
                        close()
                    }
                    drawPath(
                        path = trail,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xAA8B5CF6), Color(0x22A78BFA)),
                            start = Offset(w * 0.12f, h * 0.08f),
                            end = Offset(w * 0.52f, h * 0.46f)
                        ),
                        alpha = ribbonTrailAlpha
                    )
                }
            }
        }

        if (rootSize.width > 0 && rootSize.height > 0) {
            val startLogoPx = with(density) { 112.dp.toPx() }
            val endLogoPx = if (headerAnchor.isMeasured) headerAnchor.logoSizePx.toFloat() else with(density) { 42.dp.toPx() }

            val startLogoX = (rootSize.width - startLogoPx) / 2f
            val startLogoY = rootSize.height * 0.39f - startLogoPx / 2f

            val endLogoX = if (headerAnchor.isMeasured) headerAnchor.logoTopLeft.x else with(density) { 18.dp.toPx() }
            val endLogoY = if (headerAnchor.isMeasured) headerAnchor.logoTopLeft.y else with(density) { 44.dp.toPx() }

            val currentLogoPx = lerpFloat(startLogoPx, endLogoPx, t)
            // Subtle graceful arc upward-left during flight
            val arcLift = sin(t * PI).toFloat() * with(density) { 18.dp.toPx() }
            val currentLogoX = lerpFloat(startLogoX, endLogoX, t)
            val currentLogoY = lerpFloat(startLogoY, endLogoY, t) - arcLift

            val logoCenter = Offset(currentLogoX + currentLogoPx / 2f, currentLogoY + currentLogoPx / 2f)

            // Frame 2 & 3: Halo ring, tilted blue-purple orbit, and twinkling corner sparkle
            val fxAlpha = (1f - t * 2.5f).coerceIn(0f, 1f) * introAlpha.value
            if (fxAlpha > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Frame 2: Soft glowing purple halo circle
                    if (glowPulse.value > 0.01f) {
                        val haloR = currentLogoPx * (0.76f + 0.08f * glowPulse.value)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0x009333EA), Color(0x66A855F7), Color.Transparent),
                                center = logoCenter,
                                radius = haloR * 1.25f
                            ),
                            radius = haloR * 1.25f,
                            center = logoCenter,
                            alpha = glowPulse.value * fxAlpha
                        )
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(Color(0xFF7C3AED), Color(0xFFC084FC), Color(0xFF38BDF8), Color(0xFF7C3AED)),
                                center = logoCenter
                            ),
                            radius = haloR,
                            center = logoCenter,
                            style = Stroke(width = 2.dp.toPx()),
                            alpha = glowPulse.value * 0.78f * fxAlpha
                        )
                    }

                    // Frame 3: Blue-purple tilted elliptical orbit + moving sparkle
                    if (orbitProgress.value > 0.01f) {
                        val op = orbitProgress.value
                        val orbitAlpha = sin(op * PI).toFloat().coerceIn(0f, 1f) * fxAlpha
                        val rx = currentLogoPx * 0.86f
                        val ry = currentLogoPx * 0.30f
                        rotate(degrees = -18f, pivot = logoCenter) {
                            drawOval(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFC084FC)),
                                    start = Offset(logoCenter.x - rx, logoCenter.y),
                                    end = Offset(logoCenter.x + rx, logoCenter.y)
                                ),
                                topLeft = Offset(logoCenter.x - rx, logoCenter.y - ry),
                                size = Size(rx * 2f, ry * 2f),
                                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                                alpha = orbitAlpha * 0.92f
                            )
                            val angle = (op * 2.0 * PI) - PI / 4.0
                            val sx = logoCenter.x + (rx * cos(angle)).toFloat()
                            val sy = logoCenter.y + (ry * sin(angle)).toFloat()
                            drawSparkleStar(Offset(sx, sy), radius = 10.dp.toPx(), color = Color.White.copy(alpha = orbitAlpha))
                        }
                    }

                    // Corner sparkle pulse (Frames 2 & 3)
                    val sparkleScale = (glowPulse.value * 0.75f + sin(orbitProgress.value * PI).toFloat() * 0.55f).coerceIn(0f, 1.2f)
                    if (sparkleScale > 0.05f) {
                        val starPos = Offset(
                            logoCenter.x + currentLogoPx * 0.48f,
                            logoCenter.y - currentLogoPx * 0.44f
                        )
                        drawSparkleStar(
                            center = starPos,
                            radius = 12.dp.toPx() * sparkleScale,
                            color = Color(0xFFE9D5FF).copy(alpha = fxAlpha)
                        )
                    }
                }
            }

            // Coordinated Travelling Logo Mark (center -> exact top-left Home header)
            val cornerDp = lerpFloat(26f, 12f, t).dp
            val effectiveScale = lerpFloat(introScale.value, 1f, t)
            Box(
                modifier = Modifier
                    .offset { IntOffset(currentLogoX.roundToInt(), currentLogoY.roundToInt()) }
                    .size(with(density) { currentLogoPx.toDp() })
                    .graphicsLayer {
                        alpha = introAlpha.value
                        scaleX = effectiveScale
                        scaleY = effectiveScale
                    }
                    .shadow(elevation = lerpFloat(14f, 2f, t).dp, shape = RoundedCornerShape(cornerDp))
                    .clip(RoundedCornerShape(cornerDp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.screensnapy_logo_mark),
                    contentDescription = "ScreenSnapy",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Coordinated Travelling Brand Name + Tagline (center -> beside top-left header logo)
            val startTextX = if (textBlockWidthPx > 0) (rootSize.width - textBlockWidthPx) / 2f else rootSize.width * 0.20f
            val startTextY = startLogoY + startLogoPx + with(density) { 26.dp.toPx() }

            val endTextX = if (headerAnchor.isMeasured) headerAnchor.textTopLeft.x else endLogoX + endLogoPx + with(density) { 12.dp.toPx() }
            val endTextY = if (headerAnchor.isMeasured) headerAnchor.textTopLeft.y else endLogoY

            val curTextX = lerpFloat(startTextX, endTextX, t)
            val curTextY = lerpFloat(startTextY, endTextY, t)

            val screenColor = lerp(Color.White, StitchColors.OnSurface, t)
            val snapyColor = lerp(Color(0xFFA78BFA), StitchColors.OnSurface, t)
            val taglineColor = lerp(Color.White.copy(alpha = 0.78f), StitchColors.OnSurfaceVariant, t)
            val titleSp = lerpFloat(30f, 24f, t).sp
            val taglineSp = lerpFloat(13f, 12f, t).sp

            Column(
                horizontalAlignment = if (t < 0.5f) Alignment.CenterHorizontally else Alignment.Start,
                modifier = Modifier
                    .offset { IntOffset(curTextX.roundToInt(), curTextY.roundToInt()) }
                    .onSizeChanged { if (t == 0f) textBlockWidthPx = it.width }
                    .graphicsLayer { alpha = introAlpha.value }
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = screenColor, fontWeight = FontWeight.Bold)) { append("Screen") }
                        withStyle(SpanStyle(color = snapyColor, fontWeight = FontWeight.Bold)) { append("Snapy") }
                    },
                    fontFamily = FontFamily.SansSerif,
                    fontSize = titleSp,
                    lineHeight = (titleSp.value + 5f).sp,
                    letterSpacing = (-0.4).sp
                )
                Spacer(Modifier.height(lerpFloat(4f, 1f, t).dp))
                Text(
                    text = "Capture Anything. Find Everything.",
                    fontFamily = FontFamily.SansSerif,
                    fontSize = taglineSp,
                    color = taglineColor
                )
            }

            // Storyboard 3-pill bottom loader (Frames 2-3, fades out in Frame 4)
            val loaderAlpha = (glowPulse.value * (1f - t * 3f)).coerceIn(0f, 1f)
            if (loaderAlpha > 0.01f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 52.dp)
                        .graphicsLayer { alpha = loaderAlpha },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0..2) {
                        val active = loaderStep.intValue == i
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (active) 24.dp else 10.dp)
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color.White.copy(alpha = 0.28f))
                        )
                    }
                }
            }
        }
    }
}

private fun lerpFloat(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkleStar(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.26f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + inner * 0.3f, center.y - inner * 0.3f, center.x + radius, center.y)
        quadraticTo(center.x + inner * 0.3f, center.y + inner * 0.3f, center.x, center.y + radius)
        quadraticTo(center.x - inner * 0.3f, center.y + inner * 0.3f, center.x - radius, center.y)
        quadraticTo(center.x - inner * 0.3f, center.y - inner * 0.3f, center.x, center.y - radius)
        close()
    }
    drawPath(path, color = color)
}

