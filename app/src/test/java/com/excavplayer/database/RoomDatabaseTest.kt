package com.excavplayer.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.excavplayer.data.database.ExcavDatabase
import com.excavplayer.data.database.dao.PlaybackDao
import com.excavplayer.data.database.dao.VideoDao
import com.excavplayer.data.database.entity.PlaybackEntity
import com.excavplayer.data.database.entity.VideoEntity
import com.excavplayer.data.database.mapper.toDomain
import com.excavplayer.subtitles.formatDisplayTitle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomDatabaseTest {

    private lateinit var database: ExcavDatabase
    private lateinit var videoDao: VideoDao
    private lateinit var playbackDao: PlaybackDao

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ExcavDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        videoDao = database.videoDao()
        playbackDao = database.playbackDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun createVideoEntity(id: String, displayName: String = "Test Video"): VideoEntity {
        return VideoEntity(
            id = id,
            uri = "content://media/external/video/media/$id",
            displayName = displayName,
            mimeType = "video/mp4",
            durationMs = 100000L,
            sizeBytes = 1024L * 1024L,
            dateAddedSeconds = 1000L,
            dateModifiedSeconds = 1000L,
            width = 1920,
            height = 1080,
            folderName = "Movies",
            folderPath = "/storage/emulated/0/Movies",
            availability = "AVAILABLE"
        )
    }

    @Test
    fun `insert and observe videos returns items with metadata`() = runBlocking {
        val v1 = createVideoEntity("v1", "Action Movie").copy(dateAddedSeconds = 2000L)
        val v2 = createVideoEntity("v2", "Comedy Movie").copy(dateAddedSeconds = 1000L)
        videoDao.insertVideos(listOf(v1, v2))

        val allVideos = videoDao.observeAllVideosWithMetadata().first()
        assertThat(allVideos).hasSize(2)
        assertThat(allVideos[0].video.id).isEqualTo("v1")
        assertThat(allVideos[0].resumePositionMs).isNull()
        assertThat(allVideos[0].isCompleted).isFalse()
    }

    @Test
    fun `observeAllVideosWithMetadata correctly computes isCompleted when playback status is ENDED even if position is reset`() = runBlocking {
        val v1 = createVideoEntity("v1")
        videoDao.insertVideo(v1)

        playbackDao.upsertPlaybackState(
            PlaybackEntity(
                videoId = "v1",
                currentPositionMs = 0L,
                durationMs = 100000L,
                playbackStatus = "ENDED"
            )
        )

        val videos = videoDao.observeAllVideosWithMetadata().first()
        assertThat(videos).hasSize(1)
        assertThat(videos[0].resumePositionMs).isEqualTo(0L)
        assertThat(videos[0].isCompleted).isTrue()
    }

    @Test
    fun `continue watching query excludes completed and unstarted videos`() = runBlocking {
        val v1 = createVideoEntity("v1") // In progress (20%)
        val v2 = createVideoEntity("v2") // Completed (98%)
        val v3 = createVideoEntity("v3") // Barely started (< 20 sec)
        videoDao.insertVideos(listOf(v1, v2, v3))

        playbackDao.upsertPlaybackState(
            PlaybackEntity(
                videoId = "v1",
                currentPositionMs = 20000L,
                durationMs = 100000L,
                lastUpdatedTimestamp = 1000L
            )
        )
        playbackDao.upsertPlaybackState(
            PlaybackEntity(
                videoId = "v2",
                currentPositionMs = 98000L,
                durationMs = 100000L,
                lastUpdatedTimestamp = 2000L
            )
        )
        playbackDao.upsertPlaybackState(
            PlaybackEntity(
                videoId = "v3",
                currentPositionMs = 2000L,
                durationMs = 100000L,
                lastUpdatedTimestamp = 3000L
            )
        )

        val continueWatching = videoDao.observeContinueWatching(threshold = 0.95f).first()
        assertThat(continueWatching).hasSize(1)
        assertThat(continueWatching[0].video.id).isEqualTo("v1")
        assertThat(continueWatching[0].resumePositionMs).isEqualTo(20000L)
    }

    @Test
    fun `foreign key cascade deletes playback state on video deletion`() = runBlocking {
        val v1 = createVideoEntity("v1")
        videoDao.insertVideo(v1)

        playbackDao.upsertPlaybackState(
            PlaybackEntity(videoId = "v1", currentPositionMs = 50000L, durationMs = 100000L)
        )

        // Verify inserted
        assertThat(playbackDao.getPlaybackState("v1")).isNotNull()

        // Delete video
        videoDao.deleteVideo("v1")

        // Foreign keys should cascade delete all associated records
        assertThat(playbackDao.getPlaybackState("v1")).isNull()
    }

    // ── Exclusion-rule matrix ────────────────────────────────────────
    // These queries mirror LibraryDerivation.isExcludedFromLibrary (see VideoDao).
    // Each row of the matrix: the SQL must exclude exactly what the Kotlin
    // predicate excludes for DB-shaped videos.

    private fun excludedVideo(id: String, folderName: String, folderPath: String, uri: String? = null): VideoEntity =
        createVideoEntity(id).copy(folderName = folderName, folderPath = folderPath, uri = uri ?: createVideoEntity(id).uri)

    @Test
    fun `observeAllVideosWithMetadata excludes special folders and keeps normal ones`() = runBlocking {
        videoDao.insertVideos(
            listOf(
                createVideoEntity("normal"),
                excludedVideo("ex1", "SAF Files", "/storage/emulated/0/SAF Files"),
                excludedVideo("ex2", "External Videos", "External Videos"),
                excludedVideo("ex3", "Selected Folder", "/storage/emulated/0/Selected Folder"),
                excludedVideo("ex4", "private", "private"),
                excludedVideo("ex5", "Movies", "/storage/private"),
                excludedVideo("ex6", "Movies", "/storage/private/sub"),
                excludedVideo("ex7", "Movies", "/x", uri = "content://com.android.providers.media.documents/document/1"),
                excludedVideo("ex8", "Movies", "/x", uri = "content://com.android.externalstorage.documents/tree/1"),
                excludedVideo("ex9", "Movies", "/x").copy(id = "saf_doc_1"),
                excludedVideo("ex10", "Camera", "/storage/emulated/0/DCIM/Camera").copy(displayName = ".trashed-12345.mp4"),
                excludedVideo("ex11", "trashBin", "/storage/emulated/0/MIUI/Gallery/cloud/.trashBin"),
                excludedVideo("ex12", ".globalTrash", "/storage/emulated/0/DCIM/.globalTrash")
            )
        )

        val visible = videoDao.observeAllVideosWithMetadata().first()
        assertThat(visible.map { it.video.id }).containsExactly("normal").inOrder()
    }

    @Test
    fun `observeFolders excludes special folders`() = runBlocking {
        videoDao.insertVideos(
            listOf(
                createVideoEntity("normal").copy(folderName = "Movies", folderPath = "/storage/emulated/0/Movies"),
                excludedVideo("ex1", "SAF Files", "SAF Files"),
                excludedVideo("ex2", "trashBin", "/storage/emulated/0/MIUI/Gallery/cloud/.trashBin"),
                excludedVideo("ex3", ".globalTrash", "/storage/emulated/0/DCIM/.globalTrash")
            )
        )

        val folders = videoDao.observeFolders().first()
        assertThat(folders.map { it.folderName }).containsExactly("Movies").inOrder()
    }

    @Test
    fun `purgePrivateStorageVideos removes every excluded row`() = runBlocking {
        videoDao.insertVideos(
            listOf(
                createVideoEntity("normal"),
                excludedVideo("ex1", "private", "private"),
                excludedVideo("ex2", "Movies", "/storage/private/x"),
                excludedVideo("ex3", "SAF Files", "SAF Files"),
                excludedVideo("ex4", "External Videos", "External Videos"),
                excludedVideo("ex5", "trashBin", "/storage/emulated/0/MIUI/Gallery/cloud/.trashBin"),
                excludedVideo("ex6", "Camera", "/storage/emulated/0/DCIM/Camera").copy(displayName = ".trashed-123.mp4")
            )
        )

        videoDao.purgePrivateStorageVideos()

        val remaining = videoDao.getAllVideoIds()
        assertThat(remaining).containsExactly("normal").inOrder()
    }

    @Test
    fun `undismissFromContinueWatching restores dismissed video to continue watching`(): Unit = runBlocking {
        val v1 = createVideoEntity("v1")
        videoDao.insertVideo(v1)
        playbackDao.upsertPlaybackState(
            PlaybackEntity(
                videoId = "v1",
                currentPositionMs = 30_000L,
                durationMs = 120_000L,
                lastUpdatedTimestamp = 1000L
            )
        )

        assertThat(videoDao.observeContinueWatching(0.95f).first().map { it.video.id })
            .containsExactly("v1")

        videoDao.dismissFromContinueWatching("v1")
        assertThat(videoDao.observeContinueWatching(0.95f).first()).isEmpty()

        videoDao.undismissFromContinueWatching("v1")
        assertThat(videoDao.observeContinueWatching(0.95f).first().map { it.video.id })
            .containsExactly("v1")
    }

    @Test
    fun `cleanedTitle backfills missing rows and updates on renameVideo`() = runBlocking {
        val missing = createVideoEntity("v_missing", "Dune.Part.Two.2024.1080p.WEB-DL.mkv")
            .copy(cleanedTitle = "")
        val present = createVideoEntity("v_present", "Dark.S01E01.1080p.mkv")
            .copy(cleanedTitle = "Dark S01E01")
        videoDao.insertVideos(listOf(missing, present))

        val toBackfill = videoDao.getVideosMissingCleanedTitle()
        assertThat(toBackfill.map { it.id }).containsExactly("v_missing")

        videoDao.updateCleanedTitle("v_missing", formatDisplayTitle(toBackfill.first().displayName))
        assertThat(videoDao.getVideosMissingCleanedTitle()).isEmpty()
        assertThat(videoDao.getVideoById("v_missing")?.video?.cleanedTitle).isEqualTo("Dune Part Two 2024")

        val renamedRaw = "Inception.2010.2160p.BluRay.x265.mkv"
        videoDao.renameVideo("v_missing", renamedRaw, formatDisplayTitle(renamedRaw))
        val updated = videoDao.getVideoById("v_missing")?.video
        assertThat(updated?.displayName).isEqualTo(renamedRaw)
        assertThat(updated?.cleanedTitle).isEqualTo("Inception 2010")
    }

    @Test
    fun `migration 11 to 12 adds cleaned_title column preserving existing rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(11) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE `videos` (`id` TEXT NOT NULL PRIMARY KEY, `display_name` TEXT NOT NULL)")
                        db.execSQL("INSERT INTO `videos` (`id`, `display_name`) VALUES ('v1', 'Movie.2020.mkv')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.use {
            val db = it.writableDatabase
            ExcavDatabase.MIGRATION_11_12.migrate(db)
            db.query("SELECT id, display_name, cleaned_title FROM videos WHERE id = 'v1'").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(1)).isEqualTo("Movie.2020.mkv")
                assertThat(cursor.getString(2)).isEqualTo("")
            }
        }
    }

    @Test
    fun `EntityMappers toDomain computes fallback cleanedTitle and preserves populated value`() {
        val uncached = createVideoEntity("v1", "The.Batman.2022.1080p.mkv").copy(cleanedTitle = "").toDomain()
        assertThat(uncached.cleanedTitle).isEqualTo("The Batman 2022")
        assertThat(uncached.displayTitle).isEqualTo("The Batman 2022")

        val cached = createVideoEntity("v2", "ignored.mkv").copy(cleanedTitle = "Custom Cached").toDomain()
        assertThat(cached.cleanedTitle).isEqualTo("Custom Cached")
        assertThat(cached.displayTitle).isEqualTo("Custom Cached")
    }
}
