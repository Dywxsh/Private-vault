package com.example.privatevault.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import com.example.privatevault.data.ComicPages
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One page extracted from the CBZ into the app's private temporary cache. */
@Stable
class CbzPageInfo(val name: String, val file: File, width: Int, height: Int, animated: Boolean) {
    var animated by mutableStateOf(animated)
        private set
    var width by mutableIntStateOf(width)
        private set
    var height by mutableIntStateOf(height)
        private set
    var extracted by mutableStateOf(false)
        private set
    internal val decodeLock = Mutex()

    val ratio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 0.7f

    internal fun invalidate() { extracted = false }

    internal fun markExtracted(width: Int, height: Int) {
        if (file.extension == "webp") {
            val header = ByteArray(30)
            file.inputStream().use {
                if (it.read(header) == header.size && String(header, 12, 4, Charsets.US_ASCII) == "VP8X") {
                    animated = (header[20].toInt() and 2) != 0
                    fun dimension(pos: Int) = 1 + (header[pos].toInt() and 255) +
                        ((header[pos+1].toInt() and 255) shl 8) + ((header[pos+2].toInt() and 255) shl 16)
                    this.width = dimension(24)
                    this.height = dimension(27)
                    extracted = true
                    return
                }
                animated = false
            }
        }
        this.width = width
        this.height = height
        extracted = true
    }
}

internal class CbzBook(val dir: File, val pages: List<CbzPageInfo>, private val archive: ComicSource) : java.io.Closeable {
    // Queue only one extraction at a time. Visible requests can enter between warm-up pages.
    private val extractionLock = Mutex()
    private var users = 1
    @Synchronized fun retainForExport(): ComicSource? {
        if (users == 0) return null
        users++
        return archive
    }

    @Synchronized fun releaseSource() {
        if (--users == 0) archive.close()
    }

    private val posters = object : android.util.LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val posterQueue = Dispatchers.IO.limitedParallelism(2)

    suspend fun poster(index: Int): Bitmap? = withContext(posterQueue) {
        val page = pages[index]
        posters.get(page.name)?.let { return@withContext it }
        if (!ensureExtracted(page)) return@withContext null
        val edge = maxOf(page.width, page.height)
        val sample = (edge / 300).coerceAtLeast(1)
        val image = if (page.animated && android.os.Build.VERSION.SDK_INT >= 28) {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(page.file)) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 300).coerceAtLeast(1))
            }
        } else BitmapFactory.decodeFile(page.file.path, BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit(sample)
            inPreferredConfig = Bitmap.Config.RGB_565
        })
        image?.also { posters.put(page.name, it) }
    }

    override fun close() { posters.evictAll(); releaseSource() }
    suspend fun ensureExtracted(page: CbzPageInfo, refresh: Boolean = false, allowRecovery: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        extractionLock.withLock {
            if (!refresh && page.extracted && page.file.isFile) return@withLock true
            page.invalidate()
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cache komik tidak tersedia")
            val temp = File(dir, ".${page.file.name}.tmp")
            try {
                archive.extractPage(page.name, temp, allowRecovery = allowRecovery) {
                    coroutineContext.ensureActive()
                }
                if (!temp.renameTo(page.file)) throw IOException("Tidak dapat menyiapkan halaman komik")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(page.file.absolutePath, bounds)
                page.markExtracted(bounds.outWidth, bounds.outHeight)
                true
            } finally {
                temp.delete()
            }
        }
    }
}

internal fun prepareCbzBook(ctx: Context, source: File): CbzBook =
    prepareCbzBook(ctx, LocalZip(ZipFile(source)))

internal fun prepareCbzBook(ctx: Context, archive: ComicSource): CbzBook {
    val root = File(ctx.cacheDir, "cbz_pages")
    val expiry = System.currentTimeMillis() - 30 * 60 * 1000L
    root.listFiles()?.forEach { if (it.lastModified() < expiry) it.deleteRecursively() }
    val dir = File(root, "b" + System.nanoTime())
    try {
        require(dir.mkdirs())
        val names = archive.names
        val pages = names.mapIndexed { index, name ->
            val ext = name.substringAfterLast('.', "bin").lowercase()
                .filter { it.isLetterOrDigit() }.take(5).ifEmpty { "bin" }
            CbzPageInfo(
                name,
                File(dir, String.format(java.util.Locale.US, "%05d.%s", index, ext)),
                0,
                0,
                ext == "gif" || ext == "webp"
            )
        }
        return CbzBook(dir, pages, archive)
    } catch (error: Throwable) {
        archive.close()
        dir.deleteRecursively()
        throw error
    }
}

// A forward stream over one portion of a seekable file. Export and reading may
// interleave, so positioning and reading are always one operation.
private class ComicSlice(
    private val channel: java.nio.channels.SeekableByteChannel,
    private var position: Long,
    private val end: Long
) : java.io.InputStream() {
    private val single = ByteArray(1)
    override fun read(): Int = if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 255
    override fun read(bytes: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        if (position >= end) return -1
        val n = minOf(count.toLong(), end - position).toInt()
        val read = synchronized(channel) {
            try {
                channel.position(position)
                channel.read(ByteBuffer.wrap(bytes, offset, n))
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: RuntimeException) {
                throw IOException("Cannot seek to comic page", error)
            }
        }
        if (read <= 0) throw java.io.EOFException()
        position += read
        return read
    }
}

internal interface ComicSource : java.io.Closeable {
    val names: List<String>
    fun size(name: String): Long
    fun open(name: String): java.io.InputStream
}

private class LocalZip(private val zip: ZipFile) : ComicSource {
    override val names by lazy { ComicPages.pages(zip).distinct() }
    override fun size(name: String) = requireNotNull(zip.getEntry(name)).size
    override fun open(name: String) = zip.getInputStream(requireNotNull(zip.getEntry(name)))
    override fun close() = zip.close()
}

// A failed seek can occur after indexing has already succeeded. Retry the
// whole page, never splice bytes from two readers into one cached image.
internal fun ComicSource.extractPage(name: String, temp: File, allowRecovery: Boolean = true,
                                     checkActive: () -> Unit = {}) {
    val size = size(name)
    require(size in 1L..67108864L)
    val buffer = ByteArray(65536)
    // Disk write errors (e.g. low space) must not trigger a full archive copy.
    var reading = false
    fun attempt() {
        var remaining = size
        temp.outputStream().use { output ->
            reading = true
            open(name).use { input ->
                while (true) {
                    checkActive()
                    reading = true
                    val count = input.read(buffer)
                    if (count < 0) break
                    remaining -= count
                    if (count == 0 || remaining < 0) throw IOException("Ukuran halaman tidak sesuai")
                    reading = false
                    output.write(buffer, 0, count)
                }
                if (remaining != 0L) throw IOException("Halaman komik tidak lengkap")
                reading = false
            }
        }
    }
    try {
        attempt()
    } catch (error: IOException) {
        checkActive()
        if (!reading || !allowRecovery || this !is IndexedComic || !recover(temp.parentFile!!, checkActive)) throw error
        attempt()
    }
}

// Read the central directory once. Streaming ZIP writers can omit sizes
// from local headers, including for STORED entries. ZipInputStream rejects
// those archives even though ZipFile and the central directory can read them.
internal class IndexedComic @JvmOverloads constructor(
    private val channel: java.nio.channels.SeekableByteChannel,
    private val reopen: (() -> InputStream)? = null
) : ComicSource {
    private data class Location(val offset: Long, val length: Long, val compressed: Long,
                                val method: Int, val checksum: Long)
    @Volatile private var compatible: ZipFile? = null
    private var closed = false
    private val pages = HashMap<String, Location>()
    private val directory: Long
    override val names: List<String>

    private fun ByteBuffer.u16(i: Int) = getShort(i).toInt() and 65535
    private fun ByteBuffer.u32(i: Int) = getInt(i).toLong() and 0xffffffffL

    private fun block(offset: Long, length: Int): java.nio.ByteBuffer {
        val bytes = ByteArray(length)
        java.io.DataInputStream(ComicSlice(channel, offset, offset + length)).readFully(bytes)
        return java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    }

    init {
        // Tink selects the stored key on the first read, before size() is available.
        block(0, 1)
        val length = channel.size()
        require(length in 22L..0xffffffffL)
        val tailSize = minOf(length, 65535L + 22).toInt()
        val tail = block(length - tailSize, tailSize)
        val end = (tailSize - 22 downTo 0).first {
            tail.getInt(it) == 0x06054b50 && it + 22 + tail.u16(it + 20) == tailSize
        }
        val count = tail.u16(end + 10)
        require(tail.getInt(end + 4) == 0 && count == tail.u16(end + 8) && count < 65535)
        val bytes = tail.u32(end + 12)
        directory = tail.u32(end + 16)
        require(bytes in 1..8_388_608L && directory + bytes == length - tailSize + end)
        val index = block(directory, bytes.toInt())
        var pos = 0
        repeat(count) {
            require(index.getInt(pos) == 0x02014b50 && index.u16(pos + 34) == 0)
            val nameLength = index.u16(pos + 28)
            val next = pos + 46 + nameLength + index.u16(pos + 30) + index.u16(pos + 32)
            require(next <= index.limit())
            val name = String(index.array(), pos + 46, nameLength, Charsets.UTF_8)
            if (ComicPages.isPage(java.util.zip.ZipEntry(name))) {
                val offset = index.u32(pos + 42)
                require(offset + 30 <= directory && index.u32(pos + 20) <= directory - offset)
                require(index.u16(pos + 8) and 1 == 0 && index.u16(pos + 10) in listOf(0, 8))
                require(name !in pages && '\uFFFD' !in name)
                pages[name] = Location(offset, index.u32(pos + 24), index.u32(pos + 20),
                    index.u16(pos + 10), index.u32(pos + 16))
            }
            pos = next
        }
        require(pos == index.limit() && pages.isNotEmpty())
        names = pages.keys.sortedWith(com.example.privatevault.data.NaturalSort.ORDER)
    }

    override fun size(name: String) = pages.getValue(name).length
    override fun open(name: String): InputStream {
        val entry = pages.getValue(name)
        require(entry.length in 1L..67108864L)
        val stream = compatible?.let { zip ->
            val item = zip.getEntry(name) ?: throw ZipException("Missing page")
            if (item.size != entry.length || item.crc != entry.checksum) throw ZipException("Changed page")
            zip.getInputStream(item)
        } ?: openIndexed(name, entry)
        return CheckedPage(stream, entry.length, entry.checksum)
    }

    private fun openIndexed(name: String, entry: Location): InputStream {
        val header = block(entry.offset, 30)
        val nameSize = header.u16(26)
        val start = entry.offset + 30 + nameSize + header.u16(28)
        if (header.getInt(0) != 0x04034b50 || header.u16(6) and 1 != 0 ||
            header.u16(8) != entry.method || start + entry.compressed > directory ||
            String(block(entry.offset + 30, nameSize).array(), Charsets.UTF_8) != name)
            throw ZipException("Invalid local page header")
        val data = ComicSlice(channel, start, start + entry.compressed)
        if (entry.method == ZipEntry.STORED) {
            if (entry.compressed != entry.length) throw ZipException("Invalid stored page size")
            return data
        }
        // ZIP uses raw DEFLATE. The bounded slice ends before the descriptor
        // or next local header. Release the caller-owned native inflater.
        val inflater = Inflater(true)
        return object : InflaterInputStream(data, inflater, 32768) {
            override fun close() {
                try { super.close() } finally { inflater.end() }
            }
        }
    }

    // Only a visible page may trigger the slower sequential decrypt. Keep
    // the temporary archive private and unlink it as soon as ZipFile opens.
    @Synchronized fun recover(dir: File, checkActive: () -> Unit): Boolean {
        val input = reopen ?: return false
        if (compatible != null || closed) return false
        val temp = File.createTempFile("reader-", ".cbz", dir)
        try {
            input().use { source ->
                temp.outputStream().use { out ->
                    val bytes = ByteArray(65536)
                    while (true) {
                        checkActive()
                        val n = source.read(bytes)
                        if (n < 0) break
                        out.write(bytes, 0, n)
                    }
                }
            }
            checkActive()
            compatible = ZipFile(temp, ZipFile.OPEN_READ or ZipFile.OPEN_DELETE)
            return true
        } finally { temp.delete() }
    }

    @Synchronized override fun close() {
        closed = true
        try { compatible?.close() } finally { channel.close() }
    }
}

private class CheckedPage(private val source: InputStream, private var remaining: Long,
                          private val expected: Long) : InputStream() {
    private val crc = CRC32()
    private val one = ByteArray(1)
    override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
    override fun read(bytes: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        val n = source.read(bytes, offset, count)
        if (n < 0) {
            if (remaining != 0L || crc.value != expected) throw ZipException("Incomplete or corrupt page")
        } else {
            remaining -= n
            if (remaining < 0L) throw ZipException("Oversized page")
            crc.update(bytes, offset, n)
        }
        return n
    }
    override fun close() = source.close()
}

// Highest priority is the visible page, then its successor, then the
// earliest unprepared page. A jump never queues all intervening pages.
internal class ComicQueue(count: Int) {
    private val pending = BooleanArray(count) { true }
    private var cursor = 0
    fun next(focus: Int): Int? {
        while (cursor < pending.size && !pending[cursor]) cursor++
        if (cursor == pending.size) return null
        val index = when {
            pending.getOrNull(focus) == true -> focus
            pending.getOrNull(focus + 1) == true -> focus + 1
            else -> cursor
        }
        pending[index] = false
        return index
    }
}
