package com.excavplayer.subtitles

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes
import java.io.File

internal data class ResolvedSubtitleInfo(
    val displayName: String,
    val label: String,
    val mimeType: String
)

internal object SubtitleUriResolver {

    private val MIME_ALIASES = mapOf(
        "application/x-srt" to MimeTypes.APPLICATION_SUBRIP,
        "application/subrip" to MimeTypes.APPLICATION_SUBRIP,
        "text/srt" to MimeTypes.APPLICATION_SUBRIP,
        "text/x-srt" to MimeTypes.APPLICATION_SUBRIP,
        "application/x-ass" to MimeTypes.TEXT_SSA,
        "text/x-ass" to MimeTypes.TEXT_SSA,
        "application/ssa" to MimeTypes.TEXT_SSA,
        "text/ssa" to MimeTypes.TEXT_SSA,
        "application/vtt" to MimeTypes.TEXT_VTT,
        "application/x-vtt" to MimeTypes.TEXT_VTT,
        "application/ttml" to MimeTypes.APPLICATION_TTML,
        "text/ttml" to MimeTypes.APPLICATION_TTML
    )

    private val CANONICAL_TEXT_MIMES = setOf(
        MimeTypes.APPLICATION_SUBRIP,
        MimeTypes.TEXT_VTT,
        MimeTypes.TEXT_SSA,
        MimeTypes.APPLICATION_TTML,
        MimeTypes.APPLICATION_MP4VTT,
        MimeTypes.APPLICATION_TX3G
    )

    fun normalizeSubtitleMime(mimeType: String?): String? {
        val cleaned = mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: return null
        return MIME_ALIASES[cleaned] ?: cleaned.takeIf { it in CANONICAL_TEXT_MIMES }
    }

    fun resolve(context: Context, uri: Uri): ResolvedSubtitleInfo {
        val displayName = resolveDisplayName(context, uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val mimeType = mimeFromExtension(ext)
            ?: normalizeSubtitleMime(runCatching { context.contentResolver.getType(uri) }.getOrNull())
            ?: sniffMimeFromHeader(context, uri)
            ?: MimeTypes.APPLICATION_SUBRIP

        val label = displayName.substringBeforeLast('.')
            .takeIf { it.isNotBlank() }
            ?: "External Subtitle"

        return ResolvedSubtitleInfo(
            displayName = displayName,
            label = label,
            mimeType = mimeType
        )
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':').orEmpty()
    }

    private fun mimeFromExtension(ext: String): String? = when (ext) {
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "vtt" -> MimeTypes.TEXT_VTT
        "ssa", "ass" -> MimeTypes.TEXT_SSA
        "ttml", "xml", "dfxp" -> MimeTypes.APPLICATION_TTML
        else -> null
    }

    private fun sniffMimeFromHeader(context: Context, uri: Uri): String? {
        return runCatching {
            val stream = if (uri.scheme == null || uri.scheme.equals("file", ignoreCase = true)) {
                uri.path?.let { File(it) }?.takeIf { it.isFile }?.inputStream()
            } else {
                context.contentResolver.openInputStream(uri)
            }
            val sample = stream?.use { input ->
                val buf = ByteArray(2048)
                val read = input.read(buf)
                if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
            }.orEmpty().trimStart('\uFEFF')

            when {
                sample.startsWith("WEBVTT", ignoreCase = true) -> MimeTypes.TEXT_VTT
                sample.contains("[Script Info]", ignoreCase = true) ||
                    sample.contains("[V4+ Styles]", ignoreCase = true) ||
                    sample.contains("\nDialogue:", ignoreCase = true) -> MimeTypes.TEXT_SSA
                sample.contains("<tt", ignoreCase = true) -> MimeTypes.APPLICATION_TTML
                sample.contains("-->") -> MimeTypes.APPLICATION_SUBRIP
                else -> null
            }
        }.getOrNull()
    }
}
