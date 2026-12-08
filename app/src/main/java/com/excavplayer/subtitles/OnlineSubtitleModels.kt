package com.excavplayer.subtitles

import kotlinx.serialization.Serializable

enum class SubtitleSource(val displayName: String) {
    ALL("All"),
    OPENSUBTITLES("OpenSubtitles"),
    PODNAPISI("Podnapisi"),
    GESTDOWN("Gestdown"),
    ANIMETOSHO("AnimeTosho"),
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

sealed interface OnlineSubtitleStreamEvent {
    data class Partial(val items: List<OnlineSubtitleResult>) : OnlineSubtitleStreamEvent
    data class Completed(val outcome: SubtitleSearchOutcome) : OnlineSubtitleStreamEvent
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
    Regex("""(?i)^(?:2160p|4320p|4k|8k|uhd|fhd|hd|qhd|sd|1080p|1080i|720p|576p|480p|360p|240p|\d{3,4}x\d{3,4})$"""),
    Regex("""(?i)^(?:x264|x265|h264|h\.?264|h265|h\.?265|hevc|avc|av1|vp9|vp8|xvid|divx|mpeg2|mpeg4|10bit|8bit|12bit|hi10p?|8b|10b)$"""),
    Regex("""(?i)^(?:bluray|blu-?ray|bdrip|brrip|webrip|web-?dl|webdl|web|hdrip|hdtv|pdtv|dvdrip|dvd|bdremux|remux|cam|camrip|hdcam|ts|telesync|hdts|tc|screener|dvdscr|r5|pre-?dvd|vhsrip)$"""),
    Regex("""(?i)^(?:proper|repack|rerip|internal|extended|unrated|uncut|directors?\.?cut|theatrical|imax|hybrid|complete|remastered|criterion|hq|line|v\d+)$"""),
    Regex("""(?i)^(?:hdr|hdr10|hdr10\+|hdr10plus|sdr|dv|dovi|dolby\.?vision|hlg|atmos|truehd|dts(?:-?hd)?|ma|ac3|eac3|ddp?|dd\+|aac|flac|opus|mp3|vorbis|pcm|lpcm)$"""),
    Regex("""(?i)^(?:aac|ddp?|dd|ac3|eac3|dts|flac|opus)?(?:2\.0|5\.1|7\.1|2ch|6ch|8ch)$"""),
    Regex("""(?i)^(?:2\.0|5\.1|7\.1|2ch|6ch|8ch|\d+fps)$"""),
    Regex("""(?i)^(?:dual|dual\.?audio|multi|multi\.?audio|multi\.?sub|esub|esubs|msub|msubs|sub|subs|subbed|dub|dubbed|hc|hardsub|hardsubs|korsub|raw)$"""),
    Regex("""(?i)^(?:eng|english|hindi|hin|tam|tamil|tel|telugu|mal|malayalam|kan|kannada|kor|korean|jap|japanese|chi|chinese|spa|spanish|fre|french|ger|german|ita|italian|rus|russian)$"""),
    Regex("""(?i)^(?:nf|netflix|amzn|amazon|dsnp|disney\+?|atvp|hmax|max|hulu|pcok|pmtp|zee5|sonyliv|hotstar|voot|jiocinema)$"""),
    Regex("""(?i)^(?:yify|yts(?:\.[a-z]+)?|rarbg|eztv|tgx|galaxyrg|qxr|ettv|sparks|geckos|vxt|ntb|flux|syncopy|psa|pahe(?:\.[a-z]+)?|megusta|bone|cinefile|tigole|cmrg|etrg|fgt|evo|ade|subsplease|erai-?raws|horriblesubs|judas|ember)$"""),
    Regex("""(?i)^(?:4khdhub|hdhub\w*|vegamovies\w*|uhdmovies\w*|moviesmod\w*|katmoviehd\w*|filmyzilla\w*|worldfree4u\w*|mkvcinemas\w*|bolly4u\w*|9xmovies\w*|moviesflix\w*|olamovies\w*|skymovies\w*|extramovies\w*|cinevood\w*|desiremovies\w*|khatrimaza\w*|1337x|torrentgalaxy)(?:\.[a-z]{2,4})?$"""),
    Regex("""(?i)^[a-z0-9]{1,20}\.(?:com|net|org|tv|in|mx|to|cc|ws|me|info|biz|lol|live|club)$"""),
    Regex("""(?i)^(?:\d+(?:\.\d+)?)(?:mb|gb|kbps|mbps)$""")
)

private val TRAILING_GROUP_REGEX = Regex("""-[A-Za-z0-9._]{2,22}$""")

/**
 * Returns the clean display title for a video filename:
 * movie title + year, or series/anime name + `SxxEyy`, falling back to the raw name if empty.
 */
fun formatDisplayTitle(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return rawName
    return cleanVideoTitleForSubtitles(trimmed).formatted.ifBlank { trimmed }
}

/**
 * Strips technical release metadata (resolution, codecs, audio channels, HDR/source flags, site/group tags)
 * while preserving the video title + release year (for movies) or series name + `SxxEyy` (for series/anime).
 */
fun cleanVideoTitleForSubtitles(rawName: String): CleanedVideoTitle {
    val trimmed = rawName.trim()
    val lastDotExt = trimmed.substringAfterLast('.', "").lowercase()
    var working = if (lastDotExt in VIDEO_EXTENSIONS && trimmed.contains('.')) {
        trimmed.substringBeforeLast('.')
    } else {
        trimmed
    }

    // Remove square/angle/curly bracket groups first (e.g. [YTS.MX], [1080p], [SubsPlease])
    working = working.replace(Regex("""\[[^\]]*\]|<[^>]*>|\{[^}]*\}"""), " ")

    // Remove parenthetical metadata like (ADE-4kHDHub), (1080p x265), (Dual Audio), preserving only release year (19xx/20xx)
    working = working.replace(Regex("""\(([^)]*)\)""")) { match ->
        val inner = match.groupValues[1].trim()
        val yearMatch = Regex("""\b((?:19|20)\d{2})\b""").find(inner)
        if (Regex("""^(?:19|20)\d{2}$""").matches(inner)) {
            " $inner "
        } else if (yearMatch != null && (inner.containsTechOrReleaseTag())) {
            " ${yearMatch.groupValues[1]} "
        } else {
            " "
        }
    }

    // Strip site domains and hyphen-attached group tails anywhere after release tags
    working = working.replace(Regex("""(?i)\b(?:4k)?hdhub\S*"""), " ")
    working = working.replace(Regex("""(?i)\b(?:1080p|720p|2160p|4320p|4k|x264|x265|hevc|h\.?264|h\.?265|aac\S*|ddp?\S*|web-?dl|webrip|bluray|bdrip|hdrip|esubs?|msubs?|10bit|dual[\s._-]*audio)\S*(?:-[A-Za-z0-9._]+)*$""")) { m ->
        m.value.replace(TRAILING_GROUP_REGEX, "")
    }
    working = working.replace(TRAILING_GROUP_REGEX) { m ->
        val groupName = m.value.trimStart('-')
        if (JUNK_TOKEN_PATTERNS.any { it.matches(groupName) } || groupName.any { it.isDigit() } || groupName == groupName.uppercase()) {
            ""
        } else {
            m.value
        }
    }

    // Preserve audio decimal patterns temporarily so dot-splitting strips them cleanly
    working = working.replace(Regex("""(?i)\b(?:aac|ddp?|dd|ac3|eac3)?\s*(?:2|5|7)\.1\b"""), " ")
    working = working.replace(Regex("""(?i)\b2\.0\b"""), " ")

    // Normalize dots and underscores to spaces (preserve intra-word hyphens like Spider-Man)
    working = working.replace(Regex("""[._]+"""), " ")
    working = working.replace(Regex("""\s+-\s+"""), " - ")

    // Parse Season / Episode token: for TV series & anime keep ONLY show name + SxxEyy; for movies keep name + release year
    val seMatch =
        Regex("""(?i)\bs(\d{1,2})\s*e(\d{1,3})\b""").find(working)
            ?: Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b""").find(working)
            ?: Regex("""(?i)\b(?:season|s)\s*(\d{1,2})\s+(?:episode|ep|e)\s*(\d{1,3})\b""").find(working)

    if (seMatch != null) {
        val season = seMatch.groupValues[1].toIntOrNull()
        val episode = seMatch.groupValues[2].toIntOrNull()
        val beforeRaw = working.substring(0, seMatch.range.first)

        val showTitle = stripJunkTokens(beforeRaw, dropTrailingYear = true).ifBlank {
            beforeRaw.trim().trim('-', ' ')
        }

        val seTag = if (season != null && episode != null) {
            String.format("S%02dE%02d", season, episode)
        } else ""

        val formatted = listOfNotNull(
            showTitle.takeIf { it.isNotBlank() },
            seTag.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { working.trim() }

        return CleanedVideoTitle(
            formatted = formatted,
            searchTitle = showTitle.ifBlank { formatted },
            season = season,
            episode = episode,
            episodeName = null
        )
    }

    // Check anime/standalone episode designators (e.g. "Show Ep 08", "Show Episode 12", "Show - 08")
    val epOnlyMatch =
        Regex("""(?i)\b(?:episode|ep)\s*#?(\d{1,3})\b""").find(working)
            ?: Regex("""\s+-\s+(\d{2,3})(?:v\d+)?(?=\s|$)""").find(working)

    if (epOnlyMatch != null) {
        val epNum = epOnlyMatch.groupValues[1].toIntOrNull()
        if (epNum != null && epNum in 1..1899) {
            val beforeRaw = working.substring(0, epOnlyMatch.range.first)
            val showTitle = stripJunkTokens(beforeRaw, dropTrailingYear = true).ifBlank {
                beforeRaw.trim().trim('-', ' ')
            }
            val seTag = String.format("S01E%02d", epNum)
            val formatted = listOfNotNull(
                showTitle.takeIf { it.isNotBlank() },
                seTag
            ).joinToString(" ")
            return CleanedVideoTitle(
                formatted = formatted,
                searchTitle = showTitle.ifBlank { formatted },
                season = 1,
                episode = epNum,
                episodeName = null
            )
        }
    }

    // Movie branch: keep movie title + release year (truncate trailing junk after release year if tech/group follows)
    val cleanedNoDash = working.replace(Regex("""\s+-\s+"""), " ")
    val cleaned = stripMovieJunkTokens(cleanedNoDash)
        .ifBlank { cleanedNoDash.trim() }
    return CleanedVideoTitle(
        formatted = cleaned,
        searchTitle = cleaned,
        season = null,
        episode = null,
        episodeName = null
    )
}

private fun String.containsTechOrReleaseTag(): Boolean {
    return split(Regex("""[\s._\-/+]+""")).any { token ->
        token.isNotBlank() && JUNK_TOKEN_PATTERNS.any { it.matches(token) }
    }
}

private fun stripMovieJunkTokens(segment: String): String {
    val tokens = stripJunkTokens(segment, dropTrailingYear = false)
        .split(Regex("""\s+"""))
        .filter { it.isNotBlank() }
    if (tokens.size <= 1) return tokens.joinToString(" ")

    // Find release year (non-first token 1920..2099); keep words up to & including that year if trailing junk remained
    val yearIdx = tokens.indexOfLast { tok ->
        Regex("""^(?:19[2-9]\d|20\d{2})$""").matches(tok)
    }
    val sliced = if (yearIdx > 0) {
        tokens.subList(0, yearIdx + 1)
    } else {
        tokens
    }
    return sliced.joinToString(" ").trim(' ', '-', '_')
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
    // Common combined tokens like "x265-RARBG", "10bit-GROUP", "ADE-4kHDHub"
    if (token.contains('-')) {
        val parts = token.split('-')
        if (parts.isNotEmpty() && (
                JUNK_TOKEN_PATTERNS.any { it.matches(parts[0]) } ||
                parts.all { p -> p.isBlank() || JUNK_TOKEN_PATTERNS.any { it.matches(p) } } ||
                (parts.size > 1 && JUNK_TOKEN_PATTERNS.any { it.matches(parts.last()) })
            )
        ) return true
    }
    return false
}
