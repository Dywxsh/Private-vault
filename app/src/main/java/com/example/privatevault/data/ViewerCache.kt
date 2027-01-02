package com.example.privatevault.data

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

/** Only viewer scratch space. Never touch the vault, installer, or shared packages. */
internal object ViewerCache {
    private const val PREFIX = "expired-viewer-"
    private val folders = setOf("cbz_pages", "preview", "view", "vault-work")

    fun detach(cache: File): List<File> =
        cache.listFiles().orEmpty().mapNotNull { file ->
            when {
                file.name.startsWith(PREFIX) -> file // interrupted cleanup
                file.name in folders -> {
                    val retired = File(cache, PREFIX + UUID.randomUUID())
                    // A failed rename must never schedule deletion of a live path.
                    retired.takeIf { file.renameTo(it) }
                }
                else -> null
            }
        }

    fun remove(stale: List<File>) {
        for (dir in stale) {
            if (!dir.name.startsWith(PREFIX)) continue
            try {
                // walkFileTree does not follow symbolic links by default.
                Files.walkFileTree(dir.toPath(), object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        Files.deleteIfExists(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                        if (exc != null) throw exc
                        Files.deleteIfExists(dir)
                        return FileVisitResult.CONTINUE
                    }
                })
            } catch (_: IOException) {
                // The next process startup retries any surviving retired directories.
            }
        }
    }
}
