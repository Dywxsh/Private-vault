package com.example.privatevault

import com.example.privatevault.data.ComicPages
import com.example.privatevault.ui.CbzPageInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ReaderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun documentsUseReaderAndVideosKeepPlayer() {
        fun type(ext: String) = com.example.privatevault.data.VaultFile(java.io.File("File.$ext")).type
        for (suffix in listOf("CBZ", "zip", "Cbr", "PDF"))
            assertEquals(com.example.privatevault.data.MediaType.COMIC, type(suffix))
        for (suffix in listOf("mp4", "MOV", "mkv", "webm"))
            assertEquals(com.example.privatevault.data.MediaType.VIDEO, type(suffix))
        assertNull(type("exe"))
    }

    @Test fun comicPagesHaveNaturalOrderAndIgnoreMetadata() {
        val comic = folder.newFile("Sample.cbz")
        ZipOutputStream(comic.outputStream()).use { out ->
            listOf("10.webp", "2.gif", "__MACOSX/1.jpg", ".DS_Store", "cover.png", "1.JPG", "notes.txt").forEach {
                out.putNextEntry(ZipEntry(it))
                out.closeEntry()
            }
        }
        val pages = ZipFile(comic).use { ComicPages.pages(it) }
        assertEquals(listOf("1.JPG", "2.gif", "10.webp", "cover.png"), pages)
        assertEquals("cover.png", ComicPages.coverCandidates(pages).first())
    }

    @Test fun extendedWebpUsesAnimationFlagAndCanvasSize() {
        val file = folder.newFile("page.webp")
        val header = ByteArray(30)
        "RIFF".toByteArray().copyInto(header)
        "WEBPVP8X".toByteArray().copyInto(header, 8)
        header[16] = 10
        header[24] = 43
        header[25] = 1
        header[27] = 224.toByte()
        for (flags in listOf(16,18)) {
            header[20] = flags.toByte()
            file.writeBytes(header)
            val page = CbzPageInfo(file.name, file, 0, 0, true)
            page.markExtracted(-1, -1)
            assertEquals(flags == 18, page.animated)
            assertEquals(300, page.width)
            assertEquals(225, page.height)
        }
    }
}
