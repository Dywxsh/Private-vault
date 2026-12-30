package com.example.privatevault.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import com.example.privatevault.data.ComicPages
import java.io.File
import java.io.IOException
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
    internal val extractionLock = Mutex()
    internal val decodeLock = Mutex()

    val ratio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 0.7f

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

class CbzBook(val dir: File, val pages: List<CbzPageInfo>, private val archive: ZipFile) : java.io.Closeable {
    // A single indexed archive per reader. Export keeps its own independent handle.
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

    override fun close() { posters.evictAll(); archive.close() }
    suspend fun ensureExtracted(page: CbzPageInfo): Boolean = withContext(Dispatchers.IO) {
        page.extractionLock.withLock {
            if (page.extracted && page.file.isFile) return@withLock true
            val temp = File(dir, ".${page.file.name}.tmp")
            try {
                archive.let { zip ->
                    val entry = zip.getEntry(page.name) ?: return@withLock false
                    zip.getInputStream(entry).use { input ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(128 * 1024)
                            var remaining = entry.size
                            require(remaining in 1L..67108864L)
                            while (true) {
                                coroutineContext.ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                remaining -= count
                                if (remaining < 0) throw IOException("Ukuran halaman tidak sesuai")
                                output.write(buffer, 0, count)
                            }
                            if (remaining != 0L) throw IOException("Halaman komik tidak lengkap")
                        }
                    }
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

internal fun prepareCbzBook(ctx: Context, source: File): CbzBook {
    val root = File(ctx.cacheDir, "cbz_pages").apply { mkdirs() }
    val now = System.currentTimeMillis()
    root.listFiles()?.forEach { if (now - it.lastModified() > 30 * 60 * 1000L) it.deleteRecursively() }
    val dir = File(root, "b" + System.nanoTime()).apply { mkdirs() }
    val archive = ZipFile(source)
    try {
        val names = ComicPages.pages(archive)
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
