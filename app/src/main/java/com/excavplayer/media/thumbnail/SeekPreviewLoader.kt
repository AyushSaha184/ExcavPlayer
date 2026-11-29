package com.excavplayer.media.thumbnail

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SeekPreviewLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) : ComponentCallbacks2 {

    companion object {
        private const val TAG = "SeekPreviewLoader"
        const val BUCKET_MS = 3_000L // 3s per storyboard bucket for granular preview
        private const val TARGET_WIDTH = 256
        private const val TARGET_HEIGHT = 144
        private const val MAX_CACHE_ENTRIES = 180
        private const val DISK_CACHE_DIR = "seek_previews_v1"
        private const val MAX_DISK_CACHE_BYTES = 48L * 1024 * 1024
        private const val JPEG_QUALITY = 78
    }

    private val diskCacheScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private var lastPruneTimeMs = 0L

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_CACHE_ENTRIES) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    private val diskCacheDir: File by lazy {
        File(context.cacheDir, DISK_CACHE_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    // Set of cache keys that failed extraction to prevent tight retry loops
    private val failedKeys = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    // Serial lock: Ensure only ONE MediaMetadataRetriever executes at a time
    // to prevent heavy I/O contention with ExoPlayer on slow storage
    private val retrieverMutex = Mutex()

    // Reusable active retriever session to eliminate ~200ms setup overhead on every scrub tick
    private var activeRetriever: MediaMetadataRetriever? = null
    private var activeUriString: String? = null
    private var activeRotation: Int = 0

    init {
        context.registerComponentCallbacks(this)
    }

    fun getFromCache(videoId: String, targetMs: Long): Bitmap? {
        val bucket = targetMs.coerceAtLeast(0L) / BUCKET_MS
        val key = "$videoId:$bucket"
        return memoryCache.get(key)
    }

    fun getNearestFromCache(videoId: String, targetMs: Long): Bitmap? {
        val exact = getFromCache(videoId, targetMs)
        if (exact != null) return exact
        val currentBucket = targetMs.coerceAtLeast(0L) / BUCKET_MS
        for (offset in 1..8) {
            val left = memoryCache.get("$videoId:${currentBucket - offset}")
            if (left != null) return left
            val right = memoryCache.get("$videoId:${currentBucket + offset}")
            if (right != null) return right
        }
        return null
    }

    private fun getOrCreateRetriever(uri: Uri): MediaMetadataRetriever {
        val uriStr = uri.toString()
        val current = activeRetriever
        if (current != null && activeUriString == uriStr) {
            return current
        }

        try {
            activeRetriever?.release()
        } catch (_: Throwable) {}

        val newRetriever = MediaMetadataRetriever()
        val path = uri.path?.let { Uri.decode(it) }
        if (uri.scheme == "file" && path != null) {
            newRetriever.setDataSource(path)
        } else if (uri.scheme == null && uriStr.startsWith("/")) {
            newRetriever.setDataSource(uriStr)
        } else {
            try {
                newRetriever.setDataSource(context, uri)
            } catch (e: Throwable) {
                if (path != null && java.io.File(path).exists()) {
                    newRetriever.setDataSource(path)
                } else {
                    throw e
                }
            }
        }
        val rotationStr = newRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
        activeRotation = rotationStr?.toIntOrNull() ?: 0
        activeRetriever = newRetriever
        activeUriString = uriStr
        return newRetriever
    }

    suspend fun loadPreview(
        videoId: String,
        uri: Uri,
        targetMs: Long,
        durationMs: Long
    ): Bitmap? = withContext(dispatchers.io) {
        if (durationMs <= 0L || videoId.isBlank()) return@withContext null

        val clampedTarget = targetMs.coerceIn(0L, durationMs)
        val bucket = clampedTarget / BUCKET_MS
        val key = "$videoId:$bucket"

        memoryCache.get(key)?.let { return@withContext it }
        if (failedKeys.contains(key)) return@withContext null

        // L2 Disk cache lookup before spinning up MediaMetadataRetriever
        loadFromDiskCache(key)?.let { diskBitmap ->
            memoryCache.put(key, diskBitmap)
            return@withContext diskBitmap
        }

        retrieverMutex.withLock {
            // Re-check caches after acquiring lock
            memoryCache.get(key)?.let { return@withContext it }
            loadFromDiskCache(key)?.let { diskBitmap ->
                memoryCache.put(key, diskBitmap)
                return@withContext diskBitmap
            }
            if (failedKeys.contains(key)) return@withContext null

            try {
                val retriever = getOrCreateRetriever(uri)
                val timeUs = (clampedTarget * 1000L).coerceAtLeast(0L)

                val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        TARGET_WIDTH,
                        TARGET_HEIGHT
                    )
                } else {
                    val full = retriever.getFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    full?.let {
                        val scaled = Bitmap.createScaledBitmap(it, TARGET_WIDTH, TARGET_HEIGHT, true)
                        if (scaled != it) it.recycle()
                        scaled
                    }
                }

                if (rawBitmap != null) {
                    val rotation = activeRotation
                    val rotatedBitmap = if (rotation != 0) {
                        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                        val rotated = Bitmap.createBitmap(
                            rawBitmap,
                            0,
                            0,
                            rawBitmap.width,
                            rawBitmap.height,
                            matrix,
                            true
                        )
                        if (rotated != rawBitmap) rawBitmap.recycle()
                        rotated
                    } else {
                        rawBitmap
                    }

                    // Convert to RGB_565 without alpha to conserve RAM
                    val finalBitmap = if (rotatedBitmap.config != Bitmap.Config.RGB_565) {
                        val rgb565 = rotatedBitmap.copy(Bitmap.Config.RGB_565, false)
                        if (rgb565 != null) {
                            rotatedBitmap.recycle()
                            rgb565
                        } else {
                            rotatedBitmap
                        }
                    } else {
                        rotatedBitmap
                    }

                    memoryCache.put(key, finalBitmap)
                    saveToDiskCacheAsync(key, finalBitmap)
                    finalBitmap
                } else {
                    failedKeys.add(key)
                    null
                }
            } catch (e: Throwable) {
                logger.w(TAG, "Failed to extract seek preview at $clampedTarget ms for video $videoId: ${e.message}")
                failedKeys.add(key)
                releaseRetriever()
                null
            }
        }
    }

    fun releaseRetriever() {
        try {
            activeRetriever?.release()
        } catch (_: Throwable) {}
        activeRetriever = null
        activeUriString = null
    }

    suspend fun prefetchAdjacent(
        videoId: String,
        uri: Uri,
        targetMs: Long,
        durationMs: Long
    ) = withContext(dispatchers.io) {
        if (durationMs <= 0L) return@withContext
        val currentBucket = targetMs.coerceIn(0L, durationMs) / BUCKET_MS
        val prevMs = (currentBucket - 1) * BUCKET_MS
        val nextMs = (currentBucket + 1) * BUCKET_MS

        if (prevMs >= 0L) {
            loadPreview(videoId, uri, prevMs, durationMs)
        }
        if (nextMs <= durationMs) {
            loadPreview(videoId, uri, nextMs, durationMs)
        }
    }

    /**
     * Pre-warms a few coarse storyboard buckets when playback starts so initial scrub ticks hit cache.
     */
    suspend fun prefetchCoarseTimeline(
        videoId: String,
        uri: Uri,
        durationMs: Long
    ) = withContext(dispatchers.io) {
        if (durationMs < 20_000L || videoId.isBlank()) return@withContext
        val fractions = listOf(0.05f, 0.25f, 0.50f, 0.75f)
        for (frac in fractions) {
            val targetMs = (durationMs * frac).toLong()
            val bucket = targetMs / BUCKET_MS
            val key = "$videoId:$bucket"
            if (memoryCache.get(key) != null || diskFileForKey(key).exists()) continue
            loadPreview(videoId, uri, targetMs, durationMs)
        }
    }

    internal fun diskFileForKey(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return File(diskCacheDir, "$hex.jpg")
    }

    private fun loadFromDiskCache(key: String): Bitmap? {
        return runCatching {
            val file = diskFileForKey(key)
            if (!file.exists() || file.length() <= 0L) return null
            file.setLastModified(System.currentTimeMillis())
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun saveToDiskCacheAsync(key: String, bitmap: Bitmap) {
        val copy = runCatching {
            if (!bitmap.isRecycled) bitmap.copy(Bitmap.Config.RGB_565, false) else null
        }.getOrNull() ?: return

        diskCacheScope.launch {
            try {
                val target = diskFileForKey(key)
                if (!target.exists()) {
                    FileOutputStream(target).use { out ->
                        copy.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                    pruneDiskCacheIfNeeded()
                }
            } catch (e: Throwable) {
                logger.d(TAG, "Failed saving seek preview to disk: ${e.message}")
            } finally {
                if (!copy.isRecycled) copy.recycle()
            }
        }
    }

    private fun pruneDiskCacheIfNeeded() {
        val now = System.currentTimeMillis()
        if (now - lastPruneTimeMs < 30_000L) return
        lastPruneTimeMs = now

        val files = diskCacheDir.listFiles() ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_DISK_CACHE_BYTES) return

        val targetBytes = (MAX_DISK_CACHE_BYTES * 0.75).toLong()
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalBytes <= targetBytes) break
            val size = file.length()
            if (file.delete()) totalBytes -= size
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            memoryCache.evictAll()
            failedKeys.clear()
            releaseRetriever()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {}

    @Deprecated("Deprecated in Java", ReplaceWith("Unit"))
    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        memoryCache.evictAll()
        failedKeys.clear()
        releaseRetriever()
    }
}
