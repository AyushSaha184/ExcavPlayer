package com.excavplayer.player.chapters

/**
 * Parses external chapter sidecar formats:
 * - OGM (`CHAPTER01=00:00:00.000` / `CHAPTER01NAME=Intro`)
 * - Matroska XML (`<ChapterAtom>` / `<ChapterTimeStart>` / `<ChapterString>`)
 * - Simple timestamped lines & WebVTT chapter cues (`00:01:23.000 Title`, `00:00:00.000 --> 00:01:30.000`)
 */
internal object SidecarChapterParser {

    private val OGM_LINE_REGEX = Regex("""(?i)^CHAPTER(\d+)(NAME)?=(.+)$""")
    private val VTT_ARROW_REGEX = Regex("""^(\d{1,2}:)?\d{1,2}:\d{2}(?:[.,]\d{1,3})?\s*-->\s*(\d{1,2}:)?\d{1,2}:\d{2}(?:[.,]\d{1,3})?""")
    private val TIMESTAMP_LINE_REGEX = Regex("""^((?:\d{1,2}:)?\d{1,2}:\d{2}(?:[.,]\d{1,3})?)\s+(?:-\s*)?(.+)$""")
    private val XML_ATOM_REGEX = Regex("""<ChapterAtom>(.*?)</ChapterAtom>""", RegexOption.DOT_MATCHES_ALL)
    private val XML_START_REGEX = Regex("""<ChapterTimeStart>\s*(.*?)\s*</ChapterTimeStart>""")
    private val XML_END_REGEX = Regex("""<ChapterTimeEnd>\s*(.*?)\s*</ChapterTimeEnd>""")
    private val XML_TITLE_REGEX = Regex("""<ChapterString>\s*(.*?)\s*</ChapterString>""", RegexOption.DOT_MATCHES_ALL)

    fun parse(content: String): List<RawChapter> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.contains("<ChapterAtom>", ignoreCase = true)) {
            val xml = parseMatroskaXml(trimmed)
            if (xml.isNotEmpty()) return xml
        }

        val lines = trimmed.lines()
        val ogm = parseOgm(lines)
        if (ogm.isNotEmpty()) return ogm

        val vtt = parseWebVttCues(lines)
        if (vtt.isNotEmpty()) return vtt

        return parseTimestampLines(lines)
    }

    private fun parseMatroskaXml(xml: String): List<RawChapter> {
        val chapters = mutableListOf<RawChapter>()
        var idx = 0
        for (match in XML_ATOM_REGEX.findAll(xml)) {
            val block = match.groupValues[1]
            val startStr = XML_START_REGEX.find(block)?.groupValues?.get(1) ?: continue
            val startMs = parseTimestampMs(startStr) ?: continue
            val endStr = XML_END_REGEX.find(block)?.groupValues?.get(1)
            val endMs = endStr?.let { parseTimestampMs(it) } ?: -1L
            val title = XML_TITLE_REGEX.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            chapters.add(
                RawChapter(
                    id = "xml_${idx++}",
                    title = title,
                    startTimeMs = startMs,
                    endTimeMs = endMs
                )
            )
        }
        return chapters
    }

    private fun parseOgm(lines: List<String>): List<RawChapter> {
        val starts = LinkedHashMap<String, Long>()
        val names = LinkedHashMap<String, String>()

        for (rawLine in lines) {
            val match = OGM_LINE_REGEX.matchEntire(rawLine.trim()) ?: continue
            val index = match.groupValues[1]
            val isName = match.groupValues[2].equals("NAME", ignoreCase = true)
            val value = match.groupValues[3].trim()
            if (isName) {
                names[index] = value
            } else {
                parseTimestampMs(value)?.let { starts[index] = it }
            }
        }

        if (starts.isEmpty()) return emptyList()
        return starts.entries.map { (idx, startMs) ->
            RawChapter(
                id = "ogm_$idx",
                title = names[idx].orEmpty(),
                startTimeMs = startMs
            )
        }
    }

    private fun parseWebVttCues(lines: List<String>): List<RawChapter> {
        val chapters = mutableListOf<RawChapter>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (VTT_ARROW_REGEX.containsMatchIn(line)) {
                val parts = line.split("-->")
                val startMs = parts.getOrNull(0)?.trim()?.let { parseTimestampMs(it) }
                val endMs = parts.getOrNull(1)?.trim()?.substringBefore(' ')?.let { parseTimestampMs(it) } ?: -1L
                val textLines = mutableListOf<String>()
                var j = i + 1
                while (j < lines.size && lines[j].isNotBlank()) {
                    textLines.add(lines[j].trim())
                    j++
                }
                if (startMs != null) {
                    chapters.add(
                        RawChapter(
                            id = "vtt_${chapters.size}",
                            title = textLines.joinToString(" ").trim(),
                            startTimeMs = startMs,
                            endTimeMs = endMs
                        )
                    )
                }
                i = j
            } else {
                i++
            }
        }
        return chapters
    }

    private fun parseTimestampLines(lines: List<String>): List<RawChapter> {
        val chapters = mutableListOf<RawChapter>()
        for (raw in lines) {
            val match = TIMESTAMP_LINE_REGEX.matchEntire(raw.trim()) ?: continue
            val startMs = parseTimestampMs(match.groupValues[1]) ?: continue
            val title = match.groupValues[2].trim()
            chapters.add(
                RawChapter(
                    id = "txt_${chapters.size}",
                    title = title,
                    startTimeMs = startMs
                )
            )
        }
        return chapters
    }

    fun parseTimestampMs(raw: String): Long? {
        val clean = raw.trim().replace(',', '.')
        if (clean.isEmpty()) return null

        if (!clean.contains(':')) {
            val asLong = clean.toLongOrNull()
            if (asLong != null && !clean.contains('.')) {
                return asLong.coerceAtLeast(0L)
            }
            val secs = clean.toDoubleOrNull() ?: return null
            return (secs * 1000.0).toLong().coerceAtLeast(0L)
        }

        val parts = clean.split(':')
        if (parts.size !in 2..3) return null

        val secondsPart = parts.last().toDoubleOrNull() ?: return null
        val minutesPart = parts[parts.size - 2].toLongOrNull() ?: return null
        val hoursPart = if (parts.size == 3) (parts[0].toLongOrNull() ?: return null) else 0L

        val totalMs = ((hoursPart * 3600L) + (minutesPart * 60L)) * 1000L + kotlin.math.round(secondsPart * 1000.0).toLong()
        return totalMs.coerceAtLeast(0L)
    }
}
