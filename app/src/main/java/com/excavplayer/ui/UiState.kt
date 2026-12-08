package com.excavplayer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.core.result.ExcavResult
import com.excavplayer.domain.derivation.LibraryDerivation
import com.excavplayer.domain.derivation.VideoGroup
import com.excavplayer.domain.lifecycle.DeleteOutcome
import com.excavplayer.domain.lifecycle.VideoLifecycle
import com.excavplayer.domain.model.Folder
import com.excavplayer.domain.model.NaturalVideoComparator
import com.excavplayer.domain.model.RepeatMode
import com.excavplayer.domain.model.UserSettings
import com.excavplayer.domain.model.Video
import com.excavplayer.library.VideoLibrary
import com.excavplayer.player.core.PlayerController
import com.excavplayer.player.queue.PlaybackQueue
import com.excavplayer.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.excavplayer.update.AppUpdateManager
import com.excavplayer.update.GitHubAsset
import com.excavplayer.update.UpdateState
import androidx.paging.PagingData
import androidx.paging.cachedIn
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import com.excavplayer.R
import com.excavplayer.subtitles.OnlineSubtitleRepository
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.OnlineSubtitleStreamEvent
import com.excavplayer.subtitles.SubtitleDownloader
import com.excavplayer.subtitles.SubtitleSearchOutcome
import com.excavplayer.subtitles.cleanVideoTitleForSubtitles
import com.excavplayer.ui.folders.logic.FolderTree
import com.excavplayer.ui.folders.logic.FolderTreeManager

data class UserMessage(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
    val actionLabel: String? = null
)

data class LibraryUiState(
    val videos: List<Video> = emptyList(),
    val continueWatching: List<Video> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val groups: List<VideoGroup> = emptyList(),
    val folderVideosMap: Map<String, List<Video>> = emptyMap(),
    val folderTree: FolderTree = FolderTree(emptyList(), emptyMap()),
    val searchQuery: String = "",
    val searchResults: List<Video> = emptyList(),
    val selectedFolder: Folder? = null,
    val folderVideos: List<Video> = emptyList(),
    val isSyncing: Boolean = false,
    val loading: Boolean = true
)

private data class DerivedLibrarySnapshot(
    val videos: List<Video>,
    val folders: List<Folder>,
    val groups: List<VideoGroup>,
    val folderVideosMap: Map<String, List<Video>>,
    val folderTree: FolderTree,
    val searchableVideos: List<Video>
)

data class OnlineSubtitleUiState(
    val videoId: String? = null,
    val query: String = "",
    val hasSearched: Boolean = false,
    val isSearching: Boolean = false,
    val results: List<OnlineSubtitleResult> = emptyList(),
    val selectedResultId: String? = null,
    val isDownloading: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class ExcavViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: VideoLibrary,
    private val lifecycle: VideoLifecycle,
    private val settings: SettingsRepository,
    val player: PlayerController,
    val queue: PlaybackQueue,
    val updateManager: AppUpdateManager,
    private val onlineSubtitleRepository: OnlineSubtitleRepository,
    private val subtitleDownloader: SubtitleDownloader,
    private val logger: AppLogger
) : ViewModel() {

    companion object {
        private const val TAG = "ExcavViewModel"
    }

    /** System-approval delete requests waiting for the activity to fire the dialog. */
    private val _pendingApproval = MutableStateFlow<DeleteOutcome.ApprovalRequired?>(null)
    val pendingApproval: StateFlow<DeleteOutcome.ApprovalRequired?> = _pendingApproval.asStateFlow()

    /** The activity consumes the approval right before firing the system dialog. */
    fun onApprovalConsumed() {
        _pendingApproval.value = null
    }

    init {
        viewModelScope.launch {
            try {
                lifecycle.refresh(force = true)
            } catch (e: Throwable) {
                logger.w(TAG, "Startup media purge/refresh warning: ${e.message}")
            }
        }
    }

    private val query = MutableStateFlow("")
    private val selectedFolder = MutableStateFlow<Folder?>(null)
    private val _userMessage = MutableStateFlow<UserMessage?>(null)
    val userMessage: StateFlow<UserMessage?> = _userMessage.asStateFlow()

    val userSettings: StateFlow<UserSettings> = settings.userSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val videoSortOption: StateFlow<com.excavplayer.domain.model.VideoSortOption> = userSettings
        .map { it.videoSortOption }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.excavplayer.domain.model.VideoSortOption.TITLE_ASC)

    fun setVideoSortOption(option: com.excavplayer.domain.model.VideoSortOption) {
        viewModelScope.launch {
            settings.updateVideoSortOption(option)
        }
    }

    val updateState: StateFlow<UpdateState> = updateManager.updateState

    val pagedVideos: kotlinx.coroutines.flow.Flow<PagingData<Video>> = library.observePagedVideos()
        .cachedIn(viewModelScope)

    private val derivedLibrary = combine(
        library.observeVideos(),
        library.observeFolders()
    ) { videos, folders ->
        val derived = LibraryDerivation.derive(videos, folders)
        val folderTree = FolderTreeManager.buildTree(videos)
        val searchableVideos = videos.sortedWith(NaturalVideoComparator)
        DerivedLibrarySnapshot(
            videos = videos,
            folders = folders,
            groups = derived.groups,
            folderVideosMap = derived.folderVideosMap,
            folderTree = folderTree,
            searchableVideos = searchableVideos
        )
    }
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val searchCacheLock = Any()
    private var lastSearchUniverse: List<Video> = emptyList()
    private val searchResultCache = LruCache<String, List<Video>>(32)

    @OptIn(FlowPreview::class)
    private val searchResults = combine(
        query.debounce { value -> if (value.isBlank()) 0L else 100L },
        derivedLibrary
    ) { rawQuery, snapshot ->
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            val cacheKey = trimmed.lowercase()
            val universe = snapshot.searchableVideos
            synchronized(searchCacheLock) {
                if (lastSearchUniverse !== universe) {
                    searchResultCache.evictAll()
                    lastSearchUniverse = universe
                }
                searchResultCache.get(cacheKey)?.let { return@combine it }
            }
            val matched = universe.filter { video ->
                video.displayName.contains(trimmed, ignoreCase = true)
            }
            synchronized(searchCacheLock) {
                if (lastSearchUniverse === universe) {
                    searchResultCache.put(cacheKey, matched)
                }
            }
            matched
        }
    }.flowOn(Dispatchers.Default)

    private val folderVideos = selectedFolder.flatMapLatest { folder ->
        folder?.let { library.observeVideosInFolder(it.path) } ?: flowOf(emptyList())
    }

    @Suppress("UNCHECKED_CAST")
    val libraryState: StateFlow<LibraryUiState> = combine(
        derivedLibrary,
        library.observeContinueWatching(),
        query,
        searchResults,
        selectedFolder,
        folderVideos,
        settings.userSettings
    ) { values ->
        val snapshot = values[0] as DerivedLibrarySnapshot
        val continueWatching = values[1] as List<Video>
        val searchQuery = values[2] as String
        val searchResultsList = values[3] as List<Video>
        val currentFolder = values[4] as Folder?
        val currentFolderVideos = values[5] as List<Video>

        val folderMap = snapshot.folderVideosMap
        val resolvedFolderVideos = if (currentFolderVideos.isNotEmpty()) {
            currentFolderVideos
        } else if (currentFolder != null) {
            val norm = LibraryDerivation.normalizeFolderPath(currentFolder.path)
            folderMap[norm] ?: folderMap[currentFolder.name.lowercase()].orEmpty()
        } else {
            emptyList()
        }

        LibraryUiState(
            videos = snapshot.videos,
            continueWatching = continueWatching,
            folders = snapshot.folders,
            groups = snapshot.groups,
            folderVideosMap = folderMap,
            folderTree = snapshot.folderTree,
            searchQuery = searchQuery,
            searchResults = searchResultsList,
            selectedFolder = currentFolder,
            folderVideos = resolvedFolderVideos,
            loading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    val playerState = player.state
    val queueState = queue.state

    fun setSearchQuery(value: String) {
        logger.d(TAG, "Search query updated: $value")
        query.value = value
    }

    fun openFolder(folder: Folder) {
        logger.i(TAG, "Opening folder: ${folder.name} (${folder.path})")
        selectedFolder.value = folder
        setLastOpenedFolder(folder.path)
    }

    fun closeFolder() {
        logger.d(TAG, "Closing active folder view")
        selectedFolder.value = null
        setLastOpenedFolder(null)
    }

    fun setLastOpenedFolder(path: String?) {
        viewModelScope.launch {
            settings.updateLastOpenedFolder(path)
        }
    }

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun refreshLibrary() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                logger.i(TAG, "User requested media library refresh")
                when (val result = lifecycle.refresh(force = true)) {
                    is ExcavResult.Success -> {
                        // Refreshed silently without toast banner
                    }
                    is ExcavResult.Error -> {
                        logger.e(TAG, "Failed to refresh library", result.exception)
                        showMessage("Failed to sync media: ${result.message ?: result.exception.localizedMessage ?: "Unknown error"}", isError = true)
                    }
                    is ExcavResult.Loading -> Unit
                }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private val _isPlayerOpen = MutableStateFlow(false)
    val isPlayerOpen: StateFlow<Boolean> = _isPlayerOpen.asStateFlow()

    fun setPlayerOpen(open: Boolean) {
        _isPlayerOpen.value = open
    }

    fun play(video: Video, contextList: List<Video>? = null) {
        logger.i(TAG, "play() invoked for video: ${video.displayName} [id=${video.id}]")
        _isPlayerOpen.value = true
        val state = libraryState.value
        // Resolve the context centrally: continue-watching, search, and external
        // intents pass no list, so the queue must be rebuilt from the library.
        // Resolving here (group first, then folder, then library) keeps those
        // entry points from silently collapsing to a single-item queue.
        val activeList = if (!contextList.isNullOrEmpty()) {
            contextList
        } else {
            LibraryDerivation.resolvePlaybackContext(video, state.groups, state.videos)
        }
        val items = if (activeList.any { it.id == video.id }) activeList else listOf(video)
        val index = items.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
        queue.setQueue(items, index)
        player.playNow(video, video.resumePositionMs)
    }

    fun playQueueItem(index: Int) {
        logger.i(TAG, "playQueueItem at index: $index")
        val video = queue.moveTo(index)
        if (video != null) {
            player.playNow(video, video.resumePositionMs)
        } else {
            logger.w(TAG, "Queue item at index $index was null")
        }
    }

    fun renameVideo(video: Video, newName: String) {
        viewModelScope.launch {
            if (newName.isBlank()) {
                showMessage("Video title cannot be empty", isError = true)
                return@launch
            }
            logger.i(TAG, "renameVideo: ${video.id} to $newName")
            when (val res = library.renameVideo(video.id, newName.trim())) {
                is ExcavResult.Success -> showMessage("Video renamed successfully")
                is ExcavResult.Error -> showMessage("Failed to rename video: ${res.message ?: "Unknown error"}", isError = true)
                else -> Unit
            }
        }
    }

    fun deleteVideo(video: Video) {
        deleteVideos(listOf(video))
    }

    fun deleteVideos(videos: List<Video>) {
        viewModelScope.launch {
            if (videos.isEmpty()) return@launch
            logger.i(TAG, "deleteVideos: ${videos.size} items")

            when (val outcome = lifecycle.deleteVideos(videos)) {
                is DeleteOutcome.ApprovalRequired -> _pendingApproval.value = outcome
                is DeleteOutcome.Deleted -> {
                    onlineSubtitleRepository.deleteDownloadedSubtitlesAndCacheForVideos(outcome.videoIds)
                    showMessage("${videos.size} ${if (videos.size == 1) "video" else "videos"} deleted")
                }
                is DeleteOutcome.Partial -> {
                    onlineSubtitleRepository.deleteDownloadedSubtitlesAndCacheForVideos(outcome.deletedIds)
                    showMessage("Deleted ${outcome.deletedIds.size} of ${videos.size} videos")
                }
            }
        }
    }

    fun onDeleteConfirmed(videoIds: List<String>) {
        viewModelScope.launch {
            _pendingApproval.value = null
            logger.i(TAG, "onDeleteConfirmed for ${videoIds.size} videos")
            when (val res = lifecycle.finalizeApprovedDeletion(videoIds)) {
                is ExcavResult.Success -> {
                    onlineSubtitleRepository.deleteDownloadedSubtitlesAndCacheForVideos(videoIds)
                    showMessage("${videoIds.size} ${if (videoIds.size == 1) "video" else "videos"} deleted")
                }
                is ExcavResult.Error -> {
                    showMessage("Failed to update library after deletion: ${res.message}", isError = true)
                }
                else -> Unit
            }
        }
    }

    /**
     * Folder deletion: descendants come from the fresh library state via the
     * folder-path prefix match, then the whole batch goes through the same
     * deleteVideos pipeline. No stale folder-videos map involved.
     */
    fun deleteFolders(folders: List<Folder>) {
        viewModelScope.launch {
            if (folders.isEmpty()) return@launch
            logger.i(TAG, "deleteFolders: ${folders.size} folders")
            val allVids = mutableListOf<Video>()
            val allLibraryVideos = libraryState.value.videos
            for (f in folders) {
                val normP = LibraryDerivation.normalizeFolderPath(f.path)
                val matching = allLibraryVideos.filter {
                    val vNorm = LibraryDerivation.normalizeFolderPath(it.folderPath)
                    vNorm == normP || vNorm.startsWith("$normP/")
                }
                allVids.addAll(matching)
            }
            val distinctVids = allVids.distinctBy { it.id }
            if (distinctVids.isNotEmpty()) {
                deleteVideos(distinctVids)
            } else {
                showMessage("No videos to delete in selected folders")
            }
        }
    }

    fun renameFolder(folder: Folder, newName: String) {
        viewModelScope.launch {
            val clean = newName.trim()
            if (clean.isBlank()) {
                showMessage("Folder name cannot be empty", isError = true)
                return@launch
            }
            try {
                val oldDir = java.io.File(folder.path)
                if (oldDir.exists() && oldDir.isDirectory) {
                    val parent = oldDir.parentFile ?: java.io.File("/storage/emulated/0")
                    val newDir = java.io.File(parent, clean)
                    val renamed = oldDir.renameTo(newDir)
                    if (renamed) {
                        library.refresh()
                        showMessage("Folder renamed successfully")
                        return@launch
                    }
                }
                showMessage("Could not rename folder (protected by Android storage restrictions)", isError = true)
            } catch (e: SecurityException) {
                logger.e(TAG, "SecurityException renaming folder", e)
                showMessage("Permission denied by system storage", isError = true)
            } catch (e: Exception) {
                logger.e(TAG, "Error renaming folder", e)
                showMessage("Error renaming folder: ${e.message}", isError = true)
            }
        }
    }



    fun reorderQueue(from: Int, to: Int) {
        logger.d(TAG, "Reordering queue from $from to $to")
        queue.moveItem(from, to)
    }

    // Settings actions
    fun setAutoResume(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateAutoResume(enabled)
        }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            settings.updatePlaybackSpeed(speed)
        }
    }

    fun setDefaultRepeatMode(mode: RepeatMode) {
        viewModelScope.launch {
            settings.updateDefaultRepeatMode(mode)
        }
    }

    fun setResumeThreshold(threshold: Float) {
        viewModelScope.launch {
            settings.updateResumeThreshold(threshold)
        }
    }

    fun setDoubleTapSeekSeconds(seconds: Int) {
        viewModelScope.launch {
            settings.updateDoubleTapSeekSeconds(seconds)
        }
    }

    fun setPreferredSubtitleLanguage(lang: String?) {
        viewModelScope.launch {
            settings.updatePreferredSubtitleLanguage(lang)
        }
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateSubtitlesEnabled(enabled)
        }
    }

    fun setPreferredAudioLanguage(lang: String?) {
        viewModelScope.launch {
            settings.updatePreferredAudioLanguage(lang)
        }
    }

    fun setSubtitleTextSize(size: String) {
        viewModelScope.launch {
            settings.updateSubtitleTextSize(size)
        }
    }

    fun setSubtitleTextColor(color: String) {
        viewModelScope.launch {
            settings.updateSubtitleTextColor(color)
        }
    }

    fun setSubtitleBackgroundStyle(style: String) {
        viewModelScope.launch {
            settings.updateSubtitleBackgroundStyle(style)
        }
    }

    fun setAutoplayNext(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateAutoplayNext(enabled)
        }
    }

    fun setContinueWatching(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateContinueWatching(enabled)
        }
    }

    fun dismissFromContinueWatching(videoId: String) {
        viewModelScope.launch {
            logger.i(TAG, "dismissFromContinueWatching: $videoId")
            library.dismissFromContinueWatching(videoId)
            showMessage("Removed from Continue Watching")
        }
    }

    fun setDefaultScreenOrientation(orientation: String) {
        viewModelScope.launch {
            settings.updateDefaultScreenOrientation(orientation)
        }
    }

    fun setDefaultMediaFit(fit: String) {
        viewModelScope.launch {
            settings.updateDefaultMediaFit(fit)
        }
    }

    fun setBrightnessGesture(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateBrightnessGesture(enabled)
        }
    }

    fun setVolumeGesture(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateVolumeGesture(enabled)
        }
    }

    fun setSubtitlePosition(percentY: Float) {
        viewModelScope.launch {
            settings.updateSubtitlePosition(percentY)
        }
    }

    fun setAutoRescanOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateAutoRescanOnLaunch(enabled)
        }
    }

    fun setHeadsetDetection(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateHeadsetDetection(enabled)
        }
    }

    fun setStopOnScreenOff(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateStopOnScreenOff(enabled)
        }
    }

    fun setHardwareAcceleration(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateHardwareAcceleration(enabled)
        }
    }

    fun setHardwareAccelerationMode(mode: String) {
        viewModelScope.launch {
            settings.updateHardwareAccelerationMode(mode)
        }
    }

    fun setDialogueBoost(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateDialogueBoost(enabled)
        }
    }

    fun setMatchDisplayRefreshRate(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateMatchDisplayRefreshRate(enabled)
        }
    }

    fun setHdrBrightness(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateHdrBrightness(enabled)
        }
    }

    fun setLiquidGlassEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateLiquidGlassEnabled(enabled)
        }
    }

    fun setRemoveDynamicBlur(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateRemoveDynamicBlur(enabled)
        }
    }

    fun setRemoveAllAnimations(enabled: Boolean) {
        viewModelScope.launch {
            settings.updateRemoveAllAnimations(enabled)
        }
    }

    fun setHoldToFastForwardSpeed(speed: Int) {
        viewModelScope.launch {
            settings.updateHoldToFastForwardSpeed(speed)
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        player.setVideoEqualizerEnabled(enabled)
    }

    fun setEqualizerPreset(preset: String) {
        player.setVideoEqualizerPreset(preset)
    }

    fun setEqualizerBandLevels(levels: String) {
        player.setVideoEqualizerBandLevels(levels)
    }

    fun setBassBoostStrength(strength: Int) {
        player.setVideoEqualizerBassStrength(strength)
    }

    fun showMessage(text: String, isError: Boolean = false, actionLabel: String? = null) {
        _userMessage.value = UserMessage(message = text, isError = isError, actionLabel = actionLabel)
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    // Update methods
    fun checkForUpdates(isManualCheck: Boolean = false) {
        viewModelScope.launch {
            logger.i(TAG, "Checking for updates (manual: $isManualCheck)")
            val result = updateManager.checkForUpdates(isManualCheck)
            if (result is UpdateState.UpToDate && isManualCheck) {
                showMessage("You're on the latest version!")
            } else if (result is UpdateState.Error && isManualCheck) {
                showMessage(result.message, isError = true)
            }
        }
    }

    private var updateDownloadJob: Job? = null

    fun downloadAndInstallUpdate(asset: GitHubAsset) {
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            updateManager.downloadAndInstallUpdate(asset)
        }
    }

    fun dismissUpdate() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateManager.dismissUpdate()
    }

    fun installApk(file: File) {
        updateManager.installApk(file)
    }

    fun setSubtitleDelay(delayMs: Long) {
        player.setSubtitleDelay(delayMs)
    }

    // -------------------------------------------------------------------------------------
    // Online Subtitle Search & Download
    // -------------------------------------------------------------------------------------
    private val _onlineSubtitleState = MutableStateFlow(OnlineSubtitleUiState())
    val onlineSubtitleState: StateFlow<OnlineSubtitleUiState> = _onlineSubtitleState.asStateFlow()

    private var onlineSearchJob: Job? = null

    fun prepareOnlineSubtitleForVideo(video: Video) {
        val current = _onlineSubtitleState.value
        if (current.videoId == video.id) return
        onlineSearchJob?.cancel()
        val prefilled = video.cleanedTitle.ifBlank { cleanVideoTitleForSubtitles(video.displayName).formatted }
        _onlineSubtitleState.value = OnlineSubtitleUiState(
            videoId = video.id,
            query = prefilled
        )
    }

    fun updateOnlineSubtitleQuery(newQuery: String) {
        if (newQuery.isEmpty()) {
            clearOnlineSubtitleQuery()
            return
        }
        _onlineSubtitleState.update { state ->
            state.copy(
                query = newQuery,
                errorMessage = null
            )
        }
    }

    fun clearOnlineSubtitleQuery() {
        onlineSearchJob?.cancel()
        _onlineSubtitleState.update {
            it.copy(
                query = "",
                hasSearched = false,
                isSearching = false,
                results = emptyList(),
                selectedResultId = null,
                errorMessage = null
            )
        }
    }

    fun searchOnlineSubtitles(video: Video?) {
        val q = _onlineSubtitleState.value.query.trim()
        if (q.isBlank() || _onlineSubtitleState.value.isSearching) return

        onlineSearchJob?.cancel()
        onlineSearchJob = viewModelScope.launch {
            _onlineSubtitleState.update {
                it.copy(
                    videoId = video?.id ?: it.videoId,
                    isSearching = true,
                    hasSearched = true,
                    results = emptyList(),
                    selectedResultId = null,
                    errorMessage = null
                )
            }

            try {
                onlineSubtitleRepository.streamEnglishSubtitles(video?.id, q).collect { event ->
                    when (event) {
                        is OnlineSubtitleStreamEvent.Partial -> {
                            _onlineSubtitleState.update { state ->
                                state.copy(
                                    results = event.items,
                                    errorMessage = null
                                )
                            }
                        }
                        is OnlineSubtitleStreamEvent.Completed -> {
                            when (val outcome = event.outcome) {
                                is SubtitleSearchOutcome.Results -> {
                                    _onlineSubtitleState.update {
                                        it.copy(
                                            isSearching = false,
                                            results = outcome.items,
                                            selectedResultId = null,
                                            errorMessage = null
                                        )
                                    }
                                }
                                is SubtitleSearchOutcome.NoResults -> {
                                    _onlineSubtitleState.update {
                                        it.copy(
                                            isSearching = false,
                                            results = emptyList(),
                                            selectedResultId = null,
                                            errorMessage = null
                                        )
                                    }
                                }
                                is SubtitleSearchOutcome.NetworkError -> {
                                    _onlineSubtitleState.update {
                                        it.copy(
                                            isSearching = false,
                                            results = emptyList(),
                                            selectedResultId = null,
                                            errorMessage = "No internet connection"
                                        )
                                    }
                                }
                                is SubtitleSearchOutcome.ParseError -> {
                                    _onlineSubtitleState.update {
                                        it.copy(
                                            isSearching = false,
                                            results = emptyList(),
                                            selectedResultId = null,
                                            errorMessage = "Unable to load subtitles right now."
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _onlineSubtitleState.update {
                    it.copy(
                        isSearching = false,
                        results = emptyList(),
                        selectedResultId = null,
                        errorMessage = if (t is java.io.IOException) "No internet connection" else "Unable to load subtitles right now."
                    )
                }
            } finally {
                _onlineSubtitleState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun toggleOnlineSubtitleSelection(resultId: String) {
        _onlineSubtitleState.update { state ->
            val nextId = if (state.selectedResultId == resultId) null else resultId
            state.copy(selectedResultId = nextId)
        }
    }

    fun downloadSelectedOnlineSubtitle(video: Video?, onSuccess: () -> Unit = {}) {
        val state = _onlineSubtitleState.value
        val selectedId = state.selectedResultId ?: return
        val selectedResult = state.results.firstOrNull { it.id == selectedId } ?: return
        if (state.isDownloading) return
        val targetVideoId = video?.id

        viewModelScope.launch {
            _onlineSubtitleState.update { it.copy(isDownloading = true, errorMessage = null) }
            try {
                val result = subtitleDownloader.downloadToExcavPlayerFolder(
                    result = selectedResult,
                    videoTitle = video?.displayName ?: state.query
                )
                result.onSuccess { downloaded ->
                    onlineSubtitleRepository.recordDownloadedSubtitle(targetVideoId, selectedResult, downloaded)
                    val activeVideoId = player.state.value.currentVideo?.id
                    if (targetVideoId == null || activeVideoId == targetVideoId) {
                        player.addExternalSubtitle(
                            uri = downloaded.uriString,
                            label = downloaded.label,
                            mimeType = downloaded.mimeType
                        )
                    }
                    _onlineSubtitleState.update {
                        it.copy(isDownloading = false, errorMessage = null)
                    }
                    showMessage("Subtitle downloaded to Downloads/ExcavPlayer")
                    onSuccess()
                }.onFailure { err ->
                    _onlineSubtitleState.update {
                        it.copy(
                            isDownloading = false,
                            errorMessage = err.message ?: "Download failed."
                        )
                    }
                }
            } finally {
                _onlineSubtitleState.update { it.copy(isDownloading = false) }
            }
        }
    }
}
