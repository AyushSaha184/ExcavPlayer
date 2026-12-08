package com.excavplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.snap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.excavplayer.R
import com.excavplayer.domain.model.Folder
import com.excavplayer.domain.model.Video
import com.excavplayer.media.metadata.VideoMediaInfoInspector
import com.excavplayer.media.thumbnail.SeekPreviewLoader
import com.excavplayer.media.thumbnail.ThumbnailLoader
import com.excavplayer.ui.UserMessage
import com.excavplayer.ui.theme.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.launch
import dagger.hilt.android.EntryPointAccessors
import dev.chrisbanes.haze.HazeState

private val SelectionDimFade = tween<Float>(
    durationMillis = 160,
    easing = ExcavEaseOut
)

internal val CardOuterShape = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 28.dp,
    bottomStart = 38.dp,
    bottomEnd = 38.dp
)

internal val CardInnerThumbShape = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 28.dp,
    bottomStart = 14.dp,
    bottomEnd = 14.dp
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tactileCard(
    shape: Shape,
    border: BorderStroke,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    pressScale: Float = 0.98f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val reducedMotion = rememberSystemReducedMotion()
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) pressScale else 1f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.78f,
            stiffness = if (isPressed) Spring.StiffnessMedium else Spring.StiffnessLow
        ),
        label = "tactileCardScale"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .border(border = border, shape = shape)
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = ExcavPalette.Blue.copy(alpha = 0.2f)),
            onClick = onClick,
            onLongClick = onLongClick
        )
}

@Composable
fun Modifier.glassMenu(
    shape: CornerBasedShape = RoundedCornerShape(14.dp)
): Modifier = composed {
    val isGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    when {
        isGlass -> Modifier.liquidGlass(shape = shape)
        removeDynamicBlur -> Modifier
            .clip(shape)
            .background(ExcavPalette.SurfaceCard)
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
        else -> Modifier.darkUltraThinBlur(
            shape = shape,
            backgroundColor = Color(0xF21C1C1E),
            strokeColor = Color.White.copy(alpha = 0.16f)
        )
    }
}

fun Modifier.glassDialogSurface(
    shape: CornerBasedShape = RoundedCornerShape(22.dp)
): Modifier = composed {
    val isGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    when {
        isGlass -> Modifier.liquidGlass(shape = shape)
        removeDynamicBlur -> Modifier
            .clip(shape)
            .background(ExcavPalette.SurfaceCard)
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
        else -> Modifier.darkUltraThinBlur(
            shape = shape,
            backgroundColor = Color(0xF21C1C1E),
            strokeColor = Color.White.copy(alpha = 0.18f)
        )
    }
}

@Composable
fun AnimatedDialogContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val reducedMotion = rememberSystemReducedMotion()
    var isVisible by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) {
        isVisible = true
    }
    val scale by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.90f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dialogScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "dialogAlpha"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        content = content
    )
}

@Composable
fun BrandHeader(
    onSearch: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    isScrolled: Boolean = true,
    isSelectionMode: Boolean = false,
    selectedCount: Int = 0,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    hazeState: HazeState = LocalHazeState.current,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val iconBitmap = remember(context) {
        try {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(
                width = 96,
                height = 96,
                config = Bitmap.Config.ARGB_8888
            )?.asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }

    ProgressiveHeaderContainer(
        modifier = modifier,
        isScrolled = isScrolled,
        hazeState = hazeState,
        fadeHeight = 24.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = stringResource(R.string.cd_logo),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                        contentDescription = stringResource(R.string.cd_logo),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                AnimatedVisibility(
                    visible = isSelectionMode,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.95f),
                    exit = fadeOut(tween(140))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "$selectedCount selected",
                            color = ExcavPalette.Text,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            GlassmorphicHeaderActions(
                onSearch = onSearch,
                onRefresh = onRefresh,
                isSelectionMode = isSelectionMode,
                onMoreClick = onMoreClick,
                hazeState = hazeState,
                dropdownMenu = dropdownMenu
            )
        }
    }
}

@Composable
fun FoldersBrandHeader(
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    isScrolled: Boolean = true,
    isSelectionMode: Boolean = false,
    selectedCount: Int = 0,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    hazeState: HazeState = LocalHazeState.current,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val iconBitmap = remember(context) {
        try {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(
                width = 96,
                height = 96,
                config = Bitmap.Config.ARGB_8888
            )?.asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }

    val normCurrent = remember(currentPath) {
        val trimmed = currentPath.trim().trimEnd('/')
        when {
            trimmed.isEmpty() || trimmed == "/storage/emulated/0" || trimmed == "/storage/emulated" || trimmed.equals("Internal Storage", ignoreCase = true) -> "/storage/emulated/0"
            trimmed.startsWith("/storage/emulated/0") -> trimmed
            trimmed.startsWith("/storage/") -> trimmed
            trimmed.startsWith("/") -> trimmed
            else -> "/storage/emulated/0/$trimmed"
        }
    }

    val parts = remember(normCurrent) {
        val list = mutableListOf<Pair<String, String>>()
        list.add(Pair("Internal Storage", "/storage/emulated/0"))

        if (normCurrent.startsWith("/storage/emulated/0")) {
            val sub = normCurrent.removePrefix("/storage/emulated/0").trimStart('/')
            if (sub.isNotEmpty()) {
                val segments = sub.split('/').filter { it.isNotEmpty() }
                var accumulated = "/storage/emulated/0"
                for (seg in segments) {
                    accumulated += "/$seg"
                    list.add(Pair(seg, accumulated))
                }
            }
        } else if (normCurrent.startsWith("/storage/")) {
            list.clear()
            val sub = normCurrent.removePrefix("/storage/").trimStart('/')
            val segments = sub.split('/').filter { it.isNotEmpty() }
            if (segments.isNotEmpty()) {
                val cardId = segments[0]
                list.add(Pair("SD Card", "/storage/$cardId"))
                var accumulated = "/storage/$cardId"
                for (i in 1 until segments.size) {
                    accumulated += "/${segments[i]}"
                    list.add(Pair(segments[i], accumulated))
                }
            } else {
                list.add(Pair("Storage", normCurrent))
            }
        } else {
            val segments = normCurrent.split('/').filter { it.isNotEmpty() }
            var accumulated = ""
            for (seg in segments) {
                accumulated += "/$seg"
                list.add(Pair(seg, accumulated))
            }
        }
        list
    }

    val canGoBack = parts.size > 1

    ProgressiveHeaderContainer(
        modifier = modifier,
        isScrolled = isScrolled,
        hazeState = hazeState,
        fadeHeight = 20.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Main Brand Header (Excav Player logo, title, and actions)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = stringResource(R.string.cd_logo),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                            contentDescription = stringResource(R.string.cd_logo),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    AnimatedVisibility(
                        visible = isSelectionMode,
                        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.95f),
                        exit = fadeOut(tween(140))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "$selectedCount selected",
                                color = ExcavPalette.Text,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassmorphicHeaderActions(
                    onSearch = onSearch,
                    onRefresh = onRefresh,
                    isSelectionMode = isSelectionMode,
                    onMoreClick = onMoreClick,
                    hazeState = hazeState,
                    dropdownMenu = dropdownMenu
                )
            }

            // Location Bar / Breadcrumb Trail directly below the brand header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canGoBack) {
                    GlassmorphicBackButton(
                        onClick = onBack,
                        enabled = true,
                        size = 32.dp,
                        hazeState = hazeState
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    GlassmorphicItem(
                        modifier = Modifier.size(32.dp),
                        cornerRadius = 16,
                        hazeState = hazeState
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = stringResource(R.string.folders),
                                tint = ExcavPalette.Blue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    parts.forEachIndexed { idx, part ->
                        val isLast = idx == parts.size - 1
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isLast) { onNavigateToPath(part.second) },
                            color = if (isLast) ExcavPalette.Blue.copy(alpha = 0.18f) else Color.Transparent
                        ) {
                            Text(
                                text = part.first,
                                color = if (isLast) ExcavPalette.Blue else ExcavPalette.TextSecondary,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (!isLast) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = ExcavPalette.TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// BitChord 3-Spring Physics Constants for Liquid Glass Selection Pill
private const val TRAVEL_STIFFNESS = 280.0
private const val TRAVEL_DAMPING = 31.4

private const val LIFT_STIFFNESS = 250.0
private const val LIFT_DAMPING_X = 19.0
private const val LIFT_DAMPING_Y = 22.1

private const val MATERIAL_STIFFNESS = 1000.0
private const val MATERIAL_DAMPING = 63.3

private const val HANDOVER_START = 0.92
private const val BITCHORD_STRETCH = 0.16f
private const val BITCHORD_SQUASH = 0.5f

/** Semi-implicit Euler spring stepper in 1/240 s substeps for numerical stability */
private fun springStep(
    x: Double,
    vel: Double,
    target: Double,
    dt: Double,
    stiffness: Double,
    damping: Double,
): Pair<Double, Double> {
    var t = dt
    var px = x
    var pv = vel
    while (t > 0) {
        val step = if (t > 1 / 240.0) 1 / 240.0 else t
        val accel = -stiffness * (px - target) - damping * pv
        pv += accel * step
        px += pv * step
        t -= step
    }
    return px to pv
}

@Composable
fun BottomNav(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
    collapseFraction: Float = if (isCompact) 1f else 0f,
    onExpandRequest: (() -> Unit)? = null
) {
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val density = LocalDensity.current
    val entries = MainTab.entries
    val n = entries.size
    val selectedIndex = entries.indexOf(selected).coerceAtLeast(0)
    val gapPx = with(density) { 4.dp.toPx() }
    val reducedMotion = rememberSystemReducedMotion()

    // Track 3-spring physics in normalized tab units (0..n-1) so width changes during
    // dock collapse/expand never cancel or restart the spring animation.
    var animatedTabPos by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var liftX by remember { mutableFloatStateOf(0f) }
    var liftY by remember { mutableFloatStateOf(0f) }
    var materialPresence by remember { mutableFloatStateOf(0f) }
    var isInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex, reducedMotion) {
        if (!isInitialized || reducedMotion) {
            animatedTabPos = selectedIndex.toFloat()
            liftX = 0f
            liftY = 0f
            materialPresence = 0f
            isInitialized = true
            return@LaunchedEffect
        }

        var travelPos = animatedTabPos.toDouble()
        var travelVel = 0.0
        val travelTarget = selectedIndex.toDouble()
        val travelFrom = travelPos
        var lifted = true
        var liftXPos = liftX.toDouble()
        var liftXVel = 0.0
        var liftYPos = liftY.toDouble()
        var liftYVel = 0.0
        var materialPos = materialPresence.toDouble()
        var materialVel = 0.0

        var lastTime = -1L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (lastTime < 0L) 0.016 else ((now - lastTime) / 1e9).coerceIn(0.001, 0.05)
            lastTime = now

            // 1) Travel Spring
            val (nextTravel, nextTravelVel) = springStep(
                travelPos, travelVel, travelTarget, dt, TRAVEL_STIFFNESS, TRAVEL_DAMPING
            )
            travelPos = nextTravel
            travelVel = nextTravelVel

            val span = abs(travelTarget - travelFrom)
            val progress = if (span < 1e-4) 1.0 else (1.0 - abs(travelTarget - travelPos) / span).coerceIn(0.0, 1.0)
            val travelSettled = abs(travelPos - travelTarget) < 0.002 && abs(travelVel) < 0.005

            // 2) Lift Release at HANDOVER_START (92% of travel)
            if (travelSettled || progress >= HANDOVER_START) {
                lifted = false
            }
            val liftTarget = if (lifted) 1.0 else 0.0

            // 3) Lift Springs (X and Y with slight under-damping for organic inflation)
            val (nextLiftX, nextLiftXVel) = springStep(
                liftXPos, liftXVel, liftTarget, dt, LIFT_STIFFNESS, LIFT_DAMPING_X
            )
            liftXPos = nextLiftX
            liftXVel = nextLiftXVel

            val (nextLiftY, nextLiftYVel) = springStep(
                liftYPos, liftYVel, liftTarget, dt, LIFT_STIFFNESS, LIFT_DAMPING_Y
            )
            liftYPos = nextLiftY
            liftYVel = nextLiftYVel

            // 4) Material / Presence Spring (stiff spring snapping into active glass state)
            val (nextMat, nextMatVel) = springStep(
                materialPos, materialVel, liftTarget, dt, MATERIAL_STIFFNESS, MATERIAL_DAMPING
            )
            materialPos = nextMat
            materialVel = nextMatVel

            animatedTabPos = travelPos.toFloat()
            liftX = liftXPos.toFloat()
            liftY = liftYPos.toFloat()
            materialPresence = materialPos.coerceIn(0.0, 1.0).toFloat()

            val liftSettled = !lifted && abs(liftXPos) < 0.001 && abs(liftYPos) < 0.001 && abs(materialPos) < 0.001
            if (travelSettled && liftSettled) {
                animatedTabPos = travelTarget.toFloat()
                liftX = 0f
                liftY = 0f
                materialPresence = 0f
                break
            }
        }
    }

    val clampedCollapse = collapseFraction.coerceIn(0f, 1f)
    val tabsAlpha = (1f - clampedCollapse / 0.45f).coerceIn(0f, 1f)
    val compactAlpha = ((clampedCollapse - 0.42f) / 0.45f).coerceIn(0f, 1f)
    val tabsInteractive = clampedCollapse <= 0.5f

    Box(
        modifier = modifier
            .height(62.dp)
            .liquidGlass(shape = pillShape)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Expanded 3-tab layout: measured directly from current bounds so highlight pill tracks width with 0 frame lag
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                // Child 0: Liquid sliding highlight indicator
                Box(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(Color.White.copy(alpha = 0.16f + 0.08f * materialPresence))
                        .border(
                            width = (0.5f + 0.4f * materialPresence).dp,
                            color = Color.White.copy(alpha = 0.28f + 0.16f * materialPresence),
                            shape = pillShape
                        )
                )

                // Child 1: Tabs Row
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    entries.forEachIndexed { index, tab ->
                        val isSelected = index == selectedIndex
                        val contentAlpha by animateFloatAsState(
                            targetValue = if (isSelected) 1.0f else 0.60f,
                            animationSpec = if (reducedMotion) snap() else tween(180),
                            label = "tabContentAlpha"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    enabled = tabsInteractive,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelect(tab) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = Color.White.copy(alpha = contentAlpha),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(1.dp))
                                Text(
                                    text = tab.label,
                                    color = Color.White.copy(alpha = contentAlpha),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 0.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val totalW = constraints.maxWidth
            val totalH = constraints.maxHeight
            val tabWidthPx = if (totalW > 0 && n > 0) {
                ((totalW - gapPx * (n - 1)) / n).coerceAtLeast(0f)
            } else 0f
            val tabStepPx = if (totalW > 0 && n > 0) {
                ((totalW + gapPx) / n).coerceAtLeast(0f)
            } else 0f

            val pillPlaceable = measurables[0].measure(
                Constraints.fixed(tabWidthPx.roundToInt().coerceAtLeast(0), totalH)
            )
            val tabsPlaceable = measurables[1].measure(
                Constraints.fixed(totalW, totalH)
            )

            layout(totalW, totalH) {
                if (tabsAlpha > 0.005f) {
                    val lag = abs(selectedIndex.toFloat() - animatedTabPos).coerceIn(0f, 1f)
                    pillPlaceable.placeRelativeWithLayer(0, 0) {
                        translationX = animatedTabPos * tabStepPx
                        scaleX = (1f + liftX * 0.12f) * (1f + lag * BITCHORD_STRETCH)
                        scaleY = (1f + liftY * 0.08f) * (1f - lag * BITCHORD_STRETCH * BITCHORD_SQUASH)
                        alpha = tabsAlpha
                    }
                    tabsPlaceable.placeRelativeWithLayer(0, 0) {
                        alpha = tabsAlpha
                    }
                }
            }
        }

        // Compact circular state: fades in smoothly when collapsed next to BG play pill
        if (compactAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = compactAlpha }
                    .clickable(
                        enabled = !tabsInteractive,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, radius = 28.dp),
                        onClick = { onExpandRequest?.invoke() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Home,
                    contentDescription = "Home",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    FOLDERS("Folders", Icons.Default.Folder),
    SETTINGS("Settings", Icons.Default.Settings)
}

@Composable
fun SectionTitle(text: String, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun VideoSortButton(
    currentSort: com.excavplayer.domain.model.VideoSortOption,
    onSortSelected: (com.excavplayer.domain.model.VideoSortOption) -> Unit,
    menuKey: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val host = LocalInWindowMenuHost.current
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }

    val currentOnSortSelected by rememberUpdatedState(onSortSelected)

    Box(
        modifier = modifier
            .then(
                if (compact) {
                    Modifier.size(38.dp)
                } else {
                    Modifier.height(32.dp)
                }
            )
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val b = coords.boundsInWindow()
                    if (b.width > 0f && b.height > 0f) {
                        anchorBounds = b
                        if (host?.activeKey == menuKey) {
                            host.updateAnchor(b)
                        }
                    }
                }
            }
            .lightweightLiquidGlass(shape = pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = Color.White),
                onClick = {
                    host?.show(
                        key = menuKey,
                        data = InWindowMenuData(
                            anchorBounds = anchorBounds ?: Rect.Zero,
                            onDismiss = {},
                            width = 252.dp,
                            content = {
                                com.excavplayer.domain.model.VideoSortOption.entries.forEachIndexed { index, option ->
                                    if (index == 2 || index == 3) {
                                        InWindowMenuDivider()
                                    }
                                    val icon = when (option) {
                                        com.excavplayer.domain.model.VideoSortOption.TITLE_ASC,
                                        com.excavplayer.domain.model.VideoSortOption.TITLE_DESC -> Icons.Default.SortByAlpha
                                        com.excavplayer.domain.model.VideoSortOption.DATE_ADDED -> Icons.Default.Schedule
                                        com.excavplayer.domain.model.VideoSortOption.SIZE_ASC -> Icons.Default.ArrowUpward
                                        com.excavplayer.domain.model.VideoSortOption.SIZE_DESC -> Icons.Default.ArrowDownward
                                    }
                                    InWindowMenuItem(
                                        text = option.label,
                                        icon = icon,
                                        isSelected = option == currentSort,
                                        onClick = {
                                            host.dismiss()
                                            currentOnSortSelected(option)
                                        }
                                    )
                                }
                            }
                        )
                    )
                }
            )
            .then(
                if (compact) Modifier else Modifier.padding(horizontal = 12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (compact) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = "Sort videos",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Sort videos",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Sort",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                )
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, label: String, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(ExcavPalette.SurfaceCard)
                .border(1.dp, ExcavPalette.Line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ExcavPalette.TextMuted,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = label,
            color = ExcavPalette.TextSecondary,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val resLabel = formatResolution(video.width, video.height)
    val reducedMotion = rememberSystemReducedMotion()
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isSelectionMode && !isSelected) 0.65f else 1f,
        animationSpec = if (reducedMotion) snap() else SelectionDimFade,
        label = "selectionAlpha"
    )

    val cardBorder = adaptiveCardBorder(isSelected = isSelected)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = animatedAlpha
            }
            .tactileCard(
                shape = ExcavShapes.Card,
                border = cardBorder,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) ExcavPalette.SurfaceCardHighlight else ExcavPalette.SurfaceCard
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                Thumbnail(video, Modifier.fillMaxSize())

                if (resLabel != null) {
                    Text(
                        text = resLabel,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                            .border(0.5.dp, ExcavPalette.Line, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }

                val isFinished = video.isCompleted || (video.durationMs > 0 && (video.resumePositionMs ?: 0L).toFloat() / video.durationMs >= 0.95f)
                if (isFinished) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .size(18.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), CircleShape)
                            .border(0.5.dp, ExcavPalette.Line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                if (video.durationMs > 0) {
                    Text(
                        text = video.formattedDuration,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), RoundedCornerShape(6.dp))
                            .border(0.5.dp, ExcavPalette.Line, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                val progress = ((video.resumePositionMs ?: 0L).toFloat() / video.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(ExcavPalette.BlueDeep, ExcavPalette.Blue)))
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = video.displayName,
                        color = ExcavPalette.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 18.sp,
                            lineBreak = LineBreak.Paragraph,
                            hyphens = Hyphens.None
                        )
                    )
                    Spacer(Modifier.height(3.dp))
                    val watched = video.resumePositionMs ?: 0L
                    val percent = (watched.toFloat() / video.durationMs.coerceAtLeast(1L) * 100).toInt().coerceIn(0, 100)
                    val sizeStr = formatFileSize(video.sizeBytes)
                    val resPrefix = if (resLabel != null) "$resLabel • " else ""
                    Text(
                        text = if (watched > 0) "${formatDuration(watched)} / ${video.formattedDuration} • $percent%" else "$resPrefix$sizeStr",
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                    )
                }
                if ((onMoreClick != null || dropdownMenu != null) && !isSelected) {
                    Box {
                        IconButton(
                            onClick = { onMoreClick?.invoke() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_more),
                                tint = ExcavPalette.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        dropdownMenu?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
fun PosterCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: (() -> Unit)? = null,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val resLabel = formatResolution(video.width, video.height)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .tactileCard(
                shape = ExcavShapes.Card,
                border = BorderStroke(1.dp, ExcavPalette.Line),
                onClick = onClick
            ),
        color = ExcavPalette.SurfaceCard
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
            ) {
                Thumbnail(video, Modifier.fillMaxSize())
                if (resLabel != null) {
                    Text(
                        text = resLabel,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                            .border(0.5.dp, ExcavPalette.Line, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }
                val isFinished = video.isCompleted || (video.durationMs > 0 && (video.resumePositionMs ?: 0L).toFloat() / video.durationMs >= 0.95f)
                if (isFinished) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .size(18.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), CircleShape)
                            .border(0.5.dp, ExcavPalette.Line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (video.durationMs > 0) {
                    Text(
                        text = video.formattedDuration,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = video.displayName,
                        color = ExcavPalette.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 17.sp,
                            lineBreak = LineBreak.Paragraph,
                            hyphens = Hyphens.None
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${formatFileSize(video.sizeBytes)}",
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp)
                    )
                }
                if (onMoreClick != null || dropdownMenu != null) {
                    Box {
                        IconButton(
                            onClick = { onMoreClick?.invoke() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_more),
                                tint = ExcavPalette.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        dropdownMenu?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
fun GroupThumbnail(videos: List<Video>, modifier: Modifier = Modifier) {
    val loader = rememberThumbnailLoader()
    val initialBitmap = remember(videos) {
        var found: Bitmap? = null
        for (v in videos.take(4)) {
            found = loader.getFromCache(v.uri)
            if (found != null) break
        }
        found
    }
    var bitmap by remember(videos) { mutableStateOf(initialBitmap) }
    LaunchedEffect(videos) {
        if (bitmap == null && videos.isNotEmpty()) {
            for (v in videos.take(4)) {
                val b = loader.loadThumbnail(v.uri)
                if (b != null) {
                    bitmap = b
                    break
                }
            }
        }
    }
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(
                        ExcavPalette.SurfaceCardHighlight,
                        ExcavPalette.SurfaceCard
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let {
            val imageBitmap = remember(it) { it.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } ?: Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            tint = Color(0xFFFFC44D).copy(alpha = 0.5f),
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
fun GroupCard(
    groupName: String,
    videos: List<Video>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    hazeState: HazeState = LocalHazeState.current
) {
    val totalSize = videos.sumOf { it.sizeBytes }
    val totalCount = videos.size
    val cardShape = CardOuterShape
    val thumbnailShape = CardInnerThumbShape
    val reducedMotion = rememberSystemReducedMotion()
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isSelectionMode && !isSelected) 0.65f else 1f,
        animationSpec = if (reducedMotion) snap() else SelectionDimFade,
        label = "selectionAlpha"
    )

    val cardBorder = adaptiveCardBorder(isSelected = isSelected)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = animatedAlpha
            }
            .tactileCard(
                shape = cardShape,
                border = cardBorder,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) ExcavPalette.SurfaceCardHighlight else ExcavPalette.SurfaceCard
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.60f)
                        .clip(thumbnailShape)
                ) {
                    GroupThumbnail(
                        videos = videos,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Transparent,
                                        Color(0x8013171F)
                                    )
                                )
                            )
                    )
                }


                // Translucent Pill placed on top of the lower line of the thumbnail, left side (bisected at middle)
                val pillShape = CircleShape
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp)
                        .offset(y = 12.dp)
                        .height(24.dp)
                        .clip(pillShape)
                        .background(Color(0xCC1A202C))
                        .border(0.75.dp, Color.White.copy(alpha = 0.22f), pillShape)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$totalCount ${if (totalCount == 1) "Video" else "Videos"}",
                        color = Color(0xFFF5F7FA),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }

            // Centered Title and Size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = groupName,
                    color = Color(0xFFF5F7FA),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.5.sp,
                        lineBreak = LineBreak.Paragraph,
                        hyphens = Hyphens.None
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (totalSize > 0) formatFileSize(totalSize) else "$totalCount ${if (totalCount == 1) "video" else "videos"}",
                    color = Color(0xFF8E97A6),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingRowCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val progress = ((video.resumePositionMs ?: 0L).toFloat() / video.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val watched = video.resumePositionMs ?: 0L
    val remaining = (video.durationMs - watched).coerceAtLeast(0L)
    val reducedMotion = rememberSystemReducedMotion()
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isSelectionMode && !isSelected) 0.65f else 1f,
        animationSpec = if (reducedMotion) snap() else SelectionDimFade,
        label = "selectionAlpha"
    )

    val cardBorder = adaptiveCardBorder(isSelected = isSelected)
    Surface(
        modifier = modifier
            .width(220.dp)
            .graphicsLayer {
                alpha = animatedAlpha
            }
            .tactileCard(
                shape = ExcavShapes.Card,
                border = cardBorder,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) ExcavPalette.SurfaceCardHighlight else ExcavPalette.SurfaceCard
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
            ) {
                Thumbnail(video, Modifier.fillMaxSize())

                if (remaining > 0) {
                    Text(
                        text = "${formatDuration(remaining)} left",
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), RoundedCornerShape(4.dp))
                            .border(0.5.dp, ExcavPalette.Line, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                // Play icon overlay (when not selected)
                if (!isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ExcavPalette.Ink.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = ExcavPalette.Blue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Progress Bar at bottom of thumbnail
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(ExcavPalette.BlueDeep, ExcavPalette.Blue)))
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = video.displayName,
                        color = ExcavPalette.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 17.sp,
                            lineBreak = LineBreak.Paragraph,
                            hyphens = Hyphens.None
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${formatDuration(watched)} / ${video.formattedDuration}",
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp)
                    )
                }
                if ((onMoreClick != null || dropdownMenu != null) && !isSelected) {
                    Box {
                        IconButton(
                            onClick = { onMoreClick?.invoke() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_more),
                                tint = ExcavPalette.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        dropdownMenu?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
fun FolderCard(
    folder: Folder,
    videos: List<Video> = emptyList(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    hazeState: HazeState = LocalHazeState.current,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val totalSize = if (folder.totalSizeBytes > 0) folder.totalSizeBytes else videos.sumOf { it.sizeBytes }
    val totalCount = if (folder.videoCount > 0) folder.videoCount else videos.size
    val cardShape = CardOuterShape
    val thumbnailShape = CardInnerThumbShape
    val reducedMotion = rememberSystemReducedMotion()
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isSelectionMode && !isSelected) 0.65f else 1f,
        animationSpec = if (reducedMotion) snap() else SelectionDimFade,
        label = "selectionAlpha"
    )

    val cardBorder = adaptiveCardBorder(isSelected = isSelected)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = animatedAlpha
            }
            .tactileCard(
                shape = cardShape,
                border = cardBorder,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) ExcavPalette.SurfaceCardHighlight else ExcavPalette.SurfaceCard
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.60f)
                        .clip(thumbnailShape)
                ) {
                    GroupThumbnail(
                        videos = videos,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Transparent,
                                        Color(0x8013171F)
                                    )
                                )
                            )
                    )
                }


                // Translucent Pill placed on top of the lower line of the thumbnail, left side (bisected at middle)
                val pillShape = CircleShape
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp)
                        .offset(y = 12.dp)
                        .height(24.dp)
                        .clip(pillShape)
                        .background(Color(0xCC1A202C))
                        .border(0.75.dp, Color.White.copy(alpha = 0.22f), pillShape)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$totalCount ${if (totalCount == 1) "Video" else "Videos"}",
                        color = Color(0xFFF5F7FA),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }

                if ((onMoreClick != null || dropdownMenu != null) && !isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp)
                            .offset(y = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC1A202C))
                                .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { onMoreClick?.invoke() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_more),
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        dropdownMenu?.invoke()
                    }
                }
            }

            // Centered Title and Size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = folder.name,
                    color = Color(0xFFF5F7FA),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.5.sp,
                        lineBreak = LineBreak.Paragraph,
                        hyphens = Hyphens.None
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (totalSize > 0) formatFileSize(totalSize) else "$totalCount ${if (totalCount == 1) "video" else "videos"}",
                    color = Color(0xFF8E97A6),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                )
            }
        }
    }
}

@Composable
fun FolderRow(
    folder: Folder,
    videos: List<Video> = emptyList(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .tactileCard(
                shape = ExcavShapes.Row,
                border = BorderStroke(1.dp, ExcavPalette.Line),
                onClick = onClick
            ),
        color = ExcavPalette.SurfaceCard
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                GroupThumbnail(
                    videos = videos,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    color = ExcavPalette.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp,
                        lineBreak = LineBreak.Paragraph,
                        hyphens = Hyphens.None
                    )
                )
                Spacer(Modifier.height(3.dp))
                val totalCount = if (folder.videoCount > 0) folder.videoCount else videos.size
                val totalSize = if (folder.totalSizeBytes > 0) folder.totalSizeBytes else videos.sumOf { it.sizeBytes }
                Text(
                    text = "$totalCount ${if (totalCount == 1) stringResource(R.string.video) else stringResource(R.string.videos)} • ${formatFileSize(totalSize)}",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                )
            }
        }
    }
}



@Composable
fun FolderGridCard(
    folder: Folder,
    videos: List<Video> = emptyList(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = LocalHazeState.current
) {
    FolderCard(
        folder = folder,
        videos = videos,
        onClick = onClick,
        modifier = modifier,
        hazeState = hazeState
    )
}



@Composable
fun ListVideoRow(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val resLabel = formatResolution(video.width, video.height)
    val sizeStr = formatFileSize(video.sizeBytes)
    val formatStr = video.fileFormat
    val resumePos = video.resumePositionMs ?: 0L
    val reducedMotion = rememberSystemReducedMotion()
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isSelectionMode && !isSelected) 0.65f else 1f,
        animationSpec = if (reducedMotion) snap() else SelectionDimFade,
        label = "selectionAlpha"
    )

    val rowBorder = adaptiveCardBorder(isSelected = isSelected)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = animatedAlpha
            }
            .tactileCard(
                shape = ExcavShapes.Row,
                border = rowBorder,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        color = if (isSelected) ExcavPalette.SurfaceCardHighlight else ExcavPalette.SurfaceCard
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 100.dp, height = 62.dp)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                Thumbnail(video, Modifier.fillMaxSize())
                val isFinished = video.isCompleted || (video.durationMs > 0 && resumePos.toFloat() / video.durationMs >= 0.95f)
                if (isFinished) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .size(16.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), CircleShape)
                            .border(0.5.dp, ExcavPalette.Line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                if (video.durationMs > 0) {
                    Text(
                        text = video.formattedDuration,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .background(ExcavPalette.Ink.copy(alpha = 0.88f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.5.dp)
                    )
                }

                // Progress Bar at bottom of thumbnail
                if (resumePos > 0L && video.durationMs > 0L) {
                    val progress = (resumePos.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(ExcavPalette.BlueDeep, ExcavPalette.Blue)))
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = video.displayName,
                    color = ExcavPalette.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        lineBreak = LineBreak.Paragraph,
                        hyphens = Hyphens.None
                    )
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Format Tag
                    Surface(
                        color = ExcavPalette.Blue.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(0.5.dp, ExcavPalette.Blue.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = formatStr,
                            color = ExcavPalette.Blue,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    if (resLabel != null) {
                        Surface(
                            color = ExcavPalette.InkElevated,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.5.dp, ExcavPalette.Line)
                        ) {
                            Text(
                                text = resLabel,
                                color = ExcavPalette.TextSecondary,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }

                    Text(
                        text = sizeStr,
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                    )
                }
            }

            if ((onMoreClick != null || dropdownMenu != null) && !isSelected) {
                Box {
                    IconButton(onClick = { onMoreClick?.invoke() }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.cd_more),
                            tint = ExcavPalette.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    dropdownMenu?.invoke()
                }
            }
        }
    }
}

@Composable
fun BreadcrumbBar(
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
    onBack: () -> Unit,
    isScrolled: Boolean = true,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null
) {
    val normCurrent = remember(currentPath) {
        val trimmed = currentPath.trim().trimEnd('/')
        when {
            trimmed.isEmpty() || trimmed == "/storage/emulated/0" || trimmed == "/storage/emulated" || trimmed.equals("Internal Storage", ignoreCase = true) -> "/storage/emulated/0"
            trimmed.startsWith("/storage/emulated/0") -> trimmed
            trimmed.startsWith("/storage/") -> trimmed
            trimmed.startsWith("/") -> trimmed
            else -> "/storage/emulated/0/$trimmed"
        }
    }

    val parts = remember(normCurrent) {
        val list = mutableListOf<Pair<String, String>>()
        list.add(Pair("Internal Storage", "/storage/emulated/0"))

        if (normCurrent.startsWith("/storage/emulated/0")) {
            val sub = normCurrent.removePrefix("/storage/emulated/0").trimStart('/')
            if (sub.isNotEmpty()) {
                val segments = sub.split('/').filter { it.isNotEmpty() }
                var accumulated = "/storage/emulated/0"
                for (seg in segments) {
                    accumulated += "/$seg"
                    list.add(Pair(seg, accumulated))
                }
            }
        } else if (normCurrent.startsWith("/storage/")) {
            list.clear()
            val sub = normCurrent.removePrefix("/storage/").trimStart('/')
            val segments = sub.split('/').filter { it.isNotEmpty() }
            if (segments.isNotEmpty()) {
                val cardId = segments[0]
                list.add(Pair("SD Card", "/storage/$cardId"))
                var accumulated = "/storage/$cardId"
                for (i in 1 until segments.size) {
                    accumulated += "/${segments[i]}"
                    list.add(Pair(segments[i], accumulated))
                }
            } else {
                list.add(Pair("Storage", normCurrent))
            }
        } else {
            val segments = normCurrent.split('/').filter { it.isNotEmpty() }
            var accumulated = ""
            for (seg in segments) {
                accumulated += "/$seg"
                list.add(Pair(seg, accumulated))
            }
        }
        list
    }

    val canGoBack = parts.size > 1

    ProgressiveHeaderContainer(
        modifier = modifier,
        isScrolled = isScrolled,
        fadeHeight = 20.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canGoBack) {
                GlassmorphicBackButton(
                    onClick = onBack,
                    enabled = true,
                    size = 36.dp
                )
            } else {
                GlassmorphicItem(
                    modifier = Modifier.size(36.dp),
                    cornerRadius = 18
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = stringResource(R.string.folders),
                            tint = ExcavPalette.Blue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                parts.forEachIndexed { idx, part ->
                    val isLast = idx == parts.size - 1
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isLast) { onNavigateToPath(part.second) },
                        color = if (isLast) ExcavPalette.Blue.copy(alpha = 0.18f) else Color.Transparent
                    ) {
                        Text(
                            text = part.first,
                            color = if (isLast) ExcavPalette.Blue else ExcavPalette.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = ExcavPalette.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            if (onSearch != null) {
                Spacer(Modifier.width(8.dp))
                GlassmorphicHeaderActions(
                    onSearch = onSearch,
                    onRefresh = onRefresh
                )
            }
        }
    }
}

@Composable
fun VideoOptionsMenu(
    expanded: Boolean,
    video: Video,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFromContinueWatching: (() -> Unit)? = null
) {
    val host = LocalInWindowMenuHost.current
    if (host != null) {
        val menuKey = remember(video.id) { "video_${video.id}" }
        var anchorBounds by remember { mutableStateOf<Rect?>(null) }

        Box(
            modifier = Modifier
                .size(32.dp)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = coords.boundsInWindow()
                        if (b.width > 0f && b.height > 0f) {
                            anchorBounds = b
                            host.updateAnchor(b)
                        }
                    }
                }
        )

        val currentOnDismiss by rememberUpdatedState(onDismiss)
        val currentOnRename by rememberUpdatedState(onRename)
        val currentOnProperties by rememberUpdatedState(onProperties)
        val currentOnDelete by rememberUpdatedState(onDelete)
        val currentOnRemove by rememberUpdatedState(onRemoveFromContinueWatching)

        LaunchedEffect(expanded, menuKey) {
            if (expanded) {
                host.show(
                    key = menuKey,
                    data = InWindowMenuData(
                        anchorBounds = anchorBounds ?: Rect.Zero,
                        onDismiss = { currentOnDismiss() },
                        content = {
                            val onRemove = currentOnRemove
                            if (onRemove != null) {
                                InWindowMenuItem(
                                    text = "Remove from Continue Watching",
                                    icon = Icons.Default.VisibilityOff,
                                    onClick = {
                                        host.dismiss()
                                        onRemove()
                                    }
                                )
                                InWindowMenuDivider()
                            }
                            InWindowMenuItem(
                                text = "Rename",
                                icon = Icons.Default.Edit,
                                onClick = {
                                    host.dismiss()
                                    currentOnRename()
                                }
                            )
                            InWindowMenuItem(
                                text = "Properties",
                                icon = Icons.Default.Info,
                                onClick = {
                                    host.dismiss()
                                    currentOnProperties()
                                }
                            )
                            InWindowMenuDivider()
                            InWindowMenuItem(
                                text = "Delete",
                                icon = Icons.Default.Delete,
                                isDestructive = true,
                                onClick = {
                                    host.dismiss()
                                    currentOnDelete()
                                }
                            )
                        }
                    )
                )
            } else {
                host.dismissIfKey(menuKey)
            }
        }

        DisposableEffect(menuKey) {
            onDispose {
                host.dismissIfKey(menuKey)
            }
        }
        return
    }

    val menuShape = RoundedCornerShape(14.dp)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(x = 0.dp, y = 0.dp),
        shape = menuShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = null,
        modifier = Modifier.glassMenu(shape = menuShape)
    ) {
        if (onRemoveFromContinueWatching != null) {
            DropdownMenuItem(
                text = { Text("Remove from Continue Watching", color = ExcavPalette.Text) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = ExcavPalette.Text
                    )
                },
                onClick = {
                    onRemoveFromContinueWatching()
                    onDismiss()
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = ExcavPalette.Line.copy(alpha = 0.5f))
        }
        DropdownMenuItem(
            text = { Text("Rename", color = ExcavPalette.Text) },
            leadingIcon = { Icon(Icons.Default.Edit, null, tint = ExcavPalette.Text) },
            onClick = {
                onRename()
                onDismiss()
            }
        )
        DropdownMenuItem(
            text = { Text("Properties", color = ExcavPalette.Text) },
            leadingIcon = { Icon(Icons.Default.Info, null, tint = ExcavPalette.Text) },
            onClick = {
                onProperties()
                onDismiss()
            }
        )
        HorizontalDivider(thickness = 0.5.dp, color = ExcavPalette.Line.copy(alpha = 0.5f))
        DropdownMenuItem(
            text = { Text("Delete", color = ExcavPalette.Error) },
            leadingIcon = { Icon(Icons.Default.Delete, null, tint = ExcavPalette.Error) },
            onClick = {
                onDelete()
                onDismiss()
            }
        )
    }
}

@Composable
fun VideoPropertiesList(
    video: Video,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var detailed by remember(video.id) { mutableStateOf(VideoMediaInfoInspector.getCached(video)) }

    LaunchedEffect(video.id, video.dateModifiedSeconds) {
        if (detailed == null) {
            detailed = VideoMediaInfoInspector.inspect(context, video)
        }
    }

    val effectiveWidth = if (video.width > 0) video.width else (detailed?.width ?: 0)
    val effectiveHeight = if (video.height > 0) video.height else (detailed?.height ?: 0)
    val effectiveBitrate = video.bitrate?.takeIf { it > 0L }
        ?: detailed?.videoBitrateBps
        ?: if (video.durationMs > 0L && video.sizeBytes > 0L) {
            (video.sizeBytes * 8_000L) / video.durationMs
        } else null
    val effectiveFps = video.frameRate?.takeIf { it > 0f } ?: detailed?.frameRate
    val resBadge = formatResolution(effectiveWidth, effectiveHeight)
    val resolutionText = when {
        effectiveWidth > 0 && effectiveHeight > 0 && resBadge != null -> "$effectiveWidth × $effectiveHeight ($resBadge)"
        effectiveWidth > 0 && effectiveHeight > 0 -> "$effectiveWidth × $effectiveHeight"
        resBadge != null -> resBadge
        else -> "Standard"
    }
    val aspectText = VideoMediaInfoInspector.formatAspectRatio(effectiveWidth, effectiveHeight)
    val formatLabel = video.fileFormat
    val watchStatus = when {
        video.isCompleted -> "Completed"
        video.resumePositionMs != null && video.resumePositionMs > 0L -> "In progress (${formatDuration(video.resumePositionMs)} / ${video.formattedDuration})"
        else -> null
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PropertyItem(label = "Title", value = video.displayName)
        PropertyItem(label = "Format", value = formatLabel)
        PropertyItem(label = "Resolution", value = resolutionText)
        aspectText?.let { PropertyItem(label = "Aspect Ratio", value = it) }
        PropertyItem(label = "Duration", value = video.formattedDuration)
        PropertyItem(label = "File Size", value = formatFileSize(video.sizeBytes))
        detailed?.videoCodec?.let { PropertyItem(label = "Video Codec", value = it) }
        effectiveFps?.let { fps ->
            val formatted = VideoMediaInfoInspector.formatFrameRate(fps)
            if (formatted.isNotEmpty()) PropertyItem(label = "Frame Rate", value = formatted)
        }
        effectiveBitrate?.let { br ->
            val formatted = VideoMediaInfoInspector.formatBitrate(br)
            if (formatted.isNotEmpty()) PropertyItem(label = "Bitrate", value = formatted)
        }
        val effRotation = if (video.orientation != 0) video.orientation else (detailed?.rotation ?: 0)
        if (effRotation != 0) {
            PropertyItem(label = "Orientation", value = "$effRotation°")
        }
        detailed?.let { info ->
            if (info.audioTracks.isNotEmpty()) {
                PropertyItem(
                    label = if (info.audioTracks.size == 1) "Audio Track" else "Audio Tracks (${info.audioTracks.size})",
                    value = info.audioTracks.joinToString("\n")
                )
            }
            info.subtitleSummary?.let {
                PropertyItem(label = "Subtitles", value = it)
            }
        }
        watchStatus?.let { PropertyItem(label = "Playback Progress", value = it) }
        VideoMediaInfoInspector.formatDateTime(video.dateAddedSeconds)?.let {
            PropertyItem(label = "Date Added", value = it)
        }
        if (video.folderName.isNotBlank()) {
            PropertyItem(label = "Folder", value = video.folderName)
        }
        val locationText = video.relativePath.ifBlank { video.folderPath }
        if (locationText.isNotBlank()) {
            PropertyItem(label = "Location", value = locationText)
        }
    }
}

@Composable
fun VideoPropertiesDialog(video: Video, onDismiss: () -> Unit) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "File Properties",
                color = ExcavPalette.Text,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                ),
                modifier = Modifier.padding(bottom = 14.dp)
            )

            VideoPropertiesList(
                video = video,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
            )

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                LiquidGlassButton(
                    onClick = onDismiss,
                    isPrimary = true
                ) {
                    Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PropertyItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            color = ExcavPalette.TextMuted,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
        )
    }
}

internal fun formatDeleteMenuText(selectedCount: Int): String =
    if (selectedCount >= 2) "Delete ($selectedCount)" else "Delete"

@Composable
internal fun BatchOptionsMenuContainer(
    menuKey: String,
    expanded: Boolean,
    selectionCount: Int,
    onDismiss: () -> Unit,
    inWindowContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
    dropdownContent: @Composable ColumnScope.() -> Unit
) {
    val host = LocalInWindowMenuHost.current
    if (host != null) {
        var anchorBounds by remember { mutableStateOf<Rect?>(null) }

        Box(
            modifier = Modifier
                .size(32.dp)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = coords.boundsInWindow()
                        if (b.width > 0f && b.height > 0f) {
                            anchorBounds = b
                            host.updateAnchor(b)
                        }
                    }
                }
        )

        val currentOnDismiss by rememberUpdatedState(onDismiss)
        val currentInWindowContent by rememberUpdatedState(inWindowContent)

        LaunchedEffect(expanded, selectionCount, menuKey) {
            if (expanded) {
                host.show(
                    key = menuKey,
                    data = InWindowMenuData(
                        anchorBounds = anchorBounds ?: Rect.Zero,
                        onDismiss = { currentOnDismiss() },
                        content = {
                            currentInWindowContent { host.dismiss() }
                        }
                    )
                )
            } else {
                host.dismissIfKey(menuKey)
            }
        }

        DisposableEffect(menuKey) {
            onDispose {
                host.dismissIfKey(menuKey)
            }
        }
        return
    }

    val menuShape = RoundedCornerShape(14.dp)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(x = 0.dp, y = 0.dp),
        shape = menuShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = null,
        modifier = Modifier.glassMenu(shape = menuShape),
        content = dropdownContent
    )
}

@Composable
fun BatchVideoOptionsMenu(
    expanded: Boolean,
    selectedVideos: List<Video>,
    onDismiss: () -> Unit,
    onPlaySelected: () -> Unit,
    onShare: () -> Unit,
    onRename: (() -> Unit)? = null,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val currentOnPlay by rememberUpdatedState(onPlaySelected)
    val currentOnShare by rememberUpdatedState(onShare)
    val currentOnRename by rememberUpdatedState(onRename)
    val currentOnProperties by rememberUpdatedState(onProperties)
    val currentOnDelete by rememberUpdatedState(onDelete)

    BatchOptionsMenuContainer(
        menuKey = "batch_video_menu",
        expanded = expanded,
        selectionCount = selectedVideos.size,
        onDismiss = onDismiss,
        inWindowContent = { dismiss ->
            if (selectedVideos.size == 1) {
                InWindowMenuItem(
                    text = "Play",
                    icon = Icons.Default.PlayArrow,
                    onClick = {
                        dismiss()
                        currentOnPlay()
                    }
                )
            }
            InWindowMenuItem(
                text = "Share",
                icon = Icons.Default.Share,
                onClick = {
                    dismiss()
                    currentOnShare()
                }
            )
            val renameAction = currentOnRename
            if (selectedVideos.size == 1 && renameAction != null) {
                InWindowMenuItem(
                    text = "Rename",
                    icon = Icons.Default.Edit,
                    onClick = {
                        dismiss()
                        renameAction()
                    }
                )
            }
            InWindowMenuItem(
                text = "Properties",
                icon = Icons.Default.Info,
                onClick = {
                    dismiss()
                    currentOnProperties()
                }
            )
            InWindowMenuDivider()
            InWindowMenuItem(
                text = formatDeleteMenuText(selectedVideos.size),
                icon = Icons.Default.Delete,
                isDestructive = true,
                onClick = {
                    dismiss()
                    currentOnDelete()
                }
            )
        },
        dropdownContent = {
            if (selectedVideos.size == 1) {
                DropdownMenuItem(
                    text = { Text("Play", color = ExcavPalette.Text) },
                    leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = ExcavPalette.Text) },
                    onClick = {
                        onPlaySelected()
                        onDismiss()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Share", color = ExcavPalette.Text) },
                leadingIcon = { Icon(Icons.Default.Share, null, tint = ExcavPalette.Text) },
                onClick = {
                    onShare()
                    onDismiss()
                }
            )
            if (selectedVideos.size == 1 && onRename != null) {
                DropdownMenuItem(
                    text = { Text("Rename", color = ExcavPalette.Text) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = ExcavPalette.Text) },
                    onClick = {
                        onRename()
                        onDismiss()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Properties", color = ExcavPalette.Text) },
                leadingIcon = { Icon(Icons.Default.Info, null, tint = ExcavPalette.Text) },
                onClick = {
                    onProperties()
                    onDismiss()
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = ExcavPalette.Line.copy(alpha = 0.5f))
            DropdownMenuItem(
                text = { Text(formatDeleteMenuText(selectedVideos.size), color = ExcavPalette.Error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = ExcavPalette.Error) },
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    )
}

@Composable
fun BatchFolderOptionsMenu(
    expanded: Boolean,
    selectedFolders: List<Folder>,
    onDismiss: () -> Unit,
    onRename: (() -> Unit)? = null,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val currentOnRename by rememberUpdatedState(onRename)
    val currentOnProperties by rememberUpdatedState(onProperties)
    val currentOnDelete by rememberUpdatedState(onDelete)

    BatchOptionsMenuContainer(
        menuKey = "batch_folder_menu",
        expanded = expanded,
        selectionCount = selectedFolders.size,
        onDismiss = onDismiss,
        inWindowContent = { dismiss ->
            val renameAction = currentOnRename
            if (selectedFolders.size == 1 && renameAction != null) {
                InWindowMenuItem(
                    text = "Rename",
                    icon = Icons.Default.Edit,
                    onClick = {
                        dismiss()
                        renameAction()
                    }
                )
            }
            InWindowMenuItem(
                text = "Properties",
                icon = Icons.Default.Info,
                onClick = {
                    dismiss()
                    currentOnProperties()
                }
            )
            InWindowMenuDivider()
            InWindowMenuItem(
                text = formatDeleteMenuText(selectedFolders.size),
                icon = Icons.Default.Delete,
                isDestructive = true,
                onClick = {
                    dismiss()
                    currentOnDelete()
                }
            )
        },
        dropdownContent = {
            if (selectedFolders.size == 1 && onRename != null) {
                DropdownMenuItem(
                    text = { Text("Rename", color = ExcavPalette.Text) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = ExcavPalette.Text) },
                    onClick = {
                        onRename()
                        onDismiss()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Properties", color = ExcavPalette.Text) },
                leadingIcon = { Icon(Icons.Default.Info, null, tint = ExcavPalette.Text) },
                onClick = {
                    onProperties()
                    onDismiss()
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = ExcavPalette.Line.copy(alpha = 0.5f))
            DropdownMenuItem(
                text = { Text(formatDeleteMenuText(selectedFolders.size), color = ExcavPalette.Error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = ExcavPalette.Error) },
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    )
}

@Composable
fun BatchDeleteOptionsMenu(
    expanded: Boolean,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val currentOnDelete by rememberUpdatedState(onDelete)

    BatchOptionsMenuContainer(
        menuKey = "batch_delete_only_menu",
        expanded = expanded,
        selectionCount = selectedCount,
        onDismiss = onDismiss,
        inWindowContent = { dismiss ->
            InWindowMenuItem(
                text = formatDeleteMenuText(selectedCount),
                icon = Icons.Default.Delete,
                isDestructive = true,
                onClick = {
                    dismiss()
                    currentOnDelete()
                }
            )
        },
        dropdownContent = {
            DropdownMenuItem(
                text = { Text(formatDeleteMenuText(selectedCount), color = ExcavPalette.Error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = ExcavPalette.Error) },
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    )
}

@Composable
fun BatchMixedOptionsMenu(
    expanded: Boolean,
    totalCount: Int,
    onDismiss: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val currentOnProperties by rememberUpdatedState(onProperties)
    val currentOnDelete by rememberUpdatedState(onDelete)

    BatchOptionsMenuContainer(
        menuKey = "batch_mixed_menu",
        expanded = expanded,
        selectionCount = totalCount,
        onDismiss = onDismiss,
        inWindowContent = { dismiss ->
            InWindowMenuItem(
                text = "Properties",
                icon = Icons.Default.Info,
                onClick = {
                    dismiss()
                    currentOnProperties()
                }
            )
            InWindowMenuDivider()
            InWindowMenuItem(
                text = formatDeleteMenuText(totalCount),
                icon = Icons.Default.Delete,
                isDestructive = true,
                onClick = {
                    dismiss()
                    currentOnDelete()
                }
            )
        },
        dropdownContent = {
            DropdownMenuItem(
                text = { Text("Properties", color = ExcavPalette.Text) },
                leadingIcon = { Icon(Icons.Default.Info, null, tint = ExcavPalette.Text) },
                onClick = {
                    onProperties()
                    onDismiss()
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = ExcavPalette.Line.copy(alpha = 0.5f))
            DropdownMenuItem(
                text = { Text(formatDeleteMenuText(totalCount), color = ExcavPalette.Error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = ExcavPalette.Error) },
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    )
}

@Composable
fun MixedSelectionPropertiesDialog(
    folders: List<Folder>,
    videos: List<Video>,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Selection Properties",
                color = ExcavPalette.Text,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                ),
                modifier = Modifier.padding(bottom = 14.dp)
            )

            val totalSize = folders.sumOf { it.totalSizeBytes } + videos.sumOf { it.sizeBytes }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PropertyItem(
                    label = "Selected Folders",
                    value = "${folders.size} ${if (folders.size == 1) "folder" else "folders"}"
                )
                PropertyItem(
                    label = "Selected Files",
                    value = "${videos.size} ${if (videos.size == 1) "video" else "videos"}"
                )
                if (totalSize > 0) {
                    PropertyItem(label = "Total Size", value = formatFileSize(totalSize))
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                LiquidGlassButton(
                    onClick = onDismiss,
                    isPrimary = true
                ) {
                    Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun MultiVideoPropertiesDialog(videos: List<Video>, onDismiss: () -> Unit) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Selection Properties",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                val totalDuration = videos.sumOf { it.durationMs }
                val totalSize = videos.sumOf { it.sizeBytes }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PropertyItem(label = "Selected Files", value = "${videos.size} videos")
                    PropertyItem(label = "Total Size", value = formatFileSize(totalSize))
                    if (totalDuration > 0) {
                        PropertyItem(label = "Total Duration", value = formatDuration(totalDuration))
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    LiquidGlassButton(
                        onClick = onDismiss,
                        isPrimary = true
                    ) {
                        Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}

@Composable
fun FolderPropertiesDialog(folders: List<Folder>, onDismiss: () -> Unit) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (folders.size == 1) "Folder Properties" else "Selected Folders Properties",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                val totalVideos = folders.sumOf { it.videoCount }
                val totalSize = folders.sumOf { it.totalSizeBytes }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (folders.size == 1) {
                        val f = folders.first()
                        PropertyItem(label = "Folder Name", value = f.name)
                        PropertyItem(label = "Path", value = f.path)
                        PropertyItem(label = "Videos", value = "${f.videoCount} videos")
                        if (f.totalSizeBytes > 0) {
                            PropertyItem(label = "Size", value = formatFileSize(f.totalSizeBytes))
                        }
                    } else {
                        PropertyItem(label = "Selected Folders", value = "${folders.size} folders")
                        PropertyItem(label = "Total Videos", value = "$totalVideos videos")
                        if (totalSize > 0) {
                            PropertyItem(label = "Total Size", value = formatFileSize(totalSize))
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    LiquidGlassButton(
                        onClick = onDismiss,
                        isPrimary = true
                    ) {
                        Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}

@Composable
fun BatchDeleteConfirmationDialog(
    itemCount: Int,
    itemType: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss, widthFraction = 0.85f) {
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Are you sure?",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                Text(
                    text = "Are you sure you want to delete $itemCount $itemType?",
                    color = ExcavPalette.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    LiquidGlassButton(
                        onClick = onDismiss
                    ) {
                        Text("Cancel", color = ExcavPalette.TextSecondary, fontWeight = FontWeight.Medium)
                    }
                    LiquidGlassButton(
                        onClick = {
                            onConfirm()
                            onDismiss()
                        },
                        isDestructive = true
                    ) {
                        Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}

@Composable
fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit
): TextFieldState {
    val state = remember { TextFieldState(initialText = value) }
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != latestValue) {
                latestOnChange(current)
            }
        }
    }

    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    return state
}

@Composable
fun RenameFolderDialog(
    folder: Folder,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        val textState = remember(folder.path, folder.name) { TextFieldState(initialText = folder.name) }
        val textValue = textState.text.toString()
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Rename Folder",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                OutlinedTextField(
                    state = textState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    scrollState = rememberScrollState(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ExcavPalette.Text,
                        unfocusedTextColor = ExcavPalette.Text,
                        focusedBorderColor = ExcavPalette.Blue,
                        unfocusedBorderColor = ExcavPalette.Line,
                        cursorColor = ExcavPalette.Blue,
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    LiquidGlassButton(
                        onClick = onDismiss
                    ) {
                        Text("Cancel", color = ExcavPalette.TextSecondary, fontWeight = FontWeight.Medium)
                    }
                    LiquidGlassButton(
                        enabled = textValue.isNotBlank(),
                        onClick = {
                            if (textValue.isNotBlank()) {
                                onRename(textValue.trim())
                                onDismiss()
                            }
                        },
                        isPrimary = true
                    ) {
                        Text("Rename", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}

@Composable
fun RenameVideoDialog(
    video: Video,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        val nameState = remember(video.id, video.displayName) { TextFieldState(initialText = video.displayName) }
        val nameValue = nameState.text.toString()
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Rename Video",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                OutlinedTextField(
                    state = nameState,
                    label = { Text("Video Name", color = ExcavPalette.TextMuted) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    scrollState = rememberScrollState(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ExcavPalette.Blue,
                        unfocusedBorderColor = ExcavPalette.Line,
                        focusedTextColor = ExcavPalette.Text,
                        unfocusedTextColor = ExcavPalette.Text,
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = ExcavPalette.TextMuted, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(10.dp))
                    LiquidGlassButton(
                        enabled = nameValue.isNotBlank() && nameValue.trim() != video.displayName,
                        onClick = {
                            onRename(nameValue.trim())
                            onDismiss()
                        },
                        isPrimary = true
                    ) {
                        Text(stringResource(R.string.rename), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}

@Composable
fun DeleteConfirmDialog(
    video: Video,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ExcavPalette.Error.copy(alpha = 0.15f))
                            .border(1.dp, ExcavPalette.Error.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = ExcavPalette.Error,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Delete Video?",
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Are you sure you want to delete \"${video.displayName}\"? This file will be permanently deleted from device storage and your library.",
                    color = ExcavPalette.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp)
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = ExcavPalette.TextMuted, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(10.dp))
                    LiquidGlassButton(
                        onClick = {
                            onDelete()
                            onDismiss()
                        },
                        isDestructive = true
                    ) {
                        Text(stringResource(R.string.delete), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
    }
}



@Composable
fun Thumbnail(video: Video, modifier: Modifier) {
    val loader = rememberThumbnailLoader()
    var bitmap by remember(video.uri) { mutableStateOf(loader.getFromCache(video.uri)) }
    LaunchedEffect(video.uri) {
        if (bitmap == null) {
            bitmap = loader.loadThumbnail(video.uri)
        }
    }
    Box(
        modifier = modifier
            .background(ExcavPalette.SurfaceCardHighlight),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let {
            val imageBitmap = remember(it) { it.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(R.string.thumbnail_description, video.displayName),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } ?: Icon(
            imageVector = Icons.Default.VideoFile,
            contentDescription = null,
            tint = ExcavPalette.TextMuted.copy(alpha = 0.5f),
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
fun AudioWaveEqualizer(modifier: Modifier = Modifier, color: Color = ExcavPalette.Blue) {
    val reducedMotion = rememberSystemReducedMotion()
    if (reducedMotion) {
        Row(
            modifier = modifier.height(18.dp),
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight(0.60f).clip(ExcavShapes.Pill).background(color))
            Box(Modifier.width(3.dp).fillMaxHeight(0.85f).clip(ExcavShapes.Pill).background(color))
            Box(Modifier.width(3.dp).fillMaxHeight(0.45f).clip(ExcavShapes.Pill).background(color))
            Box(Modifier.width(3.dp).fillMaxHeight(0.75f).clip(ExcavShapes.Pill).background(color))
        }
        return
    }
    val infiniteTransition = rememberInfiniteTransition(label = "wave")
    val h1 by infiniteTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), AnimRepeatMode.Reverse),
        label = "h1"
    )
    val h2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), AnimRepeatMode.Reverse),
        label = "h2"
    )
    val h3 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(510, easing = FastOutSlowInEasing), AnimRepeatMode.Reverse),
        label = "h3"
    )
    val h4 by infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(390, easing = FastOutSlowInEasing), AnimRepeatMode.Reverse),
        label = "h4"
    )

    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight(h1).clip(ExcavShapes.Pill).background(color))
        Box(Modifier.width(3.dp).fillMaxHeight(h2).clip(ExcavShapes.Pill).background(color))
        Box(Modifier.width(3.dp).fillMaxHeight(h3).clip(ExcavShapes.Pill).background(color))
        Box(Modifier.width(3.dp).fillMaxHeight(h4).clip(ExcavShapes.Pill).background(color))
    }
}

@Composable
fun SleekRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    unselectedBorderColor: Color = ExcavPalette.Line
) {
    val reducedMotion = rememberSystemReducedMotion()
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.92f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "radioDotScale"
    )
    val dotAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 100, easing = ExcavEaseOut),
        label = "radioDotAlpha"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ExcavPalette.CyanGlow else unselectedBorderColor,
        animationSpec = if (reducedMotion) snap() else tween(180),
        label = "radioBorderColor"
    )

    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                color = borderColor,
                shape = CircleShape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (dotAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotAlpha
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.White, ExcavPalette.CyanGlow)
                        )
                    )
            )
        }
    }
}

@Composable
fun SleekSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White.copy(alpha = 0.85f),
            checkedTrackColor = ExcavPalette.GrayDark.copy(alpha = 0.5f),
            checkedBorderColor = ExcavPalette.GrayDark.copy(alpha = 0.4f),
            uncheckedThumbColor = ExcavPalette.TextMuted.copy(alpha = 0.6f),
            uncheckedTrackColor = ExcavPalette.InkElevated.copy(alpha = 0.6f),
            uncheckedBorderColor = ExcavPalette.Line.copy(alpha = 0.5f)
        )
    )
}

@Composable
fun UserMessageHost(message: UserMessage?, onDismiss: () -> Unit) {
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val offsetY = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message != null) {
            isDragging = false
            offsetY.snapTo(0f)
            kotlinx.coroutines.delay(3000L)
            while (isDragging) {
                kotlinx.coroutines.delay(50L)
            }
            latestOnDismiss()
        }
    }

    var latestMessage by remember { mutableStateOf(message) }
    if (message != null) {
        latestMessage = message
    }

    val reducedMotion = rememberSystemReducedMotion()
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val dismissThresholdPx = with(density) { 28.dp.toPx() }
    val fadeRangePx = with(density) { 72.dp.toPx() }

    AnimatedVisibility(
        visible = message != null,
        enter = if (reducedMotion) EnterTransition.None else (slideInVertically(initialOffsetY = { -it }) + fadeIn()),
        exit = if (reducedMotion) ExitTransition.None else (slideOutVertically(targetOffsetY = { -it }) + fadeOut())
    ) {
        val activeMessage = latestMessage
        if (activeMessage != null) {
            val messageShape = remember { RoundedCornerShape(18.dp) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .graphicsLayer {
                        translationY = offsetY.value
                        alpha = if (offsetY.value < 0f) {
                            (1f + offsetY.value / fadeRangePx).coerceIn(0.3f, 1f)
                        } else {
                            1f
                        }
                    }
                    .pointerInput(activeMessage) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDragging = true
                                velocityTracker.resetTracking()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val nextOffset = (offsetY.value + dragAmount).coerceAtMost(0f)
                                coroutineScope.launch {
                                    offsetY.snapTo(nextOffset)
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                val velocityY = velocityTracker.calculateVelocity().y
                                val shouldDismiss = offsetY.value <= -dismissThresholdPx ||
                                    (velocityY < -450f && offsetY.value < -6f)
                                if (shouldDismiss) {
                                    latestOnDismiss()
                                } else {
                                    coroutineScope.launch {
                                        offsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = if (reducedMotion) {
                                                snap()
                                            } else {
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            }
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                coroutineScope.launch {
                                    offsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = if (reducedMotion) snap() else spring()
                                    )
                                }
                            }
                        )
                    }
                    .shadow(elevation = 12.dp, shape = messageShape, spotColor = Color.Black.copy(alpha = 0.45f))
                    .liquidGlass(shape = messageShape)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (activeMessage.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (activeMessage.isError) ExcavPalette.Error else ExcavPalette.Blue,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = activeMessage.message,
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcavSleekSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeStarted: (() -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    bufferedFraction: Float = 0f,
    chapterFractions: List<Float> = emptyList(),
    startLabel: String? = null,
    centerLabel: String? = null,
    endLabel: String? = null,
    showZeroMarker: Boolean = false
) {
    var isDragging by remember { mutableStateOf(false) }
    val reducedMotion = rememberSystemReducedMotion()

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.30f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.75f,
            stiffness = if (isDragging) Spring.StiffnessMedium else Spring.StiffnessLow
        ),
        label = "scrubberThumbScale"
    )

    // Track thickness flips on drag start/end (single re-measure, no per-frame spring).
    val trackHeight = if (isDragging) 8.dp else 6.dp

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = { newVal ->
                if (!isDragging) {
                    isDragging = true
                    onValueChangeStarted?.invoke()
                }
                onValueChange(newVal)
            },
            onValueChangeFinished = {
                isDragging = false
                onValueChangeFinished?.invoke()
            },
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = ExcavPalette.Blue,
                inactiveTrackColor = Color(0xFF232A3B)
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                        }
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(if (enabled) Color.White else Color.White.copy(alpha = 0.35f))
                        .border(2.5.dp, if (enabled) ExcavPalette.Blue else ExcavPalette.Blue.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (enabled) ExcavPalette.Blue else ExcavPalette.Blue.copy(alpha = 0.35f))
                    )
                }
            },
            track = { sliderState ->
                val fraction = if (valueRange.endInclusive > valueRange.start) {
                    ((sliderState.value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
                } else 0f
                val trackShape = remember(trackHeight) { RoundedCornerShape(trackHeight / 2f) }
                val activeBrush = remember(enabled) {
                    Brush.horizontalGradient(
                        listOf(
                            if (enabled) ExcavPalette.Silver else ExcavPalette.Silver.copy(alpha = 0.35f),
                            if (enabled) ExcavPalette.Blue else ExcavPalette.Blue.copy(alpha = 0.35f)
                        )
                    )
                }

                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(trackShape)
                        .drawWithCache {
                            val trackBg = Color(0xFF232A3B)
                            val bufferColor = Color.White.copy(alpha = 0.25f)
                            val tickColor = Color.White.copy(alpha = 0.65f)
                            val zeroColor = Color.White.copy(alpha = 0.9f)
                            val barCorner = CornerRadius(3.dp.toPx())
                            val tickWidthPx = 2.dp.toPx()
                            val zeroWidthPx = 2.5.dp.toPx()
                            val oneDpPx = 1.dp.toPx()

                            onDrawBehind {
                                val fullW = size.width
                                val fullH = size.height
                                drawRect(color = trackBg)

                                // Layer 1: Buffered Progress Layer
                                val bufFrac = bufferedFraction.coerceIn(0f, 1f)
                                if (bufFrac > 0f) {
                                    drawRoundRect(
                                        color = bufferColor,
                                        size = Size(fullW * bufFrac, fullH),
                                        cornerRadius = barCorner
                                    )
                                }

                                // Layer 2: Chapter Tick Marks
                                for (i in chapterFractions.indices) {
                                    val tickFrac = chapterFractions[i]
                                    if (tickFrac in 0.01f..0.99f) {
                                        drawRect(
                                            color = tickColor,
                                            topLeft = Offset(fullW * tickFrac - oneDpPx, 0f),
                                            size = Size(tickWidthPx, fullH)
                                        )
                                    }
                                }

                                // Layer 3: Active Played Progress Layer
                                if (fraction > 0f) {
                                    drawRoundRect(
                                        brush = activeBrush,
                                        size = Size(fullW * fraction, fullH),
                                        cornerRadius = barCorner
                                    )
                                }

                                if (showZeroMarker && valueRange.start < 0f && valueRange.endInclusive > 0f) {
                                    val zeroFrac = (-valueRange.start) / (valueRange.endInclusive - valueRange.start)
                                    drawRect(
                                        color = zeroColor,
                                        topLeft = Offset(fullW * zeroFrac - oneDpPx, 0f),
                                        size = Size(zeroWidthPx, fullH)
                                    )
                                }
                            }
                        }
                )
            }
        )

        if (startLabel != null || centerLabel != null || endLabel != null) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = startLabel.orEmpty(),
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
                )
                Text(
                    text = centerLabel.orEmpty(),
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                )
                Text(
                    text = endLabel.orEmpty(),
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
                )
            }
        }
    }
}

val LocalThumbnailLoader = staticCompositionLocalOf<ThumbnailLoader?> { null }
val LocalSeekPreviewLoader = staticCompositionLocalOf<SeekPreviewLoader?> { null }

@Composable
fun rememberThumbnailLoader(): ThumbnailLoader {
    val local = LocalThumbnailLoader.current
    if (local != null) return local
    val context = LocalContext.current
    return remember(context.applicationContext) {
        EntryPointAccessors.fromApplication(context.applicationContext, ThumbnailEntryPoint::class.java).thumbnailLoader()
    }
}

@Composable
fun rememberSeekPreviewLoader(): SeekPreviewLoader {
    val local = LocalSeekPreviewLoader.current
    if (local != null) return local
    val context = LocalContext.current
    return remember(context.applicationContext) {
        EntryPointAccessors.fromApplication(context.applicationContext, SeekPreviewEntryPoint::class.java).seekPreviewLoader()
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface ThumbnailEntryPoint {
    fun thumbnailLoader(): ThumbnailLoader
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface SeekPreviewEntryPoint {
    fun seekPreviewLoader(): SeekPreviewLoader
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0kb"
    val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    val kb = bytes.toDouble() / 1024.0
    return when {
        gb >= 1.0 -> String.format(java.util.Locale.US, "%.2fgb", gb)
        mb >= 1.0 -> String.format(java.util.Locale.US, "%.1fmb", mb)
        kb >= 1.0 -> String.format(java.util.Locale.US, "%.0fkb", kb)
        else -> "${bytes}b"
    }
}

fun formatResolution(width: Int, height: Int): String? {
    val maxDim = maxOf(width, height)
    val minDim = minOf(width, height)
    return when {
        maxDim >= 3840 || minDim >= 2160 -> "4K"
        maxDim >= 2560 || minDim >= 1440 -> "2K"
        maxDim >= 1920 || minDim >= 1080 -> "1080p"
        maxDim >= 1280 || minDim >= 720 -> "720p"
        maxDim >= 854 || minDim >= 480 -> "480p"
        minDim > 0 -> "${minDim}p"
        else -> null
    }
}

fun formatBytes(bytes: Long): String = formatFileSize(bytes)

fun formatDuration(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}

fun formatDurationHuman(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "${minutes}m"
    }
}

@Composable
fun SegmentedAnimatedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    bouncy: Boolean = true
) {
    val reducedMotion = rememberSystemReducedMotion()
    val targetOffsetFraction by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (reducedMotion) {
            snap()
        } else if (bouncy) {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMedium
            )
        } else {
            spring(
                dampingRatio = 0.75f,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "segmentedPillOffset"
    )

    Box(
        modifier = modifier
            .clip(ExcavShapes.Pill)
            .background(ExcavPalette.SurfaceCard.copy(alpha = if (compact) 0.85f else 0.65f))
            .border(1.dp, ExcavPalette.LineSubtle, ExcavShapes.Pill)
            .padding(3.dp),
        propagateMinConstraints = true
    ) {
        Layout(
            content = {
                // Animated Highlight Pill Background with spring glide (neutral gray surface highlight)
                Box(
                    modifier = Modifier
                        .clip(ExcavShapes.Pill)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.25f), ExcavShapes.Pill)
                )
                // Segment items
                options.forEachIndexed { index, label ->
                    val isSelected = selectedIndex == index
                    Box(
                        modifier = Modifier
                            .clip(ExcavShapes.Pill)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectIndex(index) }
                            .defaultMinSize(minHeight = if (compact) 28.dp else 36.dp)
                            .padding(
                                horizontal = if (compact || options.size >= 4) 10.dp else 8.dp,
                                vertical = if (compact) 5.dp else 8.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        var fontSize by remember(label, options.size, compact) {
                            val initial = when {
                                compact -> 11.sp
                                options.size >= 4 -> 11.sp
                                else -> 12.sp
                            }
                            mutableStateOf(initial)
                        }

                        Text(
                            text = label,
                            color = if (isSelected) Color.White else ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = fontSize,
                                letterSpacing = (-0.2).sp
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            onTextLayout = { textLayoutResult ->
                                if (textLayoutResult.hasVisualOverflow && fontSize.value > 8f) {
                                    fontSize = (fontSize.value - 0.5f).sp
                                }
                            }
                        )
                    }
                }
            }
        ) { measurables, constraints ->
            val indicatorMeasurable = measurables[0]
            val tabMeasurables = measurables.drop(1)
            val tabCount = tabMeasurables.size.coerceAtLeast(1)
            val fillFullWidth = constraints.hasFixedWidth ||
                (constraints.hasBoundedWidth && constraints.minWidth == constraints.maxWidth)
            val maxTabBudget = if (constraints.hasBoundedWidth) constraints.maxWidth / tabCount else Int.MAX_VALUE
            val layoutWidth = if (fillFullWidth) {
                constraints.maxWidth
            } else {
                val naturalMax = tabMeasurables.maxOfOrNull {
                    it.maxIntrinsicWidth(constraints.maxHeight).coerceAtMost(maxTabBudget)
                } ?: 0
                val base = naturalMax.coerceAtLeast(constraints.minWidth / tabCount)
                (base * tabCount).coerceIn(
                    constraints.minWidth,
                    if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
                )
            }
            val slotStarts = IntArray(tabCount + 1) { i -> (i * layoutWidth) / tabCount }

            val tabPlaceables = tabMeasurables.mapIndexed { i, measurable ->
                val slotWidth = slotStarts[i + 1] - slotStarts[i]
                measurable.measure(
                    Constraints(
                        minWidth = slotWidth,
                        maxWidth = slotWidth,
                        minHeight = 0,
                        maxHeight = constraints.maxHeight
                    )
                )
            }
            val maxHeight = tabPlaceables.maxOfOrNull { it.height } ?: 0

            val avgTabWidth = layoutWidth.toFloat() / tabCount
            val indicatorStart = (targetOffsetFraction * avgTabWidth).roundToInt()
            val indicatorEnd = ((targetOffsetFraction + 1f) * avgTabWidth).roundToInt()
            val indicatorWidth = (indicatorEnd - indicatorStart).coerceAtLeast(1)

            val indicatorPlaceable = indicatorMeasurable.measure(
                Constraints.fixed(indicatorWidth, maxHeight)
            )

            layout(layoutWidth, maxHeight) {
                indicatorPlaceable.placeRelative(indicatorStart, 0)
                tabPlaceables.forEachIndexed { i, placeable ->
                    placeable.placeRelative(slotStarts[i], 0)
                }
            }
        }
    }
}

private fun year(seconds: Long): String = if (seconds <= 0) "" else java.util.Calendar.getInstance().apply { timeInMillis = seconds * 1000 }.get(java.util.Calendar.YEAR).toString()
