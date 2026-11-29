package com.excavplayer.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeekPreviewLoaderTest {

    private lateinit var loader: SeekPreviewLoader
    private var createdDiskFile: File? = null

    private val testDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val unconfined: CoroutineDispatcher = Dispatchers.Unconfined
    }

    private val testLogger = object : AppLogger {
        override fun d(tag: String, message: String) {}
        override fun i(tag: String, message: String) {}
        override fun w(tag: String, message: String, throwable: Throwable?) {}
        override fun e(tag: String, message: String, throwable: Throwable?) {}
    }

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        loader = SeekPreviewLoader(context, testDispatchers, testLogger)
    }

    @After
    fun tearDown() {
        createdDiskFile?.delete()
        loader.releaseRetriever()
    }

    @Test
    fun `loadPreview hits L2 disk cache and warms L1 RAM cache without touching MediaMetadataRetriever`(): Unit = runBlocking {
        // BUCKET_MS = 3_000L -> 15_000 ms maps to bucket 5
        val diskFile = loader.diskFileForKey("vid_l2:5")
        createdDiskFile = diskFile
        val sample = Bitmap.createBitmap(40, 24, Bitmap.Config.RGB_565)
        sample.eraseColor(Color.CYAN)
        FileOutputStream(diskFile).use { out ->
            sample.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        sample.recycle()

        // Nonexistent URI guarantees MediaMetadataRetriever would fail if disk cache were skipped
        val loaded = loader.loadPreview(
            videoId = "vid_l2",
            uri = Uri.parse("file:///nonexistent_video_file.mkv"),
            targetMs = 15_000L,
            durationMs = 60_000L
        )

        assertNotNull(loaded)
        assertNotNull(loader.getFromCache("vid_l2", 15_000L))
    }
}
