package com.excavplayer.player.chapters

import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin ISO BMFF / MP4 / M4V / MOV chapter parser.
 * Supports both:
 * 1. Nero-style `moov -> udta -> chpl` chapter lists
 * 2. QuickTime / Apple timed text chapter tracks (`moov -> trak -> tref -> chap`)
 */
internal object Mp4ChapterParser {

    private val KNOWN_ROOT_BOXES = setOf(
        "ftyp", "moov", "mdat", "free", "skip", "wide", "pnot", "uuid", "meta", "pdin", "moof"
    )
    private const val MAX_CHPL_STRING_BYTES = 4096
    private const val MAX_TABLE_ENTRIES = 10_000

    private data class BoxHeader(
        val type: String,
        val headerStart: Long,
        val dataStart: Long,
        val boxEnd: Long
    )

    private data class SttsEntry(val sampleCount: Int, val sampleDelta: Long)
    private data class StscEntry(val firstChunk: Int, val samplesPerChunk: Int)

    private data class TrackAtom(
        val trackId: Int,
        val chapterTrackIds: List<Int>,
        val timescale: Long,
        val stts: List<SttsEntry>,
        val uniformSampleSize: Int,
        val sampleSizes: List<Int>,
        val stsc: List<StscEntry>,
        val chunkOffsets: List<Long>
    )

    fun looksLikeIsoBmff(source: SeekableSource): Boolean {
        val saved = source.position
        source.position = 0L
        val box = readBoxHeader(source, source.size)
        source.position = saved
        return box != null && box.type in KNOWN_ROOT_BOXES
    }

    fun parse(source: SeekableSource): List<RawChapter> = parseWithDuration(source).first

    fun parseWithDuration(source: SeekableSource): Pair<List<RawChapter>, Long?> {
        source.position = 0L
        var moovEnd = -1L
        var moovDataStart = -1L
        var guard = 0

        while (source.position + 8 <= source.size && guard++ < 512) {
            val box = readBoxHeader(source, source.size) ?: break
            if (box.type == "moov") {
                moovDataStart = box.dataStart
                moovEnd = box.boxEnd
                break
            }
            if (box.boxEnd <= box.headerStart) break
            source.position = box.boxEnd
        }

        if (moovDataStart < 0L || moovEnd <= moovDataStart) return emptyList<RawChapter>() to null

        val neroChapters = mutableListOf<RawChapter>()
        val tracks = mutableListOf<TrackAtom>()
        var movieDurationMs: Long? = null

        source.position = moovDataStart
        while (source.position + 8 <= moovEnd) {
            val child = readBoxHeader(source, moovEnd) ?: break
            when (child.type) {
                "mvhd" -> movieDurationMs = parseMvhdDurationMs(source, child.boxEnd) ?: movieDurationMs
                "udta" -> parseUdtaForChpl(source, child.dataStart, child.boxEnd, neroChapters)
                "meta" -> if (child.boxEnd - child.dataStart > 12) {
                    parseUdtaForChpl(source, child.dataStart + 4L, child.boxEnd, neroChapters)
                }
                "trak" -> parseTrackAtom(source, child.dataStart, child.boxEnd)?.let { tracks.add(it) }
            }
            if (child.boxEnd <= child.headerStart) break
            source.position = child.boxEnd
        }

        val quickTimeChapters = extractQuickTimeTrackChapters(source, tracks)

        val chapters = when {
            quickTimeChapters.isNotEmpty() && neroChapters.isNotEmpty() -> {
                if (quickTimeChapters.size >= neroChapters.size) quickTimeChapters else neroChapters
            }
            quickTimeChapters.isNotEmpty() -> quickTimeChapters
            else -> neroChapters
        }
        return chapters to movieDurationMs
    }

    private fun parseMvhdDurationMs(source: SeekableSource, boxEnd: Long): Long? {
        if (source.position + 20 > boxEnd) return null
        val version = source.readByte() ?: return null
        source.skip(3) // flags
        val timescale: Long?
        val duration: Long?
        when (version) {
            0 -> {
                if (source.position + 16 > boxEnd) return null
                source.skip(8) // creation_time + modification_time
                timescale = source.readUInt32BE()
                duration = source.readUInt32BE()?.takeIf { it != 0xFFFF_FFFFL }
            }
            1 -> {
                if (source.position + 28 > boxEnd) return null
                source.skip(16) // creation_time + modification_time
                timescale = source.readUInt32BE()
                duration = source.readUInt64BE()?.takeIf { it >= 0L }
            }
            else -> return null
        }
        if (timescale == null || timescale <= 0L || duration == null || duration <= 0L) return null
        return ((duration.toDouble() * 1000.0) / timescale.toDouble()).toLong().takeIf { it > 0L }
    }

    private fun parseUdtaForChpl(
        source: SeekableSource,
        udtaStart: Long,
        udtaEnd: Long,
        outChapters: MutableList<RawChapter>
    ) {
        source.position = udtaStart
        while (source.position + 8 <= udtaEnd) {
            val child = readBoxHeader(source, udtaEnd) ?: break
            if (child.type == "chpl") {
                outChapters.addAll(parseChplBox(source, child.boxEnd))
            } else if (child.type == "meta" && child.boxEnd - child.dataStart > 12) {
                // ISO BMFF FullBox meta header has 4 bytes before child boxes
                parseUdtaForChpl(source, child.dataStart + 4L, child.boxEnd, outChapters)
            }
            if (child.boxEnd <= child.headerStart) break
            source.position = child.boxEnd
        }
    }

    private fun parseChplBox(source: SeekableSource, chplEnd: Long): List<RawChapter> {
        if (source.position + 5 > chplEnd) return emptyList()
        val version = source.readByte() ?: return emptyList()
        source.skip(3) // 3-byte flags

        if (version >= 1) {
            if (source.position + 4 > chplEnd) return emptyList()
            source.skip(4) // 32-bit reserved/unknown in Nero chpl v1
        }

        val count = source.readByte() ?: return emptyList()
        if (count <= 0) return emptyList()

        val result = mutableListOf<RawChapter>()
        for (i in 0 until count) {
            if (source.position + 9 > chplEnd) break
            val pts100Ns = source.readUInt64BE() ?: break
            val titleLen = source.readByte() ?: break
            val safeLen = titleLen.coerceAtMost(MAX_CHPL_STRING_BYTES)
                .coerceAtMost((chplEnd - source.position).toInt().coerceAtLeast(0))
            val titleBytes = source.readFully(safeLen) ?: break
            val title = String(titleBytes, StandardCharsets.UTF_8).trimEnd('\u0000').trim()
            val startMs = (pts100Ns / 10_000L).coerceAtLeast(0L)
            result.add(
                RawChapter(
                    id = "mp4_chpl_$i",
                    title = title,
                    startTimeMs = startMs
                )
            )
        }
        return result
    }

    private fun parseTrackAtom(source: SeekableSource, trakStart: Long, trakEnd: Long): TrackAtom? {
        var trackId: Int? = null
        val chapRefs = mutableListOf<Int>()
        var timescale = 0L
        var stts: List<SttsEntry> = emptyList()
        var uniformSampleSize = 0
        var sampleSizes: List<Int> = emptyList()
        var stsc: List<StscEntry> = emptyList()
        var chunkOffsets: List<Long> = emptyList()

        source.position = trakStart
        while (source.position + 8 <= trakEnd) {
            val child = readBoxHeader(source, trakEnd) ?: break
            when (child.type) {
                "tkhd" -> trackId = parseTkhdTrackId(source, child.boxEnd)
                "tref" -> parseTrefForChap(source, child.dataStart, child.boxEnd, chapRefs)
                "mdia" -> {
                    source.position = child.dataStart
                    while (source.position + 8 <= child.boxEnd) {
                        val mdiaChild = readBoxHeader(source, child.boxEnd) ?: break
                        when (mdiaChild.type) {
                            "mdhd" -> timescale = parseMdhdTimescale(source, mdiaChild.boxEnd)
                            "minf" -> {
                                source.position = mdiaChild.dataStart
                                while (source.position + 8 <= mdiaChild.boxEnd) {
                                    val minfChild = readBoxHeader(source, mdiaChild.boxEnd) ?: break
                                    if (minfChild.type == "stbl") {
                                        source.position = minfChild.dataStart
                                        while (source.position + 8 <= minfChild.boxEnd) {
                                            val stblChild = readBoxHeader(source, minfChild.boxEnd) ?: break
                                            when (stblChild.type) {
                                                "stts" -> stts = parseStts(source, stblChild.boxEnd)
                                                "stsz" -> {
                                                    val parsed = parseStsz(source, stblChild.boxEnd)
                                                    uniformSampleSize = parsed.first
                                                    sampleSizes = parsed.second
                                                }
                                                "stsc" -> stsc = parseStsc(source, stblChild.boxEnd)
                                                "stco" -> chunkOffsets = parseStco(source, stblChild.boxEnd, is64Bit = false)
                                                "co64" -> chunkOffsets = parseStco(source, stblChild.boxEnd, is64Bit = true)
                                            }
                                            if (stblChild.boxEnd <= stblChild.headerStart) break
                                            source.position = stblChild.boxEnd
                                        }
                                    }
                                    if (minfChild.boxEnd <= minfChild.headerStart) break
                                    source.position = minfChild.boxEnd
                                }
                            }
                        }
                        if (mdiaChild.boxEnd <= mdiaChild.headerStart) break
                        source.position = mdiaChild.boxEnd
                    }
                }
            }
            if (child.boxEnd <= child.headerStart) break
            source.position = child.boxEnd
        }

        val id = trackId ?: return null
        return TrackAtom(
            trackId = id,
            chapterTrackIds = chapRefs,
            timescale = timescale,
            stts = stts,
            uniformSampleSize = uniformSampleSize,
            sampleSizes = sampleSizes,
            stsc = stsc,
            chunkOffsets = chunkOffsets
        )
    }

    private fun parseTkhdTrackId(source: SeekableSource, boxEnd: Long): Int? {
        if (source.position + 4 > boxEnd) return null
        val version = source.readByte() ?: return null
        source.skip(3) // flags
        // v0: creation(4) + mod(4) + trackId(4)
        // v1: creation(8) + mod(8) + trackId(4)
        val skipTime = if (version == 1) 16L else 8L
        if (source.position + skipTime + 4 > boxEnd) return null
        source.skip(skipTime)
        return source.readUInt32BE()?.toInt()
    }

    private fun parseTrefForChap(
        source: SeekableSource,
        trefStart: Long,
        trefEnd: Long,
        outIds: MutableList<Int>
    ) {
        source.position = trefStart
        while (source.position + 8 <= trefEnd) {
            val child = readBoxHeader(source, trefEnd) ?: break
            if (child.type == "chap") {
                while (source.position + 4 <= child.boxEnd) {
                    val refId = source.readUInt32BE()?.toInt() ?: break
                    if (refId > 0) outIds.add(refId)
                }
            }
            if (child.boxEnd <= child.headerStart) break
            source.position = child.boxEnd
        }
    }

    private fun parseMdhdTimescale(source: SeekableSource, boxEnd: Long): Long {
        if (source.position + 4 > boxEnd) return 0L
        val version = source.readByte() ?: return 0L
        source.skip(3) // flags
        val skipTime = if (version == 1) 16L else 8L
        if (source.position + skipTime + 4 > boxEnd) return 0L
        source.skip(skipTime)
        return source.readUInt32BE() ?: 0L
    }

    private fun parseStts(source: SeekableSource, boxEnd: Long): List<SttsEntry> {
        if (source.position + 8 > boxEnd) return emptyList()
        source.skip(4) // version + flags
        val entryCount = (source.readUInt32BE() ?: return emptyList()).coerceAtMost(MAX_TABLE_ENTRIES.toLong()).toInt()
        val entries = ArrayList<SttsEntry>(entryCount)
        for (i in 0 until entryCount) {
            if (source.position + 8 > boxEnd) break
            val count = (source.readUInt32BE() ?: break).toInt()
            val delta = source.readUInt32BE() ?: break
            if (count > 0) entries.add(SttsEntry(count, delta))
        }
        return entries
    }

    private fun parseStsz(source: SeekableSource, boxEnd: Long): Pair<Int, List<Int>> {
        if (source.position + 12 > boxEnd) return 0 to emptyList()
        source.skip(4) // version + flags
        val uniformSize = (source.readUInt32BE() ?: return 0 to emptyList()).toInt()
        val sampleCount = (source.readUInt32BE() ?: return 0 to emptyList()).coerceAtMost(MAX_TABLE_ENTRIES.toLong()).toInt()
        if (uniformSize > 0) {
            return uniformSize to List(sampleCount) { uniformSize }
        }
        val sizes = ArrayList<Int>(sampleCount)
        for (i in 0 until sampleCount) {
            if (source.position + 4 > boxEnd) break
            sizes.add((source.readUInt32BE() ?: break).toInt())
        }
        return 0 to sizes
    }

    private fun parseStsc(source: SeekableSource, boxEnd: Long): List<StscEntry> {
        if (source.position + 8 > boxEnd) return emptyList()
        source.skip(4) // version + flags
        val entryCount = (source.readUInt32BE() ?: return emptyList()).coerceAtMost(MAX_TABLE_ENTRIES.toLong()).toInt()
        val entries = ArrayList<StscEntry>(entryCount)
        for (i in 0 until entryCount) {
            if (source.position + 12 > boxEnd) break
            val firstChunk = (source.readUInt32BE() ?: break).toInt()
            val samplesPerChunk = (source.readUInt32BE() ?: break).toInt()
            source.skip(4) // sample_description_index
            entries.add(StscEntry(firstChunk, samplesPerChunk))
        }
        return entries
    }

    private fun parseStco(source: SeekableSource, boxEnd: Long, is64Bit: Boolean): List<Long> {
        if (source.position + 8 > boxEnd) return emptyList()
        source.skip(4) // version + flags
        val entryCount = (source.readUInt32BE() ?: return emptyList()).coerceAtMost(MAX_TABLE_ENTRIES.toLong()).toInt()
        val offsets = ArrayList<Long>(entryCount)
        val elemBytes = if (is64Bit) 8L else 4L
        for (i in 0 until entryCount) {
            if (source.position + elemBytes > boxEnd) break
            val offset = if (is64Bit) source.readUInt64BE() else source.readUInt32BE()
            if (offset == null) break
            offsets.add(offset)
        }
        return offsets
    }

    private fun extractQuickTimeTrackChapters(
        source: SeekableSource,
        tracks: List<TrackAtom>
    ): List<RawChapter> {
        val referencedIds = tracks.flatMap { it.chapterTrackIds }.toSet()
        if (referencedIds.isEmpty()) return emptyList()

        val candidateTracks = tracks.filter {
            it.trackId in referencedIds && it.timescale > 0L && it.chunkOffsets.isNotEmpty()
        }
        for (track in candidateTracks) {
            val extracted = extractFromSingleChapterTrack(source, track)
            if (extracted.isNotEmpty()) return extracted
        }
        return emptyList()
    }

    private fun extractFromSingleChapterTrack(
        source: SeekableSource,
        chapterTrack: TrackAtom
    ): List<RawChapter> {

        // Expand stts -> per-sample (startMs, endMs)
        val timingSamples = mutableListOf<Pair<Long, Long>>()
        var ticks = 0L
        for (entry in chapterTrack.stts) {
            for (k in 0 until entry.sampleCount) {
                val startMs = (ticks * 1000L) / chapterTrack.timescale
                ticks += entry.sampleDelta
                val endMs = (ticks * 1000L) / chapterTrack.timescale
                timingSamples.add(startMs to endMs)
                if (timingSamples.size >= MAX_TABLE_ENTRIES) break
            }
            if (timingSamples.size >= MAX_TABLE_ENTRIES) break
        }
        if (timingSamples.isEmpty()) return emptyList()

        // Resolve file offset for every sample across chunks
        val sampleOffsets = resolveSampleOffsets(
            chunkOffsets = chapterTrack.chunkOffsets,
            stsc = chapterTrack.stsc,
            sampleSizes = chapterTrack.sampleSizes,
            maxSamples = timingSamples.size
        )

        val result = mutableListOf<RawChapter>()
        val count = minOf(timingSamples.size, sampleOffsets.size, chapterTrack.sampleSizes.size)
        for (i in 0 until count) {
            val sampleSize = chapterTrack.sampleSizes[i]
            val offset = sampleOffsets[i]
            if (sampleSize < 2 || offset < 0L || offset + sampleSize > source.size) continue

            source.position = offset
            val textLen = source.readUInt16BE() ?: continue
            val readableTextLen = textLen.coerceAtMost(sampleSize - 2).coerceAtMost(MAX_CHPL_STRING_BYTES)
            if (readableTextLen <= 0) continue

            val textBytes = source.readFully(readableTextLen) ?: continue
            val title = decodeChapterText(textBytes)
            val (startMs, endMs) = timingSamples[i]
            result.add(
                RawChapter(
                    id = "mp4_qt_$i",
                    title = title,
                    startTimeMs = startMs,
                    endTimeMs = if (endMs > startMs) endMs else -1L
                )
            )
        }
        return result
    }

    private fun resolveSampleOffsets(
        chunkOffsets: List<Long>,
        stsc: List<StscEntry>,
        sampleSizes: List<Int>,
        maxSamples: Int
    ): List<Long> {
        if (chunkOffsets.isEmpty() || sampleSizes.isEmpty()) return emptyList()
        val offsets = ArrayList<Long>(minOf(sampleSizes.size, maxSamples))
        var sampleIdx = 0
        var stscIdx = 0

        for (chunkZero in chunkOffsets.indices) {
            val chunkOne = chunkZero + 1
            while (stscIdx + 1 < stsc.size && stsc[stscIdx + 1].firstChunk <= chunkOne) {
                stscIdx++
            }
            val samplesInChunk = if (stsc.isNotEmpty()) stsc[stscIdx].samplesPerChunk.coerceAtLeast(1) else 1
            var pos = chunkOffsets[chunkZero]
            for (s in 0 until samplesInChunk) {
                if (sampleIdx >= sampleSizes.size || sampleIdx >= maxSamples) return offsets
                offsets.add(pos)
                pos += sampleSizes[sampleIdx].coerceAtLeast(0)
                sampleIdx++
            }
        }
        return offsets
    }

    private fun readBoxHeader(source: SeekableSource, parentEnd: Long): BoxHeader? {
        val headerStart = source.position
        if (headerStart + 8 > parentEnd) return null
        val size32 = source.readUInt32BE() ?: return null
        val type = source.readFourCc() ?: return null

        val dataStart: Long
        val boxEnd: Long
        when (size32) {
            0L -> {
                dataStart = headerStart + 8
                boxEnd = parentEnd
            }
            1L -> {
                if (headerStart + 16 > parentEnd) return null
                val size64 = source.readUInt64BE() ?: return null
                if (size64 < 16L) return null
                dataStart = headerStart + 16
                boxEnd = minOf(headerStart + size64, parentEnd)
            }
            else -> {
                if (size32 < 8L) return null
                dataStart = headerStart + 8
                boxEnd = minOf(headerStart + size32, parentEnd)
            }
        }

        if (boxEnd < dataStart) return null
        return BoxHeader(type = type, headerStart = headerStart, dataStart = dataStart, boxEnd = boxEnd)
    }

    private fun decodeChapterText(bytes: ByteArray): String {
        val raw = when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            else -> String(bytes, StandardCharsets.UTF_8)
        }
        return raw.removePrefix("\uFEFF").trimEnd('\u0000').trim()
    }
}
