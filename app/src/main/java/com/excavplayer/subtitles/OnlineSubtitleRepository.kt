package com.excavplayer.subtitles

import android.content.Context
import android.net.Uri
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.data.database.dao.OnlineSubtitleCacheDao
import com.excavplayer.data.database.dao.SubtitlePreferenceDao
import com.excavplayer.data.database.entity.DownloadedSubtitleEntity
import com.excavplayer.data.database.entity.OnlineSubtitleCacheEntity
import com.excavplayer.subtitles.provider.SubtitleProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates keyless subtitle searches, enforces English-only normalized output,
 * persists per-video per-query search results and downloaded subtitle records in Room,
 * and deletes both cache entries and downloaded subtitle files when a video is deleted.
 */
@Singleton
class OnlineSubtitleRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val providers: Set<@JvmSuppressWildcards SubtitleProvider>,
    private val cacheDao: OnlineSubtitleCacheDao,
    private val subtitlePreferenceDao: SubtitlePreferenceDao,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) {
    companion object {
        private const val TAG = "OnlineSubtitleRepository"
        private const val PROVIDER_TIMEOUT_MS = 12_000L
        private val CacheJson = Json { ignoreUnknownKeys = true }
    }

    suspend fun getCachedResults(videoId: String, query: String): List<OnlineSubtitleResult>? =
        withContext(dispatchers.io) {
            val normalized = normalizeQueryKey(query)
            if (videoId.isBlank() || normalized.isBlank()) return@withContext null
            val cached = runCatching { cacheDao.getCached(videoId, normalized) }.getOrNull()
                ?: return@withContext null
            runCatching { CacheJson.decodeFromString<List<OnlineSubtitleResult>>(cached.resultsJson) }.getOrNull()
        }

    suspend fun searchEnglishSubtitles(
        videoId: String?,
        query: String
    ): SubtitleSearchOutcome = withContext(dispatchers.io) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext SubtitleSearchOutcome.NoResults

        val normalizedKey = normalizeQueryKey(cleanQuery)
        if (!videoId.isNullOrBlank()) {
            val cached = runCatching { cacheDao.getCached(videoId, normalizedKey) }.getOrNull()
            if (cached != null) {
                val decoded = runCatching {
                    CacheJson.decodeFromString<List<OnlineSubtitleResult>>(cached.resultsJson)
                }.getOrNull()
                if (decoded != null) {
                    logger.d(TAG, "Cache hit for video=$videoId query='$cleanQuery' (${decoded.size} items)")
                    return@withContext if (decoded.isEmpty()) {
                        SubtitleSearchOutcome.NoResults
                    } else {
                        SubtitleSearchOutcome.Results(decoded)
                    }
                }
            }
        }

        coroutineScope {
            val attempts = providers.map { provider ->
                async {
                    provider.source to runCatching {
                        withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                            provider.search(cleanQuery, "en")
                        } ?: throw IOException("Timed out")
                    }
                }
            }.awaitAll()

            val failures = mutableListOf<Pair<SubtitleSource, Throwable>>()
            val collected = attempts.flatMap { (source, result) ->
                result.getOrElse { err ->
                    logger.w(TAG, "Provider ${source.displayName} failed: ${err.message}")
                    failures.add(source to err)
                    emptyList()
                }
            }

            val englishFiltered = collected
                .filter { it.languageCode.equals("en", ignoreCase = true) || it.language.equals("English", ignoreCase = true) }
                .distinctBy { it.downloadUrl.lowercase() }
                .sortedWith(compareBy<OnlineSubtitleResult> { it.title.lowercase() }.thenBy { it.provider })

            if (englishFiltered.isNotEmpty()) {
                if (!videoId.isNullOrBlank()) {
                    persistCache(videoId, normalizedKey, cleanQuery, englishFiltered)
                }
                return@coroutineScope SubtitleSearchOutcome.Results(englishFiltered)
            }

            if (failures.isNotEmpty() && failures.size == attempts.size) {
                val ioFailure = failures.firstOrNull { it.second is IOException }?.second
                return@coroutineScope if (ioFailure != null) {
                    SubtitleSearchOutcome.NetworkError(ioFailure)
                } else {
                    SubtitleSearchOutcome.ParseError(failures.map { "${it.first.displayName}: ${it.second.message}" })
                }
            }

            if (!videoId.isNullOrBlank()) {
                persistCache(videoId, normalizedKey, cleanQuery, emptyList())
            }
            SubtitleSearchOutcome.NoResults
        }
    }

    suspend fun recordDownloadedSubtitle(
        videoId: String?,
        result: OnlineSubtitleResult,
        downloaded: DownloadedSubtitle
    ) = withContext(dispatchers.io) {
        if (videoId.isNullOrBlank()) return@withContext
        runCatching {
            cacheDao.upsertDownloadedSubtitle(
                DownloadedSubtitleEntity(
                    uriString = downloaded.uriString,
                    videoId = videoId,
                    subtitleId = result.id,
                    provider = result.provider,
                    title = result.title,
                    fileName = downloaded.displayName,
                    format = result.format
                )
            )
        }.onFailure { e ->
            logger.w(TAG, "Failed recording downloaded subtitle for video $videoId: ${e.message}")
        }
    }

    suspend fun getDownloadedSubtitlesForVideo(videoId: String): List<DownloadedSubtitleEntity> =
        withContext(dispatchers.io) {
            runCatching { cacheDao.getDownloadedForVideo(videoId) }.getOrDefault(emptyList())
        }

    suspend fun deleteDownloadedSubtitlesAndCacheForVideos(videoIds: List<String>) =
        withContext(dispatchers.io) {
            if (videoIds.isEmpty()) return@withContext
            val urisToDelete = linkedSetOf<String>()
            runCatching {
                cacheDao.getDownloadedForVideos(videoIds).forEach { urisToDelete.add(it.uriString) }
            }
            for (id in videoIds) {
                runCatching {
                    subtitlePreferenceDao.getPreferences(id)?.externalSubtitleUri?.let { urisToDelete.add(it) }
                }
            }

            for (uriStr in urisToDelete) {
                deleteSubtitleFromStorage(uriStr)
            }

            runCatching { cacheDao.deleteDownloadedForVideos(videoIds) }
            runCatching { cacheDao.deleteForVideos(videoIds) }
            runCatching { cacheDao.deletePreferencesForVideos(videoIds) }
        }

    suspend fun clearCacheForVideo(videoId: String) {
        deleteDownloadedSubtitlesAndCacheForVideos(listOf(videoId))
    }

    private fun deleteSubtitleFromStorage(uriStr: String) {
        runCatching {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: uriStr
                val file = File(path)
                if (file.exists()) file.delete()
            } else if (uri.scheme == "content") {
                context.contentResolver.delete(uri, null, null)
            }
        }.onFailure { e ->
            logger.w(TAG, "Failed deleting downloaded subtitle $uriStr: ${e.message}")
        }
    }

    private suspend fun persistCache(
        videoId: String,
        normalizedKey: String,
        rawQuery: String,
        results: List<OnlineSubtitleResult>
    ) {
        runCatching {
            val json = CacheJson.encodeToString(results)
            cacheDao.upsert(
                OnlineSubtitleCacheEntity(
                    videoId = videoId,
                    normalizedQuery = normalizedKey,
                    rawQuery = rawQuery,
                    resultsJson = json
                )
            )
        }.onFailure { e ->
            logger.w(TAG, "Failed writing online subtitle cache: ${e.message}")
        }
    }

    private fun normalizeQueryKey(query: String): String =
        query.trim().lowercase().replace(Regex("""\s+"""), " ")
}
