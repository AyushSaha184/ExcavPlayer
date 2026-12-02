package com.excavplayer.domain.model

enum class ChapterType {
    REGULAR,
    INTRO,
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
        private val INTRO_WORD_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])intro(?:duction)?(?:\s*[#_v.\-]?\d+[a-z]?)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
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

        fun determineChapterType(title: String): ChapterType {
            val trimmed = title.trim()
            val rawLower = trimmed.lowercase()
            if (rawLower.isEmpty()) return ChapterType.REGULAR

            val normalized = rawLower
                .replace(LEADING_INDEX_REGEX, "")
                .trim('[', ']', '(', ')', '-', '_', ':', '.', ' ')

            // Never classify post/mid-credit bonus scenes or ending/closing segments as intro/recap
            if (rawLower.contains("post-credit") ||
                rawLower.contains("post credit") ||
                rawLower.contains("after credit") ||
                rawLower.contains("after-credit") ||
                rawLower.contains("mid-credits scene") ||
                rawLower.contains("mid credits scene") ||
                rawLower.contains("mid-credit scene") ||
                rawLower.contains("mid credit scene") ||
                rawLower.contains("bonus scene") ||
                rawLower.contains("stinger") ||
                rawLower.contains("outro") ||
                rawLower.contains("end theme") ||
                rawLower.contains("ending theme") ||
                rawLower.contains("closing theme") ||
                rawLower.contains("end song") ||
                rawLower.contains("ending song") ||
                rawLower.contains("closing song") ||
                rawLower.contains("end credit") ||
                rawLower.contains("ending credit") ||
                rawLower.contains("closing credit")
            ) {
                return ChapterType.REGULAR
            }

            if (rawLower.contains("preview") ||
                rawLower.contains("next time") ||
                rawLower.contains("next episode") ||
                rawLower.contains("sneak peek") ||
                normalized == "teaser" ||
                normalized == "trailer"
            ) {
                return ChapterType.PREVIEW
            }

            if (rawLower.contains("recap") ||
                normalized == "previously" ||
                rawLower.contains("previously on") ||
                rawLower.contains("last time on") ||
                rawLower.contains("story so far") ||
                rawLower.contains("before we begin") ||
                normalized == "synopsis" ||
                rawLower.contains("episode synopsis") ||
                rawLower.contains("rückblick") ||
                rawLower.contains("あらすじ")
            ) {
                return ChapterType.RECAP
            }

            if (INTRO_WORD_REGEX.containsMatchIn(rawLower) ||
                INTRO_WORD_REGEX.containsMatchIn(normalized) ||
                normalized == "opening" ||
                rawLower.contains("opening theme") ||
                rawLower.contains("opening song") ||
                rawLower.contains("opening credit") ||
                rawLower.contains("opening sequence") ||
                rawLower.contains("opening title") ||
                rawLower.contains("opening animation") ||
                rawLower.contains("anime opening") ||
                rawLower.contains("show opening") ||
                rawLower.contains("series opening") ||
                rawLower.contains("episode opening") ||
                normalized == "prologue" ||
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

            return ChapterType.REGULAR
        }
    }
}
