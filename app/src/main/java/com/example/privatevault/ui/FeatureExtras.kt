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
    var licenses by remember { mutableStateOf(false) }
    val licenseTitle = when (uiLanguage) {
        "en" -> "Licenses & credits"
        "es" -> "Licencias y créditos"
        "de" -> "Lizenzen und Quellen"
        "zh" -> "许可与致谢"
        "ja" -> "ライセンスと謝辞"
        else -> "Lisensi dan atribusi"
    }
    if (licenses) OfflineNotices(licenseTitle) { licenses = false }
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
        Text(tr("Dukungan & tips"), Modifier.weight(1f))
        Icon(Icons.Default.ChevronRight, null)
    }
    if (open) VaultDialog({ open = false }, title = { Text(tr("Dukungan & tips")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionRow(Icons.Default.Favorite, tr("Dukung Astra Vault")) { visit("https://sociabuzz.com/dywxsh") }
            ActionRow(Icons.Default.MenuBook, tr("Panduan fitur & tips")) { open = false; guide = true }
            ActionRow(Icons.Default.Language, tr("Situs resmi Astra Vault")) { visit("https://astravaultapp.pages.dev/#atas") }
            ActionRow(Icons.Default.HelpOutline, tr("Bantuan · FAQ")) { visit("https://astravaultapp.pages.dev/hubungi") }
            ActionRow(Icons.Default.Description, licenseTitle) { open = false; licenses = true }
        }
    }, confirmButton = { CancelButton(tr("Tutup")) { open = false } })
}

@Composable
private fun OfflineNotices(title: String, close: () -> Unit) {
    val assets = LocalContext.current.assets
    val docs = remember { listOf("NOTICE.txt", "components.txt", "Apache-2.0.txt") }
    var selected by remember { mutableIntStateOf(0) }
    AlertDialog(onDismissRequest = close,
        confirmButton = { CancelButton(tr("Tutup"), onClick = close) },
        title = { Text(title) },
        text = {
            Column {
                ScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) {
                    docs.forEachIndexed { index, label ->
                        Tab(selected = selected == index, onClick = { selected = index },
                            text = { Text(label.removeSuffix(".txt")) })
                    }
                }
                key(selected) {
                    val file = docs[selected]
                    val lines by produceState<List<String>?>(null, file) {
                        value = withContext(Dispatchers.IO) {
                            try { assets.open("licenses/$file").bufferedReader().use { it.readLines() } }
                            catch (_: java.io.IOException) { emptyList() }
                        }
                    }
                    when {
                        lines == null -> CircularProgressIndicator()
                        lines.isNullOrEmpty() -> Text(tr("File tidak dapat dibuka"))
                        else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                            items(lines.orEmpty()) { line ->
                                Text(line, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        })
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
                    Triple(Icons.Default.Compare, "Cari file duplikat", "Bandingkan gambar sebelum menghapus. Durasi sama belum tentu berarti video sama. Pulihkan pilihan yang keliru dari Sampah."),
                    Triple(Icons.Default.DeleteOutline, "Sampah", "Buka Sampah dari Beranda. Pilih file lalu tekan Pulihkan untuk mengembalikannya. Periksa kembali pilihan sebelum menghapus permanen. File di Sampah masih memakai ruang."),
                    Triple(Icons.Default.Storage, "Penyimpanan internal", "Lingkaran menunjukkan pemakaian seluruh ponsel. Biru muda untuk lainnya, biru tua untuk Astra Vault dan abu-abu untuk ruang kosong. File di Sampah tetap dihitung."),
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
                    androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.expandVertically(expandFrom = Alignment.Top), exit = androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Top)) {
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
                val vaultColor = Color(0xFF3676FD)
                val othersColor = Color(0xFF83DCFF)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxSize(),
                            color = Color(0xFF51D9C7), trackColor = Color(0x2851D9C7), strokeWidth = 3.dp)
                        Text("%.0f%%".format(fraction * 100), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = Color(0xFFD4FFF9), maxLines = 1)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(tr("Terpakai"), style = MaterialTheme.typography.labelLarge)
                        Text("%.1f / %.0f GB".format(used/1e9, total/1e9), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(tr("Tersedia") + " · %.1f GB".format((total-used)/1e9), fontSize = 12.sp, color = Color(0xFFCEDBF1))
                    }
                }
                Canvas(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
                    val otherWidth = size.width * ((used-app).toFloat()/total)
                    drawRect(Color(0xFF9CA8BC))
                    drawRect(othersColor,size = size.copy(width = otherWidth))
                    drawRect(vaultColor,topLeft = androidx.compose.ui.geometry.Offset(otherWidth,0f),
                        size = size.copy(width = size.width * (app.toFloat()/total)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Triple(tr("Lainnya"),othersColor,used-app),Triple("Astra Vault",vaultColor,app),Triple(tr("Kosong"),Color(0xFF9CA8BC),total-used)).forEach { (label,tint,n) ->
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
            ActionRow(Icons.Default.Compare, tr("Cari file duplikat")) { scan = true }
        }
    }
    if (scan) DuplicatePicker(repo, { scan = false }, changed)
}

private data class Sample(val file: VaultFile, val hash: String, val visual: Long?,
    val duration: Long, val bytes: Long, val modified: Long)

private fun videoDuration(repo: VaultRepository, file: VaultFile): Long =
    repo.videoChannel(file).use { channel ->
        channel.read(java.nio.ByteBuffer.allocate(1))
        val source = object : android.media.MediaDataSource() {
            @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
                channel.position(position).read(java.nio.ByteBuffer.wrap(buffer, offset, size))
            override fun getSize() = channel.size()
            override fun close() = Unit
        }
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(source)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally { reader.release() }
    }

private suspend fun fingerprint(repo: VaultRepository, f: VaultFile, checkExact: Boolean,
                                edits: android.content.SharedPreferences.Editor): Sample {
    val modified = f.file.lastModified()
    val bytes = f.file.length()
    val key = repo.indexKey(f.file)
    val cached = repo.duplicateIndex.getString(key,null)?.split('|')
    var sha = cached?.firstOrNull().orEmpty()
    // Old media needs a full read only once and only if another file has the same size.
    if (checkExact && sha.isEmpty()) {
        val digest = MessageDigest.getInstance("SHA-256")
        repo.shareInput(f).use { source ->
            val block = ByteArray(65536)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = source.read(block)
                if (n < 0) break
                digest.update(block,0,n)
            }
        }
        sha = android.util.Base64.encodeToString(digest.digest(),2)
    }
    val duration = cached?.getOrNull(1)?.toLongOrNull() ?: if (f.type == MediaType.VIDEO)
        runCatching { videoDuration(repo,f) }.getOrDefault(0L) else 0L
    val visual = if (cached != null) cached.getOrNull(2)?.toLongOrNull()
        else runCatching { repo.thumb(f)?.let { repo.visualHash(it) } }.getOrNull()
    if (cached == null || sha != cached.first()) {
        check(repo.indexKey(f.file) == key)
        edits.putString(key,"$sha|$duration|${visual ?: ""}")
    }
    return Sample(f,sha,visual,duration,bytes,modified)
}

private data class DuplicateGroup(val rank: Int, val entries: List<Sample>)

private suspend fun groupedCopies(samples: List<Sample>): List<DuplicateGroup> {
    val groups = mutableListOf<DuplicateGroup>()
    for (files in samples.groupBy { it.file.type }.values) {
        val remaining = files.toMutableSet()
        for (batch in files.filter { it.hash.isNotEmpty() }.groupBy { it.hash }.values) {
            if (batch.size > 1) {
                groups.add(DuplicateGroup(3,batch))
                batch.forEach { remaining.remove(it) }
            }
        }
        // At most seven differing bits guarantees at least one equal byte in the same position.
        val bands = mutableMapOf<Int,MutableList<MutableList<Sample>>>()
        val clusters = mutableListOf<MutableList<Sample>>()
        for (item in remaining) {
            currentCoroutineContext().ensureActive()
            val bits = item.visual ?: continue
            fun band(i: Int) = i*256 + ((bits ushr (i*8)).toInt() and 255)
            val cluster = (0..7).asSequence().flatMap { bands[band(it)].orEmpty().asSequence() }
                .firstOrNull { java.lang.Long.bitCount(it.first().visual!! xor bits) <= 7 }
            if (cluster != null) cluster.add(item) else {
                val fresh = mutableListOf(item)
                clusters.add(fresh)
                for (i in 0..7) bands.getOrPut(band(i)) { mutableListOf() }.add(fresh)
            }
        }
        for (batch in clusters.filter { it.size > 1 }) {
            groups.add(DuplicateGroup(2,batch))
            batch.forEach { remaining.remove(it) }
        }
        var batch = mutableListOf<Sample>()
        for (video in remaining.filter { it.duration > 0 }.sortedBy { it.duration }) {
            if (batch.isNotEmpty() && video.duration - batch.first().duration > 250) batch = mutableListOf()
            batch.add(video)
            if (batch.size == 2) groups.add(DuplicateGroup(1,batch))
        }
    }
    return groups.sortedByDescending { it.rank }
}

@Composable
private fun DuplicatePicker(repo: VaultRepository, close: () -> Unit, changed: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var mode by remember { mutableIntStateOf(-1) }
    var progress by remember { mutableIntStateOf(0) }
    val results = remember(groups,mode) {
        groups.filter { mode == 2 || it.entries.first().file.type == (if (mode == 0) MediaType.PHOTO else MediaType.VIDEO) }
    }
    val counts = remember(groups) {
        val candidates = groups.filter { it.rank >= 2 }
        val photos = candidates.count { it.entries.first().file.type == MediaType.PHOTO }
        listOf(photos, candidates.size - photos, candidates.size)
    }
    var target by remember { mutableStateOf<List<Sample>?>(null) }
    val selected = remember { mutableStateMapOf<Sample,Boolean>() }
    fun choose(category: Int) {
        mode = category
        selected.clear()
        for (group in groups) {
            val photo = group.entries.first().file.type == MediaType.PHOTO
            if (group.rank >= 2 && (category == 2 || (category == 0) == photo))
                group.entries.drop(1).forEach { selected[it] = true }
        }
    }
    fun toggle(sample: Sample) {
        val group = results.firstOrNull { sample in it.entries } ?: return
        if (selected.remove(sample) == null) {
            if (group.entries.any { it != sample && it !in selected }) selected[sample] = true
            else status = tr("Sisakan satu file per grup")
        }
    }
    var preview by remember { mutableStateOf<Sample?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(repo) {
        try {
            val files = withContext(Dispatchers.IO) { repo.allFiles().filter {
                it.type == MediaType.PHOTO || it.type == MediaType.VIDEO
            } }
            val known = mutableListOf<Sample>()
            var skipped = 0
            withContext(Dispatchers.IO) {
                val sizes = files.groupingBy { it.type to it.file.length() }.eachCount()
                for (chunk in files.chunked(64)) {
                    val edits = repo.duplicateIndex.edit()
                    try {
                        for (file in chunk) {
                            ensureActive()
                            val index = known.size + skipped
                            if (index % 16 == 0) status = "${index + 1} / ${files.size}"
                            try {
                                val exact = (sizes[file.type to file.file.length()] ?: 0) > 1
                                known.add(fingerprint(repo, file, exact, edits))
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { skipped++ }
                        }
                    } finally { edits.apply() }
                }
            }
            groups = withContext(Dispatchers.Default) {
                val root = repo.rootFolder()
                val priority = compareBy<Sample> { it.file.file.parentFile == root }
                    .thenByDescending { it.bytes }.thenBy { it.modified }.thenBy { it.file.file.path }
                groupedCopies(known).map { it.copy(entries = it.entries.sortedWith(priority)) }
            }
            status = if (skipped == 0) "" else "${tr("Dilewati")} $skipped"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = tr("Gagal membaca file") }
        finally { scanning = false }
    }
    val ctx = LocalContext.current
    fun bytes(n: Long) = android.text.format.Formatter.formatShortFileSize(ctx,n)
    VaultDialog({ if (!deleting) close() }, {
        if (selected.isNotEmpty()) Button({ target = selected.keys.toList() },enabled = !deleting) {
            Icon(Icons.Default.DeleteOutline,null)
            Text(tr("Hapus") + " ${selected.size} · " + bytes(selected.keys.sumOf { it.bytes }))
        } else TextButton(close) { Text(tr("Tutup")) }
    }, dismissButton = if (selected.isEmpty()) null else ({ TextButton({ selected.clear() },enabled = !deleting) { Text(tr("Batal")) } }),
        title = { Text(tr("Cari file duplikat")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.isNotEmpty()) Text(status)
                if (mode == -1) {
                    Text(tr("Grup duplikat"), color = Muted)
                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                    listOf("Foto","Video","Semua").forEachIndexed { i,label ->
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Card2)
                            .clickable(enabled = !scanning) { choose(i) }.padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(label),Modifier.weight(1f),fontWeight = FontWeight.SemiBold)
                            Text(if (scanning) "…" else counts[i].toString(),color = Accent)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ mode = -1; selected.clear() }, enabled = !deleting) { Text(tr("Kembali")) }
                        Text("${tr("Grup duplikat")} · ${counts[mode]}", fontSize = 13.sp)
                    }
                    if (results.isEmpty() && status.isEmpty()) Text(tr("Tidak ada duplikat"))
                    LazyColumn(Modifier.heightIn(max = 440.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(results) { group ->
                            Column {
                                val label = when(group.rank) { 3 -> "Identik"; 2 -> "Mirip"; else -> "Durasi sama" }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${group.entries.size} · "+tr(label), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                    TextButton({
                                        if (group.entries.any { it in selected }) group.entries.forEach { selected.remove(it) }
                                        else group.entries.drop(1).forEach { selected[it] = true }
                                    }) { Text(tr(if (group.entries.any { it in selected }) "Batal" else "Pilih grup")) }
                                }
                                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(group.entries,key = { it.file.file.path }) { sample ->
                                        Box(Modifier.fillParentMaxWidth(.47f).aspectRatio(1f)) {
                                            Thumb(repo,sample.file,Modifier.fillMaxSize(),onLongClick = { toggle(sample) }) { preview = sample }
                                            Text(bytes(sample.bytes),color = Color.White,fontSize = 11.sp,
                                                modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).background(Color.Black.copy(.66f),CircleShape).padding(5.dp))
                                            if (sample == group.entries.first() && sample !in selected) {
                                                Text(tr("Disimpan"),color = Color.White, fontSize = 11.sp,
                                                    modifier = Modifier.align(Alignment.TopStart).background(Color(0xE025568C),CircleShape).padding(5.dp))
                                            }
                                            Checkbox(sample in selected,{ toggle(sample) },Modifier.align(Alignment.TopEnd).background(Color.Black.copy(.35f),CircleShape),
                                                colors = CheckboxDefaults.colors(uncheckedColor = Color.White))
                                        }
                                    }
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
                if (sample.file.type == MediaType.VIDEO) { opened = sample.file.file; return@LaunchedEffect }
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
                    IconButton({ preview = null; target = listOf(sample) }) {
                        Icon(Icons.Default.DeleteOutline, tr("Hapus"), tint = Color.White)
                    }
                }
                Text(sample.file.name,color = Color.White,modifier = Modifier.padding(horizontal = 16.dp))
                val parent = sample.file.file.parentFile
                Text((if (parent == repo.rootFolder()) tr("Utama") else parent?.name.orEmpty()) + " · " + bytes(sample.bytes),
                    color = Color.LightGray,modifier = Modifier.padding(16.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val file = opened
                    if (failed) Text(tr("File tidak dapat dibuka"), color = Color.White)
                    else if (file == null) CircularProgressIndicator()
                    else if (sample.file.type == MediaType.VIDEO) {
                        var controls by remember { mutableStateOf(true) }
                        VideoPlayer(Uri.fromFile(file), file.path, true, controls, { controls = it }, false, {}, repo to sample.file)
                    } else ZoomImage(file)
                }
            }
        }
    }
    target?.let { batch ->
        VaultDialog({ if (!deleting) target = null }, {
            TextButton(enabled = !deleting,onClick = {
                progress = 0
                deleting = true
                scope.launch {
                    val removed = withContext(Dispatchers.IO) {
                        fun intact(s: Sample) = s.file.file.isFile && s.file.file.length() == s.bytes &&
                            s.file.file.lastModified() == s.modified
                        val requested = batch.toHashSet()
                        val safe = results.filter { group ->
                            group.entries.any { it in requested } &&
                                group.entries.any { it !in requested && intact(it) }
                        }.flatMap { it.entries }.toHashSet()
                        batch.filterIndexed { index, item ->
                            val ok = runCatching { item in safe && intact(item) && repo.delete(item.file) }.getOrDefault(false)
                            progress = (index + 1) * 100 / batch.size
                            ok
                        }.toSet()
                    }
                    groups = groups.map { it.copy(entries = it.entries.filterNot(removed::contains)) }.filter { it.entries.size > 1 }
                    selected.clear()
                    status = if (removed.size == batch.size) "" else tr("Sebagian file tidak dapat dihapus")
                    if (removed.isNotEmpty()) changed()
                    deleting = false
                    target = null
                }
            }) {
                if (deleting) {
                    CircularProgressIndicator(Modifier.size(18.dp),strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("$progress%")
                } else Text(tr("Hapus"))
            }
        }, dismissButton = { TextButton({ target = null }, enabled = !deleting) { Text(tr("Batal")) } },
            title = { Text(tr("Pindahkan ke Sampah?")) }, text = {
                Text("${batch.size} file · " + bytes(batch.sumOf { it.bytes }) + "\n" +
                    tr("Periksa pilihan. Durasi sama atau gambar mirip belum tentu duplikat."))
            })
    }
}
