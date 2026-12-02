@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.excavplayer.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import kotlin.OptIn
import kotlin.math.roundToInt
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import com.excavplayer.ui.components.glassDialogSurface
import com.excavplayer.ui.components.LocalRemoveDynamicBlur
import com.excavplayer.ui.components.liquidGlassRim
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.excavplayer.domain.model.EqualizerState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Shape
import com.excavplayer.ui.components.darkUltraThinBlur
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.excavplayer.R
import com.excavplayer.domain.model.*
import com.excavplayer.player.core.PlayerController
import com.excavplayer.player.playback.PipHelper
import com.excavplayer.player.policy.ScrubMath
import androidx.compose.ui.graphics.asImageBitmap
import com.excavplayer.ui.ExcavViewModel
import com.excavplayer.ui.components.*
import com.excavplayer.ui.icons.SfIcons
import com.excavplayer.ui.theme.ExcavPalette
import com.excavplayer.ui.theme.ExcavShapes
import com.excavplayer.ui.theme.ExcavEaseOut
import com.excavplayer.ui.theme.rememberSystemReducedMotion

enum class ScrubSource { SLIDER, SWIPE }
data class ScrubState(val targetMs: Long, val source: ScrubSource)
private enum class DragClassifierMode { NONE, VERTICAL, HORIZONTAL_SEEK }
private enum class PlayerSheet { SUBTITLES, AUDIO, SPEED, CHAPTERS, MORE_OPTIONS, EQUALIZER, SUBTITLE_CUSTOMIZATION }
private enum class DoubleTapSide { LEFT, RIGHT }

/** Rising-friction clamp: motion keeps moving past `limit` but with diminishing effect. */
private fun rubberClamp(raw: Float, limit: Float): Float {
    val limitAbs = limit.coerceAtLeast(1f)
    if (raw > limitAbs) {
        val over = raw - limitAbs
        return limitAbs + (over / (1f + over / (limitAbs * 0.35f + 1f)))
    }
    if (raw < -limitAbs) {
        val over = -raw - limitAbs
        return -limitAbs - (over / (1f + over / (limitAbs * 0.35f + 1f)))
    }
    return raw
}

@Composable
private fun Modifier.playerGlass(
    shape: androidx.compose.foundation.shape.CornerBasedShape = CircleShape,
    fallbackBg: Color = ExcavPalette.SurfaceCard
): Modifier {
    val removeDynamicBlur = LocalRemoveDynamicBlur.current
    return if (removeDynamicBlur) {
        this
            .clip(shape)
            .background(fallbackBg)
            .border(0.5.dp, Color.White.copy(alpha = 0.16f), shape)
    } else {
        this
            .darkUltraThinBlur(
                shape = shape,
                backgroundColor = fallbackBg.copy(alpha = 0.85f),
                strokeColor = Color.White.copy(alpha = 0.18f),
                strokeWidth = 0.5.dp
            )
            .liquidGlassRim(shape = shape)
    }
}

@Composable
fun PlayerScreen(
    vm: ExcavViewModel,
    onClose: () -> Unit,
    onPickSubtitle: () -> Unit
) {
    val player = vm.player
    val state by vm.playerState.collectAsStateWithLifecycle()
    val queue by vm.queueState.collectAsStateWithLifecycle()
    val settings by vm.userSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
    }
    val pipHelper = remember { PipHelper(context.applicationContext, com.excavplayer.core.logging.AndroidAppLogger()) }

    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var scrubState by remember { mutableStateOf<ScrubState?>(null) }
    var activeSheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }
    var wasPlayingBeforeSettings by remember { mutableStateOf(false) }
    var isLocked by rememberSaveable { mutableStateOf(false) }
    var keepAudioOnBackground by rememberSaveable { mutableStateOf(false) }

    // Resize Mode (Fit -> Fill -> Zoom) initialized from user settings
    var resizeMode by rememberSaveable {
        mutableIntStateOf(
            when (settings.defaultMediaFit) {
                "Stretch / Fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                "Crop / Zoom" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )
    }

    // Zoom & Pan state for interactive video scaling
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    // Current Orientation Cycle: 0: Auto (Sensor), 1: Landscape, 2: Portrait, 3: Reverse Landscape
    var orientationIndex by rememberSaveable {
        mutableIntStateOf(
            when (settings.defaultScreenOrientation) {
                "Landscape" -> 1
                "Portrait" -> 2
                "Sensor" -> 0
                else -> 0 // Auto
            }
        )
    }

    // Gesture HUD states
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureHudProgress by remember { mutableFloatStateOf(0f) }
    var gestureHudIcon by remember { mutableStateOf<ImageVector?>(null) }
    var gestureHudIsBoost by remember { mutableStateOf(false) }
    var holdFastForwardActive by remember { mutableStateOf(false) }

    var doubleTapSeekSide by remember { mutableStateOf<DoubleTapSide?>(null) }
    var doubleTapSeekAccumulatedSeconds by remember { mutableIntStateOf(10) }
    var doubleTapBasePositionMs by remember { mutableLongStateOf(0L) }

    var lastDoubleTapSeekTime by remember { mutableLongStateOf(0L) }
    val coroutineScope = rememberCoroutineScope()
    var pendingDoubleTapSeekJob by remember { mutableStateOf<Job?>(null) }
    var activeSurfaceView by remember { mutableStateOf<android.view.SurfaceView?>(null) }
    var activePlayerView by remember { mutableStateOf<PlayerView?>(null) }



    // When returning to video player, reset background audio toggle state so button is OFF
    LaunchedEffect(Unit) {
        keepAudioOnBackground = false
        vm.player.stopBackgroundPlay()
    }

    // Clear gesture HUD automatically
    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1200L)
            gestureHudText = null
            gestureHudIcon = null
            gestureHudProgress = 0f
            gestureHudIsBoost = false
        }
    }

    // Auto-dismiss double tap seek ripple
    LaunchedEffect(doubleTapSeekSide, doubleTapSeekAccumulatedSeconds) {
        if (doubleTapSeekSide != null) {
            delay(650L)
            doubleTapSeekSide = null
        }
    }

    // Auto-fade player controls after 4s of inactivity while playing (resets whenever screen is touched)
    var isUserTouchingScreen by remember { mutableStateOf(false) }
    var isSwipeGestureActive by remember { mutableStateOf(false) }
    var resetControlsTimerKey by remember { mutableIntStateOf(0) }
    val onUserInteraction: () -> Unit = remember { { resetControlsTimerKey++ } }

    LaunchedEffect(controlsVisible, state.playback.isPlaying, activeSheet, isUserTouchingScreen, resetControlsTimerKey) {
        if (controlsVisible && state.playback.isPlaying && activeSheet == null && !isUserTouchingScreen) {
            delay(4000L)
            controlsVisible = false
        }
    }

    val isPip = (activity?.isInPictureInPictureMode == true) || state.isInPictureInPicture

    // Dynamic HDR Window Color Mode:
    // Only switch on ActivityInfo.COLOR_MODE_HDR when HDR Brightness is enabled and the player is in exclusive fullscreen mode
    // (i.e. NOT in multi-window / split-screen, and NOT in PiP).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val isInMultiWindow = activity?.isInMultiWindowMode == true
        val isFullscreen = !isInMultiWindow && !isPip
        val shouldEnableHdr = state.isHdr && isFullscreen && settings.hdrBrightnessEnabled
        val desiredHeadroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && state.isHdr && !shouldEnableHdr) 1.0f else 0.0f
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

        val applyHdrSettings = remember(activity, activeSurfaceView, shouldEnableHdr, desiredHeadroom) {
            {
                val window = activity?.window
                if (window != null) {
                    window.colorMode = if (shouldEnableHdr) {
                        ActivityInfo.COLOR_MODE_HDR
                    } else {
                        ActivityInfo.COLOR_MODE_DEFAULT
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        window.setDesiredHdrHeadroom(desiredHeadroom)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    activeSurfaceView?.setDesiredHdrHeadroom(desiredHeadroom)
                }
            }
        }

        DisposableEffect(applyHdrSettings, lifecycleOwner, activeSurfaceView) {
            applyHdrSettings()

            val lifecycleObserver = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_START ||
                    event == androidx.lifecycle.Lifecycle.Event.ON_RESUME
                ) {
                    applyHdrSettings()
                }
            }
            lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

            val surfaceCallback = object : android.view.SurfaceHolder.Callback {
                override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                    applyHdrSettings()
                }
                override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                override fun surfaceDestroyed(holder: android.view.SurfaceHolder) = Unit
            }
            activeSurfaceView?.holder?.addCallback(surfaceCallback)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                activeSurfaceView?.holder?.removeCallback(surfaceCallback)
                activity?.window?.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    activity?.window?.setDesiredHdrHeadroom(0.0f)
                    activeSurfaceView?.setDesiredHdrHeadroom(0.0f)
                }
            }
        }
    }

    // Dolby Vision Profile 5 Unsupported Device Notification Toast
    LaunchedEffect(state.isUnsupportedDolbyVisionProfile5) {
        if (state.isUnsupportedDolbyVisionProfile5) {
            android.widget.Toast.makeText(
                context,
                "Dolby Vision Profile 5: Device lacks Dolby Vision hardware licensing. Colors may appear tinted.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    // Set initial screen orientation based on user settings
    LaunchedEffect(Unit) {
        val initialOrientation = when (settings.defaultScreenOrientation) {
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "Sensor" -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
        if (!isPip) {
            activity?.requestedOrientation = initialOrientation
        }
    }

    // Reset orientation lock while in PiP so the system PiP window is not clipped or constrained
    LaunchedEffect(isPip) {
        if (isPip) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            val targetOrientation = when (settings.defaultScreenOrientation) {
                "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                "Sensor" -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            }
            activity?.requestedOrientation = targetOrientation
        }
    }

    // Hide system status & navigation bars for immersive video playback, restore on disposal
    DisposableEffect(activity) {
        val window = activity?.window
        val insetsController = if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView)
        } else null

        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            if (!keepAudioOnBackground && !state.isBackgroundAudio) {
                vm.player.stop()
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val surf = activeSurfaceView?.holder?.surface
                    if (surf != null && surf.isValid) {
                        surf.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    // Handle Back Navigation
    BackHandler {
        if (activeSheet != null) {
            activeSheet = null
        } else if (zoomScale > 1.05f) {
            zoomScale = 1f
            panOffset = Offset.Zero
        } else if (isLocked) {
            isLocked = false
        } else {
            if (!keepAudioOnBackground && !state.isBackgroundAudio) {
                vm.player.pause()
            }
            onClose()
        }
    }

    // Function to cycle screen orientation
    val cycleOrientation: () -> Unit = {
        orientationIndex = (orientationIndex + 1) % 4
        val newOrientation = when (orientationIndex) {
            0 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
        activity?.requestedOrientation = newOrientation
    }

    // Function to cycle aspect ratio / fullscreen mode
    val cycleResizeMode: () -> Unit = {
        resizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        val label = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> "Fit to Screen"
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch / Fill"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Crop / Zoom"
            else -> "Fit to Screen"
        }
        gestureHudText = label
        gestureHudIcon = Icons.Default.AspectRatio
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val anyPressed = event.changes.any { it.pressed }
                        isUserTouchingScreen = anyPressed
                        resetControlsTimerKey++
                    }
                }
            }
            .pointerInput(isLocked, isPip, activeSheet) {
                if (!isLocked && !isPip && activeSheet == null) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newZoom = (zoomScale * zoom).coerceIn(1f, 4.5f)
                        zoomScale = newZoom
                        if (newZoom > 1f) {
                            val maxPanX = (size.width * (newZoom - 1f)) / 2f
                            val maxPanY = (size.height * (newZoom - 1f)) / 2f
                            panOffset = Offset(
                                rubberClamp(panOffset.x + pan.x, maxPanX),
                                rubberClamp(panOffset.y + pan.y, maxPanY)
                            )
                        } else {
                            panOffset = Offset.Zero
                        }
                    }
                }
            }
            .pointerInput(isLocked, zoomScale, isPip, activeSheet, settings.seekDurationSeconds, settings.holdToFastForwardSpeed) {
                if (!isLocked && !isPip && activeSheet == null) {
                    val holdSpeed = settings.holdToFastForwardSpeed
                    detectTapGestures(
                        onPress = {
                            if (holdSpeed > 0 && zoomScale <= 1.05f) {
                                val releasedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    tryAwaitRelease()
                                } != null
                                if (!releasedEarly) {
                                    val previousSpeed = player.state.value.playback.playbackSpeed
                                    holdFastForwardActive = true
                                    isUserTouchingScreen = true
                                    player.setPlaybackSpeed(holdSpeed.toFloat())
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        player.setPlaybackSpeed(previousSpeed)
                                        holdFastForwardActive = false
                                        isUserTouchingScreen = false
                                    }
                                }
                            }
                        },
                        onLongPress = if (holdSpeed > 0 && zoomScale <= 1.05f) {
                            { /* Handled via onPress for press-and-release lifecycle */ }
                        } else null,
                        onTap = {
                            controlsVisible = !controlsVisible
                            if (controlsVisible) {
                                onUserInteraction()
                            }
                        },
                        onDoubleTap = { offset ->
                            onUserInteraction()
                            if (zoomScale > 1.05f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                                gestureHudText = "Zoom 100%"
                                gestureHudIcon = Icons.Default.ZoomOut
                                return@detectTapGestures
                            }
                            val width = size.width
                            val now = android.os.SystemClock.uptimeMillis()
                            val seekStep = settings.seekDurationSeconds
                            val seekStepMs = settings.seekDurationMs
                            when {
                                offset.x < width * 0.35f -> {
                                    val isContinuing = doubleTapSeekSide == DoubleTapSide.LEFT && now - lastDoubleTapSeekTime < 750
                                    if (isContinuing) {
                                        doubleTapSeekAccumulatedSeconds += seekStep
                                    } else {
                                        doubleTapBasePositionMs = player.playbackPosition.value.currentPositionMs
                                        doubleTapSeekAccumulatedSeconds = seekStep
                                    }
                                    lastDoubleTapSeekTime = now
                                    doubleTapSeekSide = DoubleTapSide.LEFT
                                    val targetMs = (doubleTapBasePositionMs - doubleTapSeekAccumulatedSeconds * 1000L).coerceAtLeast(0L)
                                    pendingDoubleTapSeekJob?.cancel()
                                    vm.player.seekTo(targetMs)
                                }
                                offset.x > width * 0.65f -> {
                                    val isContinuing = doubleTapSeekSide == DoubleTapSide.RIGHT && now - lastDoubleTapSeekTime < 750
                                    if (isContinuing) {
                                        doubleTapSeekAccumulatedSeconds += seekStep
                                    } else {
                                        doubleTapBasePositionMs = player.playbackPosition.value.currentPositionMs
                                        doubleTapSeekAccumulatedSeconds = seekStep
                                    }
                                    lastDoubleTapSeekTime = now
                                    doubleTapSeekSide = DoubleTapSide.RIGHT
                                    val targetMs = doubleTapBasePositionMs + doubleTapSeekAccumulatedSeconds * 1000L
                                    pendingDoubleTapSeekJob?.cancel()
                                    vm.player.seekTo(targetMs)
                                }
                                else -> {
                                    pendingDoubleTapSeekJob?.cancel()
                                    if (state.playback.isPlaying) {
                                        vm.player.pause()
                                    } else {
                                        vm.player.resume()
                                    }
                                }
                            }
                        }
                    )
                } else if (!isPip && activeSheet != null) {
                    detectTapGestures(onTap = {
                        onUserInteraction()
                        activeSheet = null
                    })
                } else if (!isPip) {
                    detectTapGestures(onTap = {
                        controlsVisible = !controlsVisible
                        if (controlsVisible) {
                            onUserInteraction()
                        }
                    })
                }
            }
            .pointerInput(isLocked, settings, zoomScale, isPip, activeSheet) {
                if (!isLocked && !isPip && zoomScale <= 1.05f && activeSheet == null) {
                    var dragMode = DragClassifierMode.NONE
                    var isDragEligible = false
                    var startTouch = Offset.Zero
                    var originPositionMs = 0L
                    var currentDurationMs = 0L
                    var totalDragDelta = Offset.Zero
                    var currentEffectiveVol = 1.0f

                    try {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                pendingDoubleTapSeekJob?.cancel()
                                // Ignore touches in top 20% (status bar pull-down zone) and bottom 18% (nav bar zone)
                                val safeTop = size.height * 0.20f
                                val safeBottom = size.height * 0.82f
                                val safeLeft = size.width * 0.08f
                                val safeRight = size.width * 0.92f
                                isDragEligible = startOffset.y in safeTop..safeBottom && startOffset.x in safeLeft..safeRight
                                if (!isDragEligible) return@detectDragGestures

                                dragMode = DragClassifierMode.NONE
                                startTouch = startOffset
                                totalDragDelta = Offset.Zero
                                val pos = player.playbackPosition.value
                                originPositionMs = ScrubMath.scrubOrigin(scrubState?.targetMs, pos.currentPositionMs)
                                currentDurationMs = pos.durationMs.coerceAtLeast(0L)

                                audioManager?.let { am ->
                                    val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val curDeviceVol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                                    val playerVol = state.playback.volume
                                    currentEffectiveVol = if (playerVol > 1.0f) {
                                        playerVol.coerceIn(1.0f, 2.0f)
                                    } else {
                                        (curDeviceVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                                    }
                                }
                            },
                            onDragEnd = {
                                if (dragMode == DragClassifierMode.HORIZONTAL_SEEK) {
                                    scrubState?.let { s ->
                                        player.seekTo(s.targetMs)
                                    }
                                    scrubState = null
                                }
                                dragMode = DragClassifierMode.NONE
                                isDragEligible = false
                                isSwipeGestureActive = false
                                gestureHudText = null
                                gestureHudIcon = null
                                gestureHudProgress = 0f
                                gestureHudIsBoost = false
                                onUserInteraction()
                            },
                            onDragCancel = {
                                if (dragMode == DragClassifierMode.HORIZONTAL_SEEK) {
                                    scrubState = null
                                }
                                dragMode = DragClassifierMode.NONE
                                isDragEligible = false
                                isSwipeGestureActive = false
                                gestureHudText = null
                                gestureHudIcon = null
                                gestureHudProgress = 0f
                                gestureHudIsBoost = false
                            },
                            onDrag = { change, dragAmount ->
                                if (!isDragEligible) return@detectDragGestures

                                totalDragDelta += dragAmount

                                // Classify once after touch-slop (~14dp)
                                if (dragMode == DragClassifierMode.NONE) {
                                    val slopPx = 14.dp.toPx()
                                    if (totalDragDelta.getDistance() >= slopPx) {
                                        if (Math.abs(totalDragDelta.x) > Math.abs(totalDragDelta.y)) {
                                            if (currentDurationMs > 0L) {
                                                dragMode = DragClassifierMode.HORIZONTAL_SEEK
                                                isSwipeGestureActive = true
                                                controlsVisible = true
                                            }
                                        } else {
                                            dragMode = DragClassifierMode.VERTICAL
                                            val isLeft = startTouch.x < size.width / 2
                                            isSwipeGestureActive = (isLeft && settings.brightnessGestureEnabled) ||
                                                (!isLeft && settings.volumeGestureEnabled)
                                        }
                                    } else {
                                        return@detectDragGestures
                                    }
                                }

                                change.consume()

                                if (dragMode == DragClassifierMode.HORIZONTAL_SEEK) {
                                    controlsVisible = true
                                    // Medium sensitivity: drag fraction of screen width → target
                                    val deltaX = change.position.x - startTouch.x
                                    val targetMs = ScrubMath.targetFromSwipe(
                                        originPositionMs = originPositionMs,
                                        dragFraction = deltaX / size.width,
                                        durationMs = currentDurationMs
                                    )

                                    scrubState = ScrubState(targetMs, ScrubSource.SWIPE)
                                    // Do not set gestureHudText for seek so middle box does not show
                                } else if (dragMode == DragClassifierMode.VERTICAL) {
                                    val isLeft = startTouch.x < size.width / 2
                                    if (isLeft && settings.brightnessGestureEnabled) {
                                        val currentBrightness = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
                                        val newBrightness = (currentBrightness - (dragAmount.y / size.height) * 1.5f).coerceIn(0.01f, 1f)
                                        activity?.window?.attributes = activity.window.attributes.apply { screenBrightness = newBrightness }
                                        gestureHudText = "Brightness ${(newBrightness * 100).toInt()}%"
                                        gestureHudProgress = newBrightness
                                        gestureHudIsBoost = false
                                        gestureHudIcon = Icons.Default.WbSunny
                                    } else if (!isLeft && settings.volumeGestureEnabled) {
                                        audioManager?.let { am ->
                                            val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                            val delta = -(dragAmount.y / (size.height * 0.75f)) * 1.25f
                                            currentEffectiveVol = (currentEffectiveVol + delta).coerceIn(0f, 2.0f)

                                            if (currentEffectiveVol <= 1.0f) {
                                                if (state.playback.volume > 1.0f) {
                                                    player.setVolume(1.0f)
                                                }
                                                val targetDeviceVol = (currentEffectiveVol * maxVol).roundToInt().coerceIn(0, maxVol)
                                                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetDeviceVol, 0)
                                                val volPercent = (currentEffectiveVol * 100f).roundToInt()
                                                gestureHudText = "Volume $volPercent%"
                                                gestureHudProgress = currentEffectiveVol
                                                gestureHudIsBoost = false
                                                gestureHudIcon = if (targetDeviceVol == 0) {
                                                    Icons.AutoMirrored.Filled.VolumeOff
                                                } else {
                                                    Icons.AutoMirrored.Filled.VolumeUp
                                                }
                                            } else {
                                                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, maxVol, 0)
                                                player.setVolume(currentEffectiveVol)
                                                val volPercent = (currentEffectiveVol * 100f).roundToInt()
                                                gestureHudText = "Volume $volPercent% (Boost)"
                                                gestureHudProgress = (currentEffectiveVol - 1.0f).coerceIn(0f, 1f)
                                                gestureHudIsBoost = true
                                                gestureHudIcon = Icons.AutoMirrored.Filled.VolumeUp
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    } finally {
                        isSwipeGestureActive = false
                    }
                }
            }
    ) {
        // Split-screen responsive scale indicators
        val isVeryCompact = maxHeight < 260.dp || maxWidth < 320.dp
        val isCompact = maxHeight < 360.dp || maxWidth < 440.dp
        val splitScale = (minOf(maxWidth / 640.dp, maxHeight / 360.dp)).coerceIn(0.55f, 1.0f)

        // Video Surface with Pinch-to-Zoom and Pan transformations
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    activePlayerView = this
                    this.player = vm.player.sessionPlayer()
                    useController = false
                    keepScreenOn = state.playback.isPlaying
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    this.resizeMode = if (isPip) AspectRatioFrameLayout.RESIZE_MODE_FIT else resizeMode
                }
            },
            update = { playerView ->
                activePlayerView = playerView
                val currentVidId = state.currentVideo?.id
                playerView.keepScreenOn = state.playback.isPlaying
                playerView.resizeMode = if (isPip) AspectRatioFrameLayout.RESIZE_MODE_FIT else resizeMode
                activeSurfaceView = playerView.videoSurfaceView as? android.view.SurfaceView

                // Display Refresh Rate Optimization (Judder-Free Playback)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        val surfaceView = playerView.videoSurfaceView as? android.view.SurfaceView
                        activeSurfaceView = surfaceView
                        val surface = surfaceView?.holder?.surface
                        if (surface != null && surface.isValid) {
                            val fps = (vm.player.sessionPlayer() as? ExoPlayer)?.videoFormat?.frameRate ?: 0f
                            if (settings.matchDisplayRefreshRate && fps > 1.0f) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    surface.setFrameRate(
                                        fps,
                                        android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                                        android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                                    )
                                } else {
                                    surface.setFrameRate(
                                        fps,
                                        android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                                    )
                                }
                            } else {
                                surface.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                            }
                        }
                    } catch (_: Throwable) {
                        // Ignore surface setFrameRate failures on unsupported devices/displays
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = if (isPip) 1f else zoomScale
                    scaleX = s
                    scaleY = s
                    translationX = if (isPip) 0f else panOffset.x
                    translationY = if (isPip) 0f else panOffset.y
                }
        )

        // Double-Tap Quick Seek Visual Indicator (text + chevrons only, no background pill)
        val seekChevronSize = if (isVeryCompact) 18.dp else if (isCompact) 22.dp else 28.dp
        val seekFontSize = if (isVeryCompact) 10.sp else if (isCompact) 12.sp else 14.sp
        val seekPaddingH = if (isVeryCompact) 16.dp else if (isCompact) 28.dp else 44.dp
        val reducedMotion = rememberSystemReducedMotion()

        key(doubleTapSeekSide) {
            AnimatedVisibility(
                visible = doubleTapSeekSide != null,
                enter = if (reducedMotion) EnterTransition.None else (fadeIn(tween(140, easing = ExcavEaseOut)) + scaleIn(initialScale = 0.92f, animationSpec = tween(140, easing = ExcavEaseOut))),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(140, easing = ExcavEaseOut)),
                modifier = Modifier
                    .align(if (doubleTapSeekSide == DoubleTapSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = seekPaddingH)
            ) {
                doubleTapSeekSide?.let { side ->
                    val isLeft = side == DoubleTapSide.LEFT
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy((-6).dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val chevron = if (isLeft) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward
                            Icon(
                                imageVector = chevron,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(seekChevronSize)
                            )
                            Icon(
                                imageVector = chevron,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(seekChevronSize)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (isLeft) R.string.seek_seconds_backward else R.string.seek_seconds_forward,
                                doubleTapSeekAccumulatedSeconds
                            ),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = seekFontSize
                            )
                        )
                    }
                }
            }
        }

        // Gesture HUD Overlay - frosted glass box with spring animation for volume and brightness gestures
        val hudIconSize = if (isVeryCompact) 20.dp else if (isCompact) 26.dp else 32.dp
        val hudFontSize = if (isVeryCompact) 11.sp else if (isCompact) 13.sp else 15.sp
        val hudPadH = if (isVeryCompact) 14.dp else 24.dp
        val hudPadV = if (isVeryCompact) 10.dp else 20.dp
        val hudProgWidth = if (isVeryCompact) 75.dp else if (isCompact) 95.dp else 120.dp

        AnimatedVisibility(
            visible = gestureHudText != null && !holdFastForwardActive,
            enter = if (reducedMotion) EnterTransition.None else (scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(120))),
            exit = ExitTransition.None,
            modifier = Modifier.align(Alignment.Center)
        ) {

            Box(
                modifier = Modifier
                    .playerGlass(RoundedCornerShape(24.dp))
                    .padding(horizontal = hudPadH, vertical = hudPadV),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    gestureHudIcon?.let { icon ->
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (gestureHudIsBoost) ExcavPalette.Yellow else ExcavPalette.Blue,
                            modifier = Modifier.size(hudIconSize)
                        )
                        Spacer(Modifier.height(if (isVeryCompact) 4.dp else 8.dp))
                    }
                    Text(
                        text = gestureHudText.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = hudFontSize)
                    )
                    if (gestureHudProgress > 0f) {
                        Spacer(Modifier.height(if (isVeryCompact) 6.dp else 10.dp))
                        LinearProgressIndicator(
                            progress = { gestureHudProgress },
                            modifier = Modifier
                                .width(hudProgWidth)
                                .height(4.dp)
                                .clip(ExcavShapes.Pill),
                            color = if (gestureHudIsBoost) ExcavPalette.Yellow else ExcavPalette.Blue,
                            trackColor = Color.White.copy(alpha = 0.25f)
                        )
                    }
                }
            }
        }

        // Hold-to-fast-forward Center HUD Box (matching brightness & volume swipe box)
        AnimatedVisibility(
            visible = holdFastForwardActive && settings.holdToFastForwardSpeed > 0,
            enter = if (reducedMotion) EnterTransition.None else (scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(120))),
            exit = ExitTransition.None,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .playerGlass(RoundedCornerShape(24.dp))
                    .padding(horizontal = hudPadH, vertical = hudPadV),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.FastForward,
                        contentDescription = null,
                        tint = ExcavPalette.Blue,
                        modifier = Modifier.size(hudIconSize)
                    )
                    Spacer(Modifier.height(if (isVeryCompact) 4.dp else 8.dp))
                    Text(
                        text = "${settings.holdToFastForwardSpeed}x speed",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = hudFontSize
                        )
                    )
                }
            }
        }

        // Skip Intro / Outro / Recap Floating Pill (isolated state read)
        val pillBottomPad = when {
            isVeryCompact -> 82.dp
            isCompact -> 112.dp
            else -> 142.dp
        }
        val pillEndPad = when {
            isVeryCompact -> 10.dp
            isCompact -> 16.dp
            else -> 24.dp
        }

        var dismissedOutroIds by remember(state.currentVideo?.id) { mutableStateOf<Set<String>>(emptySet()) }

        FloatingSkipChapterPill(
            chapters = state.chapters,
            playbackPositionFlow = vm.player.playbackPosition,
            currentVideoId = state.currentVideo?.id,
            dismissedOutroIds = dismissedOutroIds,
            onOutroDismissed = { outroId -> dismissedOutroIds = dismissedOutroIds + outroId },
            onOutroReset = { outroId -> dismissedOutroIds = dismissedOutroIds - outroId },
            isCompact = isCompact || isVeryCompact,
            onSeekTo = { vm.player.seekTo(it) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = pillBottomPad, end = pillEndPad)
        )

        // Floating Next Episode Pill (isolated state read)
        FloatingNextEpisodePill(
            chapters = state.chapters,
            playbackStatus = state.playback.playbackStatus,
            playbackPositionFlow = vm.player.playbackPosition,
            queue = queue,
            dismissedOutroIds = dismissedOutroIds,
            isVeryCompact = isVeryCompact,
            isCompact = isCompact,
            onPlayNext = { index -> vm.playQueueItem(index) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        )

        // Error Overlay
        state.error?.let { error ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .padding(horizontal = 24.dp)
                        .playerGlass(
                            shape = RoundedCornerShape(26.dp),
                            fallbackBg = Color(0xF21C1C1E)
                        )
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
                        .padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(ExcavPalette.Error.copy(alpha = 0.14f))
                            .border(0.75.dp, ExcavPalette.Error.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SfIcons.Warning,
                            contentDescription = null,
                            tint = ExcavPalette.Error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Playback Error",
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error.message,
                        color = ExcavPalette.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (error.isRecoverable && state.currentVideo != null) {
                            LiquidGlassButton(
                                onClick = {
                                    state.currentVideo?.let { vid ->
                                        vm.player.playNow(vid)
                                    }
                                },
                                isPrimary = true,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.retry),
                                    color = ExcavPalette.Text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        LiquidGlassButton(
                            onClick = onClose,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.close),
                                color = ExcavPalette.Text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Locked HUD Button (matches bottom-left lock button position)
        if (isLocked && !isPip) {
            val lockBtnSize = ((if (isVeryCompact) 28.dp else if (isCompact) 34.dp else 42.dp) * splitScale).coerceIn(22.dp, 42.dp)
            val lockIconSize = (lockBtnSize * 0.52f).coerceIn(12.dp, 22.dp)
            val lockPadH = ((if (isVeryCompact) 8.dp else 16.dp) * splitScale).coerceIn(4.dp, 16.dp)
            val lockPadV = ((if (isVeryCompact) 4.dp else 10.dp) * splitScale).coerceIn(2.dp, 10.dp)

            AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = lockPadH, vertical = lockPadV),
                enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(durationMillis = 90, easing = ExcavEaseOut)),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(durationMillis = 160, easing = ExcavEaseOut))
            ) {
                CompositionLocalProvider(
                    LocalRippleConfiguration provides null,
                    LocalMinimumInteractiveComponentSize provides Dp.Unspecified
                ) {
                    IconButton(
                        onClick = {
                            onUserInteraction()
                            isLocked = false
                        },
                        modifier = Modifier
                            .size(lockBtnSize)
                            .playerGlass(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockOpen,
                            contentDescription = stringResource(R.string.cd_unlock),
                            tint = ExcavPalette.Blue,
                            modifier = Modifier.size(lockIconSize)
                        )
                    }
                }
            }
        } else if (!isPip) {
            // Main Controls Overlay
            AnimatedVisibility(
                visible = controlsVisible,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(durationMillis = 90, easing = ExcavEaseOut)),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(durationMillis = 160, easing = ExcavEaseOut))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                ) {
                    PlayerControlsOverlay(
                        state = state,
                        player = vm.player,
                        isVeryCompact = isVeryCompact,
                        isCompact = isCompact,
                        splitScale = splitScale,
                        isSheetOpen = activeSheet != null,
                        isSwipeGestureActive = isSwipeGestureActive || holdFastForwardActive,
                        onClose = {
                            if (!keepAudioOnBackground && !state.isBackgroundAudio) {
                                vm.player.pause()
                            }
                            onClose()
                        },
                        onOpenSheet = { sheet ->
                            onUserInteraction()
                            if (sheet == PlayerSheet.EQUALIZER || sheet == PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                                if (activeSheet != PlayerSheet.EQUALIZER && activeSheet != PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                                    wasPlayingBeforeSettings = state.playback.isPlaying
                                    if (state.playback.isPlaying) {
                                        vm.player.pause()
                                    }
                                }
                            }
                            activeSheet = sheet
                        },
                        onLock = {
                            onUserInteraction()
                            isLocked = true
                        },
                        onPip = {
                            onUserInteraction()
                            val currentActivity = activity ?: context.findActivity()
                            if (currentActivity != null) {
                                controlsVisible = false
                                activeSheet = null
                                val targetView = activeSurfaceView ?: activePlayerView
                                val entered = pipHelper.enterPictureInPicture(
                                    currentActivity,
                                    state.currentVideo,
                                    state.playback.isPlaying,
                                    sourceView = targetView
                                )
                                if (entered) {
                                    vm.player.markInPictureInPicture(true)
                                } else {
                                    controlsVisible = true
                                }
                            }
                        },
                        onCycleOrientation = {
                            onUserInteraction()
                            cycleOrientation()
                        },
                        orientationIndex = orientationIndex,
                        onToggleBackgroundAudio = {
                            onUserInteraction()
                            if (state.isBackgroundAudio || keepAudioOnBackground) {
                                keepAudioOnBackground = false
                                vm.player.stopBackgroundPlay()
                                vm.showMessage("Background audio disabled")
                            } else {
                                keepAudioOnBackground = true
                                vm.player.startBackgroundPlay()
                                vm.showMessage("Playing audio in background")
                                onClose()
                            }
                        },
                        isBackgroundAudioActive = state.isBackgroundAudio || keepAudioOnBackground,
                        onToggleDialogueBoost = {
                            onUserInteraction()
                            val next = !settings.dialogueBoostEnabled
                            vm.setDialogueBoost(next)
                            gestureHudProgress = 0f
                            gestureHudText = if (next) "Dialogue Boost: On" else "Dialogue Boost: Off"
                            gestureHudIcon = Icons.Default.RecordVoiceOver
                        },
                        isDialogueBoostActive = settings.dialogueBoostEnabled,
                        onCycleResizeMode = {
                            onUserInteraction()
                            cycleResizeMode()
                        },
                        hasPrevious = queue.currentIndex > 0,
                        onPlayPrevious = {
                            if (activeSheet != null) return@PlayerControlsOverlay
                            onUserInteraction()
                            vm.playQueueItem(queue.currentIndex - 1)
                        },
                        hasNext = queue.currentIndex in 0 until (queue.items.size - 1),
                        onPlayNext = {
                            if (activeSheet != null) return@PlayerControlsOverlay
                            onUserInteraction()
                            vm.playQueueItem(queue.currentIndex + 1)
                        },
                        scrubState = scrubState,
                        onScrubStart = {
                            if (activeSheet != null) return@PlayerControlsOverlay
                            onUserInteraction()
                            val cur = ScrubMath.scrubOrigin(scrubState?.targetMs, vm.player.playbackPosition.value.currentPositionMs)
                            scrubState = ScrubState(cur, ScrubSource.SLIDER)
                        },
                        onScrubChange = { targetMs ->
                            if (activeSheet != null) return@PlayerControlsOverlay
                            onUserInteraction()
                            scrubState = ScrubState(targetMs, ScrubSource.SLIDER)
                        },
                        onScrubEnd = {
                            if (activeSheet != null) return@PlayerControlsOverlay
                            onUserInteraction()
                            scrubState?.let { s ->
                                val pos = vm.player.playbackPosition.value
                                vm.player.seekTo(
                                    ScrubMath.commitTarget(s.targetMs, pos.currentPositionMs, pos.durationMs)
                                )
                            }
                            scrubState = null
                        },
                        onInteraction = onUserInteraction
                    )
                }
            }
        }

        // Active Bottom Sheet with anchor-originating box pop animation
        val currentSheet = activeSheet
        var lastSheet by remember { mutableStateOf<PlayerSheet?>(null) }
        if (currentSheet != null) {
            lastSheet = currentSheet
        }

        AnimatedVisibility(
            visible = activeSheet != null && !isPip,
            enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
            exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing))
        ) {
            lastSheet?.let { sheetType ->
                SheetContainer(
                    sheet = sheetType,
                    state = state,
                    vm = vm,
                    isOpen = activeSheet != null,
                    maxSheetHeight = maxHeight,
                    onChangeSheet = { newSheet ->
                        onUserInteraction()
                        if (newSheet == PlayerSheet.EQUALIZER || newSheet == PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                            if (activeSheet != PlayerSheet.EQUALIZER && activeSheet != PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                                wasPlayingBeforeSettings = state.playback.isPlaying
                                if (state.playback.isPlaying) {
                                    vm.player.pause()
                                }
                            }
                        }
                        activeSheet = newSheet
                    },
                    onDismiss = {
                        onUserInteraction()
                        val closingSheet = activeSheet
                        activeSheet = null
                        if (closingSheet == PlayerSheet.EQUALIZER || closingSheet == PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                            if (wasPlayingBeforeSettings) {
                                vm.player.resume()
                                wasPlayingBeforeSettings = false
                            }
                        }
                    },
                    onPickSubtitle = onPickSubtitle
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerControlsOverlay(
    state: PlayerState,
    player: PlayerController,
    isVeryCompact: Boolean = false,
    isCompact: Boolean = false,
    splitScale: Float = 1f,
    isSheetOpen: Boolean = false,
    isSwipeGestureActive: Boolean = false,
    scrubState: ScrubState? = null,
    onScrubStart: () -> Unit = {},
    onScrubChange: (Long) -> Unit = {},
    onScrubEnd: () -> Unit = {},
    onClose: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    orientationIndex: Int,
    onCycleOrientation: () -> Unit,
    onToggleBackgroundAudio: () -> Unit,
    isBackgroundAudioActive: Boolean,
    onToggleDialogueBoost: () -> Unit,
    isDialogueBoostActive: Boolean,
    onCycleResizeMode: () -> Unit,
    hasPrevious: Boolean,
    onPlayPrevious: () -> Unit,
    hasNext: Boolean,
    onPlayNext: () -> Unit,
    onInteraction: () -> Unit = {}
) {
    // One collected position snapshot for the whole overlay
    val position by player.playbackPosition.collectAsStateWithLifecycle()
    var profile5WarningDismissed by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalRippleConfiguration provides null,
        LocalMinimumInteractiveComponentSize provides Dp.Unspecified
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val minDim = minOf(maxWidth, maxHeight)
            val maxDim = maxOf(maxWidth, maxHeight)
            // Dynamic scale factor derived continuously from screen width and height
            val dynamicScale = ((minDim / 380.dp) * 0.65f + (maxDim / 820.dp) * 0.35f).coerceIn(0.6f, 1.4f) * splitScale

            val topBtnSize = (40.dp * dynamicScale).coerceIn(24.dp, 54.dp)
            val topIconSize = topBtnSize * 0.52f
            val titleFontSize = (15f * dynamicScale).coerceIn(11f, 18f).sp
            val topSpacing = (12.dp * dynamicScale).coerceIn(4.dp, 20.dp)
            val topBtnSpacing = (8.dp * dynamicScale).coerceIn(3.dp, 14.dp)

            val centerPlaySize = (64.dp * dynamicScale).coerceIn(40.dp, 84.dp)
            val centerPlayIconSize = centerPlaySize * 0.55f
            val centerSkipSize = (48.dp * dynamicScale).coerceIn(30.dp, 64.dp)
            val centerSkipIconSize = centerSkipSize * 0.55f
            val centerSpacing = (24.dp * dynamicScale).coerceIn(10.dp, 36.dp)

            val bottomPillBtnSize = (36.dp * dynamicScale).coerceIn(24.dp, 48.dp)
            val bottomPillIconSize = bottomPillBtnSize * 0.55f
            val bottomPillPaddingH = (7.dp * dynamicScale).coerceIn(3.dp, 12.dp)
            val bottomPillPaddingV = (4.dp * dynamicScale).coerceIn(2.dp, 6.dp)
            val bottomPillSpacing = (3.dp * dynamicScale).coerceIn(1.dp, 6.dp)
            val speedTextSize = (12f * dynamicScale).coerceIn(9.5f, 15f).sp
            val speedPaddingH = (10.dp * dynamicScale).coerceIn(4.dp, 14.dp)
            val speedPaddingV = (4.dp * dynamicScale).coerceIn(2.dp, 8.dp)
            val timelineTextSize = (13f * dynamicScale).coerceIn(10f, 16f).sp
            val timelineSpacing = (10.dp * dynamicScale).coerceIn(4.dp, 16.dp)
            val outerPaddingH = (14.dp * dynamicScale).coerceIn(6.dp, 24.dp)
            val outerPaddingV = (10.dp * dynamicScale).coerceIn(4.dp, 18.dp)

            val reducedMotion = rememberSystemReducedMotion()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = outerPaddingH, vertical = outerPaddingV)
            ) {
                // Top Bar: Back button, Marquee Title, Dialogue Booster, Subtitle (CC), Audio Track
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (dynamicScale < 0.75f) 0.dp else 4.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                    modifier = Modifier
                        .size(topBtnSize)
                        .playerGlass(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                        modifier = Modifier.size(topIconSize)
                    )
                }

                Spacer(Modifier.width(topSpacing))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentVideo?.displayName.orEmpty().ifEmpty { "Playing Media" },
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = titleFontSize
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (reducedMotion) Modifier else Modifier.basicMarquee()
                    )
                }



                // Mute Button (toggles audio mute for the current session without pausing/stopping)
                IconButton(
                    onClick = {
                        onInteraction()
                        player.setMuted(!state.isMuted)
                    },
                    modifier = Modifier
                        .size(topBtnSize)
                        .playerGlass(CircleShape)
                ) {
                    Icon(
                        imageVector = if (state.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (state.isMuted) stringResource(R.string.cd_unmute) else stringResource(R.string.cd_mute),
                        tint = if (state.isMuted) Color.White.copy(alpha = 0.7f) else Color.White,
                        modifier = Modifier.size(topIconSize)
                    )
                }

                Spacer(Modifier.width(topBtnSpacing))

                // Subtitle Button (CC)
                val hasSubtitles = state.playback.selectedSubtitleTrackId != null
                IconButton(
                    onClick = {
                        onInteraction()
                        onOpenSheet(PlayerSheet.SUBTITLES)
                    },
                    modifier = Modifier
                        .size(topBtnSize)
                        .playerGlass(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.ClosedCaption,
                        contentDescription = stringResource(R.string.cd_subtitles),
                        tint = if (hasSubtitles) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(topIconSize)
                    )
                }

                Spacer(Modifier.width(topBtnSpacing))

                // Audio Track Button
                IconButton(
                    onClick = {
                        onInteraction()
                        onOpenSheet(PlayerSheet.AUDIO)
                    },
                    modifier = Modifier
                        .size(topBtnSize)
                        .playerGlass(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = stringResource(R.string.audio_tracks),
                        tint = Color.White,
                        modifier = Modifier.size(topIconSize)
                    )
                }

                Spacer(Modifier.width(topBtnSpacing))

                // More Options (Three Dot) Button
                IconButton(
                    onClick = {
                        onInteraction()
                        onOpenSheet(PlayerSheet.MORE_OPTIONS)
                    },
                    modifier = Modifier
                        .size(topBtnSize)
                        .playerGlass(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = Color.White,
                        modifier = Modifier.size(topIconSize)
                    )
                }
            }

            // Dolby Vision Profile 5 Unsupported Licensing Notice
            if (state.isUnsupportedDolbyVisionProfile5 && !profile5WarningDismissed && !state.isInPictureInPicture) {
                Row(
                    modifier = Modifier
                        .padding(top = topBtnSize + 10.dp)
                        .align(Alignment.TopCenter)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xE62A1500))
                        .border(0.75.dp, Color(0xFFFFB74D).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Dolby Vision Profile 5: Device lacks Dolby hardware licensing. Colors may appear tinted.",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        maxLines = 2,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = { profile5WarningDismissed = true },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Center Transport Controls - Vertically and Horizontally Centered in Screen (Separated Buttons)
            val playPauseScale by animateFloatAsState(
                targetValue = if (state.playback.isPlaying) 1f else 0.92f,
                animationSpec = if (reducedMotion) snap() else spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "playPauseScale"
            )

            AnimatedVisibility(
                visible = !isSwipeGestureActive && !isSheetOpen,
                enter = if (reducedMotion) EnterTransition.None else {
                    fadeIn(tween(140, easing = ExcavEaseOut)) + scaleIn(
                        initialScale = 0.92f,
                        animationSpec = tween(140, easing = ExcavEaseOut)
                    )
                },
                exit = if (reducedMotion) ExitTransition.None else {
                    fadeOut(tween(100, easing = ExcavEaseOut)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(100, easing = ExcavEaseOut)
                    )
                },
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(centerSpacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        enabled = hasPrevious && !isSheetOpen,
                        onClick = {
                            if (isSheetOpen) return@IconButton
                            onInteraction()
                            onPlayPrevious()
                        },
                        modifier = Modifier
                            .size(centerSkipSize)
                            .playerGlass(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous Video",
                            tint = if (hasPrevious) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(centerSkipIconSize)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isSheetOpen) return@IconButton
                            onInteraction()
                            if (state.playback.isPlaying) player.pause() else player.resume()
                        },
                        modifier = Modifier
                            .size(centerPlaySize)
                            .playerGlass(CircleShape)
                            .graphicsLayer {
                                scaleX = playPauseScale
                                scaleY = playPauseScale
                            }
                    ) {
                        AnimatedContent(
                            targetState = state.playback.isPlaying,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(tween(160)) + scaleIn(initialScale = 0.82f))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.82f))
                                }
                            },
                            label = "play_pause_icon"
                        ) { isPlaying ->
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = Color.White,
                                modifier = Modifier.size(centerPlayIconSize)
                            )
                        }
                    }

                    IconButton(
                        enabled = hasNext && !isSheetOpen,
                        onClick = {
                            if (isSheetOpen) return@IconButton
                            onInteraction()
                            onPlayNext()
                        },
                        modifier = Modifier
                            .size(centerSkipSize)
                            .playerGlass(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next Video",
                            tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(centerSkipIconSize)
                        )
                    }
                }
            }

            // Bottom Section: Progress Bar / Timeline and Bottom Floating Glass Pills
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                // Seekbar Preview Thumbnail Storyboard Popup
                SeekbarPreviewPopup(
                    scrubState = scrubState,
                    video = state.currentVideo,
                    durationMs = position.durationMs,
                    isVeryCompact = isVeryCompact,
                    isCompact = isCompact,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                // Bottom Progress Bar and Clean Action Buttons (isolated timeline scrubber)
                PlayerTimelineSection(
                    position = position,
                    scrubState = scrubState,
                    onScrubStart = onScrubStart,
                    onScrubChange = onScrubChange,
                    onScrubEnd = onScrubEnd,
                    chapters = state.chapters,
                    timeTextSize = timelineTextSize,
                    onInteraction = onInteraction
                )

                Spacer(Modifier.height(timelineSpacing))

                // Bottom Floating Glass Pills:
                // Left: Screen Lock, Picture-in-Picture, Screen Orientation, Chapters
                // Right: Playback Speed, Background Play Audio, Fullscreen / Aspect Ratio
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Pill
                    Row(
                        modifier = Modifier
                            .playerGlass(RoundedCornerShape(32.dp))
                            .padding(horizontal = bottomPillPaddingH, vertical = bottomPillPaddingV),
                        horizontalArrangement = Arrangement.spacedBy(bottomPillSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Screen Lock
                        IconButton(
                            onClick = {
                                onInteraction()
                                onLock()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(R.string.cd_lock),
                                tint = Color.White,
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }

                        // Picture in Picture
                        IconButton(
                            onClick = {
                                onInteraction()
                                onPip()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureInPictureAlt,
                                contentDescription = "Picture-in-Picture",
                                tint = Color.White,
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }

                        // Screen Orientation Toggle with Animated Icon Transition
                        IconButton(
                            onClick = {
                                onInteraction()
                                onCycleOrientation()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            AnimatedContent(
                                targetState = orientationIndex,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        (fadeIn(animationSpec = tween(160, easing = ExcavEaseOut)) +
                                         scaleIn(initialScale = 0.92f, animationSpec = tween(160, easing = ExcavEaseOut)))
                                        .togetherWith(
                                            fadeOut(animationSpec = tween(140, easing = ExcavEaseOut)) +
                                            scaleOut(targetScale = 0.96f, animationSpec = tween(140, easing = ExcavEaseOut))
                                        )
                                    }
                                },
                                label = "OrientationIconAnimation"
                            ) { targetIndex ->
                                val icon = when (targetIndex) {
                                    0 -> Icons.Default.ScreenRotation
                                    1 -> Icons.Default.StayCurrentLandscape
                                    2 -> Icons.Default.StayCurrentPortrait
                                    3 -> Icons.Default.StayCurrentLandscape
                                    4 -> Icons.Default.ScreenRotation
                                    else -> Icons.Default.ScreenRotation
                                }
                                val desc = when (targetIndex) {
                                    0 -> "Auto Rotate"
                                    1 -> "Landscape"
                                    2 -> "Portrait"
                                    3 -> "Reverse Landscape"
                                    else -> "Auto Rotate"
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = desc,
                                    tint = Color.White,
                                    modifier = Modifier.size(bottomPillIconSize)
                                )
                            }
                        }

                        // Chapters Button
                        val hasChapters = state.chapters.isNotEmpty()
                        IconButton(
                            enabled = hasChapters,
                            onClick = {
                                onInteraction()
                                onOpenSheet(PlayerSheet.CHAPTERS)
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmarks,
                                contentDescription = "Chapters & Timeline",
                                tint = if (hasChapters) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }
                    }

                    // Right Pill: Playback Speed, Background Play Audio, Fullscreen
                    Row(
                        modifier = Modifier
                            .playerGlass(RoundedCornerShape(32.dp))
                            .padding(horizontal = bottomPillPaddingH, vertical = bottomPillPaddingV),
                        horizontalArrangement = Arrangement.spacedBy(bottomPillSpacing),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Dialogue Booster Button (Left side of playback speed)
                        IconButton(
                            onClick = {
                                onInteraction()
                                onToggleDialogueBoost()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = "Dialogue Booster",
                                tint = if (isDialogueBoostActive) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }

                        // Playback Speed Pill Button
                        Box(
                            modifier = Modifier
                                .clickable {
                                    onInteraction()
                                    onOpenSheet(PlayerSheet.SPEED)
                                }
                                .padding(horizontal = speedPaddingH, vertical = speedPaddingV),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${state.playback.playbackSpeed}x",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = speedTextSize
                                )
                            )
                        }

                        // Background Play Audio Toggle
                        IconButton(
                            onClick = {
                                onInteraction()
                                onToggleBackgroundAudio()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = "Background Play Audio",
                                tint = if (isBackgroundAudioActive) Color.White else Color.White.copy(alpha = 0.35f),
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }

                        // Fullscreen / Aspect Ratio Cycle
                        IconButton(
                            onClick = {
                                onInteraction()
                                onCycleResizeMode()
                            },
                            modifier = Modifier.size(bottomPillBtnSize)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AspectRatio,
                                contentDescription = "Fullscreen & Aspect Ratio",
                                tint = Color.White,
                                modifier = Modifier.size(bottomPillIconSize)
                            )
                        }
                    }
                }
            }
        }
    }
}
}

// -----------------------------------------------------------------------------------------
// Bottom Sheet Containers
// -----------------------------------------------------------------------------------------
private fun getSheetTransformOrigin(sheet: PlayerSheet?): TransformOrigin {
    return when (sheet) {
        PlayerSheet.MORE_OPTIONS,
        PlayerSheet.EQUALIZER,
        PlayerSheet.SUBTITLE_CUSTOMIZATION -> TransformOrigin(0.95f, 0.0f)
        PlayerSheet.AUDIO -> TransformOrigin(0.80f, 0.0f)
        PlayerSheet.SUBTITLES -> TransformOrigin(0.68f, 0.0f)
        PlayerSheet.SPEED -> TransformOrigin(0.82f, 1.0f)
        PlayerSheet.CHAPTERS -> TransformOrigin(0.15f, 1.0f)
        null -> TransformOrigin(0.5f, 0.5f)
    }
}

@Composable
private fun SheetContainer(
    sheet: PlayerSheet,
    state: PlayerState,
    vm: ExcavViewModel,
    isOpen: Boolean = true,
    maxSheetHeight: androidx.compose.ui.unit.Dp = 420.dp,
    onChangeSheet: (PlayerSheet) -> Unit = {},
    onDismiss: () -> Unit,
    onPickSubtitle: () -> Unit
) {
    val settings by vm.userSettings.collectAsStateWithLifecycle()

    // Alignment and padding matching trigger button locations:
    // Subtitles, Audio, More Options, Equalizer, Subtitle Customization -> Top bar on right (Alignment.TopEnd)
    // Speed -> Bottom bar on right (Alignment.BottomEnd)
    // Chapters -> Bottom bar on left (Alignment.BottomStart)
    val alignment = when (sheet) {
        PlayerSheet.SUBTITLES, PlayerSheet.AUDIO, PlayerSheet.MORE_OPTIONS,
        PlayerSheet.EQUALIZER, PlayerSheet.SUBTITLE_CUSTOMIZATION -> Alignment.TopEnd
        PlayerSheet.SPEED -> Alignment.BottomEnd
        PlayerSheet.CHAPTERS -> Alignment.BottomStart
    }

    val containerPadding = when (sheet) {
        PlayerSheet.SUBTITLES, PlayerSheet.AUDIO, PlayerSheet.MORE_OPTIONS,
        PlayerSheet.EQUALIZER, PlayerSheet.SUBTITLE_CUSTOMIZATION -> PaddingValues(top = 56.dp, end = 16.dp, bottom = 16.dp, start = 16.dp)
        PlayerSheet.SPEED -> PaddingValues(bottom = 76.dp, end = 16.dp, top = 16.dp, start = 16.dp)
        PlayerSheet.CHAPTERS -> PaddingValues(bottom = 76.dp, start = 16.dp, top = 16.dp, end = 16.dp)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(containerPadding),
        contentAlignment = alignment
    ) {
        val reducedMotion = rememberSystemReducedMotion()
        AnimatedVisibility(
            visible = isOpen,
            enter = if (reducedMotion) {
                EnterTransition.None
            } else {
                scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = getSheetTransformOrigin(sheet),
                    animationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeIn(animationSpec = tween(durationMillis = 140, easing = ExcavEaseOut))
            },
            exit = if (reducedMotion) {
                ExitTransition.None
            } else {
                scaleOut(
                    targetScale = 0.96f,
                    transformOrigin = getSheetTransformOrigin(sheet),
                    animationSpec = tween(durationMillis = 140, easing = ExcavEaseOut)
                ) + fadeOut(animationSpec = tween(durationMillis = 120, easing = ExcavEaseOut))
            }
        ) {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = false
                    ) {}
                    .widthIn(
                        min = 280.dp,
                        max = when (sheet) {
                            PlayerSheet.SUBTITLES -> 400.dp
                            PlayerSheet.CHAPTERS -> 380.dp
                            PlayerSheet.AUDIO -> 340.dp
                            PlayerSheet.SPEED -> 320.dp
                            PlayerSheet.MORE_OPTIONS -> 300.dp
                            PlayerSheet.EQUALIZER -> 400.dp
                            PlayerSheet.SUBTITLE_CUSTOMIZATION -> 380.dp
                        }
                    )
                    .heightIn(max = (maxSheetHeight * 0.88f).coerceAtLeast(200.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .playerGlass(
                        shape = RoundedCornerShape(22.dp),
                        fallbackBg = Color(0xF21C1C1E)
                    )
            ) {
                AnimatedContent(
                    targetState = sheet,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if (targetState == PlayerSheet.EQUALIZER || targetState == PlayerSheet.SUBTITLE_CUSTOMIZATION) {
                            (slideInHorizontally { it / 3 } + fadeIn(animationSpec = tween(180)))
                                .togetherWith(slideOutHorizontally { -it / 3 } + fadeOut(animationSpec = tween(140)))
                        } else {
                            (slideInHorizontally { -it / 3 } + fadeIn(animationSpec = tween(180)))
                                .togetherWith(slideOutHorizontally { it / 3 } + fadeOut(animationSpec = tween(140)))
                        }
                    },
                    label = "sheetPageTransition"
                ) { currentSheet ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                    ) {
                        when (currentSheet) {
                            PlayerSheet.SUBTITLES -> SubtitleSheet(
                                state = state,
                                player = vm.player,
                                vm = vm,
                                onPickSubtitle = onPickSubtitle,
                                onDismiss = onDismiss
                            )
                            PlayerSheet.AUDIO -> AudioSheet(state, vm.player, onDismiss)
                            PlayerSheet.SPEED -> SpeedSheet(state, vm.player, onDismiss)
                            PlayerSheet.CHAPTERS -> ChaptersSheet(
                                chapters = state.chapters,
                                playbackPositionFlow = vm.player.playbackPosition,
                                onSelectChapter = {
                                    vm.player.seekTo(it.startTimeMs)
                                    onDismiss()
                                },
                                onDismiss = onDismiss
                            )
                            PlayerSheet.MORE_OPTIONS -> MoreOptionsSheet(
                                onOpenEqualizer = { onChangeSheet(PlayerSheet.EQUALIZER) },
                                onOpenSubtitleCustomization = { onChangeSheet(PlayerSheet.SUBTITLE_CUSTOMIZATION) },
                                onDismiss = onDismiss
                            )
                            PlayerSheet.EQUALIZER -> EqualizerSheet(
                                equalizerState = state.equalizerState,
                                vm = vm,
                                onBack = {
                                    onChangeSheet(PlayerSheet.MORE_OPTIONS)
                                },
                                onDismiss = onDismiss
                            )
                            PlayerSheet.SUBTITLE_CUSTOMIZATION -> SubtitleCustomizationSheet(
                                settings = settings,
                                vm = vm,
                                onBack = {
                                    onChangeSheet(PlayerSheet.MORE_OPTIONS)
                                },
                                onDismiss = onDismiss
                            )
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// -----------------------------------------------------------------------------------------
// Chapters & Timeline Sheet
// -----------------------------------------------------------------------------------------
@Composable
private fun ChaptersSheet(
    chapters: List<MediaChapter>,
    playbackPositionFlow: StateFlow<PlaybackPosition>,
    onSelectChapter: (MediaChapter) -> Unit,
    onDismiss: () -> Unit
) {
    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    val currentPositionMs = posState.currentPositionMs

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Chapters & Timeline",
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            ),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (chapters.isEmpty()) {
            Text(
                text = "No chapters detected in this media.",
                color = ExcavPalette.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            chapters.forEach { chapter ->
                val isCurrent = currentPositionMs >= chapter.startTimeMs && currentPositionMs < chapter.endTimeMs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectChapter(chapter) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SleekRadioButton(
                        selected = isCurrent,
                        onClick = { onSelectChapter(chapter) },
                        unselectedBorderColor = Color(0xFF6C6C72)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = chapter.title,
                            color = if (isCurrent) Color.White else ExcavPalette.Text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            )
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${formatDuration(chapter.startTimeMs)} - ${formatDuration(chapter.endTimeMs)}",
                            color = ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp)
                        )
                    }
                    if (isCurrent) {
                        Text(
                            text = "Playing",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------------------
// Subtitles Sheet (Tracks & Online Subtitle Search)
// -----------------------------------------------------------------------------------------
@Composable
private fun SubtitleSheet(
    state: PlayerState,
    player: PlayerController,
    vm: ExcavViewModel,
    onPickSubtitle: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val onlineState by vm.onlineSubtitleState.collectAsStateWithLifecycle()
    val reducedMotion = rememberSystemReducedMotion()

    LaunchedEffect(selectedTab, state.currentVideo?.id) {
        if (selectedTab == 1) {
            state.currentVideo?.let { vm.prepareOnlineSubtitleForVideo(it) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
    ) {
        // Header with Title on left, Tracks / Online Sub toggle pill top-right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Subtitles",
                color = ExcavPalette.Text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                ),
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            Spacer(Modifier.width(8.dp))

            SegmentedAnimatedPillBar(
                options = listOf("Tracks", "Online Sub"),
                selectedIndex = selectedTab,
                onSelectIndex = { selectedTab = it },
                compact = true
            )
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (targetState > initialState) {
                    (slideInHorizontally { it / 4 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally { -it / 4 } + fadeOut(tween(140)))
                } else {
                    (slideInHorizontally { -it / 4 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally { it / 4 } + fadeOut(tween(140)))
                }
            },
            label = "subtitleSheetTab",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) { tabIndex ->
            if (tabIndex == 0) {
                SubtitleTracksTabContent(
                    state = state,
                    player = player,
                    vm = vm,
                    onPickSubtitle = onPickSubtitle
                )
            } else {
                OnlineSubtitleTabContent(
                    state = state,
                    onlineState = onlineState,
                    vm = vm,
                    onDownloadedAndApplied = { selectedTab = 0 }
                )
            }
        }
    }
}

@Composable
private fun SubtitleTracksTabContent(
    state: PlayerState,
    player: PlayerController,
    vm: ExcavViewModel,
    onPickSubtitle: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Subtitle Tracks List
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            // Off option
            SubtitleRadioRow(
                title = "Off",
                isSelected = state.playback.selectedSubtitleTrackId == null,
                onClick = { player.selectSubtitleTrack(null) }
            )

            // Embedded and Loaded Subtitles
            if (state.availableSubtitleTracks.isNotEmpty()) {
                state.availableSubtitleTracks.forEach { track ->
                    val label = track.language?.let { "$it (Embedded)" } ?: track.label
                    SubtitleRadioRow(
                        title = label,
                        isSelected = track.isSelected,
                        onClick = { player.selectSubtitleTrack(track.id) }
                    )
                }
            } else {
                Text(
                    text = "No embedded subtitles found",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }

        // Subtitle Delay Control (Player Seekbar Style, Range: -5.0s .. +5.0s)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = ExcavPalette.Line.copy(alpha = 0.4f), thickness = 0.6.dp)
        Spacer(Modifier.height(10.dp))

        var sliderValue by remember(state.subtitleDelayMs) {
            mutableFloatStateOf((state.subtitleDelayMs / 1000f).coerceIn(-5.0f, 5.0f))
        }
        var isSliding by remember { mutableStateOf(false) }
        var moveCount by remember { mutableIntStateOf(0) }
        var debounceJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val scope = rememberCoroutineScope()

        val currentDelaySec = remember(state.subtitleDelayMs, sliderValue, isSliding) {
            if (isSliding) {
                (sliderValue * 10).roundToInt() / 10.0
            } else {
                (state.subtitleDelayMs / 100.0).roundToInt() / 10.0
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Subtitle Delay",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val delayFormatted = if (currentDelaySec > 0) "+${"%.1f".format(currentDelaySec)}s"
                        else if (currentDelaySec < 0) "${"%.1f".format(currentDelaySec)}s"
                        else "0.0s"

                    Text(
                        text = delayFormatted,
                        color = if (currentDelaySec != 0.0) ExcavPalette.Primary else ExcavPalette.Text,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    )

                    if (state.subtitleDelayMs != 0L || sliderValue != 0f) {
                        Text(
                            text = "Reset",
                            color = ExcavPalette.Primary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    debounceJob?.cancel()
                                    sliderValue = 0f
                                    vm.setSubtitleDelay(0L)
                                }
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            ExcavSleekSlider(
                value = sliderValue,
                onValueChange = { newVal ->
                    sliderValue = newVal
                    moveCount++
                    if (moveCount > 1) {
                        debounceJob?.cancel()
                        debounceJob = scope.launch {
                            delay(500L)
                            val roundedMs = ((newVal * 10).roundToInt() * 100L).coerceIn(-5000L, 5000L)
                            vm.setSubtitleDelay(roundedMs)
                        }
                    }
                },
                onValueChangeStarted = {
                    isSliding = true
                    moveCount = 0
                    debounceJob?.cancel()
                },
                onValueChangeFinished = {
                    if (moveCount <= 1) {
                        debounceJob?.cancel()
                        val roundedMs = ((sliderValue * 10).roundToInt() * 100L).coerceIn(-5000L, 5000L)
                        vm.setSubtitleDelay(roundedMs)
                    }
                    isSliding = false
                    moveCount = 0
                },
                valueRange = -5.0f..5.0f,
                showZeroMarker = false,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "-5s",
                    color = ExcavPalette.TextMuted.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp)
                )
                Text(
                    text = "0s",
                    color = ExcavPalette.TextMuted.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp)
                )
                Text(
                    text = "+5s",
                    color = ExcavPalette.TextMuted.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, ExcavPalette.Line, RoundedCornerShape(10.dp))
                    .clickable {
                        debounceJob?.cancel()
                        val newMs = (state.subtitleDelayMs - 100L).coerceAtLeast(-5000L)
                        sliderValue = (newMs / 1000f).coerceIn(-5.0f, 5.0f)
                        vm.setSubtitleDelay(newMs)
                    },
                color = ExcavPalette.SurfaceCard
            ) {
                Text(
                    text = "-0.1s",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Spacer(Modifier.width(8.dp))

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, ExcavPalette.Line, RoundedCornerShape(12.dp))
                    .clickable(onClick = onPickSubtitle),
                color = ExcavPalette.SurfaceCard
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = ExcavPalette.Text,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Add subtitles",
                        color = ExcavPalette.Text,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, ExcavPalette.Line, RoundedCornerShape(10.dp))
                    .clickable {
                        debounceJob?.cancel()
                        val newMs = (state.subtitleDelayMs + 100L).coerceAtMost(5000L)
                        sliderValue = (newMs / 1000f).coerceIn(-5.0f, 5.0f)
                        vm.setSubtitleDelay(newMs)
                    },
                color = ExcavPalette.SurfaceCard
            ) {
                Text(
                    text = "+0.1s",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun OnlineSubtitleTabContent(
    state: PlayerState,
    onlineState: com.excavplayer.ui.OnlineSubtitleUiState,
    vm: ExcavViewModel,
    onDownloadedAndApplied: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val canSearch = onlineState.query.trim().isNotEmpty() && !onlineState.isSearching
    val canDownload = onlineState.selectedResultId != null && !onlineState.isDownloading && !onlineState.isSearching

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Search Bar + External Right Search Pill Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(ExcavShapes.Pill)
                    .background(ExcavPalette.SurfaceCard)
                    .border(1.dp, ExcavPalette.Line, ExcavShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = ExcavPalette.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (onlineState.query.isEmpty()) {
                        Text(
                            text = "Video title",
                            color = ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val queryFieldState = rememberSyncedTextFieldState(
                        value = onlineState.query,
                        onValueChange = vm::updateOnlineSubtitleQuery
                    )
                    val queryScrollState = rememberScrollState()
                    BasicTextField(
                        state = queryFieldState,
                        modifier = Modifier.fillMaxWidth(),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        scrollState = queryScrollState,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = ExcavPalette.Text,
                            fontSize = 12.5.sp
                        ),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = {
                            if (canSearch) {
                                keyboardController?.hide()
                                vm.searchOnlineSubtitles(state.currentVideo)
                            }
                        }
                    )
                }
                if (onlineState.query.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { vm.clearOnlineSubtitleQuery() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = ExcavPalette.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .clip(ExcavShapes.Pill)
                    .border(
                        width = 1.dp,
                        color = if (canSearch) Color.White else ExcavPalette.Line.copy(alpha = 0.55f),
                        shape = ExcavShapes.Pill
                    )
                    .clickable(enabled = canSearch) {
                        keyboardController?.hide()
                        vm.searchOnlineSubtitles(state.currentVideo)
                    },
                color = if (canSearch) Color.White else Color(0xFF2C2C2E)
            ) {
                Text(
                    text = "Search",
                    color = if (canSearch) Color.Black else ExcavPalette.TextMuted.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }

        // Searched Subtitles Result Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 120.dp, max = 210.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ExcavPalette.SurfaceCard)
                .border(1.dp, ExcavPalette.Line, RoundedCornerShape(14.dp))
        ) {
            when {
                onlineState.results.isNotEmpty() -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            contentPadding = PaddingValues(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(onlineState.results, key = { it.id }) { item ->
                                val isSelected = onlineState.selectedResultId == item.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelected) Color.White.copy(alpha = 0.35f) else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { vm.toggleOnlineSubtitleSelection(item.id) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.title,
                                        color = if (isSelected) Color.White else ExcavPalette.Text,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            fontSize = 12.5.sp
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${item.provider} · ${item.format.uppercase()}",
                                        color = if (isSelected) Color.White.copy(alpha = 0.85f) else ExcavPalette.TextMuted,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        if (onlineState.isSearching) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                RoseThreeLoader(size = 20.dp)
                            }
                        }
                    }
                }
                onlineState.isSearching -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        RoseThreeLoader(size = 28.dp)
                    }
                }
                onlineState.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = onlineState.errorMessage,
                            color = ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                onlineState.hasSearched -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No English subtitles found",
                            color = ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Tap Search to find English subtitles",
                            color = ExcavPalette.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                        )
                    }
                }
            }
        }

        // Bottom-Right Outside Download Pill Button (unclickable until 1 result is selected)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                modifier = Modifier
                    .clip(ExcavShapes.Pill)
                    .border(
                        width = 1.dp,
                        color = if (canDownload) Color.White else ExcavPalette.Line.copy(alpha = 0.45f),
                        shape = ExcavShapes.Pill
                    )
                    .clickable(enabled = canDownload) {
                        vm.downloadSelectedOnlineSubtitle(state.currentVideo) {
                            onDownloadedAndApplied()
                        }
                    },
                color = if (canDownload) Color.White else Color(0xFF2C2C2E)
            ) {
                Text(
                    text = if (onlineState.isDownloading) "Downloading..." else "Download",
                    color = when {
                        canDownload -> Color.Black
                        onlineState.isDownloading -> Color.White
                        else -> ExcavPalette.TextMuted.copy(alpha = 0.45f)
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}



@Composable
private fun SubtitleRadioRow(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SleekRadioButton(
            selected = isSelected,
            onClick = onClick
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = if (isSelected) Color.White else ExcavPalette.Text,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 13.5.sp
            )
        )
    }
}

// -----------------------------------------------------------------------------------------
// Audio Tracks Sheet
// -----------------------------------------------------------------------------------------
@Composable
private fun AudioSheet(
    state: PlayerState,
    player: PlayerController,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Audio Tracks",
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            ),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (state.availableAudioTracks.isNotEmpty()) {
            state.availableAudioTracks.forEach { track ->
                val label = track.label.takeIf { it.isNotBlank() } ?: track.language ?: "Audio Track"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { player.selectAudioTrack(track.id) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SleekRadioButton(
                        selected = track.isSelected,
                        onClick = { player.selectAudioTrack(track.id) }
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = label,
                        color = if (track.isSelected) Color.White else ExcavPalette.Text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (track.isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SleekRadioButton(selected = true, onClick = {})
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Default Audio",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

// -----------------------------------------------------------------------------------------
// Playback Speed Sheet
// -----------------------------------------------------------------------------------------
@Composable
private fun SpeedSheet(
    state: PlayerState,
    player: PlayerController,
    onDismiss: () -> Unit
) {
    val speedOptions = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Playback Speed",
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            ),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        speedOptions.forEach { speed ->
            val isSelected = kotlin.math.abs(state.playback.playbackSpeed - speed) < 0.01f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        player.setPlaybackSpeed(speed)
                        onDismiss()
                    }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SleekRadioButton(
                    selected = isSelected,
                    onClick = {
                        player.setPlaybackSpeed(speed)
                        onDismiss()
                    }
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "${speed}x" + if (speed == 1.0f) " (Normal)" else "",
                    color = if (isSelected) Color.White else ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun FloatingSkipChapterPill(
    chapters: List<MediaChapter>,
    playbackPositionFlow: StateFlow<PlaybackPosition>,
    currentVideoId: String? = null,
    dismissedOutroIds: Set<String> = emptySet(),
    onOutroDismissed: (String) -> Unit = {},
    onOutroReset: (String) -> Unit = {},
    isCompact: Boolean = false,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    val isCurrentVideo = currentVideoId == null || posState.videoId == currentVideoId
    val curPos = posState.currentPositionMs
    val activeChapter = remember(chapters, curPos, isCurrentVideo) {
        if (!isCurrentVideo) null else chapters.find { chapter ->
            val effectiveStart = if (chapter.type == ChapterType.OUTRO && (chapter.endTimeMs - chapter.startTimeMs) > 2_000L) {
                chapter.startTimeMs + 2_000L
            } else {
                chapter.startTimeMs
            }
            curPos >= effectiveStart && curPos < chapter.endTimeMs
        }
    }
    val latestOnOutroDismissed by rememberUpdatedState(onOutroDismissed)
    val latestOnOutroReset by rememberUpdatedState(onOutroReset)
    val isSkippableChapter = activeChapter?.let {
        it.type == ChapterType.INTRO || it.type == ChapterType.OUTRO || it.type == ChapterType.RECAP
    } == true && !(activeChapter?.type == ChapterType.OUTRO && activeChapter.id in dismissedOutroIds)
    val activeChapterId = if (isSkippableChapter) activeChapter?.id else null
    var autoHidden by remember(activeChapterId, currentVideoId) { mutableStateOf(false) }

    LaunchedEffect(chapters, curPos, isCurrentVideo, dismissedOutroIds) {
        if (isCurrentVideo && dismissedOutroIds.isNotEmpty()) {
            chapters.forEach { chapter ->
                if (chapter.type == ChapterType.OUTRO &&
                    chapter.id in dismissedOutroIds &&
                    curPos < chapter.startTimeMs - 1_500L
                ) {
                    latestOnOutroReset(chapter.id)
                }
            }
        }
    }

    LaunchedEffect(activeChapterId, currentVideoId) {
        val currentActive = activeChapter
        if (activeChapterId != null && currentActive != null) {
            autoHidden = false
            kotlinx.coroutines.delay(6_000L)
            autoHidden = true
            if (currentActive.type == ChapterType.OUTRO) {
                latestOnOutroDismissed(activeChapterId)
            }
        } else {
            autoHidden = false
        }
    }

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedVisibility(
        visible = isSkippableChapter && !autoHidden,
        enter = if (reducedMotion) EnterTransition.None else {
            slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(tween(200))
        },
        exit = if (reducedMotion) ExitTransition.None else {
            slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(180)
            ) + fadeOut(tween(150))
        },
        modifier = modifier
    ) {
        activeChapter?.let { chapter ->
            val skipLabel = when (chapter.type) {
                ChapterType.INTRO -> "Skip Intro"
                ChapterType.OUTRO -> "Skip Outro"
                ChapterType.RECAP -> "Skip Recap"
                else -> "Skip Segment"
            }

            Row(
                modifier = Modifier
                    .playerGlass(RoundedCornerShape(32.dp))
                    .clickable {
                        if (chapter.type == ChapterType.OUTRO) {
                            latestOnOutroDismissed(chapter.id)
                        }
                        onSeekTo(chapter.endTimeMs)
                    }
                    .padding(
                        horizontal = if (isCompact) 12.dp else 16.dp,
                        vertical = if (isCompact) 7.dp else 9.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = skipLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (isCompact) 11.5.sp else 13.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun FloatingNextEpisodePill(
    chapters: List<MediaChapter>,
    playbackStatus: PlaybackStatus,
    playbackPositionFlow: StateFlow<PlaybackPosition>,
    queue: com.excavplayer.player.queue.QueueState,
    dismissedOutroIds: Set<String> = emptySet(),
    isVeryCompact: Boolean = false,
    isCompact: Boolean = false,
    onPlayNext: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasNextInQueue = queue.currentIndex in 0 until (queue.items.size - 1)
    if (!hasNextInQueue) return

    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    // The position flow outlives any single video: when the player is reopened
    // on the next video its last value still belongs to the previous one, which
    // is usually sitting at its end. Compare against the queue's current item —
    // that flips the instant the user picks a video, before the new media has
    // even loaded — so the pill never flashes up during a fresh open.
    val currentQueueVideoId = queue.currentItem?.id
    val isCurrentVideoPosition = currentQueueVideoId != null && posState.videoId == currentQueueVideoId
    val curPos = posState.currentPositionMs
    val duration = posState.durationMs
    val remainingMs = duration - curPos
    val isNearEnd = duration > 20_000 && remainingMs in 0L..45_000L
    // ENDED can likewise lag behind a newly started video; require the position
    // to actually sit at the end of this video's media before trusting it.
    val isAtEnd = playbackStatus == PlaybackStatus.ENDED && duration > 20_000 && remainingMs <= 2_000L
    val activeChapter = remember(chapters, curPos) {
        chapters.find { chapter ->
            val effectiveStart = if (chapter.type == ChapterType.OUTRO && (chapter.endTimeMs - chapter.startTimeMs) > 2_000L) {
                chapter.startTimeMs + 2_000L
            } else {
                chapter.startTimeMs
            }
            curPos >= effectiveStart && curPos < chapter.endTimeMs
        }
    }
    val terminalOutro = remember(chapters, duration) {
        chapters.lastOrNull {
            it.type == ChapterType.OUTRO &&
                (duration <= 0L || (duration - it.endTimeMs) <= 120_000L)
        }
    }
    // Only reveal "Up next" after any Skip Outro pill has been clicked or auto-faded
    // (or playback reached ENDED / moved past a non-terminal outro).
    val hasOutroBeenHandled = terminalOutro == null ||
        terminalOutro.id in dismissedOutroIds ||
        isAtEnd ||
        (duration > 0L && terminalOutro.endTimeMs < duration && curPos >= terminalOutro.endTimeMs && remainingMs in 0L..45_000L)

    // An outro/credits segment in the middle of a movie or multi-episode file does not mean the video is ending
    val isTerminalOutro = activeChapter?.type == ChapterType.OUTRO &&
        duration > 20_000L &&
        (duration - activeChapter.endTimeMs) <= 120_000L
    val isSkippableActive = activeChapter?.type == ChapterType.INTRO ||
        activeChapter?.type == ChapterType.RECAP
    val isVisible = isCurrentVideoPosition && hasOutroBeenHandled && (isNearEnd || isAtEnd || isTerminalOutro)

    val normalPad = when {
        isVeryCompact -> 82.dp
        isCompact -> 112.dp
        else -> 142.dp
    }
    val outroPad = when {
        isVeryCompact -> 118.dp
        isCompact -> 152.dp
        else -> 188.dp
    }
    val endPad = when {
        isVeryCompact -> 10.dp
        isCompact -> 16.dp
        else -> 24.dp
    }

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedVisibility(
        visible = isVisible,
        enter = if (reducedMotion) EnterTransition.None else {
            slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(tween(200))
        },
        exit = if (reducedMotion) ExitTransition.None else {
            slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(180)
            ) + fadeOut(tween(150))
        },
        modifier = modifier
            .padding(bottom = if (isSkippableActive) outroPad else normalPad, end = endPad)
    ) {
        val nextVid = queue.items.getOrNull(queue.currentIndex + 1)
        if (nextVid != null) {
            Row(
                modifier = Modifier
                    .playerGlass(RoundedCornerShape(32.dp))
                    .clickable {
                        onPlayNext(queue.currentIndex + 1)
                    }
                    .padding(
                        horizontal = if (isVeryCompact) 10.dp else if (isCompact) 12.dp else 16.dp,
                        vertical = if (isVeryCompact) 6.dp else if (isCompact) 7.dp else 9.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.Center) {
                    Text(
                        text = "Up next",
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isVeryCompact) 9.sp else 10.sp,
                            letterSpacing = 0.4.sp
                        ),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = nextVid.displayName,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isVeryCompact) 10.5.sp else if (isCompact) 11.5.sp else 13.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(
                            max = if (isVeryCompact) 118.dp else if (isCompact) 150.dp else 220.dp
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun SeekbarPreviewPopup(
    scrubState: ScrubState?,
    video: Video?,
    durationMs: Long,
    isVeryCompact: Boolean = false,
    isCompact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val previewLoader = rememberSeekPreviewLoader()
    var previewBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val scrubChannel = remember { kotlinx.coroutines.channels.Channel<Long>(kotlinx.coroutines.channels.Channel.CONFLATED) }

    LaunchedEffect(scrubState?.targetMs, video?.id) {
        val target = scrubState?.targetMs
        if (target != null && video != null && durationMs > 0L) {
            val nearest = previewLoader.getNearestFromCache(video.id, target)
            if (nearest != null) {
                previewBitmap = nearest
            }
            scrubChannel.trySend(target)
        }
    }

    LaunchedEffect(video?.id) {
        if (video == null || durationMs <= 0L) {
            previewBitmap = null
            return@LaunchedEffect
        }
        val uri = android.net.Uri.parse(video.uri)
        for (target in scrubChannel) {
            val bmp = previewLoader.loadPreview(video.id, uri, target, durationMs)
            if (bmp != null) {
                previewBitmap = bmp
                previewLoader.prefetchAdjacent(video.id, uri, target, durationMs)
            }
        }
    }

    var lastScrubTargetMs by remember(video?.id) { mutableLongStateOf(0L) }
    if (scrubState != null) {
        lastScrubTargetMs = scrubState.targetMs
    }
    val activeTargetMs = scrubState?.targetMs ?: lastScrubTargetMs

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedVisibility(
        visible = scrubState != null && durationMs > 0L,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(100)),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(100)),
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalWidth = maxWidth
            val popupWidth = if (isVeryCompact) 130.dp else if (isCompact) 155.dp else 180.dp
            val popupHeight = if (isVeryCompact) 75.dp else if (isCompact) 88.dp else 102.dp

            val scrubFrac = if (durationMs > 0L) {
                (activeTargetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            // Calculate x offset centered around the thumb, clamped to container edges
            val targetOffset = totalWidth * scrubFrac - (popupWidth / 2)
            val minOffset = 4.dp
            val maxOffset = (totalWidth - popupWidth - 4.dp).coerceAtLeast(minOffset)
            val clampedOffset = targetOffset.coerceIn(minOffset, maxOffset)

            Box(
                modifier = Modifier
                    .offset(x = clampedOffset)
                    .width(popupWidth)
                    .height(popupHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .background(ExcavPalette.SurfaceCard)
            ) {
                // Extracted Frame or Placeholder
                val bmp = previewBitmap
                if (bmp != null) {
                    val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                    androidx.compose.foundation.Image(
                        bitmap = imageBitmap,
                        contentDescription = "Seek Preview",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ExcavPalette.SurfaceCardHighlight)
                    )
                }

                // Bottom time badge overlay
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000))
                            )
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = formatDuration(activeTargetMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isVeryCompact) 10.sp else 11.5.sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerTimelineSection(
    position: PlaybackPosition,
    scrubState: ScrubState? = null,
    onScrubStart: () -> Unit = {},
    onScrubChange: (Long) -> Unit = {},
    onScrubEnd: () -> Unit = {},
    chapters: List<MediaChapter> = emptyList(),
    timeTextSize: androidx.compose.ui.unit.TextUnit = 14.sp,
    onInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val duration = position.durationMs.coerceAtLeast(0L)
    val displayPos = (scrubState?.targetMs ?: position.currentPositionMs).coerceIn(0L, duration.coerceAtLeast(1L))
    val bufferedFrac = if (duration > 0L) (position.bufferedPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    var isRemainingTime by rememberSaveable { mutableStateOf(false) }

    val chapterFractions = remember(chapters, duration) {
        if (duration <= 0L) emptyList()
        else {
            chapters
                .filter { it.startTimeMs >= 0L && it.endTimeMs > it.startTimeMs }
                .sortedBy { it.startTimeMs }
                .map { (it.startTimeMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) }
                .distinctBy { (it * 100).toInt() } // Density guard: at least ~1% apart
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isRemainingTime) "-${formatDuration((duration - displayPos).coerceAtLeast(0L))}" else formatDuration(displayPos),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = timeTextSize),
                modifier = Modifier.clickable {
                    isRemainingTime = !isRemainingTime
                    onInteraction()
                }
            )
            Text(
                text = formatDuration(duration),
                color = Color.White.copy(alpha = 0.65f),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, fontSize = timeTextSize)
            )
        }

        Spacer(Modifier.height(4.dp))

        ExcavSleekSlider(
            value = displayPos.toFloat(),
            onValueChange = { onScrubChange(it.toLong()) },
            onValueChangeStarted = onScrubStart,
            onValueChangeFinished = onScrubEnd,
            bufferedFraction = bufferedFrac,
            chapterFractions = chapterFractions,
            valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

// -----------------------------------------------------------------------------------------
// More Options Sheet (Three Dot Menu)
// -----------------------------------------------------------------------------------------
@Composable
private fun MoreOptionsSheet(
    onOpenEqualizer: () -> Unit,
    onOpenSubtitleCustomization: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        MoreOptionItem(
            title = "Volume Equalizer",
            onClick = onOpenEqualizer
        )

        MoreOptionItem(
            title = "Subtitle Customization",
            onClick = onOpenSubtitleCustomization
        )
    }
}

@Composable
private fun MoreOptionItem(
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = ExcavPalette.Text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp
            )
        )
    }
}

// -----------------------------------------------------------------------------------------
// Equalizer Sheet & Presets
// -----------------------------------------------------------------------------------------
private enum class EqualizerPreset { CUSTOM, BALANCED, BASS_BOOST }



@Composable
private fun EqualizerSheet(
    equalizerState: EqualizerState,
    vm: ExcavViewModel,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val selectedPreset = remember(equalizerState.preset, equalizerState.enabled) {
        if (!equalizerState.enabled) {
            EqualizerPreset.CUSTOM
        } else {
            when (equalizerState.preset) {
                "Balanced" -> EqualizerPreset.BALANCED
                "Bass Boost" -> EqualizerPreset.BASS_BOOST
                else -> EqualizerPreset.CUSTOM
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
    ) {
        // Top Row: Back Button, Title, and On/Off Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = ExcavPalette.Text,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Equalizer",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                )
            }

            // Top-right SleekSwitch (off by default; when turned on, goes directly to Custom preset)
            SleekSwitch(
                checked = equalizerState.enabled,
                onCheckedChange = { isEnabled ->
                    if (isEnabled) {
                        vm.setEqualizerPreset("Custom")
                        vm.setEqualizerEnabled(true)
                    } else {
                        vm.setEqualizerEnabled(false)
                    }
                }
            )
        }

        // Animated Pill Tab Bar for 3 presets
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            SegmentedAnimatedPillBar(
                options = listOf("Custom", "Balanced", "Bass Boost"),
                selectedIndex = selectedPreset.ordinal,
                onSelectIndex = { index ->
                    if (equalizerState.enabled) {
                        val presetStr = when (index) {
                            0 -> "Custom"
                            1 -> "Balanced"
                            else -> "Bass Boost"
                        }
                        vm.setEqualizerPreset(presetStr)
                    }
                },
                modifier = Modifier.graphicsLayer { alpha = if (equalizerState.enabled) 1f else 0.45f },
                compact = true
            )
        }

        // Animated horizontal page transitions matching Tracks & Online Subtitles
        val reducedMotion = rememberSystemReducedMotion()
        AnimatedContent(
            targetState = selectedPreset,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val targetIndex = targetState.ordinal
                    val initialIndex = initialState.ordinal
                    if (targetIndex > initialIndex) {
                        (slideInHorizontally { width -> width / 3 } + fadeIn(animationSpec = tween(200))) togetherWith
                        (slideOutHorizontally { width -> -width / 3 } + fadeOut(animationSpec = tween(200)))
                    } else {
                        (slideInHorizontally { width -> -width / 3 } + fadeIn(animationSpec = tween(200))) togetherWith
                        (slideOutHorizontally { width -> width / 3 } + fadeOut(animationSpec = tween(200)))
                    }
                }
            },
            label = "equalizerPresetTransition"
        ) { preset ->
            when (preset) {
                EqualizerPreset.CUSTOM -> CustomEqualizerTabContent(
                    isEnabled = equalizerState.enabled,
                    bandLevelsStr = equalizerState.bandLevels,
                    onUpdateBandLevels = { vm.setEqualizerBandLevels(it) }
                )
                EqualizerPreset.BALANCED -> BalancedEqualizerTabContent(
                    isEnabled = equalizerState.enabled
                )
                EqualizerPreset.BASS_BOOST -> BassBoostEqualizerTabContent(
                    isEnabled = equalizerState.enabled,
                    bassStrength = equalizerState.bassBoostStrength,
                    onUpdateBassStrength = { vm.setBassBoostStrength(it) }
                )
            }
        }
    }
}

@Composable
private fun CustomEqualizerTabContent(
    isEnabled: Boolean,
    bandLevelsStr: String,
    onUpdateBandLevels: (String) -> Unit
) {
    val bandLabels = remember { listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz") }
    val levels = remember(bandLevelsStr) {
        val parsed = bandLevelsStr.split(",").mapNotNull { it.trim().toIntOrNull() }
        List(5) { i -> parsed.getOrNull(i) ?: 0 }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        if (!isEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Equalizer is Off. Toggle switch above to activate.",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp)
                )
            }
        }

        bandLabels.forEachIndexed { index, label ->
            val level = levels.getOrNull(index) ?: 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    color = if (isEnabled) ExcavPalette.Text else ExcavPalette.TextMuted.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp
                    ),
                    modifier = Modifier.width(62.dp)
                )
                ExcavSleekSlider(
                    value = level.toFloat(),
                    onValueChange = { newVal ->
                        val updated = levels.toMutableList()
                        updated[index] = newVal.roundToInt()
                        onUpdateBandLevels(updated.joinToString(","))
                    },
                    valueRange = -10f..10f,
                    enabled = isEnabled,
                    showZeroMarker = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (level > 0) "+$level dB" else "$level dB",
                    color = if (isEnabled) (if (level != 0) ExcavPalette.Primary else ExcavPalette.TextMuted) else ExcavPalette.TextMuted.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(48.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Reset to Flat button (clean text without coiled/refresh icon)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = isEnabled) {
                        onUpdateBandLevels("0,0,0,0,0")
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset to Flat",
                    color = if (isEnabled) ExcavPalette.TextMuted else ExcavPalette.TextMuted.copy(alpha = 0.4f),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun BalancedEqualizerTabContent(
    isEnabled: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        if (!isEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Equalizer is Off. Toggle switch above to activate.",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.04f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Column {
                Text(
                    text = "Balanced Acoustic Profile",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    )
                )

                Spacer(Modifier.height(14.dp))

                // Frequency response badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EqBadge(label = "Bass: Flat 0dB", active = isEnabled, modifier = Modifier.weight(1f))
                    EqBadge(label = "Mids: Clean 0dB", active = isEnabled, modifier = Modifier.weight(1f))
                    EqBadge(label = "Treble: +1dB", active = isEnabled, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BassBoostEqualizerTabContent(
    isEnabled: Boolean,
    bassStrength: Int,
    onUpdateBassStrength: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        if (!isEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Equalizer is Off. Toggle switch above to activate.",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.04f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Column {
                Text(
                    text = "Cinema Bass Boost",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    )
                )

                Spacer(Modifier.height(14.dp))

                // Hardware Bass Boost Strength Slider
                val strengthPercent = if (bassStrength == 0) 70 else (bassStrength / 10).coerceIn(0, 100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bass Intensity",
                        color = if (isEnabled) ExcavPalette.Text else ExcavPalette.TextMuted.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    )
                    Text(
                        text = "$strengthPercent%",
                        color = if (isEnabled) ExcavPalette.Primary else ExcavPalette.TextMuted.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    )
                }

                Spacer(Modifier.height(4.dp))

                ExcavSleekSlider(
                    value = strengthPercent.toFloat(),
                    onValueChange = { onUpdateBassStrength((it * 10).toInt()) },
                    valueRange = 0f..100f,
                    enabled = isEnabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun EqBadge(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
            .border(
                1.dp,
                if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                CircleShape
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.White else ExcavPalette.TextMuted,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
            textAlign = TextAlign.Center
        )
    }
}

// -----------------------------------------------------------------------------------------
// Subtitle Customization Sheet
// -----------------------------------------------------------------------------------------
@Composable
private fun SubtitleCustomizationSheet(
    settings: UserSettings,
    vm: ExcavViewModel,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = remember {
        listOf(
            "White" to Color(0xFFFFFFFF),
            "Yellow" to Color(0xFFFFE066),
            "Cyan" to Color(0xFF00E5FF),
            "Green" to Color(0xFF69F0AE),
            "Amber" to Color(0xFFFFAB40),
            "Pink" to Color(0xFFFF4081)
        )
    }
    val sizes = remember { listOf("Small", "Normal", "Large", "Extra Large") }
    val styles = remember {
        listOf(
            "Border" to "Border",
            "Background" to "Background",
            "None" to "None"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ExcavPalette.Text,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Subtitle Style",
                color = ExcavPalette.Text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            )
        }

        // Live Subtitle Preview Box
        val previewFgColor = when (settings.subtitleTextColor) {
            "Yellow" -> Color(0xFFFFE066)
            "Cyan" -> Color(0xFF00E5FF)
            "Green" -> Color(0xFF69F0AE)
            "Amber" -> Color(0xFFFFAB40)
            "Pink" -> Color(0xFFFF4081)
            else -> Color.White
        }
        val previewFontSize = when (settings.subtitleTextSize) {
            "Small" -> 13.sp
            "Large" -> 19.sp
            "Extra Large" -> 22.sp
            else -> 16.sp
        }
        val hasBg = settings.subtitleBackgroundStyle == "Background" || settings.subtitleBackgroundStyle == "Both"
        val hasBorder = settings.subtitleBackgroundStyle == "Border" || settings.subtitleBackgroundStyle == "Both" || settings.subtitleBackgroundStyle == "Outline"

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(ExcavShapes.CardInner)
                .background(
                    Brush.verticalGradient(
                        listOf(ExcavPalette.SurfaceCardHighlight, ExcavPalette.SurfaceCard)
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), ExcavShapes.CardInner),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .then(
                        if (hasBg) Modifier.background(Color.Black.copy(alpha = 0.95f)).padding(horizontal = 8.dp, vertical = 2.dp)
                        else Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
            ) {
                Text(
                    text = "ExcavPlayer Subtitle Preview",
                    color = previewFgColor,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = previewFontSize,
                        fontWeight = FontWeight.Bold,
                        shadow = if (hasBorder) androidx.compose.ui.graphics.Shadow(
                            color = Color.Black,
                            offset = androidx.compose.ui.geometry.Offset(1.5f, 1.5f),
                            blurRadius = 3f
                        ) else null
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Color Section
        Text(
            text = "SUBTITLE COLOR",
            color = ExcavPalette.TextMuted,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            colors.forEach { (colorName, colorVal) ->
                val isSelected = settings.subtitleTextColor.equals(colorName, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colorVal)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) ExcavPalette.Primary else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { vm.setSubtitleTextColor(colorName) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = if (colorName == "White" || colorName == "Yellow" || colorName == "Cyan" || colorName == "Green") Color.Black else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Text Size Section
        Text(
            text = "SUBTITLE SIZE",
            color = ExcavPalette.TextMuted,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        val sizeIndex = sizes.indexOfFirst { it.equals(settings.subtitleTextSize, ignoreCase = true) }.coerceAtLeast(1)
        SegmentedAnimatedPillBar(
            options = sizes,
            selectedIndex = sizeIndex,
            onSelectIndex = { index ->
                vm.setSubtitleTextSize(sizes[index])
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        // Border & Background Style Section
        Text(
            text = "BORDER & BACKGROUND",
            color = ExcavPalette.TextMuted,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        val currentStyle = if (settings.subtitleBackgroundStyle.equals("Outline", ignoreCase = true) || settings.subtitleBackgroundStyle.equals("Both", ignoreCase = true)) "Border" else settings.subtitleBackgroundStyle
        val styleIndex = styles.indexOfFirst { it.first.equals(currentStyle, ignoreCase = true) }.coerceAtLeast(0)
        SegmentedAnimatedPillBar(
            options = styles.map { it.second },
            selectedIndex = styleIndex,
            onSelectIndex = { index ->
                vm.setSubtitleBackgroundStyle(styles[index].first)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// -----------------------------------------------------------------------------------------
// Segmented Animated Pill Bar (Bouncy Spring Highlight matching Tracks / Presets)
// -----------------------------------------------------------------------------------------
@Composable
private fun SegmentedAnimatedPillBar(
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
                    androidx.compose.ui.unit.Constraints(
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
                androidx.compose.ui.unit.Constraints.fixed(indicatorWidth, maxHeight)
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

