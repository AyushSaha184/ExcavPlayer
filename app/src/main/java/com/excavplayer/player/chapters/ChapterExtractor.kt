package com.excavplayer.player.chapters

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.ChapterTocFrame
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.domain.model.ChapterType
import com.excavplayer.domain.model.MediaChapter
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfo
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

data class RawChapter(
    val id: String = "",
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long = -1L
)

@OptIn(UnstableApi::class)
@Singleton
class ChapterExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger
) {
    companion object {
        private const val TAG = "ChapterExtractor"
        private const val MAX_CHAPTERS_LIMIT = 500
        private const val DEDUP_THRESHOLD_MS = 500L
        private val GENERIC_TITLE_REGEX = Regex("""^chapter\s*\d+$""", RegexOption.IGNORE_CASE)
    }

    /**
     * Extracts chapters directly from container binary structures (Matroska/WebM EBML
     * or MP4/M4V/MOV `chpl` + `tref/chap` chapter tracks), or adjacent sidecar files.
     */
    suspend fun extractFromUri(uriString: String, videoDurationMs: Long? = null): List<MediaChapter> =
        withContext(Dispatchers.IO) {
            val localPath = resolveLocalPath(uriString)

            // 1. Check adjacent sidecar files for local paths
            if (localPath != null) {
                val sidecarChapters = loadSidecarChapters(localPath, videoDurationMs)
                if (sidecarChapters.isNotEmpty()) {
                    return@withContext sidecarChapters
                }
            }

            // 2. Parse container directly over SeekableSource (local path or SAF/MediaStore content:// FD)
            val source = SeekableSourceOpener.open(context, uriString, localPath)
            val (containerRaw, containerDurationMs) = if (source != null) {
                source.use { seekable ->
                    extractFromSeekableWithDuration(seekable, uriHint = localPath ?: uriString)
                }
            } else {
                emptyList<RawChapter>() to null
            }

            if (containerRaw.isNotEmpty()) {
                val resolvedDuration = videoDurationMs?.takeIf { it > 0L } ?: containerDurationMs
                val normalized = sanitizeAndNormalize(containerRaw, resolvedDuration)
                logger.i(TAG, "Extracted ${normalized.size} container chapters for $uriString (dur=$resolvedDuration)")
                return@withContext normalized
            }

            // 3. FFmpeg (nextlib-mediainfo) fallback for additional containers (AVI, TS, OGM, FLV, edge-case MKV/MP4)
            val mediaInfoRaw = extractWithMediaInfoFallback(uriString, localPath)
            if (mediaInfoRaw.first.isNotEmpty()) {
                val resolvedDuration = videoDurationMs?.takeIf { it > 0L } ?: mediaInfoRaw.second
                val normalized = sanitizeAndNormalize(mediaInfoRaw.first, resolvedDuration)
                logger.i(TAG, "Extracted ${normalized.size} chapters via MediaInfo fallback for $uriString")
                return@withContext normalized
            }

            emptyList()
        }

    private fun extractWithMediaInfoFallback(
        uriString: String,
        localPath: String?
    ): Pair<List<RawChapter>, Long?> {
        return runCatching {
            var mediaInfo: MediaInfo? = null
            try {
                mediaInfo = if (localPath != null && File(localPath).exists()) {
                    MediaInfoBuilder().from(localPath).build()
                } else {
                    val uri = Uri.parse(uriString)
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        MediaInfoBuilder().from(pfd).build()
                    }
                }
                val info = mediaInfo ?: return emptyList<RawChapter>() to null
                val raw = info.chapters.mapIndexedNotNull { idx, ch ->
                    if (ch.start < 0L) null
                    else RawChapter(
                        id = "ff_ch_${ch.index}_$idx",
                        title = ch.title.orEmpty(),
                        startTimeMs = ch.start,
                        endTimeMs = if (ch.end > ch.start) ch.end else -1L
                    )
                }
                val dur = info.duration.takeIf { it > 0L }
                raw to dur
            } finally {
                runCatching { mediaInfo?.release() }
            }
        }.getOrElse { emptyList<RawChapter>() to null }
    }

    internal fun extractFromSeekable(source: SeekableSource, uriHint: String = ""): List<RawChapter> =
        extractFromSeekableWithDuration(source, uriHint).first

    internal fun extractFromSeekableWithDuration(
        source: SeekableSource,
        uriHint: String = ""
    ): Pair<List<RawChapter>, Long?> {
        val ext = uriHint.substringAfterLast('.', "").lowercase()
        return when {
            MatroskaChapterParser.looksLikeEbml(source) || ext in setOf("mkv", "mka", "webm") -> {
                val mkv = runCatching { MatroskaChapterParser.parseWithDuration(source) }.getOrElse {
                    logger.d(TAG, "Matroska chapter parse failed: ${it.message}")
                    emptyList<RawChapter>() to null
                }
                if (mkv.first.isNotEmpty()) mkv else tryMp4FallbackWithDuration(source, mkv.second)
            }
            Mp4ChapterParser.looksLikeIsoBmff(source) || ext in setOf("mp4", "m4v", "m4a", "mov", "3gp") -> {
                val mp4 = runCatching { Mp4ChapterParser.parseWithDuration(source) }.getOrElse {
                    logger.d(TAG, "MP4 chapter parse failed: ${it.message}")
                    emptyList<RawChapter>() to null
                }
                if (mp4.first.isNotEmpty()) mp4 else tryMkvFallbackWithDuration(source, mp4.second)
            }
            else -> emptyList<RawChapter>() to null
        }
    }

    private fun tryMp4FallbackWithDuration(
        source: SeekableSource,
        existingDurationMs: Long?
    ): Pair<List<RawChapter>, Long?> =
        if (Mp4ChapterParser.looksLikeIsoBmff(source)) {
            val mp4 = runCatching { Mp4ChapterParser.parseWithDuration(source) }
                .getOrDefault(emptyList<RawChapter>() to null)
            mp4.first to (mp4.second ?: existingDurationMs)
        } else {
            emptyList<RawChapter>() to existingDurationMs
        }

    private fun tryMkvFallbackWithDuration(
        source: SeekableSource,
        existingDurationMs: Long?
    ): Pair<List<RawChapter>, Long?> =
        if (MatroskaChapterParser.looksLikeEbml(source)) {
            val mkv = runCatching { MatroskaChapterParser.parseWithDuration(source) }
                .getOrDefault(emptyList<RawChapter>() to null)
            mkv.first to (mkv.second ?: existingDurationMs)
        } else {
            emptyList<RawChapter>() to existingDurationMs
        }

    /**
     * Extracts dynamic chapters exposed by Media3 Tracks metadata (ID3 ChapterFrame, Vorbis comments).
     */
    fun extractFromTracks(tracks: Tracks, videoDurationMs: Long? = null): List<MediaChapter> {
        val raw = mutableListOf<RawChapter>()
        for (group in tracks.groups) {
            val mediaTrackGroup = group.mediaTrackGroup
            for (i in 0 until mediaTrackGroup.length) {
                val metadata = mediaTrackGroup.getFormat(i).metadata ?: continue
                raw.addAll(extractRawFromMetadata(metadata))
            }
        }
        return sanitizeAndNormalize(raw, videoDurationMs)
    }

    /**
     * Extracts dynamic chapters from Media3 Metadata callbacks.
     */
    fun extractFromMetadata(metadata: Metadata, videoDurationMs: Long? = null): List<MediaChapter> {
        val raw = extractRawFromMetadata(metadata)
        val normalized = sanitizeAndNormalize(raw, videoDurationMs)
        if (normalized.isNotEmpty()) {
            logger.i(TAG, "Extracted ${normalized.size} chapters from metadata")
        }
        return normalized
    }

    fun parseSidecarChapters(content: String, videoDurationMs: Long? = null): List<MediaChapter> {
        return sanitizeAndNormalize(SidecarChapterParser.parse(content), videoDurationMs)
    }

    fun parseTimestampMs(raw: String): Long? = SidecarChapterParser.parseTimestampMs(raw)

    fun sanitizeAndNormalize(rawChapters: List<RawChapter>, videoDurationMs: Long? = null): List<MediaChapter> {
        if (rawChapters.isEmpty()) return emptyList()

        val validDuration = videoDurationMs?.takeIf { it > 0L }
        val filtered = rawChapters
            .filter { it.startTimeMs >= 0L }
            .filter { validDuration == null || it.startTimeMs < validDuration }
            .sortedWith(compareBy<RawChapter> { it.startTimeMs }.thenByDescending { titleSpecificityScore(it.title) })

        if (filtered.isEmpty()) return emptyList()

        val deduped = mutableListOf<RawChapter>()
        for (candidate in filtered) {
            val existingIndex = deduped.indexOfLast { kotlin.math.abs(candidate.startTimeMs - it.startTimeMs) < DEDUP_THRESHOLD_MS }
            if (existingIndex >= 0) {
                val existing = deduped[existingIndex]
                val bestTitle = if (titleSpecificityScore(candidate.title) > titleSpecificityScore(existing.title)) {
                    candidate.title
                } else {
                    existing.title
                }
                val bestEnd = maxOf(existing.endTimeMs, candidate.endTimeMs)
                deduped[existingIndex] = existing.copy(
                    title = bestTitle,
                    startTimeMs = minOf(existing.startTimeMs, candidate.startTimeMs),
                    endTimeMs = bestEnd
                )
            } else {
                deduped.add(candidate)
            }
        }

        val capped = deduped.take(MAX_CHAPTERS_LIMIT)
        val normalized = ArrayList<MediaChapter>(capped.size)

        for (i in capped.indices) {
            val current = capped[i]
            val nextStart = capped.getOrNull(i + 1)?.startTimeMs
            val resolvedEnd = when {
                nextStart != null && (current.endTimeMs <= current.startTimeMs || current.endTimeMs > nextStart) -> nextStart
                current.endTimeMs > current.startTimeMs -> {
                    if (validDuration != null) minOf(current.endTimeMs, validDuration) else current.endTimeMs
                }
                nextStart != null -> nextStart
                validDuration != null -> validDuration
                else -> current.startTimeMs
            }

            val cleanTitle = sanitizeTitle(current.title, i)
            val stableId = current.id.ifBlank { "chap_${i}_${current.startTimeMs}" }
            normalized.add(
                MediaChapter(
                    id = stableId,
                    title = cleanTitle,
                    startTimeMs = current.startTimeMs,
                    endTimeMs = resolvedEnd
                )
            )
        }
        return inferGenericSegmentTypes(normalized, validDuration)
    }

    /**
     * Filters normalized chapters strictly to Intro, Recap, and Outro segments.
     */
    fun filterSkipSegments(chapters: List<MediaChapter>): List<MediaChapter> {
        return chapters.filter {
            it.type == ChapterType.INTRO ||
                it.type == ChapterType.RECAP ||
                it.type == ChapterType.OUTRO
        }
    }

    private fun inferGenericSegmentTypes(
        chapters: List<MediaChapter>,
        videoDurationMs: Long?
    ): List<MediaChapter> {
        if (chapters.size < 2 || videoDurationMs == null || videoDurationMs < 180_000L) {
            return chapters
        }

        val updated = chapters.toMutableList()
        val hasExplicitIntro = updated.any { it.type == ChapterType.INTRO }
        val hasExplicitOutro = updated.any { it.type == ChapterType.OUTRO }
        val hasExplicitRecap = updated.any { it.type == ChapterType.RECAP }

        var introIndex = updated.indexOfFirst { it.type == ChapterType.INTRO }
        if (!hasExplicitIntro && videoDurationMs >= 360_000L) {
            val earlyWindowMs = minOf((videoDurationMs * 0.25).toLong(), 360_000L)
            for (i in 0 until updated.lastIndex) {
                val ch = updated[i]
                val segDur = ch.endTimeMs - ch.startTimeMs
                if (ch.type == ChapterType.REGULAR &&
                    MediaChapter.isGenericTitle(ch.title) &&
                    ch.startTimeMs <= earlyWindowMs &&
                    segDur in 40_000L..150_000L
                ) {
                    val hasLongBodyAfter = (i + 1 until updated.size).any { j ->
                        (updated[j].endTimeMs - updated[j].startTimeMs) >= 180_000L
                    }
                    if (hasLongBodyAfter) {
                        updated[i] = ch.copy(title = "Intro", type = ChapterType.INTRO)
                        introIndex = i
                        break
                    }
                }
            }
        }

        if (!hasExplicitRecap && introIndex > 0) {
            val first = updated[introIndex - 1]
            val segDur = first.endTimeMs - first.startTimeMs
            if (first.type == ChapterType.REGULAR &&
                MediaChapter.isGenericTitle(first.title) &&
                first.startTimeMs <= 15_000L &&
                segDur in 15_000L..75_000L
            ) {
                updated[introIndex - 1] = first.copy(title = "Recap", type = ChapterType.RECAP)
            }
        }

        if (!hasExplicitOutro && !looksLikeUniformAutoChapters(updated)) {
            val isLongVideo = videoDurationMs >= 2_400_000L
            val minOutroStartMs = if (isLongVideo) {
                maxOf((videoDurationMs * 0.80).toLong(), videoDurationMs - 900_000L)
            } else {
                maxOf((videoDurationMs * 0.78).toLong(), videoDurationMs - 360_000L)
            }
            val maxOutroDurMs = when {
                videoDurationMs >= 5_400_000L -> 900_000L
                isLongVideo -> 720_000L
                else -> 240_000L
            }
            val minBodyDurMs = if (videoDurationMs < 600_000L) {
                maxOf(120_000L, (videoDurationMs * 0.45).toLong())
            } else {
                180_000L
            }

            fun isOutroCandidate(idx: Int): Boolean {
                if (idx !in 1 until updated.size) return false
                val ch = updated[idx]
                val segDur = ch.endTimeMs - ch.startTimeMs
                if (ch.type != ChapterType.REGULAR || !MediaChapter.isGenericTitle(ch.title)) return false
                if (ch.startTimeMs < minOutroStartMs) return false
                if (segDur !in 15_000L..maxOutroDurMs) return false
                val hasLongBodyBefore = (0 until idx).any { j ->
                    (updated[j].endTimeMs - updated[j].startTimeMs) >= minBodyDurMs
                }
                if (!hasLongBodyBefore) return false
                if ((videoDurationMs - ch.endTimeMs) > 240_000L) return false
                return (idx + 1 until updated.size).all { k ->
                    val tail = updated[k]
                    tail.type == ChapterType.PREVIEW || (tail.endTimeMs - tail.startTimeMs) <= 75_000L
                }
            }

            val minCandidateIdx = maxOf(1, updated.lastIndex - 3)
            for (idx in updated.lastIndex downTo minCandidateIdx) {
                if (!isOutroCandidate(idx)) continue
                val ch = updated[idx]
                val segDur = ch.endTimeMs - ch.startTimeMs
                val canYieldToEarlier = segDur <= 65_000L && (idx == updated.lastIndex || segDur < 25_000L)
                val supersededByEarlier = canYieldToEarlier && (idx - 1 downTo minCandidateIdx).any { earlierIdx ->
                    val betweenAreNonStory = (earlierIdx + 1 until idx).all { mid ->
                        val m = updated[mid]
                        m.type == ChapterType.PREVIEW || (m.endTimeMs - m.startTimeMs) < 25_000L
                    }
                    betweenAreNonStory &&
                        isOutroCandidate(earlierIdx) &&
                        (updated[earlierIdx].endTimeMs - updated[earlierIdx].startTimeMs) >= maxOf(45_000L, segDur * 2)
                }
                if (supersededByEarlier) continue
                updated[idx] = ch.copy(title = "Outro", type = ChapterType.OUTRO)
                break
            }
        }

        return updated
    }

    private fun looksLikeUniformAutoChapters(chapters: List<MediaChapter>): Boolean {
        if (chapters.size < 5) return false
        if (!chapters.all { it.type == ChapterType.REGULAR && MediaChapter.isGenericTitle(it.title) }) {
            return false
        }
        val durations = chapters.map { it.endTimeMs - it.startTimeMs }
        val bodySorted = durations.dropLast(1).sorted()
        val median = bodySorted[bodySorted.size / 2]
        if (median < 120_000L) return false
        val bodyUniform = bodySorted.all { kotlin.math.abs(it - median) <= median * 0.15 }
        val tailMatchesInterval = kotlin.math.abs(durations.last() - median) <= median * 0.25
        return bodyUniform && tailMatchesInterval
    }

    private fun sanitizeTitle(rawTitle: String, index: Int): String {
        val noControl = rawTitle
            .replace(Regex("""[\u0000-\u001F\u007F\uFFFD]"""), " ")
            .trim()
            .trim('?', '-', '–', '—')
            .trim()
        val hasAlphanumeric = noControl.any { it.isLetterOrDigit() }
        return if (hasAlphanumeric) noControl else "Chapter ${index + 1}"
    }

    private fun titleSpecificityScore(title: String): Int {
        val clean = title.trim()
        return when {
            clean.isEmpty() -> 0
            GENERIC_TITLE_REGEX.matches(clean) -> 1
            else -> 2
        }
    }

    private fun extractRawFromMetadata(metadata: Metadata): List<RawChapter> {
        val chapters = mutableListOf<RawChapter>()
        val vorbisStarts = mutableMapOf<String, Long>()
        val vorbisNames = mutableMapOf<String, String>()

        for (i in 0 until metadata.length()) {
            when (val entry = metadata.get(i)) {
                is ChapterFrame -> {
                    var title = ""
                    for (j in 0 until entry.subFrameCount) {
                        val sub = entry.getSubFrame(j)
                        when {
                            sub is TextInformationFrame && sub.values.isNotEmpty() -> {
                                title = sub.values.first().trim()
                                break
                            }
                            sub is CommentFrame && sub.text.isNotBlank() && title.isBlank() -> {
                                title = sub.text.trim()
                            }
                        }
                    }
                    val startMs = entry.startTimeMs.toLong()
                    val endMs = if (entry.endTimeMs > entry.startTimeMs) entry.endTimeMs.toLong() else -1L
                    if (startMs >= 0L) {
                        chapters.add(
                            RawChapter(
                                id = entry.chapterId,
                                title = title,
                                startTimeMs = startMs,
                                endTimeMs = endMs
                            )
                        )
                    }
                }
                is VorbisComment -> {
                    val key = entry.key.uppercase()
                    if (key.startsWith("CHAPTER")) {
                        val suffix = key.removePrefix("CHAPTER")
                        if (suffix.endsWith("NAME")) {
                            val idx = suffix.removeSuffix("NAME")
                            vorbisNames[idx] = entry.value.trim()
                        } else {
                            SidecarChapterParser.parseTimestampMs(entry.value)?.let { ms ->
                                vorbisStarts[suffix] = ms
                            }
                        }
                    }
                }
                is ChapterTocFrame -> {
                    for (j in 0 until entry.subFrameCount) {
                        val sub = entry.getSubFrame(j)
                        if (sub is ChapterFrame) {
                            val subTitle = (0 until sub.subFrameCount)
                                .mapNotNull { idx -> (sub.getSubFrame(idx) as? TextInformationFrame)?.values?.firstOrNull()?.trim() }
                                .firstOrNull().orEmpty()
                            val startMs = sub.startTimeMs.toLong()
                            val endMs = if (sub.endTimeMs > sub.startTimeMs) sub.endTimeMs.toLong() else -1L
                            if (startMs >= 0L) {
                                chapters.add(RawChapter(sub.chapterId, subTitle, startMs, endMs))
                            }
                        }
                    }
                }
            }
        }

        for ((idx, startMs) in vorbisStarts) {
            chapters.add(
                RawChapter(
                    id = "vorbis_$idx",
                    title = vorbisNames[idx].orEmpty(),
                    startTimeMs = startMs
                )
            )
        }
        return chapters
    }

    private fun resolveLocalPath(uriString: String): String? {
        val rawPath = when {
            uriString.startsWith("file://", ignoreCase = true) -> uriString.substring(7)
            uriString.startsWith("/") -> uriString
            else -> null
        } ?: return null

        return runCatching {
            java.net.URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawPath)
    }

    private fun loadSidecarChapters(localPath: String, videoDurationMs: Long?): List<MediaChapter> {
        return try {
            val mediaFile = File(localPath)
            if (!mediaFile.exists() || !mediaFile.isFile) return emptyList()
            val parent = mediaFile.parentFile ?: return emptyList()
            val baseName = mediaFile.nameWithoutExtension
            val extensions = listOf(".chapters.txt", ".chp", ".chapters.xml", ".chapters.vtt")
            for (ext in extensions) {
                val sidecar = File(parent, "$baseName$ext")
                if (sidecar.exists() && sidecar.isFile && sidecar.length() in 1L..1_048_576L) {
                    val content = sidecar.readText(StandardCharsets.UTF_8)
                    val parsed = parseSidecarChapters(content, videoDurationMs)
                    if (parsed.isNotEmpty()) {
                        logger.i(TAG, "Loaded ${parsed.size} chapters from sidecar ${sidecar.name}")
                        return parsed
                    }
                }
            }
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
