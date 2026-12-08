package com.excavplayer.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.excavplayer.data.database.dao.EqualizerPreferenceDao
import com.excavplayer.data.database.dao.ImdbTitleCacheDao
import com.excavplayer.data.database.dao.MediaSourceDao
import com.excavplayer.data.database.dao.OnlineSubtitleCacheDao
import com.excavplayer.data.database.dao.PlaybackDao
import com.excavplayer.data.database.dao.SubtitlePreferenceDao
import com.excavplayer.data.database.dao.VideoChapterCacheDao
import com.excavplayer.data.database.dao.VideoDao
import com.excavplayer.data.database.entity.DismissedContinueWatchingEntity
import com.excavplayer.data.database.entity.DownloadedSubtitleEntity
import com.excavplayer.data.database.entity.EqualizerPreferenceEntity
import com.excavplayer.data.database.entity.ImdbTitleCacheEntity
import com.excavplayer.data.database.entity.MediaSourceEntity
import com.excavplayer.data.database.entity.OnlineSubtitleCacheEntity
import com.excavplayer.data.database.entity.PlaybackEntity
import com.excavplayer.data.database.entity.SubtitlePreferenceEntity
import com.excavplayer.data.database.entity.VideoChapterCacheEntity
import com.excavplayer.data.database.entity.VideoEntity

@Database(
    entities = [
        VideoEntity::class,
        PlaybackEntity::class,
        SubtitlePreferenceEntity::class,
        MediaSourceEntity::class,
        DismissedContinueWatchingEntity::class,
        EqualizerPreferenceEntity::class,
        OnlineSubtitleCacheEntity::class,
        DownloadedSubtitleEntity::class,
        VideoChapterCacheEntity::class,
        ImdbTitleCacheEntity::class
    ],
    version = 12,
    exportSchema = true
)
abstract class ExcavDatabase : RoomDatabase() {

    abstract fun videoDao(): VideoDao
    abstract fun playbackDao(): PlaybackDao
    abstract fun mediaSourceDao(): MediaSourceDao
    abstract fun subtitlePreferenceDao(): SubtitlePreferenceDao
    abstract fun equalizerPreferenceDao(): EqualizerPreferenceDao
    abstract fun onlineSubtitleCacheDao(): OnlineSubtitleCacheDao
    abstract fun videoChapterCacheDao(): VideoChapterCacheDao
    abstract fun imdbTitleCacheDao(): ImdbTitleCacheDao

    companion object {
        const val DATABASE_NAME = "excav_player.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS watch_history")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `dismissed_continue_watching` (`video_id` TEXT NOT NULL, PRIMARY KEY(`video_id`), FOREIGN KEY(`video_id`) REFERENCES `videos`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_videos_availability_date_added` ON `videos` (`availability`, `date_added`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS favorites")
                db.execSQL("DROP TABLE IF EXISTS playlist_items")
                db.execSQL("DROP TABLE IF EXISTS playlists")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `equalizer_preferences` (
                        `video_id` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `preset` TEXT NOT NULL,
                        `band_levels` TEXT NOT NULL,
                        `bass_boost_strength` INTEGER NOT NULL,
                        PRIMARY KEY(`video_id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS folders")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `online_subtitle_cache` (
                        `video_id` TEXT NOT NULL,
                        `normalized_query` TEXT NOT NULL,
                        `raw_query` TEXT NOT NULL,
                        `results_json` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`video_id`, `normalized_query`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_online_subtitle_cache_video_id` ON `online_subtitle_cache` (`video_id`)")
                installCacheCleanupTrigger(db)
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloaded_video_subtitles` (
                        `uri_string` TEXT NOT NULL,
                        `video_id` TEXT NOT NULL,
                        `subtitle_id` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `file_name` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `downloaded_at` INTEGER NOT NULL,
                        PRIMARY KEY(`uri_string`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloaded_video_subtitles_video_id` ON `downloaded_video_subtitles` (`video_id`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `video_chapter_cache` (
                        `video_id` TEXT NOT NULL,
                        `date_modified_seconds` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `chapters_json` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`video_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `imdb_title_cache` (
                        `cache_key` TEXT NOT NULL,
                        `imdb_ids_json` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`cache_key`)
                    )
                    """.trimIndent()
                )
                installCacheCleanupTrigger(db)
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Invalidate pre-filter chapter cache so videos re-extract Intro/Recap/Outro only
                db.execSQL("DELETE FROM `video_chapter_cache`")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `videos` ADD COLUMN `cleaned_title` TEXT NOT NULL DEFAULT ''")
            }
        }

        internal fun installCacheCleanupTrigger(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TRIGGER IF EXISTS `trg_cleanup_online_sub_cache_on_video_delete`")
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS `trg_cleanup_online_sub_cache_on_video_delete`
                AFTER DELETE ON `videos`
                BEGIN
                    DELETE FROM `online_subtitle_cache` WHERE `video_id` = OLD.`id`;
                    DELETE FROM `video_chapter_cache` WHERE `video_id` = OLD.`id`;
                END
                """.trimIndent()
            )
        }

        fun buildDatabase(context: Context): ExcavDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ExcavDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        installCacheCleanupTrigger(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        installCacheCleanupTrigger(db)
                    }
                })
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
