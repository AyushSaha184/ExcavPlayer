package com.excavplayer.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.excavplayer.ui.components.GlassmorphicBackButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.excavplayer.R
import com.excavplayer.domain.model.RepeatMode
import com.excavplayer.ui.ExcavViewModel
import com.excavplayer.ui.components.ProgressiveHeaderBlur
import com.excavplayer.ui.components.ProgressiveHeaderContainer
import com.excavplayer.ui.components.SegmentedAnimatedPillBar
import com.excavplayer.ui.components.SleekRadioButton
import com.excavplayer.ui.components.darkUltraThinBlur
import com.excavplayer.ui.components.ExcavGlassDialog
import com.excavplayer.ui.components.LiquidGlassButton
import com.excavplayer.ui.components.LocalHazeState
import com.excavplayer.ui.components.IosSwitch
import com.excavplayer.ui.components.isGlassSupported
import com.excavplayer.ui.icons.SfIcons
import com.excavplayer.ui.theme.ExcavPalette
import com.excavplayer.ui.theme.ExcavShapes
import dev.chrisbanes.haze.hazeSource

import androidx.lifecycle.compose.collectAsStateWithLifecycle

private enum class SettingDialog {
    NONE, HARDWARE_ACCELERATION, SPEED, REPEAT, DOUBLE_TAP_SEEK, HOLD_TO_FAST_FORWARD, ORIENTATION, MEDIA_FIT, SUB_LANG, AUDIO_LANG
}

@Composable
fun SettingsScreen(
    vm: ExcavViewModel,
    onBack: (() -> Unit)? = null,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState()
) {
    val settings by vm.userSettings.collectAsStateWithLifecycle()
    var activeDialog by rememberSaveable { mutableStateOf(SettingDialog.NONE) }

    val isScrolled by remember {
        derivedStateOf {
            scrollState.value > 10
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ExcavPalette.Ink)
    ) {
        val hazeState = LocalHazeState.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .hazeSource(state = hazeState)
                .padding(horizontal = 16.dp)
                .padding(top = statusBarTop + 64.dp, bottom = 90.dp)
        ) {
            // Section 1: Playback
            SettingsSectionHeader(title = "Playback")
            SettingsCardContainer {
                SettingsSwitchRow(
                    icon = Icons.Rounded.PlayCircle,
                    title = "Auto Resume",
                    subtitle = "Automatically resume from last position",
                    checked = settings.autoResume,
                    onCheckedChange = { vm.setAutoResume(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.SkipNext,
                    title = "Autoplay Next Video",
                    subtitle = "Automatically play next video in queue",
                    checked = settings.autoplayNextVideo,
                    onCheckedChange = { vm.setAutoplayNext(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.ScreenLockPortrait,
                    title = "Pause when Screen Turns Off",
                    subtitle = "Automatically stop playback when device screen locks",
                    checked = settings.stopOnScreenOff,
                    onCheckedChange = { vm.setStopOnScreenOff(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Memory,
                    title = "Hardware Acceleration",
                    subtitle = settings.hardwareAccelerationMode,
                    onClick = { activeDialog = SettingDialog.HARDWARE_ACCELERATION }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.DisplaySettings,
                    title = "Match Display Refresh Rate",
                    subtitle = "Matches the video frame rate to the display's refresh rate for smoother playback",
                    checked = settings.matchDisplayRefreshRate,
                    onCheckedChange = { vm.setMatchDisplayRefreshRate(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.BrightnessHigh,
                    title = "HDR Brightness",
                    subtitle = "Toggle brightness for HDR video playback",
                    checked = settings.hdrBrightnessEnabled,
                    onCheckedChange = { vm.setHdrBrightness(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Speed,
                    title = "Default Playback Speed",
                    subtitle = "${settings.defaultPlaybackSpeed}x",
                    onClick = { activeDialog = SettingDialog.SPEED }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Repeat,
                    title = "Default Repeat Mode",
                    subtitle = when (settings.defaultRepeatMode) {
                        RepeatMode.OFF -> "Off"
                        RepeatMode.REPEAT_ONE -> "Repeat One"
                        RepeatMode.REPEAT_ALL -> "Repeat All"
                    },
                    onClick = { activeDialog = SettingDialog.REPEAT }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.ScreenRotation,
                    title = "Default Screen Orientation",
                    subtitle = settings.defaultScreenOrientation,
                    onClick = { activeDialog = SettingDialog.ORIENTATION }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.AspectRatio,
                    title = "Default Media Fit",
                    subtitle = settings.defaultMediaFit,
                    onClick = { activeDialog = SettingDialog.MEDIA_FIT }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.History,
                    title = "Continue Watching",
                    subtitle = "Show in-progress videos on home screen",
                    checked = settings.continueWatchingEnabled,
                    onCheckedChange = { vm.setContinueWatching(it) }
                )
            }

            Spacer(Modifier.height(20.dp))

            // Section 2: Audio & Media
            SettingsSectionHeader(title = "Audio & Media")
            SettingsCardContainer {
                SettingsSwitchRow(
                    icon = Icons.Rounded.Headphones,
                    title = "Headset Detection",
                    subtitle = "Auto pause when disconnected / resume when connected",
                    checked = settings.headsetDetectionEnabled,
                    onCheckedChange = { vm.setHeadsetDetection(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Audiotrack,
                    title = "Default Audio Track",
                    subtitle = settings.preferredAudioLanguage ?: "English",
                    onClick = { activeDialog = SettingDialog.AUDIO_LANG }
                )
            }

            Spacer(Modifier.height(20.dp))

            // Section 3: Gestures
            SettingsSectionHeader(title = "Gestures")
            SettingsCardContainer {
                SettingsSwitchRow(
                    icon = Icons.Rounded.BrightnessHigh,
                    title = "Brightness Gesture",
                    subtitle = "Swipe left side of screen",
                    checked = settings.brightnessGestureEnabled,
                    onCheckedChange = { vm.setBrightnessGesture(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "Volume Gesture",
                    subtitle = "Swipe right side of screen",
                    checked = settings.volumeGestureEnabled,
                    onCheckedChange = { vm.setVolumeGesture(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.TouchApp,
                    title = "Double-tap skip",
                    subtitle = when (settings.doubleTapSeekSeconds) {
                        5 -> "5 seconds"
                        10 -> "10 seconds"
                        20 -> "20 seconds"
                        30 -> "30 seconds"
                        60 -> "1 minute"
                        else -> "${settings.doubleTapSeekSeconds} seconds"
                    },
                    onClick = { activeDialog = SettingDialog.DOUBLE_TAP_SEEK }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.FastForward,
                    title = "Hold to fast forward",
                    subtitle = if (settings.holdToFastForwardSpeed == 0) "Off" else "${settings.holdToFastForwardSpeed}x",
                    onClick = { activeDialog = SettingDialog.HOLD_TO_FAST_FORWARD }
                )
            }

            Spacer(Modifier.height(20.dp))

            // Section 4: Subtitles
            SettingsSectionHeader(title = "Subtitles")
            SettingsCardContainer {
                SubtitleCustomizationSettingsBlock(
                    subtitleTextColor = settings.subtitleTextColor,
                    subtitleTextSize = settings.subtitleTextSize,
                    subtitleBackgroundStyle = settings.subtitleBackgroundStyle,
                    onSelectColor = { vm.setSubtitleTextColor(it) },
                    onSelectSize = { vm.setSubtitleTextSize(it) },
                    onSelectBackground = { vm.setSubtitleBackgroundStyle(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.ClosedCaption,
                    title = "Auto Enable Subtitles",
                    subtitle = "When subtitles are available in media",
                    checked = settings.subtitlesEnabled,
                    onCheckedChange = { vm.setSubtitlesEnabled(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Language,
                    title = "Default Subtitle Language",
                    subtitle = settings.preferredSubtitleLanguage ?: "English",
                    onClick = { activeDialog = SettingDialog.SUB_LANG }
                )
            }

            Spacer(Modifier.height(20.dp))

            // Section 5: Appearance & Effects
            SettingsSectionHeader(title = "Appearance & Effects")
            SettingsCardContainer {
                val glassSupported = isGlassSupported()
                val isLiquidGlassActive = settings.liquidGlassEnabled && glassSupported
                SettingsSwitchRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Liquid Glass",
                    subtitle = if (glassSupported) "Live refracting glass on bars, menus, and popups (Uses more battery)" else "Requires Android 12 or newer",
                    checked = isLiquidGlassActive,
                    enabled = glassSupported,
                    onCheckedChange = { vm.setLiquidGlassEnabled(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.BlurOff,
                    title = "Remove dynamic blur",
                    subtitle = "Remove all type of blurs (For low-end devices)",
                    checked = settings.removeDynamicBlur && !isLiquidGlassActive,
                    enabled = !isLiquidGlassActive,
                    onCheckedChange = { vm.setRemoveDynamicBlur(it) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.MotionPhotosOff,
                    title = "Remove all animations",
                    subtitle = "Removes all the animations from the app",
                    checked = settings.removeAllAnimations,
                    onCheckedChange = { vm.setRemoveAllAnimations(it) }
                )
            }

            Spacer(Modifier.height(20.dp))

            // Section 5: System & Updates
            val context = LocalContext.current
            SettingsSectionHeader(title = "System & Updates")
            SettingsCardContainer {
                SettingsSwitchRow(
                    icon = Icons.Rounded.Refresh,
                    title = "Auto Rescan on Startup",
                    subtitle = "Scan folders for new media on app launch",
                    checked = settings.autoRescanOnLaunch,
                    onCheckedChange = { vm.setAutoRescanOnLaunch(it) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Check for Updates",
                    subtitle = "Current version: v${com.excavplayer.BuildConfig.VERSION_NAME}",
                    onClick = { vm.checkForUpdates(isManualCheck = true) }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.Code,
                    title = "GitHub Repository",
                    subtitle = "View source code & issues",
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/AyushSaha184/ExcavPlayer"))
                        context.startActivity(intent)
                    }
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Rounded.NewReleases,
                    title = "Releases & Changelog",
                    subtitle = "View version history & download APKs",
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/AyushSaha184/ExcavPlayer/releases"))
                        context.startActivity(intent)
                    }
                )
            }

            Spacer(Modifier.height(40.dp))
        }

        // Top Floating Glass Header
        ProgressiveHeaderContainer(
            modifier = Modifier.align(Alignment.TopCenter),
            isScrolled = isScrolled,
            fadeHeight = 20.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    GlassmorphicBackButton(onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = stringResource(R.string.settings),
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }

    // Dialogs
    when (activeDialog) {
        SettingDialog.HARDWARE_ACCELERATION -> {
            RadioChoiceDialog(
                title = "Hardware Acceleration",
                options = listOf("Automatic", "Full Acceleration", "Decoding Acceleration", "Disabled"),
                selected = settings.hardwareAccelerationMode,
                labelFor = { it },
                subtitleFor = {
                    when (it) {
                        "Automatic" -> "Recommended. Automatically selects best hardware acceleration with fallback"
                        "Full Acceleration" -> "Direct hardware decoding & GPU output for maximum battery savings"
                        "Decoding Acceleration" -> "Hardware accelerated video decoding with flexible frame processing"
                        "Disabled" -> "Pure software decoding using CPU for maximum compatibility"
                        else -> null
                    }
                },
                onSelect = {
                    vm.setHardwareAccelerationMode(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.SPEED -> {
            RadioChoiceDialog(
                title = "Default Playback Speed",
                options = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f),
                selected = settings.defaultPlaybackSpeed,
                labelFor = { "${it}x" },
                onSelect = {
                    vm.setDefaultPlaybackSpeed(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.REPEAT -> {
            RadioChoiceDialog(
                title = "Default Repeat Mode",
                options = listOf(RepeatMode.OFF, RepeatMode.REPEAT_ONE, RepeatMode.REPEAT_ALL),
                selected = settings.defaultRepeatMode,
                labelFor = {
                    when (it) {
                        RepeatMode.OFF -> "Off"
                        RepeatMode.REPEAT_ONE -> "Repeat One"
                        RepeatMode.REPEAT_ALL -> "Repeat All"
                    }
                },
                onSelect = {
                    vm.setDefaultRepeatMode(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.DOUBLE_TAP_SEEK -> {
            RadioChoiceDialog(
                title = "Double-tap skip",
                options = listOf(5, 10, 20, 30, 60),
                selected = settings.doubleTapSeekSeconds,
                labelFor = {
                    when (it) {
                        5 -> "5 seconds"
                        10 -> "10 seconds"
                        20 -> "20 seconds"
                        30 -> "30 seconds"
                        60 -> "1 minute"
                        else -> "$it seconds"
                    }
                },
                onSelect = {
                    vm.setDoubleTapSeekSeconds(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.HOLD_TO_FAST_FORWARD -> {
            RadioChoiceDialog(
                title = "Hold to fast forward",
                options = listOf(0, 2, 3, 4, 5),
                selected = settings.holdToFastForwardSpeed,
                labelFor = { if (it == 0) "Off" else "${it}x" },
                onSelect = {
                    vm.setHoldToFastForwardSpeed(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.ORIENTATION -> {
            RadioChoiceDialog(
                title = "Default Screen Orientation",
                options = listOf("Auto", "Landscape", "Portrait", "Sensor"),
                selected = settings.defaultScreenOrientation,
                labelFor = { it },
                onSelect = {
                    vm.setDefaultScreenOrientation(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.MEDIA_FIT -> {
            RadioChoiceDialog(
                title = "Default Media Fit",
                options = listOf("Fit to Screen", "Stretch / Fill", "Crop / Zoom"),
                selected = settings.defaultMediaFit,
                labelFor = { it },
                onSelect = {
                    vm.setDefaultMediaFit(it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.SUB_LANG -> {
            RadioChoiceDialog(
                title = "Preferred Subtitle Language",
                options = listOf("English", "Spanish", "Japanese", "French", "German", "Korean", "None"),
                selected = settings.preferredSubtitleLanguage ?: "None",
                labelFor = { it },
                onSelect = {
                    vm.setPreferredSubtitleLanguage(if (it == "None") null else it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.AUDIO_LANG -> {
            RadioChoiceDialog(
                title = "Preferred Audio Language",
                options = listOf(
                    "English",
                    "Hindi",
                    "Japanese",
                    "Spanish",
                    "French",
                    "German",
                    "Korean",
                    "Chinese",
                    "Russian",
                    "Portuguese",
                    "Italian",
                    "Telugu",
                    "Tamil",
                    "Auto (Default)"
                ),
                selected = settings.preferredAudioLanguage ?: "English",
                labelFor = { it },
                onSelect = {
                    vm.setPreferredAudioLanguage(if (it == "Auto (Default)") null else it)
                    activeDialog = SettingDialog.NONE
                },
                onDismiss = { activeDialog = SettingDialog.NONE }
            )
        }
        SettingDialog.NONE -> Unit
    }
}

private val subtitleColorOptions = listOf(
    "White" to Color.White,
    "Yellow" to Color(0xFFFFE066),
    "Cyan" to Color(0xFF00E5FF),
    "Green" to Color(0xFF69F0AE),
    "Amber" to Color(0xFFFFAB40),
    "Pink" to Color(0xFFFF4081)
)
private val subtitleSizeOptions = listOf("Small", "Normal", "Large", "Extra Large")
private val subtitleBackgroundOptions = listOf("Outline", "Background", "Both", "None")

@Composable
private fun SubtitleCustomizationSettingsBlock(
    subtitleTextColor: String,
    subtitleTextSize: String,
    subtitleBackgroundStyle: String,
    onSelectColor: (String) -> Unit,
    onSelectSize: (String) -> Unit,
    onSelectBackground: (String) -> Unit
) {
    val previewColor = subtitleColorOptions
        .firstOrNull { it.first == subtitleTextColor }
        ?.second ?: Color.White
    val previewSize = when (subtitleTextSize) {
        "Small" -> 12.sp
        "Large" -> 18.sp
        "Extra Large" -> 21.sp
        else -> 15.sp
    }
    val hasBackground = subtitleBackgroundStyle == "Background" || subtitleBackgroundStyle == "Both"
    val hasOutline = subtitleBackgroundStyle != "Background" && subtitleBackgroundStyle != "None"
    val selectedSizeIndex = subtitleSizeOptions.indexOf(subtitleTextSize).coerceAtLeast(1)
    val selectedBgIndex = subtitleBackgroundOptions.indexOf(subtitleBackgroundStyle).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Live Subtitle Preview on neutral grey canvas so colors, outlines, and boxes stay legible
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Subtitle Customization",
                color = ExcavPalette.Text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    lineHeight = 20.sp
                )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp)
                    .clip(ExcavShapes.CardInner)
                    .background(Color(0xFF48484A))
                    .border(BorderStroke(1.dp, ExcavPalette.Line), ExcavShapes.CardInner)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val previewStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = previewSize,
                    lineHeight = (previewSize.value * 1.3f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Box(
                    modifier = if (hasBackground) {
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    } else {
                        Modifier
                    },
                    contentAlignment = Alignment.Center
                ) {
                    if (hasOutline) {
                        Text(
                            text = "ExcavPlayer Subtitle Preview",
                            style = previewStyle.copy(
                                color = Color.Black,
                                drawStyle = Stroke(width = 4f, join = StrokeJoin.Round)
                            ),
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        text = "ExcavPlayer Subtitle Preview",
                        style = previewStyle.copy(color = previewColor),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // Subtitle Color
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Subtitle Color",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                )
                Text(
                    text = subtitleTextColor,
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                subtitleColorOptions.forEach { (name, swatchColor) ->
                    val isSelected = subtitleTextColor == name
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.35f),
                                shape = CircleShape
                            )
                            .clickable(role = Role.RadioButton) { onSelectColor(name) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "$name selected",
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Subtitle Size & Border/Background pill bars
        val segmentedConfigs = listOf(
            Triple("Subtitle Size", subtitleSizeOptions, selectedSizeIndex to onSelectSize),
            Triple("Border & Background", subtitleBackgroundOptions, selectedBgIndex to onSelectBackground)
        )
        segmentedConfigs.forEach { (label, options, selectionPair) ->
            val (selectedIdx, onSelect) = selectionPair
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = label,
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                )
                SegmentedAnimatedPillBar(
                    options = options,
                    selectedIndex = selectedIdx,
                    onSelectIndex = { index -> onSelect(options[index]) },
                    compact = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.25f), ExcavShapes.Pill)
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = ExcavPalette.Blue,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        ),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
    )
}

@Composable
private fun SettingsCardContainer(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ExcavShapes.Card)
            .border(BorderStroke(1.dp, ExcavPalette.Line), ExcavShapes.Card),
        color = ExcavPalette.SurfaceCard,
        content = { Column(content = content) }
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = ExcavPalette.Line.copy(alpha = 0.5f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 54.dp)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    rowModifier: Modifier,
    trailing: @Composable () -> Unit
) {
    val iconSize = 25.92.dp
    val iconTitleGap = 14.dp

    Row(
        modifier = rowModifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) Color.White else ExcavPalette.TextMuted.copy(alpha = 0.4f),
                modifier = Modifier.size(iconSize)
            )
            Spacer(Modifier.width(iconTitleGap))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (enabled) ExcavPalette.Text else ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = ExcavPalette.TextMuted,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp)
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        enabled = enabled,
        rowModifier = Modifier.clickable(
            enabled = enabled,
            role = Role.Switch,
            onClick = { onCheckedChange(!checked) }
        ),
        trailing = {
            IosSwitch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = null
            )
        }
    )
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        enabled = true,
        rowModifier = Modifier.clickable(onClick = onClick),
        trailing = {
            Icon(
                imageVector = SfIcons.ChevronRight,
                contentDescription = null,
                tint = ExcavPalette.TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    )
}

@Composable
private fun <T> RadioChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelFor: (T) -> String,
    subtitleFor: ((T) -> String?)? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    ExcavGlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        val sub = subtitleFor?.invoke(option)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) ExcavPalette.Blue.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onSelect(option) }
                                .padding(horizontal = 12.dp, vertical = if (sub != null) 10.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SleekRadioButton(
                                selected = isSelected,
                                onClick = { onSelect(option) }
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = labelFor(option),
                                    color = if (isSelected) ExcavPalette.Blue else ExcavPalette.Text,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                )
                                if (sub != null) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = sub,
                                        color = ExcavPalette.TextMuted,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    LiquidGlassButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = ExcavPalette.TextMuted, fontWeight = FontWeight.Medium)
                    }
                }
            }
    }
}
