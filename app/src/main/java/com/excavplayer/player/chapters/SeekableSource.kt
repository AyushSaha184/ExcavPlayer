package com.excavplayer.player.chapters

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets

/**
 * Random-access binary reader abstraction used by MKV and MP4 chapter parsers.
 */
interface SeekableSource : Closeable {
    val size: Long
    var position: Long

    fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int

    fun skip(bytes: Long) {
        if (bytes <= 0L) return
        position = (position + bytes).coerceAtMost(size)
    }

    fun remaining(): Long = (size - position).coerceAtLeast(0L)

    fun readFully(length: Int): ByteArray? {
        if (length < 0 || length > remaining()) return null
        if (length == 0) return ByteArray(0)
        val out = ByteArray(length)
        var total = 0
        while (total < length) {
            val read = read(out, total, length - total)
            if (read <= 0) return null
            total += read
        }
        return out
    }

    fun readByte(): Int? {
        val buf = ByteArray(1)
        return if (read(buf, 0, 1) == 1) buf[0].toInt() and 0xFF else null
    }

    fun readUInt16BE(): Int? {
        val buf = readFully(2) ?: return null
        return ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
    }

    fun readUInt32BE(): Long? {
        val buf = readFully(4) ?: return null
        return ((buf[0].toLong() and 0xFF) shl 24) or
            ((buf[1].toLong() and 0xFF) shl 16) or
            ((buf[2].toLong() and 0xFF) shl 8) or
            (buf[3].toLong() and 0xFF)
    }

    fun readUInt64BE(): Long? {
        val buf = readFully(8) ?: return null
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (buf[i].toLong() and 0xFF)
        }
        return value
    }

    fun readFourCc(): String? {
        val buf = readFully(4) ?: return null
        return String(buf, StandardCharsets.ISO_8859_1)
    }
}

class ByteArraySeekableSource(private val data: ByteArray) : SeekableSource {
    override val size: Long = data.size.toLong()
    override var position: Long = 0L

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (position >= size || length <= 0) return -1
        val toRead = minOf(length.toLong(), size - position).toInt()
        System.arraycopy(data, position.toInt(), buffer, offset, toRead)
        position += toRead
        return toRead
    }

    override fun close() = Unit
}

class FileChannelSeekableSource(
    private val channel: FileChannel,
    private val backingCloseables: List<Closeable> = emptyList()
) : SeekableSource {
    override val size: Long = channel.size()

    override var position: Long
        get() = channel.position()
        set(value) {
            channel.position(value.coerceIn(0L, size))
        }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length <= 0 || position >= size) return -1
        val byteBuffer = ByteBuffer.wrap(buffer, offset, length)
        return channel.read(byteBuffer)
    }

    override fun close() {
        runCatching { channel.close() }
        backingCloseables.forEach { runCatching { it.close() } }
    }
}

internal object SeekableSourceOpener {

    fun open(context: Context, uriString: String, localPath: String?): SeekableSource? {
        if (localPath != null) {
            val file = File(localPath)
            if (file.exists() && file.isFile && file.length() > 0L) {
                runCatching {
                    val fis = FileInputStream(file)
                    val channel = fis.channel
                    if (channel.size() > 0L) {
                        return FileChannelSeekableSource(channel, listOf(fis))
                    }
                    fis.close()
                }
            }
        }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val pfd: ParcelFileDescriptor = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")
        }.getOrNull() ?: return null

        return runCatching {
            val fis = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            val channel = fis.channel
            if (channel.size() > 0L) {
                FileChannelSeekableSource(channel, listOf(fis, pfd))
            } else {
                fis.close()
                null
            }
        }.getOrElse {
            runCatching { pfd.close() }
            null
        }
    }
}
