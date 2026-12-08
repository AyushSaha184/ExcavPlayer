package com.excavplayer.subtitles.provider

import android.util.LruCache
import com.excavplayer.data.database.dao.ImdbTitleCacheDao
import com.excavplayer.data.database.entity.ImdbTitleCacheEntity
import com.excavplayer.subtitles.LanguageRegistry
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import com.excavplayer.subtitles.parseSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keyless OpenSubtitles provider via the public Stremio addon gateway.
 * Resolves show/movie IMDb IDs via IMDb Suggest with Cinemeta catalog fallback,
 * caching resolved Title -> IMDb IDs in memory and Room (30-day TTL).
 */
@Singleton
class OpenSubtitlesV3Provider @Inject constructor(
    private val imdbTitleCacheDao: ImdbTitleCacheDao
) : SubtitleProvider {

    companion object {
        private const val TTL_MS = 30L * 24 * 60 * 60 * 1000
    }

    private val memoryImdbCache = LruCache<String, List<String>>(200)
    internal var imdbLookupOverrideForTest: (suspend (String) -> String?)? = null

    override val source = SubtitleSource.OPENSUBTITLES

    override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> =
        withContext(Dispatchers.IO) {
            val parsed = parseSearchQuery(query)
            val titleOnly = parsed.searchTitle.ifBlank { query.trim() }
            if (titleOnly.isBlank()) return@withContext emptyList()

            val isEpisodeQuery = parsed.season != null && parsed.episode != null
            val imdbCandidates = resolveImdbIdsWithCache(titleOnly, isEpisodeQuery)
            if (imdbCandidates.isEmpty()) return@withContext emptyList()

            var lastError: Throwable? = null

            val candidateBatches = coroutineScope {
                imdbCandidates.take(2).map { imdbId ->
                    async {
                        val endpoint = if (parsed.season != null && parsed.episode != null) {
                            "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:${parsed.season}:${parsed.episode}.json"
                        } else {
                            "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
                        }
                        runCatching {
                            val body = httpGet(
                                endpoint,
                                userAgent = "Mozilla/5.0 (Android 14; Mobile)",
                                connectTimeoutMs = 4_500,
                                readTimeoutMs = 6_000
                            ) ?: return@runCatching emptyList()
                            parseStremioSubtitles(body, languageCode, titleOnly, parsed.formatted)
                        }
                    }
                }.awaitAll()
            }

            val collected = mutableListOf<OnlineSubtitleResult>()
            for (batch in candidateBatches) {
                batch.onSuccess { items ->
                    if (items.isNotEmpty() && collected.isEmpty()) {
                        collected.addAll(items)
                    }
                }.onFailure { lastError = it }
            }

            if (collected.isEmpty() && lastError != null) {
                throw lastError!!
            }
            collected
        }

    internal suspend fun resolveImdbIdsWithCache(titleOnly: String, isEpisodeQuery: Boolean): List<String> {
        val normTitle = titleOnly.trim().lowercase().replace(Regex("""\s+"""), " ")
        val cacheKey = "${if (isEpisodeQuery) "series" else "movie"}:$normTitle"

        memoryImdbCache.get(cacheKey)?.let { cached ->
            if (cached.isNotEmpty()) return cached
        }

        val dbRow = runCatching { imdbTitleCacheDao.getCached(cacheKey) }.getOrNull()
        if (dbRow != null && System.currentTimeMillis() - dbRow.updatedAt <= TTL_MS) {
            val decoded = runCatching { ProviderJson.decodeFromString<List<String>>(dbRow.imdbIdsJson) }.getOrNull()
            if (!decoded.isNullOrEmpty()) {
                memoryImdbCache.put(cacheKey, decoded)
                return decoded
            }
        }

        val firstChar = titleOnly.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar() ?: 'a'
        val encodedTitle = urlEncode(titleOnly.lowercase()).replace("+", "%20")

        var imdbCandidates: List<String> = emptyList()
        if (imdbLookupOverrideForTest != null) {
            val url = "https://v2.sg.media-imdb.com/suggestion/titles/$firstChar/$encodedTitle.json"
            val suggestBody = imdbLookupOverrideForTest?.invoke(url)
            imdbCandidates = parseImdbSuggestions(suggestBody, preferSeries = isEpisodeQuery)
        } else {
            val strippedYear = titleOnly.replace(Regex("""\s+(?:19\d{2}|20\d{2})$"""), "").trim()
            val cat = if (isEpisodeQuery) "series" else "movie"

            imdbCandidates = coroutineScope {
                val primarySuggestDef = async {
                    runCatching {
                        httpGet(
                            "https://v2.sg.media-imdb.com/suggestion/titles/$firstChar/$encodedTitle.json",
                            userAgent = "Mozilla/5.0 (Android 14; Mobile) AppleWebKit/537.36",
                            connectTimeoutMs = 4_500,
                            readTimeoutMs = 5_500
                        )
                    }.map { parseImdbSuggestions(it, preferSeries = isEpisodeQuery) }
                }
                val strippedSuggestDef = if (strippedYear.isNotBlank() && strippedYear != titleOnly) {
                    val altChar = strippedYear.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar() ?: 'a'
                    val altEncoded = urlEncode(strippedYear.lowercase()).replace("+", "%20")
                    async {
                        runCatching {
                            httpGet(
                                "https://v2.sg.media-imdb.com/suggestion/titles/$altChar/$altEncoded.json",
                                userAgent = "Mozilla/5.0 (Android 14; Mobile) AppleWebKit/537.36",
                                connectTimeoutMs = 4_500,
                                readTimeoutMs = 5_500
                            )
                        }.map { parseImdbSuggestions(it, preferSeries = isEpisodeQuery) }
                    }
                } else null
                val cinemetaDef = async {
                    runCatching {
                        httpGet(
                            "https://v3-cinemeta.strem.io/catalog/$cat/top/search=$encodedTitle.json",
                            userAgent = "Mozilla/5.0 (Android 14; Mobile)",
                            connectTimeoutMs = 4_500,
                            readTimeoutMs = 5_500
                        )
                    }.map { parseCinemetaSuggestions(it) }
                }

                val results = listOfNotNull(
                    primarySuggestDef.await(),
                    strippedSuggestDef?.await(),
                    cinemetaDef.await()
                )
                val firstIds = results.firstNotNullOfOrNull { res ->
                    res.getOrNull()?.takeIf { it.isNotEmpty() }
                }
                if (firstIds != null) {
                    firstIds
                } else {
                    if (results.all { it.isFailure }) {
                        val ioErr = results.firstNotNullOfOrNull { it.exceptionOrNull() as? IOException }
                        if (ioErr != null) throw ioErr
                    }
                    emptyList()
                }
            }
        }

        if (imdbCandidates.isNotEmpty()) {
            val capped = imdbCandidates.take(4)
            memoryImdbCache.put(cacheKey, capped)
            runCatching {
                imdbTitleCacheDao.upsert(
                    ImdbTitleCacheEntity(
                        cacheKey = cacheKey,
                        imdbIdsJson = ProviderJson.encodeToString(capped)
                    )
                )
            }
            return capped
        }
        return emptyList()
    }
}

internal fun parseImdbSuggestions(body: String?, preferSeries: Boolean): List<String> {
    if (body.isNullOrBlank()) return emptyList()
    val root = runCatching { ProviderJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
    val items = root["d"]?.jsonArray ?: return emptyList()

    val ranked = items.mapNotNull { el ->
        val obj = el.jsonObject
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        if (!id.startsWith("tt")) return@mapNotNull null
        val qType = obj["q"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val isTv = qType.contains("series", ignoreCase = true) || qType.contains("tv", ignoreCase = true)
        val priority = if (preferSeries == isTv) 0 else 1
        id to priority
    }
    return ranked.sortedBy { it.second }.map { it.first }.distinct()
}

internal fun parseCinemetaSuggestions(body: String?): List<String> {
    if (body.isNullOrBlank()) return emptyList()
    val root = runCatching { ProviderJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
    val metas = root["metas"]?.jsonArray ?: return emptyList()
    return metas.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
        .filter { it.startsWith("tt") }
        .distinct()
}

internal fun parseStremioSubtitles(
    body: String,
    languageCode: String,
    searchTitle: String,
    fallbackRelease: String
): List<OnlineSubtitleResult> {
    val root = ProviderJson.parseToJsonElement(body).jsonObject
    val subtitles = root["subtitles"]?.jsonArray ?: JsonArray(emptyList())
    val target2 = if (languageCode != "all") languageCode.lowercase() else null
    val results = mutableListOf<OnlineSubtitleResult>()

    for (item in subtitles) {
        val obj = item.jsonObject
        val subId = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
        val downloadUrl = obj["url"]?.jsonPrimitive?.contentOrNull ?: continue
        val rawLang = obj["lang"]?.jsonPrimitive?.contentOrNull ?: "eng"
        val lang2 = LanguageRegistry.normalizeLangCode(rawLang)

        if (target2 != null && !lang2.equals(target2, ignoreCase = true) && !rawLang.equals(target2, ignoreCase = true)) {
            continue
        }

        val releaseName = obj["movieReleaseName"]?.jsonPrimitive?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: obj["subtitleFileName"]?.jsonPrimitive?.contentOrNull
                ?.substringBeforeLast('.')
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: fallbackRelease

        val fileName = obj["subtitleFileName"]?.jsonPrimitive?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "$releaseName.srt"

        val ext = fileName.substringAfterLast('.', "srt").lowercase()
            .takeIf { it in setOf("srt", "vtt", "ass", "ssa") } ?: "srt"

        results.add(
            OnlineSubtitleResult(
                id = "os_v3_$subId",
                provider = "OpenSubtitles",
                title = releaseName,
                fileName = fileName,
                language = LanguageRegistry.displayNameForAny(rawLang),
                languageCode = lang2,
                downloadUrl = downloadUrl,
                format = ext,
                hearingImpaired = false
            )
        )
    }
    return results
}
