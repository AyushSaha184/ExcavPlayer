package com.excavplayer.subtitles

import kotlinx.serialization.Serializable

enum class SubtitleSource(val displayName: String) {
    ALL("All"),
    OPENSUBTITLES("OpenSubtitles"),
    PODNAPISI("Podnapisi"),
    YIFY("YIFY")
}

@Serializable
data class OnlineSubtitleResult(
    val id: String,
    val provider: String,
    val title: String,
    val fileName: String,
    val language: String = "English",
    val languageCode: String = "en",
    val downloadUrl: String,
    val format: String = "srt",
    val hearingImpaired: Boolean = false
)

sealed interface SubtitleSearchOutcome {
    data class Results(val items: List<OnlineSubtitleResult>) : SubtitleSearchOutcome
    data object NoResults : SubtitleSearchOutcome
    data class NetworkError(val cause: Throwable) : SubtitleSearchOutcome
    data class ParseError(val messages: List<String>) : SubtitleSearchOutcome
}

data class CleanedVideoTitle(
    val formatted: String,
    val searchTitle: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeName: String? = null
)

private val VIDEO_EXTENSIONS = setOf(
    "mkv", "mp4", "m4v", "avi", "mov", "webm", "wmv", "flv", "ts", "m2ts", "3gp", "ogv", "mpg", "mpeg"
)

private val JUNK_TOKEN_PATTERNS = listOf(
    Regex("""(?i)^(?:2160p|4320p|4k|8k|uhd|fhd|hd|sd|1080p|1080i|720p|576p|480p|360p|240p)$"""),
    Regex("""(?i)^(?:x264|x265|h264|h\.?264|h265|h\.?265|hevc|avc|av1|vp9|vp8|xvid|divx|mpeg2|mpeg4|10bit|8bit|12bit|hi10p?)$"""),
    Regex("""(?i)^(?:bluray|blu-ray|bdrip|brrip|webrip|web-dl|webdl|web|hdrip|hdtv|dvdrip|dvd|remux|bdremux|cam|hdcam|ts|telesync|hdts|tc|screener|dvdscr|r5)$"""),
    Regex("""(?i)^(?:proper|repack|rerip|internal|extended|unrated|uncut|directors?\.?cut|theatrical|imax|hybrid|complete)$"""),
    Regex("""(?i)^(?:hdr|hdr10|hdr10\+|sdr|dv|dovi|dolby\.?vision|hlg|atmos|truehd|dts(?:-?hd)?|ma|ac3|eac3|ddp?|dd\+|aac|flac|opus|mp3|vorbis|pcm|lpcm)$"""),
    Regex("""(?i)^(?:aac|ddp?|dd|ac3|eac3|dts)?(?:2\.0|5\.1|7\.1|2ch|6ch|8ch)$"""),
    Regex("""(?i)^(?:2\.0|5\.1|7\.1|2ch|6ch|8ch)$"""),
    Regex("""(?i)^(?:dual|dual\.?audio|multi|multi\.?audio|multi\.?sub|esub|esubs|sub|subs|hc|hardsub|korsub|eng|hindi)$"""),
    Regex("""(?i)^(?:nf|netflix|amzn|amazon|dsnp|disney\+?|atvp|hmax|max|hulu|pcok|pmtp)$"""),
    Regex("""(?i)^(?:yify|yts|rarbg|eztv|tgx|galaxyrg|qxr|ettv|sparks|geckos|vxt|ntb|flux|syncopy|psa|pahe|meGusta|megusta|bone|cinefile|tigole)$""")
)

private val TRAILING_GROUP_REGEX = Regex("""-[A-Za-z0-9._]{2,18}$""")

/**
 * Strips technical release metadata (resolution, codecs, audio channels, HDR/source flags, tags)
 * while preserving the video title, season/episode designator (`SxxEyy`), and episode title.
 */
fun cleanVideoTitleForSubtitles(rawName: String): CleanedVideoTitle {
    val trimmed = rawName.trim()
    val lastDotExt = trimmed.substringAfterLast('.', "").lowercase()
    var working = if (lastDotExt in VIDEO_EXTENSIONS && trimmed.contains('.')) {
        trimmed.substringBeforeLast('.')
    } else {
        trimmed
    }

    // Remove square/angle bracket groups first (e.g. [YTS.MX], [1080p], [SubsPlease])
    working = working.replace(Regex("""\[[^\]]*\]|<[^>]*>"""), " ")

    // Remove parenthetical blocks containing technical/release junk, while preserving year of release like (2010)
    working = working.replace(Regex("""\(([^)]*)\)""")) { match ->
        val inner = match.groupValues[1].trim()
        val isYear = Regex("""^(?:19|20)\d{2}$""").matches(inner)
        if (isYear) return@replace " $inner "
        val hasTechToken = inner.split(Regex("""[\s._\-/+]+""")).any { token ->
            token.isNotBlank() && JUNK_TOKEN_PATTERNS.any { it.matches(token) }
        }
        if (hasTechToken || inner.isBlank()) " " else " $inner "
    }

    // Strip release group suffix (only when hyphen-attached to technical tags at the tail)
    val strippedTail = working.replace(Regex("""(?i)(?:1080p|720p|2160p|4k|x264|x265|hevc|h\.?264|h\.?265|aac\S*|ddp?\S*|web-?dl|webrip|bluray)\S*(?:-[A-Za-z0-9._]+)?$""")) { m ->
        m.value.replace(TRAILING_GROUP_REGEX, "")
    }
    working = strippedTail

    // Preserve audio decimal patterns temporarily so dot-splitting strips them cleanly
    working = working.replace(Regex("""(?i)\b(?:aac|ddp?|dd|ac3|eac3)?\s*(?:2|5|7)\.1\b"""), " ")
    working = working.replace(Regex("""(?i)\b2\.0\b"""), " ")

    // Normalize dots and underscores to spaces (keep hyphens between words initially)
    working = working.replace(Regex("""[._]+"""), " ")
    working = working.replace(Regex("""\s+-\s+"""), " ")

    // Parse Season / Episode token: for TV series keep ONLY series name + SxxEyy; for movies keep name + release year
    val seMatch =
        Regex("""(?i)\bs(\d{1,2})\s*e(\d{1,3})\b""").find(working)
            ?: Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b""").find(working)
            ?: Regex("""(?i)\b(?:season|s)\s*(\d{1,2})\s+(?:episode|ep|e)\s*(\d{1,3})\b""").find(working)

    return if (seMatch != null) {
        val season = seMatch.groupValues[1].toIntOrNull()
        val episode = seMatch.groupValues[2].toIntOrNull()
        val beforeRaw = working.substring(0, seMatch.range.first)

        val showTitle = stripJunkTokens(beforeRaw).ifBlank {
            beforeRaw.trim().trim('-', ' ')
        }

        val seTag = if (season != null && episode != null) {
            String.format("S%02dE%02d", season, episode)
        } else ""

        val formatted = listOfNotNull(
            showTitle.takeIf { it.isNotBlank() },
            seTag.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { working.trim() }

        CleanedVideoTitle(
            formatted = formatted,
            searchTitle = showTitle.ifBlank { formatted },
            season = season,
            episode = episode,
            episodeName = null
        )
    } else {
        val cleaned = stripJunkTokens(working, dropTrailingYear = false)
            .ifBlank { working.trim() }
        CleanedVideoTitle(
            formatted = cleaned,
            searchTitle = cleaned,
            season = null,
            episode = null,
            episodeName = null
        )
    }
}

fun parseSearchQuery(rawQuery: String): CleanedVideoTitle {
    val trimmed = rawQuery.trim()
    val seMatch =
        Regex("""(?i)\bs(\d{1,2})\s*e(\d{1,3})\b""").find(trimmed)
            ?: Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b""").find(trimmed)
    return if (seMatch != null) {
        val season = seMatch.groupValues[1].toIntOrNull()
        val episode = seMatch.groupValues[2].toIntOrNull()
        val showTitle = trimmed.substring(0, seMatch.range.first).trim(' ', '-', '.', '_')
        val epName = trimmed.substring(seMatch.range.last + 1).trim(' ', '-', '.', '_').ifBlank { null }
        CleanedVideoTitle(
            formatted = trimmed,
            searchTitle = showTitle.ifBlank { trimmed },
            season = season,
            episode = episode,
            episodeName = epName
        )
    } else {
        CleanedVideoTitle(
            formatted = trimmed,
            searchTitle = trimmed
        )
    }
}

private fun stripJunkTokens(segment: String, dropTrailingYear: Boolean = false): String {
    val normalized = segment
        .replace(Regex("""(?i)\bH\s+(?:264|265)\b"""), "H264")
        .replace(Regex("""(?i)\bDolby\s+Vision\b"""), "DolbyVision")
        .replace(Regex("""(?i)\bDolby\s+Atmos\b"""), "Atmos")
        .replace(Regex("""(?i)\bDual\s+Audio\b"""), "DualAudio")
        .replace(Regex("""(?i)\bDirectors?\s+Cut\b"""), "DirectorsCut")
        .replace(Regex("""(?i)\bWEB\s+DL\b"""), "WEB-DL")

    val tokens = normalized.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }.toMutableList()

    // Strip release group suffix if trailing token starts with '-' or follows technical tags
    val cleanedTokens = mutableListOf<String>()
    for (token in tokens) {
        val cleanTok = token.trim(',', ';', ':')
        val withoutLeadingDash = cleanTok.trimStart('-')
        if (withoutLeadingDash.isBlank()) continue
        if (isJunkToken(withoutLeadingDash)) continue
        // Also strip suffix release tag glued with '-' onto a normal word if preceded by junk or matching release groups
        cleanedTokens.add(cleanTok.trimEnd('-'))
    }

    if (dropTrailingYear && cleanedTokens.size > 1) {
        val last = cleanedTokens.last()
        if (Regex("""^(?:19\d{2}|20\d{2})$""").matches(last)) {
            cleanedTokens.removeAt(cleanedTokens.lastIndex)
        }
    }

    return cleanedTokens
        .joinToString(" ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '_')
}

private fun isJunkToken(token: String): Boolean {
    if (token.equals("DolbyVision", ignoreCase = true) ||
        token.equals("DualAudio", ignoreCase = true) ||
        token.equals("DirectorsCut", ignoreCase = true)
    ) return true
    if (JUNK_TOKEN_PATTERNS.any { it.matches(token) }) return true
    // Common combined tokens like "x265-RARBG" or "10bit-GROUP"
    if (token.contains('-')) {
        val parts = token.split('-')
        if (parts.isNotEmpty() && JUNK_TOKEN_PATTERNS.any { it.matches(parts[0]) }) return true
    }
    return false
}
