package com.excavplayer.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.domain.model.ChapterType
import com.excavplayer.domain.model.MediaChapter
import com.excavplayer.media.metadata.VideoMediaInfoInspector
import com.excavplayer.player.chapters.ByteArraySeekableSource
import com.excavplayer.player.chapters.ChapterExtractor
import com.excavplayer.player.chapters.MatroskaChapterParser
import com.excavplayer.player.chapters.RawChapter
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

class ChapterExtractorTest {

    private lateinit var extractor: ChapterExtractor
    private val mockContext = mockk<Context>(relaxed = true)
    private val mockLogger = mockk<AppLogger>(relaxed = true)

    @Before
    fun setUp() {
        extractor = ChapterExtractor(mockContext, mockLogger)
    }

    @Test
    fun testChapterTypeDetection() {
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("Opening Theme (OP)"))
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("Anime Intro"))
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("Prologue"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Ending Song (ED)"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Credits / Outro"))
        assertEquals(ChapterType.RECAP, MediaChapter.determineChapterType("Episode Recap"))
        assertEquals(ChapterType.PREVIEW, MediaChapter.determineChapterType("Next Episode Preview"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Chapter 1: The Encounter"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Credits"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("End Credit"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Rolling Credits"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Post-Credits Scene"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Mid-Credits Scene"))
    }

    @Test
    fun testMultipleCreditsAndPostCreditsInSingleVideo() {
        val raw = listOf(
            RawChapter(id = "c1", title = "Part 1", startTimeMs = 0L, endTimeMs = 1_200_000L),
            RawChapter(id = "c2", title = "Credits 1", startTimeMs = 1_200_000L, endTimeMs = 1_290_000L),
            RawChapter(id = "c3", title = "Part 2", startTimeMs = 1_290_000L, endTimeMs = 2_400_000L),
            RawChapter(id = "c4", title = "Main Credits", startTimeMs = 2_400_000L, endTimeMs = 2_520_000L),
            RawChapter(id = "c5", title = "Post-Credits Scene", startTimeMs = 2_520_000L, endTimeMs = 2_580_000L),
            RawChapter(id = "c6", title = "End Credits", startTimeMs = 2_580_000L, endTimeMs = 2_880_000L)
        )

        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 2_880_000L)
        val skippable = extractor.filterSkipSegments(normalized)

        assertEquals(3, skippable.size)
        assertEquals(listOf("Credits 1", "Main Credits", "End Credits"), skippable.map { it.title })
        assertTrue(skippable.all { it.type == ChapterType.OUTRO })
        assertEquals(1_290_000L, skippable[0].endTimeMs)
        assertEquals(2_520_000L, skippable[1].endTimeMs)
        assertEquals(2_880_000L, skippable[2].endTimeMs)
    }

    @Test
    fun testGenericCreditsDetectedBeforePostCreditsScene() {
        val raw = listOf(
            RawChapter(id = "c1", title = "Chapter 1", startTimeMs = 0L, endTimeMs = 90_000L),
            RawChapter(id = "c2", title = "Chapter 2", startTimeMs = 90_000L, endTimeMs = 2_400_000L),
            RawChapter(id = "c3", title = "Chapter 3", startTimeMs = 2_400_000L, endTimeMs = 2_760_000L),
            RawChapter(id = "c4", title = "Chapter 4", startTimeMs = 2_760_000L, endTimeMs = 2_820_000L)
        )

        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 2_820_000L)
        assertEquals(ChapterType.INTRO, normalized[0].type)
        assertEquals(ChapterType.OUTRO, normalized[2].type)
        assertEquals(ChapterType.REGULAR, normalized[3].type)
    }

    @Test
    fun testTimestampParser() {
        assertEquals(3661500L, extractor.parseTimestampMs("01:01:01.500"))
        assertEquals(65000L, extractor.parseTimestampMs("01:05.000"))
        assertEquals(30000L, extractor.parseTimestampMs("30.000"))
        assertEquals(12345L, extractor.parseTimestampMs("12345"))
    }

    @Test
    fun testSanitizeAndNormalizeFiltersNegativeAndFixesEndTimes() {
        val raw = listOf(
            RawChapter(id = "c1", title = "Chapter 1", startTimeMs = -5000L, endTimeMs = 10000L),
            RawChapter(id = "c2", title = "Chapter 2", startTimeMs = 0L, endTimeMs = 300000L),
            RawChapter(id = "c3", title = "Chapter 3", startTimeMs = 300000L, endTimeMs = -1L),
            RawChapter(id = "c4", title = "Chapter 4", startTimeMs = 600000L, endTimeMs = 500000L)
        )

        val result = extractor.sanitizeAndNormalize(raw, videoDurationMs = 900000L)

        assertEquals(3, result.size)
        assertEquals(0L, result[0].startTimeMs)
        assertEquals(300000L, result[0].endTimeMs)
        assertEquals(300000L, result[1].startTimeMs)
        assertEquals(600000L, result[1].endTimeMs)
        assertEquals(600000L, result[2].startTimeMs)
        assertEquals(900000L, result[2].endTimeMs)
    }

    @Test
    fun testDeduplicationAndOverlapCorrection() {
        val raw = listOf(
            RawChapter(id = "c1", title = "", startTimeMs = 1000L, endTimeMs = 20000L),
            RawChapter(id = "c2", title = "Intro", startTimeMs = 1200L, endTimeMs = 30000L),
            RawChapter(id = "c3", title = "Main Content", startTimeMs = 30000L, endTimeMs = 100000L),
            RawChapter(id = "c4", title = "Credits", startTimeMs = 90000L, endTimeMs = 120000L)
        )

        val result = extractor.sanitizeAndNormalize(raw, videoDurationMs = 120000L)

        assertEquals(3, result.size)
        assertEquals("Intro", result[0].title)
        assertEquals(ChapterType.INTRO, result[0].type)
        assertEquals(1000L, result[0].startTimeMs)
        assertEquals(30000L, result[0].endTimeMs)

        assertEquals(30000L, result[1].startTimeMs)
        assertEquals(90000L, result[1].endTimeMs)

        assertEquals(90000L, result[2].startTimeMs)
        assertEquals(120000L, result[2].endTimeMs)
    }

    @Test
    fun testChaptersExtendingBeyondVideoDuration() {
        val raw = listOf(
            RawChapter(id = "c1", title = "Valid", startTimeMs = 0L, endTimeMs = 50000L),
            RawChapter(id = "c2", title = "Extending", startTimeMs = 50000L, endTimeMs = 150000L),
            RawChapter(id = "c3", title = "Beyond", startTimeMs = 120000L, endTimeMs = 180000L)
        )

        val result = extractor.sanitizeAndNormalize(raw, videoDurationMs = 100000L)

        assertEquals(2, result.size)
        assertEquals(0L, result[0].startTimeMs)
        assertEquals(50000L, result[0].endTimeMs)

        assertEquals(50000L, result[1].startTimeMs)
        assertEquals(100000L, result[1].endTimeMs)
    }

    @Test
    fun testTitleSanitizationAndFallback() {
        val raw = listOf(
            RawChapter(id = "c1", title = "   \u0000\u001F  ", startTimeMs = 0L, endTimeMs = 5000L),
            RawChapter(id = "c2", title = "Episode Recap", startTimeMs = 5000L, endTimeMs = 15000L),
            RawChapter(id = "c3", title = "\uFFFD\uFFFD\uFFFD\uFFFD", startTimeMs = 15000L, endTimeMs = 25000L),
            RawChapter(id = "c4", title = "??? ??? - ??", startTimeMs = 25000L, endTimeMs = 35000L),
            RawChapter(id = "c5", title = "? Opening Sequence ?", startTimeMs = 35000L, endTimeMs = 45000L)
        )

        val result = extractor.sanitizeAndNormalize(raw)

        assertEquals(5, result.size)
        assertEquals("Chapter 1", result[0].title)
        assertEquals(ChapterType.REGULAR, result[0].type)

        assertEquals("Episode Recap", result[1].title)
        assertEquals(ChapterType.RECAP, result[1].type)

        assertEquals("Chapter 3", result[2].title)
        assertEquals("Chapter 4", result[3].title)
        assertEquals("Opening Sequence", result[4].title)
        assertEquals(ChapterType.INTRO, result[4].type)
    }

    @Test
    fun testExtractVorbisChaptersFromMetadata() {
        val metadata = Metadata(
            VorbisComment("CHAPTER01", "00:00:00.000"),
            VorbisComment("CHAPTER01NAME", "Prologue"),
            VorbisComment("CHAPTER02", "00:01:30.000"),
            VorbisComment("CHAPTER02NAME", "Opening"),
            VorbisComment("CHAPTER03", "00:03:00.000"),
            VorbisComment("CHAPTER03NAME", "Part A")
        )

        val result = extractor.extractFromMetadata(metadata, videoDurationMs = 600000L)

        assertEquals(3, result.size)
        assertEquals("Prologue", result[0].title)
        assertEquals(0L, result[0].startTimeMs)
        assertEquals(90000L, result[0].endTimeMs)

        assertEquals("Opening", result[1].title)
        assertEquals(ChapterType.INTRO, result[1].type)
        assertEquals(90000L, result[1].startTimeMs)
        assertEquals(180000L, result[1].endTimeMs)

        assertEquals("Part A", result[2].title)
        assertEquals(180000L, result[2].startTimeMs)
        assertEquals(600000L, result[2].endTimeMs)
    }

    @Test
    fun testExtractId3ChaptersFromMetadata() {
        val title = TextInformationFrame("TIT2", null, listOf("Introduction"))
        val chapter = ChapterFrame("intro", 0, 10_000, C.INDEX_UNSET.toLong(), C.INDEX_UNSET.toLong(), arrayOf(title))
        val metadata = Metadata(chapter)

        val result = extractor.extractFromMetadata(metadata, videoDurationMs = 60_000L)
        assertEquals(1, result.size)
        assertEquals("Introduction", result[0].title)
        assertEquals(0L, result[0].startTimeMs)
        assertEquals(10_000L, result[0].endTimeMs)
    }

    @Test
    fun testExtractFromTracks() {
        val title = TextInformationFrame("TIT2", null, listOf("Track Intro"))
        val chapter = ChapterFrame("chap1", 0, 15_000, C.INDEX_UNSET.toLong(), C.INDEX_UNSET.toLong(), arrayOf(title))
        val group = Tracks.Group(
            TrackGroup("0", Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setMetadata(Metadata(chapter)).build()),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(true)
        )
        val tracks = Tracks(listOf(group))

        val result = extractor.extractFromTracks(tracks, videoDurationMs = 60_000L)
        assertEquals(1, result.size)
        assertEquals("Track Intro", result[0].title)
        assertEquals(0L, result[0].startTimeMs)
        assertEquals(15_000L, result[0].endTimeMs)
    }

    @Test
    fun testParseSidecarYouTubeFormat() {
        val text = """
            00:00 Intro
            01:45 Opening Song (OP)
            14:20 Midpoint Discussion
            22:00 Ending (ED)
        """.trimIndent()

        val chapters = extractor.parseSidecarChapters(text, videoDurationMs = 1500_000L)
        assertEquals(4, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(0L, chapters[0].startTimeMs)
        assertEquals(105_000L, chapters[0].endTimeMs)
        assertEquals(ChapterType.INTRO, chapters[0].type)

        assertEquals("Opening Song (OP)", chapters[1].title)
        assertEquals(105_000L, chapters[1].startTimeMs)
        assertEquals(ChapterType.INTRO, chapters[1].type)

        assertEquals("Midpoint Discussion", chapters[2].title)
        assertEquals(860_000L, chapters[2].startTimeMs)

        assertEquals("Ending (ED)", chapters[3].title)
        assertEquals(1320_000L, chapters[3].startTimeMs)
        assertEquals(1500_000L, chapters[3].endTimeMs)
        assertEquals(ChapterType.OUTRO, chapters[3].type)
    }

    @Test
    fun testParseSidecarVorbisFormat() {
        val text = """
            CHAPTER01=00:00:00.000
            CHAPTER01NAME=Prologue
            CHAPTER02=00:01:30.000
            CHAPTER02NAME=Opening
        """.trimIndent()

        val chapters = extractor.parseSidecarChapters(text, videoDurationMs = 300_000L)
        assertEquals(2, chapters.size)
        assertEquals("Prologue", chapters[0].title)
        assertEquals(0L, chapters[0].startTimeMs)
        assertEquals(90_000L, chapters[0].endTimeMs)

        assertEquals("Opening", chapters[1].title)
        assertEquals(90_000L, chapters[1].startTimeMs)
        assertEquals(300_000L, chapters[1].endTimeMs)
    }

    @Test
    fun testExtractFromUriWithLocalFileAndSidecar() = runTest {
        val tempVideo = File.createTempFile("sample_video", ".mp4")
        tempVideo.deleteOnExit()
        val sidecarFile = File(tempVideo.parentFile, "${tempVideo.nameWithoutExtension}.chapters.txt")
        sidecarFile.writeText("00:00 Intro\n01:30 Main Content")
        sidecarFile.deleteOnExit()

        val chapters = extractor.extractFromUri(tempVideo.absolutePath, videoDurationMs = 180_000L)
        assertEquals(2, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(0L, chapters[0].startTimeMs)
        assertEquals(90_000L, chapters[0].endTimeMs)
        assertEquals("Main Content", chapters[1].title)
        assertEquals(90_000L, chapters[1].startTimeMs)
        assertEquals(180_000L, chapters[1].endTimeMs)
    }

    @Test
    fun testExtractMkvChaptersWithSeekHeadAndTrailingChapters() {
        val atom0 = ebmlElement(
            0xB6L,
            concat(
                ebmlElement(0x91L, ByteArray(0)), // 0-byte UInt -> timestamp 0
                ebmlElement(0x80L, ebmlElement(0x85L, "Intro".toByteArray(StandardCharsets.UTF_8)))
            )
        )
        val atom1 = ebmlElement(
            0xB6L,
            concat(
                ebmlElement(0x91L, uIntBytes(60_000_000_000L)), // 60s in ns
                ebmlElement(0x80L, ebmlElement(0x85L, "Main Story".toByteArray(StandardCharsets.UTF_8)))
            )
        )
        val edition = ebmlElement(0x45B9L, concat(atom0, atom1))
        val chaptersElem = ebmlElement(0x1043A770L, edition)
        val fakeCluster = ebmlElement(0x1F43B675L, ByteArray(256))

        // Construct SeekHead pointing past Cluster to Chapters; measure SeekHead size first
        val dummySeek = ebmlElement(
            0x4DBBL,
            concat(
                ebmlElement(0x53ABL, byteArrayOf(0x10, 0x43, 0xA7.toByte(), 0x70)),
                ebmlElement(0x53ACL, uIntBytes(0L, minLen = 4))
            )
        )
        val dummySeekHead = ebmlElement(0x114D9B74L, dummySeek)
        val chaptersOffsetInSegment = (dummySeekHead.size + fakeCluster.size).toLong()
        val realSeek = ebmlElement(
            0x4DBBL,
            concat(
                ebmlElement(0x53ABL, byteArrayOf(0x10, 0x43, 0xA7.toByte(), 0x70)),
                ebmlElement(0x53ACL, uIntBytes(chaptersOffsetInSegment, minLen = 4))
            )
        )
        val realSeekHead = ebmlElement(0x114D9B74L, realSeek)

        val ebmlHeader = ebmlElement(0x1A45DFA3L, byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))
        val segment = ebmlElement(0x18538067L, concat(realSeekHead, fakeCluster, chaptersElem))
        val fileBytes = concat(ebmlHeader, segment)

        val raw = extractor.extractFromSeekable(ByteArraySeekableSource(fileBytes), "movie.mkv")
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 180_000L)

        assertEquals(2, normalized.size)
        assertEquals("Intro", normalized[0].title)
        assertEquals(0L, normalized[0].startTimeMs)
        assertEquals(60_000L, normalized[0].endTimeMs)
        assertEquals(ChapterType.INTRO, normalized[0].type)

        assertEquals("Main Story", normalized[1].title)
        assertEquals(60_000L, normalized[1].startTimeMs)
        assertEquals(180_000L, normalized[1].endTimeMs)
    }

    @Test
    fun testExtractMp4NeroChplChapters() {
        val ch1 = "Prologue".toByteArray(StandardCharsets.UTF_8)
        val ch2 = "Credits".toByteArray(StandardCharsets.UTF_8)
        val chplPayload = ByteArrayOutputStream().apply {
            write(1) // version 1
            write(byteArrayOf(0, 0, 0)) // flags
            write(byteArrayOf(0, 0, 0, 0)) // reserved
            write(2) // chapter count
            // Chapter 1: 0s
            write(ByteBuffer.allocate(8).putLong(0L).array())
            write(ch1.size)
            write(ch1)
            // Chapter 2: 90s (in 100ns units = 900_000_000L)
            write(ByteBuffer.allocate(8).putLong(900_000_000L).array())
            write(ch2.size)
            write(ch2)
        }.toByteArray()

        val ftyp = mp4Box("ftyp", "isom".toByteArray())
        val mdat = mp4Box("mdat", ByteArray(32))
        val chpl = mp4Box("chpl", chplPayload)
        val udta = mp4Box("udta", chpl)
        val moov = mp4Box("moov", udta)
        val fileBytes = concat(ftyp, mdat, moov)

        val raw = extractor.extractFromSeekable(ByteArraySeekableSource(fileBytes), "movie.mp4")
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 120_000L)

        assertEquals(2, normalized.size)
        assertEquals("Prologue", normalized[0].title)
        assertEquals(0L, normalized[0].startTimeMs)
        assertEquals(ChapterType.INTRO, normalized[0].type)

        assertEquals("Credits", normalized[1].title)
        assertEquals(90_000L, normalized[1].startTimeMs)
        assertEquals(120_000L, normalized[1].endTimeMs)
        assertEquals(ChapterType.OUTRO, normalized[1].type)
    }

    @Test
    fun testExtractMp4QuickTimeChapterTrack() {
        val s1 = qtTextSample("Chapter One")
        val s2 = qtTextSample("Ending")
        val ftyp = mp4Box("ftyp", "mp42".toByteArray())
        val mdatHeaderOffset = ftyp.size + 8L // offset of s1 inside mdat
        val mdat = mp4Box("mdat", concat(s1, s2))

        val vidTkhd = fullBox("tkhd", 0, ByteBuffer.allocate(20).putInt(0).putInt(0).putInt(1).array())
        val chapRef = mp4Box("chap", ByteBuffer.allocate(4).putInt(2).array())
        val vidTref = mp4Box("tref", chapRef)
        val vidTrak = mp4Box("trak", concat(vidTkhd, vidTref))

        val chTkhd = fullBox("tkhd", 0, ByteBuffer.allocate(20).putInt(0).putInt(0).putInt(2).array())
        val mdhd = fullBox("mdhd", 0, ByteBuffer.allocate(16).putInt(0).putInt(0).putInt(1000).putInt(90_000).array())
        val stts = fullBox(
            "stts", 0,
            ByteBuffer.allocate(20).putInt(2).putInt(1).putInt(45_000).putInt(1).putInt(45_000).array()
        )
        val stsz = fullBox(
            "stsz", 0,
            ByteBuffer.allocate(16).putInt(0).putInt(2).putInt(s1.size).putInt(s2.size).array()
        )
        val stsc = fullBox(
            "stsc", 0,
            ByteBuffer.allocate(16).putInt(1).putInt(1).putInt(2).putInt(1).array()
        )
        val stco = fullBox(
            "stco", 0,
            ByteBuffer.allocate(8).putInt(1).putInt(mdatHeaderOffset.toInt()).array()
        )
        val stbl = mp4Box("stbl", concat(stts, stsz, stsc, stco))
        val minf = mp4Box("minf", stbl)
        val mdia = mp4Box("mdia", concat(mdhd, minf))
        val chTrak = mp4Box("trak", concat(chTkhd, mdia))

        val moov = mp4Box("moov", concat(vidTrak, chTrak))
        val fileBytes = concat(ftyp, mdat, moov)

        val raw = extractor.extractFromSeekable(ByteArraySeekableSource(fileBytes), "apple.m4v")
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 90_000L)

        assertEquals(2, normalized.size)
        assertEquals("Chapter One", normalized[0].title)
        assertEquals(0L, normalized[0].startTimeMs)
        assertEquals(45_000L, normalized[0].endTimeMs)
        assertEquals("Ending", normalized[1].title)
        assertEquals(45_000L, normalized[1].startTimeMs)
        assertEquals(90_000L, normalized[1].endTimeMs)
        assertEquals(ChapterType.OUTRO, normalized[1].type)
    }

    @Test
    fun testExtractMkvChaptersViaChainedSeekHead() {
        val atom0 = ebmlElement(
            0xB6L,
            concat(
                ebmlElement(0x91L, ByteArray(0)),
                ebmlElement(0x80L, ebmlElement(0x85L, "Part 1".toByteArray(StandardCharsets.UTF_8)))
            )
        )
        val edition = ebmlElement(0x45B9L, atom0)
        val chaptersElem = ebmlElement(0x1043A770L, edition)
        val fakeCluster = ebmlElement(0x1F43B675L, ByteArray(128))

        val dummySeek1 = ebmlElement(
            0x4DBBL,
            concat(
                ebmlElement(0x53ABL, byteArrayOf(0x11, 0x4D, 0x9B.toByte(), 0x74)),
                ebmlElement(0x53ACL, uIntBytes(0L, minLen = 4))
            )
        )
        val dummySeekHead1 = ebmlElement(0x114D9B74L, dummySeek1)

        val seek2PosInSeg = (dummySeekHead1.size + fakeCluster.size + chaptersElem.size).toLong()
        val seek1 = ebmlElement(
            0x4DBBL,
            concat(
                ebmlElement(0x53ABL, byteArrayOf(0x11, 0x4D, 0x9B.toByte(), 0x74)),
                ebmlElement(0x53ACL, uIntBytes(seek2PosInSeg, minLen = 4))
            )
        )
        val seekHead1 = ebmlElement(0x114D9B74L, seek1)

        val chaptersPosInSeg = (seekHead1.size + fakeCluster.size).toLong()
        val seek2 = ebmlElement(
            0x4DBBL,
            concat(
                ebmlElement(0x53ABL, byteArrayOf(0x10, 0x43, 0xA7.toByte(), 0x70)),
                ebmlElement(0x53ACL, uIntBytes(chaptersPosInSeg, minLen = 4))
            )
        )
        val seekHead2 = ebmlElement(0x114D9B74L, seek2)

        val ebmlHeader = ebmlElement(0x1A45DFA3L, byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))
        val segment = ebmlElement(0x18538067L, concat(seekHead1, fakeCluster, chaptersElem, seekHead2))
        val raw = extractor.extractFromSeekable(ByteArraySeekableSource(concat(ebmlHeader, segment)), "chained.mkv")
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 120_000L)

        assertEquals(1, normalized.size)
        assertEquals("Part 1", normalized[0].title)
        assertEquals(0L, normalized[0].startTimeMs)
        assertEquals(120_000L, normalized[0].endTimeMs)
    }

    @Test
    fun testExpandedChapterKeywordsAndSkipSegmentFiltering() {
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("OP1"))
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("01. NCOP2"))
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("Title Sequence"))
        assertEquals(ChapterType.INTRO, MediaChapter.determineChapterType("Main Titles"))
        assertEquals(ChapterType.RECAP, MediaChapter.determineChapterType("Previously On"))
        assertEquals(ChapterType.RECAP, MediaChapter.determineChapterType("Story So Far"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("ED1"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("End Credits"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Closing Theme"))

        val raw = listOf(
            RawChapter("c1", "Previously On", 0L),
            RawChapter("c2", "OP1", 40_000L),
            RawChapter("c3", "Part A", 130_000L),
            RawChapter("c4", "Part B", 700_000L),
            RawChapter("c5", "End Credits", 1_320_000L),
            RawChapter("c6", "Next Episode Preview", 1_410_000L)
        )
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 1_440_000L)
        val filtered = extractor.filterSkipSegments(normalized)

        assertEquals(3, filtered.size)
        assertEquals(ChapterType.RECAP, filtered[0].type)
        assertEquals(0L, filtered[0].startTimeMs)
        assertEquals(40_000L, filtered[0].endTimeMs)

        assertEquals(ChapterType.INTRO, filtered[1].type)
        assertEquals(40_000L, filtered[1].startTimeMs)
        assertEquals(130_000L, filtered[1].endTimeMs)

        assertEquals(ChapterType.OUTRO, filtered[2].type)
        assertEquals(1_320_000L, filtered[2].startTimeMs)
        assertEquals(1_410_000L, filtered[2].endTimeMs)
    }

    @Test
    fun testSmartInferenceDetectsGenericIntroRecapOutro() {
        val raw = listOf(
            RawChapter("g1", "Chapter 1", 0L),           // 35s -> Recap
            RawChapter("g2", "Chapter 2", 35_000L),      // 90s -> Intro
            RawChapter("g3", "Chapter 3", 125_000L),     // 19m 55s -> Episode body
            RawChapter("g4", "Chapter 4", 1_320_000L)    // 90s -> Outro
        )
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 1_410_000L)
        val filtered = extractor.filterSkipSegments(normalized)

        assertEquals(3, filtered.size)
        assertEquals(ChapterType.RECAP, filtered[0].type)
        assertEquals("Recap", filtered[0].title)
        assertEquals(ChapterType.INTRO, filtered[1].type)
        assertEquals("Intro", filtered[1].title)
        assertEquals(35_000L, filtered[1].startTimeMs)
        assertEquals(125_000L, filtered[1].endTimeMs)
        assertEquals(ChapterType.OUTRO, filtered[2].type)
        assertEquals("Outro", filtered[2].title)
    }

    @Test
    fun testExtractMkvChaptersViaTailScanWhenClusterHasUnknownSizeAndNoSeekHead() {
        val atom0 = ebmlElement(
            0xB6L,
            concat(
                ebmlElement(0x91L, ByteArray(0)),
                ebmlElement(0x80L, ebmlElement(0x85L, "Opening".toByteArray(StandardCharsets.UTF_8)))
            )
        )
        val edition = ebmlElement(0x45B9L, atom0)
        val chaptersElem = ebmlElement(0x1043A770L, edition)
        // Unknown-size Cluster (0x1F43B675 + 0xFF) stops Pass 1; Pass 3 tail scan rescues trailing Chapters
        val unknownSizeCluster = concat(rawIdBytes(0x1F43B675L), byteArrayOf(0xFF.toByte()), ByteArray(128))
        val ebmlHeader = ebmlElement(0x1A45DFA3L, byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))
        val segment = concat(rawIdBytes(0x18538067L), byteArrayOf(0xFF.toByte()), unknownSizeCluster, chaptersElem)
        val fileBytes = concat(ebmlHeader, segment)

        val raw = extractor.extractFromSeekable(ByteArraySeekableSource(fileBytes), "stream_no_seekhead.mkv")
        assertEquals(1, raw.size)
        assertEquals("Opening", raw[0].title)
    }

    @Test
    fun testBuildClusterIndexForUnindexedMkvSeeking() {
        val ebmlHeader = ebmlElement(0x1A45DFA3L, byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))
        val info = ebmlElement(0x1549A966L, ebmlElement(0x2AD7B1L, uIntBytes(1_000_000L)))
        val cluster0 = ebmlElement(0x1F43B675L, concat(ebmlElement(0xE7L, ByteArray(0)), ByteArray(24)))
        val cluster1 = ebmlElement(0x1F43B675L, concat(ebmlElement(0xE7L, uIntBytes(10_000L)), ByteArray(24)))
        val cluster2 = ebmlElement(0x1F43B675L, concat(ebmlElement(0xE7L, uIntBytes(20_000L)), ByteArray(24)))
        val segment = ebmlElement(0x18538067L, concat(info, cluster0, cluster1, cluster2))
        val fileBytes = concat(ebmlHeader, segment)

        val index = MatroskaChapterParser.buildClusterIndex(ByteArraySeekableSource(fileBytes))!!
        assertEquals(3, index.timesUs.size)
        assertEquals(0L, index.timesUs[0])
        assertEquals(10_000_000L, index.timesUs[1])
        assertEquals(20_000_000L, index.timesUs[2])
        assertTrue(index.offsets[1] > index.offsets[0])
        assertTrue(index.offsets[2] > index.offsets[1])
        assertTrue(index.durationUs >= 30_000_000L)
    }

    @Test
    fun testVideoMediaInfoFormatHelpers() {
        assertEquals("H.265 / HEVC", VideoMediaInfoInspector.formatCodecName("hevc"))
        assertEquals("H.264 / AVC", VideoMediaInfoInspector.formatCodecName("h264"))
        assertEquals("16:9", VideoMediaInfoInspector.formatAspectRatio(1920, 1080))
        assertEquals("23.98 fps", VideoMediaInfoInspector.formatFrameRate(23.976f))
        assertEquals("4.50 Mbps", VideoMediaInfoInspector.formatBitrate(4_500_000L))
        assertEquals("640 kbps", VideoMediaInfoInspector.formatBitrate(640_000L))
    }

    @Test
    fun testOutroDetectionHandlesUnderscoresForeignTitlesAndPreviewTrails() {
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("end_credits"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("movie_credits"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("End"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("The End"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("ED1a"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Créditos finales"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("After-Credits Scene"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("The End of Summer"))

        val raw = listOf(
            RawChapter("c1", "00:00:00", 0L),
            RawChapter("c2", "00:01:30", 90_000L),
            RawChapter("c3", "00:21:00", 1_260_000L), // 45s generic credits before preview
            RawChapter("c4", "Next Episode Preview", 1_305_000L),
            RawChapter("c5", "00:22:10", 1_330_000L) // 10s studio card
        )
        val normalized = extractor.sanitizeAndNormalize(raw, videoDurationMs = 1_340_000L)
        assertEquals(ChapterType.OUTRO, normalized[2].type)
        assertEquals(ChapterType.PREVIEW, normalized[3].type)
        assertEquals(ChapterType.REGULAR, normalized[4].type)
    }

    @Test
    fun testOutroDetectionAvoidsEarlyFalsePositivesAndDetectsEndCreditsEdgeCases() {
        // Avoid false positives on story words containing ending/closing/credit/ed
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Defending the Gate"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Closing In"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Credit Card"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Special Ed"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("Co-ed Dorm"))
        assertEquals(ChapterType.REGULAR, MediaChapter.determineChapterType("False Ending"))

        // Detect expanded real-world outro/credits titles including combined Credits & Preview
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Credits & Next Episode Preview"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Final Credits"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("End Roll"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("Encerramento"))
        assertEquals(ChapterType.OUTRO, MediaChapter.determineChapterType("04. ed"))

        // 24-min show with 4.5m final act before 90s credits must pick the 90s credits, not the 4.5m act
        val episodeWithLongClimax = listOf(
            RawChapter("e1", "Chapter 1", 0L),
            RawChapter("e2", "Chapter 2", 90_000L),
            RawChapter("e3", "Chapter 3", 1_080_000L), // 4.5m climax
            RawChapter("e4", "Chapter 4", 1_350_000L)  // 90s real credits
        )
        val normalizedEpisode = extractor.sanitizeAndNormalize(episodeWithLongClimax, videoDurationMs = 1_440_000L)
        assertEquals(ChapterType.REGULAR, normalizedEpisode[2].type)
        assertEquals(ChapterType.OUTRO, normalizedEpisode[3].type)

        // 30-min video with 2.5m credits starting 3m before end + 30s end card
        val threeMinBeforeEnd = listOf(
            RawChapter("m1", "01", 0L),
            RawChapter("m2", "02", 90_000L),
            RawChapter("m3", "03", 1_620_000L), // 2.5m credits (3m before end)
            RawChapter("m4", "04", 1_770_000L)  // 30s end card
        )
        val normalizedThreeMin = extractor.sanitizeAndNormalize(threeMinBeforeEnd, videoDurationMs = 1_800_000L)
        assertEquals(ChapterType.OUTRO, normalizedThreeMin[2].type)
        assertEquals(ChapterType.REGULAR, normalizedThreeMin[3].type)

        // 2-chapter video with 2.5m credits at the end
        val twoChapterVideo = listOf(
            RawChapter("t1", "Chapter 1", 0L),
            RawChapter("t2", "Chapter 2", 1_200_000L)
        )
        val normalizedTwo = extractor.sanitizeAndNormalize(twoChapterVideo, videoDurationMs = 1_350_000L)
        assertEquals(ChapterType.REGULAR, normalizedTwo[0].type)
        assertEquals(ChapterType.OUTRO, normalizedTwo[1].type)

        // Uniform 5-minute auto-generated chapters must not mark final 5-minute segment as Outro
        val uniformAuto = (0 until 6).map { i ->
            RawChapter("u$i", "Chapter ${i + 1}", i * 300_000L)
        }
        val normalizedUniform = extractor.sanitizeAndNormalize(uniformAuto, videoDurationMs = 1_800_000L)
        assertTrue(normalizedUniform.none { it.type == ChapterType.OUTRO })
    }

    @Test
    fun testExtractMkvWithManyClustersAndInfoDuration() {
        val atom0 = ebmlElement(
            0xB6L,
            concat(
                ebmlElement(0x91L, uIntBytes(1_260_000L * 1_000_000L, minLen = 6)),
                ebmlElement(0x80L, ebmlElement(0x85L, "Credits".toByteArray(StandardCharsets.UTF_8)))
            )
        )
        val edition = ebmlElement(0x45B9L, atom0)
        val chaptersElem = ebmlElement(0x1043A770L, edition)
        val info = ebmlElement(
            0x1549A966L,
            concat(
                ebmlElement(0x2AD7B1L, uIntBytes(1_000_000L)),
                ebmlElement(
                    0x4489L,
                    ByteBuffer.allocate(8).putDouble(1_350_000.0).array()
                )
            )
        )
        val clusters = ByteArrayOutputStream()
        val singleCluster = ebmlElement(0x1F43B675L, byteArrayOf(0xE7.toByte(), 0x81.toByte(), 0x00))
        repeat(4500) { clusters.write(singleCluster) }
        val ebmlHeader = ebmlElement(0x1A45DFA3L, byteArrayOf(0x42, 0x86.toByte(), 0x81.toByte(), 0x01))
        val segment = ebmlElement(0x18538067L, concat(info, clusters.toByteArray(), chaptersElem))

        val (raw, parsedDur) = extractor.extractFromSeekableWithDuration(
            ByteArraySeekableSource(concat(ebmlHeader, segment)),
            "long_no_seekhead.mkv"
        )
        assertEquals(1_350_000L, parsedDur)
        assertEquals(1, raw.size)
        assertEquals("Credits", raw[0].title)
        val normalized = extractor.sanitizeAndNormalize(raw, parsedDur)
        assertEquals(ChapterType.OUTRO, normalized[0].type)
        assertEquals(1_350_000L, normalized[0].endTimeMs)
    }

    @Test
    fun testExtractMp4MvhdDurationAndOutroWithoutExplicitEnd() {
        val mvhdPayload = ByteBuffer.allocate(16)
            .putInt(0) // creation
            .putInt(0) // modification
            .putInt(1000) // timescale
            .putInt(1_420_000) // duration ms
            .array()
        val mvhd = fullBox("mvhd", 0, mvhdPayload)

        val ch0Title = "Episode".toByteArray(StandardCharsets.UTF_8)
        val ch1Title = "End Credits".toByteArray(StandardCharsets.UTF_8)
        val chplBody = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 0, 2)) // reserved + count = 2
            write(ByteBuffer.allocate(8).putLong(0L).array())
            write(ch0Title.size)
            write(ch0Title)
            write(ByteBuffer.allocate(8).putLong(1_330_000L * 10_000L).array())
            write(ch1Title.size)
            write(ch1Title)
        }.toByteArray()
        val udta = mp4Box("udta", fullBox("chpl", 1, chplBody))
        val ftyp = mp4Box("ftyp", "isom".toByteArray(StandardCharsets.ISO_8859_1))
        val moov = mp4Box("moov", concat(mvhd, udta))

        val (raw, parsedDur) = extractor.extractFromSeekableWithDuration(
            ByteArraySeekableSource(concat(ftyp, moov)),
            "movie.mp4"
        )
        assertEquals(1_420_000L, parsedDur)
        assertEquals(2, raw.size)
        val normalized = extractor.sanitizeAndNormalize(raw, parsedDur)
        assertEquals(ChapterType.OUTRO, normalized[1].type)
        assertEquals(1_330_000L, normalized[1].startTimeMs)
        assertEquals(1_420_000L, normalized[1].endTimeMs)
    }

    private fun qtTextSample(title: String): ByteArray {
        val utf8 = title.toByteArray(StandardCharsets.UTF_8)
        return ByteBuffer.allocate(2 + utf8.size).putShort(utf8.size.toShort()).put(utf8).array()
    }

    private fun fullBox(type: String, version: Int, body: ByteArray): ByteArray {
        val header = byteArrayOf(version.toByte(), 0, 0, 0)
        return mp4Box(type, concat(header, body))
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray {
        val totalSize = 8 + payload.size
        return ByteBuffer.allocate(totalSize)
            .putInt(totalSize)
            .put(type.toByteArray(StandardCharsets.ISO_8859_1))
            .put(payload)
            .array()
    }

    private fun ebmlElement(id: Long, payload: ByteArray): ByteArray {
        val idBytes = rawIdBytes(id)
        val sizeBytes = encodeEbmlVintSize(payload.size.toLong())
        return concat(idBytes, sizeBytes, payload)
    }

    private fun rawIdBytes(id: Long): ByteArray {
        val list = mutableListOf<Byte>()
        var temp = id
        while (temp > 0L) {
            list.add(0, (temp and 0xFFL).toByte())
            temp = temp ushr 8
        }
        return list.toByteArray()
    }

    private fun encodeEbmlVintSize(size: Long): ByteArray {
        return when {
            size < 0x7FL -> byteArrayOf((0x80L or size).toByte())
            size < 0x3FFFL -> byteArrayOf((0x40L or (size ushr 8)).toByte(), (size and 0xFFL).toByte())
            else -> byteArrayOf(
                (0x10L or (size ushr 24)).toByte(),
                ((size ushr 16) and 0xFFL).toByte(),
                ((size ushr 8) and 0xFFL).toByte(),
                (size and 0xFFL).toByte()
            )
        }
    }

    private fun uIntBytes(value: Long, minLen: Int = 1): ByteArray {
        val raw = mutableListOf<Byte>()
        var v = value
        do {
            raw.add(0, (v and 0xFFL).toByte())
            v = v ushr 8
        } while (v > 0L)
        while (raw.size < minLen) raw.add(0, 0)
        return raw.toByteArray()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        arrays.forEach { out.write(it) }
        return out.toByteArray()
    }
}
