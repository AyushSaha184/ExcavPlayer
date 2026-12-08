package com.excavplayer.subtitles

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.annotation.VisibleForTesting
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.data.database.dao.OnlineSubtitleCacheDao
import com.excavplayer.data.database.dao.SubtitlePreferenceDao
import com.excavplayer.data.database.entity.DownloadedSubtitleEntity
import com.excavplayer.data.database.entity.OnlineSubtitleCacheEntity
import com.excavplayer.subtitles.provider.SubtitleProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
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
        private const val PROVIDER_TIMEOUT_MS = 15_000L
        private const val CACHE_PREFIX = "v2:"
        private val CacheJson = Json { ignoreUnknownKeys = true }

        private fun checkNetworkAvailable(context: Context): Boolean {
            return runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return true
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }.getOrDefault(true)
        }
    }

    @VisibleForTesting
    internal var isOnlineCheck: () -> Boolean = { checkNetworkAvailable(context) }

    suspend fun getCachedResults(videoId: String, query: String): List<OnlineSubtitleResult>? =
        withContext(dispatchers.io) {
            val normalized = normalizeQueryKey(query)
            if (videoId.isBlank() || normalized.isBlank()) return@withContext null
            val cached = runCatching { cacheDao.getCached(videoId, normalized) }.getOrNull()
                ?: return@withContext null
            decodeCachePayload(cached.resultsJson)
        }

    private fun decodeCachePayload(raw: String): List<OnlineSubtitleResult>? {
        if (!raw.startsWith(CACHE_PREFIX)) return null
        return runCatching {
            CacheJson.decodeFromString<List<OnlineSubtitleResult>>(raw.removePrefix(CACHE_PREFIX))
        }.getOrNull()
    }

    suspend fun searchEnglishSubtitles(
        videoId: String?,
        query: String
    ): SubtitleSearchOutcome {
        val lastEvent = streamEnglishSubtitles(videoId, query).last()
        return (lastEvent as OnlineSubtitleStreamEvent.Completed).outcome
    }

    /**
     * Streams English subtitle results progressively from all configured keyless providers
     * through a single ordered queue channel so partial results appear immediately without
     * duplicate keys or UI overlap glitches.
     */
    fun streamEnglishSubtitles(
        videoId: String?,
        query: String
    ): Flow<OnlineSubtitleStreamEvent> = channelFlow {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.NoResults))
            return@channelFlow
        }

        if (!isOnlineCheck()) {
            logger.w(TAG, "Offline detected before subtitle search for query='$cleanQuery'")
            send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.NetworkError(IOException("No internet connection"))))
            return@channelFlow
        }

        val normalizedKey = normalizeQueryKey(cleanQuery)
        if (!videoId.isNullOrBlank()) {
            val cached = withContext(dispatchers.io) {
                runCatching { cacheDao.getCached(videoId, normalizedKey) }.getOrNull()
            }
            if (cached != null) {
                val decoded = decodeCachePayload(cached.resultsJson)
                if (decoded != null) {
                    logger.d(TAG, "Cache hit for video=$videoId query='$cleanQuery' (${decoded.size} items)")
                    val outcome = if (decoded.isEmpty()) {
                        SubtitleSearchOutcome.NoResults
                    } else {
                        SubtitleSearchOutcome.Results(decoded)
                    }
                    send(OnlineSubtitleStreamEvent.Completed(outcome))
                    return@channelFlow
                }
            }
        }

        if (providers.isEmpty()) {
            send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.NoResults))
            return@channelFlow
        }

        val queue = Channel<Pair<SubtitleSource, Result<List<OnlineSubtitleResult>>>>(capacity = Channel.UNLIMITED)
        providers.forEach { provider ->
            launch(dispatchers.io) {
                val attempt = runCatching {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                        provider.search(cleanQuery, "en")
                    } ?: throw IOException("Timed out")
                }
                queue.send(provider.source to attempt)
            }
        }

        val seenUrls = HashSet<String>()
        val seenIds = HashSet<String>()
        val accumulated = mutableListOf<OnlineSubtitleResult>()
        val failures = mutableListOf<Pair<SubtitleSource, Throwable>>()

        repeat(providers.size) {
            val (source, result) = queue.receive()
            val batch = result.getOrElse { err ->
                logger.w(TAG, "Provider ${source.displayName} failed: ${err.message}")
                failures.add(source to err)
                emptyList()
            }

            var addedAny = false
            for (item in batch) {
                val isEnglish = item.languageCode.equals("en", ignoreCase = true) ||
                    item.language.equals("English", ignoreCase = true)
                if (!isEnglish) continue

                val urlKey = item.downloadUrl.trim().lowercase()
                if (urlKey.isEmpty() || !seenUrls.add(urlKey)) continue

                val uniqueId = if (seenIds.add(item.id)) {
                    item.id
                } else {
                    val alt = "${item.id}_${kotlin.math.abs(urlKey.hashCode())}"
                    var candidate = alt
                    var suffix = 1
                    while (!seenIds.add(candidate)) {
                        candidate = "${alt}_${suffix++}"
                    }
                    candidate
                }

                accumulated.add(if (uniqueId == item.id) item else item.copy(id = uniqueId))
                addedAny = true
            }

            if (addedAny) {
                val sortedSnapshot = accumulated
                    .sortedWith(compareBy<OnlineSubtitleResult> { it.title.lowercase() }.thenBy { it.provider })
                send(OnlineSubtitleStreamEvent.Partial(sortedSnapshot))
            }
        }
        queue.close()

        val finalSorted = accumulated
            .sortedWith(compareBy<OnlineSubtitleResult> { it.title.lowercase() }.thenBy { it.provider })

        if (finalSorted.isNotEmpty()) {
            if (!videoId.isNullOrBlank()) {
                withContext(dispatchers.io) {
                    persistCache(videoId, normalizedKey, cleanQuery, finalSorted)
                }
            }
            send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.Results(finalSorted)))
            return@channelFlow
        }

        val ioFailure = failures.firstOrNull { it.second is IOException }?.second
        val unreachableFailure = failures.firstOrNull {
            it.second is java.net.UnknownHostException ||
                it.second is java.net.ConnectException ||
                it.second is java.net.NoRouteToHostException
        }?.second

        if (!isOnlineCheck() || unreachableFailure != null || (failures.isNotEmpty() && failures.size == providers.size)) {
            val errOutcome = if (!isOnlineCheck() || unreachableFailure != null || ioFailure != null) {
                SubtitleSearchOutcome.NetworkError(unreachableFailure ?: ioFailure ?: IOException("No internet connection"))
            } else {
                SubtitleSearchOutcome.ParseError(failures.map { "${it.first.displayName}: ${it.second.message}" })
            }
            send(OnlineSubtitleStreamEvent.Completed(errOutcome))
            return@channelFlow
        }

        if (ioFailure != null) {
            // Transient failure on a subset of providers: do not poison cache with an empty result set.
            send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.NoResults))
            return@channelFlow
        }

        if (!videoId.isNullOrBlank()) {
            withContext(dispatchers.io) {
                persistCache(videoId, normalizedKey, cleanQuery, emptyList())
            }
        }
        send(OnlineSubtitleStreamEvent.Completed(SubtitleSearchOutcome.NoResults))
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
            val json = CACHE_PREFIX + CacheJson.encodeToString(results)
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
