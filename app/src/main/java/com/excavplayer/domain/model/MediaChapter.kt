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
        private val OUTRO_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])(?:nc)?ed(?:\s*[#_v\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val CREDIT_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])credits?(?:\s*#?\d+)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val GENERIC_CHAPTER_REGEX = Regex("""^(?:(?:chapter|cap\.?|ch\.?|section|scene|track|part|marker|segment)\s*\d*|untitled)$""", RegexOption.IGNORE_CASE)
        private val TIMESTAMP_GENERIC_REGEX = Regex("""^(?:(?:chapter|cap\.?|ch\.?|section|scene|track|part|marker|segment)\s*\d*[\s.\-:]*)?\d{1,2}:\d{2}(?::\d{2}(?:[.,]\d{1,3})?)?$""", RegexOption.IGNORE_CASE)

        fun isGenericTitle(title: String): Boolean {
            val clean = title.trim()
            return clean.isEmpty() ||
                GENERIC_CHAPTER_REGEX.matches(clean) ||
                TIMESTAMP_GENERIC_REGEX.matches(clean)
        }

        fun determineChapterType(title: String): ChapterType {
            val rawLower = title.lowercase().trim()
            if (rawLower.isEmpty()) return ChapterType.REGULAR

            val normalized = rawLower
                .replace(LEADING_INDEX_REGEX, "")
                .trim('[', ']', '(', ')', '-', '_', ':', '.', ' ')

            // Check Preview/Teaser first so "Next Episode Preview" doesn't misclassify as Recap/Outro
            if (rawLower.contains("preview") ||
                rawLower.contains("next time") ||
                rawLower.contains("next episode") ||
                rawLower.contains("sneak peek") ||
                normalized == "teaser" ||
                normalized == "trailer"
            ) {
                return ChapterType.PREVIEW
            }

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

            if (normalized == "end" ||
                normalized == "the end" ||
                normalized == "fin" ||
                normalized == "ende" ||
                normalized == "fim" ||
                normalized == "fine" ||
                rawLower.contains("outro") ||
                rawLower.contains("ending") ||
                rawLower.contains("closing") ||
                rawLower.contains("end title") ||
                rawLower.contains("end roll") ||
                rawLower.contains("staff roll") ||
                rawLower.contains("credit roll") ||
                rawLower.contains("rolling credit") ||
                rawLower.contains("credits crawl") ||
                rawLower.contains("end crawl") ||
                rawLower.contains("main on end") ||
                rawLower.contains("main-on-end") ||
                rawLower.contains("end sequence") ||
                rawLower.contains("closing sequence") ||
                rawLower.contains("cast & crew") ||
                rawLower.contains("cast and crew") ||
                rawLower.contains("end theme") ||
                rawLower.contains("endcredits") ||
                rawLower.contains("abspann") ||
                rawLower.contains("nachspann") ||
                rawLower.contains("créditos") ||
                rawLower.contains("creditos") ||
                rawLower.contains("générique") ||
                rawLower.contains("generique de fin") ||
                rawLower.contains("titres de fin") ||
                rawLower.contains("titoli di coda") ||
                rawLower.contains("エンディング") ||
                rawLower.contains("スタッフロール") ||
                rawLower.contains("クレジット") ||
                rawLower.contains("титр") ||
                rawLower.contains("片尾") ||
                rawLower.contains("演职员表") ||
                CREDIT_TOKEN_REGEX.containsMatchIn(rawLower) ||
                CREDIT_TOKEN_REGEX.containsMatchIn(normalized) ||
                OUTRO_TOKEN_REGEX.containsMatchIn(rawLower) ||
                OUTRO_TOKEN_REGEX.containsMatchIn(normalized)
            ) {
                return ChapterType.OUTRO
            }

            return ChapterType.REGULAR
        }
    }
}
