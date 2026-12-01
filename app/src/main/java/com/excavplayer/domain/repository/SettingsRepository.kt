package com.excavplayer.domain.repository

import com.excavplayer.domain.model.RepeatMode
import com.excavplayer.domain.model.UserSettings
import com.excavplayer.domain.model.VideoSortOption
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val userSettings: Flow<UserSettings>
    suspend fun updatePlaybackSpeed(speed: Float)
    suspend fun updateAutoResume(enabled: Boolean)
    suspend fun updateResumeThreshold(threshold: Float)
    suspend fun updateDoubleTapSeekSeconds(seconds: Int)
    suspend fun updateDefaultRepeatMode(mode: RepeatMode)
    suspend fun updateAutoplayNext(enabled: Boolean)
    suspend fun updateSubtitlesEnabled(enabled: Boolean)
    suspend fun updatePreferredSubtitleLanguage(lang: String?)
    suspend fun updatePreferredAudioLanguage(lang: String?)
    suspend fun updateGestureControls(enabled: Boolean)
    suspend fun updateBrightnessGesture(enabled: Boolean)
    suspend fun updateVolumeGesture(enabled: Boolean)
    suspend fun updateSubtitleTextSize(size: String)
    suspend fun updateSubtitleTextColor(color: String)
    suspend fun updateSubtitleBackgroundStyle(style: String)
    suspend fun updateContinueWatching(enabled: Boolean)
    suspend fun updateDefaultScreenOrientation(orientation: String)
    suspend fun updateDefaultMediaFit(fit: String)
    suspend fun updateLastOpenedFolder(folderPath: String?)
    suspend fun updateSubtitlePosition(percentY: Float)
    suspend fun updateAutoRescanOnLaunch(enabled: Boolean)
    suspend fun updateHeadsetDetection(enabled: Boolean)
    suspend fun updateStopOnScreenOff(enabled: Boolean)
    suspend fun updateHardwareAcceleration(enabled: Boolean)
    suspend fun updateHardwareAccelerationMode(mode: String)
    suspend fun updateDialogueBoost(enabled: Boolean)
    suspend fun updateMatchDisplayRefreshRate(enabled: Boolean)
    suspend fun updateHdrBrightness(enabled: Boolean)
    suspend fun updateLiquidGlassEnabled(enabled: Boolean)
    suspend fun updateRemoveDynamicBlur(enabled: Boolean)
    suspend fun updateRemoveAllAnimations(enabled: Boolean)
    suspend fun updateHoldToFastForwardSpeed(speed: Int)
    suspend fun updateVideoSortOption(option: VideoSortOption)
}
