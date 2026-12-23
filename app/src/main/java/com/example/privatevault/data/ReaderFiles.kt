package com.example.privatevault.data

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Read RAR streams sequentially. Never extract a path supplied by the archive to disk. */
internal fun convertCbr(source: File, cache: File, firstOnly: Boolean = false,
                        checkCancelled: () -> Unit = {}): File {
    val output = File.createTempFile("reader-", ".cbz", cache)
    try {
        val reader = Archive.readNew()
        try {
            Archive.readSupportFormatRar(reader)
            Archive.readSupportFormatRar5(reader)
            Archive.readOpenFileName(reader, source.absolutePath.toByteArray(), 65536L)
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                zip.setLevel(0)
                val buffer = ByteBuffer.allocate(65536)
                var total = 0L
                var entries = 0
                var pages = 0
                while (true) {
                    checkCancelled()
                    val entry = Archive.readNextHeader(reader)
                    if (entry == 0L) break
                    require(++entries <= 4000 && !ArchiveEntry.isEncrypted(entry))
                    val name = (ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry))
                        ?.toString(Charsets.UTF_8)?.replace('\\', '/') ?: continue
                    if (ArchiveEntry.filetype(entry) != ArchiveEntry.AE_IFREG ||
                        name.startsWith('/') || ".." in name.split('/') || !ComicPages.isPage(ZipEntry(name))) continue
                    require(ArchiveEntry.size(entry) in 1L..67108864L)
                    zip.putNextEntry(ZipEntry(name))
                    var length = 0L
                    while (true) {
                        checkCancelled()
                        buffer.clear()
                        Archive.readData(reader, buffer)
                        val count = buffer.position()
                        if (count == 0) break
                        length += count
                        total += count
                        require(length <= 67108864L && total <= 1073741824L)
                        zip.write(buffer.array(), 0, count)
                    }
                    require(length == ArchiveEntry.size(entry))
                    zip.closeEntry()
                    pages++
                    if (firstOnly) break
                }
                require(pages > 0)
            }
        } finally { Archive.free(reader) }
        return output
    } catch (failure: Throwable) {
        output.delete()
        throw failure
    }
}

internal fun openPdf(file: File): PdfRenderer {
    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return try { PdfRenderer(fd) } catch (failure: Throwable) { fd.close(); throw failure }
}

internal fun PdfRenderer.pageBitmap(index: Int, edge: Int): Bitmap = openPage(index).use { page ->
    require(page.width > 0 && page.height > 0)
    val scale = edge.toFloat() / maxOf(page.width, page.height)
    Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE)
        page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    }
}
