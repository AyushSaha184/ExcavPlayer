package com.excavplayer.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.excavplayer.ui.theme.ExcavPalette
import com.excavplayer.ui.theme.ExcavShapes
import com.excavplayer.ui.theme.rememberSystemReducedMotion

@Composable
private fun rememberLeftToRightSkeletonBrush(): Brush {
    val reducedMotion = rememberSystemReducedMotion()
    val baseColor = Color(0xFF151518)
    if (reducedMotion) {
        return SolidColor(baseColor)
    }

    val transition = rememberInfiniteTransition(label = "skeletonSweep")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skeletonSweepX"
    )

    val sweepPx = with(LocalDensity.current) { 780.dp.toPx() }
    val bandPx = sweepPx * 0.42f
    val headX = (-bandPx) + progress * (sweepPx + bandPx * 2f)

    return Brush.linearGradient(
        colors = listOf(
            baseColor,
            Color(0xFF0A0A0C),
            Color(0xFF282830),
            Color(0xFF0A0A0C),
            baseColor
        ),
        start = Offset(headX - bandPx, 0f),
        end = Offset(headX + bandPx, 120f)
    )
}

@Composable
private fun SkeletonBone(
    brush: Brush,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp)
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush)
    )
}

/**
 * Full-screen skeleton placeholder mimicking the currently active tab layout
 * with a left-to-right animated shadow sweep.
 */
@Composable
fun SkeletonLoadingScreen(
    tab: MainTab,
    modifier: Modifier = Modifier
) {
    val brush = rememberLeftToRightSkeletonBrush()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ExcavPalette.Ink)
    ) {
        when (tab) {
            MainTab.HOME -> HomeSkeletonContent(brush = brush, statusBarTop = statusBarTop)
            MainTab.FOLDERS -> FoldersSkeletonContent(brush = brush, statusBarTop = statusBarTop)
            MainTab.SETTINGS -> SettingsSkeletonContent(brush = brush, statusBarTop = statusBarTop)
        }

        // Top floating header skeleton matching BrandHeader / Folders / Settings top chrome
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusBarTop + 10.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBone(
                brush = brush,
                modifier = Modifier
                    .width(if (tab == MainTab.HOME) 132.dp else 104.dp)
                    .height(22.dp),
                shape = ExcavShapes.Pill
            )
            SkeletonBone(
                brush = brush,
                modifier = Modifier.size(36.dp),
                shape = CircleShape
            )
        }
    }
}

@Composable
private fun HomeSkeletonContent(
    brush: Brush,
    statusBarTop: androidx.compose.ui.unit.Dp
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = statusBarTop + 64.dp, bottom = 90.dp)
    ) {
        // Continue Watching header + horizontal cards (matches ContinueWatchingRowCard)
        SkeletonBone(
            brush = brush,
            modifier = Modifier
                .width(156.dp)
                .height(17.dp),
            shape = RoundedCornerShape(6.dp)
        )
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            repeat(2) {
                Surface(
                    modifier = Modifier.width(220.dp),
                    shape = ExcavShapes.Card,
                    color = ExcavPalette.SurfaceCard,
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Column {
                        SkeletonBone(
                            brush = brush,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(124.dp),
                            shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                        )
                        SkeletonBone(
                            brush = brush,
                            modifier = Modifier
                                .fillMaxWidth(0.65f)
                                .height(3.dp),
                            shape = RoundedCornerShape(0.dp)
                        )
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            SkeletonBone(
                                brush = brush,
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(13.dp),
                                shape = RoundedCornerShape(5.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            SkeletonBone(
                                brush = brush,
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(10.dp),
                                shape = RoundedCornerShape(5.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // Groups header + 2-column grid matching GroupCard
        SkeletonBone(
            brush = brush,
            modifier = Modifier
                .width(86.dp)
                .height(17.dp),
            shape = RoundedCornerShape(6.dp)
        )
        Spacer(Modifier.height(14.dp))
        AdaptiveCardSkeletonGrid(brush = brush, rowCount = 3)
    }
}

@Composable
private fun FoldersSkeletonContent(
    brush: Brush,
    statusBarTop: androidx.compose.ui.unit.Dp
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = statusBarTop + 96.dp, bottom = 90.dp)
    ) {
        SkeletonBone(
            brush = brush,
            modifier = Modifier
                .width(82.dp)
                .height(17.dp),
            shape = RoundedCornerShape(6.dp)
        )
        Spacer(Modifier.height(16.dp))
        AdaptiveCardSkeletonGrid(brush = brush, rowCount = 3)
    }
}

@Composable
private fun AdaptiveCardSkeletonGrid(
    brush: Brush,
    rowCount: Int
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = (maxWidth / 160.dp).toInt().coerceAtLeast(2)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(rowCount) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    repeat(columns) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = CardOuterShape,
                            color = ExcavPalette.SurfaceCard,
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SkeletonBone(
                                    brush = brush,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.60f),
                                    shape = CardInnerThumbShape
                                )
                                Column(
                                    modifier = Modifier.padding(
                                        start = 14.dp,
                                        end = 14.dp,
                                        top = 10.dp,
                                        bottom = 14.dp
                                    )
                                ) {
                                    SkeletonBone(
                                        brush = brush,
                                        modifier = Modifier
                                            .fillMaxWidth(0.75f)
                                            .height(14.dp),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    SkeletonBone(
                                        brush = brush,
                                        modifier = Modifier
                                            .fillMaxWidth(0.45f)
                                            .height(11.dp),
                                        shape = RoundedCornerShape(5.dp)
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
private fun SettingsSkeletonContent(
    brush: Brush,
    statusBarTop: androidx.compose.ui.unit.Dp
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = statusBarTop + 64.dp, bottom = 90.dp)
    ) {
        val groupRowCounts = listOf(4, 3, 3)
        groupRowCounts.forEachIndexed { groupIdx, rows ->
            if (groupIdx > 0) Spacer(Modifier.height(20.dp))
            SkeletonBone(
                brush = brush,
                modifier = Modifier
                    .padding(start = 6.dp, bottom = 8.dp)
                    .width(if (groupIdx == 0) 78.dp else 118.dp)
                    .height(12.dp),
                shape = RoundedCornerShape(5.dp)
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = ExcavPalette.SurfaceCard,
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(rows) { rowIdx ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                color = ExcavPalette.Line.copy(alpha = 0.5f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 57.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SkeletonBone(
                                        brush = brush,
                                        modifier = Modifier.size(28.8.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    SkeletonBone(
                                        brush = brush,
                                        modifier = Modifier
                                            .fillMaxWidth(0.56f)
                                            .height(14.dp),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                SkeletonBone(
                                    brush = brush,
                                    modifier = Modifier
                                        .padding(start = 42.8.dp)
                                        .fillMaxWidth(0.76f)
                                        .height(11.dp),
                                    shape = RoundedCornerShape(5.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            SkeletonBone(
                                brush = brush,
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(24.dp),
                                shape = ExcavShapes.Pill
                            )
                        }
                    }
                }
            }
        }
    }
}
