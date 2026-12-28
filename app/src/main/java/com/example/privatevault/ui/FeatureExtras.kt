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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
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
    AlertDialog(close, { CancelButton(tr("Tutup"), onClick = close) },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 1f), tonalElevation = 0.dp, title = { Text(tr("Panduan fitur & tips")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var expanded by remember { mutableStateOf<String?>(null) }
                val topics = listOf(
                    Triple(Icons.Default.Lock, "PIN & biometrik", "Masukkan PIN dua kali saat menyiapkan brankas. Di Pengaturan, aktifkan biometrik jika tersedia dan pilih waktu kunci otomatis. Jangan bagikan PIN."),
                    Triple(Icons.Default.Add, "Impor file", "Di Beranda, buat folder lalu tekan +. Tentukan folder tujuan, pilih file, dan tunggu progres selesai. Aktifkan pemindahan file asli hanya jika kamu ingin menghapus sumber setelah impor."),
                    Triple(Icons.Default.Folder, "Folder saya", "Tekan lama kartu folder untuk melihat tindakan. Di Lihat semua, geser folder ke kanan untuk mengedit atau menghapus. Gunakan Pilih beberapa untuk mengelola beberapa folder sekaligus."),
                    Triple(Icons.Default.Search, "Pencarian & tag", "Cari nama folder, nama file atau tag. Untuk menandai banyak foto, pilih file, buka menu titik tiga dan pilih Tag. Gunakan kembali tag yang sama untuk koleksi lain."),
                    Triple(Icons.Default.Favorite, "Favorit", "Ketuk hati pada file untuk menambahkannya ke Favorit. Ketuk lagi untuk melepas tanda tanpa menghapus file."),
                    Triple(Icons.Default.ContentCopy, "Salin & pindahkan", "Tekan lama file lalu tandai pilihan lain. Gunakan Salin dan tempel di tujuan untuk membuat salinan. Gunakan Pindahkan file untuk mengganti lokasi ke Utama atau folder lain."),
                    Triple(Icons.Default.FileDownload, "Ekspor ke Downloads", "Pilih file dan tekan Ekspor. Periksa opsi pemindahan sebelum menyetujui. File hasil ekspor bisa dibuka di luar brankas."),
                    Triple(Icons.Default.MenuBook, "Komik & PDF", "Buka dokumen, lalu ketuk layar untuk melihat kontrol. Pilih geser samping atau gulir. Gunakan gembok untuk membatasi pergantian komik. Tombol unduh halaman menyimpan satu atau semua halaman yang didukung."),
                    Triple(Icons.Default.OpenInNew, "Buka dari galeri", "Di galeri atau pengelola file, pilih Buka dengan atau Bagikan lalu Astra Vault. Pratinjau eksternal tidak otomatis mengimpor file atau membuka isi brankas."),
                    Triple(Icons.Default.Edit, "Latar kartu", "Ketuk pensil di kartu. Pilih foto, GIF, WebP atau video. Geser kedua ujung kuning untuk memangkas video hingga 8 detik. Geser bagian tengah untuk memindahkan rentang. Cubit dan geser gambar untuk mengatur bingkai, lalu simpan."),
                    Triple(Icons.Default.Sort, "Urutkan", "Buka Folder saya, lalu pilih ikon urutan. Folder baru muncul di kiri sampai Beranda disegarkan atau ditinggalkan."),
                    Triple(Icons.Default.ZoomIn, "Video", "Cubit dengan dua jari untuk memperbesar tanpa jeda. Ketuk dua kali saat diperbesar untuk kembali."),
                    Triple(Icons.Default.Share, "Quick Share", "Pilih Utama atau folder. Centang file, kembali untuk memilih dari folder lain, lalu tekan Kirim. Berikan password secara terpisah."),
                    Triple(Icons.Default.Compare, "Cari duplikat", "Bandingkan gambar sebelum menghapus. Durasi sama belum tentu berarti video sama. Pulihkan pilihan yang keliru dari Sampah."),
                    Triple(Icons.Default.DeleteOutline, "Sampah", "Buka Sampah dari Beranda. Pilih file lalu tekan Pulihkan untuk mengembalikannya. Periksa kembali pilihan sebelum menghapus permanen. File di Sampah masih memakai ruang."),
                    Triple(Icons.Default.Storage, "Penyimpanan internal", "Lingkaran menunjukkan pemakaian seluruh ponsel. Batang membagi ruang terpakai menjadi data Astra Vault dan lainnya. File di Sampah tetap dihitung."),
                    Triple(Icons.Default.Bluetooth, "Bluetooth", "Berikan izin perangkat sekitar. Pada penerima, buat ID dan tekan Terima. Pengirim memilih ID tersebut lalu file. Tetap buka aplikasi di kedua perangkat hingga transfer selesai."),
                    Triple(Icons.Default.Security, "Privasi layar", "Pengaturan tangkap layar berlaku untuk brankas. Izinkan hanya saat diperlukan lalu matikan lagi. Periksa latar dan isi layar sebelum merekam."),
                    Triple(Icons.Default.Settings, "Tema & bahasa", "Di Pengaturan, ubah tema dan warna aksen. Buka Bahasa untuk memilih bahasa tampilan. Nama file dan tag tetap sesuai tulisanmu."),
                    Triple(Icons.Default.SystemUpdate, "Pembaruan", "Pada versi resmi, periksa pembaruan di Pengaturan. Tunggu verifikasi sebelum menekan Instal. Pakai situs resmi bila unduhan gagal. Beta dan rilis memiliki data yang terpisah."),
                    Triple(Icons.Default.Restore, "Pemulihan", "Pilih file .dhikabak dan masukkan password cadangan. Tunggu hingga selesai dan periksa file. Pisahkan cadangan folder pilihan dari cadangan utama."),
                    Triple(Icons.Default.Backup, "Backup", "Simpan cadangan di lokasi terpisah dan periksa bahwa salinannya bisa dipulihkan.")
                )
                topics.forEach { (icon, title, hint) ->
                    val shown = expanded == title
                    Row(Modifier.fillMaxWidth().clickable { expanded = if (shown) null else title }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = MaterialTheme.shapes.medium, color = Accent.copy(alpha = .16f)) {
                            Icon(icon, null, Modifier.padding(10.dp), tint = Accent)
                        }
                        Text(tr(title), Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Bold)
                        Icon(if (shown) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                    androidx.compose.animation.AnimatedVisibility(shown) {
                        Text(tr(hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        })
}

@Composable
internal fun StoragePanel(repo: VaultRepository, changed: () -> Unit) {
    val ctx = LocalContext.current
    var scan by remember { mutableStateOf(false) }
    val stats by produceState<Triple<Long,Long,Long>?>(null, scan) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val id = android.os.storage.StorageManager.UUID_DEFAULT
                val manager = requireNotNull(ctx.getSystemService(android.app.usage.StorageStatsManager::class.java))
                val total = manager.getTotalBytes(id)
                val usage = manager.queryStatsForPackage(id, ctx.packageName, android.os.Process.myUserHandle())
                require(total > 0)
                val app = (usage.appBytes + usage.dataBytes).coerceIn(0L,total)
                val used = (total - manager.getFreeBytes(id)).coerceIn(app,total)
                Triple(app, used, total)
            }.getOrNull()
        }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = Color(0xFF101A35), contentColor = Color.White,
        border = BorderStroke(1.dp, Color(0xFF396080))) {
        Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(
            listOf(Color(0xFF123C51),Color(0xFF111D37),Color(0xFF282048)))).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Penyimpanan internal"), fontWeight = FontWeight.Bold)
            val data = stats
            if (data == null) Text(tr("Tidak tersedia")) else {
                val (app,used,total) = data
                val fraction = used.toFloat() / total
                val vaultColor = Color(0xFFC29AFF)
                val othersColor = Color(0xFF36FBE1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val inset = 4.dp.toPx()
                            for (width in listOf(13, 19, 26)) drawArc(othersColor.copy(alpha = .08f), -90f,
                                360f * fraction, false, androidx.compose.ui.geometry.Offset(inset,inset),
                                androidx.compose.ui.geometry.Size(size.width-2*inset,size.height-2*inset),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        CircularProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxSize(),
                            color = othersColor, trackColor = Color.White.copy(alpha = .16f), strokeWidth = 8.dp)
                        Text("%.0f%%".format(fraction * 100), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(tr("Terpakai"), style = MaterialTheme.typography.labelLarge)
                        Text("%.1f / %.0f GB".format(used/1e9, total/1e9), fontWeight = FontWeight.Bold)
                        Text(tr("Tersedia") + " · %.1f GB".format((total-used)/1e9), color = Color(0xFFCEDBF1))
                    }
                }
                Canvas(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape)) {
                    if (used > 0) {
                        drawRect(othersColor)
                        drawRect(vaultColor, size = size.copy(width = size.width * (app.toFloat() / used)))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Triple("Astra Vault",vaultColor,app),Triple(tr("Lainnya"),othersColor,used-app)).forEach { (label,tint,n) ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(tint, CircleShape))
                            Column(Modifier.padding(start = 6.dp)) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                                Text(android.text.format.Formatter.formatShortFileSize(ctx,n),fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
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

private data class DuplicateGroup(val rank: Int, val entries: List<Sample>)

// Keep exact copies together first. Similarity never relies on a chain of indirect matches.
private suspend fun groupedCopies(samples: List<Sample>): List<DuplicateGroup> {
    val groups = mutableListOf<DuplicateGroup>()
    var pending = samples
    for (rank in 3 downTo 1) {
        val buckets = mutableListOf<MutableList<Sample>>()
        for (item in pending) {
            currentCoroutineContext().ensureActive()
            val batch = buckets.firstOrNull { match(it.first(), item) == rank }
            if (batch == null) buckets.add(mutableListOf(item)) else batch.add(item)
        }
        buckets.filter { it.size >= 2 }.forEach { groups.add(DuplicateGroup(rank, it)) }
        pending = buckets.filter { it.size == 1 }.map { it.first() }
    }
    return groups
}

@Composable
private fun DuplicatePicker(repo: VaultRepository, close: () -> Unit, changed: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var target by remember { mutableStateOf<Sample?>(null) }
    var preview by remember { mutableStateOf<Sample?>(null) }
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
            var skipped = 0
            for ((index,file) in files.withIndex()) {
                status = "${index + 1} / ${files.size}"
                try { known.add(withContext(Dispatchers.IO) { fingerprint(repo, file) }) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { skipped++ }
            }
            results = withContext(Dispatchers.Default) { groupedCopies(known) }
            status = if (skipped == 0) "" else "${tr("Dilewati")} $skipped"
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
                    if (status.isNotEmpty()) Text(status)
                    if (results.isEmpty() && status.isEmpty()) Text(tr("Tidak ada duplikat"))
                    LazyColumn(Modifier.heightIn(max = 410.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        results.forEach { group ->
                            item {
                                val label = when (group.rank) { 3 -> "Identik"; 2 -> "Mirip"; else -> "Durasi sama" }
                                Text(tr(label) + " · " + group.entries.size, fontWeight = FontWeight.Bold, color = Accent)
                            }
                            items(group.entries.chunked(2)) { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { sample ->
                                        Column(Modifier.weight(1f)) {
                                            key(sample.file.file.path) {
                                                Thumb(repo, sample.file, Modifier.fillMaxWidth()) { preview = sample }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(android.text.format.Formatter.formatShortFileSize(LocalContext.current,sample.bytes),
                                                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                                                IconButton({ target = sample }) {
                                                    Icon(Icons.Default.DeleteOutline, tr("Hapus"))
                                                }
                                            }
                                        }
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        })
    preview?.let { sample ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { preview = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false,
                securePolicy = androidx.compose.ui.window.SecureFlagPolicy.Inherit)) {
            var opened by remember(sample) { mutableStateOf<java.io.File?>(null) }
            var failed by remember(sample) { mutableStateOf(false) }
            LaunchedEffect(sample) {
                var temp: java.io.File? = null
                try {
                    withContext(Dispatchers.IO) { temp = repo.open(sample.file) }
                    opened = temp
                    awaitCancellation()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                finally { temp?.delete() }
            }
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton({ preview = null }) { Icon(Icons.Default.Close, tr("Tutup"), tint = Color.White) }
                    IconButton({ preview = null; target = sample }) {
                        Icon(Icons.Default.DeleteOutline, tr("Hapus"), tint = Color.White)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val file = opened
                    if (failed) Text(tr("File tidak dapat dibuka"), color = Color.White)
                    else if (file == null) CircularProgressIndicator()
                    else if (sample.file.type == MediaType.VIDEO) {
                        var controls by remember { mutableStateOf(true) }
                        VideoPlayer(Uri.fromFile(file), file.path, true, controls, { controls = it }, false, {})
                    } else ZoomImage(file)
                }
            }
        }
    }
    target?.let { item ->
        VaultDialog({ if (!deleting) target = null }, {
            TextButton(enabled = !deleting, onClick = {
                deleting = true
                scope.launch {
                    val group = results.firstOrNull { item in it.entries }
                    val success = withContext(Dispatchers.IO) { runCatching {
                        fun intact(s: Sample) = s.file.file.isFile && s.file.file.length() == s.bytes &&
                            s.file.file.lastModified() == s.modified
                        intact(item) && group?.entries?.any { it != item && intact(it) } == true && repo.delete(item.file)
                    }.getOrDefault(false) }
                    if (success) {
                        results = results.map { it.copy(entries = it.entries - item) }.filter { it.entries.size > 1 }
                        status = ""
                        changed()
                    } else status = tr("Gagal menghapus file")
                    deleting = false
                    target = null
                }
            }) { Text(tr("Hapus")) }
        }, dismissButton = { TextButton({ target = null }, enabled = !deleting) { Text(tr("Batal")) } },
            title = { Text(tr("Pindahkan ke Sampah?")) }, text = {
                Thumb(repo, item.file, Modifier.fillMaxWidth()) {}
            })
    }
}
