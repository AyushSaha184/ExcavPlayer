package com.excavplayer.subtitles

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.excavplayer.core.coroutine.DispatcherProvider
import com.excavplayer.core.logging.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class DownloadedSubtitle(
    val uriString: String,
    val displayName: String,
    val label: String,
    val mimeType: String
)

/**
 * Downloads online subtitles, extracts ZIP archives if needed, and saves them under
 * `Downloads/ExcavPlayer` (direct public path when writable, or MediaStore.Downloads on API 29+).
 */
@Singleton
class SubtitleDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger
) {
    companion object {
        private const val TAG = "SubtitleDownloader"
        const val SUBTITLES_FOLDER_NAME = "ExcavPlayer"
        private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        private val SUBTITLE_EXTS = setOf("srt", "vtt", "ass", "ssa")
    }

    suspend fun downloadToExcavPlayerFolder(
        result: OnlineSubtitleResult,
        videoTitle: String
    ): Result<DownloadedSubtitle> = withContext(dispatchers.io) {
        runCatching {
            var rawBytes = fetchUrlBytes(result.downloadUrl)
            if (rawBytes.isEmpty()) {
                throw IllegalStateException("Downloaded subtitle file is empty")
            }

            // YIFY search links often point to a detail HTML page containing the direct `.zip` link
            if (result.provider.equals("YIFY", ignoreCase = true) && looksLikeHtml(rawBytes)) {
                val resolvedZipUrl = extractYifyZipUrl(String(rawBytes, Charsets.UTF_8))
                if (resolvedZipUrl != null) {
                    rawBytes = fetchUrlBytes(resolvedZipUrl)
                }
            }

            val (subBytes, resolvedExt) = extractSubtitlePayload(rawBytes, result.format)
            validateSubtitlePayload(subBytes)

            val rawBaseName = result.fileName
                .substringBeforeLast('.')
                .ifBlank { result.title }
                .ifBlank { videoTitle }
            val safeBase = sanitizeFileName(rawBaseName)
            val ext = resolvedExt.lowercase().takeIf { it in SUBTITLE_EXTS } ?: "srt"
            val fileName = "$safeBase.$ext"
            val mimeType = mimeTypeForExtension(ext)

            saveIntoDownloadsFolder(fileName, mimeType, subBytes, label = safeBase)
        }.onFailure { e ->
            logger.e(TAG, "Failed downloading subtitle '${result.title}': ${e.message}", e)
        }
    }

    private fun extractSubtitlePayload(bytes: ByteArray, defaultExt: String): Pair<ByteArray, String> {
        if (bytes.size >= 4 &&
            bytes[0] == ZIP_MAGIC[0] &&
            bytes[1] == ZIP_MAGIC[1] &&
            bytes[2] == ZIP_MAGIC[2] &&
            bytes[3] == ZIP_MAGIC[3]
        ) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val ext = entry.name.substringAfterLast('.', "").lowercase()
                        if (ext in SUBTITLE_EXTS) {
                            val extracted = zis.readBytes()
                            if (extracted.isNotEmpty()) {
                                return extracted to ext
                            }
                        }
                    }
                    entry = zis.nextEntry
                }
            }
            throw IllegalStateException("No subtitle file found inside archive")
        }
        return bytes to defaultExt.ifBlank { "srt" }
    }

    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        val preview = String(bytes, 0, minOf(bytes.size, 256), Charsets.UTF_8).trimStart().lowercase()
        return preview.startsWith("<!doctype html") || preview.startsWith("<html")
    }

    private fun extractYifyZipUrl(html: String): String? {
        val dataLink = Regex("""data-link=["']([A-Za-z0-9+/=_-]+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        if (!dataLink.isNullOrBlank()) {
            val decoded = runCatching {
                String(android.util.Base64.decode(dataLink, android.util.Base64.DEFAULT), Charsets.UTF_8).trim()
            }.getOrNull()
            if (!decoded.isNullOrBlank() && decoded.startsWith("http", ignoreCase = true)) {
                return decoded
            }
        }
        val href = Regex("""href=["']([^"']+\.zip)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1) ?: return null
        return when {
            href.startsWith("http", ignoreCase = true) -> href
            href.startsWith("/") -> "https://yts-subs.com$href"
            else -> "https://yts-subs.com/$href"
        }
    }

    private fun validateSubtitlePayload(bytes: ByteArray) {
        if (looksLikeHtml(bytes)) {
            throw IllegalStateException("Subtitle provider returned HTML instead of subtitle data")
        }
    }

    private fun saveIntoDownloadsFolder(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        label: String
    ): DownloadedSubtitle {
        // Attempt direct write into /Downloads/ExcavPlayer first (works with MANAGE_EXTERNAL_STORAGE / API <= 29)
        val directResult = runCatching {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = File(downloadsDir, SUBTITLES_FOLDER_NAME)
            if (dir.exists() || dir.mkdirs()) {
                val target = resolveUniqueFile(dir, fileName)
                FileOutputStream(target).use { it.write(bytes) }
                if (target.exists() && target.length() > 0L) {
                    DownloadedSubtitle(
                        uriString = Uri.fromFile(target).toString(),
                        displayName = target.name,
                        label = label,
                        mimeType = mimeType
                    )
                } else null
            } else null
        }.getOrNull()

        if (directResult != null) {
            logger.i(TAG, "Saved subtitle to direct Downloads/$SUBTITLES_FOLDER_NAME/${directResult.displayName}")
            return directResult
        }

        // Scoped storage fallback (Android 10+): MediaStore.Downloads in Downloads/ExcavPlayer
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/$SUBTITLES_FOLDER_NAME"
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Downloads/$SUBTITLES_FOLDER_NAME")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IllegalStateException("Failed opening output stream for $uri")

                val publish = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)

                logger.i(TAG, "Saved subtitle via MediaStore into Downloads/$SUBTITLES_FOLDER_NAME/$fileName")
                return DownloadedSubtitle(
                    uriString = uri.toString(),
                    displayName = fileName,
                    label = label,
                    mimeType = mimeType
                )
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        }

        throw IllegalStateException("Unable to write subtitle to Downloads/$SUBTITLES_FOLDER_NAME")
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        val candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "srt")
        for (i in 1..99) {
            val indexed = File(dir, "${stem}_$i.$ext")
            if (!indexed.exists()) return indexed
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}.$ext")
    }

    private fun fetchUrlBytes(urlString: String, maxRedirects: Int = 5): ByteArray {
        var currentUrl = urlString
        var redirects = 0

        while (redirects <= maxRedirects) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14; Mobile)")
                setRequestProperty("Accept", "*/*")
            }

            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect without Location")
                    currentUrl = if (loc.startsWith("http", ignoreCase = true)) loc else URL(url, loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP error $code while downloading subtitle")
                }
                return conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects ($redirects)")
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { "subtitle" }
            .take(120)

    private fun mimeTypeForExtension(ext: String): String = when (ext.lowercase()) {
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        else -> "application/x-subrip"
    }
}
