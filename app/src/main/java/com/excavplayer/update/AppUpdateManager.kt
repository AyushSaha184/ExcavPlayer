package com.excavplayer.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.excavplayer.BuildConfig
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long = 0L,
    @SerialName("content_type") val contentType: String? = null
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpdateAvailable(
        val release: GitHubRelease,
        val currentVersion: String,
        val newVersion: String,
        val apkAsset: GitHubAsset?
    ) : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progress: Float
    ) : UpdateState
    data class Installing(val progress: Float = 1f) : UpdateState
    data class ReadyToInstall(val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) {
    companion object {
        private const val TAG = "AppUpdateManager"
        private const val GITHUB_RELEASES_API = "https://api.github.com/repos/AyushSaha184/ExcavPlayer/releases/latest"
        const val GITHUB_REPO_URL = "https://github.com/AyushSaha184/ExcavPlayer"
        private const val AUTO_CHECK_COOLDOWN_MS = 4 * 60 * 60 * 1000L // 4 hours
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val installScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private var lastCheckTimestamp = 0L
    private var cachedRelease: GitHubRelease? = null

    @Volatile
    private var activeConnection: HttpURLConnection? = null
    @Volatile
    private var activeApkFile: File? = null
    @Volatile
    private var isDownloadCancelled = false

    suspend fun checkForUpdates(isManualCheck: Boolean = false): UpdateState = withContext(dispatchers.io) {
        val now = System.currentTimeMillis()
        if (!isManualCheck && (now - lastCheckTimestamp < AUTO_CHECK_COOLDOWN_MS) && _updateState.value != UpdateState.Idle) {
            logger.d(TAG, "Skipping auto-update check (cached result is fresh)")
            return@withContext _updateState.value
        }

        logger.i(TAG, "Checking for updates at $GITHUB_RELEASES_API")
        _updateState.value = UpdateState.Checking

        try {
            val url = URL(GITHUB_RELEASES_API)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github.v3+json")
                setRequestProperty("User-Agent", "ExcavPlayer-${BuildConfig.VERSION_NAME}")
                connectTimeout = 10_000
                readTimeout = 10_000
            }

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val responseBody = connection.inputStream.bufferedReader().use { it.readText() }
                val release = json.decodeFromString<GitHubRelease>(responseBody)
                lastCheckTimestamp = now
                cachedRelease = release

                val currentVersion = BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V").trim()
                val remoteVersion = release.tagName.removePrefix("v").removePrefix("V").trim()

                logger.i(TAG, "Current version: $currentVersion, Latest remote version: $remoteVersion")

                if (isNewerVersion(remoteVersion, currentVersion)) {
                    val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    val state = UpdateState.UpdateAvailable(
                        release = release,
                        currentVersion = currentVersion,
                        newVersion = remoteVersion,
                        apkAsset = apkAsset
                    )
                    _updateState.value = state
                    return@withContext state
                } else {
                    val state = if (isManualCheck) UpdateState.UpToDate else UpdateState.Idle
                    _updateState.value = state
                    return@withContext state
                }
            } else {
                logger.w(TAG, "Failed to fetch updates, HTTP response: ${connection.responseCode}")
                val state = if (isManualCheck) UpdateState.Error("Failed to check for updates (HTTP ${connection.responseCode})") else UpdateState.Idle
                _updateState.value = state
                return@withContext state
            }
        } catch (e: Exception) {
            logger.e(TAG, "Error checking for updates", e)
            val state = if (isManualCheck) UpdateState.Error("Network error checking for updates") else UpdateState.Idle
            _updateState.value = state
            return@withContext state
        }
    }

    init {
        cleanUpdateCache()
    }

    fun cleanUpdateCache() {
        try {
            val downloadDir = File(context.cacheDir, "updates")
            if (downloadDir.exists()) {
                downloadDir.listFiles()?.forEach { it.delete() }
            }
        } catch (e: Exception) {
            logger.e(TAG, "Failed to clean update cache", e)
        }
    }

    suspend fun downloadAndInstallUpdate(asset: GitHubAsset, onProgress: ((Float, Long, Long) -> Unit)? = null) = withContext(dispatchers.io) {
        val downloadDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(downloadDir, "ExcavPlayer_${asset.name}")
        activeApkFile = apkFile
        isDownloadCancelled = false

        try {
            logger.i(TAG, "Starting download of APK: ${asset.browserDownloadUrl}")
            _updateState.value = UpdateState.Downloading(0L, asset.size, 0f)

            if (apkFile.exists()) apkFile.delete()

            var currentUrl = asset.browserDownloadUrl
            var connection: HttpURLConnection? = null
            var redirectCount = 0

            while (redirectCount < 5 && !isDownloadCancelled && coroutineContext.isActive) {
                val url = URL(currentUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ExcavPlayer-${BuildConfig.VERSION_NAME}")
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }
                activeConnection = conn
                val code = conn.responseCode
                if (code in listOf(HttpURLConnection.HTTP_MOVED_PERM, HttpURLConnection.HTTP_MOVED_TEMP, 307, 308)) {
                    val location = conn.getHeaderField("Location")
                    if (!location.isNullOrEmpty()) {
                        currentUrl = location
                        redirectCount++
                        conn.disconnect()
                        activeConnection = null
                        continue
                    }
                }
                connection = conn
                break
            }

            if (isDownloadCancelled || !coroutineContext.isActive) {
                logger.i(TAG, "Download cancelled before streaming started")
                try { connection?.disconnect() } catch (_: Exception) {}
                try { if (apkFile.exists()) apkFile.delete() } catch (_: Exception) {}
                _updateState.value = UpdateState.Idle
                return@withContext
            }

            val finalConnection = connection ?: throw IllegalStateException("Could not establish connection")
            activeConnection = finalConnection
            val totalLength = if (finalConnection.contentLengthLong > 0) finalConnection.contentLengthLong else asset.size

            finalConnection.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var bytesRead = 0
                    var totalDownloaded = 0L

                    while (!isDownloadCancelled && coroutineContext.isActive && input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        totalDownloaded += bytesRead
                        if (isDownloadCancelled || !coroutineContext.isActive) break
                        val progress = if (totalLength > 0) totalDownloaded.toFloat() / totalLength.toFloat() else 0f
                        _updateState.value = UpdateState.Downloading(totalDownloaded, totalLength, progress)
                        onProgress?.invoke(progress, totalDownloaded, totalLength)
                    }
                    output.flush()
                }
            }

            if (isDownloadCancelled || !coroutineContext.isActive) {
                logger.i(TAG, "Download cancelled during stream; cleaned up partial APK")
                try { if (apkFile.exists()) apkFile.delete() } catch (_: Exception) {}
                _updateState.value = UpdateState.Idle
                return@withContext
            }

            logger.i(TAG, "APK download completed: ${apkFile.absolutePath} (${apkFile.length()} bytes)")
            _updateState.value = UpdateState.Installing(1f)
            installApkInternal(apkFile)
        } catch (e: Exception) {
            if (isDownloadCancelled || e is CancellationException) {
                logger.i(TAG, "Update download cancelled by user")
                try { if (apkFile.exists()) apkFile.delete() } catch (_: Exception) {}
                _updateState.value = UpdateState.Idle
            } else {
                logger.e(TAG, "Failed to download update APK", e)
                _updateState.value = UpdateState.Error("Failed to download update: ${e.localizedMessage ?: "Unknown error"}")
            }
        } finally {
            try { activeConnection?.disconnect() } catch (_: Exception) {}
            activeConnection = null
            activeApkFile = null
        }
    }

    fun installApk(apkFile: File) {
        installScope.launch {
            installApkInternal(apkFile)
        }
    }

    private fun installApkInternal(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            _updateState.value = UpdateState.Installing(1f)
            if (installViaPackageInstaller(apkFile)) {
                return
            }
        }
        _updateState.value = UpdateState.Idle
        launchLegacyInstallerIntent(apkFile)
    }

    private fun installViaPackageInstaller(apkFile: File): Boolean {
        val packageInstaller = context.packageManager.packageInstaller
        var sessionId = -1
        var session: PackageInstaller.Session? = null
        var statusReceiver: BroadcastReceiver? = null
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (apkFile.length() > 0L) {
                    setSize(apkFile.length())
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    setRequestUpdateOwnership(true)
                }
            }

            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            FileInputStream(apkFile).use { input ->
                session.openWrite("update_base.apk", 0L, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }

            val action = "${context.packageName}.ACTION_PACKAGE_INSTALL_STATUS.$sessionId"
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    runCatching { context.unregisterReceiver(this) }
                    intent ?: return
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    when (status) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            logger.i(TAG, "Update requires user confirmation; launching OS installer sheet")
                            _updateState.value = UpdateState.Idle
                            val confirmIntent = IntentCompat.getParcelableExtra(
                                intent,
                                Intent.EXTRA_INTENT,
                                Intent::class.java
                            )
                            if (confirmIntent != null) {
                                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(confirmIntent) }
                                    .onFailure {
                                        logger.w(TAG, "Failed confirmation intent (${it.message}); using legacy installer")
                                        launchLegacyInstallerIntent(apkFile)
                                    }
                            } else {
                                launchLegacyInstallerIntent(apkFile)
                            }
                        }
                        PackageInstaller.STATUS_SUCCESS -> {
                            logger.i(TAG, "PackageInstaller update succeeded")
                            runCatching { if (apkFile.exists()) apkFile.delete() }
                            _updateState.value = UpdateState.Idle
                        }
                        PackageInstaller.STATUS_FAILURE_ABORTED -> {
                            logger.i(TAG, "PackageInstaller update cancelled by user: $statusMessage")
                            _updateState.value = UpdateState.Idle
                        }
                        else -> {
                            logger.w(TAG, "PackageInstaller status=$status ($statusMessage); falling back to ACTION_VIEW")
                            _updateState.value = UpdateState.Idle
                            launchLegacyInstallerIntent(apkFile)
                        }
                    }
                }
            }
            statusReceiver = receiver

            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

            val callbackIntent = Intent(action).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
            session.commit(pendingIntent.intentSender)
            session.close()
            session = null
            true
        } catch (e: Exception) {
            logger.w(TAG, "PackageInstaller session failed (${e.message}); falling back to ACTION_VIEW")
            statusReceiver?.let { runCatching { context.unregisterReceiver(it) } }
            runCatching { session?.abandon() }
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            false
        }
    }

    private fun launchLegacyInstallerIntent(apkFile: File) {
        try {
            logger.i(TAG, "Launching legacy APK installer for: ${apkFile.absolutePath}")
            apkFile.deleteOnExit()
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            logger.e(TAG, "Failed to launch package installer", e)
            _updateState.value = UpdateState.Error("Failed to launch package installer: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    fun cancelDownload() {
        isDownloadCancelled = true
        try {
            activeConnection?.disconnect()
        } catch (e: Exception) {
            logger.e(TAG, "Error disconnecting update connection", e)
        }
        activeConnection = null
        try {
            activeApkFile?.let { if (it.exists()) it.delete() }
        } catch (e: Exception) {
            logger.e(TAG, "Error deleting partial APK file", e)
        }
        activeApkFile = null
        _updateState.value = UpdateState.Idle
    }

    fun dismissUpdate() {
        cancelDownload()
    }

    private fun isNewerVersion(remote: String, current: String): Boolean {
        if (remote == current) return false
        val remoteParts = remote.split(".").mapNotNull { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() }
        val currentParts = current.split(".").mapNotNull { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() }

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }
}
