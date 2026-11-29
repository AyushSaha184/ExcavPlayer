package com.excavplayer.subtitles.provider

import com.excavplayer.subtitles.LanguageRegistry
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import com.excavplayer.subtitles.parseSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keyless YIFY movie subtitle provider (skipped automatically for episode queries).
 */
@Singleton
class YifyProvider @Inject constructor() : SubtitleProvider {

    override val source = SubtitleSource.YIFY

    override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> =
        withContext(Dispatchers.IO) {
            val parsed = parseSearchQuery(query)
            if (parsed.season != null || parsed.episode != null) {
                return@withContext emptyList()
            }
            val titleOnly = parsed.searchTitle.ifBlank { query.trim() }
            if (titleOnly.isBlank()) return@withContext emptyList()

            val html = httpGet(
                "https://yts-subs.com/search/${urlEncode(titleOnly)}",
                userAgent = "Mozilla/5.0 (Android 14; Mobile)",
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000
            ) ?: return@withContext emptyList()

            parseYifyHtml(html, languageCode)
        }
}

internal fun parseYifyHtml(html: String, languageCode: String): List<OnlineSubtitleResult> {
    val regex = Regex("""href=["'](/subtitles/[^"']+)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)
    val results = mutableListOf<OnlineSubtitleResult>()
    val lang2 = if (languageCode == "all") "en" else languageCode.lowercase()
    val displayLang = LanguageRegistry.displayNameForAny(lang2)

    for (match in regex.findAll(html).take(12)) {
        val subPath = match.groupValues[1]
        val title = stripHtmlTags(match.groupValues[2])
        if (title.isBlank()) continue
        if (languageCode.equals("en", ignoreCase = true) && !subPath.contains("english", ignoreCase = true) && results.size > 5) {
            continue
        }
        results.add(
            OnlineSubtitleResult(
                id = "yify_${subPath.hashCode()}",
                provider = "YIFY",
                title = title,
                fileName = "$title.srt",
                language = displayLang,
                languageCode = lang2,
                downloadUrl = "https://yts-subs.com$subPath",
                format = "srt"
            )
        )
    }
    return results
}
