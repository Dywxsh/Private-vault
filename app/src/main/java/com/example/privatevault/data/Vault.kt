package com.example.privatevault.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.core.content.edit
import androidx.exifinterface.media.ExifInterface
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipFile
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class MediaType { PHOTO, VIDEO, COMIC }

data class VaultFile(val file: File) {
    val name: String get() = file.name
    val type: MediaType? get() = when (file.extension.lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif" -> MediaType.PHOTO
        "mp4", "m4v", "mov", "webm", "mkv", "3gp" -> MediaType.VIDEO
        "cbz", "cbr", "zip", "pdf" -> MediaType.COMIC
        else -> null
    }
}

// Resolve only saved paths, including when a large backup is in progress.
internal fun favoriteMedia(root: File, paths: Set<String>, resolve: (File) -> File? = { it }): List<VaultFile> {
    if (paths.isEmpty()) return emptyList()
    return paths.asSequence().mapNotNull { resolve(File(it)) }.filter { file ->
        val parent = file.parentFile
        val inVault = parent == root || (parent != null && parent.parentFile == root && !parent.name.startsWith("."))
        inVault && file.isFile && runCatching { file.diskFile.canonicalFile == file.diskFile }.getOrDefault(false)
    }.map(::VaultFile).filter { it.type != null }
        .map { it to it.file.lastModified() }.sortedByDescending { it.second }.map { it.first }.toList()
}

/**
 * Semua file & thumbnail dienkripsi (AES-256-GCM via Jetpack Security, kunci di Android Keystore)
 * dan disimpan di filesDir/vault. Untuk dilihat, file didekripsi sementara ke cacheDir lalu dihapus.
 * Nama logis dipisahkan dari ID penyimpanan melalui indeks terenkripsi.
 */
class VaultRepository(private val ctx: Context) {
    private val root = File(ctx.filesDir, "vault").apply { mkdirs(); File(this, ".nomedia").createNewFile() }
    private val cache = File(ctx.cacheDir, "vault-work").apply { mkdirs() }
    private val viewer = File(ctx.cacheDir, "view").apply { mkdirs() }
    private val trashDir = File(root, ".trash").apply { mkdirs() }
    private val trashPrefs by lazy { PrivateMetadata.open(ctx, "vault_trash", master) }
    private val prefs by lazy { PrivateMetadata.open(ctx, "vault_meta", master) }

    private val tree by lazy {
        NameIndex.open(ctx, root) { key ->
            val fields = trashPrefs.getString(key, null)?.split("|", limit = 4)
            if (fields?.firstOrNull() == "v2")
                fields.getOrNull(2)?.let { String(Base64.decode(it, Base64.NO_WRAP)) }
            else fields?.getOrNull(1)
        }
    }

    internal fun prepareMetadata() {
        prefs
        trashPrefs
        tree
    }
    private val master by lazy { MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build() }
    private val labels by lazy {
        EncryptedSharedPreferences.create(ctx, "vault_labels", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }

    internal val duplicateIndex by lazy {
        EncryptedSharedPreferences.create(ctx, "duplicate_index_v1", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }

    // Sealed files receive a fresh random header on every write, including restores.
    internal fun indexKey(file: File): String {
        val header = ByteArray(32)
        java.io.DataInputStream(file.diskFile.inputStream()).use { it.readFully(header) }
        return android.util.Base64.encodeToString(header, 2) + ":" + file.length() + ":" + file.lastModified()
    }

    internal fun visualHash(bitmap: Bitmap): Long? {
        val small = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        val pixels = IntArray(72)
        small.getPixels(pixels,0,9,0,0,9,8)
        if (small !== bitmap) small.recycle()
        fun light(c: Int) = ((c shr 16) and 255)*3 + ((c shr 8) and 255)*6 + (c and 255)
        var bits = 0L
        for (y in 0..7) for (x in 0..7) {
            val i = y*9 + x
            bits = (bits shl 1) or if (light(pixels[i]) > light(pixels[i+1])) 1L else 0L
        }
        return bits.takeIf { java.lang.Long.bitCount(it) in 5..59 }
    }

    fun tagIndex() = labels.all.mapValues { (_, tags) -> (tags as? Set<*>)?.joinToString(" ").orEmpty() }

    fun tagCounts(files: List<VaultFile>): Map<String, Int> {
        val counts = sortedMapOf<String, Int>()
        for (item in files.distinctBy { it.file.absolutePath }) {
            for (tag in labels.getStringSet(item.file.absolutePath, emptySet()).orEmpty()) {
                counts[tag] = counts.getOrDefault(tag, 0) + 1
            }
        }
        return counts
    }

    fun tagFiles(files: List<VaultFile>, tags: Set<String>, removeTags: Boolean) {
        labels.edit {
            files.filter { it.file.isFile }.forEach {
                val path = it.file.absolutePath
                val old = labels.getStringSet(path, emptySet()).orEmpty()
                val updated = if (removeTags) old - tags else old + tags
                if (updated.isEmpty()) remove(path) else putStringSet(path, updated)
            }
        }
    }

    private fun relocateTags(from: File, to: File?) {
        val tags = labels.getStringSet(from.absolutePath, null) ?: return
        labels.edit {
            remove(from.absolutePath)
            if (to != null) putStringSet(to.absolutePath, tags)
        }
    }

    private val thumbMem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private fun enc(f: File): EncryptedFile {
        check(f !is VaultNode)
        return EncryptedFile.Builder(ctx, f, master, EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB).build()
    }

    private fun mediaInput(file: File): InputStream {
        check(file is VaultNode && !file.record.directory)
        return streaming.openVaultStream(file)
    }

    // Older thumbnails were sealed under their original basename. A regenerated
    // preview uses the opaque ID. Authenticate each read before decoding.
    private fun previewBytes(file: File, oldName: String): ByteArray = try {
        enc(file).openFileInput().use { it.readBytes() }
    } catch (e: IOException) {
        if (oldName == file.name) throw e
        file.inputStream().use { raw ->
            streaming.newDecryptingStream(raw, oldName.toByteArray()).use { it.readBytes() }
        }
    }

    internal fun shareInput(item: VaultFile): InputStream {
        val parent = item.file.parentFile ?: throw IOException()
        require(parent == root || (parent.parentFile == root && !parent.name.startsWith(".")))
        require(item.type != null && item.file.isFile)
        return mediaInput(item.file)
    }

    // EncryptedFile authenticates the basename. Move the whole directory, never rename a sealed file.
    private val inboxes = java.util.WeakHashMap<File, MutableMap<String, String>>()
    internal fun stageIncoming(): File =
        java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(), "dhika-inbox-").toFile()

    internal fun incomingOutput(stage: File, name: String): OutputStream {
        require(stage.parentFile == ctx.cacheDir && stage.name.startsWith("dhika-inbox-"))
        require(name == File(name).name && !name.startsWith(".") && VaultFile(File(name)).type != null)
        val names = synchronized(inboxes) { inboxes.getOrPut(stage) { mutableMapOf() } }
        val id = ".av2-" + java.util.UUID.randomUUID()
        var actual = name
        var n = 1
        while (actual in names.values) actual = "${File(name).nameWithoutExtension} (${n++}).${File(name).extension}"
        names[id] = actual
        return enc(File(stage, id)).openFileOutput()
    }

    internal fun acceptIncoming(stage: File): String {
        require(stage.parentFile == ctx.cacheDir && stage.name.startsWith("dhika-inbox-"))
        val names = synchronized(inboxes) { checkNotNull(inboxes.remove(stage)) }
        return tree.accept(stage, "Diterima " + System.currentTimeMillis(), names)
    }

    // Use AndroidX EncryptedFile's existing keyset and filename AAD for seekable reads.
    private val streaming by lazy {
        com.google.crypto.tink.streamingaead.StreamingAeadConfig.register()
        val pref = "__androidx_security_crypto_encrypted_file_pref__"
        val key = "__androidx_security_crypto_encrypted_file_keyset__"
        check(ctx.getSharedPreferences(pref, Context.MODE_PRIVATE).contains(key))
        com.google.crypto.tink.integration.android.AndroidKeysetManager.Builder()
            .withSharedPref(ctx,key,pref)
            .withMasterKeyUri("android-keystore://" + MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .build().keysetHandle.getPrimitive(com.google.crypto.tink.StreamingAead::class.java)
    }

    internal fun videoChannel(item: VaultFile): java.nio.channels.SeekableByteChannel {
        require(item.type == MediaType.VIDEO)
        return openMediaChannel(item)
    }

    internal fun comicChannel(item: VaultFile): java.nio.channels.SeekableByteChannel {
        require(item.type == MediaType.COMIC && item.file.extension.lowercase() in setOf("cbz", "zip"))
        return openMediaChannel(item)
    }

    private fun openMediaChannel(item: VaultFile): java.nio.channels.SeekableByteChannel {
        require(item.file is VaultNode && item.file.disk.canonicalFile.toPath().startsWith(root.canonicalFile.toPath()))
        return streaming.openVaultChannel(item.file)
    }

    private fun copyMeasured(input: InputStream, output: java.io.OutputStream, size: Long, tick: (Float)->Unit): Long {
        val buffer = ByteArray(65536)
        var written = 0L
        var previous = -1
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer,0,n)
            written += n
            if (size > 0) {
                val percent = (100L * written / size).coerceAtMost(100).toInt()
                if (percent != previous) { previous = percent; tick(percent / 100f) }
            }
        }
        return written
    }

    private fun encryptFrom(plain: File, dest: File, tick: (Float)->Unit = {}, digest: java.security.MessageDigest? = null): Long =
        enc(dest).openFileOutput().use { output ->
            plain.inputStream().use { input -> copyMeasured(if (digest == null) input else java.security.DigestInputStream(input,digest),output,plain.length(),tick) }
        }
    private fun decryptTo(src: File, dest: File) { mediaInput(src).use { i -> dest.outputStream().use { i.copyTo(it) } } }
    private fun thumbFile(f: File) = File(File(f.diskFile.parentFile, ".thumbs").apply { mkdirs() }, f.diskFile.name + ".jpg")
    private fun noneMarker(f: File) = File(File(f.diskFile.parentFile, ".thumbs").apply { mkdirs() }, f.diskFile.name + if (f.extension.equals("cbz", true)) ".v3.none" else ".none")
    private fun coverKey(f: File) = "cover:" + (f.parentFile?.name ?: "") + "/" + f.name
    /** Halaman CBZ yang dipilih pengguna sebagai sampul, atau null bila memakai sampul otomatis. */
    fun coverOf(f: VaultFile): String? = prefs.getString(coverKey(f.file), null)
    fun setCoverEntry(file: File, entry: String?) {
        prefs.edit { if (entry == null) remove(coverKey(file)) else putString(coverKey(file), entry) }
    }
    fun sortSpecFor(key: String): String? = prefs.getString("sort:$key", null)
    fun saveSortSpec(key: String, encoded: String) { prefs.edit { putString("sort:$key", encoded) } }

    /** Jika aktif, file asli di perangkat dihapus setelah berhasil diamankan ke brankas (benar-benar "pindah", bukan salin). */
    var moveOriginals: Boolean
        get() = prefs.getBoolean("move_originals", true)
        set(v) = prefs.edit { putBoolean("move_originals", v) }

    /* ---- folder ---- */
    fun rootFolder(): File = root
    fun rootFiles(): List<VaultFile> = listMedia(root)
    fun folders(): List<File> = tree.children(root).filter { it.record.directory }.sortedBy { it.name.lowercase() }
    private fun safeFolderName(name: String): String? {
        val cleaned = name.trim().replace(Regex("[/\\\\]"), "_")
        return cleaned.replace('|', '_').takeIf { it.isNotBlank() && it != "." && it != ".." && !it.startsWith(".") }
    }
    fun createFolder(name: String): Boolean {
        val safe = safeFolderName(name) ?: return false
        return runCatching { tree.folder(safe) }.isSuccess
    }
    fun renameFolder(f: File, name: String): Boolean {
        val safe = safeFolderName(name) ?: return false
        if (f.parentFile != root || !f.isDirectory || safe == f.name) return false
        val target = runCatching { tree.rename(f, safe) }.getOrNull() ?: return false
        val oldPrefix = f.absolutePath + File.separator
        val oldCoverPrefix = "cover:" + f.name + "/"
        val meta = prefs.all
        prefs.edit {
            for ((key, value) in meta) {
                if (key.startsWith(oldCoverPrefix) && value is String) {
                    remove(key)
                    putString("cover:" + target.name + "/" + key.removePrefix(oldCoverPrefix), value)
                }
            }
            val sort = meta["sort:" + f.absolutePath] as? String
            if (sort != null) {
                remove("sort:" + f.absolutePath)
                putString("sort:" + target.absolutePath, sort)
            }
        }
        labels.all.keys.filter { it.startsWith(oldPrefix) }.forEach { relocateTags(File(it), File(target, it.removePrefix(oldPrefix))) }
        // Favorit disimpan berdasarkan path, jadi harus ikut diperbarui ke nama folder baru.
        val favs = prefs.getStringSet("fav", emptySet())!!
        if (favs.any { it.startsWith(oldPrefix) }) {
            val updated = favs.map { if (it.startsWith(oldPrefix)) target.absolutePath + File.separator + it.removePrefix(oldPrefix) else it }.toSet()
            prefs.edit { putStringSet("fav", updated) }
        }
        prefs.getString("folder-cover:" + f.name, null)?.let { cover ->
            prefs.edit { remove("folder-cover:" + f.name); putString("folder-cover:" + target.name, cover) }
        }
        thumbMem.evictAll()
        return true
    }

    fun folderCover(dir: File, files: List<VaultFile>): VaultFile? {
        val saved = prefs.getString("folder-cover:" + dir.name, null)
        return files.firstOrNull { it.name == saved && it.type == MediaType.PHOTO }
            ?: files.firstOrNull { it.type != MediaType.COMIC } ?: files.firstOrNull()
    }

    fun chooseFolderCover(dir: File, photo: VaultFile) {
        if (dir.parentFile == root && photo.file.parentFile == dir && photo.type == MediaType.PHOTO)
            prefs.edit { putString("folder-cover:" + dir.name, photo.name) }
    }

    fun deleteFolder(f: File, onFile: (Int, Int, String) -> Unit = { _, _, _ -> }): Boolean {
        if (f.parentFile != root || !f.isDirectory || f.name == ".trash") return false
        val contents = files(f)
        contents.forEachIndexed { index, file ->
            onFile(index, contents.size, file.name)
            delete(file)
        }
        if (files(f).isNotEmpty()) return false
        prefs.edit { remove("folder-cover:" + f.name) }
        return tree.delete(f)
    }

    /* ---- file ---- */
    fun files(folder: File): List<VaultFile> = listMedia(folder)
    fun allFiles(): List<VaultFile> = allFiles(folders())

    internal fun allFiles(folders: List<File>): List<VaultFile> =
        (sequenceOf(root) + folders.asSequence())
            .flatMap { mediaIn(it).asSequence() }
            .map { it to it.file.lastModified() }
            .sortedByDescending { it.second }
            .map { it.first }.toList()

    private fun mediaIn(dir: File): List<VaultFile> =
        tree.children(dir).filterNot { it.record.directory }.map(::VaultFile).filter { it.type != null }

    private fun listMedia(dir: File): List<VaultFile> =
        mediaIn(dir).map { it to it.file.lastModified() }.sortedByDescending { it.second }.map { it.first }


    /** Simpan byte file asli terenkripsi; thumbnail terkompresi disimpan terpisah sebagai preview. */
    private fun store(plain: File, folder: File, name: String, coverEntry: String? = null, tick: (Float)->Unit = {}): File {
        require(File(name).name == name && VaultFile(File(name)).type != null)
        val digest = if (VaultFile(File(name)).type == MediaType.COMIC) null else MessageDigest.getInstance("SHA-256")
        val dest = tree.create(folder, name) { stage ->
            if (encryptFrom(plain, stage, tick, digest) != plain.length())
                throw IOException("Tidak semua byte file asli tersimpan")
        }
        try {
            var duration = 0L
            var visual: Long? = null
            if (coverEntry != null) setCoverEntry(dest, coverEntry)
            runCatching {
                val bitmap = makeThumb(plain, coverEntry) { duration = it } ?: return@runCatching
                if (digest != null) visual = runCatching { visualHash(bitmap) }.getOrNull()
                val thumbnail = File(cache, "t_${System.nanoTime()}.jpg")
                try {
                    thumbnail.outputStream().use { output ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output)) {
                            throw IOException("Gagal membuat thumbnail")
                        }
                    }
                    encryptFrom(thumbnail, thumbFile(dest))
                } finally {
                    thumbnail.delete()
                }
            }.onFailure { thumbFile(dest).delete() }
            if (digest != null) runCatching {
                val sha = android.util.Base64.encodeToString(digest.digest(), 2)
                duplicateIndex.edit().putString(indexKey(dest), "$sha|$duration|${visual ?: ""}").apply()
            }
            return dest
        } catch (error: Exception) {
            tree.delete(dest)
            thumbFile(dest).delete()
            setCoverEntry(dest, null)
            throw error
        }
    }

    data class ImportResult(
        val imported: Int, val skipped: Int,
        val originalsDeleted: Int = 0,
        /** File asli yang gagal dihapus otomatis (provider tidak mengizinkan). */
        val undeleted: List<Uri> = emptyList(),
        val cancelled: Boolean = false
    )

    /** Hapus file asli yang dipilih lewat picker. Hanya dipanggil setelah salinan terenkripsi terverifikasi ada. */
    private fun deleteOriginal(uri: Uri): Boolean = try {
        if (DocumentsContract.isDocumentUri(ctx, uri)) DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        else ctx.contentResolver.delete(uri, null, null) > 0
    } catch (_: Exception) { false }

    fun import(folder: File, uris: List<Uri>, deleteOriginals: Boolean = false, shouldContinue: () -> Boolean = { true }, onBytes: (Float,String)->Unit = { _,_ -> }, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ImportResult {
        var n = 0; var skipped = 0; var deleted = 0
        val undeleted = mutableListOf<Uri>()
        uris.forEachIndexed { index, uri ->
            if (!shouldContinue()) return@forEachIndexed
            onProgress(index, uris.size, "")
            val name = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val column = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (column >= 0) c.getString(column) else null
                    } else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.contains('.') }
                ?: "file_${System.currentTimeMillis()}"
            if (VaultFile(File(name)).type == null) { skipped++; return@forEachIndexed }
            val tmp = File(cache, "imp_${System.nanoTime()}.${name.substringAfterLast('.')}")
            try {
                val size = runCatching {
                    ctx.contentResolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use {
                        if (it.moveToFirst()) it.getLong(0) else 0L
                    }
                }.getOrNull() ?: 0L
                fun report(part: Float) {
                    if (!shouldContinue()) throw java.util.concurrent.CancellationException()
                    onBytes((index + part) / uris.size, name)
                }
                val input = ctx.contentResolver.openInputStream(uri)
                if (input == null) { skipped++; return@forEachIndexed }
                // Salin stream asli apa adanya; kompresi hanya diterapkan ke sidecar thumbnail di store().
                input.use { source -> tmp.outputStream().use { target -> copyMeasured(source,target,size) { report(it * .45f) } } }
                val dest = store(tmp, folder, name) { report(.45f + .52f * it) }; n++
                // store() selesai hanya setelah seluruh byte sumber terenkripsi; jangan hapus sumber lebih awal.
                if (deleteOriginals && dest.isFile && dest.length() > 0) {
                    if (deleteOriginal(uri)) deleted++ else undeleted += uri
                }
            } catch (_: Exception) {
                skipped++ // Lewati file yang gagal dibaca; lanjutkan impor berikutnya.
            } finally { tmp.delete() }
            onProgress(index + 1, uris.size, name)
        }
        return ImportResult(n, skipped, deleted, undeleted, !shouldContinue())
    }
    fun move(f: VaultFile, to: File): Boolean {
        if (!to.isDirectory || to == f.file.parentFile) return false
        val plain = runCatching { decryptTemporary(f, cache) }.getOrNull() ?: return false
        return try {
            val dest = runCatching { store(plain, to, f.name, coverOf(f)) }.getOrNull() ?: return false
            if (!tree.delete(f.file)) { tree.delete(dest); thumbFile(dest).delete(); return false }
            thumbFile(f.file).delete()
            setCoverEntry(f.file, null)
            noneMarker(f.file).delete()
            val favs = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
            relocateTags(f.file, dest)
            if (favs.remove(f.file.absolutePath)) { favs.add(dest.absolutePath); prefs.edit { putStringSet("fav", favs) } }
            thumbMem.remove(f.file.absolutePath)
            true
        } finally { plain.delete() }
    }
    fun copy(f: VaultFile, destination: File = f.file.parentFile!!): Boolean {
        if (!destination.isDirectory || !destination.canonicalPath.startsWith(root.canonicalPath)) return false
        val plain = runCatching { decryptTemporary(f, cache) }.getOrNull() ?: return false
        return try { runCatching { store(plain, destination, f.name, coverOf(f)) }.isSuccess }
        finally { plain.delete() }
    }
    private fun transferPreview(old: File, oldName: String, target: File) {
        if (!old.isFile) return
        // A stale thumbnail can always be rebuilt from the encrypted media.
        runCatching {
            val bytes = previewBytes(old, oldName)
            enc(target).openFileOutput().use { it.write(bytes) }
        }.onFailure { target.delete() }
        old.delete()
    }

    fun delete(f: VaultFile): Boolean {
        val folder = if (f.file.parentFile == root) "__ROOT__" else f.file.parentFile?.name.orEmpty()
        val deletedAt = System.currentTimeMillis()
        val encodedFolder = Base64.encodeToString(folder.toByteArray(), Base64.NO_WRAP)
        val encodedName = Base64.encodeToString(f.name.toByteArray(), Base64.NO_WRAP)
        val dest = runCatching {
            tree.relocate(f.file, trashDir, "${deletedAt}_${f.name}") { key ->
                check(trashPrefs.edit().putString(key, "v2|$encodedFolder|$encodedName|$deletedAt").commit())
            }
        }.getOrNull() ?: return false
        transferPreview(thumbFile(f.file), f.file.mediaAad + ".jpg", File(trashDir, dest.disk.name + ".thumb"))
        noneMarker(f.file).delete()
        relocateTags(f.file, dest)
        setFav(f, false)
        thumbMem.remove(f.file.absolutePath)
        return true
    }

    data class TrashedFile(val file: File, val originalName: String, val deletedAt: Long)

    fun trashThumb(item: TrashedFile): Bitmap? {
        val thumbnail = File(trashDir, item.file.diskFile.name + ".thumb")
        val fromSavedThumb = runCatching {
            if (!thumbnail.isFile) null else {
                decodeThumb(previewBytes(thumbnail, item.file.name + ".thumb"))
            }
        }.getOrNull()
        if (fromSavedThumb != null) return fromSavedThumb
        // Fallback untuk item lama atau thumbnail yang gagal dipindahkan: buat ulang dari file terenkripsi.
        val temp = File(cache, "trash-${System.nanoTime()}.${File(item.originalName).extension}")
        return try {
            decryptTo(item.file, temp)
            makeThumb(temp)
        } catch (_: Exception) { null }
        finally { temp.delete() }
    }

    fun trashedFiles(): List<TrashedFile> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<TrashedFile>()
        tree.children(trashDir).forEach { file ->
            val meta = trashPrefs.getString(file.name, null)
            if (meta == null) {
                // Metadata hilang? Pertahankan file agar tidak terhapus otomatis.
                result += TrashedFile(file, file.name, file.lastModified())
            } else {
                val p = meta.split("|", limit = 4)
                val isV2 = p.firstOrNull() == "v2"
                val originalName = if (isV2) runCatching { String(Base64.decode(p[2], Base64.NO_WRAP)) }.getOrDefault(file.name) else p.getOrNull(1) ?: file.name
                val deletedAt = (if (isV2) p.getOrNull(3) else p.getOrNull(2))?.toLongOrNull() ?: file.lastModified()
                if (now - deletedAt >= 30L * 24 * 60 * 60 * 1000) {
                    val item = TrashedFile(file, originalName, deletedAt)
                    if (!permanentlyDelete(item)) result += item
                } else result += TrashedFile(file, originalName, deletedAt)
            }
        }
        return result.sortedByDescending { it.deletedAt }
    }

    fun restore(item: TrashedFile): Boolean {
        val meta = trashPrefs.getString(item.file.name, null) ?: return false
        val p = meta.split("|", limit = 4)
        val isV2 = p.firstOrNull() == "v2"
        val folderName = if (isV2) runCatching { String(Base64.decode(p[1], Base64.NO_WRAP)) }.getOrDefault("") else p.firstOrNull().orEmpty()
        val originalName = if (isV2) runCatching { String(Base64.decode(p[2], Base64.NO_WRAP)) }.getOrDefault(item.originalName) else item.originalName
        if (folderName.isBlank() || (folderName != "__ROOT__" && (folderName == "." || folderName == ".." || folderName.contains("/") || folderName.contains("\\")))) return false
        if (VaultFile(File(originalName)).type == null || File(originalName).name != originalName) return false
        val dest = runCatching {
            val folder = if (folderName == "__ROOT__") root else tree.folder(folderName, reuse = true)
            tree.relocate(item.file, folder, originalName)
        }.getOrNull() ?: return false
        relocateTags(item.file, dest)
        val oldThumb = File(trashDir, item.file.diskFile.name + ".thumb")
        transferPreview(oldThumb, item.file.name + ".thumb", thumbFile(dest))
        trashPrefs.edit { remove(item.file.name) }
        return true
    }

    fun permanentlyDelete(item: TrashedFile): Boolean {
        if (!tree.delete(item.file)) return false
        relocateTags(item.file, null)
        File(trashDir, item.file.diskFile.name + ".thumb").delete()
        trashPrefs.edit { remove(item.file.name) }
        return true
    }

    data class ExportResult(val exported: Int, val failed: Int, val cancelled: Boolean = false)

    /**
     * Memindahkan file terpilih ke Downloads/Astra Vault.
     * Sumber di brankas hanya dihapus setelah salinan tujuan selesai ditulis dan dipublikasikan.
     * Jika ekspor gagal, file terenkripsi di brankas tetap dipertahankan.
     */
    fun exportToDownloads(files: List<VaultFile>, move: Boolean, shouldContinue: () -> Boolean = { true }, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ExportResult {
        var exported = 0
        var failed = 0
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/Astra Vault/"
        val legacyDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Astra Vault")
        files.forEachIndexed { index, item ->
            if (!shouldContinue()) return@forEachIndexed
            onProgress(index, files.size, item.name)
            var mediaUri: Uri? = null
            var legacyTemp: File? = null
            var legacyTarget: File? = null
            try {
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "application/octet-stream"
                if (Build.VERSION.SDK_INT >= 29) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    mediaUri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("Tidak dapat membuat file di Downloads")
                    val output = ctx.contentResolver.openOutputStream(mediaUri!!, "w")
                        ?: throw IOException("Tidak dapat menulis file tujuan")
                    val copied = output.use { out ->
                        mediaInput(item.file).use { input -> input.copyTo(out, 64 * 1024) }
                    }
                    if (copied <= 0L) throw IOException("File kosong atau gagal dibaca")
                    val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    if (ctx.contentResolver.update(mediaUri!!, publish, null, null) <= 0)
                        throw IOException("Tidak dapat menyelesaikan file tujuan")

                } else {
                    if (!legacyDir.exists() && !legacyDir.mkdirs()) throw IOException("Tidak dapat membuat folder Downloads/Astra Vault")
                    legacyTarget = unique(legacyDir, item.name)
                    legacyTemp = File(legacyDir, ".${legacyTarget.name}.${System.nanoTime()}.pending")
                    val copied = legacyTemp!!.outputStream().use { out ->
                        mediaInput(item.file).use { input -> input.copyTo(out, 64 * 1024) }
                    }
                    if (copied <= 0L || !legacyTemp!!.renameTo(legacyTarget!!))
                        throw IOException("Gagal menyelesaikan file tujuan")

                }
                if (!move) {
                    exported++
                    onProgress(index + 1, files.size, item.name)
                    return@forEachIndexed
                }
                if (!tree.delete(item.file)) throw IOException("Sumber tidak dapat dihapus")
                thumbFile(item.file).delete()
                thumbMem.remove(item.file.absolutePath)
                val favs = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
                if (favs.remove(item.file.absolutePath)) prefs.edit { putStringSet("fav", favs) }
                relocateTags(item.file, null)
                exported++
            } catch (_: Exception) {
                // Jika sumber masih ada, hapus salinan parsial/duplikat agar sumber tetap menjadi satu-satunya salinan.
                if (item.file.exists()) {
                    mediaUri?.let { runCatching { ctx.contentResolver.delete(it, null, null) } }
                    legacyTemp?.delete()
                    legacyTarget?.delete()
                }
                failed++
            }
            onProgress(index + 1, files.size, item.name)
        }
        return ExportResult(exported, failed, !shouldContinue())
    }

    /**
     * Ekspor file terpilih ke folder pilihan pengguna.
     * File didekripsi langsung ke output stream; salinan di brankas tidak diubah.
     */
    fun exportToFolder(treeUri: Uri, files: List<VaultFile>, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ExportResult {
        var exported = 0
        var failed = 0
        val rootDocument = DocumentsContract.buildDocumentUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        files.forEachIndexed { index, item ->
            onProgress(index, files.size, item.name)
            try {
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "application/octet-stream"
                val target = DocumentsContract.createDocument(ctx.contentResolver, rootDocument, mime, item.name)
                    ?: throw IOException("Tidak bisa membuat file tujuan")
                val output = ctx.contentResolver.openOutputStream(target, "w")
                    ?: throw IOException("Tidak bisa membuka file tujuan")
                output.use { out -> mediaInput(item.file).use { input -> input.copyTo(out, 64 * 1024) } }
                exported++
            } catch (_: Exception) {
                failed++
            }
            onProgress(index + 1, files.size, item.name)
        }
        return ExportResult(exported, failed)
    }

    /** Dekripsi sementara untuk dilihat/diputar. Hapus file hasilnya setelah selesai. */
    fun open(f: VaultFile): File = decryptTemporary(f, viewer)

    private fun decryptTemporary(f: VaultFile, dir: File): File {
        val out = File.createTempFile("media-", ".${f.file.extension}", dir)
        try {
            decryptTo(f.file, out)
            return out
        } catch (error: Throwable) {
            out.delete()
            throw error
        }
    }

    fun clearCache() {
        // Transfers own their workspace until finally, independently of the UI.
        viewer.listFiles()?.forEach { it.delete() }
        thumbMem.evictAll()
    }

    /** Mengganti thumbnail CBZ dengan halaman yang dipilih pengguna dari dalam arsip. */
    fun setComicCover(f: VaultFile, entryName: String): Boolean {
        if (f.type != MediaType.COMIC || entryName.contains("..") || entryName.startsWith("/")) return false
        val plain = runCatching { decryptTemporary(f, cache) }.getOrNull() ?: return false
        var converted: File? = null
        val thumb = try {
            if (plain.extension.equals("cbr", true)) converted = convertCbr(plain, cache)
            ZipFile(converted ?: plain).use { zip ->
                val entry = zip.getEntry(entryName) ?: return false
                if (entry.isDirectory) return false
                comicFrame(zip, entry)
            }
        } catch (_: Exception) { null } finally { converted?.delete(); plain.delete() } ?: return false
        val temp = File(cache, "cbz_cover_${System.nanoTime()}.jpg")
        val target = thumbFile(f.file)
        val staged = File(File(target.parentFile, ".tmp-" + System.nanoTime()).apply { mkdirs() }, target.name)
        val backup = File(target.parentFile, ".${target.name}.${System.nanoTime()}.bak")
        return try {
            temp.outputStream().use { out ->
                if (!thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)) throw IOException("Gagal membuat thumbnail")
            }
            // EncryptedFile tidak dapat menimpa file yang sudah ada. Tulis ke file baru,
            // lalu tukar secara atomik agar thumbnail lama tetap aman jika proses gagal.
            encryptFrom(temp, staged)
            // Verifikasi hasil enkripsi/dekripsi sebelum mengganti thumbnail aktif.
            val verified = enc(staged).openFileInput().use { input ->
                BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })
            } ?: throw IOException("Thumbnail hasil enkripsi tidak dapat dibaca")
            verified.recycle()
            if (target.exists() && !target.renameTo(backup)) throw IOException("Tidak dapat mencadangkan thumbnail lama")
            if (!staged.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                throw IOException("Tidak dapat memasang thumbnail baru")
            }
            backup.delete()
            target.setLastModified(System.currentTimeMillis())
            thumbMem.remove(f.file.absolutePath)
            setCoverEntry(f.file, entryName)
            noneMarker(f.file).delete()
            true
        } catch (_: Exception) {
            if (!target.exists() && backup.exists()) backup.renameTo(target)
            false
        } finally { temp.delete(); staged.delete(); staged.parentFile?.delete(); backup.delete(); thumb.recycle() }
    }

    fun thumbRevision(f: VaultFile): Long = thumbFile(f.file).lastModified()

    fun thumb(f: VaultFile): Bitmap? {
        val key = f.file.absolutePath
        thumbMem.get(key)?.let { return it }
        val tf = thumbFile(f.file)
        val existing = if (tf.isFile) runCatching {
            decodeThumb(previewBytes(tf, f.file.mediaAad + ".jpg"))
        }.getOrNull() else null
        if (existing != null) {
            thumbMem.put(key, existing)
            return existing
        }

        // Thumbnail lama yang hilang/rusak dibuat ulang dari file terenkripsi.
        // Ini juga memperbaiki CBZ/video yang sebelumnya hanya menampilkan ikon.
        if (noneMarker(f.file).isFile) return null
        val plain = File(cache, "thumb-${System.nanoTime()}.${f.file.extension}")
        var bitmap: Bitmap? = null
        try {
            decryptTo(f.file, plain)
            bitmap = makeThumb(plain, coverOf(f))
            if (bitmap == null) runCatching { noneMarker(f.file).writeText("x") }
            if (bitmap != null) {
                val encoded = File(cache, "thumb_out_${System.nanoTime()}.jpg")
                val staged = File(File(tf.parentFile, ".tmp-" + System.nanoTime()).apply { mkdirs() }, tf.name)
                try {
                    encoded.outputStream().use { out ->
                        if (!bitmap!!.compress(Bitmap.CompressFormat.JPEG, 80, out)) throw IOException("Gagal membuat thumbnail")
                    }
                    encryptFrom(encoded, staged)
                    if (tf.exists()) tf.delete()
                    if (!staged.renameTo(tf)) throw IOException("Gagal menyimpan thumbnail")
                    tf.setLastModified(System.currentTimeMillis())
                    thumbMem.put(key, bitmap!!)
                } finally { encoded.delete(); staged.delete(); staged.parentFile?.delete() }
            }
        } catch (_: Exception) {
            // File tetap dapat dibuka walau format sumber tidak menyediakan frame thumbnail.
        } finally { plain.delete() }
        return bitmap
    }

    private fun decodeThumb(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })

    private fun scaleDown(src: Bitmap, max: Int = 512): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= max) return src
        val r = max.toFloat() / longest
        val out = Bitmap.createScaledBitmap(src, (src.width * r).toInt().coerceAtLeast(1), (src.height * r).toInt().coerceAtLeast(1), true)
        if (out !== src) src.recycle()
        return out
    }

    /** Putar thumbnail sesuai orientasi EXIF supaya foto portrait tidak miring. */
    private fun applyExif(bmp: Bitmap, path: String): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val m = android.graphics.Matrix()
        when (orientation) {
            2 -> m.postScale(-1f, 1f)
            3 -> m.postRotate(180f)
            4 -> m.postScale(1f, -1f)
            5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.postRotate(90f)
            7 -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            8 -> m.postRotate(270f)
            else -> return bmp
        }
        return runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true) }.getOrDefault(bmp)
    }

    private fun sampled(open: () -> InputStream?): Bitmap? {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, b) }
        var sample = 1
        val longest = maxOf(b.outWidth, b.outHeight)
        while (longest / (sample * 2) >= 512) sample *= 2
        return open()?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        }
    }
    private fun makeThumb(plain: File, coverEntry: String? = null, onDuration: (Long)->Unit = {}): Bitmap? = when (VaultFile(plain).type) {
        MediaType.PHOTO -> sampled { plain.inputStream() }?.let { applyExif(it, plain.path) }
        MediaType.VIDEO -> videoThumb(plain.path, onDuration)
        MediaType.COMIC -> when (plain.extension.lowercase()) {
            "pdf" -> openPdf(plain).use { it.pageBitmap(0, 384) }
            "cbr" -> {
                val converted = convertCbr(plain, cache, firstOnly = coverEntry == null)
                try { ZipFile(converted).use { comicThumb(it, coverEntry) } }
                finally { converted.delete() }
            }
            else -> ZipFile(plain).use { z -> comicThumb(z, coverEntry) }
        }
        null -> null
    }

    /** Pilih frame video yang paling "hidup": coba banyak titik waktu, utamakan terang & kontras. */
    private fun videoThumb(path: String, onDuration: (Long)->Unit = {}): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            val durationUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1_000L
            onDuration(durationUs / 1000L)
            val fractions = listOf(0.10, 0.25, 0.40, 0.55, 0.70, 0.85, 0.02)
            val times = (if (durationUs > 0L) fractions.map { (durationUs * it).toLong() } else listOf(1_000_000L, 3_000_000L, 0L)).distinct()
            var best: Bitmap? = null
            var bestScore = -1f
            for (t in times) {
                val frame = frameAt(r, t) ?: continue
                val (mean, sd) = lumaStats(frame)
                if (mean >= 20f && sd >= 10f) {
                    best?.recycle()
                    return scaleDown(frame)
                }
                val score = mean + sd * 2f
                if (score > bestScore) { best?.recycle(); best = frame; bestScore = score } else frame.recycle()
            }
            best?.let { scaleDown(it) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun frameAt(r: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        val sync = runCatching {
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 512)
            else r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
        if (sync != null) return sync
        return runCatching { r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()
    }

    /** Sampul CBZ: pilihan pengguna dulu; jika tidak ada, kandidat otomatis pertama yang bukan halaman kosong. */
    private fun comicFrame(zip: ZipFile, entry: java.util.zip.ZipEntry): Bitmap? {
        if (entry.size !in 1L..67108864L) return null
        if (Build.VERSION.SDK_INT >= 28 && (entry.name.endsWith(".webp", true) || entry.name.endsWith(".gif", true))) {
            // Decode just the poster frame, never start an animation in a thumbnail.
            val temp = File.createTempFile("poster", ".img", cache)
            try {
                zip.getInputStream(entry).use { input -> temp.outputStream().use { input.copyTo(it) } }
                return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(temp)) { decoder, info, _ ->
                    val edge = maxOf(info.size.width, info.size.height)
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSampleSize((edge / 384).coerceAtLeast(1))
                }
            } catch (_: Exception) { return null }
            finally { temp.delete() }
        }
        return sampled { zip.getInputStream(entry) }
    }

    private fun comicThumb(z: ZipFile, coverEntry: String?): Bitmap? {
        if (coverEntry != null) {
            val chosen = z.getEntry(coverEntry)?.let { e -> comicFrame(z, e) }
            if (chosen != null) return chosen
        }
        var fallback: Bitmap? = null
        for (name in ComicPages.coverCandidates(ComicPages.pages(z)).distinct().take(4)) {
            val entry = z.getEntry(name) ?: continue
            val bmp = comicFrame(z, entry) ?: continue
            if (bmp.width >= 120 && bmp.height >= 120 && !looksBlank(bmp)) {
                fallback?.recycle()
                return bmp
            }
            if (fallback == null) fallback = bmp else bmp.recycle()
        }
        return fallback
    }

    /** Rata-rata & sebaran kecerahan dari grid 12×12 piksel. */
    private fun lumaStats(b: Bitmap): Pair<Float, Float> {
        val stepX = (b.width / 12).coerceAtLeast(1)
        val stepY = (b.height / 12).coerceAtLeast(1)
        var n = 0
        var sum = 0.0
        var sumSq = 0.0
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                val l = android.graphics.Color.red(c) * 0.299 + android.graphics.Color.green(c) * 0.587 + android.graphics.Color.blue(c) * 0.114
                sum += l
                sumSq += l * l
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return 0f to 0f
        val mean = sum / n
        val variance = (sumSq / n - mean * mean).coerceAtLeast(0.0)
        return mean.toFloat() to Math.sqrt(variance).toFloat()
    }

    private fun looksBlank(b: Bitmap): Boolean = lumaStats(b).second < 6f

    /** Hapus thumbnail video/komik agar dibuat ulang otomatis saat terlihat. */
    fun rebuildThumbnails(video: Boolean, comic: Boolean, onlyDark: Boolean): Int {
        var removed = 0
        (rootFiles() + folders().flatMap { files(it) }).forEach { vf ->
            val wanted = (video && vf.type == MediaType.VIDEO) || (comic && vf.type == MediaType.COMIC && coverOf(vf) == null)
            if (!wanted) return@forEach
            noneMarker(vf.file).delete()
            val tf = thumbFile(vf.file)
            if (!tf.isFile) return@forEach
            val dark = !onlyDark || runCatching {
                decodeThumb(previewBytes(tf, vf.file.mediaAad + ".jpg"))?.let { b ->
                    val (mean, sd) = lumaStats(b)
                    b.recycle()
                    mean < 14f && sd < 10f
                }
            }.getOrNull() == true
            if (dark && tf.delete()) removed++
        }
        thumbMem.evictAll()
        return removed
    }

    /** Sekali per skema: perbaiki thumbnail video yang hampir hitam (otomatis, di latar belakang). */
    fun migrateThumbnails() {
        if (prefs.getInt("thumb_schema", 0) >= 2) return
        rebuildThumbnails(video = true, comic = false, onlyDark = true)
        prefs.edit { putInt("thumb_schema", 2) }
    }

    /* ---- favorit ---- */
    fun isFav(f: VaultFile) = prefs.getStringSet("fav", emptySet())!!.contains(f.file.absolutePath)
    fun setFav(f: VaultFile, on: Boolean) = prefs.edit {
        val s = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
        if (on) s.add(f.file.absolutePath) else s.remove(f.file.absolutePath); putStringSet("fav", s)
    }
    fun favorites(): List<VaultFile> {
        val favs = prefs.getStringSet("fav", emptySet())!!
        return favoriteMedia(root, favs, tree::find)
    }

    /* ---- backup & restore ---- */
    data class RestoreResult(val restored: Int, val skipped: Int)

    /**
     * Snapshot folder dan file terpilih atau seluruh brankas.
     * Sampah tidak ikut. Hanya backup penuh yang memperbarui daftar pembanding.
     */
    data class BackupPlan(val dirs: List<File>, val entries: List<VaultFile>, val stamps: Set<String>, val full: Boolean)

    private fun stamp(item: VaultFile, legacy: Boolean = false, favorite: Boolean = isFav(item),
                      cover: String = coverOf(item).orEmpty()): String {
        val f = item.file
        val metadata = "${f.relativeTo(root).path}\u0000${f.length()}\u0000${f.lastModified()}"
        // Vault media are immutable. Replacing a file changes its inode even if
        // a restore preserves the old timestamp and length. No media decoding needed.
        val marker = if (legacy) metadata else {
            val inode = android.system.Os.stat(f.diskFile.absolutePath).st_ino
            "$metadata\u0000$inode\u0000$favorite\u0000$cover"
        }
        return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(marker.toByteArray()), Base64.NO_WRAP)
    }

    fun planBackup(selected: Set<File>? = null, items: List<VaultFile>? = null): BackupPlan {
        val available = folders()
        val dirs = when {
            items != null -> available.filter { d -> items.any { it.file.parentFile == d } }
            selected != null -> available.filter { it in selected }.also {
                require(it.isNotEmpty() && it.size == selected.size) { "Folder pilihan sudah berubah." }
            }
            else -> available
        }
        val files = items ?: (if (selected == null) rootFiles() else emptyList()) + dirs.flatMap { files(it) }
        require(files.all { (it.file.parentFile == root || it.file.parentFile in dirs) && it.file.isFile })
        val full = selected == null && items == null
        val favorites = if (full) prefs.getStringSet("fav", emptySet()).orEmpty() else emptySet()
        return BackupPlan(dirs, files, if (full) files.mapTo(mutableSetOf()) {
            stamp(it, favorite = it.file.absolutePath in favorites)
        } else emptySet(), full)
    }

    fun recordBackup(plan: BackupPlan) {
        if (!plan.full) return
        prefs.edit {
            putStringSet("full_backup_stamps", plan.stamps)
            putLong("full_backup_completed_at", System.currentTimeMillis())
        }
    }

    data class BackupStatus(val pending: List<VaultFile>, val recorded: Boolean, val completedAt: Long)

    fun backupStatus(): BackupStatus {
        val previous = prefs.getStringSet("full_backup_stamps", null)
        val completedAt = prefs.getLong("full_backup_completed_at", 0L)
        val favorites = prefs.getStringSet("fav", emptySet()).orEmpty()
        val pending = allFiles().filter { file ->
            previous == null || runCatching {
                stamp(file, legacy = completedAt == 0L, favorite = file.file.absolutePath in favorites) !in previous
            }.getOrDefault(true)
        }
        return BackupStatus(pending, previous != null, completedAt)
    }

    fun backupTo(out: OutputStream, password: CharArray, report: (Float, String) -> Unit,
        plan: BackupPlan, check: () -> Unit): Int {
        require(BackupPasswordPolicy.acceptsNew(java.nio.CharBuffer.wrap(password)))
        val folderList = plan.dirs
        val all = plan.entries
        val totalBytes = all.sumOf { it.file.length() }.coerceAtLeast(1L)
        val favs = prefs.getStringSet("fav", emptySet())!!
        val writer = BackupCrypto.Writer(out, password)
        val data = DataOutputStream(writer)
        data.writeUTF("DHIKA-BACKUP"); data.writeInt(2); data.writeLong(System.currentTimeMillis())
        data.writeInt(folderList.size); folderList.forEach { data.writeUTF(it.name) }
        data.writeInt(all.size)
        var doneBytes = 0L
        var nextReport = 0L
        val buf = ByteArray(BackupCrypto.CHUNK)
        all.forEachIndexed { i, vf ->
            check()
            val favorite = vf.file.absolutePath in favs
            val cover = coverOf(vf).orEmpty()
            if (plan.full && stamp(vf, favorite = favorite, cover = cover) !in plan.stamps) throw IOException("File berubah saat pencadangan.")
            report(doneBytes.toFloat() / totalBytes, "${i + 1} / ${all.size} • ${vf.name}")
            data.writeUTF(if (vf.file.parentFile == root) "" else vf.file.parentFile?.name.orEmpty())
            data.writeUTF(vf.name)
            data.writeBoolean(favorite)
            data.writeLong(vf.file.lastModified())
            data.writeUTF(cover)
            mediaInput(vf.file).use { input ->
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    data.writeInt(r); data.write(buf, 0, r)
                    doneBytes += r
                    if (doneBytes >= nextReport) {
                        report((doneBytes.toFloat() / totalBytes).coerceAtMost(.99f), "${i + 1} / ${all.size} • ${vf.name}")
                        nextReport = doneBytes + maxOf(262144L, totalBytes / 400)
                    }
                    check()
                }
            }
            data.writeInt(0) // akhir blok data file ini
        }
        data.writeUTF("END")
        data.flush()
        writer.finish()
        report(1f, "${all.size} / ${all.size}")
        return all.size
    }

    /** Pulihkan file backup: tiap file dienkripsi ulang dengan kunci perangkat ini. Konten identik dengan nama sama dilewati, konflik nama diberi nomor. */
    fun restoreFrom(input: InputStream, password: CharArray, report: (Float, String) -> Unit, check: () -> Unit): RestoreResult {
        val data = DataInputStream(BackupCrypto.Reader(input, password))
        if (data.readUTF() != "DHIKA-BACKUP") throw IOException("Bukan file backup Astra Vault")
        val version = data.readInt(); if (version !in 1..2) throw IOException("Versi backup tidak didukung. Perbarui aplikasi.")
        data.readLong()
        repeat(data.readInt().coerceIn(0, 100_000)) { safeFolderName(data.readUTF())?.let { tree.folder(it, reuse = true) } }
        val total = data.readInt().coerceAtLeast(0)
        var restored = 0; var skipped = 0
        val newFavs = mutableSetOf<String>()
        val buf = ByteArray(BackupCrypto.CHUNK)
        for (i in 0 until total) {
            check()
            val folderName = data.readUTF(); val name = data.readUTF()
            val fav = data.readBoolean(); val modified = data.readLong()
            val cover = if (version >= 2) data.readUTF() else ""
            report(i.toFloat() / total.coerceAtLeast(1), "${i + 1} / $total • $name")
            // Nama dari file backup tidak dipercaya: cegah path traversal dan jenis file tak dikenal.
            val folder: File? = if (folderName.isEmpty()) root else safeFolderName(folderName)?.let { tree.folder(it, reuse = true) }
            val validName = name.isNotBlank() && File(name).name == name && VaultFile(File(name)).type != null
            val wanted = folder != null && validName
            val tmp = if (wanted) File(cache, "rst_${System.nanoTime()}.${name.substringAfterLast('.')}") else null
            try {
                val sink = tmp?.outputStream()
                try {
                    while (true) {
                        val len = data.readInt()
                        if (len == 0) break
                        if (len < 0 || len > buf.size) throw IOException("File backup rusak")
                        data.readFully(buf, 0, len)
                        sink?.write(buf, 0, len)
                    }
                } finally { sink?.close() }
                if (tmp != null && folder != null) {
                    if (hasMatchingCopy(folder, name, tmp, check)) {
                        skipped++
                        continue
                    }
                    val ok = runCatching {
                        val dest = store(tmp, folder, name, cover.ifEmpty { null })
                        if (modified > 0) dest.diskFile.setLastModified(modified)
                        if (fav) newFavs.add(dest.absolutePath)
                        Unit
                    }.isSuccess
                    if (ok) restored++ else skipped++
                } else skipped++
            } finally { tmp?.delete() }
        }
        if (data.readUTF() != "END") throw IOException("Backup tidak lengkap")
        if (newFavs.isNotEmpty()) prefs.edit { putStringSet("fav", prefs.getStringSet("fav", emptySet())!! + newFavs) }
        report(1f, "$total / $total")
        return RestoreResult(restored, skipped)
    }

    // Check only the requested name and its numbered copies, within this folder.
    private fun hasMatchingCopy(dir: File, name: String, plain: File, check: () -> Unit): Boolean {
        val original = tree.find(File(dir, name)) ?: return false
        if (!original.isFile) return false
        val prefix = original.nameWithoutExtension
        val suffix = "." + original.extension
        fun digest(input: InputStream): ByteArray = input.use {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            while (true) {
                check()
                val n = it.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
            hash.digest()
        }
        val incoming = digest(plain.inputStream())
        fun same(file: File): Boolean = try {
            incoming.contentEquals(digest(mediaInput(file)))
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (same(original)) return true
        return tree.children(dir).any { candidate ->
            val n = candidate.name
            val middle = n.removePrefix(prefix).removeSuffix(suffix)
            n.startsWith(prefix) && n.endsWith(suffix) &&
                (middle.startsWith("_") && middle.drop(1).toIntOrNull() != null ||
                 middle.startsWith(" (") && middle.endsWith(")") && middle.drop(2).dropLast(1).toIntOrNull() != null) &&
                candidate.isFile && same(candidate)
        }
    }

    private fun unique(dir: File, name: String, directory: Boolean = false): File {
        val dot = if (directory) -1 else name.lastIndexOf('.')
        val base = if (dot > 0) name.take(dot) else name
        val extension = name.removePrefix(base)
        var candidate = File(dir, name)
        var index = 1
        while (candidate.exists()) candidate = File(dir, "$base (${index++})$extension")
        return candidate
    }
}

/** PIN disimpan sebagai hash PBKDF2 + salt di EncryptedSharedPreferences. */
class PinManager(ctx: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        ctx, "vault_secure", MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    val hasPin get() = prefs.contains("hash")
    val pinDigits get() = PinPolicy.digits(hasPin,
        if (prefs.contains("pin_digits")) prefs.getInt("pin_digits", PinPolicy.NEW_DIGITS) else null)
    /** Sisa waktu (ms) PIN masih dikunci akibat terlalu banyak percobaan salah. */
    fun lockRemainingMs(): Long = (prefs.getLong("pin_lock_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    var biometric: Boolean
        get() = prefs.getBoolean("bio", hasPin)
        set(v) = prefs.edit {
            putBoolean("bio", v)
            if (!v) remove("session_key")
        }

    @Synchronized internal fun prepareBiometric(): javax.crypto.Mac {
        check(biometric)
        val enrolled = prefs.getBoolean("session_key", false)
        val operation = BiometricSession.prepare(enrolled)
        if (!enrolled) prefs.edit { putBoolean("session_key", true) }
        return operation
    }
    /** Jeda sebelum terkunci setelah aplikasi ke background (ms). 0 = langsung. */
    var autoLockMs: Long
        get() = prefs.getLong("autolock", 60_000L)
        set(v) = prefs.edit { putLong("autolock", v) }

    @Synchronized fun set(pin: String) {
        require(PinPolicy.validNew(pin))
        val keepBiometric = hasPin && biometric
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoded = hash(pin, salt)
        prefs.edit {
            putString("salt", Base64.encodeToString(salt, 0))
            putString("hash", encoded)
            putInt("pin_digits", pin.length)
            putBoolean("bio", keepBiometric)
        }
    }
    @Synchronized fun changePin(old: String, new: String): Boolean {
        if (!PinPolicy.validNew(new) || !verify(old)) return false
        set(new); return true
    }
    @Synchronized fun verify(pin: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < prefs.getLong("pin_lock_until", 0L)) return false
        val salt = Base64.decode(prefs.getString("salt", "") ?: return false, 0)
        val valid = MessageDigest.isEqual(hash(pin, salt).toByteArray(), (prefs.getString("hash", "") ?: "").toByteArray())
        if (valid) {
            prefs.edit { remove("pin_failures"); remove("pin_lock_until"); remove("pin_rounds") }
        } else {
            val failures = prefs.getInt("pin_failures", 0) + 1
            prefs.edit {
                if (failures >= 5) {
                    // Jeda makin lama tiap putaran gagal: 30 dtk, 1 mnt, 2 mnt, ... maksimal 1 jam.
                    val rounds = prefs.getInt("pin_rounds", 0) + 1
                    val wait = (30_000L shl (rounds - 1).coerceAtMost(7)).coerceAtMost(3_600_000L)
                    putLong("pin_lock_until", now + wait)
                    putInt("pin_rounds", rounds)
                    putInt("pin_failures", 0)
                } else putInt("pin_failures", failures)
            }
        }
        return valid
    }
    private fun hash(pin: String, salt: ByteArray) = Base64.encodeToString(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded, 0)
}
