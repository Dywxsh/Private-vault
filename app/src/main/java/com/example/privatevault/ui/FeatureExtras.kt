package com.example.privatevault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

import androidx.compose.foundation.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.example.privatevault.data.*
import kotlinx.coroutines.*
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.security.MessageDigest

@Composable
internal fun FeatureNotes() = Unit

@Composable
internal fun SupportLinks() {
    var guide by remember { mutableStateOf(false) }
    if (guide) Tips { guide = false }
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun visit(address: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))); open = false }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, tr("Tidak ada aplikasi untuk membuka tautan."), 0).show()
        }
    }
    Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
        Icon(Icons.Default.VolunteerActivism, null)
        Spacer(Modifier.width(12.dp))
        Text(tr("Dukung Astra Vault"), Modifier.weight(1f))
        Icon(Icons.Default.ChevronRight, null)
    }
    if (open) VaultDialog({ open = false }, title = { Text(tr("Dukungan")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionRow(Icons.Default.Favorite, "request cosplayer") { visit("https://sociabuzz.com/dywxsh/tribe") }
            ActionRow(Icons.Default.MenuBook, tr("Panduan fitur & tips")) { open = false; guide = true }
            ActionRow(Icons.Default.Language, tr("Situs resmi Astra Vault")) { visit("https://astravaultapp.pages.dev/#atas") }
        }
    }, confirmButton = { CancelButton(tr("Tutup")) { open = false } })
}

@Composable
private fun Tips(close: () -> Unit) {
    VaultDialog(close, { CancelButton(tr("Tutup"), onClick = close) }, title = { Text(tr("Panduan fitur & tips")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val topics = listOf(
                    Triple(Icons.Default.Edit, "Latar kartu", "Ketuk pensil di kartu. Pilih video, atur awal dan durasi, lalu cubit atau geser pratinjau dan simpan."),
                    Triple(Icons.Default.Sort, "Urutkan", "Buka Folder saya, lalu pilih ikon urutan. Folder baru muncul di kiri sampai Beranda disegarkan atau ditinggalkan."),
                    Triple(Icons.Default.ZoomIn, "Video", "Cubit dengan dua jari untuk memperbesar tanpa jeda. Ketuk dua kali saat diperbesar untuk kembali."),
                    Triple(Icons.Default.Share, "Quick Share", "Pilih Utama atau folder. Centang file, kembali untuk memilih dari folder lain, lalu tekan Kirim. Berikan password secara terpisah."),
                    Triple(Icons.Default.Compare, "Cari duplikat", "Bandingkan gambar sebelum menghapus. Durasi sama belum tentu berarti video sama. Pulihkan pilihan yang keliru dari Sampah."),
                    Triple(Icons.Default.Backup, "Backup", "Simpan cadangan di lokasi terpisah dan periksa bahwa salinannya bisa dipulihkan.")
                )
                topics.forEach { (icon, title, hint) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = MaterialTheme.shapes.medium, color = Accent.copy(alpha = .16f)) {
                            Icon(icon, null, Modifier.padding(10.dp), tint = Accent)
                        }
                        Text(tr(title), Modifier.padding(start = 10.dp), fontWeight = FontWeight.Bold)
                    }
                    Text(tr(hint), style = MaterialTheme.typography.bodyMedium)
                }
            }
        })
}

@Composable
internal fun StoragePanel(repo: VaultRepository, changed: () -> Unit) {
    val ctx = LocalContext.current
    var scan by remember { mutableStateOf(false) }
    val stats by produceState<Pair<Long,Long>?>(null, scan) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val id = android.os.storage.StorageManager.UUID_DEFAULT
                val manager = requireNotNull(ctx.getSystemService(android.app.usage.StorageStatsManager::class.java))
                val total = manager.getTotalBytes(id)
                val usage = manager.queryStatsForPackage(id, ctx.packageName, android.os.Process.myUserHandle())
                require(total > 0)
                (usage.appBytes + usage.dataBytes) to total
            }.getOrNull()
        }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = Card) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Penyimpanan internal"), fontWeight = FontWeight.Bold)
            val data = stats
            if (data == null) Text(tr("Tidak tersedia")) else {
                val fraction = (data.first.toDouble() / data.second).coerceIn(0.0,1.0)
                Text("Astra Vault  ·  %.2f GB / %.0f GB  ·  %.2f%%".format(data.first/1e9,data.second/1e9,fraction*100))
                LinearProgressIndicator(progress = { fraction.toFloat() }, modifier = Modifier.fillMaxWidth(), color = Accent)
            }
            ActionRow(Icons.Default.Compare, tr("Cari duplikat")) { scan = true }
        }
    }
    if (scan) DuplicatePicker(repo, { scan = false }, changed)
}

private data class Sample(val file: VaultFile, val hash: ByteArray, val frames: List<IntArray>,
    val duration: Long, val bytes: Long, val modified: Long)

private fun sampleGrid(bitmap: Bitmap): IntArray {
    val small = Bitmap.createScaledBitmap(bitmap, 10, 10, true)
    return IntArray(100).also { small.getPixels(it,0,10,0,0,10,10) }
}

private suspend fun fingerprint(repo: VaultRepository, f: VaultFile): Sample {
    val modified = f.file.lastModified()
    val bytes = f.file.length()
    val plain = repo.open(f)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        plain.inputStream().buffered().use { source ->
            val block = ByteArray(65536)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = source.read(block)
                if (n < 0) break
                digest.update(block, 0, n)
            }
        }
        var duration = 0L
        val frames = mutableListOf<IntArray>()
        if (f.type == MediaType.PHOTO) {
            repo.thumb(f)?.let { frames.add(sampleGrid(it)) }
        } else {
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(plain.path)
                duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                for (point in listOf(1,3,5,7,9)) {
                    currentCoroutineContext().ensureActive()
                    val time = duration * point * 100
                    val frame = if (android.os.Build.VERSION.SDK_INT >= 27)
                        reader.getScaledFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST, 96,96)
                    else reader.getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST)
                    frame?.let { frames.add(sampleGrid(it)); it.recycle() }
                }
            } finally { reader.release() }
        }
        return Sample(f, digest.digest(), frames, duration, bytes, modified)
    } finally { plain.delete() }
}

private fun match(a: Sample, b: Sample): Int {
    if (a.file.type != b.file.type) return 0
    if (a.hash.contentEquals(b.hash)) return 3
    val video = a.file.type == MediaType.VIDEO
    val sameTime = video && a.duration > 0 && b.duration > 0 && kotlin.math.abs(a.duration - b.duration) <= 250
    val count = if (video) 5 else 1
    if (a.frames.size == count && b.frames.size == count) {
        var similar = 0
        for (i in 0 until count) {
            var diff = 0
            val x = a.frames[i]
            val y = b.frames[i]
            for (j in x.indices) {
                for (shift in 0..16 step 8)
                    diff += kotlin.math.abs(((x[j] shr shift) and 255) - ((y[j] shr shift) and 255))
                if (diff > 3600) break
            }
            if (diff <= 3600) similar++
        }
        if (similar >= (if (video) 4 else 1)) return 2
    }
    return if (sameTime) 1 else 0
}

@Composable
private fun DuplicatePicker(repo: VaultRepository, close: () -> Unit, changed: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Triple<Sample,Sample,Int>>>(emptyList()) }
    var target by remember { mutableStateOf<Pair<Sample,Sample>?>(null) }
    var mode by remember { mutableIntStateOf(-1) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(mode) {
        if (mode < 0) return@LaunchedEffect
        try {
            val files = withContext(Dispatchers.IO) { repo.allFiles().filter {
                (mode != 1 && it.type == MediaType.PHOTO) || (mode != 0 && it.type == MediaType.VIDEO)
            } }
            val known = mutableListOf<Sample>()
            val found = mutableListOf<Triple<Sample,Sample,Int>>()
            var skipped = 0
            for ((index,file) in files.withIndex()) {
                status = "${index + 1} / ${files.size}"
                val sample = try { withContext(Dispatchers.IO) { fingerprint(repo, file) } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { skipped++; continue }
                withContext(Dispatchers.Default) {
                    var best = 0
                    var other: Sample? = null
                    for (prev in known) {
                        ensureActive()
                        val rank = match(prev, sample)
                        if (rank > best) { best = rank; other = prev }
                        if (rank == 3) break
                    }
                    other?.let { found.add(Triple(it,sample,best)) }
                    known.add(sample)
                }
            }
            results = found.sortedByDescending { it.third }
            status = "${results.size} ${tr("pasangan")} · ${tr("Dilewati")} $skipped"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = tr("Gagal membaca file") }
    }
    VaultDialog({ if (!deleting) close() }, { TextButton(close, enabled = !deleting) { Text(tr("Tutup")) } },
        title = { Text(tr("Cari duplikat")) }, text = {
            Column {
                if (mode == -1) {
                    listOf("Foto","Video","Semua").forEachIndexed { i, label ->
                        TextButton({ mode = i }) { Text(tr(label)) }
                    }
                } else {
                    Text(status)
                    LazyColumn(Modifier.heightIn(max = 390.dp)) {
                        items(results) { pair ->
                            Text(tr(when(pair.third) { 3 -> "Identik"; 2 -> "Mirip"; else -> "Durasi sama" }), color = Accent)
                            listOf(pair.first, pair.second).forEach { item ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Thumb(repo,item.file,Modifier.size(62.dp)) {}
                                    Column(Modifier.weight(1f).padding(6.dp)) {
                                        Text(item.file.name, maxLines = 2)
                                        val dir = item.file.file.parentFile
                                        Text((if (dir == repo.rootFolder()) tr("Utama") else dir?.name.orEmpty()) +
                                            " · %.2f MB".format(item.bytes/1e6) +
                                            if (item.duration > 0) " · %.1f s".format(item.duration/1000.0) else "",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton({ target = item to (if (item === pair.first) pair.second else pair.first) }) {
                                        Icon(Icons.Default.DeleteOutline, tr("Hapus"))
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        }
                    }
                }
            }
        })
    target?.let { (item, keep) ->
        VaultDialog({ if (!deleting) target = null }, {
            TextButton(enabled = !deleting, onClick = {
                deleting = true
                scope.launch {
                    val success = withContext(Dispatchers.IO) { runCatching {
                        listOf(item,keep).all { it.file.file.isFile && it.file.file.length() == it.bytes &&
                            it.file.file.lastModified() == it.modified } && repo.delete(item.file)
                    }.getOrDefault(false) }
                    if (success) {
                        results = results.filterNot { it.first == item || it.second == item }
                        status = "${results.size} ${tr("pasangan")}"
                        changed()
                    } else status = tr("Gagal menghapus file")
                    deleting = false
                    target = null
                }
            }) { Text(tr("Hapus")) }
        }, dismissButton = { TextButton({ target = null }, enabled = !deleting) { Text(tr("Batal")) } },
            title = { Text(tr("Pindahkan ke Sampah?")) }, text = { Text(item.file.name) })
    }
}
