package com.example.privatevault

import com.example.privatevault.data.ComicPages
import com.example.privatevault.ui.CbzPageInfo
import com.example.privatevault.ui.tr
import com.example.privatevault.ui.uiLanguage
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ReaderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun pageQueuePrioritizesJumpsAndDoesNotRestart() {
        val queue = com.example.privatevault.ui.ComicQueue(7)
        assertEquals(0, queue.next(0))
        assertEquals(1, queue.next(0))
        assertEquals(5, queue.next(5))
        assertEquals(6, queue.next(5))
        assertEquals(listOf(2, 3, 4), generateSequence { queue.next(0) }.toList())
        assertNull(queue.next(2))
        assertNull(com.example.privatevault.ui.ComicQueue(0).next(0))
    }

    @Test fun readerIndexesWithoutLoadingAllPagesAndSupportsInterleavedExport() {
        val file = folder.newFile("random.cbz")
        val bytes = ByteArray(360000).also { java.util.Random(17).nextBytes(it) }
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.setComment("Reader test")
            for (name in listOf("10.png", "2.jpg", "__MACOSX/skip.jpg", "1.webp")) {
                val entry = ZipEntry(name)
                if (name == "2.jpg") {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.crc = java.util.zip.CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val channel = file.inputStream().channel
        var consumed = 0L
        val counted = object : java.nio.channels.SeekableByteChannel by channel {
            override fun read(buffer: java.nio.ByteBuffer): Int {
                val n = channel.read(buffer)
                consumed += n.coerceAtLeast(0)
                return n
            }
        }
        com.example.privatevault.ui.IndexedComic(counted).use { source ->
            assertEquals(listOf("1.webp", "2.jpg", "10.png"), source.names)
            assertTrue("Index should read only the tail and directory", consumed < 70000L)
            assertEquals(bytes.size.toLong(), source.size("1.webp"))
            source.open("1.webp").use { a ->
                source.open("2.jpg").use { b ->
                    assertEquals(bytes[0].toInt() and 255, a.read())
                    assertArrayEquals(bytes, b.readBytes())
                    assertArrayEquals(bytes.copyOfRange(1, bytes.size), a.readBytes())
                }
            }
            assertTrue(consumed < file.length())
        }
        assertFalse(channel.isOpen)
        assertTrue(file.isFile)
    }

    @Test fun encryptedComicCanReadLaterPagesAndReturnToFirst() {
        val file = folder.newFile("vault.cbz")
        val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = com.google.crypto.tink.subtle.AesGcmHkdfStreaming(key, "HmacSha256", 32, 4096, 0)
        val aad = file.name.toByteArray()
        val pages = List(5) { n -> ByteArray(85000).also { java.util.Random(n.toLong()).nextBytes(it) } }
        ZipOutputStream(cipher.newEncryptingStream(file.outputStream(), aad)).use { zip ->
            pages.forEachIndexed { n, page ->
                zip.putNextEntry(ZipEntry("$n.jpg"))
                zip.write(page)
                zip.closeEntry()
            }
        }
        cipher.newSeekableDecryptingChannel(file.inputStream().channel, aad).use { channel ->
            com.example.privatevault.ui.IndexedComic(channel).use { source ->
                for (n in listOf(0, 4, 2, 0)) {
                    assertArrayEquals(pages[n], source.open("$n.jpg").use { it.readBytes() })
                }
            }
        }
    }

    @Test fun cardSaturationRoundTripsAndOlderCardsKeepTheirColors() {
        fun read(write: (java.io.DataOutputStream) -> Unit): com.example.privatevault.ui.CardBackground {
            val buffer = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(buffer).use(write)
            return java.io.DataInputStream(buffer.toByteArray().inputStream()).use {
                com.example.privatevault.ui.readCardCrop(it)
            }
        }
        for (version in 1..3) {
            val old = read { out ->
                if (version >= 2) { out.writeUTF("astra-card-v$version"); out.writeFloat(.2f) }
                if (version >= 3) out.writeFloat(.4f)
                out.writeUTF("old")
                for (value in listOf(2f, .3f, .8f)) out.writeFloat(value)
            }
            assertEquals("old", old.uri)
            assertEquals(2f, old.zoom, 0f)
            assertEquals(1f, old.saturation, 0f)
        }
        for (amount in listOf(0f, 1f, 1.45f, 2f)) {
            val crop = com.example.privatevault.ui.CardBackground("astra-loop-v1", brightness = .15f,
                sharpness = .5f, saturation = amount)
            assertEquals(crop, read { com.example.privatevault.ui.writeCardCrop(it, crop) })
        }
    }

    @Test fun detailBoostsSoftEdgesWithoutPaintingOverAlphaOrFlatAreas() {
        fun grey(i: Int) = (255 shl 24) or (i * 0x010101)
        for (radius in 1..2) {
            val row = intArrayOf(0, grey(100), grey(100), grey(100), grey(130), grey(130), grey(130), 0)
            val before = row.copyOf()
            val result = IntArray(row.size)
            com.example.privatevault.ui.enhanceRow(row, row, row, result, radius)
            assertArrayEquals(before, row)
            assertEquals(0, result[0])
            assertEquals(0, result.last())
            assertEquals(grey(100), result[1])
            assertEquals(grey(130), result[6])
            assertTrue((result[3] and 255) in 76..99)
            assertTrue((result[4] and 255) in 131..154)
            val flat = IntArray(6) { grey(143) }
            com.example.privatevault.ui.enhanceRow(flat, flat, flat, result, radius)
            assertArrayEquals(flat, result.take(6).toIntArray())
        }
    }

    @Test fun liveFilterKeepsNeutralMidtonesAndAlphaAndAddsContrast() {
        val m = com.example.privatevault.ui.detailMatrix()
        for (row in 0..2) {
            val offset = row * 5
            fun grey(value: Float) = (m[offset] + m[offset + 1] + m[offset + 2]) * value + m[offset + 4]
            assertEquals(127.5f, grey(127.5f), .001f)
            assertTrue(grey(60f) < 55f && grey(190f) > 195f)
            assertEquals(0f, m[offset + 3], 0f)
        }
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), m.copyOfRange(15, 20), 0f)
    }

    @Test fun doubleTapNeedsTwoCloseTapsOnTheSameTarget() {
        fun second(ms: Long, distance: Float) =
            com.example.privatevault.ui.secondMediaTap(ms, distance, 10f, 40, 300)
        assertTrue(second(130, 10f))
        assertFalse(second(10, 10f))
        assertFalse(second(301, 10f))
        assertFalse(second(160, 120f))
    }

    @Test fun sortKeepsNaturalOrderAndDirectionAfterSaving() {
        val files = listOf("10.png", "1.png", "2.png").map { com.example.privatevault.data.VaultFile(folder.newFile(it)) }
        for (asc in listOf(true, false)) {
            val draft = com.example.privatevault.ui.SortSpec(com.example.privatevault.ui.SortField.NAME, asc)
            val order = com.example.privatevault.ui.SortSpec.decode(draft.encode())
            val names = com.example.privatevault.ui.sortFiles(files, order) { 0 }.map { it.name }
            val expected = listOf("1.png", "2.png", "10.png")
            assertEquals(if (asc) expected else expected.reversed(), names)
        }
    }

    @Test fun favoritesUseOnlySavedMediaInsideVault() {
        val root = folder.newFolder("vault").canonicalFile
        val album = java.io.File(root, "album").apply { mkdir() }
        val trash = java.io.File(root, ".trash").apply { mkdir() }
        val old = java.io.File(root, "old.jpg").apply { createNewFile(); setLastModified(1000L) }
        val recent = java.io.File(album, "new.mp4").apply { createNewFile(); setLastModified(3000L) }
        val deleted = java.io.File(trash, "trash.png").apply { createNewFile() }
        val outside = folder.newFile("outside.jpg")
        val unsupported = java.io.File(root, "text.txt").apply { createNewFile() }
        assertTrue(com.example.privatevault.data.favoriteMedia(root, emptySet()).isEmpty())
        val selected = setOf(old.path, recent.path, deleted.path, outside.path, unsupported.path, album.path, "${root.path}/missing.jpg")
        assertEquals(listOf(recent, old), com.example.privatevault.data.favoriteMedia(root, selected).map { it.file })
        assertTrue(old.delete())
        assertTrue(com.example.privatevault.data.favoriteMedia(root, setOf(old.path)).isEmpty())
    }

    @Test fun videoPlayerBelongsOnlyToTheSettledPage() {
        fun active(current: Int, settled: Int) = (0..5).filter {
            com.example.privatevault.ui.isVideoPageReady(it, current, settled)
        }
        assertEquals(listOf(0), active(0, 0))
        assertTrue(active(1, 0).isEmpty())
        assertTrue(active(3, 0).isEmpty())
        assertEquals(listOf(3), active(3, 3))
        assertTrue(active(2, 3).isEmpty())
        assertEquals(listOf(2), active(2, 2))
    }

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

class LanguageSwitchTest {
    @Test fun changingLanguageRefreshesLabelsAndPreservesUserText() {
        val original = uiLanguage
        val file = "Pantai 100% (2).webp"
        try {
            for ((language, expected) in mapOf(
                "en" to "Save page", "es" to "Guardar página", "de" to "Seite speichern",
                "zh" to "保存页面", "ja" to "ページを保存", "id" to "Simpan halaman"
            )) {
                uiLanguage = language
                assertEquals(expected, tr("Simpan halaman"))
                for (key in listOf("Atur latar kartu", "PIN salah, coba lagi", "Pilih folder",
                    "File backup rusak", "Mengirim", "Unduh APK", "Memulihkan file")) {
                    assertEquals("$language · $key", language == "id", key == tr(key))
                }
                val query = tr("Tidak ada file yang cocok dengan “%s”. Coba kata lain atau ubah filter jenis.")
                assertTrue(query.format(file).contains(file))
                assertTrue(tr("Hapus %d folder?").format(17).contains("17"))
            }
        } finally {
            uiLanguage = original
        }
    }
}
