package com.example.privatevault.ui

import android.app.Activity
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.privatevault.data.BackupPasswordPolicy
import com.example.privatevault.data.VaultRepository
import com.example.privatevault.data.VaultFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pekerjaan panjang (backup/pulihkan) dijalankan di scope tingkat aplikasi, bukan di layar,
 * sehingga tidak ikut batal saat layar berganti atau aplikasi terkunci otomatis.
 */
class TransferOps {
    var pendingOriginals by mutableStateOf<List<Uri>>(emptyList())
    var completed by mutableIntStateOf(0)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    var title by mutableStateOf<String?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var detail by mutableStateOf("")
        private set
    var result by mutableStateOf<String?>(null)
    var progressVisible by mutableStateOf(true)

    val running: Boolean get() = title != null
    fun hideProgress() { progressVisible = false }
    fun showProgress() { progressVisible = true }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun start(title: String, onDone: () -> Unit = {}, cleanup: () -> Unit = {}, block: suspend (report: (Float, String) -> Unit) -> String) {
        if (running) { cleanup(); showProgress(); return }
        this.title = title; progress = 0f; detail = ""; result = null; progressVisible = true
        job = scope.launch(start = kotlinx.coroutines.CoroutineStart.ATOMIC) {
            val message = try {
                block { p, d -> progress = p.coerceIn(0f, 1f); detail = d }
            } catch (e: CancellationException) {
                tr("Dibatalkan.")
            } catch (e: com.example.privatevault.data.WrongBackupPasswordException) {
                tr("Gagal: password yang kamu masukan salah")
            } catch (e: Exception) {
                "${tr("Gagal")}: ${e.message?.let { tr(it) } ?: e.javaClass.simpleName}"
            }
            runCatching { cleanup() }
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                this@TransferOps.title = null
                completed++
                result = message
                onDone()
            }
        }
    }

    fun cancel() { job?.cancel() }
}

val Ops = TransferOps()
val PreviewOps = TransferOps()
internal var allowCapture by mutableStateOf(false)

internal fun <T> deleteBatch(
    targets: List<T>, title: String, name: (T) -> String,
    remove: (T) -> Boolean, onDone: () -> Unit
) {
    if (targets.isEmpty()) return
    Ops.start(title, onDone = onDone) { report ->
        var deleted = 0
        targets.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            val detail = "${index + 1} ${tr("dari")} ${targets.size} · ${name(item)}"
            report(index.toFloat() / targets.size, detail)
            if (runCatching { remove(item) }.getOrDefault(false)) deleted++
            report((index + 1f) / targets.size, detail)
        }
        "$deleted ${tr("dari")} ${targets.size} ${tr("file berhasil diproses.")}"
    }
}

internal fun trashFiles(repo: VaultRepository, files: List<VaultFile>, onDone: () -> Unit) =
    deleteBatch(files, tr("Memindahkan ke Sampah"), { it.name }, repo::delete, onDone)

internal fun trashFolders(repo: VaultRepository, folders: List<java.io.File>, onDone: () -> Unit) {
    Ops.start(tr("Menghapus folder"), onDone = onDone) { report ->
        var removed = 0
        val job = currentCoroutineContext()
        folders.forEachIndexed { index, dir ->
            job.ensureActive()
            if (repo.deleteFolder(dir) { done, total, filename ->
                    job.ensureActive()
                    report((index + done.toFloat() / total) / folders.size,
                        "${dir.name} · ${done + 1} ${tr("dari")} $total · $filename")
                }) removed++
            report((index + 1f) / folders.size, dir.name)
        }
        "$removed ${tr("dari")} ${folders.size} ${tr("folder dihapus.")}"
    }
}

internal fun importInto(repo: VaultRepository, folder: java.io.File, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val move = repo.moveOriginals
    Ops.start("Mengimpor file") { report ->
        val job = currentCoroutineContext()[Job]
        val r = repo.import(folder, uris, move, shouldContinue = { job?.isActive == true }, onBytes = report) { done, total, name ->
            val count = "$done ${tr("dari")} $total"
            report(done.toFloat() / total.coerceAtLeast(1), if (name.isBlank()) count else "$count · $name")
        }
        if (r.undeleted.isNotEmpty()) Ops.pendingOriginals = r.undeleted
        buildList {
            add("${r.imported} ${tr("file diamankan")}")
            if (r.originalsDeleted > 0) add("${r.originalsDeleted} ${tr("file asli dihapus dari perangkat")}")
            if (r.skipped > 0) add("${r.skipped} ${tr("dilewati (format tidak didukung atau gagal dibaca)")}")
            if (r.cancelled) add(tr("Impor dibatalkan. File yang belum diproses tetap di perangkat."))
        }.joinToString("\n")
    }
}

/**
 * Meminta folder tujuan, lalu mengekspor salinan file terpilih tanpa mengubah isi brankas.
 */
@Composable
fun rememberExportUi(repo: VaultRepository, onChanged: () -> Unit = {}, onStarted: () -> Unit = {}): (List<VaultFile>) -> Unit {
    val onChangedNow by rememberUpdatedState(onChanged)
    val started by rememberUpdatedState(onStarted)
    var pending by remember { mutableStateOf<List<VaultFile>?>(null) }
    pending?.let { files ->
        var move by remember { mutableStateOf(false) }
        VaultDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr("Ekspor ke Downloads")) },
            text = { Column {
                Text("${files.size} ${tr("file akan disalin ke Downloads/Astra Vault dan dapat dilihat di luar brankas.")}")
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().toggleable(move, role = androidx.compose.ui.semantics.Role.Checkbox,
                    onValueChange = { move = it }).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(move, null)
                    Text(tr("Hapus dari brankas setelah berhasil disalin"), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                }
            } },
            confirmButton = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        val chosen = pending.orEmpty()
                        pending = null
                        if (chosen.isNotEmpty() && !Ops.running) {
                            Ops.start(if (move) tr("Memindahkan file") else tr("Menyalin file"), onDone = { onChangedNow() }) { report ->
                                val job = currentCoroutineContext()
                                val result = withContext(Dispatchers.IO) {
                                    repo.exportToDownloads(chosen, move, shouldContinue = { job[Job]?.isActive == true }) { done, total, name ->
                                        report(if (total == 0) 1f else done.toFloat() / total, "$done ${tr("dari")} $total · $name")
                                    }
                                }
                                "${tr("Selesai")}: ${result.exported} ${tr("file")} ${if (move) tr("dipindahkan") else tr("disalin")} → Downloads/Astra Vault" +
                                    (if (result.failed > 0) ". ${result.failed} ${tr("gagal dan tetap tersimpan di brankas.")}" else ".") +
                                    (if (result.cancelled) tr(" Proses dibatalkan; file yang belum diproses tetap di brankas.") else "")
                            }
                            started()
                        }
                    }, modifier = Modifier.weight(1f), shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) { Text(if (move) tr("Pindahkan") else tr("Salin")) }
                }
            },
            dismissButton = { OutlinedButton(onClick = { pending = null }, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) { Text(tr("Batal")) } }
        )
    }
    return remember {
        { files: List<VaultFile> -> if (Ops.running) Ops.showProgress() else if (files.isNotEmpty()) pending = files.toList() }
    }
}

/** Dialog progres + hasil untuk pekerjaan di [Ops]. Dipasang sekali di level atas aplikasi. */
@Composable
fun OpsHost(ops: TransferOps = Ops) {
    if (ops === Ops) {
        val remove = rememberOriginalsRemover()
        LaunchedEffect(ops.pendingOriginals, ops.running) {
            if (!ops.running && ops.pendingOriginals.isNotEmpty()) {
                val uris = ops.pendingOriginals
                ops.pendingOriginals = emptyList()
                remove(uris)
            }
        }
    }
    val title = ops.title
    val result = ops.result
    val view = LocalView.current
    DisposableEffect(title != null) {
        view.keepScreenOn = title != null // jaga layar tetap menyala selama backup/pemulihan
        onDispose { view.keepScreenOn = false }
    }
    val shown = androidx.compose.animation.core.animateFloatAsState(
        if (title == null) 0f else ops.progress, androidx.compose.animation.core.tween(120), label = "Transfer progress")
    if (title != null && ops.progressVisible) {
        VaultDialog(onDismissRequest = {}, title = {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(tr(title), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                IconButton(onClick = { ops.hideProgress() }) { Icon(Icons.Default.Close, tr("Sembunyikan")) }
            }
        },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { shown.value }, modifier = Modifier.fillMaxWidth(), color = Accent)
                    Text("${(shown.value * 100).toInt()}% · ${ops.detail}", color = Muted, fontSize = 13.sp, maxLines = 2)
                    Text(tr("Jangan tutup aplikasi sampai selesai."), color = Muted, fontSize = 12.sp)
                }
            },
            confirmButton = {
                Button(onClick = { ops.hideProgress() }, modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp)) { Text(tr("Sembunyikan"), maxLines = 1) }
            },
            dismissButton = { CancelButton(tr("Batalkan")) { ops.cancel() } })
    } else if (title != null) {
        ProgressChip("$title · ${ops.detail}", shown.value) { ops.showProgress() }
    } else if (result != null) {
        VaultDialog(onDismissRequest = { ops.result = null }, title = { Text(if (result.startsWith(tr("Gagal"))) tr("Gagal") else tr("Selesai")) }, text = { Text(result, color = MaterialTheme.colorScheme.onSurface) },
            confirmButton = {
                ConfirmButton("OK") { ops.result = null }
            })
    }
}

/** Dialog password. Untuk membuat backup ([confirm] = true) password harus diketik dua kali. */
@Composable
internal fun PasswordDialog(title: String, message: String, confirm: Boolean, done: (String?) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    val hide = if (visible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation()
    val eye: @Composable () -> Unit = {
        IconButton(onClick = { visible = !visible }) {
            Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                if (visible) tr("Sembunyikan password") else tr("Lihat password"))
        }
    }
    val kb = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password)
    VaultDialog(onDismissRequest = { done(null) }, secure = true, title = { Text(tr(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, color = Muted, fontSize = 13.sp)
                if (confirm) Text(tr("Password minimal 12 karakter"), color = Muted, fontSize = 12.sp)
                OutlinedTextField(pw, { pw = it; error = null }, label = { Text(tr("Password backup")) }, singleLine = true, visualTransformation = hide, trailingIcon = eye, keyboardOptions = kb)
                if (confirm) OutlinedTextField(pw2, { pw2 = it; error = null }, label = { Text(tr("Ulangi password")) }, singleLine = true, visualTransformation = hide, trailingIcon = eye, keyboardOptions = kb)
                error?.let { Text(it, color = androidx.compose.ui.graphics.Color(0xFFFF6B73), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            ConfirmButton(if (confirm) tr("Lanjut") else tr("Pulihkan")) {
                when {
                    confirm && !BackupPasswordPolicy.acceptsNew(pw) -> error = tr("Password minimal 12 karakter")
                    confirm && pw != pw2 -> error = tr("Kedua password tidak sama")
                    pw.isEmpty() -> error = tr("Masukkan password")
                    else -> done(pw)
                }
            }
        },
        dismissButton = { CancelButton(tr("Batal")) { done(null) } })
}

class BackupUi(val startBackup: () -> Unit, val startRestore: () -> Unit, val startFolders: (Set<java.io.File>) -> Unit)

/** Menyiapkan alur "Buat Backup" dan "Pulihkan Backup" (picker + password + proses). Dipakai di Pengaturan dan Beranda. */
@Composable
fun rememberBackupUi(repo: VaultRepository, onChanged: () -> Unit): BackupUi {
    val app = LocalContext.current.applicationContext
    var backupDlg by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val documents = checkNotNull(LocalDocuments.current)
    val onChangedNow by rememberUpdatedState(onChanged)

    var folders by remember { mutableStateOf<Set<java.io.File>?>(null) }

    fun runBackup(uri: Uri, pw: String) {
        val selected = folders
        Ops.start(tr("Membuat backup")) { report ->
            val job = currentCoroutineContext()
            val plan = repo.planBackup(selected)
            val count = try {
                val out = app.contentResolver.openOutputStream(uri, "w") ?: throw IOException(tr("Tidak bisa menulis backup"))
                BufferedOutputStream(out, 65536).use {
                    repo.backupTo(it, pw.toCharArray(), report, plan) { job.ensureActive() }
                }
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                throw e
            }
            job.ensureActive()
            repo.recordBackup(plan)
            "$count ${tr("file dicadangkan. Jika memakai Drive, tunggu hingga sinkronisasi selesai.")}"
        }
    }

    fun runRestore(uri: Uri, pw: String) {
        Ops.start("Memulihkan backup", onDone = { onChangedNow() }) { report ->
            val job = currentCoroutineContext()
            val input = app.contentResolver.openInputStream(uri) ?: throw IOException(tr("Tidak bisa membaca file backup"))
            input.use { raw ->
                val r = repo.restoreFrom(BufferedInputStream(raw, 64 * 1024), pw.toCharArray(), report) { job.ensureActive() }
                "${tr("Pemulihan selesai.")}\n${r.restored} ${tr("file dipulihkan")}" + if (r.skipped > 0) ", ${r.skipped} ${tr("dilewati (sudah ada atau tidak valid).")}" else "."
            }
        }
    }

    LaunchedEffect(documents.restore) {
        val uri = documents.restore
        if (uri != null) {
            val problem = withContext(Dispatchers.IO) {
                try {
                    val name = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    when {
                        name?.endsWith(".dhikabak", ignoreCase = true) != true -> tr("Pilih file dengan ekstensi .dhikabak.")
                        app.contentResolver.openInputStream(uri)?.use {
                            val bytes = ByteArray(8)
                            java.io.DataInputStream(it).readFully(bytes)
                            bytes.contentEquals("DHIKABK1".toByteArray(Charsets.US_ASCII))
                        } != true -> tr("Isi file bukan backup Astra Vault.")
                        else -> null
                    }
                } catch (_: Exception) { tr("Backup tidak lengkap atau tidak dapat dibaca.") }
            }
            documents.restore = null
            if (problem == null) restoreUri = uri
            else android.widget.Toast.makeText(app, problem, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    if (backupDlg) PasswordDialog(if (folders == null) "Buat Backup" else tr("Backup folder terpilih"),
        if (folders == null) tr("Simpan sebagai file baru di perangkat atau pilih Drive jika tersedia. Simpan password untuk pemulihan.")
        else tr("Pilih lokasi terpisah dari backup utama agar tidak tertimpa. Password diperlukan saat memulihkan."), true) { pw ->
        backupDlg = false
        if (pw != null) {
            val name = "AstraVault-${if (folders == null) "full" else "folders"}-${System.currentTimeMillis()}.dhikabak"
            documents.choose(ActivityResultContracts.CreateDocument("application/octet-stream"), name) { uri ->
                if (uri != null) runBackup(uri, pw)
            }
        }
    }
    restoreUri?.let { uri ->
        PasswordDialog("Pulihkan Backup", tr("Masukkan password yang dipakai saat backup dibuat."), false) { pw ->
            restoreUri = null
            if (pw != null) runRestore(uri, pw)
        }
    }
    return remember {
        BackupUi(
            startBackup = { if (!Ops.running) { folders = null; backupDlg = true } },
            startFolders = { if (!Ops.running && it.isNotEmpty()) { folders = it; backupDlg = true } },
            startRestore = { if (!Ops.running) { documents.choose(ActivityResultContracts.OpenDocument(), arrayOf("*/*")) { documents.restore = it } } })
    }
}

/**
 * Picker file yang meminta izin TULIS, supaya file asli bisa dihapus setelah diamankan ke brankas
 * (memindahkan, bukan menyalin).
 */
class PickDocsForMove : ActivityResultContract<Array<String>, List<Uri>>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (intent == null || resultCode != Activity.RESULT_OK) return emptyList()
        val out = mutableListOf<Uri>()
        intent.data?.let { out.add(it) }
        intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { out.add(it) } }
        return out.distinct()
    }
}

/** Ubah URI dokumen "Galeri" (media provider) menjadi URI MediaStore agar bisa dihapus lewat permintaan sistem. */
private fun mediaStoreUri(uri: Uri): Uri? {
    if (uri.authority != "com.android.providers.media.documents") return null
    val parts = runCatching { DocumentsContract.getDocumentId(uri).split(":", limit = 2) }.getOrNull() ?: return null
    val id = parts.getOrNull(1)?.toLongOrNull() ?: return null
    val base = when (parts[0]) {
        "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else -> return null
    }
    return ContentUris.withAppendedId(base, id)
}

/**
 * Cadangan untuk file asli yang tidak bisa dihapus langsung: di Android 11+ minta izin penghapusan lewat dialog sistem
 * (satu kali untuk semua file). Jika tetap tidak bisa, beri tahu pengguna agar menghapus manual.
 */
@Composable
fun rememberOriginalsRemover(): (List<Uri>) -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    return remember {
        { uris: List<Uri> ->
            fun manual() = android.widget.Toast.makeText(ctx,
                "${uris.size} ${tr("file asli belum terhapus (lokasinya tidak mengizinkan). Hapus manual lewat Galeri/File.")}", android.widget.Toast.LENGTH_LONG).show()
            val media = uris.mapNotNull { mediaStoreUri(it) }
            if (android.os.Build.VERSION.SDK_INT < 30 || media.isEmpty()) manual() else {
                val started = runCatching {
                    val sender = MediaStore.createDeleteRequest(ctx.contentResolver, media).intentSender
                    launcher.launch(IntentSenderRequest.Builder(sender).build())
                }.isSuccess
                if (!started) manual()
            }
            Unit
        }
    }
}
