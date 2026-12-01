package com.excavplayer.media.metadata

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.excavplayer.domain.model.Video
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfo
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class DetailedVideoInfo(
    val containerFormat: String? = null,
    val videoCodec: String? = null,
    val videoBitrateBps: Long? = null,
    val frameRate: Float? = null,
    val width: Int = 0,
    val height: Int = 0,
    val rotation: Int = 0,
    val audioTracks: List<String> = emptyList(),
    val subtitleSummary: String? = null
)

object VideoMediaInfoInspector {

    private val cache = LruCache<String, DetailedVideoInfo>(48)

    fun getCached(video: Video): DetailedVideoInfo? =
        cache.get("${video.id}:${video.dateModifiedSeconds}")

    suspend fun inspect(context: Context, video: Video): DetailedVideoInfo? {
        val key = "${video.id}:${video.dateModifiedSeconds}"
        cache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            cache.get(key)?.let { return@withContext it }
            val result = runCatching {
                var mediaInfo: MediaInfo? = null
                try {
                    val localPath = resolveLocalPath(video.uri)
                    mediaInfo = if (localPath != null && File(localPath).exists()) {
                        MediaInfoBuilder().from(localPath).build()
                    } else {
                        val parsedUri = Uri.parse(video.uri)
                        context.contentResolver.openFileDescriptor(parsedUri, "r")?.use { pfd ->
                            MediaInfoBuilder().from(pfd).build()
                        }
                    }
                    val info = mediaInfo ?: return@runCatching null
                    val vs = info.videoStream
                    val audioDescriptions = info.audioStreams.map { stream ->
                        val parts = buildList {
                            add(formatCodecName(stream.codecName))
                            formatChannels(stream.channels, stream.channelLayout)?.let { add(it) }
                            if (stream.sampleRate > 0) {
                                val khz = stream.sampleRate / 1000.0
                                val hzLabel = if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
                                add(hzLabel)
                            }
                            if (stream.bitRate > 0L) {
                                add(formatBitrate(stream.bitRate))
                            }
                            val lang = stream.language?.trim()?.takeIf { it.isNotEmpty() && !it.equals("und", true) }
                            val title = stream.title?.trim()?.takeIf { it.isNotEmpty() }
                            if (title != null && lang != null) {
                                add("$title ($lang)")
                            } else if (title != null) {
                                add(title)
                            } else if (lang != null) {
                                add(lang.uppercase(Locale.US))
                            }
                        }
                        parts.joinToString(" • ")
                    }.filter { it.isNotBlank() }

                    val subSummary = if (info.subtitleStreams.isNotEmpty()) {
                        val codecs = info.subtitleStreams
                            .mapNotNull { it.codecName.takeIf(String::isNotBlank)?.let(::formatCodecName) }
                            .distinct()
                        val countLabel = if (info.subtitleStreams.size == 1) "1 embedded track" else "${info.subtitleStreams.size} embedded tracks"
                        if (codecs.isNotEmpty()) "$countLabel (${codecs.joinToString(", ")})" else countLabel
                    } else null

                    DetailedVideoInfo(
                        containerFormat = formatContainerName(info.format),
                        videoCodec = vs?.codecName?.takeIf { it.isNotBlank() }?.let(::formatCodecName),
                        videoBitrateBps = vs?.bitRate?.takeIf { it > 0L },
                        frameRate = vs?.frameRate?.toFloat()?.takeIf { it > 0f && !it.isNaN() },
                        width = vs?.frameWidth ?: 0,
                        height = vs?.frameHeight ?: 0,
                        rotation = vs?.rotation ?: 0,
                        audioTracks = audioDescriptions,
                        subtitleSummary = subSummary
                    )
                } finally {
                    runCatching { mediaInfo?.release() }
                }
            }.getOrNull()

            if (result != null) {
                cache.put(key, result)
            }
            result
        }
    }

    private fun resolveLocalPath(uriString: String): String? {
        val raw = when {
            uriString.startsWith("file://", ignoreCase = true) -> uriString.substring(7)
            uriString.startsWith("/") -> uriString
            else -> return null
        }
        return runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)
    }

    fun formatCodecName(raw: String): String {
        return when (raw.trim().lowercase(Locale.US)) {
            "hevc", "h265" -> "H.265 / HEVC"
            "h264", "avc", "avc1" -> "H.264 / AVC"
            "av1", "av01" -> "AV1"
            "vp9" -> "VP9"
            "vp8" -> "VP8"
            "mpeg4" -> "MPEG-4"
            "mpeg2video" -> "MPEG-2"
            "aac" -> "AAC"
            "eac3" -> "E-AC-3"
            "ac3" -> "AC-3"
            "dts" -> "DTS"
            "truehd" -> "Dolby TrueHD"
            "opus" -> "Opus"
            "vorbis" -> "Vorbis"
            "flac" -> "FLAC"
            "mp3" -> "MP3"
            "subrip", "srt" -> "SRT"
            "ass", "ssa" -> "ASS"
            "mov_text", "tx3g" -> "MP4 Text"
            "hdmv_pgs_subtitle", "pgssub" -> "PGS"
            "dvd_subtitle", "dvdsub" -> "VobSub"
            "webvtt", "vtt" -> "WebVTT"
            else -> raw.trim().uppercase(Locale.US)
        }
    }

    fun formatContainerName(raw: String?): String? {
        val clean = raw?.trim()?.lowercase(Locale.US) ?: return null
        if (clean.isEmpty()) return null
        return when {
            "matroska" in clean -> "Matroska (MKV)"
            "webm" in clean -> "WebM"
            "mp4" in clean || "mov" in clean -> "MPEG-4 / QuickTime"
            "avi" in clean -> "AVI"
            "mpegts" in clean -> "MPEG-TS"
            "flv" in clean -> "Flash Video (FLV)"
            "ogg" in clean -> "Ogg"
            else -> raw.trim()
        }
    }

    private fun formatChannels(channels: Int, layout: String?): String? {
        return when (channels) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> layout?.trim()?.takeIf { it.isNotEmpty() } ?: if (channels > 0) "${channels}ch" else null
        }
    }

    fun formatBitrate(bps: Long): String {
        if (bps <= 0L) return ""
        val kbps = bps / 1000.0
        val mbps = kbps / 1000.0
        return if (mbps >= 1.0) {
            String.format(Locale.US, "%.2f Mbps", mbps)
        } else {
            "${kbps.roundToInt()} kbps"
        }
    }

    fun formatFrameRate(fps: Float): String {
        if (fps <= 0f || fps.isNaN()) return ""
        val rounded = (fps * 100f).roundToInt() / 100f
        return if (rounded % 1f == 0f) "${rounded.toInt()} fps" else String.format(Locale.US, "%.2f fps", rounded)
    }

    fun formatAspectRatio(width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        val g = gcd(width, height)
        val rw = width / g
        val rh = height / g
        return if (rw <= 40 && rh <= 40) {
            "$rw:$rh"
        } else {
            String.format(Locale.US, "%.2f:1", width.toDouble() / height.toDouble())
        }
    }

    fun formatDateTime(epochSeconds: Long): String? {
        if (epochSeconds <= 0L) return null
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochSeconds * 1000L))
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x.coerceAtLeast(1)
    }
}
