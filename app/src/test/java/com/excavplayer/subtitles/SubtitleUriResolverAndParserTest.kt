package com.excavplayer.subtitles

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.excavplayer.player.core.OffsetSubtitleParserFactory
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleUriResolverAndParserTest {

    @Test
    fun `normalizeSubtitleMime maps legacy aliases to canonical Media3 MIME types`() {
        assertThat(SubtitleUriResolver.normalizeSubtitleMime("application/x-srt"))
            .isEqualTo(MimeTypes.APPLICATION_SUBRIP)
        assertThat(SubtitleUriResolver.normalizeSubtitleMime("text/srt; charset=utf-8"))
            .isEqualTo(MimeTypes.APPLICATION_SUBRIP)
        assertThat(SubtitleUriResolver.normalizeSubtitleMime("text/x-ass"))
            .isEqualTo(MimeTypes.TEXT_SSA)
        assertThat(SubtitleUriResolver.normalizeSubtitleMime("application/vtt"))
            .isEqualTo(MimeTypes.TEXT_VTT)
        assertThat(SubtitleUriResolver.normalizeSubtitleMime("application/vobsub"))
            .isNull()
    }

    @Test
    fun `OffsetSubtitleParserFactory supports canonicalized subtitle aliases`() {
        val factory = OffsetSubtitleParserFactory { 0L }
        val srtAlias = Format.Builder().setSampleMimeType("application/x-srt").build()
        val assAlias = Format.Builder().setSampleMimeType("text/x-ass").build()
        val vobsub = Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_VOBSUB).build()

        assertThat(factory.supportsFormat(srtAlias)).isTrue()
        assertThat(factory.supportsFormat(assAlias)).isTrue()
        assertThat(factory.supportsFormat(vobsub)).isFalse()
        assertThat(factory.create(srtAlias)).isNotNull()
        assertThat(factory.create(assAlias)).isNotNull()
    }
}
