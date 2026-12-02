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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.excavplayer.ui.folders.logic.FolderTreeManager
import com.excavplayer.ui.LibraryUiState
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
 * Viewport-fitted skeleton placeholder mimicking only the visible components of
 * the active tab (and mirroring loaded state during in-app update downloads).
 */
@Composable
fun SkeletonLoadingScreen(
    tab: MainTab,
    library: LibraryUiState = LibraryUiState(),
    continueWatchingEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val brush = rememberLeftToRightSkeletonBrush()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomReserve = maxOf(90.dp, navBarBottom + 83.dp)
    val headerTopOffset = if (tab == MainTab.FOLDERS) statusBarTop + 96.dp else statusBarTop + 64.dp
    val hasLoadedLibrary = !library.loading

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ExcavPalette.Ink)
    ) {
        val contentWidth = (maxWidth - 32.dp).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - headerTopOffset - bottomReserve).coerceAtLeast(0.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = headerTopOffset,
                    bottom = bottomReserve
                )
        ) {
            when (tab) {
                MainTab.HOME -> HomeSkeletonContent(
                    brush = brush,
                    contentWidth = contentWidth,
                    availableHeight = availableHeight,
                    showContinueWatching = if (hasLoadedLibrary) {
                        continueWatchingEnabled && library.continueWatching.isNotEmpty()
                    } else {
                        continueWatchingEnabled
                    },
                    continueWatchingCount = if (hasLoadedLibrary) library.continueWatching.size else Int.MAX_VALUE,
                    showGroups = if (hasLoadedLibrary) library.groups.isNotEmpty() else true,
                    groupsCount = if (hasLoadedLibrary) library.groups.size else Int.MAX_VALUE
                )

                MainTab.FOLDERS -> {
                    val currentNorm = library.selectedFolder?.path?.let {
                        FolderTreeManager.normalizePath(it)
                    }
                    val subfoldersCount = if (hasLoadedLibrary) {
                        FolderTreeManager.getSubfolders(library.folderTree, currentNorm).size
                    } else {
                        Int.MAX_VALUE
                    }
                    val directVideosCount = if (hasLoadedLibrary) {
                        FolderTreeManager.getDirectVideos(library.folderTree, currentNorm).size
                    } else {
                        0
                    }
                    FoldersSkeletonContent(
                        brush = brush,
                        contentWidth = contentWidth,
                        availableHeight = availableHeight,
                        isSubfolder = currentNorm != null,
                        subfoldersCount = subfoldersCount,
                        directVideosCount = directVideosCount
                    )
                }

                MainTab.SETTINGS -> SettingsSkeletonContent(
                    brush = brush,
                    availableHeight = availableHeight
                )
            }
        }

        SkeletonHeader(
            tab = tab,
            hasSelectedFolder = library.selectedFolder != null,
            brush = brush,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

@Composable
private fun SkeletonHeader(
    tab: MainTab,
    hasSelectedFolder: Boolean,
    brush: Brush,
    modifier: Modifier = Modifier
) {
    when (tab) {
        MainTab.HOME -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape
                )
            }
        }

        MainTab.FOLDERS -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonBone(
                        brush = brush,
                        modifier = Modifier.size(38.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    SkeletonBone(
                        brush = brush,
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonBone(
                        brush = brush,
                        modifier = Modifier.size(32.dp),
                        shape = CircleShape
                    )
                    Spacer(Modifier.width(8.dp))
                    SkeletonBone(
                        brush = brush,
                        modifier = Modifier
                            .width(114.dp)
                            .height(24.dp),
                        shape = RoundedCornerShape(8.dp)
                    )
                    if (hasSelectedFolder) {
                        Spacer(Modifier.width(8.dp))
                        SkeletonBone(
                            brush = brush,
                            modifier = Modifier
                                .width(74.dp)
                                .height(24.dp),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            }
        }

        MainTab.SETTINGS -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape
                )
                Spacer(Modifier.width(8.dp))
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier
                        .width(92.dp)
                        .height(22.dp),
                    shape = ExcavShapes.Pill
                )
            }
        }
    }
}

private val SectionTitleHeight = 46.dp
private val ContinueWatchingCardWidth = 220.dp
private val ContinueWatchingCardGap = 12.dp
private val ContinueWatchingCardHeight = 178.dp
private val GridHorizontalGap = 14.dp
private val GridVerticalGap = 16.dp
private val VideoRowHeight = 82.dp

private fun adaptiveGridColumns(contentWidth: Dp): Int {
    return ((contentWidth + GridHorizontalGap) / (160.dp + GridHorizontalGap))
        .toInt()
        .coerceAtLeast(1)
}

private fun adaptiveGridCardHeight(contentWidth: Dp, columns: Int): Dp {
    val cardWidth = (contentWidth - GridHorizontalGap * (columns - 1)) / columns
    return cardWidth / 1.60f + 64.dp
}

private fun fittingGridRowCount(availableGridHeight: Dp, cardHeight: Dp): Int {
    if (availableGridHeight < cardHeight) return 0
    return ((availableGridHeight + GridVerticalGap) / (cardHeight + GridVerticalGap))
        .toInt()
        .coerceAtLeast(0)
}

@Composable
private fun SkeletonSectionTitleBone(
    brush: Brush,
    width: Dp
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 12.dp)
    ) {
        SkeletonBone(
            brush = brush,
            modifier = Modifier
                .width(width)
                .height(20.dp),
            shape = RoundedCornerShape(6.dp)
        )
    }
}

@Composable
private fun HomeSkeletonContent(
    brush: Brush,
    contentWidth: Dp,
    availableHeight: Dp,
    showContinueWatching: Boolean,
    continueWatchingCount: Int,
    showGroups: Boolean,
    groupsCount: Int
) {
    Column(modifier = Modifier.fillMaxSize()) {
        var remainingHeight = availableHeight

        if (showContinueWatching &&
            continueWatchingCount > 0 &&
            remainingHeight >= SectionTitleHeight + ContinueWatchingCardHeight
        ) {
            val stepPx = ContinueWatchingCardWidth + ContinueWatchingCardGap
            val maxVisibleCw = (((contentWidth - 4.dp) + (stepPx - 1.dp)) / stepPx)
                .toInt()
                .coerceAtLeast(1)
            val cwCardCount = minOf(continueWatchingCount, maxVisibleCw)

            SkeletonSectionTitleBone(brush = brush, width = 156.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .clipToBounds()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ContinueWatchingCardGap),
                    modifier = Modifier.wrapContentWidth(unbounded = true, align = Alignment.Start)
                ) {
                    repeat(cwCardCount) {
                        ContinueWatchingSkeletonCard(brush = brush)
                    }
                }
            }

            val cwSectionHeight = SectionTitleHeight + ContinueWatchingCardHeight + 20.dp
            remainingHeight = (remainingHeight - cwSectionHeight).coerceAtLeast(0.dp)
            if (showGroups && remainingHeight > SectionTitleHeight) {
                Spacer(Modifier.height(20.dp))
            }
        }

        if (showGroups && groupsCount > 0 && remainingHeight > SectionTitleHeight) {
            val columns = adaptiveGridColumns(contentWidth)
            val cardHeight = adaptiveGridCardHeight(contentWidth, columns)
            val maxRows = fittingGridRowCount(
                availableGridHeight = (remainingHeight - SectionTitleHeight).coerceAtLeast(0.dp),
                cardHeight = cardHeight
            )
            val totalCards = minOf(groupsCount, maxRows * columns)
            if (totalCards > 0) {
                SkeletonSectionTitleBone(brush = brush, width = 86.dp)
                AdaptiveCardSkeletonGrid(
                    brush = brush,
                    columns = columns,
                    totalCards = totalCards
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingSkeletonCard(brush: Brush) {
    Surface(
        modifier = Modifier.width(ContinueWatchingCardWidth),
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
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .height(13.dp),
                    shape = RoundedCornerShape(5.dp)
                )
                Spacer(Modifier.height(4.dp))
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

@Composable
private fun FoldersSkeletonContent(
    brush: Brush,
    contentWidth: Dp,
    availableHeight: Dp,
    isSubfolder: Boolean,
    subfoldersCount: Int,
    directVideosCount: Int
) {
    Column(modifier = Modifier.fillMaxSize()) {
        var remainingHeight = availableHeight

        if (subfoldersCount > 0 && remainingHeight > SectionTitleHeight) {
            val columns = adaptiveGridColumns(contentWidth)
            val cardHeight = adaptiveGridCardHeight(contentWidth, columns)
            val maxRows = fittingGridRowCount(
                availableGridHeight = (remainingHeight - SectionTitleHeight).coerceAtLeast(0.dp),
                cardHeight = cardHeight
            )
            val totalCards = minOf(subfoldersCount, maxRows * columns)
            if (totalCards > 0) {
                val renderedRows = (totalCards + columns - 1) / columns
                SkeletonSectionTitleBone(
                    brush = brush,
                    width = if (isSubfolder) 104.dp else 82.dp
                )
                AdaptiveCardSkeletonGrid(
                    brush = brush,
                    columns = columns,
                    totalCards = totalCards
                )
                val gridHeight = SectionTitleHeight +
                    cardHeight * renderedRows +
                    GridVerticalGap * (renderedRows - 1)
                remainingHeight = (remainingHeight - gridHeight - GridVerticalGap).coerceAtLeast(0.dp)
                if (directVideosCount > 0 && remainingHeight >= SectionTitleHeight + VideoRowHeight) {
                    Spacer(Modifier.height(GridVerticalGap))
                }
            }
        }

        if (directVideosCount > 0 && remainingHeight >= SectionTitleHeight + VideoRowHeight) {
            val maxVideoRows = fittingGridRowCount(
                availableGridHeight = (remainingHeight - SectionTitleHeight).coerceAtLeast(0.dp),
                cardHeight = VideoRowHeight
            )
            val videoRows = minOf(directVideosCount, maxVideoRows)
            if (videoRows > 0) {
                SkeletonSectionTitleBone(brush = brush, width = 76.dp)
                Column(verticalArrangement = Arrangement.spacedBy(GridVerticalGap)) {
                    repeat(videoRows) {
                        VideoRowSkeletonItem(brush = brush)
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoRowSkeletonItem(brush: Brush) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ExcavShapes.Row,
        color = ExcavPalette.SurfaceCard,
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBone(
                brush = brush,
                modifier = Modifier.size(width = 100.dp, height = 62.dp),
                shape = RoundedCornerShape(10.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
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

@Composable
private fun AdaptiveCardSkeletonGrid(
    brush: Brush,
    columns: Int,
    totalCards: Int
) {
    val rows = (totalCards + columns - 1) / columns
    Column(verticalArrangement = Arrangement.spacedBy(GridVerticalGap)) {
        for (rowIdx in 0 until rows) {
            val rowStart = rowIdx * columns
            val rowEnd = minOf(rowStart + columns, totalCards)
            val cardsInRow = rowEnd - rowStart
            Row(
                horizontalArrangement = Arrangement.spacedBy(GridHorizontalGap),
                modifier = Modifier.fillMaxWidth()
            ) {
                repeat(cardsInRow) {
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 10.dp,
                                        end = 10.dp,
                                        top = 14.dp,
                                        bottom = 10.dp
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                SkeletonBone(
                                    brush = brush,
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height(14.dp),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                SkeletonBone(
                                    brush = brush,
                                    modifier = Modifier
                                        .fillMaxWidth(0.42f)
                                        .height(11.dp),
                                    shape = RoundedCornerShape(5.dp)
                                )
                            }
                        }
                    }
                }
                repeat(columns - cardsInRow) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private data class SettingsRowSkeletonSpec(
    val hasSubtitle: Boolean,
    val isSwitch: Boolean,
    val titleFraction: Float,
    val subtitleFraction: Float = 0.72f
) {
    val estimatedHeight: Dp
        get() = if (hasSubtitle) 62.dp else 44.dp
}

private data class SettingsGroupSkeletonSpec(
    val headerWidth: Dp,
    val rows: List<SettingsRowSkeletonSpec>
)

private val SettingsSkeletonGroups = listOf(
    SettingsGroupSkeletonSpec(
        headerWidth = 68.dp,
        rows = listOf(
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.42f, subtitleFraction = 0.78f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.56f, subtitleFraction = 0.74f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.68f, subtitleFraction = 0.82f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.58f, subtitleFraction = 0.34f),
            SettingsRowSkeletonSpec(hasSubtitle = false, isSwitch = true, titleFraction = 0.64f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.48f, subtitleFraction = 0.76f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.62f, subtitleFraction = 0.22f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.58f, subtitleFraction = 0.24f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.66f, subtitleFraction = 0.28f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.50f, subtitleFraction = 0.26f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.52f, subtitleFraction = 0.74f)
        )
    ),
    SettingsGroupSkeletonSpec(
        headerWidth = 96.dp,
        rows = listOf(
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.52f, subtitleFraction = 0.82f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.58f, subtitleFraction = 0.68f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.64f, subtitleFraction = 0.28f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.54f, subtitleFraction = 0.28f)
        )
    ),
    SettingsGroupSkeletonSpec(
        headerWidth = 66.dp,
        rows = listOf(
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.54f, subtitleFraction = 0.52f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.50f, subtitleFraction = 0.54f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.48f, subtitleFraction = 0.30f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.56f, subtitleFraction = 0.20f)
        )
    ),
    SettingsGroupSkeletonSpec(
        headerWidth = 142.dp,
        rows = listOf(
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.40f, subtitleFraction = 0.82f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.56f, subtitleFraction = 0.78f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.60f, subtitleFraction = 0.76f)
        )
    ),
    SettingsGroupSkeletonSpec(
        headerWidth = 124.dp,
        rows = listOf(
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = true, titleFraction = 0.62f, subtitleFraction = 0.76f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.52f, subtitleFraction = 0.48f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.50f, subtitleFraction = 0.56f),
            SettingsRowSkeletonSpec(hasSubtitle = true, isSwitch = false, titleFraction = 0.58f, subtitleFraction = 0.72f)
        )
    )
)

@Composable
private fun SettingsSkeletonContent(
    brush: Brush,
    availableHeight: Dp
) {
    val sectionHeaderHeight = 36.dp
    val sectionGap = 20.dp

    val visibleGroups = buildList {
        var usedHeight = 0.dp
        for (group in SettingsSkeletonGroups) {
            val topSpacing = if (isNotEmpty()) sectionGap else 0.dp
            val firstRowHeight = group.rows.firstOrNull()?.estimatedHeight ?: break
            if (usedHeight + topSpacing + sectionHeaderHeight + firstRowHeight > availableHeight) {
                break
            }
            usedHeight += topSpacing + sectionHeaderHeight
            val visibleRows = mutableListOf<SettingsRowSkeletonSpec>()
            for (row in group.rows) {
                if (usedHeight + row.estimatedHeight > availableHeight) break
                visibleRows.add(row)
                usedHeight += row.estimatedHeight
            }
            if (visibleRows.isNotEmpty()) {
                add(group.copy(rows = visibleRows))
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        visibleGroups.forEachIndexed { groupIdx, group ->
            if (groupIdx > 0) Spacer(Modifier.height(sectionGap))
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            ) {
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier
                        .width(group.headerWidth)
                        .height(14.dp),
                    shape = RoundedCornerShape(5.dp)
                )
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ExcavShapes.Card)
                    .border(BorderStroke(1.dp, ExcavPalette.Line), ExcavShapes.Card),
                color = ExcavPalette.SurfaceCard
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    group.rows.forEachIndexed { rowIdx, row ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                color = ExcavPalette.Line.copy(alpha = 0.5f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 48.dp)
                            )
                        }
                        SettingsSkeletonRow(brush = brush, row = row)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSkeletonRow(
    brush: Brush,
    row: SettingsRowSkeletonSpec
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier.size(20.dp),
                    shape = RoundedCornerShape(6.dp)
                )
                Spacer(Modifier.width(14.dp))
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier
                        .fillMaxWidth(row.titleFraction)
                        .height(15.dp),
                    shape = RoundedCornerShape(6.dp)
                )
            }
            if (row.hasSubtitle) {
                Spacer(Modifier.height(4.dp))
                SkeletonBone(
                    brush = brush,
                    modifier = Modifier
                        .padding(start = 34.dp)
                        .fillMaxWidth(row.subtitleFraction)
                        .height(12.dp),
                    shape = RoundedCornerShape(5.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (row.isSwitch) {
            SkeletonBone(
                brush = brush,
                modifier = Modifier
                    .width(42.dp)
                    .height(24.dp),
                shape = ExcavShapes.Pill
            )
        } else {
            SkeletonBone(
                brush = brush,
                modifier = Modifier.size(16.dp),
                shape = RoundedCornerShape(4.dp)
            )
        }
    }
}
