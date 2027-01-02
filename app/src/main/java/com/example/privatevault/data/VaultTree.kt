package com.example.privatevault.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID

internal data class NameRecord(val name: String, val mediaAad: String, val directory: Boolean) {
    init {
        require(validComponent(name))
        require(if (directory) mediaAad.isEmpty() && !name.startsWith('.') else validComponent(mediaAad))
    }
}

private fun validComponent(name: String) = name.isNotEmpty() && name != "." && name != ".." &&
    '/' !in name && '\u0000' !in name && name.toByteArray().size <= 65535

internal interface NameStore {
    fun load(): Map<String, NameRecord>
    /** Returns only after durable commit and successful read-back. */
    fun write(records: Map<String, NameRecord>)
    fun remove(slots: Collection<String>)
}

/** UI identity and metadata keys remain logical. Only the repository opens bytes,
 * always via disk. A logical path must never be used to construct a stream. */
internal class VaultNode(
    private val folder: File,
    val disk: File,
    val record: NameRecord
) : File(folder, record.name) {
    override fun getParentFile(): File = folder
    override fun exists() = disk.exists()
    override fun isFile() = disk.isFile
    override fun isDirectory() = disk.isDirectory
    override fun length() = disk.length()
    override fun lastModified() = disk.lastModified()
    override fun listFiles(): Array<File>? = if (isDirectory) disk.listFiles() else null
}

internal val File.diskFile: File get() = (this as? VaultNode)?.disk ?: this
internal val File.mediaAad: String get() = (this as? VaultNode)?.record?.mediaAad ?: name

/** One process-wide view of committed directory entries. The atomic rename is
 * the commit point. Before it the legacy path is authoritative, afterwards the
 * opaque path is. Never create an empty replacement for an unindexed object. */
internal class VaultTree(
    private val root: File,
    private val store: NameStore,
    private val move: (File, File) -> Unit = { old, new ->
        check(!new.exists())
        Files.move(old.toPath(), new.toPath(), ATOMIC_MOVE)
    }
) {
    private val trash = File(root, ".trash")
    private val entries = mutableMapOf<File, MutableMap<String, VaultNode>>()
    private val reservations = mutableSetOf<File>()

    private fun id() = ".av2-" + UUID.randomUUID()
    private fun slot(disk: File) = disk.parentFile!!.name + "/" + disk.name
    private fun register(node: VaultNode) {
        val children = entries.getOrPut(node.parentFile) { linkedMapOf() }
        check(node.name !in children)
        children[node.name] = node
    }

    @Synchronized fun prepare(trashName: (String) -> String?) {
        check(entries.isEmpty())
        val records = store.load()
        val live = mutableSetOf<String>()
        fun scan(folder: File) {
            val dir = folder.diskFile
            check(dir.isDirectory && !Files.isSymbolicLink(dir.toPath()))
            val children = dir.listFiles() ?: throw IOException("Vault directory unavailable")
            val planned = mutableMapOf<String, NameRecord>()
            val pending = mutableListOf<Pair<File, VaultNode>>()
            for (file in children) {
                if (file == trash || file.name in setOf(".nomedia", ".thumbs", ".writing")) continue
                if (folder == trash && file.name.endsWith(".thumb")) continue
                check(!Files.isSymbolicLink(file.toPath()))
                if (opaque.matches(file.name)) {
                    val record = checkNotNull(records[slot(file)]) { "Missing private name" }
                    check(record.directory == file.isDirectory && (!record.directory || folder == root))
                    register(VaultNode(folder, file, record))
                    live += slot(file)
                } else {
                    val directory = file.isDirectory
                    if (directory && (folder != root || file.name.startsWith('.'))) continue
                    if (!directory && (folder != trash && VaultFile(file).type == null || !file.isFile)) continue
                    val aad = when {
                        directory -> ""
                        folder == trash -> trashName(file.name) ?: file.name
                        else -> file.name
                    }
                    val record = NameRecord(file.name, aad, directory)
                    val target = File(dir, id())
                    planned[slot(target)] = record
                    pending += file to VaultNode(folder, target, record)
                }
            }
            // Batch the database work, but publish each entry independently.
            if (planned.isNotEmpty()) store.write(planned)
            for ((old, node) in pending) {
                check(entries[folder]?.containsKey(node.name) != true)
                move(old, node.disk)
                live += slot(node.disk)
                register(node)
            }
            val previewDir = if (folder == trash) trash else File(dir, ".thumbs")
            check(!Files.isSymbolicLink(previewDir.toPath()))
            val previews = if (folder == trash) children.mapTo(hashSetOf()) { it.name }
                else if (previewDir.isDirectory) checkNotNull(previewDir.list()).toSet() else emptySet()
            for (node in entries[folder].orEmpty().values) {
                if (node.record.directory) scan(node)
                else if (previews.isNotEmpty()) migratePreview(node, previewDir, previews)
            }
            // Only staging files without an atomic publish can remain on a cold start.
            val staging = File(dir, ".writing")
            if (!Files.isSymbolicLink(staging.toPath())) staging.listFiles()?.forEach {
                if (opaque.matches(it.name) && it.isFile) it.delete()
            }
        }
        scan(root)
        scan(trash)
        // Never prune records when a directory failed to enumerate.
        val stale = records.keys - live
        if (stale.isNotEmpty()) store.remove(stale)
    }

    private fun migratePreview(node: VaultNode, dir: File, previews: Set<String>) {
        val deleted = node.parentFile == trash
        val suffixes = if (deleted) listOf(".thumb") else listOf(".jpg", ".none", ".v3.none")
        for (suffix in suffixes) {
            if (node.name + suffix !in previews) continue
            val old = File(dir, node.name + suffix)
            check(!Files.isSymbolicLink(old.toPath()))
            val target = File(dir, node.disk.name + suffix)
            if (old.isFile && !target.exists()) move(old, target)
        }
    }

    @Synchronized fun children(folder: File): List<VaultNode> = entries[folder]?.values?.toList().orEmpty()
    @Synchronized fun find(path: File): VaultNode? = path.parentFile?.let { entries[it]?.get(path.name) }

    private fun requireFolder(folder: File) {
        check(folder == root || folder == trash ||
            (folder is VaultNode && find(folder) === folder && folder.record.directory))
        check(folder.isDirectory)
    }

    private fun unique(folder: File, name: String, directory: Boolean = false): String {
        require(validComponent(name))
        val dot = if (directory) -1 else name.lastIndexOf('.')
        val base = if (dot > 0) name.take(dot) else name
        val suffix = name.removePrefix(base)
        var next = name
        var n = 1
        while (entries[folder]?.containsKey(next) == true || File(folder, next) in reservations ||
            (folder == root && next in setOf(".trash", ".nomedia", ".thumbs", ".writing"))) {
            next = "$base (${n++})$suffix"
        }
        return next
    }

    @Synchronized fun folder(name: String, reuse: Boolean = false): VaultNode {
        if (reuse) entries[root]?.get(name)?.let { check(it.record.directory); return it }
        val node = VaultNode(root, File(root, id()), NameRecord(unique(root, name, true), "", true))
        store.write(mapOf(slot(node.disk) to node.record))
        check(node.disk.mkdir())
        register(node)
        return node
    }

    @Synchronized fun rename(folder: File, name: String): File {
        requireFolder(folder)
        check(folder is VaultNode && reservations.none { it.parentFile == folder })
        val renamed = VaultNode(root, folder.disk, NameRecord(unique(root, name, true), "", true))
        store.write(mapOf(slot(renamed.disk) to renamed.record))
        entries[root]!!.remove(folder.name)
        register(renamed)
        entries.remove(folder)?.values?.forEach { register(VaultNode(renamed, it.disk, it.record)) }
        return renamed
    }

    /** The staged file uses its final basename for AndroidX authentication. */
    fun create(folder: File, name: String, write: (File) -> Unit): VaultNode {
        val node = synchronized(this) {
            requireFolder(folder)
            val disk = File(folder.diskFile, id())
            VaultNode(folder, disk, NameRecord(unique(folder, name), disk.name, false)).also {
                reservations += it
            }
        }
        val stage = File(File(folder.diskFile, ".writing"), node.disk.name)
        try {
            check(!Files.isSymbolicLink(stage.parentFile!!.toPath()))
            stage.parentFile!!.mkdirs()
            write(stage)
            check(stage.isFile)
            synchronized(this) {
                requireFolder(folder)
                store.write(mapOf(slot(node.disk) to node.record))
                move(stage, node.disk)
                register(node)
            }
            return node
        } finally {
            stage.delete()
            synchronized(this) { reservations.remove(node) }
        }
    }

    /** Publish the entire received folder in one rename after all files arrive. */
    @Synchronized fun accept(stage: File, name: String, names: Map<String, String>): String {
        val folder = VaultNode(root, File(root, id()), NameRecord(unique(root, name, true), "", true))
        val files = checkNotNull(stage.listFiles())
        check(files.isNotEmpty() && files.size == names.size && names.values.distinct().size == files.size)
        val children = files.map {
            check(opaque.matches(it.name) && it.isFile && !Files.isSymbolicLink(it.toPath()))
            VaultNode(folder, File(folder.disk, it.name), NameRecord(names.getValue(it.name), it.name, false))
        }
        store.write((children + folder).associate { slot(it.disk) to it.record })
        move(stage, folder.disk)
        register(folder)
        children.forEach(::register)
        return folder.name
    }

    @Synchronized fun relocate(source: File, folder: File, name: String, beforeMove: (String) -> Unit = {}): VaultNode {
        requireFolder(folder)
        check(source is VaultNode && !source.record.directory && find(source) === source)
        check((folder == trash) != (source.parentFile == trash))
        val target = VaultNode(folder, File(folder.diskFile, source.disk.name),
            source.record.copy(name = unique(folder, name)))
        check(!target.disk.exists())
        store.write(mapOf(slot(target.disk) to target.record))
        beforeMove(target.name)
        move(source.disk, target.disk)
        entries[source.parentFile]!!.remove(source.name)
        register(target)
        // Keep the previous slot until the next full scan. A move interrupted
        // before or after the rename can then be resolved from either parent.
        return target
    }

    @Synchronized fun delete(file: File): Boolean {
        if (file !is VaultNode || find(file) !== file) return false
        if (file.record.directory) {
            if (!entries[file].isNullOrEmpty() || reservations.any { it.parentFile == file }) return false
            // Never recursively delete unknown files in a user's folder.
            val previews = File(file.disk, ".thumbs")
            if (Files.isSymbolicLink(previews.toPath())) return false
            previews.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            previews.delete()
            File(file.disk, ".writing").delete()
            File(file.disk, ".nomedia").delete()
        }
        if (!file.disk.delete()) return false
        entries[file.parentFile]!!.remove(file.name)
        entries.remove(file)
        // A stale row is harmless. A failed cleanup must not undo a completed deletion.
        try { store.remove(listOf(slot(file.disk))) } catch (_: Exception) { /* retry at startup */ }
        return true
    }

    companion object {
        private val opaque = Regex("""\.av2-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}""")
    }
}

// Both sequential exports and random-access readers authenticate with the
// basename used at encryption time, even after trash, restore or collision.
internal fun com.google.crypto.tink.StreamingAead.openVaultStream(node: VaultNode): java.io.InputStream {
    val raw = node.disk.inputStream()
    return try { newDecryptingStream(raw, node.mediaAad.toByteArray()) }
    catch (e: Exception) { raw.close(); throw e }
}

internal fun com.google.crypto.tink.StreamingAead.openVaultChannel(node: VaultNode): java.nio.channels.SeekableByteChannel {
    val raw = node.disk.inputStream().channel
    return try { newSeekableDecryptingChannel(raw, node.mediaAad.toByteArray()) }
    catch (e: Exception) { raw.close(); throw e }
}
