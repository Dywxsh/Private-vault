package com.example.privatevault

import com.example.privatevault.data.BackupCrypto
import com.example.privatevault.data.BackupPasswordPolicy
import com.example.privatevault.data.PinPolicy
import com.example.privatevault.data.PrivateMetadata
import com.example.privatevault.ui.PendingSelection
import com.example.privatevault.ui.SessionTimeout
import com.example.privatevault.data.ViewerCache
import com.example.privatevault.ui.tr
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class SecurityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun preUpgradePinStaysFourUntilChanged() {
        assertEquals(4, PinPolicy.digits(hasPin = true, saved = null))
        assertEquals(4, PinPolicy.digits(hasPin = true, saved = 4))
        assertEquals(6, PinPolicy.digits(hasPin = false, saved = null))
        assertEquals(6, PinPolicy.digits(hasPin = true, saved = 6))
        assertTrue(PinPolicy.acceptsInput("0042", 4))
        assertFalse(PinPolicy.validNew("0042"))
        assertTrue(PinPolicy.validNew("001234"))
        for (invalid in listOf("12345", "1234567", "12 345", "11111a", "１２３４５６")) {
            assertFalse(PinPolicy.validNew(invalid))
        }
    }

    @Test fun newBackupsRequireTwelveCharacters() {
        assertFalse(BackupPasswordPolicy.acceptsNew("           "))
        assertFalse(BackupPasswordPolicy.acceptsNew(" ".repeat(12)))
        assertFalse(BackupPasswordPolicy.acceptsNew("abcdefghi🙂🙂"))
        assertTrue(BackupPasswordPolicy.acceptsNew("abcdefghi🙂🙂🙂"))
        assertTrue(BackupPasswordPolicy.acceptsNew(java.nio.CharBuffer.wrap("123456789012".toCharArray())))
    }

    @Test fun oldShortPasswordStillRestoresAcrossChunks() {
        val password = "123456"
        assertFalse(BackupPasswordPolicy.acceptsNew(password))
        val data = ByteArray(BackupCrypto.CHUNK + 1) { it.toByte() }
        val archive = ByteArrayOutputStream()
        BackupCrypto.Writer(archive, password.toCharArray()).apply { write(data); finish() }
        val reader = BackupCrypto.Reader(archive.toByteArray().inputStream(), password.toCharArray())
        assertArrayEquals(data, reader.use { it.readBytes() })
    }

    @Test fun retiredCacheDoesNotTouchActiveReaderOrTransfers() {
        val cache = temp.newFolder("cache")
        val keep = listOf("updates/app.apk", "sealed-share/sample.dhikabak", "unrelated/data")
        fun write(name: String) = File(cache, name).apply { requireNotNull(parentFile).mkdirs(); writeText(name) }
        keep.forEach { write(it) }
        listOf("cbz_pages/b1/001.jpg", "vault-work/staging", "view/movie", "preview/pic", "expired-viewer-old/data").forEach { write(it) }
        val stale = ViewerCache.detach(cache)
        assertEquals(5, stale.size)
        val active = write("cbz_pages/b1/001.jpg")
        ViewerCache.remove(stale)
        assertTrue(active.isFile)
        assertTrue(stale.none { it.exists() })
        keep.forEach { assertEquals(it, File(cache, it).readText()) }
    }

    @Test fun cleanupRetriesInterruptedWorkWithoutFollowingLinks() {
        val cache = temp.newFolder("cache")
        val viewer = File(cache, "view").apply { mkdirs() }
        val other = temp.newFolder("other")
        val userFile = File(other, "original").apply { writeText("test") }
        Files.createSymbolicLink(File(viewer, "link").toPath(), other.toPath())
        ViewerCache.detach(cache)
        ViewerCache.remove(ViewerCache.detach(cache))
        assertEquals("test", userFile.readText())
        assertTrue(cache.listFiles()!!.isEmpty())
    }

    @Test fun securityLabelsAreTranslated() {
        for (language in listOf("en", "es", "de", "zh", "ja")) {
            for (label in listOf("PIN baru (6 digit)", "Buat PIN baru (6 digit)",
                "Pilih PIN 6 digit untuk melindungi file", "Password minimal 12 karakter",
                "Biometrik kuat tidak tersedia", "Buka Astra Vault dengan PIN atau biometrik",
                "Buka Astra Vault dengan PIN")) assertNotEquals(language, label, tr(label, language))
        }
    }
}

class SessionSecurityTest {
    @Test fun lockDeadlineIncludesExternalActivities() {
        for (delay in listOf(0L, 60_000L, 300_000L)) {
            val timer = SessionTimeout()
            assertFalse(timer.start(1, delay))
            timer.stop(1)
            if (delay > 0) {
                assertFalse(timer.elapsed(delay, delay))
                timer.stop(delay)
            }
            assertTrue(timer.elapsed(delay + 1, delay))
            assertTrue(timer.start(delay + 1, delay))
            assertFalse(timer.elapsed(delay + 2, delay))
            assertFalse(timer.start(delay + 3, delay))
        }
    }

    @Test fun shortVisitPreservesSessionAndClockRollbackLocks() {
        val timer = SessionTimeout()
        timer.stop(50)
        assertFalse(timer.start(51, 60_000))
        timer.stop(100)
        assertTrue(timer.start(99, 60_000))
    }

    @Test fun fileSelectionWaitsUntilResumeAndUnlockExactlyOnce() {
        val pending = PendingSelection<String>()
        val delivered = mutableListOf<String>()
        assertTrue(pending.begin({ fail() }) { delivered += it })
        pending.receive("first")
        pending.receive("duplicate")
        pending.drain(unlocked = true, resumed = false)
        pending.drain(unlocked = false, resumed = true)
        assertTrue(delivered.isEmpty())
        repeat(2) { pending.drain(unlocked = true, resumed = true) }
        pending.discard()
        assertEquals(listOf("first"), delivered)
    }

    @Test fun losingActivityReleasesPendingExportOnce() {
        val pending = PendingSelection<Int>()
        var cleanup = 0
        pending.begin({ cleanup++ }) { fail() }
        assertFalse(pending.begin({ cleanup++ }) { fail() })
        assertEquals(1, cleanup)
        pending.receive(1)
        repeat(2) { pending.discard() }
        pending.drain(true, true)
        assertEquals(2, cleanup)
    }

    @Test fun metadataCutoverRequiresCompleteReadback() {
        val source = mapOf("fav" to setOf("a/1.jpg", "b/2.jpg"), "cover" to "01.webp",
            "last" to 1000L, "schema" to 2, "move" to false, "tags" to emptySet<String>())
        assertTrue(PrivateMetadata.verified(source, source.toMap()))
        for (key in source.keys) assertFalse(PrivateMetadata.verified(source, source - key))
        assertFalse(PrivateMetadata.verified(source, source + ("move" to true)))
        assertFalse(PrivateMetadata.verified(source, source + ("fav" to setOf("b/2.jpg"))))
        assertFalse(PrivateMetadata.verified(source, source + ("stale" to "old")))
    }
}
