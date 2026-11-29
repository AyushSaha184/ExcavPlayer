package com.excavplayer.data.database.di

import android.content.Context
import com.excavplayer.data.database.ExcavDatabase
import com.excavplayer.data.database.dao.EqualizerPreferenceDao
import com.excavplayer.data.database.dao.ImdbTitleCacheDao
import com.excavplayer.data.database.dao.MediaSourceDao
import com.excavplayer.data.database.dao.OnlineSubtitleCacheDao
import com.excavplayer.data.database.dao.PlaybackDao
import com.excavplayer.data.database.dao.SubtitlePreferenceDao
import com.excavplayer.data.database.dao.VideoChapterCacheDao
import com.excavplayer.data.database.dao.VideoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ExcavDatabase {
        return ExcavDatabase.buildDatabase(context)
    }

    @Provides
    fun provideVideoDao(database: ExcavDatabase): VideoDao = database.videoDao()

    @Provides
    fun providePlaybackDao(database: ExcavDatabase): PlaybackDao = database.playbackDao()

    @Provides
    fun provideMediaSourceDao(database: ExcavDatabase): MediaSourceDao = database.mediaSourceDao()

    @Provides
    fun provideSubtitlePreferenceDao(database: ExcavDatabase): SubtitlePreferenceDao = database.subtitlePreferenceDao()

    @Provides
    fun provideEqualizerPreferenceDao(database: ExcavDatabase): EqualizerPreferenceDao = database.equalizerPreferenceDao()

    @Provides
    fun provideOnlineSubtitleCacheDao(database: ExcavDatabase): OnlineSubtitleCacheDao = database.onlineSubtitleCacheDao()

    @Provides
    fun provideVideoChapterCacheDao(database: ExcavDatabase): VideoChapterCacheDao = database.videoChapterCacheDao()

    @Provides
    fun provideImdbTitleCacheDao(database: ExcavDatabase): ImdbTitleCacheDao = database.imdbTitleCacheDao()
}
