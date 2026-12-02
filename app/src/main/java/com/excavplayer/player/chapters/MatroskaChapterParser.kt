package com.excavplayer.player.chapters

import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin EBML/Matroska chapter parser supporting MKV, MKA, and WebM containers.
 * Uses SeekHead when available for instant O(1) jumps to trailing Chapters, and falls
 * back to Segment scanning (skipping Clusters without reading media payloads).
 */
internal object MatroskaChapterParser {

    private const val ID_EBML_HEADER = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_CHAPTERS = 0x1043A770L
    private const val ID_EDITION_ENTRY = 0x45B9L
    private const val ID_EDITION_FLAG_DEFAULT = 0x45DBL
    private const val ID_EDITION_FLAG_HIDDEN = 0x45BDL
    private const val ID_CHAPTER_ATOM = 0xB6L
    private const val ID_CHAPTER_UID = 0x73C4L
    private const val ID_CHAPTER_TIME_START = 0x91L
    private const val ID_CHAPTER_TIME_END = 0x92L
    private const val ID_CHAPTER_FLAG_HIDDEN = 0x98L
    private const val ID_CHAPTER_FLAG_ENABLED = 0x4598L
    private const val ID_CHAPTER_DISPLAY = 0x80L
    private const val ID_CHAP_STRING = 0x85L
    private const val ID_CHAP_LANGUAGE = 0x437CL
    private const val ID_CHAP_LANGUAGE_BCP47 = 0x437DL
    private const val ID_INFO = 0x1549A966L
    private const val ID_TIMECODE_SCALE = 0x2AD7B1L
    private const val ID_DURATION = 0x4489L
    private const val ID_CLUSTER = 0x1F43B675L
    private const val ID_CLUSTER_TIMECODE = 0xE7L

    private const val MAX_TEXT_BYTES = 64 * 1024
    private const val MAX_SEGMENT_SCAN_ELEMENTS = 65_536
    private const val MAX_CLUSTER_INDEX_ENTRIES = 20_000
    private const val TAIL_SCAN_WINDOW_BYTES = 4L * 1024L * 1024L
    private const val TAIL_SCAN_CHUNK_BYTES = 512 * 1024

    data class ClusterSeekIndex(
        val timesUs: LongArray,
        val offsets: LongArray,
        val durationUs: Long
    )

    fun looksLikeEbml(source: SeekableSource): Boolean {
        val saved = source.position
        source.position = 0L
        val id = readElementId(source)
        source.position = saved
        return id == ID_EBML_HEADER || id == ID_SEGMENT
    }

    fun parse(source: SeekableSource): List<RawChapter> = parseWithDuration(source).first

    fun parseWithDuration(source: SeekableSource): Pair<List<RawChapter>, Long?> {
        source.position = 0L
        var segmentDataStart = -1L
        var segmentEnd = source.size

        // Walk top-level EBML elements to locate Segment
        var guard = 0
        while (source.position < source.size && guard++ < 64) {
            val id = readElementId(source) ?: break
            val elemSize = readElementSize(source) ?: break
            val dataStart = source.position
            val nextPos = if (elemSize >= 0) minOf(dataStart + elemSize, source.size) else source.size

            if (id == ID_SEGMENT) {
                segmentDataStart = dataStart
                segmentEnd = nextPos
                break
            }
            if (elemSize < 0) break
            source.position = nextPos
        }

        if (segmentDataStart < 0L) return emptyList<RawChapter>() to null
        source.position = segmentDataStart

        val chapterOffsets = mutableListOf<Long>()
        val extraSeekHeads = mutableListOf<Long>()
        val visitedSeekHeads = hashSetOf<Long>()
        var timecodeScaleNs = 1_000_000L
        var rawDurationTicks = -1.0
        var fallbackChapters: List<RawChapter> = emptyList()
        var scanCount = 0

        fun computeDurationMs(): Long? {
            if (rawDurationTicks <= 0.0) return null
            return ((rawDurationTicks * timecodeScaleNs) / 1_000_000.0).toLong().takeIf { it > 0L }
        }

        // Pass 1: inspect Segment children (SeekHead + Info + early Chapters)
        while (source.position < segmentEnd && scanCount++ < MAX_SEGMENT_SCAN_ELEMENTS) {
            val id = readElementId(source) ?: break
            val elemSize = readElementSize(source) ?: break
            val dataStart = source.position
            val elemEnd = if (elemSize >= 0) minOf(dataStart + elemSize, segmentEnd) else segmentEnd

            when (id) {
                ID_SEEK_HEAD -> {
                    parseSeekHead(source, elemEnd, segmentDataStart, chapterOffsets, extraSeekHeads)
                    source.position = elemEnd
                }
                ID_INFO -> {
                    val (scale, dur) = parseInfoElement(source, elemEnd)
                    if (scale != null) timecodeScaleNs = scale
                    if (dur != null) rawDurationTicks = dur
                    source.position = elemEnd
                }
                ID_CHAPTERS -> {
                    fallbackChapters = parseChaptersElement(source, elemEnd)
                    if (fallbackChapters.isNotEmpty() && rawDurationTicks > 0.0) {
                        return fallbackChapters to computeDurationMs()
                    }
                    source.position = elemEnd
                }
                ID_CLUSTER -> {
                    if (fallbackChapters.isNotEmpty()) {
                        return fallbackChapters to computeDurationMs()
                    }
                    // When leading SeekHead already points to Chapters or chained SeekHeads, jump O(1)
                    // before scanning through thousands of media Clusters.
                    if (chapterOffsets.isNotEmpty() || extraSeekHeads.isNotEmpty()) {
                        val seekHeadChapters = resolveSeekHeadChapters(
                            source = source,
                            segmentDataStart = segmentDataStart,
                            segmentEnd = segmentEnd,
                            chapterOffsets = chapterOffsets,
                            extraSeekHeads = extraSeekHeads,
                            visitedSeekHeads = visitedSeekHeads
                        )
                        if (seekHeadChapters.isNotEmpty()) {
                            return seekHeadChapters to computeDurationMs()
                        }
                    }
                    if (elemSize < 0) break
                    source.position = elemEnd
                }
                else -> {
                    if (elemSize < 0) {
                        // Unknown-size Segment child (commonly streaming Cluster) cannot be skipped in O(1)
                        break
                    }
                    source.position = elemEnd
                }
            }
        }

        val durationMs = computeDurationMs()
        val seekHeadChapters = resolveSeekHeadChapters(
            source = source,
            segmentDataStart = segmentDataStart,
            segmentEnd = segmentEnd,
            chapterOffsets = chapterOffsets,
            extraSeekHeads = extraSeekHeads,
            visitedSeekHeads = visitedSeekHeads
        )
        if (seekHeadChapters.isNotEmpty()) return seekHeadChapters to durationMs

        // Pass 3: tail scan of last 4 MB in bounded 512 KB chunks for trailing Chapters
        if (fallbackChapters.isEmpty() && segmentEnd > segmentDataStart) {
            val tailChapters = scanTrailingChapters(source, segmentDataStart, segmentEnd)
            if (tailChapters.isNotEmpty()) return tailChapters to durationMs
        }

        return fallbackChapters to durationMs
    }

    private fun resolveSeekHeadChapters(
        source: SeekableSource,
        segmentDataStart: Long,
        segmentEnd: Long,
        chapterOffsets: MutableList<Long>,
        extraSeekHeads: MutableList<Long>,
        visitedSeekHeads: MutableSet<Long>
    ): List<RawChapter> {
        // Follow up to 4 unvisited chained SeekHeads if initial SeekHead pointed to a trailing SeekHead
        for (shOffset in extraSeekHeads.distinct().take(4)) {
            if (!visitedSeekHeads.add(shOffset) || shOffset < segmentDataStart || shOffset >= segmentEnd) continue
            source.position = shOffset
            val id = readElementId(source) ?: continue
            val elemSize = readElementSize(source) ?: continue
            if (id == ID_SEEK_HEAD && elemSize > 0) {
                val elemEnd = minOf(source.position + elemSize, segmentEnd)
                parseSeekHead(source, elemEnd, segmentDataStart, chapterOffsets, mutableListOf())
            }
        }

        // Follow SeekHead pointers to Chapters (common when Chapters are written at EOF)
        for (offset in chapterOffsets.distinct()) {
            if (offset < segmentDataStart || offset >= segmentEnd) continue
            source.position = offset
            val id = readElementId(source) ?: continue
            val elemSize = readElementSize(source) ?: continue
            if (id == ID_CHAPTERS) {
                val elemEnd = if (elemSize >= 0) minOf(source.position + elemSize, segmentEnd) else segmentEnd
                val chapters = parseChaptersElement(source, elemEnd)
                if (chapters.isNotEmpty()) return chapters
            }
        }
        return emptyList()
    }

    private fun scanTrailingChapters(
        source: SeekableSource,
        segmentDataStart: Long,
        segmentEnd: Long
    ): List<RawChapter> {
        val windowStart = maxOf(segmentDataStart, segmentEnd - TAIL_SCAN_WINDOW_BYTES)
        if (segmentEnd - windowStart < 16L) return emptyList()

        val overlap = 16L
        var chunkEnd = segmentEnd
        while (chunkEnd > windowStart) {
            val chunkStart = maxOf(windowStart, chunkEnd - TAIL_SCAN_CHUNK_BYTES)
            val scanLen = (chunkEnd - chunkStart).toInt()
            if (scanLen < 8) break

            source.position = chunkStart
            val buf = source.readFully(scanLen) ?: break

            // Match 4-byte EBML Chapters element ID: 0x10 0x43 0xA7 0x70
            for (i in 0..(buf.size - 8)) {
                if (buf[i] == 0x10.toByte() &&
                    buf[i + 1] == 0x43.toByte() &&
                    buf[i + 2] == 0xA7.toByte() &&
                    buf[i + 3] == 0x70.toByte()
                ) {
                    val candidatePos = chunkStart + i + 4L
                    source.position = candidatePos
                    val elemSize = readElementSize(source) ?: continue
                    if (elemSize <= 0L || source.position + elemSize > segmentEnd) continue
                    val parsed = runCatching { parseChaptersElement(source, source.position + elemSize) }.getOrNull()
                    if (!parsed.isNullOrEmpty()) return parsed
                }
            }
            if (chunkStart <= windowStart) break
            chunkEnd = minOf(chunkStart + overlap, chunkEnd - 1L)
        }
        return emptyList()
    }

    private fun parseInfoElement(source: SeekableSource, elemEnd: Long): Pair<Long?, Double?> {
        var timecodeScaleNs: Long? = null
        var rawDurationTicks: Double? = null
        while (source.position < elemEnd) {
            val subId = readElementId(source) ?: break
            val subSize = readElementSize(source) ?: break
            val subDataStart = source.position
            if (subSize < 0 || subDataStart + subSize > elemEnd) break
            when (subId) {
                ID_TIMECODE_SCALE -> timecodeScaleNs = (readUint(source, subSize) ?: 1_000_000L).coerceAtLeast(1L)
                ID_DURATION -> rawDurationTicks = readFloat(source, subSize) ?: rawDurationTicks
            }
            source.position = subDataStart + subSize
        }
        return timecodeScaleNs to rawDurationTicks
    }

    private fun parseSeekHead(
        source: SeekableSource,
        seekHeadEnd: Long,
        segmentDataStart: Long,
        outChapterOffsets: MutableList<Long>,
        outExtraSeekHeads: MutableList<Long>
    ) {
        while (source.position < seekHeadEnd) {
            val id = readElementId(source) ?: break
            val size = readElementSize(source) ?: break
            val elemEnd = if (size >= 0) minOf(source.position + size, seekHeadEnd) else seekHeadEnd
            if (id == ID_SEEK) {
                var targetId: Long? = null
                var relPos: Long? = null
                while (source.position < elemEnd) {
                    val subId = readElementId(source) ?: break
                    val subSize = readElementSize(source) ?: break
                    if (subSize < 0 || source.position + subSize > elemEnd) break
                    when (subId) {
                        ID_SEEK_ID -> targetId = readUint(source, subSize)
                        ID_SEEK_POSITION -> relPos = readUint(source, subSize)
                        else -> source.position += subSize
                    }
                }
                if (relPos != null && relPos >= 0L) {
                    when (targetId) {
                        ID_CHAPTERS -> outChapterOffsets.add(segmentDataStart + relPos)
                        ID_SEEK_HEAD -> outExtraSeekHeads.add(segmentDataStart + relPos)
                    }
                }
            }
            source.position = elemEnd
        }
    }

    private data class ParsedEdition(
        val isDefault: Boolean,
        val isHidden: Boolean,
        val chapters: List<RawChapter>
    )

    private fun parseChaptersElement(source: SeekableSource, chaptersEnd: Long): List<RawChapter> {
        val editions = mutableListOf<ParsedEdition>()
        while (source.position < chaptersEnd) {
            val id = readElementId(source) ?: break
            val size = readElementSize(source) ?: break
            val elemEnd = if (size >= 0) minOf(source.position + size, chaptersEnd) else chaptersEnd
            if (id == ID_EDITION_ENTRY) {
                editions.add(parseEditionEntry(source, elemEnd))
            }
            source.position = elemEnd
        }
        val visibleEditions = editions.filter { !it.isHidden && it.chapters.isNotEmpty() }
        val chosen = visibleEditions.maxByOrNull { edition ->
            val defaultScore = if (edition.isDefault) 1000 else 0
            val namedScore = edition.chapters.count { it.title.isNotBlank() } * 10
            defaultScore + namedScore + edition.chapters.size
        } ?: editions.firstOrNull { it.chapters.isNotEmpty() }
        return chosen?.chapters.orEmpty()
    }

    private fun parseEditionEntry(source: SeekableSource, editionEnd: Long): ParsedEdition {
        var isDefault = false
        var isHidden = false
        val chapters = mutableListOf<RawChapter>()

        while (source.position < editionEnd) {
            val id = readElementId(source) ?: break
            val size = readElementSize(source) ?: break
            val elemEnd = if (size >= 0) minOf(source.position + size, editionEnd) else editionEnd
            when (id) {
                ID_EDITION_FLAG_DEFAULT -> {
                    isDefault = (readUint(source, size) ?: 0L) != 0L
                }
                ID_EDITION_FLAG_HIDDEN -> {
                    isHidden = (readUint(source, size) ?: 0L) != 0L
                }
                ID_CHAPTER_ATOM -> {
                    parseChapterAtom(source, elemEnd, chapters)
                }
            }
            source.position = elemEnd
        }
        return ParsedEdition(isDefault = isDefault, isHidden = isHidden, chapters = chapters)
    }

    private data class DisplayEntry(
        val text: String,
        val lang: String
    )

    private fun parseChapterAtom(
        source: SeekableSource,
        atomEnd: Long,
        outChapters: MutableList<RawChapter>
    ) {
        var uid: Long? = null
        var startNs: Long? = null
        var endNs: Long? = null
        var hidden = false
        var enabled = true
        val displays = mutableListOf<DisplayEntry>()
        val nestedChapters = mutableListOf<RawChapter>()

        while (source.position < atomEnd) {
            val id = readElementId(source) ?: break
            val size = readElementSize(source) ?: break
            val elemEnd = if (size >= 0) minOf(source.position + size, atomEnd) else atomEnd

            when (id) {
                ID_CHAPTER_UID -> uid = readUint(source, size)
                ID_CHAPTER_TIME_START -> startNs = readUint(source, size)
                ID_CHAPTER_TIME_END -> endNs = readUint(source, size)
                ID_CHAPTER_FLAG_HIDDEN -> hidden = (readUint(source, size) ?: 0L) != 0L
                ID_CHAPTER_FLAG_ENABLED -> enabled = (readUint(source, size) ?: 1L) != 0L
                ID_CHAPTER_DISPLAY -> parseChapterDisplay(source, elemEnd)?.let { displays.add(it) }
                ID_CHAPTER_ATOM -> parseChapterAtom(source, elemEnd, nestedChapters)
            }
            source.position = elemEnd
        }

        if (enabled && !hidden && startNs != null) {
            val startMs = startNs / 1_000_000L
            val endMs = if (endNs != null && endNs > startNs) endNs / 1_000_000L else -1L
            val preferredTitle = displays
                .firstOrNull { it.text.isNotBlank() && it.lang.startsWith("en", ignoreCase = true) }
                ?.text
                ?: displays.firstOrNull { it.text.isNotBlank() }?.text
                ?: ""

            outChapters.add(
                RawChapter(
                    id = uid?.let { "mkv_$it" } ?: "",
                    title = preferredTitle,
                    startTimeMs = startMs,
                    endTimeMs = endMs
                )
            )
        }
        outChapters.addAll(nestedChapters)
    }

    private fun parseChapterDisplay(source: SeekableSource, displayEnd: Long): DisplayEntry? {
        var text = ""
        var lang = ""
        while (source.position < displayEnd) {
            val id = readElementId(source) ?: break
            val size = readElementSize(source) ?: break
            val elemEnd = if (size >= 0) minOf(source.position + size, displayEnd) else displayEnd
            when (id) {
                ID_CHAP_STRING -> text = readUtf8String(source, size)
                ID_CHAP_LANGUAGE_BCP47 -> lang = readUtf8String(source, size)
                ID_CHAP_LANGUAGE -> if (lang.isBlank()) lang = readUtf8String(source, size)
            }
            source.position = elemEnd
        }
        return if (text.isNotBlank()) DisplayEntry(text.trim(), lang.trim()) else null
    }

    private fun vintLength(firstByte: Int): Int? {
        if (firstByte == 0) return null
        for (i in 0 until 8) {
            if ((firstByte and (0x80 shr i)) != 0) return i + 1
        }
        return null
    }

    private fun readElementId(source: SeekableSource): Long? {
        val first = source.readByte() ?: return null
        val len = vintLength(first) ?: return null
        if (source.remaining() < len - 1) return null

        var id = first.toLong()
        for (i in 1 until len) {
            val b = source.readByte() ?: return null
            id = (id shl 8) or b.toLong()
        }
        return id
    }

    private fun readElementSize(source: SeekableSource): Long? {
        val first = source.readByte() ?: return null
        val len = vintLength(first) ?: return null
        if (source.remaining() < len - 1) return null

        val mask = 0xFF shr len
        var value = (first and mask).toLong()
        var allOnes = (first and mask) == mask
        for (i in 1 until len) {
            val b = source.readByte() ?: return null
            if (b != 0xFF) allOnes = false
            value = (value shl 8) or b.toLong()
        }
        return if (allOnes) -1L else value
    }

    private fun readUint(source: SeekableSource, size: Long): Long? {
        if (size == 0L) return 0L
        if (size !in 1L..8L || size > source.remaining()) return null
        val bytes = source.readFully(size.toInt()) ?: return null
        var value = 0L
        for (b in bytes) {
            value = (value shl 8) or (b.toLong() and 0xFF)
        }
        return value
    }

    private fun readUtf8String(source: SeekableSource, size: Long): String {
        if (size <= 0L || size > source.remaining()) return ""
        val capped = size.coerceAtMost(MAX_TEXT_BYTES.toLong()).toInt()
        val bytes = source.readFully(capped) ?: return ""
        if (size > capped) {
            source.skip(size - capped)
        }
        return String(bytes, StandardCharsets.UTF_8).trimEnd('\u0000')
    }

    /**
     * Scans Segment -> Cluster offsets & timecodes when an MKV lacks Cues so seeking works
     * cleanly at Cluster boundaries instead of jumping back to 0:00.
     */
    fun buildClusterIndex(source: SeekableSource): ClusterSeekIndex? {
        if (!looksLikeEbml(source)) return null
        source.position = 0L
        var segmentDataStart = -1L
        var segmentEnd = source.size

        var guard = 0
        while (source.position < source.size && guard++ < 64) {
            val id = readElementId(source) ?: break
            val elemSize = readElementSize(source) ?: break
            val dataStart = source.position
            val nextPos = if (elemSize >= 0) minOf(dataStart + elemSize, source.size) else source.size
            if (id == ID_SEGMENT) {
                segmentDataStart = dataStart
                segmentEnd = nextPos
                break
            }
            if (elemSize < 0) break
            source.position = nextPos
        }

        if (segmentDataStart < 0L) return null
        source.position = segmentDataStart

        var timecodeScaleNs = 1_000_000L
        var rawDurationTicks = -1.0
        val times = ArrayList<Long>(256)
        val offsets = ArrayList<Long>(256)
        var elementCount = 0

        while (source.position < segmentEnd && elementCount++ < MAX_CLUSTER_INDEX_ENTRIES + 64) {
            val elemStart = source.position
            val id = readElementId(source) ?: break
            val elemSize = readElementSize(source) ?: break
            val dataStart = source.position
            val elemEnd = if (elemSize >= 0) minOf(dataStart + elemSize, segmentEnd) else segmentEnd

            when (id) {
                ID_INFO -> {
                    val (scale, dur) = parseInfoElement(source, elemEnd)
                    if (scale != null) timecodeScaleNs = scale
                    if (dur != null) rawDurationTicks = dur
                    source.position = elemEnd
                }
                ID_CLUSTER -> {
                    var clusterTimeUs = -1L
                    val probeLimit = minOf(dataStart + 64L, elemEnd)
                    while (source.position < probeLimit) {
                        val subId = readElementId(source) ?: break
                        val subSize = readElementSize(source) ?: break
                        val subDataStart = source.position
                        if (subSize < 0 || subDataStart + subSize > elemEnd) break
                        if (subId == ID_CLUSTER_TIMECODE) {
                            val tc = readUint(source, subSize)
                            if (tc != null) {
                                clusterTimeUs = (tc * timecodeScaleNs) / 1000L
                            }
                            break
                        }
                        source.position = subDataStart + subSize
                    }
                    if (clusterTimeUs >= 0L && (times.isEmpty() || clusterTimeUs > times.last())) {
                        times.add(clusterTimeUs)
                        offsets.add(elemStart)
                        if (times.size >= MAX_CLUSTER_INDEX_ENTRIES) break
                    }
                    if (elemSize <= 0L) break
                    source.position = elemEnd
                }
                else -> {
                    if (elemSize < 0L) break
                    source.position = elemEnd
                }
            }
        }

        if (times.size < 2) return null

        val infoDurUs = if (rawDurationTicks > 0.0) {
            ((rawDurationTicks * timecodeScaleNs) / 1000.0).toLong()
        } else 0L
        val lastTimeUs = times.last()
        val avgDeltaUs = ((lastTimeUs - times.first()) / (times.size - 1)).coerceAtLeast(1_000_000L)
        val estimatedDurUs = maxOf(infoDurUs, lastTimeUs + avgDeltaUs)

        return ClusterSeekIndex(
            timesUs = times.toLongArray(),
            offsets = offsets.toLongArray(),
            durationUs = estimatedDurUs
        )
    }

    private fun readFloat(source: SeekableSource, size: Long): Double? {
        return when (size) {
            4L -> {
                val bits = readUint(source, 4L)?.toInt() ?: return null
                java.lang.Float.intBitsToFloat(bits).toDouble()
            }
            8L -> {
                val bits = readUint(source, 8L) ?: return null
                java.lang.Double.longBitsToDouble(bits)
            }
            else -> null
        }
    }
}
