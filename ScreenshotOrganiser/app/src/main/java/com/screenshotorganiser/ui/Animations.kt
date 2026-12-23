package com.screenshotorganiser.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Continuously animated 3-star sparkle where the 3 stars bubble one by one.
 */
@Composable
fun AnimatedThreeStarIcon(
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "three_star_bubble")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "star_phase"
    )

    fun pulse(offsetRad: Float): Float {
        val wave = (sin((phase - offsetRad).toDouble()).toFloat() + 1f) / 2f
        return 0.55f + 0.45f * wave
    }

    val s1 = pulse(0f)
    val s2 = pulse((2.0 * PI / 3.0).toFloat())
    val s3 = pulse((4.0 * PI / 3.0).toFloat())

    val starPath = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawFourPointStar(starPath, cx = w * 0.36f, cy = h * 0.56f, radius = w * 0.30f * s1, color = tint.copy(alpha = 0.45f + 0.55f * s1))
        drawFourPointStar(starPath, cx = w * 0.72f, cy = h * 0.28f, radius = w * 0.20f * s2, color = tint.copy(alpha = 0.45f + 0.55f * s2))
        drawFourPointStar(starPath, cx = w * 0.74f, cy = h * 0.72f, radius = w * 0.14f * s3, color = tint.copy(alpha = 0.45f + 0.55f * s3))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourPointStar(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.28f
    path.reset()
    path.moveTo(cx, cy - radius)
    path.quadraticTo(cx + inner * 0.3f, cy - inner * 0.3f, cx + radius, cy)
    path.quadraticTo(cx + inner * 0.3f, cy + inner * 0.3f, cx, cy + radius)
    path.quadraticTo(cx - inner * 0.3f, cy + inner * 0.3f, cx - radius, cy)
    path.quadraticTo(cx - inner * 0.3f, cy - inner * 0.3f, cx, cy - radius)
    path.close()
    drawPath(path, color = color)
}

/**
 * Smooth top & bottom scroll fade-in / fade-out edge veil so cards and images gently fade
 * as they scroll past the static header and floating navigation pill.
 */
@Composable
fun ScrollEdgeFadeBox(
    edgeColor: Color = StitchColors.Surface,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize()) {
        content()
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(18.dp)
                .background(Brush.verticalGradient(listOf(edgeColor, Color.Transparent)))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(36.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, edgeColor)))
        )
    }
}

