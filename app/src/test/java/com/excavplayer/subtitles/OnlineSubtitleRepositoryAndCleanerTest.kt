package com.excavplayer.subtitles

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import com.excavplayer.data.database.ExcavDatabase
import com.excavplayer.data.database.entity.ImdbTitleCacheEntity
import com.excavplayer.data.database.entity.VideoChapterCacheEntity
import com.excavplayer.data.database.entity.VideoEntity
import com.excavplayer.subtitles.provider.OpenSubtitlesV3Provider
import com.excavplayer.subtitles.provider.SubtitleProvider
import com.excavplayer.subtitles.provider.parseAnimeToshoJson
import com.excavplayer.subtitles.provider.parseGestdownSubtitles
import com.excavplayer.subtitles.provider.parseImdbSuggestions
import com.excavplayer.subtitles.provider.parsePodnapisiXml
import com.excavplayer.subtitles.provider.parseStremioSubtitles
import com.excavplayer.subtitles.provider.parseYifyHtml
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.UnknownHostException

private class TestLogger : AppLogger {
    override fun d(tag: String, message: String) {}
    override fun i(tag: String, message: String) {}
    override fun w(tag: String, message: String, throwable: Throwable?) {}
    override fun e(tag: String, message: String, throwable: Throwable?) {}
}

private class TestDispatchers : DispatcherProvider {
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
    override val unconfined: CoroutineDispatcher = Dispatchers.Unconfined
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnlineSubtitleRepositoryAndCleanerTest {

    private lateinit var context: Context
    private lateinit var db: ExcavDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ExcavDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                    super.onCreate(sqliteDb)
                    ExcavDatabase.installCacheCleanupTrigger(sqliteDb)
                }
            })
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun createRepository(
        providers: Set<SubtitleProvider>,
        isOnline: () -> Boolean = { true }
    ): OnlineSubtitleRepository = OnlineSubtitleRepository(
        context = context,
        providers = providers,
        cacheDao = db.onlineSubtitleCacheDao(),
        subtitlePreferenceDao = db.subtitlePreferenceDao(),
        dispatchers = TestDispatchers(),
        logger = TestLogger()
    ).apply {
        isOnlineCheck = isOnline
    }

    @Test
    fun `cleanVideoTitleForSubtitles keeps series name plus season and episode only`() {
        val cleaned1 = cleanVideoTitleForSubtitles("Breaking.Bad.S01E01.Pilot.1080p.BluRay.x265.10bit.AAC5.1-[YTS.MX].mkv")
        assertEquals("Breaking Bad S01E01", cleaned1.formatted)
        assertEquals("Breaking Bad", cleaned1.searchTitle)
        assertEquals(1, cleaned1.season)
        assertEquals(1, cleaned1.episode)
        assertNull(cleaned1.episodeName)

        val cleaned2 = cleanVideoTitleForSubtitles("The.Last.of.Us.1x03.Long.Long.Time.WEB-DL.DD5.1.H264-NTb.mp4")
        assertEquals("The Last of Us S01E03", cleaned2.formatted)
        assertEquals("The Last of Us", cleaned2.searchTitle)
        assertEquals(1, cleaned2.season)
        assertEquals(3, cleaned2.episode)

        val cleaned3 = cleanVideoTitleForSubtitles("Severance - S02E01 - Hello Ms Cobel (2160p HDR Atmos DV HEVC 10bit).mkv")
        assertEquals("Severance S02E01", cleaned3.formatted)
        assertEquals("Severance", cleaned3.searchTitle)
        assertEquals(2, cleaned3.season)
        assertEquals(1, cleaned3.episode)
    }

    @Test
    fun `cleanVideoTitleForSubtitles keeps movie name and release year while stripping junk`() {
        val movie1 = cleanVideoTitleForSubtitles("Inception.2010.2160p.4K.WEB-DL.DDP5.1.Atmos.x265-RARBG.mkv")
        assertEquals("Inception 2010", movie1.formatted)
        assertNull(movie1.season)
        assertNull(movie1.episode)

        val movie2 = cleanVideoTitleForSubtitles("The.Matrix.(1999).[1080p.BluRay.x265.10bit].mp4")
        assertEquals("The Matrix 1999", movie2.formatted)
    }

    @Test
    fun `parseStremioSubtitles filters strictly to English when en requested`() {
        val json = """
            {
              "subtitles": [
                {"id": "1", "url": "https://example.com/1.srt", "lang": "eng", "movieReleaseName": "Show.S01E01.English"},
                {"id": "2", "url": "https://example.com/2.srt", "lang": "spa", "movieReleaseName": "Show.S01E01.Spanish"},
                {"id": "3", "url": "https://example.com/3.srt", "lang": "en", "subtitleFileName": "Show.S01E01.WEB.vtt"}
              ]
            }
        """.trimIndent()

        val results = parseStremioSubtitles(json, "en", "Show", "Show S01E01")
        assertEquals(2, results.size)
        assertTrue(results.all { it.languageCode == "en" })
        assertEquals("vtt", results[1].format)
    }

    @Test
    fun `parseImdbSuggestions prioritizes TV series when query has season and episode`() {
        val json = """
            {
              "d": [
                {"id": "tt1000001", "q": "feature"},
                {"id": "tt2000002", "q": "TV series"}
              ]
            }
        """.trimIndent()

        val seriesFirst = parseImdbSuggestions(json, preferSeries = true)
        assertEquals(listOf("tt2000002", "tt1000001"), seriesFirst)

        val movieFirst = parseImdbSuggestions(json, preferSeries = false)
        assertEquals(listOf("tt1000001", "tt2000002"), movieFirst)
    }

    @Test
    fun `parsePodnapisiXml extracts English zip download entries`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <results>
              <subtitle>
                <pid>abc123</pid>
                <release>Interstellar.2014.1080p.BluRay</release>
                <languageId>en</languageId>
                <flags></flags>
                <url>https://www.podnapisi.net/subtitles/en-interstellar/abc123</url>
              </subtitle>
              <subtitle>
                <pid>fr999</pid>
                <release>Interstellar.2014.FR</release>
                <languageId>fr</languageId>
                <flags></flags>
                <url>https://www.podnapisi.net/subtitles/fr-interstellar/fr999</url>
              </subtitle>
            </results>
        """.trimIndent()

        val items = parsePodnapisiXml(xml, "en")
        assertEquals(1, items.size)
        assertEquals("Interstellar.2014.1080p.BluRay", items[0].title)
        assertEquals("https://www.podnapisi.net/subtitles/en-interstellar/abc123/download", items[0].downloadUrl)
    }

    @Test
    fun `parseYifyHtml parses English entries`() {
        val html = """
            <a href="/subtitles/inception-2010-arabic-yify-90032">
            <span class="text-muted">subtitle</span> Inception Arabic</a>
            <a href="/subtitles/inception-2010-english-yify-12345">
            <span class="text-muted">subtitle</span> Inception (2010) English</a>
            <a href="/subtitles/inception-2010-english-yify-12345" class="subtitle-download">download</a>
        """.trimIndent()
        val items = parseYifyHtml(html, "en")
        assertEquals(1, items.size)
        assertEquals("Inception (2010) English", items[0].title)
        assertEquals("https://yts-subs.com/subtitles/inception-2010-english-yify-12345", items[0].downloadUrl)
    }

    @Test
    fun `repository caches queries and deletes downloaded subtitle files and cache on video delete`() = runBlocking {
        var calls = 0
        val provider = object : SubtitleProvider {
            override val source = SubtitleSource.OPENSUBTITLES
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                calls++
                return listOf(
                    OnlineSubtitleResult(
                        id = "sub_${query}_$calls",
                        provider = "OpenSubtitles",
                        title = "$query Release",
                        fileName = "$query.srt",
                        downloadUrl = "https://example.com/$query.srt"
                    )
                )
            }
        }

        val repo = createRepository(setOf(provider))

        db.videoDao().insertVideo(
            VideoEntity(
                id = "vid_1",
                uri = "file:///movies/sample.mkv",
                displayName = "Sample.mkv",
                mimeType = "video/x-matroska",
                durationMs = 60_000L,
                sizeBytes = 1000L,
                dateAddedSeconds = 1L,
                dateModifiedSeconds = 1L,
                width = 1920,
                height = 1080,
                folderName = "Movies",
                folderPath = "/movies",
                availability = "AVAILABLE"
            )
        )

        val r1 = repo.searchEnglishSubtitles("vid_1", "Inception 2010")
        assertTrue(r1 is SubtitleSearchOutcome.Results)
        assertEquals(1, calls)

        val r1Cached = repo.searchEnglishSubtitles("vid_1", "  inception 2010  ")
        assertTrue(r1Cached is SubtitleSearchOutcome.Results)
        assertEquals(1, calls)

        val r2 = repo.searchEnglishSubtitles("vid_1", "Inception")
        assertTrue(r2 is SubtitleSearchOutcome.Results)
        assertEquals(2, calls)
        assertEquals(2, db.onlineSubtitleCacheDao().getAllForVideo("vid_1").size)

        // Simulate a downloaded subtitle file stored for vid_1
        val tempSub = File.createTempFile("sub_test_", ".srt").apply {
            writeText("1\n00:00:01,000 --> 00:00:02,000\nHello")
        }
        assertTrue(tempSub.exists())
        val searchItem = (r1 as SubtitleSearchOutcome.Results).items.first()
        repo.recordDownloadedSubtitle(
            videoId = "vid_1",
            result = searchItem,
            downloaded = DownloadedSubtitle(
                uriString = Uri.fromFile(tempSub).toString(),
                displayName = tempSub.name,
                label = tempSub.nameWithoutExtension,
                mimeType = "application/x-subrip"
            )
        )
        assertEquals(1, repo.getDownloadedSubtitlesForVideo("vid_1").size)

        // Deleting downloaded subs + cache deletes file from disk and clears DB records
        repo.deleteDownloadedSubtitlesAndCacheForVideos(listOf("vid_1"))
        db.videoDao().deleteVideo("vid_1")

        assertFalse(tempSub.exists())
        assertEquals(0, repo.getDownloadedSubtitlesForVideo("vid_1").size)
        assertEquals(0, db.onlineSubtitleCacheDao().getAllForVideo("vid_1").size)
    }

    @Test
    fun `network failure does not overwrite or poison valid state`() = runBlocking {
        val failingProvider = object : SubtitleProvider {
            override val source = SubtitleSource.OPENSUBTITLES
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                throw IOException("timeout")
            }
        }
        val repo = createRepository(setOf(failingProvider))

        val outcome = repo.searchEnglishSubtitles("vid_net", "Test")
        assertTrue(outcome is SubtitleSearchOutcome.NetworkError)
        assertEquals(0, db.onlineSubtitleCacheDao().getAllForVideo("vid_net").size)
    }

    @Test
    fun `OpenSubtitlesV3Provider caches resolved IMDb IDs in memory and Room across restarts`() = runBlocking {
        var lookupCalls = 0
        val provider = OpenSubtitlesV3Provider(db.imdbTitleCacheDao()).apply {
            imdbLookupOverrideForTest = {
                lookupCalls++
                """{"d":[{"id":"tt0903747","q":"TV series"}]}"""
            }
        }

        // First call resolves from network and caches into L1 RAM + L2 Room
        val first = provider.resolveImdbIdsWithCache("Breaking Bad", isEpisodeQuery = true)
        assertEquals(listOf("tt0903747"), first)
        assertEquals(1, lookupCalls)

        // Second call (e.g. another episode of same series) hits L1 RAM cache
        val second = provider.resolveImdbIdsWithCache("breaking   bad", isEpisodeQuery = true)
        assertEquals(listOf("tt0903747"), second)
        assertEquals(1, lookupCalls)

        // New provider instance (simulating cold app restart) hits L2 Room without network call
        var restartedCalls = 0
        val restartedProvider = OpenSubtitlesV3Provider(db.imdbTitleCacheDao()).apply {
            imdbLookupOverrideForTest = {
                restartedCalls++
                """{"d":[{"id":"tt0903747","q":"TV series"}]}"""
            }
        }
        val fromRoom = restartedProvider.resolveImdbIdsWithCache("Breaking Bad", isEpisodeQuery = true)
        assertEquals(listOf("tt0903747"), fromRoom)
        assertEquals(0, restartedCalls)

        // Expired entry older than 30 days refreshes cleanly
        db.imdbTitleCacheDao().upsert(
            ImdbTitleCacheEntity(
                cacheKey = "series:breaking bad",
                imdbIdsJson = """["tt0000001"]""",
                updatedAt = System.currentTimeMillis() - (31L * 24 * 60 * 60 * 1000)
            )
        )
        val refreshedProvider = OpenSubtitlesV3Provider(db.imdbTitleCacheDao()).apply {
            imdbLookupOverrideForTest = {
                restartedCalls++
                """{"d":[{"id":"tt0903747","q":"TV series"}]}"""
            }
        }
        val refreshed = refreshedProvider.resolveImdbIdsWithCache("Breaking Bad", isEpisodeQuery = true)
        assertEquals(listOf("tt0903747"), refreshed)
        assertEquals(1, restartedCalls)
    }

    @Test
    fun `deleting video automatically cleans up video chapter cache via DB trigger`() = runBlocking {
        db.videoDao().insertVideo(
            VideoEntity(
                id = "vid_ch",
                uri = "file:///movies/chapters.mkv",
                displayName = "Chapters.mkv",
                mimeType = "video/x-matroska",
                durationMs = 120_000L,
                sizeBytes = 2000L,
                dateAddedSeconds = 1L,
                dateModifiedSeconds = 42L,
                width = 1920,
                height = 1080,
                folderName = "Movies",
                folderPath = "/movies",
                availability = "AVAILABLE"
            )
        )

        db.videoChapterCacheDao().upsert(
            VideoChapterCacheEntity(
                videoId = "vid_ch",
                dateModifiedSeconds = 42L,
                durationMs = 120_000L,
                chaptersJson = """[{"id":"c1","title":"Intro","startTimeMs":0,"endTimeMs":30000,"type":"INTRO"}]"""
            )
        )
        assertEquals(42L, db.videoChapterCacheDao().getCached("vid_ch")?.dateModifiedSeconds)

        db.videoDao().deleteVideo("vid_ch")
        assertNull(db.videoChapterCacheDao().getCached("vid_ch"))
    }

    @Test
    fun `cleanVideoTitleForSubtitles strips ADE-4kHDHub and release tags while keeping anime episode numbers`() {
        val cleanedMovie = cleanVideoTitleForSubtitles("Dune.Part.Two.2024.(ADE-4kHDHub).1080p.HDR10.Dual.Audio.ESub.mkv")
        assertEquals("Dune Part Two 2024", cleanedMovie.formatted)

        val cleanedSpider = cleanVideoTitleForSubtitles("Spider-Man.No.Way.Home.2021.Hindi-Eng.HDHub4u.mkv")
        assertEquals("Spider-Man No Way Home 2021", cleanedSpider.formatted)

        val cleanedAnime = cleanVideoTitleForSubtitles("[SubsPlease] Solo Leveling - 08 (1080p) [9A1B2C3D].mkv")
        assertEquals("Solo Leveling S01E08", cleanedAnime.formatted)
        assertEquals(1, cleanedAnime.season)
        assertEquals(8, cleanedAnime.episode)

        val cleanedHyphenated = cleanVideoTitleForSubtitles("Attack.on.Titan.Ep.14.(ADE-4kHDHub).1080p.mkv")
        assertEquals("Attack on Titan S01E14", cleanedHyphenated.formatted)
    }

    @Test
    fun `parseGestdownSubtitles and parseAnimeToshoJson parse English direct subtitle entries`() {
        val gestdownJson = """
            {
              "matchingSubtitles": [
                {"subtitleId": "sub1", "version": "NTb", "completed": true, "hearingImpaired": false, "language": "English", "downloadUri": "/subtitles/download/sub1"},
                {"subtitleId": "sub2", "version": "Incomplete", "completed": false, "hearingImpaired": false, "language": "English", "downloadUri": "/subtitles/download/sub2"},
                {"subtitleId": "sub3", "version": "FR", "completed": true, "hearingImpaired": false, "language": "French", "downloadUri": "/subtitles/download/sub3"}
              ]
            }
        """.trimIndent()
        val gdResults = parseGestdownSubtitles(gestdownJson, "Severance", 2, 1, "en")
        assertEquals(1, gdResults.size)
        assertEquals("Severance S02E01 NTb", gdResults[0].title)
        assertEquals("https://api.gestdown.info/subtitles/download/sub1", gdResults[0].downloadUrl)

        val animeJson = """
            [
              {
                "title": "[SubsPlease] Solo Leveling - 08 (1080p)",
                "attachments": [
                  {"url": "https://animetosho.org/storage/att/sub_en.ass", "filename": "Solo.Leveling.08.ass"},
                  {"url": "https://animetosho.org/storage/att/sub_es.ass", "filename": "Solo.Leveling.08.spa.ass"},
                  {"url": "https://animetosho.org/storage/att/fonts.7z", "filename": "fonts.7z"}
                ]
              }
            ]
        """.trimIndent()
        val atResults = parseAnimeToshoJson(animeJson, "en")
        assertEquals(1, atResults.size)
        assertEquals("ass", atResults[0].format)
        assertEquals("https://animetosho.org/storage/att/sub_en.ass", atResults[0].downloadUrl)
    }

    @Test
    fun `streamEnglishSubtitles emits progressive partial batches with unique IDs`() = runBlocking {
        val fastProvider = object : SubtitleProvider {
            override val source = SubtitleSource.PODNAPISI
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                return listOf(
                    OnlineSubtitleResult(
                        id = "dup_id",
                        provider = "Podnapisi",
                        title = "B Release",
                        fileName = "b.srt",
                        downloadUrl = "https://example.com/b.srt"
                    )
                )
            }
        }
        val slowProvider = object : SubtitleProvider {
            override val source = SubtitleSource.GESTDOWN
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                delay(40L)
                return listOf(
                    OnlineSubtitleResult(
                        id = "dup_id",
                        provider = "Gestdown",
                        title = "A Release",
                        fileName = "a.srt",
                        downloadUrl = "https://example.com/a.srt"
                    ),
                    OnlineSubtitleResult(
                        id = "dup_url",
                        provider = "Gestdown",
                        title = "Duplicate URL",
                        fileName = "b.srt",
                        downloadUrl = "https://example.com/b.srt"
                    )
                )
            }
        }
        val repo = createRepository(setOf(fastProvider, slowProvider))

        val events = repo.streamEnglishSubtitles(videoId = null, query = "Show S01E01").toList()
        val partials = events.filterIsInstance<OnlineSubtitleStreamEvent.Partial>()
        val completed = events.last() as OnlineSubtitleStreamEvent.Completed
        assertEquals(2, partials.size)
        assertEquals(1, partials[0].items.size)
        assertEquals(2, partials[1].items.size)
        val resultItems = (completed.outcome as SubtitleSearchOutcome.Results).items
        assertEquals(2, resultItems.size)
        assertEquals(2, resultItems.map { it.id }.toSet().size)
        assertEquals(listOf("A Release", "B Release"), resultItems.map { it.title })
    }

    @Test
    fun `offline search emits NetworkError without caching and succeeds after internet returns`() = runBlocking {
        var online = false
        var calls = 0
        val provider = object : SubtitleProvider {
            override val source = SubtitleSource.OPENSUBTITLES
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                calls++
                return listOf(
                    OnlineSubtitleResult(
                        id = "sub_1",
                        provider = "OpenSubtitles",
                        title = "Inception 2010",
                        fileName = "inception.srt",
                        downloadUrl = "https://example.com/inception.srt"
                    )
                )
            }
        }
        val repo = createRepository(setOf(provider), isOnline = { online })

        // Offline: must immediately report NetworkError, skip providers, and not poison cache
        val offlineEvents = repo.streamEnglishSubtitles(videoId = "vid_offline", query = "Inception 2010").toList()
        val offlineCompleted = offlineEvents.last() as OnlineSubtitleStreamEvent.Completed
        assertTrue(offlineCompleted.outcome is SubtitleSearchOutcome.NetworkError)
        assertEquals(0, calls)
        assertNull(db.onlineSubtitleCacheDao().getCached("vid_offline", "inception 2010"))

        // Connectivity restored: retry runs provider, emits results, and populates cache
        online = true
        val retryEvents = repo.streamEnglishSubtitles(videoId = "vid_offline", query = "Inception 2010").toList()
        val retryCompleted = retryEvents.last() as OnlineSubtitleStreamEvent.Completed
        val results = (retryCompleted.outcome as SubtitleSearchOutcome.Results).items
        assertEquals(1, calls)
        assertEquals(1, results.size)
        assertEquals("Inception 2010", results[0].title)
        assertEquals(1, repo.getCachedResults("vid_offline", "Inception 2010")?.size)
    }

    @Test
    fun `mixed empty and IOException providers emit NetworkError without poisoning cache`() = runBlocking {
        val failingProvider = object : SubtitleProvider {
            override val source = SubtitleSource.OPENSUBTITLES
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                throw UnknownHostException("Unable to resolve host")
            }
        }
        val oppositeTypeProvider = object : SubtitleProvider {
            override val source = SubtitleSource.YIFY
            override suspend fun search(query: String, languageCode: String): List<OnlineSubtitleResult> {
                return emptyList()
            }
        }
        val repo = createRepository(setOf(failingProvider, oppositeTypeProvider))

        val events = repo.streamEnglishSubtitles(videoId = "vid_mixed", query = "Dark S01E01").toList()
        val completed = events.last() as OnlineSubtitleStreamEvent.Completed
        assertTrue(completed.outcome is SubtitleSearchOutcome.NetworkError)
        assertNull(db.onlineSubtitleCacheDao().getCached("vid_mixed", "dark s01e01"))
    }

    @Test
    fun `OpenSubtitlesV3Provider throws IOException when network lookup fails`() = runBlocking {
        val provider = OpenSubtitlesV3Provider(db.imdbTitleCacheDao()).apply {
            imdbLookupOverrideForTest = { throw IOException("DNS failure") }
        }
        var caught: IOException? = null
        try {
            provider.resolveImdbIdsWithCache("Breaking Bad", isEpisodeQuery = true)
        } catch (e: IOException) {
            caught = e
        }
        assertTrue(caught != null)
    }

    @Test
    fun `formatDisplayTitle keeps movie year and series season episode cleanly`() {
        assertEquals(
            "Oppenheimer 2023",
            formatDisplayTitle("Oppenheimer.2023.2160p.WEB-DL.DDP5.1.H265.mkv")
        )
        assertEquals(
            "Frieren S01E12",
            formatDisplayTitle("[SubGroup] Frieren - S01E12 [1080p].mkv")
        )
    }
}
