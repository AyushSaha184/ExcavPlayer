package com.excavplayer

import android.Manifest
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.excavplayer.ui.ExcavViewModel
import com.excavplayer.ui.navigation.ExcavApp
import com.excavplayer.ui.theme.ExcavTheme
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.PowerManager
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.data.database.mapper.toDomain
import com.excavplayer.library.VideoLibrary
import com.excavplayer.media.thumbnail.ThumbnailLoader
import com.excavplayer.player.core.PlayerController
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.excavplayer.ui.components.LocalAppBackdrop
import com.excavplayer.ui.components.LocalLiquidGlassEnabled
import com.excavplayer.ui.components.isGlassSupported
import com.excavplayer.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.excavplayer.player.playback.PipHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playerController: PlayerController

    @Inject
    lateinit var pipHelper: PipHelper

    @Inject
    lateinit var thumbnailLoader: ThumbnailLoader

    @Inject
    lateinit var seekPreviewLoader: com.excavplayer.media.thumbnail.SeekPreviewLoader

    @Inject
    lateinit var logger: AppLogger

    @Inject
    lateinit var videoLifecycle: com.excavplayer.domain.lifecycle.VideoLifecycle

    private var pendingDeleteIds: List<String> = emptyList()

    private val deleteMediaLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            viewModel.onDeleteConfirmed(pendingDeleteIds)
        }
        pendingDeleteIds = emptyList()
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                val state = playerController.state.value
                val stopOnScreenOff = viewModel.userSettings.value.stopOnScreenOff
                if (!state.isBackgroundAudio && stopOnScreenOff) {
                    logger.i("MainActivity", "Screen turned off while background audio is disabled and stopOnScreenOff is enabled -> pausing playback")
                    playerController.pause()
                } else {
                    logger.i("MainActivity", "Screen turned off (isBackgroundAudio=${state.isBackgroundAudio}, stopOnScreenOff=$stopOnScreenOff) -> continuing playback")
                }
            }
        }
    }


    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.entries.all { it.value }
        if (granted) {
            logger.i("MainActivity", "Permissions granted, triggering media sync")
            val isExternalLaunch = intent?.action == Intent.ACTION_VIEW || intent?.action == Intent.ACTION_SEND
            if (!isExternalLaunch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    manageAllFilesLauncher.launch(intent)
                } catch (_: Exception) {
                    try {
                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        manageAllFilesLauncher.launch(intent)
                    } catch (_: Exception) {}
                }
            }
            if (isExternalLaunch) {
                handleIncomingIntent(intent)
            }
            fullLibraryRefresh()
        } else {
            logger.w("MainActivity", "Some permissions were denied: $permissions")
        }
    }

    private val manageAllFilesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && android.os.Environment.isExternalStorageManager()) {
            logger.i("MainActivity", "All files access granted, triggering media sync")
            fullLibraryRefresh()
        }
    }

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Throwable) {}
        val cleanName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':').orEmpty()
        val ext = cleanName.substringAfterLast('.', "").lowercase()
        val mimeType = when (ext) {
            "srt" -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
            "vtt" -> androidx.media3.common.MimeTypes.TEXT_VTT
            "ssa", "ass" -> androidx.media3.common.MimeTypes.TEXT_SSA
            "ttml", "xml" -> androidx.media3.common.MimeTypes.APPLICATION_TTML
            else -> contentResolver.getType(uri) ?: androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
        }
        val label = if (cleanName.isNotBlank()) cleanName.substringBeforeLast('.') else "External Subtitle"
        playerController.addExternalSubtitle(
            uri = uri.toString(),
            label = label,
            mimeType = mimeType
        )
    }

    private val viewModel: ExcavViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState != null) {
            pendingDeleteIds = savedInstanceState.getStringArrayList("KEY_PENDING_DELETE_IDS")?.toList() ?: emptyList()
        }

        try {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            logger.w("MainActivity", "Failed to register screenOffReceiver: ${e.message}")
        }


        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.pendingApproval.collect { approval ->
                    if (approval != null) {
                        // Consume before launching so the approval fires exactly once
                        viewModel.onApprovalConsumed()
                        pendingDeleteIds = approval.videoIds
                        deleteMediaLauncher.launch(
                            IntentSenderRequest.Builder(approval.senderHandle as IntentSender).build()
                        )
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.isPlayerOpen,
                    playerController.state
                ) { isPlayerOpen, playerState ->
                    Pair(isPlayerOpen, playerState)
                }.collect { (isPlayerOpen, playerState) ->
                    val shouldAutoPip = isPlayerOpen &&
                            playerState.currentVideo != null &&
                            playerState.playback.isPlaying
                    pipHelper.updateAutoPipParams(
                        activity = this@MainActivity,
                        video = playerState.currentVideo,
                        isPlaying = playerState.playback.isPlaying,
                        autoEnter = shouldAutoPip
                    )
                }
            }
        }

        setContent {
            ExcavTheme {
                val settings by viewModel.userSettings.collectAsStateWithLifecycle()
                val isGlass = settings.liquidGlassEnabled && isGlassSupported()
                val removeDynamicBlur = settings.removeDynamicBlur && !isGlass
                val windowBackground = Color.Black
                val paintBackdrop: ContentDrawScope.() -> Unit = remember(windowBackground) {
                    {
                        drawRect(windowBackground)
                        drawContent()
                    }
                }
                val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)

                androidx.compose.runtime.CompositionLocalProvider(
                    LocalLiquidGlassEnabled provides isGlass,
                    com.excavplayer.ui.components.LocalRemoveDynamicBlur provides removeDynamicBlur,
                    com.excavplayer.ui.theme.LocalRemoveAllAnimations provides settings.removeAllAnimations,
                    LocalAppBackdrop provides appBackdrop,
                    com.excavplayer.ui.components.LocalThumbnailLoader provides thumbnailLoader,
                    com.excavplayer.ui.components.LocalSeekPreviewLoader provides seekPreviewLoader
                ) {
                    ExcavApp(viewModel) {
                        subtitlePicker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream"))
                    }
                }
            }
        }

        checkAndRequestPermissions()
        handleIncomingIntent(intent)
        viewModel.checkForUpdates(isManualCheck = false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_VIEW || action == Intent.ACTION_SEND) {
            val dataUri = intent.data
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                })
                ?: return

            // Reject non-video file extensions (e.g. .bin) that arrive via octet-stream MIME
            val fileName = dataUri.lastPathSegment?.substringAfterLast('/') ?: ""
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val mimeType = intent.type ?: ""
            val isVideoMime = mimeType.startsWith("video/")
            if (!isVideoMime && ext.isNotEmpty() &&
                ext !in com.excavplayer.media.discovery.StorageFileScanner.VIDEO_EXTENSIONS
            ) {
                logger.d("MainActivity", "Ignoring non-video file intent: ext=$ext mime=$mimeType")
                return
            }

            logger.i("MainActivity", "Handling external VIEW/SEND intent for: $dataUri")

            // Grant temporary read URI permission across the application components
            try {
                grantUriPermission(packageName, dataUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {}

            lifecycleScope.launch {
                try {
                    val name = dataUri.lastPathSegment?.substringAfterLast('/')?.let { Uri.decode(it) } ?: "External Video"
                    val video = com.excavplayer.domain.model.Video(
                        id = "transient_${java.util.UUID.nameUUIDFromBytes(dataUri.toString().toByteArray())}",
                        uri = dataUri.toString(),
                        displayName = name,
                        mimeType = intent.type ?: "video/*",
                        durationMs = 0L,
                        sizeBytes = 0L,
                        dateAddedSeconds = System.currentTimeMillis() / 1000,
                        dateModifiedSeconds = System.currentTimeMillis() / 1000,
                        width = 0,
                        height = 0,
                        folderName = com.excavplayer.domain.derivation.LibraryDerivation.TRANSIENT_EXTERNAL_FOLDER,
                        folderPath = com.excavplayer.domain.derivation.LibraryDerivation.TRANSIENT_EXTERNAL_FOLDER,
                        relativePath = "",
                        sourceType = com.excavplayer.domain.model.MediaSourceType.LOCAL_DOCUMENT,
                        availability = com.excavplayer.domain.model.MediaAvailability.AVAILABLE
                    )
                    viewModel.play(video)
                    viewModel.setPlayerOpen(true)
                } catch (e: Throwable) {
                    logger.e("MainActivity", "Error handling external intent: ${e.message}", e)
                }
            }
        }
    }

    /** The single full-refresh funnel: purge transient entries, then sync. */
    private fun fullLibraryRefresh() {
        lifecycleScope.launch { videoLifecycle.refresh(force = true) }
    }

    override fun onResume() {
        super.onResume()
        if (checkHasStoragePermission()) {
            fullLibraryRefresh()
        }
    }

    private fun checkHasStoragePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (android.os.Environment.isExternalStorageManager()) return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            requestPermissionsLauncher.launch(missing.toTypedArray())
        } else {
            val isExternalLaunch = intent?.action == Intent.ACTION_VIEW || intent?.action == Intent.ACTION_SEND
            if (!isExternalLaunch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    manageAllFilesLauncher.launch(intent)
                } catch (_: Exception) {
                    try {
                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        manageAllFilesLauncher.launch(intent)
                    } catch (_: Exception) {}
                }
            }
            lifecycleScope.launch { videoLifecycle.refresh(force = false) }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = playerController.state.value
        if (viewModel.isPlayerOpen.value && state.playback.isPlaying && state.currentVideo != null) {
            pipHelper.enterPictureInPicture(this, state.currentVideo, state.playback.isPlaying)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playerController.markInPictureInPicture(isInPictureInPictureMode)
    }

    override fun onStop() {
        super.onStop()
        val state = playerController.state.value
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isScreenOff = powerManager?.isInteractive == false
        val isPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPictureInPictureMode || state.isInPictureInPicture
        } else {
            state.isInPictureInPicture
        }

        // If screen turned off (in normal or PiP mode), pause unless background audio is enabled
        if (isScreenOff) {
            if (!state.isBackgroundAudio) {
                playerController.pause()
            }
        } else if (!isPip && !state.isBackgroundAudio) {
            // Screen is still on, app sent to background without PiP
            playerController.pause()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (pendingDeleteIds.isNotEmpty()) {
            outState.putStringArrayList("KEY_PENDING_DELETE_IDS", ArrayList(pendingDeleteIds))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(screenOffReceiver) }
    }
}
