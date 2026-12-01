package com.excavplayer.subtitles.provider

import android.util.LruCache
import com.excavplayer.subtitles.LanguageRegistry
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import com.excavplayer.subtitles.parseSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keyless Gestdown (Addic7ed proxy) JSON subtitle provider for TV series and anime episodes.
 */
@Singleton
class GestdownProvider @Inject constructor() : SubtitleProvider {

    private val showIdCache = LruCache<String, String>(128)

    override val source = SubtitleSource.GESTDOWN

    override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> =
        withContext(Dispatchers.IO) {
            val parsed = parseSearchQuery(query)
            val season = parsed.season ?: return@withContext emptyList()
            val episode = parsed.episode ?: return@withContext emptyList()
            val showTitle = parsed.searchTitle.ifBlank { query.trim() }
            if (showTitle.isBlank()) return@withContext emptyList()

            val showKey = showTitle.lowercase()
            val strippedTitle = showTitle.replace(Regex("""\s+(?:19|20)\d{2}$"""), "").trim()
            val showId = showIdCache.get(showKey)
                ?: (resolveShowId(showTitle)
                    ?: strippedTitle.takeIf { it.isNotBlank() && !it.equals(showTitle, ignoreCase = true) }
                        ?.let { resolveShowId(it) })?.also {
                    showIdCache.put(showKey, it)
                }
                ?: return@withContext emptyList()

            val targetLang = if (languageCode == "all") "en" else languageCode.lowercase()
            val subsJson = httpGet(
                "https://api.gestdown.info/subtitles/get/$showId/$season/$episode/$targetLang",
                userAgent = "ExcavPlayer/1.0 (Android; Mobile)",
                connectTimeoutMs = 4_500,
                readTimeoutMs = 6_000
            ) ?: return@withContext emptyList()

            parseGestdownSubtitles(subsJson, showTitle, season, episode, languageCode)
        }

    private fun resolveShowId(showTitle: String): String? {
        val encoded = urlEncode(showTitle).replace("+", "%20")
        val body = httpGet(
            "https://api.gestdown.info/shows/search/$encoded",
            userAgent = "ExcavPlayer/1.0 (Android; Mobile)",
            connectTimeoutMs = 4_500,
            readTimeoutMs = 5_500
        ) ?: return null

        val root = runCatching { ProviderJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val shows = root["shows"]?.jsonArray ?: return null
        val exact = shows.firstOrNull {
            it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.equals(showTitle, ignoreCase = true) == true
        } ?: shows.firstOrNull()
        return exact?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}

internal fun parseGestdownSubtitles(
    jsonText: String,
    showTitle: String,
    season: Int,
    episode: Int,
    languageCode: String
): List<OnlineSubtitleResult> {
    if (jsonText.isBlank()) return emptyList()
    val root = runCatching { ProviderJson.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return emptyList()
    val arr = root["matchingSubtitles"]?.jsonArray ?: return emptyList()
    val target2 = if (languageCode == "all") null else languageCode.lowercase()
    val seLabel = String.format("S%02dE%02d", season, episode)
    val results = mutableListOf<OnlineSubtitleResult>()

    for (el in arr) {
        val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
        if (obj["completed"]?.jsonPrimitive?.booleanOrNull == false) continue

        val rawLang = obj["language"]?.jsonPrimitive?.contentOrNull ?: "en"
        val lang2 = LanguageRegistry.normalizeLangCode(rawLang)
        if (target2 != null && !lang2.equals(target2, ignoreCase = true)) continue

        val subId = obj["subtitleId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
        val downloadPath = obj["downloadUri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: "/subtitles/download/$subId"
        val downloadUrl = if (downloadPath.startsWith("http", ignoreCase = true)) {
            downloadPath
        } else {
            "https://api.gestdown.info${if (downloadPath.startsWith("/")) downloadPath else "/$downloadPath"}"
        }
        val version = obj["version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val displayTitle = if (version.isNotBlank()) "$showTitle $seLabel $version" else "$showTitle $seLabel"
        val hi = obj["hearingImpaired"]?.jsonPrimitive?.booleanOrNull ?: false

        results.add(
            OnlineSubtitleResult(
                id = "gestdown_$subId",
                provider = "Gestdown",
                title = displayTitle,
                fileName = "$displayTitle.srt",
                language = LanguageRegistry.displayNameForAny(lang2),
                languageCode = lang2,
                downloadUrl = downloadUrl,
                format = "srt",
                hearingImpaired = hi
            )
        )
    }
    return results
}
