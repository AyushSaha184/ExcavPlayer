package com.excavplayer.domain.model

enum class ChapterType {
    REGULAR,
    INTRO,
    OUTRO,
    RECAP,
    PREVIEW
}

data class MediaChapter(
    val id: String,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val type: ChapterType = determineChapterType(title)
) {
    companion object {
        private val LEADING_INDEX_REGEX = Regex("""^(?:\d{1,3}[\s._\-:)]+|chapter\s+\d+[\s._\-:]+)+""", RegexOption.IGNORE_CASE)
        private val INTRO_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])(?:nc)?op(?:\s*[#_v\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val NCED_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])nced(?:\s*[#_v.\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val UPPERCASE_ED_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])ED(?:\s*[#_v.\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""")
        private val BRACKETED_ED_TOKEN_REGEX = Regex("""[\(\[]\s*ed(?:\s*[#_v.\-]?\d+[a-z]?)?\s*[\)\]]""", RegexOption.IGNORE_CASE)
        private val STANDALONE_ED_REGEX = Regex("""^ed(?:\s*[#_v.\-]?\d+[a-z]?)?$""", RegexOption.IGNORE_CASE)
        private val OUTRO_WORD_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])outro(?:\s*[#_v.\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val ENDING_NUMBERED_REGEX = Regex("""^ending\s*[#_v.\-]?\d+[a-z]?$""", RegexOption.IGNORE_CASE)
        private val PLURAL_CREDITS_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])credits(?:\s*#?\d+)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val GENERIC_CHAPTER_REGEX = Regex(
            """^(?:(?:chapter|chap\.?|cap\.?|ch\.?|section|scene|track|part|marker|segment)\s*#?\d*|(?:bookmark|cue|split|title)\s*#?\d+|untitled|\d{1,3}|#\d{1,3})$""",
            RegexOption.IGNORE_CASE
        )
        private val TIMESTAMP_GENERIC_REGEX = Regex(
            """^(?:(?:(?:chapter|chap\.?|cap\.?|ch\.?|section|scene|track|part|marker|segment|bookmark|cue|split|title)\s*#?\d*|\d{1,3})\s*[\s.\-:]*)*[\[\(]?\d{1,2}:\d{2}(?::\d{2}(?:[.,]\d{1,3})?)?[\]\)]?$""",
            RegexOption.IGNORE_CASE
        )

        fun isGenericTitle(title: String): Boolean {
            val clean = title.trim()
            return clean.isEmpty() ||
                GENERIC_CHAPTER_REGEX.matches(clean) ||
                TIMESTAMP_GENERIC_REGEX.matches(clean)
        }

        private fun hasExplicitOutroMarker(title: String, rawLower: String, normalized: String): Boolean {
            return normalized in setOf(
                "end", "the end", "fin", "ende", "fim", "fine",
                "outro", "ending", "closing", "credits", "cast", "staff"
            ) ||
                ENDING_NUMBERED_REGEX.matches(normalized) ||
                OUTRO_WORD_REGEX.containsMatchIn(rawLower) ||
                OUTRO_WORD_REGEX.containsMatchIn(normalized) ||
                rawLower.contains("end credit") ||
                rawLower.contains("end-credit") ||
                rawLower.contains("end_credit") ||
                rawLower.contains("endcredits") ||
                rawLower.contains("closing credit") ||
                rawLower.contains("final credit") ||
                rawLower.contains("full credit") ||
                rawLower.contains("main credit") ||
                rawLower.contains("movie credit") ||
                rawLower.contains("film credit") ||
                rawLower.contains("show credit") ||
                rawLower.contains("episode credit") ||
                rawLower.contains("series credit") ||
                rawLower.contains("staff credit") ||
                rawLower.contains("cast credit") ||
                rawLower.contains("production credit") ||
                rawLower.contains("ending credit") ||
                rawLower.contains("end title") ||
                rawLower.contains("end-title") ||
                rawLower.contains("closing title") ||
                rawLower.contains("ending title") ||
                rawLower.contains("end roll") ||
                rawLower.contains("end-roll") ||
                rawLower.contains("end_roll") ||
                rawLower.contains("staff roll") ||
                rawLower.contains("credit roll") ||
                rawLower.contains("rolling credit") ||
                rawLower.contains("ending roll") ||
                rawLower.contains("closing roll") ||
                rawLower.contains("credits crawl") ||
                rawLower.contains("end crawl") ||
                rawLower.contains("end-crawl") ||
                rawLower.contains("closing crawl") ||
                rawLower.contains("ending crawl") ||
                rawLower.contains("main on end") ||
                rawLower.contains("main-on-end") ||
                rawLower.contains("end sequence") ||
                rawLower.contains("closing sequence") ||
                rawLower.contains("ending sequence") ||
                rawLower.contains("credit sequence") ||
                rawLower.contains("end theme") ||
                rawLower.contains("ending theme") ||
                rawLower.contains("closing theme") ||
                rawLower.contains("ed theme") ||
                rawLower.contains("end song") ||
                rawLower.contains("ending song") ||
                rawLower.contains("closing song") ||
                rawLower.contains("ed song") ||
                rawLower.contains("end music") ||
                rawLower.contains("ending music") ||
                rawLower.contains("closing music") ||
                rawLower.contains("ending animation") ||
                rawLower.contains("end card") ||
                rawLower.contains("ending card") ||
                rawLower.contains("end slate") ||
                rawLower.contains("episode ending") ||
                rawLower.contains("show ending") ||
                rawLower.contains("series ending") ||
                rawLower.contains("anime ending") ||
                rawLower.contains("cast & crew") ||
                rawLower.contains("cast and crew") ||
                rawLower.contains("staff & cast") ||
                rawLower.contains("cast & staff") ||
                rawLower.contains("cast and staff") ||
                rawLower.contains("production staff") ||
                rawLower.contains("acknowledgments") ||
                rawLower.contains("acknowledgements") ||
                rawLower.contains("abspann") ||
                rawLower.contains("nachspann") ||
                rawLower.contains("schlussabspann") ||
                rawLower.contains("créditos") ||
                rawLower.contains("creditos") ||
                rawLower.contains("encerramento") ||
                rawLower.contains("générique") ||
                rawLower.contains("generique de fin") ||
                rawLower.contains("titres de fin") ||
                rawLower.contains("titoli di coda") ||
                rawLower.contains("エンディング") ||
                rawLower.contains("スタッフロール") ||
                rawLower.contains("クレジット") ||
                rawLower.contains("エンドロール") ||
                rawLower.contains("エンドクレジット") ||
                rawLower.contains("スタッフクレジット") ||
                rawLower.contains("титр") ||
                rawLower.contains("片尾") ||
                rawLower.contains("演职员表") ||
                rawLower.contains("制作人员") ||
                rawLower.contains("엔딩") ||
                rawLower.contains("크레딧") ||
                rawLower.contains("제작진") ||
                PLURAL_CREDITS_TOKEN_REGEX.containsMatchIn(rawLower) ||
                PLURAL_CREDITS_TOKEN_REGEX.containsMatchIn(normalized) ||
                NCED_TOKEN_REGEX.containsMatchIn(rawLower) ||
                NCED_TOKEN_REGEX.containsMatchIn(normalized) ||
                UPPERCASE_ED_TOKEN_REGEX.containsMatchIn(title) ||
                BRACKETED_ED_TOKEN_REGEX.containsMatchIn(rawLower) ||
                STANDALONE_ED_REGEX.matches(normalized)
        }

        fun determineChapterType(title: String): ChapterType {
            val trimmed = title.trim()
            val rawLower = trimmed.lowercase()
            if (rawLower.isEmpty()) return ChapterType.REGULAR

            val normalized = rawLower
                .replace(LEADING_INDEX_REGEX, "")
                .trim('[', ']', '(', ')', '-', '_', ':', '.', ' ')

            // Do not treat post-credit / mid-credit bonus scenes as outro credits
            if (rawLower.contains("post-credit") ||
                rawLower.contains("post credit") ||
                rawLower.contains("after credit") ||
                rawLower.contains("after-credit") ||
                rawLower.contains("mid-credits scene") ||
                rawLower.contains("mid credits scene") ||
                rawLower.contains("mid-credit scene") ||
                rawLower.contains("mid credit scene") ||
                rawLower.contains("bonus scene") ||
                rawLower.contains("stinger")
            ) {
                return ChapterType.REGULAR
            }

            // Check Preview/Teaser before Recap/Outro unless title explicitly includes credits/outro
            val isPreviewTitle = rawLower.contains("preview") ||
                rawLower.contains("next time") ||
                rawLower.contains("next episode") ||
                rawLower.contains("sneak peek") ||
                normalized == "teaser" ||
                normalized == "trailer"
            if (isPreviewTitle && !hasExplicitOutroMarker(trimmed, rawLower, normalized)) {
                return ChapterType.PREVIEW
            }

            if (rawLower.contains("recap") ||
                rawLower.contains("previously") ||
                rawLower.contains("last time") ||
                rawLower.contains("story so far") ||
                rawLower.contains("before we begin") ||
                rawLower.contains("synopsis") ||
                rawLower.contains("rückblick") ||
                rawLower.contains("あらすじ")
            ) {
                return ChapterType.RECAP
            }

            if (rawLower.contains("intro") ||
                rawLower.contains("opening") ||
                rawLower.contains("prologue") ||
                rawLower.contains("main titles") ||
                rawLower.contains("title sequence") ||
                rawLower.contains("theme song") ||
                rawLower.contains("vorspann") ||
                rawLower.contains("apertura") ||
                rawLower.contains("ouverture") ||
                rawLower.contains("オープニング") ||
                INTRO_TOKEN_REGEX.containsMatchIn(rawLower) ||
                INTRO_TOKEN_REGEX.containsMatchIn(normalized)
            ) {
                return ChapterType.INTRO
            }

            if (hasExplicitOutroMarker(trimmed, rawLower, normalized)) {
                return ChapterType.OUTRO
            }

            return ChapterType.REGULAR
        }
    }
}
