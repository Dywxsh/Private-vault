package com.example.privatevault.data

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AeadKeyTemplates
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import com.google.crypto.tink.streamingaead.StreamingAeadKeyTemplates
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

class VaultTreeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root by lazy { tmp.newFolder("vault").canonicalFile }
    private val trash by lazy { File(root, ".trash").apply { mkdirs() } }
    private val cipher by lazy {
        StreamingAeadConfig.register()
        KeysetHandle.generateNew(StreamingAeadKeyTemplates.AES256_GCM_HKDF_4KB)
            .getPrimitive(StreamingAead::class.java)
    }

    private class Index : NameStore {
        val rows = mutableMapOf<String, NameRecord>()
        var full = false
        override fun load() = rows.toMap()
        override fun write(records: Map<String, NameRecord>) {
            if (full) throw IOException("full")
            rows.putAll(records)
        }
        override fun remove(slots: Collection<String>) { slots.forEach { rows.remove(it) } }
    }
    private val index = Index()
    private fun reopen() = VaultTree(root, index).apply {
        trash
        prepare { it.substringAfter('_') }
    }

    @Test fun sealedNamesAreBoundToTheirPhysicalSlot() {
        AeadConfig.register()
        val codec = NameCodec(KeysetHandle.generateNew(AeadKeyTemplates.AES256_GCM).getPrimitive(Aead::class.java))
        val record = NameRecord("私人照片-👍.jpg", "first.jpg", false)
        val bytes = codec.encode("root/id", record)
        assertFalse(String(bytes).contains("first.jpg"))
        assertEquals(record, codec.decode("root/id", bytes))
        assertTrue(runCatching { codec.decode("trash/id", bytes) }.isFailure)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertTrue(runCatching { codec.decode("root/id", bytes) }.isFailure)
    }

    @Test fun interruptionAtEveryRenameRecoversExactlyOneCopyAndTheOriginalThumbnail() {
        for (at in 1..5) for (after in listOf(false, true)) {
            val parent = tmp.newFolder("case-$at-$after")
            val album = File(parent, "Pribadi").apply { mkdir() }
            val photo = File(album, "gambar.jpg").apply { writeText("original") }
            val inode = Files.getAttribute(photo.toPath(), "unix:ino")
            val stamp = photo.lastModified()
            File(album, ".thumbs").apply { mkdir() }.resolve("gambar.jpg.jpg").writeText("preview")
            File(parent, "cerita.cbz").writeText("book")
            File(parent, ".trash").apply { mkdir() }.resolve("765_foto.png").writeText("trash")
            val saved = Index()
            var n = 0
            val bad = VaultTree(parent, saved) { from, to ->
                n++
                if (at == n && !after) throw IOException()
                Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE)
                if (at == n && after) throw IOException()
            }
            assertThrows(IOException::class.java) { bad.prepare { "foto.png" } }
            repeat(2) {
                val tree = VaultTree(parent, saved).apply { prepare { "foto.png" } }
                val item = tree.find(photo)!!
                assertEquals(inode, Files.getAttribute(item.disk.toPath(), "unix:ino"))
                assertEquals(stamp, item.lastModified())
                assertEquals("original", item.disk.readText())
                assertEquals("preview", File(item.disk.parentFile, ".thumbs/" + item.disk.name + ".jpg").readText())
                assertEquals(2, tree.children(parent).size)
                assertEquals("book", tree.find(File(parent, "cerita.cbz"))!!.disk.readText())
                assertEquals("foto.png", tree.children(File(parent, ".trash")).single().mediaAad)
                assertEquals(4, saved.rows.size)
                assertFalse(parent.walk().any { it.name.contains("gambar") || it.name.contains("Pribadi") })
            }
        }
    }

    @Test fun unreadableIndexAndWriteFailureNeverReplaceAnOriginal() {
        val file = File(root, "asli.jpg").apply { writeText("data") }
        index.full = true
        assertThrows(IOException::class.java) { reopen() }
        assertEquals("data", file.readText())
        index.full = false
        val tree = reopen()
        val original = tree.find(file)!!
        index.full = true
        assertThrows(IOException::class.java) { tree.relocate(original, trash, "1_asli.jpg") }
        assertThrows(IOException::class.java) { tree.create(root, file.name) { it.writeText("incomplete") } }
        assertEquals(1, tree.children(root).size)
        assertEquals("data", original.disk.readText())
        index.rows.clear()
        assertThrows(IllegalStateException::class.java) { reopen() }
        assertEquals("data", original.disk.readText())
    }

    @Test fun sequentialAndSeekableMediaSurviveUpgradeTrashAndNameCollision() {
        val bytes = ByteArray(512 * 1024 + 311) { (it * 19).toByte() }
        val file = File(root, "Buku 🌙.cbz")
        cipher.newEncryptingStream(file.outputStream(), file.name.toByteArray()).use { it.write(bytes) }
        val tree = reopen()
        val book = tree.find(file)!!
        val removed = tree.relocate(book, trash, "123_" + book.name)
        val other = tree.create(root, file.name) { stage ->
            cipher.newEncryptingStream(stage.outputStream(), stage.name.toByteArray()).use { it.write(42) }
        }
        val restored = tree.relocate(removed, root, file.name)
        assertEquals("Buku 🌙 (1).cbz", restored.name)
        val reread = reopen()
        listOf(reread.find(restored)!!, restored).forEach { entry ->
            assertArrayEquals(bytes, cipher.openVaultStream(entry).use { it.readBytes() })
            cipher.openVaultChannel(entry).use { channel ->
                for (pos in listOf(bytes.size - 32, 4040, 0, 204800)) {
                    channel.position(pos.toLong())
                    val buffer = ByteBuffer.allocate(32)
                    while (buffer.hasRemaining()) check(channel.read(buffer) > 0)
                    assertArrayEquals(bytes.copyOfRange(pos, pos + 32), buffer.array())
                }
            }
        }
        assertEquals(42, cipher.openVaultStream(reread.find(other)!!).use { it.read() })
    }

    @Test fun logicalPathsAndFavoritesSurviveFolderUpgradeAndRename() {
        val old = File(root, "Liburan").apply { mkdir() }
        val path = File(old, "asal.webp").apply { writeText("one") }
        val tree = reopen()
        val file = tree.find(path)!!
        assertEquals(old, file.parentFile)
        assertEquals(3L, file.length())
        assertEquals("Liburan/asal.webp", file.relativeTo(root).path)
        assertEquals(file, favoriteMedia(root, setOf(path.path), tree::find).single().file)
        val album = tree.rename(tree.find(old)!!, "Baru")
        assertFalse(tree.delete(album))
        assertNull(tree.find(path))
        val next = File(album, path.name)
        assertEquals("one", reopen().find(next)!!.disk.readText())
        assertTrue(tree.delete(tree.find(next)!!))
        assertTrue(tree.delete(album))
        assertTrue(reopen().children(root).isEmpty())
    }

    @Test fun inboxPublishesAllFilesTogetherAndRejectsMissingRecords() {
        val tree = reopen()
        val stage = tmp.newFolder("incoming")
        val id = ".av2-" + java.util.UUID.randomUUID()
        File(stage, id).writeText("ok")
        assertThrows(IllegalStateException::class.java) { tree.accept(stage, "Inbox", emptyMap()) }
        assertTrue(tree.children(root).isEmpty())
        tree.accept(stage, "Inbox", mapOf(id to "movie.mp4"))
        val read = reopen().find(File(root, "Inbox/movie.mp4"))!!
        assertEquals(id, read.mediaAad)
        assertEquals("ok", read.disk.readText())
    }

    @Test fun rejectTraversalAndSymbolicLinksWithoutFollowingThem() {
        val tree = reopen()
        for (name in listOf("", "..", ".", "/hidden", "../lost.mp4", "a/b", "a\u0000b")) {
            assertThrows(IllegalArgumentException::class.java) { tree.folder(name) }
            assertThrows(IllegalArgumentException::class.java) { tree.create(root, name) { fail() } }
        }
        val outside = tmp.newFile("outside").apply { writeText("keep") }
        Files.createSymbolicLink(File(root, "photo.jpg").toPath(), outside.toPath())
        assertThrows(IllegalStateException::class.java) { reopen() }
        assertEquals("keep", outside.readText())
    }

    @Test fun pendingTrashAndRestoreMovesRecoverFromEitherDirectory() {
        for (after in listOf(false, true)) {
            val dir = tmp.newFolder("relocate-$after")
            val bin = File(dir, ".trash").apply { mkdir() }
            val saved = Index()
            fun scan(fail: Boolean) = VaultTree(dir, saved) { old, new ->
                if (fail && !after) throw IOException()
                Files.move(old.toPath(), new.toPath(), ATOMIC_MOVE)
                if (fail && after) throw IOException()
            }.apply { prepare { null } }
            val created = scan(false).create(dir, "video.mp4") { it.writeText("sample") }
            val interrupted = scan(true)
            val removed = File(bin, "1_video.mp4")
            assertThrows(IOException::class.java) {
                interrupted.relocate(interrupted.find(created)!!, bin, removed.name)
            }
            var tree = scan(false)
            val item = if (after) tree.find(removed)!! else tree.find(created)!!
            assertEquals("sample", item.disk.readText())
            assertEquals(1, saved.rows.size)
            if (!after) tree.relocate(item, bin, removed.name)
            tree = scan(true)
            assertThrows(IOException::class.java) { tree.relocate(tree.find(removed)!!, dir, created.name) }
            tree = scan(false)
            val result = if (after) tree.find(created)!! else tree.find(removed)!!
            assertEquals(created.disk.name, result.disk.name)
            assertEquals("sample", result.disk.readText())
            assertEquals(1, saved.rows.size)
        }
    }

    @Test fun partialImportNeverReplacesACommittedFileOrReusesAnActiveReservation() {
        val tree = reopen()
        val first = tree.create(root, "sama.jpg") { pending ->
            tree.create(root, "sama.jpg") { it.writeText("second") }
            pending.writeText("first")
        }
        assertThrows(IOException::class.java) {
            tree.create(root, "sama.jpg") { it.writeText("incomplete"); throw IOException() }
        }
        val read = reopen()
        assertEquals("first", read.find(first)!!.disk.readText())
        assertEquals("second", read.find(File(root, "sama (1).jpg"))!!.disk.readText())
        assertEquals(2, read.children(root).size)
        assertEquals(2, index.rows.size)
        assertFalse(root.walk().any { it.name.contains("sama") })
    }
}
