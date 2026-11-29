package com.excavplayer.subtitles.provider

import com.excavplayer.subtitles.OnlineSubtitleResult
import com.excavplayer.subtitles.SubtitleSource
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

interface SubtitleProvider {
    val source: SubtitleSource
    suspend fun search(query: String, languageCode: String = "en"): List<OnlineSubtitleResult>
}

class HttpStatusException(val statusCode: Int, url: String) :
    IOException("HTTP $statusCode for $url")

internal val ProviderJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

internal fun urlEncode(value: String): String =
    URLEncoder.encode(value.trim(), Charsets.UTF_8.name())

internal fun stripHtmlTags(html: String): String =
    html.replace(Regex("""<[^>]+>"""), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("""\s+"""), " ")
        .trim()

internal fun httpGet(
    urlString: String,
    userAgent: String = "ExcavPlayer/1.0 (Android; Mobile)",
    headers: Map<String, String> = emptyMap(),
    connectTimeoutMs: Int = 8_000,
    readTimeoutMs: Int = 10_000,
    maxRedirects: Int = 4
): String? {
    var currentUrl = urlString
    var redirects = 0

    while (redirects <= maxRedirects) {
        val url = URL(currentUrl)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            this.connectTimeout = connectTimeoutMs
            this.readTimeout = readTimeoutMs
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json, text/xml, application/xml, text/html, */*")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

        try {
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location") ?: return null
                currentUrl = if (location.startsWith("http", ignoreCase = true)) {
                    location
                } else {
                    URL(url, location).toString()
                }
                redirects++
                continue
            }
            if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_NO_CONTENT) {
                return null
            }
            if (code !in 200..299) {
                throw HttpStatusException(code, currentUrl)
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
    return null
}
