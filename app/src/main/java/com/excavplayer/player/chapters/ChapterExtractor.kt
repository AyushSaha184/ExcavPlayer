package com.excavplayer.player.chapters

import android.content.Context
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
import com.excavplayer.domain.model.MediaChapter
import dagger.hilt.android.qualifiers.ApplicationContext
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
            val source = SeekableSourceOpener.open(context, uriString, localPath) ?: return@withContext emptyList()
            source.use { seekable ->
                val raw = extractFromSeekable(seekable, uriHint = localPath ?: uriString)
                if (raw.isNotEmpty()) {
                    val normalized = sanitizeAndNormalize(raw, videoDurationMs)
                    logger.i(TAG, "Extracted ${normalized.size} container chapters for $uriString")
                    normalized
                } else {
                    emptyList()
                }
            }
        }

    internal fun extractFromSeekable(source: SeekableSource, uriHint: String = ""): List<RawChapter> {
        val ext = uriHint.substringAfterLast('.', "").lowercase()
        val parsed = when {
            MatroskaChapterParser.looksLikeEbml(source) || ext in setOf("mkv", "mka", "webm") -> {
                val mkv = runCatching { MatroskaChapterParser.parse(source) }.getOrElse {
                    logger.d(TAG, "Matroska chapter parse failed: ${it.message}")
                    emptyList()
                }
                if (mkv.isNotEmpty()) mkv else tryMp4Fallback(source)
            }
            Mp4ChapterParser.looksLikeIsoBmff(source) || ext in setOf("mp4", "m4v", "m4a", "mov", "3gp") -> {
                val mp4 = runCatching { Mp4ChapterParser.parse(source) }.getOrElse {
                    logger.d(TAG, "MP4 chapter parse failed: ${it.message}")
                    emptyList()
                }
                if (mp4.isNotEmpty()) mp4 else tryMkvFallback(source)
            }
            else -> emptyList()
        }
        return parsed
    }

    private fun tryMp4Fallback(source: SeekableSource): List<RawChapter> =
        if (Mp4ChapterParser.looksLikeIsoBmff(source)) {
            runCatching { Mp4ChapterParser.parse(source) }.getOrDefault(emptyList())
        } else emptyList()

    private fun tryMkvFallback(source: SeekableSource): List<RawChapter> =
        if (MatroskaChapterParser.looksLikeEbml(source)) {
            runCatching { MatroskaChapterParser.parse(source) }.getOrDefault(emptyList())
        } else emptyList()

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
        return normalized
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
