package com.excavplayer.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "subtitle_preferences"
)
data class SubtitlePreferenceEntity(
    @PrimaryKey
    @ColumnInfo(name = "video_id")
    val videoId: String,

    @ColumnInfo(name = "preferred_subtitle_track_id")
    val preferredSubtitleTrackId: String? = null,

    @ColumnInfo(name = "subtitle_delay_ms")
    val subtitleDelayMs: Long = 0L,

    @ColumnInfo(name = "external_subtitle_uri")
    val externalSubtitleUri: String? = null
)

@Entity(
    tableName = "media_sources",
    indices = [
        Index(value = ["uri"], unique = true)
    ]
)
data class MediaSourceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "uri")
    val uri: String,

    @ColumnInfo(name = "type")
    val type: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "is_accessible")
    val isAccessible: Boolean = true,

    @ColumnInfo(name = "last_validated_timestamp")
    val lastValidatedTimestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "online_subtitle_cache",
    primaryKeys = ["video_id", "normalized_query"],
    indices = [
        Index(value = ["video_id"])
    ]
)
data class OnlineSubtitleCacheEntity(
    @ColumnInfo(name = "video_id")
    val videoId: String,

    @ColumnInfo(name = "normalized_query")
    val normalizedQuery: String,

    @ColumnInfo(name = "raw_query")
    val rawQuery: String,

    @ColumnInfo(name = "results_json")
    val resultsJson: String,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "downloaded_video_subtitles",
    indices = [
        Index(value = ["video_id"])
    ]
)
data class DownloadedSubtitleEntity(
    @PrimaryKey
    @ColumnInfo(name = "uri_string")
    val uriString: String,

    @ColumnInfo(name = "video_id")
    val videoId: String,

    @ColumnInfo(name = "subtitle_id")
    val subtitleId: String,

    @ColumnInfo(name = "provider")
    val provider: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "file_name")
    val fileName: String,

    @ColumnInfo(name = "format")
    val format: String = "srt",

    @ColumnInfo(name = "downloaded_at")
    val downloadedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "video_chapter_cache"
)
data class VideoChapterCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "video_id")
    val videoId: String,

    @ColumnInfo(name = "date_modified_seconds")
    val dateModifiedSeconds: Long,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,

    @ColumnInfo(name = "chapters_json")
    val chaptersJson: String,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "imdb_title_cache"
)
data class ImdbTitleCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,

    @ColumnInfo(name = "imdb_ids_json")
    val imdbIdsJson: String,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
)
