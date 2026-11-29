package com.excavplayer.subtitles.provider

import com.excavplayer.subtitles.LanguageRegistry
import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import com.excavplayer.subtitles.parseSearchQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Keyless Podnapisi XML endpoint. Serves direct ZIP downloads for movies and TV episodes.
 */
@Singleton
class PodnapisiProvider @Inject constructor() : SubtitleProvider {

    override val source = SubtitleSource.PODNAPISI

    override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> =
        withContext(Dispatchers.IO) {
            val parsed = parseSearchQuery(query)
            val titleOnly = parsed.searchTitle.ifBlank { query.trim() }
            if (titleOnly.isBlank()) return@withContext emptyList()

            val lang = if (languageCode == "all") "" else "&sL=${urlEncode(languageCode.lowercase())}"
            val episodeParams = buildString {
                if (parsed.season != null) append("&sTS=${parsed.season}")
                if (parsed.episode != null) append("&sTE=${parsed.episode}")
            }

            val url = "https://www.podnapisi.net/subtitles/search/old?sXML=1&sK=${urlEncode(titleOnly)}$lang$episodeParams"
            val xml = httpGet(
                url,
                userAgent = "Mozilla/5.0 (Android 14; Mobile)",
                connectTimeoutMs = 7_000,
                readTimeoutMs = 9_000
            ) ?: return@withContext emptyList()

            parsePodnapisiXml(xml, languageCode)
        }
}

internal fun parsePodnapisiXml(xml: String, languageCode: String): List<OnlineSubtitleResult> {
    if (xml.isBlank() || !xml.contains("<subtitle", ignoreCase = true)) return emptyList()
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }
    val doc = runCatching {
        factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }.getOrNull() ?: return emptyList()

    val nodes = doc.getElementsByTagName("subtitle")
    val target2 = if (languageCode != "all") languageCode.lowercase() else null
    val results = mutableListOf<OnlineSubtitleResult>()

    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? Element ?: continue
        val pid = textOf(el, "pid") ?: textOf(el, "id") ?: continue
        val rawLang = textOf(el, "languageId") ?: textOf(el, "languageName") ?: "en"
        val lang2 = LanguageRegistry.normalizeLangCode(rawLang)
        if (target2 != null && !lang2.equals(target2, ignoreCase = true) && !rawLang.equals("English", ignoreCase = true)) {
            continue
        }

        val release = textOf(el, "release")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: textOf(el, "title")?.trim()
            ?: continue

        val flags = textOf(el, "flags").orEmpty()
        val hi = flags.contains("n", ignoreCase = false)
        val urlTag = textOf(el, "url")?.trim()
        val downloadUrl = when {
            !urlTag.isNullOrBlank() && urlTag.startsWith("http", ignoreCase = true) -> {
                if (urlTag.endsWith("/download", ignoreCase = true)) urlTag else "$urlTag/download"
            }
            else -> "https://www.podnapisi.net/subtitles/en/$pid/download"
        }

        results.add(
            OnlineSubtitleResult(
                id = "podnapisi_$pid",
                provider = "Podnapisi",
                title = release,
                fileName = "$release.srt",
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

private fun textOf(parent: Element, tagName: String): String? {
    val list = parent.getElementsByTagName(tagName)
    if (list.length == 0) return null
    return list.item(0)?.textContent?.takeIf { it.isNotBlank() }
}
