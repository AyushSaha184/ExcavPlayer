package com.excavplayer.subtitles.provider

import com.excavplayer.subtitles.LanguageRegistry
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import com.excavplayer.subtitles.parseSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keyless AnimeTosho JSON feed provider returning directly extracted `.srt`/`.ass`/`.ssa`/`.vtt`
 * attachments for anime releases and episodes.
 */
@Singleton
class AnimeToshoProvider @Inject constructor() : SubtitleProvider {

    override val source = SubtitleSource.ANIMETOSHO

    override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> =
        withContext(Dispatchers.IO) {
            val parsed = parseSearchQuery(query)
            val baseTitle = parsed.searchTitle.ifBlank { query.trim() }
            if (baseTitle.isBlank()) return@withContext emptyList()

            val searchTerm = if (parsed.episode != null) {
                "$baseTitle ${String.format("%02d", parsed.episode)}"
            } else {
                query.trim()
            }

            val body = httpGet(
                "https://feed.animetosho.org/json?t=search&q=${urlEncode(searchTerm)}",
                userAgent = "ExcavPlayer/1.0 (Android; Mobile)",
                connectTimeoutMs = 4_500,
                readTimeoutMs = 6_000
            ) ?: return@withContext emptyList()

            parseAnimeToshoJson(body, languageCode)
        }
}

private val DIRECT_SUB_EXTS = setOf("srt", "ass", "ssa", "vtt")
private val NON_ENGLISH_TRACK_HINT = Regex("""(?i)(?:^|[.\s_\[(-])(?:spa|esp|spanish|fre|fra|french|ger|deu|german|ita|italian|por|pt-br|rus|russian|ara|arabic|ind|indonesian|chi|chs|cht|jpn|kor|tur|pol|vie)(?:$|[.\s_\])-])""")

internal fun parseAnimeToshoJson(jsonText: String, languageCode: String): List<OnlineSubtitleResult> {
    if (jsonText.isBlank()) return emptyList()
    val root = runCatching { ProviderJson.parseToJsonElement(jsonText) }.getOrNull() ?: return emptyList()
    val entries = when (root) {
        is JsonArray -> root
        is JsonObject -> root["items"]?.jsonArray ?: return emptyList()
        else -> return emptyList()
    }

    val lang2 = if (languageCode == "all") "en" else languageCode.lowercase()
    val displayLang = LanguageRegistry.displayNameForAny(lang2)
    val results = mutableListOf<OnlineSubtitleResult>()

    for (el in entries.take(15)) {
        val entryObj = runCatching { el.jsonObject }.getOrNull() ?: continue
        val releaseTitle = entryObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val attachments = entryObj["attachments"]?.jsonArray ?: continue

        for (att in attachments) {
            val attObj = runCatching { att.jsonObject }.getOrNull() ?: continue
            val url = attObj["url"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.startsWith("http", true) }
                ?: continue
            val fileName = attObj["filename"]?.jsonPrimitive?.contentOrNull?.trim()
                ?: url.substringAfterLast('/').substringBefore('?').trim()
            val ext = fileName.substringAfterLast('.', url.substringAfterLast('.', "")).lowercase()
            if (ext !in DIRECT_SUB_EXTS) continue

            if (languageCode.equals("en", ignoreCase = true) && NON_ENGLISH_TRACK_HINT.containsMatchIn(fileName)) {
                continue
            }

            val cleanTitle = releaseTitle.ifBlank { fileName.substringBeforeLast('.') }
            val safeFile = if (fileName.isNotBlank()) fileName else "$cleanTitle.$ext"

            results.add(
                OnlineSubtitleResult(
                    id = "animetosho_${url.hashCode()}",
                    provider = "AnimeTosho",
                    title = cleanTitle,
                    fileName = safeFile,
                    language = displayLang,
                    languageCode = lang2,
                    downloadUrl = url,
                    format = ext
                )
            )
        }
    }
    return results
}
