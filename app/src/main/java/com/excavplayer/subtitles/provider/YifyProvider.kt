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
                connectTimeoutMs = 5_000,
                readTimeoutMs = 7_000
            ) ?: return@withContext emptyList()

            val direct = parseYifyHtml(html, languageCode)
            if (direct.isNotEmpty()) return@withContext direct

            // yts-subs.com/search/<title> returns /movie-imdb/tt... movie links rather than direct /subtitles/... rows
            val movieLinks = extractYifyMovieLinks(html, titleOnly)
            for (moviePath in movieLinks.take(2)) {
                val movieHtml = httpGet(
                    "https://yts-subs.com$moviePath",
                    userAgent = "Mozilla/5.0 (Android 14; Mobile)",
                    connectTimeoutMs = 5_000,
                    readTimeoutMs = 7_000
                ) ?: continue
                val movieSubs = parseYifyHtml(movieHtml, languageCode)
                if (movieSubs.isNotEmpty()) return@withContext movieSubs
            }
            emptyList()
        }
}

private fun extractYifyMovieLinks(html: String, queryTitle: String): List<String> {
    val movieRegex = Regex("""href=["'](/movie-imdb/[^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val cleanQuery = queryTitle.replace(Regex("""\s+(?:19|20)\d{2}$"""), "").trim().lowercase()
    val candidates = mutableListOf<Pair<Int, String>>()
    val seen = HashSet<String>()

    for (match in movieRegex.findAll(html)) {
        val path = match.groupValues[1].trim()
        if (!seen.add(path)) continue
        val inner = stripHtmlTags(match.groupValues[2]).lowercase()
        val score = when {
            inner == cleanQuery -> 3
            inner.contains(cleanQuery) -> 2
            else -> 1
        }
        candidates.add(score to path)
    }
    return candidates.sortedByDescending { it.first }.map { it.second }
}

internal fun parseYifyHtml(html: String, languageCode: String): List<OnlineSubtitleResult> {
    val regex = Regex("""href=["'](/subtitles/[^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val results = mutableListOf<OnlineSubtitleResult>()
    val seenPaths = HashSet<String>()
    val lang2 = if (languageCode == "all") "en" else languageCode.lowercase()
    val displayLang = LanguageRegistry.displayNameForAny(lang2)

    for (match in regex.findAll(html)) {
        val subPath = match.groupValues[1].trim()
        if (languageCode.equals("en", ignoreCase = true) && !subPath.contains("english", ignoreCase = true)) {
            continue
        }
        var title = stripHtmlTags(match.groupValues[2])
        if (title.isBlank() || title.equals("download", ignoreCase = true)) continue
        if (title.startsWith("subtitle ", ignoreCase = true)) {
            title = title.substring("subtitle ".length).trim()
        }
        if (title.isBlank() || !seenPaths.add(subPath)) continue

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
        if (results.size >= 15) break
    }
    return results
}
