package com.excavplayer.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

import com.excavplayer.ui.theme.rememberSystemReducedMotion

private object RoseCurveLut {
    const val STEPS = 480
    const val PARTICLE_COUNT = 76
    const val TRAIL_SPAN = 0.31f
    const val ROSE_A = 9.2f
    const val ROSE_A_BOOST = 0.60f
    const val BREATH_BASE = 0.72f
    const val BREATH_BOOST = 0.28f
    const val ROSE_SCALE = 2.00f
    private const val K = 3
    private const val TWO_PI = 2f * Math.PI.toFloat()

    val cosK = FloatArray(STEPS + 1)
    val cosT = FloatArray(STEPS + 1)
    val sinT = FloatArray(STEPS + 1)
    val particleTailFrac = FloatArray(PARTICLE_COUNT)
    val particleColors = Array(PARTICLE_COUNT) { Color.White }
    val particleRadiusDp = FloatArray(PARTICLE_COUNT)

    init {
        for (i in 0..STEPS) {
            val t = (i / STEPS.toFloat()) * TWO_PI
            cosK[i] = cos(K * t)
            cosT[i] = cos(t)
            sinT[i] = sin(t)
        }
        for (i in 0 until PARTICLE_COUNT) {
            val tailOffset = i.toFloat() / (PARTICLE_COUNT - 1)
            val fade = (1f - tailOffset).pow(0.56f)
            particleTailFrac[i] = tailOffset * TRAIL_SPAN
            particleColors[i] = Color.White.copy(alpha = 0.04f + fade * 0.96f)
            particleRadiusDp[i] = 0.9f + fade * 2.7f
        }
    }

    fun interp(arr: FloatArray, normalizedProgress: Float): Float {
        val exactIdx = (normalizedProgress * STEPS).coerceIn(0f, STEPS.toFloat())
        val idx0 = exactIdx.toInt()
        if (idx0 >= STEPS) return arr[STEPS]
        val frac = exactIdx - idx0
        return arr[idx0] + (arr[idx0 + 1] - arr[idx0]) * frac
    }
}

@Composable
fun RoseThreeLoader(
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 48.dp
) {
    val reducedMotion = rememberSystemReducedMotion()

    if (reducedMotion) {
        StaticRose(modifier = modifier, size = size)
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "loader")

    val progress by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 5300, easing = LinearEasing), RepeatMode.Restart),
        label = "progress"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = -360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 28000, easing = LinearEasing), RepeatMode.Restart),
        label = "rotation"
    )

    val path = remember { Path() }

    Spacer(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation }
            .drawWithCache {
                val cs = this.size.width / 100f
                val outlineStroke = Stroke(3.9f.dp.toPx(), cap = StrokeCap.Round)
                val outlineColor = Color.White.copy(alpha = 0.1f)
                val particleRadiiPx = FloatArray(RoseCurveLut.PARTICLE_COUNT) { i ->
                    RoseCurveLut.particleRadiusDp[i].dp.toPx()
                }
                val cosK = RoseCurveLut.cosK
                val cosT = RoseCurveLut.cosT
                val sinT = RoseCurveLut.sinT
                val twoPi = 2f * Math.PI.toFloat()

                onDrawBehind {
                    val pulseAngle = pulse * twoPi + 0.55f
                    val detailScale = 0.52f + ((sin(pulseAngle) + 1f) / 2f) * 0.48f
                    val a = RoseCurveLut.ROSE_A + detailScale * RoseCurveLut.ROSE_A_BOOST
                    val amp = a * (RoseCurveLut.BREATH_BASE + detailScale * RoseCurveLut.BREATH_BOOST) * RoseCurveLut.ROSE_SCALE

                    path.rewind()
                    for (i in 0..RoseCurveLut.STEPS) {
                        val rScaled = amp * cosK[i]
                        val x = (50f + cosT[i] * rScaled) * cs
                        val y = (50f + sinT[i] * rScaled) * cs
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, outlineColor, style = outlineStroke)

                    for (i in 0 until RoseCurveLut.PARTICLE_COUNT) {
                        val p = ((progress - RoseCurveLut.particleTailFrac[i]) % 1f + 1f) % 1f
                        val rScaled = amp * RoseCurveLut.interp(cosK, p)
                        val px = (50f + RoseCurveLut.interp(cosT, p) * rScaled) * cs
                        val py = (50f + RoseCurveLut.interp(sinT, p) * rScaled) * cs
                        drawCircle(
                            color = RoseCurveLut.particleColors[i],
                            radius = particleRadiiPx[i],
                            center = Offset(px, py)
                        )
                    }
                }
            }
    )
}

/**
 * Reduced-motion fallback: single static rose frame (pulse mid-breath),
 * full-size, no rotation, no trail particles.
 */
@Composable
private fun StaticRose(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val cs = this.size.width / 100f
                val amp = RoseCurveLut.ROSE_A * (RoseCurveLut.BREATH_BASE + 1.00f * RoseCurveLut.BREATH_BOOST) * RoseCurveLut.ROSE_SCALE
                val staticPath = Path().apply {
                    for (i in 0..RoseCurveLut.STEPS) {
                        val rScaled = amp * RoseCurveLut.cosK[i]
                        val x = (50f + RoseCurveLut.cosT[i] * rScaled) * cs
                        val y = (50f + RoseCurveLut.sinT[i] * rScaled) * cs
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                val stroke = Stroke(3.9f.dp.toPx(), cap = StrokeCap.Round)
                val color = Color.White.copy(alpha = 0.9f)

                onDrawBehind {
                    drawPath(staticPath, color, style = stroke)
                }
            }
    )
}
