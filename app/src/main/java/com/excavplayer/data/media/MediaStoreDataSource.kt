package com.excavplayer.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.data.database.entity.VideoEntity
import com.excavplayer.domain.derivation.LibraryDerivation
import com.excavplayer.domain.model.MediaAvailability
import com.excavplayer.domain.model.MediaSourceType
import com.excavplayer.subtitles.formatDisplayTitle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) {
    private val contentResolver: ContentResolver get() = context.contentResolver

    companion object {
        private const val TAG = "MediaStoreDataSource"
        val VIDEO_COLLECTION_URI: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
    }

    private fun getProjection(): Array<String> {
        val baseProjection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            baseProjection.add(MediaStore.Video.Media.RELATIVE_PATH)
            baseProjection.add(MediaStore.Video.Media.ORIENTATION)
            baseProjection.add(MediaStore.Video.Media.BITRATE)
        }
        @Suppress("DEPRECATION")
        baseProjection.add(MediaStore.Video.Media.DATA)

        return baseProjection.toTypedArray()
    }

    suspend fun queryAllVideosPaged(
        batchSize: Int = 200,
        onBatch: suspend (List<VideoEntity>) -> Unit
    ): Int = withContext(dispatchers.io) {
        var totalCount = 0
        var offset = 0
        var hasMore = true

        val projection = getProjection()
        val selection = buildString {
            append("${MediaStore.Video.Media.SIZE} > 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                append(" AND ${MediaStore.Video.Media.IS_TRASHED} = 0")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                append(" AND ${MediaStore.Video.Media.IS_PENDING} = 0")
            }
        }
        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        while (hasMore) {
            val cursor: Cursor? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val queryArgs = Bundle().apply {
                    putInt(ContentResolver.QUERY_ARG_LIMIT, batchSize)
                    putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(
                        ContentResolver.QUERY_ARG_SORT_COLUMNS,
                        arrayOf(MediaStore.Video.Media.DATE_MODIFIED)
                    )
                    putInt(
                        ContentResolver.QUERY_ARG_SORT_DIRECTION,
                        ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                    )
                }
                contentResolver.query(VIDEO_COLLECTION_URI, projection, queryArgs, null)
            } else {
                val pagedSortOrder = "$sortOrder LIMIT $batchSize OFFSET $offset"
                contentResolver.query(VIDEO_COLLECTION_URI, projection, selection, null, pagedSortOrder)
            }

            cursor?.use { c ->
                val batch = parseCursorBatch(c)
                if (batch.isNotEmpty()) {
                    onBatch(batch)
                    totalCount += batch.size
                    offset += batch.size
                    hasMore = batch.size == batchSize
                } else {
                    hasMore = false
                }
            } ?: run {
                hasMore = false
            }
        }

        logger.d(TAG, "Queried $totalCount videos from MediaStore")
        totalCount
    }

    private fun parseCursorBatch(cursor: Cursor): List<VideoEntity> {
        val videos = mutableListOf<VideoEntity>()

        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameColumn = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
        val durationColumn = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        val sizeColumn = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
        val dateAddedColumn = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
        val dateModifiedColumn = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
        val widthColumn = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
        val heightColumn = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
        val bucketNameColumn = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

        val relativePathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
        } else -1

        val orientationColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cursor.getColumnIndex(MediaStore.Video.Media.ORIENTATION)
        } else -1

        val bitrateColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cursor.getColumnIndex(MediaStore.Video.Media.BITRATE)
        } else -1

        val dataColumn = try {
            @Suppress("DEPRECATION")
            cursor.getColumnIndex(MediaStore.Video.Media.DATA)
        } catch (_: Exception) { -1 }

        while (cursor.moveToNext()) {
            val mediaStoreId = cursor.getLong(idColumn)
            val contentUri = ContentUris.withAppendedId(VIDEO_COLLECTION_URI, mediaStoreId).toString()
            val stableId = "ms_$mediaStoreId"

            val displayName = if (nameColumn != -1 && !cursor.isNull(nameColumn)) {
                cursor.getString(nameColumn)
            } else "Video_$mediaStoreId"

            if (LibraryDerivation.isTrashOrHiddenVideo(displayName, contentUri)) {
                continue
            }

            val mimeType = if (mimeColumn != -1 && !cursor.isNull(mimeColumn)) {
                cursor.getString(mimeColumn)
            } else "video/mp4"

            val durationMs = if (durationColumn != -1 && !cursor.isNull(durationColumn)) {
                cursor.getLong(durationColumn)
            } else 0L

            val sizeBytes = if (sizeColumn != -1 && !cursor.isNull(sizeColumn)) {
                cursor.getLong(sizeColumn)
            } else 0L

            val dateAdded = if (dateAddedColumn != -1 && !cursor.isNull(dateAddedColumn)) {
                cursor.getLong(dateAddedColumn)
            } else 0L

            val dateModified = if (dateModifiedColumn != -1 && !cursor.isNull(dateModifiedColumn)) {
                cursor.getLong(dateModifiedColumn)
            } else 0L

            val width = if (widthColumn != -1 && !cursor.isNull(widthColumn)) {
                cursor.getInt(widthColumn)
            } else 0

            val height = if (heightColumn != -1 && !cursor.isNull(heightColumn)) {
                cursor.getInt(heightColumn)
            } else 0

            val orientation = if (orientationColumn != -1 && !cursor.isNull(orientationColumn)) {
                cursor.getInt(orientationColumn)
            } else 0

            val bitrate = if (bitrateColumn != -1 && !cursor.isNull(bitrateColumn)) {
                cursor.getLong(bitrateColumn)
            } else null

            var relativePath = ""
            var folderName = ""
            var folderPath = ""

            if (dataColumn != -1 && !cursor.isNull(dataColumn)) {
                val data = cursor.getString(dataColumn) ?: ""
                if (data.isNotBlank()) {
                    // Library exclusion rule on the raw file path (private storage,
                    // trash folders, ...) — single owner: LibraryDerivation
                    if (LibraryDerivation.isExcludedFolderPath(data)) {
                        continue
                    }
                    val lastSlash = data.lastIndexOf('/')
                    if (lastSlash > 0) {
                        folderPath = data.substring(0, lastSlash)
                        val prevSlash = folderPath.lastIndexOf('/')
                        folderName = if (prevSlash >= 0) folderPath.substring(prevSlash + 1) else folderPath
                    }
                }
            }

            if (folderPath.isEmpty() && relativePathColumn != -1 && !cursor.isNull(relativePathColumn)) {
                relativePath = cursor.getString(relativePathColumn) ?: ""
                val cleanRel = relativePath.trim().trim('/')
                folderPath = if (cleanRel.isNotEmpty()) "/storage/emulated/0/$cleanRel" else "/storage/emulated/0"
                folderName = cleanRel.substringAfterLast('/', cleanRel.ifEmpty { "Internal Storage" })
            }

            if (folderName.isEmpty() && bucketNameColumn != -1 && !cursor.isNull(bucketNameColumn)) {
                folderName = cursor.getString(bucketNameColumn) ?: "Internal Storage"
                if (folderPath.isEmpty()) folderPath = "/storage/emulated/0/$folderName"
            }

            if (LibraryDerivation.isExcludedFolderPath(folderPath) || LibraryDerivation.isExcludedFolderName(folderName)) {
                continue
            }
            videos.add(
                VideoEntity(
                    id = stableId,
                    uri = contentUri,
                    displayName = displayName,
                    mimeType = mimeType,
                    durationMs = durationMs,
                    sizeBytes = sizeBytes,
                    dateAddedSeconds = dateAdded,
                    dateModifiedSeconds = dateModified,
                    width = width,
                    height = height,
                    bitrate = bitrate,
                    frameRate = null,
                    orientation = orientation,
                    folderName = folderName.ifEmpty { "Videos" },
                    folderPath = folderPath.ifEmpty { "Videos" },
                    relativePath = relativePath,
                    sourceType = MediaSourceType.LOCAL_MEDIASTORE.name,
                    availability = MediaAvailability.AVAILABLE.name,
                    lastScannedTimestamp = System.currentTimeMillis(),
                    cleanedTitle = formatDisplayTitle(displayName)
                )
            )
        }

        return videos
    }

    suspend fun queryVideoById(mediaStoreId: Long): VideoEntity? = withContext(dispatchers.io) {
        val uri = ContentUris.withAppendedId(VIDEO_COLLECTION_URI, mediaStoreId)
        val projection = getProjection()
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                parseCursorBatch(cursor).firstOrNull()
            }
        } catch (e: Exception) {
            logger.w(TAG, "Failed to query video by ID $mediaStoreId: ${e.message}")
            null
        }
    }

    suspend fun queryVideoByDisplayName(displayName: String, sizeBytes: Long? = null): VideoEntity? = withContext(dispatchers.io) {
        val projection = getProjection()
        val selection = if (sizeBytes != null && sizeBytes > 0L) {
            "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.SIZE} = ?"
        } else {
            "${MediaStore.Video.Media.DISPLAY_NAME} = ?"
        }
        val selectionArgs = if (sizeBytes != null && sizeBytes > 0L) {
            arrayOf(displayName, sizeBytes.toString())
        } else {
            arrayOf(displayName)
        }
        try {
            contentResolver.query(VIDEO_COLLECTION_URI, projection, selection, selectionArgs, null)?.use { cursor ->
                parseCursorBatch(cursor).firstOrNull()
            }
        } catch (e: Exception) {
            logger.w(TAG, "Failed to query video by displayName $displayName: ${e.message}")
            null
        }
    }

    suspend fun scanAndIndexFile(filePath: String): VideoEntity? = withContext(dispatchers.io) {
        val scannedUri = kotlinx.coroutines.suspendCancellableCoroutine<Uri?> { cont ->
            android.media.MediaScannerConnection.scanFile(context, arrayOf(filePath), null) { _, uri ->
                if (cont.isActive) cont.resumeWith(Result.success(uri))
            }
        }
        if (scannedUri != null) {
            val id = runCatching { ContentUris.parseId(scannedUri) }.getOrNull()
            if (id != null) {
                queryVideoById(id)
            } else {
                null
            }
        } else {
            null
        }
    }
}

