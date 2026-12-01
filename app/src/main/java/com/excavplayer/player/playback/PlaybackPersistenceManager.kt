package com.excavplayer.player.playback

import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.domain.model.PlaybackState
import com.excavplayer.domain.model.Video
import com.excavplayer.domain.repository.PlaybackRepository
import com.excavplayer.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackPersistenceManager @Inject constructor(
    private val playbackRepository: PlaybackRepository,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) {
    companion object {
        private const val TAG = "PlaybackPersistence"
        private const val PERIODIC_SAVE_INTERVAL_MS = 3000L
    }

    private var periodicJob: Job? = null

    fun startPeriodicSave(
        scope: CoroutineScope,
        getCurrentState: () -> PlaybackState,
        getCurrentVideo: () -> Video?
    ) {
        periodicJob?.cancel()
        periodicJob = scope.launch(dispatchers.io) {
            while (isActive) {
                delay(PERIODIC_SAVE_INTERVAL_MS)
                saveProgress(getCurrentState(), getCurrentVideo(), isImmediate = false)
            }
        }
    }

    fun stopPeriodicSave() {
        periodicJob?.cancel()
        periodicJob = null
    }

    suspend fun saveImmediate(state: PlaybackState, video: Video?) {
        withContext(dispatchers.io) {
            saveProgress(state, video, isImmediate = true)
        }
    }

    /**
     * Persists a track preference without touching the position fields:
     * merges into the existing row when there is one, otherwise creates the
     * bare preference row. The one writer for track selections.
     */
    suspend fun saveTrackSelection(
        videoId: String,
        audioTrackId: String?,
        subtitleTrackId: String? = null,
        videoDurationMs: Long = 0L
    ) {
        withContext(dispatchers.io) {
            try {
                val existing = playbackRepository.getPlaybackState(videoId)
                val stateToSave = existing?.copy(
                    videoId = videoId,
                    selectedAudioTrackId = audioTrackId,
                    selectedSubtitleTrackId = subtitleTrackId ?: existing.selectedSubtitleTrackId,
                    lastUpdatedTimestamp = System.currentTimeMillis()
                ) ?: PlaybackState(
                    videoId = videoId,
                    selectedAudioTrackId = audioTrackId,
                    selectedSubtitleTrackId = subtitleTrackId,
                    durationMs = videoDurationMs,
                    lastUpdatedTimestamp = System.currentTimeMillis()
                )
                playbackRepository.savePlaybackState(stateToSave)
            } catch (e: Exception) {
                logger.w(TAG, "Failed to persist track preference: ${e.message}")
            }
        }
    }

    private suspend fun saveProgress(state: PlaybackState, video: Video?, isImmediate: Boolean) {
        try {
            val videoId = video?.id ?: state.videoId ?: return
            if (state.durationMs <= 0) return

            val settings = settingsRepository.userSettings.first()
            val currentPos = state.currentPositionMs
            val duration = state.durationMs
            val isCompleted = duration > 0 && (
                com.excavplayer.domain.policy.PlaybackThresholdPolicy.isCompleted(currentPos, duration) ||
                state.playbackStatus == com.excavplayer.domain.model.PlaybackStatus.ENDED
            )

            // Persist Playback State (for AutoResume / Continue Watching)
            if (settings.autoResume) {
                val now = System.currentTimeMillis()
                if (isCompleted) {
                    // If finished or near the beginning, reset position to 0 so next play starts from start,
                    // and mark status as ENDED so watched status is preserved.
                    playbackRepository.savePlaybackState(
                        state.copy(
                            currentPositionMs = 0L,
                            videoId = videoId,
                            playbackStatus = com.excavplayer.domain.model.PlaybackStatus.ENDED,
                            lastUpdatedTimestamp = now
                        )
                    )
                } else {
                    playbackRepository.savePlaybackState(
                        state.copy(
                            videoId = videoId,
                            lastUpdatedTimestamp = now
                        )
                    )
                }
            }

            logger.d(TAG, "Saved playback state: pos=$currentPos/${duration}ms isCompleted=$isCompleted immediate=$isImmediate")
        } catch (e: Throwable) {
            logger.w(TAG, "Failed to save playback progress: ${e.message}")
        }
    }

    fun onSessionStarted() {
        // Ready for new playback session
    }
}

