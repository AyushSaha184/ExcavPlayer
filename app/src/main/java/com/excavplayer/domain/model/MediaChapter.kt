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
        private val INTRO_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])(?:nc)?op(?:\s*#?\d+)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val OUTRO_TOKEN_REGEX = Regex("""(?:^|[\s\[\(\-_:/|])(?:nc)?ed(?:\s*#?\d+)?(?:$|[\s\]\)\-_:/|])""", RegexOption.IGNORE_CASE)
        private val GENERIC_CHAPTER_REGEX = Regex("""^(?:chapter|cap\.?|ch\.?|section|scene|track|part)?\s*\d*$""", RegexOption.IGNORE_CASE)

        fun isGenericTitle(title: String): Boolean {
            val clean = title.trim()
            return clean.isEmpty() || GENERIC_CHAPTER_REGEX.matches(clean)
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

            if (rawLower.contains("outro") ||
                rawLower.contains("ending") ||
                rawLower.contains("credits") ||
                rawLower.contains("closing") ||
                rawLower.contains("end titles") ||
                rawLower.contains("end roll") ||
                rawLower.contains("staff roll") ||
                rawLower.contains("abspann") ||
                rawLower.contains("créditos") ||
                rawLower.contains("エンディング") ||
                OUTRO_TOKEN_REGEX.containsMatchIn(rawLower) ||
                OUTRO_TOKEN_REGEX.containsMatchIn(normalized)
            ) {
                return ChapterType.OUTRO
            }

            return ChapterType.REGULAR
        }
    }
}
