package com.excavplayer.player.core

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.SniffFailure
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import com.excavplayer.player.chapters.MatroskaChapterParser
import com.excavplayer.player.chapters.SeekableSourceOpener
import java.nio.charset.StandardCharsets

/**
 * Configures Media3 container extractors for resilient seeking across imperfect files:
 * - Always enables CBR seeking fallback for audio/stream containers.
 * - Raises TS timestamp scan window so high-bitrate `.ts`/`.m2ts` videos remain seekable.
 * - Ignores broken MP4/fMP4 edit lists (`elst`) that clamp seeks to 0:00.
 * - Falls back to direct EBML Cluster indexing if an MKV/WebM lacks Cues (`SeekMap.Unseekable`).
 */
@OptIn(UnstableApi::class)
internal class ResilientExtractorsFactory(
    private val context: Context,
    subtitleParserFactory: SubtitleParser.Factory
) : ExtractorsFactory {

    private val delegate = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true)
        .setTsExtractorTimestampSearchBytes(2 * 1024 * 1024)
        .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
        .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
        .setSubtitleParserFactory(subtitleParserFactory)
        .apply {
            @Suppress("DEPRECATION")
            experimentalSetTextTrackTranscodingEnabled(true)
        }

    @Deprecated("Overrides deprecated ExtractorsFactory hook to forward text transcoding flag to delegate")
    override fun experimentalSetTextTrackTranscodingEnabled(
        textTrackTranscodingEnabled: Boolean
    ): ExtractorsFactory {
        @Suppress("DEPRECATION")
        delegate.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun setSubtitleParserFactory(
        subtitleParserFactory: SubtitleParser.Factory
    ): ExtractorsFactory {
        delegate.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    override fun createExtractors(): Array<Extractor> = delegate.createExtractors()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: MutableMap<String, MutableList<String>>
    ): Array<Extractor> {
        val extractors = delegate.createExtractors(uri, responseHeaders)
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") {
            return extractors
        }
        return Array(extractors.size) { index ->
            val ext = extractors[index]
            if (ext is MatroskaExtractor) {
                ClusterFallbackMatroskaExtractor(context, uri, ext)
            } else {
                ext
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class ClusterFallbackMatroskaExtractor(
    private val context: Context,
    private val uri: Uri,
    private val delegate: MatroskaExtractor
) : Extractor {

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun getSniffFailureDetails(): List<SniffFailure> = delegate.sniffFailureDetails

    override fun init(output: ExtractorOutput) {
        val interceptingOutput = object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)

            override fun endTracks() = output.endTracks()

            override fun seekMap(seekMap: SeekMap) {
                if (seekMap.isSeekable) {
                    output.seekMap(seekMap)
                    return
                }
                val fallbackSeekMap = buildClusterFallbackSeekMap(seekMap.durationUs)
                output.seekMap(fallbackSeekMap ?: seekMap)
            }
        }
        delegate.init(interceptingOutput)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        delegate.read(input, seekPosition)

    override fun seek(position: Long, timeUs: Long) = delegate.seek(position, timeUs)

    override fun release() = delegate.release()

    override fun getUnderlyingImplementation(): Extractor = delegate

    private fun buildClusterFallbackSeekMap(reportedDurationUs: Long): SeekMap? {
        val uriString = uri.toString()
        val localPath = when {
            uriString.startsWith("file://", ignoreCase = true) -> runCatching {
                java.net.URLDecoder.decode(uriString.substring(7), StandardCharsets.UTF_8.name())
            }.getOrNull()
            uriString.startsWith("/") -> uriString
            else -> null
        }
        val source = SeekableSourceOpener.open(context, uriString, localPath) ?: return null
        val index = source.use { MatroskaChapterParser.buildClusterIndex(it) } ?: return null
        val resolvedDurationUs = reportedDurationUs.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: index.durationUs

        return object : SeekMap {
            override fun isSeekable(): Boolean = true

            override fun getDurationUs(): Long = resolvedDurationUs

            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val targetIndex = Util.binarySearchFloor(
                    index.timesUs,
                    timeUs,
                    /* inclusive = */ true,
                    /* stayInBounds = */ true
                )
                val firstPoint = SeekPoint(index.timesUs[targetIndex], index.offsets[targetIndex])
                if (firstPoint.timeUs >= timeUs || targetIndex == index.timesUs.lastIndex) {
                    return SeekMap.SeekPoints(firstPoint)
                }
                val nextIndex = targetIndex + 1
                val secondPoint = SeekPoint(index.timesUs[nextIndex], index.offsets[nextIndex])
                return SeekMap.SeekPoints(firstPoint, secondPoint)
            }
        }
    }
}
