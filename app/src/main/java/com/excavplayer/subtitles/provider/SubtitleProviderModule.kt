package com.excavplayer.subtitles.provider

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class SubtitleProviderModule {

    @Binds
    @IntoSet
    abstract fun bindOpenSubtitlesV3(impl: OpenSubtitlesV3Provider): SubtitleProvider

    @Binds
    @IntoSet
    abstract fun bindPodnapisi(impl: PodnapisiProvider): SubtitleProvider

    @Binds
    @IntoSet
    abstract fun bindYify(impl: YifyProvider): SubtitleProvider

    @Binds
    @IntoSet
    abstract fun bindGestdown(impl: GestdownProvider): SubtitleProvider

    @Binds
    @IntoSet
    abstract fun bindAnimeTosho(impl: AnimeToshoProvider): SubtitleProvider
}
