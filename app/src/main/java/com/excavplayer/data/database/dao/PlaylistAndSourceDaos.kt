package com.excavplayer.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.excavplayer.data.database.entity.DownloadedSubtitleEntity
import com.excavplayer.data.database.entity.ImdbTitleCacheEntity
import com.excavplayer.data.database.entity.MediaSourceEntity
import com.excavplayer.data.database.entity.OnlineSubtitleCacheEntity
import com.excavplayer.data.database.entity.SubtitlePreferenceEntity
import com.excavplayer.data.database.entity.VideoChapterCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaSourceDao {
    @Query("SELECT * FROM media_sources ORDER BY last_validated_timestamp DESC")
    fun observeSources(): Flow<List<MediaSourceEntity>>

    @Query("SELECT * FROM media_sources")
    suspend fun getAllSources(): List<MediaSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSource(source: MediaSourceEntity)

    @Query("DELETE FROM media_sources WHERE id = :sourceId")
    suspend fun deleteSource(sourceId: String)

    @Query("UPDATE media_sources SET is_accessible = :isAccessible, last_validated_timestamp = :timestamp WHERE id = :sourceId")
    suspend fun updateAccessibility(sourceId: String, isAccessible: Boolean, timestamp: Long)
}

@Dao
interface SubtitlePreferenceDao {
    @Query("SELECT * FROM subtitle_preferences WHERE video_id = :videoId")
    suspend fun getPreferences(videoId: String): SubtitlePreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreferences(entity: SubtitlePreferenceEntity)
}

@Dao
interface OnlineSubtitleCacheDao {
    @Query("SELECT * FROM online_subtitle_cache WHERE video_id = :videoId AND normalized_query = :normalizedQuery")
    suspend fun getCached(videoId: String, normalizedQuery: String): OnlineSubtitleCacheEntity?

    @Query("SELECT * FROM online_subtitle_cache WHERE video_id = :videoId")
    suspend fun getAllForVideo(videoId: String): List<OnlineSubtitleCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OnlineSubtitleCacheEntity)

    @Query("DELETE FROM online_subtitle_cache WHERE video_id = :videoId")
    suspend fun deleteForVideo(videoId: String)

    @Query("DELETE FROM online_subtitle_cache WHERE video_id IN (:videoIds)")
    suspend fun deleteForVideos(videoIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadedSubtitle(entity: DownloadedSubtitleEntity)

    @Query("SELECT * FROM downloaded_video_subtitles WHERE video_id = :videoId ORDER BY downloaded_at DESC")
    suspend fun getDownloadedForVideo(videoId: String): List<DownloadedSubtitleEntity>

    @Query("SELECT * FROM downloaded_video_subtitles WHERE video_id IN (:videoIds)")
    suspend fun getDownloadedForVideos(videoIds: List<String>): List<DownloadedSubtitleEntity>

    @Query("DELETE FROM downloaded_video_subtitles WHERE video_id IN (:videoIds)")
    suspend fun deleteDownloadedForVideos(videoIds: List<String>)

    @Query("DELETE FROM subtitle_preferences WHERE video_id IN (:videoIds)")
    suspend fun deletePreferencesForVideos(videoIds: List<String>)
}

@Dao
interface VideoChapterCacheDao {
    @Query("SELECT * FROM video_chapter_cache WHERE video_id = :videoId")
    suspend fun getCached(videoId: String): VideoChapterCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VideoChapterCacheEntity)

    @Query("DELETE FROM video_chapter_cache WHERE video_id IN (:videoIds)")
    suspend fun deleteForVideos(videoIds: List<String>)
}

@Dao
interface ImdbTitleCacheDao {
    @Query("SELECT * FROM imdb_title_cache WHERE cache_key = :cacheKey")
    suspend fun getCached(cacheKey: String): ImdbTitleCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ImdbTitleCacheEntity)

    @Query("DELETE FROM imdb_title_cache WHERE updated_at < :cutoffMs")
    suspend fun pruneExpired(cutoffMs: Long)
}
