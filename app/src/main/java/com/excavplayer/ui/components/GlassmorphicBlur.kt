package com.excavplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.excavplayer.R
import com.excavplayer.ui.theme.ExcavPalette
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.CupertinoMaterials
import androidx.compose.animation.core.EaseInOut

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer

/**
 * CompositionLocal providing HazeState for blur effects.
 */
val LocalHazeState = compositionLocalOf { HazeState() }

@Composable
fun GlassmorphicItem(
    modifier: Modifier = Modifier,
    hazeState: HazeState = LocalHazeState.current,
    cornerRadius: Int = 20,
    containerColor: Color = Color(0xF21C1C1E),
    hazeStyle: HazeBlurStyle = CupertinoMaterials.regular(containerColor = containerColor),
    content: @Composable BoxScope.() -> Unit
) {
    val isGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius.dp) }

    Box(
        modifier = modifier
            .then(
                if (isGlass) {
                    Modifier.lightweightLiquidGlass(shape = shape)
                } else if (removeDynamicBlur) {
                    Modifier
                        .clip(shape)
                        .background(ExcavPalette.SurfaceCard)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                } else {
                    Modifier
                        .clip(shape)
                        .hazeBlur(input = HazeInput.Sources(hazeState), style = hazeStyle)
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.28f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            ),
                            shape = shape
                        )
                }
            ),
        content = content
    )
}

@Composable
fun GlassmorphicBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    hazeState: HazeState = LocalHazeState.current
) {
    val shape = remember { CircleShape }
    Box(
        modifier = modifier
            .size(size)
            .lightweightLiquidGlass(shape = shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, radius = size / 2),
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
            tint = if (enabled) ExcavPalette.Text else ExcavPalette.TextMuted.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun GlassmorphicHeaderActions(
    onSearch: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    hazeState: HazeState = LocalHazeState.current,
    dropdownMenu: (@Composable () -> Unit)? = null
) {
    val buttonShape = remember { CircleShape }
    val reducedMotion = rememberSystemReducedMotion()
    AnimatedContent(
        targetState = isSelectionMode,
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f))
                    .togetherWith(fadeOut(tween(140)))
            }
        },
        label = "header_actions_mode"
    ) { inSelection ->
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inSelection) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .lightweightLiquidGlass(shape = buttonShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true, radius = 20.dp),
                                onClick = { onMoreClick?.invoke() }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.cd_more),
                            tint = ExcavPalette.Text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    dropdownMenu?.invoke()
                }
            } else {
                if (onRefresh != null) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .lightweightLiquidGlass(shape = buttonShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true, radius = 20.dp),
                                onClick = onRefresh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.refresh),
                            tint = ExcavPalette.Text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * How far down from the top edge the header blur is at full strength.
 *
 * BitChord's number, and it is about the status bar: enough that whatever is
 * scrolling under the clock reads as frosted rather than legible.
 */
private val HEADER_BLUR_RADIUS = 24.dp

/**
 * Where down the strip the blur starts handing back to the page, as a fraction
 * of its height. By here it is already under half strength.
 */
private const val HEADER_FOOT_FADE_START = 0.6f

/** Enough stops that the eased fade does not band across a near-flat colour. */
private const val HEADER_FOOT_FADE_STOPS = 8

/**
 * Opacity mask for the blur strip: solid down to [HEADER_FOOT_FADE_START], then
 * eased out to nothing at its foot so the blur never ends on a visible line.
 */
private val HeaderFootFade = Brush.verticalGradient(
    colorStops = Array(HEADER_FOOT_FADE_STOPS + 1) { i ->
        val t = i / HEADER_FOOT_FADE_STOPS.toFloat()
        val at = HEADER_FOOT_FADE_START + (1f - HEADER_FOOT_FADE_START) * t
        at to Color.Black.copy(alpha = 1f - EaseInOut.transform(t))
    }
)

/**
 * Blur along the very top edge, in the manner of BitChord's `TopFadeBlur`:
 * whatever scrolls up under the status bar and header is frosted, hardest at
 * the top and easing out to nothing just below.
 *
 * Blur only — no tint, no scrim. The page stays visible through it; only its
 * edges soften. That is the point: a tint over the blur hides the content
 * instead of frosting it.
 *
 * [pageColor] is what shows where the blur has nothing to sample (past the top
 * of the screen), so the frosting settles into the page's own colour rather
 * than black. Sampled at a third of the resolution and scaled back up: a blur is
 * low-frequency by definition, so the third carries the same picture for a
 * fraction of the GPU cost.
 */
@Composable
fun TopEdgeBlur(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    blurAlpha: Float = 1f,
    pageColor: Color = ExcavPalette.Ink
) {
    Box(
        modifier = modifier
            // The strip fades out at its foot; that needs an offscreen layer for
            // the DstIn mask to cut into.
            .graphicsLayer {
                this.alpha = blurAlpha
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(HeaderFootFade, blendMode = BlendMode.DstIn)
            }
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = CupertinoMaterials.ultraThin(containerColor = Color.Transparent).then {
                    blurRadius(HEADER_BLUR_RADIUS)
                    backgroundColor(pageColor)
                    noiseFactor(0f)
                    colorEffects(emptyList())
                    progressive(
                        HazeProgressive.verticalGradient(
                            easing = EaseInOut,
                            startIntensity = 1f,
                            endIntensity = 0f
                        )
                    )
                },
                performanceMode = HazePerformanceMode.Fixed(0.33f)
            )
    )
}

/**
 * Progressive top header container that wraps header content in a seamless
 * linear blur gradient (full blur at the top, smoothly graduating to transparent
 * below). The blur fades in cleanly when content is scrolled underneath.
 */
@Composable
fun ProgressiveHeaderContainer(
    modifier: Modifier = Modifier,
    isScrolled: Boolean = true,
    hazeState: HazeState = LocalHazeState.current,
    fadeHeight: Dp = 20.dp,
    content: @Composable () -> Unit
) {
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    val reducedMotion = rememberSystemReducedMotion()
    val blurAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(220, easing = FastOutSlowInEasing),
        label = "header_blur_alpha"
    )

    Box(
        modifier = modifier.fillMaxWidth()
    ) {
        // Frosted top edge spanning the header + fade area (only while scrolled)
        if (blurAlpha > 0.001f) {
            if (removeDynamicBlur) {
                // Dynamic blur is off by preference: settle for a flat bar
                // instead of a blur that has nothing to sample.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = blurAlpha }
                        .background(ExcavPalette.Ink)
                )
            } else {
                TopEdgeBlur(
                    hazeState = hazeState,
                    blurAlpha = blurAlpha,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        // Header content with status bar insets and bottom padding for the fade-out
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(bottom = fadeHeight)
        ) {
            content()
        }
    }
}

/**
 * Progressive top-edge blur for a fixed-height strip below headings/headers.
 * Same treatment as [ProgressiveHeaderContainer] so the two read as one system.
 */
@Composable
fun ProgressiveHeaderBlur(
    modifier: Modifier = Modifier,
    isScrolled: Boolean = true,
    height: Dp = 28.dp,
    hazeState: HazeState = LocalHazeState.current,
    containerColor: Color = Color.Black.copy(alpha = 0.3f)
) {
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    val reducedMotion = rememberSystemReducedMotion()
    val blurAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(220, easing = FastOutSlowInEasing),
        label = "scrim_blur_alpha"
    )

    if (blurAlpha > 0.001f) {
        if (removeDynamicBlur) {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(height)
                    .graphicsLayer { alpha = blurAlpha }
                    .background(containerColor)
            )
        } else {
            TopEdgeBlur(
                hazeState = hazeState,
                blurAlpha = blurAlpha,
                modifier = modifier
                    .fillMaxWidth()
                    .height(height)
            )
        }
    }
}

/**
 * Fallback / Player glassmorphic blur modifier used by the video player.
 */
fun Modifier.glassmorphicBlur(
    shape: Shape = RoundedCornerShape(24.dp),
    backgroundColor: Color? = null,
    surfaceBrush: Brush? = null,
    strokeColor: Color = Color.White.copy(alpha = 0.28f),
    strokeWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = strokeWidth.toPx()
        val fillBrush = surfaceBrush ?: if (backgroundColor != null) {
            Brush.verticalGradient(
                colors = listOf(
                    backgroundColor.copy(alpha = (backgroundColor.alpha * 1.15f).coerceAtMost(1f)),
                    backgroundColor,
                    backgroundColor.copy(alpha = (backgroundColor.alpha * 0.85f))
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xF01C1C1E),
                    Color(0xE6141416),
                    Color(0xFF0D0D0F)
                )
            )
        }

        onDrawBehind {
            drawOutline(
                outline = outline,
                brush = fillBrush
            )
            drawOutline(
                outline = outline,
                color = strokeColor,
                style = Stroke(width = strokePx)
            )
        }
    }

/**
 * Dark ultra-thin glassmorphic blur modifier used for popup boxes, dialogs, bottom sheets, and menus.
 */
fun Modifier.darkUltraThinBlur(
    shape: Shape = RoundedCornerShape(20.dp),
    backgroundColor: Color = Color(0xF21C1C1E),
    strokeColor: Color = Color.White.copy(alpha = 0.16f),
    strokeWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = strokeWidth.toPx()
        val fillBrush = Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = (backgroundColor.alpha * 1.05f).coerceAtMost(0.98f)),
                backgroundColor,
                backgroundColor.copy(alpha = (backgroundColor.alpha * 0.90f))
            )
        )
        val borderBrush = Brush.verticalGradient(
            colors = listOf(
                strokeColor,
                strokeColor.copy(alpha = (strokeColor.alpha * 0.4f))
            )
        )

        onDrawBehind {
            drawOutline(
                outline = outline,
                brush = fillBrush
            )
            drawOutline(
                outline = outline,
                brush = borderBrush,
                style = Stroke(width = strokePx)
            )
        }
    }

/**
 * Standard dark ultra-thin glassmorphic dialog container with optional real Liquid Glass.
 */
@Composable
fun GlassmorphicDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = RoundedCornerShape(22.dp),
    content: @Composable () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val isGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
        val removeDynamicBlur = LocalRemoveDynamicBlur.current
        Box(
            modifier = modifier
                .fillMaxWidth(0.90f)
                .wrapContentHeight()
                .then(
                    when {
                        isGlass -> Modifier.liquidGlass(shape = shape)
                        removeDynamicBlur -> Modifier
                            .clip(shape)
                            .background(ExcavPalette.SurfaceCard)
                            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                        else -> Modifier.darkUltraThinBlur(shape = shape)
                    }
                )
                .padding(22.dp)
        ) {
            content()
        }
    }
}


