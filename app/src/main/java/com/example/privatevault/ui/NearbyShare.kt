@file:Suppress("MissingPermission")
package com.example.privatevault.ui

import android.bluetooth.*
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

private val serviceId = UUID.fromString("12c3e672-e595-41c9-a898-80efcce677ab")
private const val maxBytes = 100L * 1024 * 1024
private val validId = Regex("[A-Za-z0-9_-]{2,24}")
private data class Offer(val from: String, val name: String, val bytes: Long, val answer: CompletableDeferred<Uri?>)

private fun copyExact(input: InputStream, output: OutputStream, length: Long, progress: (Int) -> Unit) {
    val block = ByteArray(32768)
    var left = length
    var last = -1
    while (left > 0) {
        val count = input.read(block, 0, minOf(left, block.size.toLong()).toInt())
        if (count <= 0) throw EOFException()
        output.write(block, 0, count)
        left -= count
        val percent = ((length - left) * 100 / length).toInt()
        if (percent != last) progress(percent)
        last = percent
    }
    output.flush()
}

private fun displayName(raw: String) = raw.filter { it.isLetterOrDigit() || it in " ._-" }
    .take(100).trim(' ', '.').ifBlank { "dhika.bin" }

// Only accept paired peers using authenticated RFCOMM. Never scan or enumerate vault contents.
private class Link {
    private val live = AtomicReference<Closeable?>()
    private val closed = Closeable {}
    fun stop() { runCatching { live.getAndSet(closed)?.close() } }
    private fun <T : Closeable> track(item: T): T {
        if (!live.compareAndSet(null, item)) {
            item.close()
            throw IOException()
        }
        return item
    }
    fun send(ctx: Context, peer: BluetoothDevice, id: String, uri: Uri, report: (String) -> Unit) {
        val resolver = ctx.contentResolver
        val (name, bytes) = requireNotNull(resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE), null, null, null)).use {
            require(it.moveToFirst())
            displayName(it.getString(0) ?: "dhika.bin") to it.getLong(1)
        }
        require(bytes in 1..maxBytes)
        track(peer.createRfcommSocketToServiceRecord(serviceId)).use { socket ->
            socket.connect()
            val output = DataOutputStream(socket.outputStream)
            val input = DataInputStream(socket.inputStream)
            output.writeUTF("Dhika1")
            output.writeUTF(id)
            output.writeUTF(name)
            output.writeLong(bytes)
            output.flush()
            report("Menunggu persetujuan penerima…")
            val receiver = input.readUTF()
            require(validId.matches(receiver))
            requireNotNull(resolver.openInputStream(uri)).use { source ->
                copyExact(source, output, bytes) { report("Mengirim ke @$receiver · $it%") }
            }
            check(input.readBoolean())
            report("File diterima @$receiver")
        }
    }

    suspend fun receive(ctx: Context, adapter: BluetoothAdapter, id: String, prompt: (Offer) -> Unit,
                        report: (String) -> Unit) {
        val listener = track(adapter.listenUsingRfcommWithServiceRecord("Dhika App", serviceId))
        val socket = listener.use { it.accept(90000) }
        live.compareAndSet(listener, null)
        track(socket).use {
            require(socket.remoteDevice.bondState == BluetoothDevice.BOND_BONDED)
            val input = DataInputStream(socket.inputStream)
            val output = DataOutputStream(socket.outputStream)
            require(input.readUTF() == "Dhika1")
            val sender = input.readUTF()
            val name = displayName(input.readUTF())
            val bytes = input.readLong()
            require(validId.matches(sender) && bytes in 1..maxBytes)
            val offer = Offer("@$sender · ${socket.remoteDevice.address}", name, bytes, CompletableDeferred())
            prompt(offer)
            val target = offer.answer.await() ?: throw IOException()
            output.writeUTF(id)
            output.flush()
            requireNotNull(ctx.contentResolver.openOutputStream(target, "w")).use { dest ->
                copyExact(input, dest, bytes) { report("Menerima dari @$sender · $it%") }
            }
            output.writeBoolean(true)
            output.flush()
            report("File tersimpan dari @$sender")
        }
    }
}

@Composable
internal fun NearbySharePanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("dhika_share", Context.MODE_PRIVATE) }
    var id by remember { mutableStateOf(prefs.getString("id", "").orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    var peers by remember { mutableStateOf(emptyList<BluetoothDevice>()) }
    var peer by remember { mutableStateOf<BluetoothDevice?>(null) }
    var link by remember { mutableStateOf<Link?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var offer by remember { mutableStateOf<Offer?>(null) }
    var message by remember { mutableStateOf("") }
    val adapter = remember { ctx.getSystemService(BluetoothManager::class.java)?.adapter }
    fun stop() {
        link?.stop()
        job?.cancel()
        offer = null
        link = null
        message = "Transfer dihentikan. Periksa file yang belum lengkap."
    }
    DisposableEffect(Unit) { onDispose { link?.stop() } }
    fun runTransfer(block: suspend (Link, (String) -> Unit) -> Unit) {
        val session = Link()
        link = session
        peers = emptyList()
        job = scope.launch {
            val timer = launch {
                delay(600000)
                if (link === session) stop()
            }
            try {
                withContext(Dispatchers.IO) {
                    block(session) { text -> scope.launch { if (link === session) message = text } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (link === session) message = "Transfer gagal atau ditolak. Periksa koneksi dan hapus file yang belum lengkap."
            } finally {
                timer.cancel()
                session.stop()
                if (link === session) { link = null; offer = null }
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        ExternalFlow.active = false
        offer?.answer?.complete(it)
        offer = null
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        ExternalFlow.active = false
        val device = peer
        val local = id
        if (uri != null && device != null && validId.matches(local)) {
            message = "Menghubungkan…"
            runTransfer { session, report -> session.send(ctx, device, local, uri, report) }
        }
    }
    fun begin(receive: Boolean) {
        val local = id
        peers = emptyList()
        if (adapter == null || !adapter.isEnabled) {
            message = "Aktifkan Bluetooth pada kedua perangkat."
        } else if (receive) {
            message = "Menunggu pengirim selama 90 detik…"
            runTransfer { session, report ->
                session.receive(ctx, adapter, local, { incoming ->
                    scope.launch {
                        if (link === session) { offer = incoming; message = "Permintaan masuk" }
                    }
                }, report)
            }
        } else {
            peers = adapter.bondedDevices.toList()
            message = if (peers.isEmpty()) "Pasangkan perangkat di setelan Bluetooth." else "Pilih penerima, lalu pilih file."
        }
    }
    var receiving by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) begin(receiving) else message = "Izin perangkat sekitar diperlukan."
    }
    fun request(receive: Boolean) {
        receiving = receive
        if (Build.VERSION.SDK_INT >= 31) permission.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        else begin(receive)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { expanded = !expanded }, enabled = link == null) {
                Text("Berbagi Bluetooth · Beta" + if (id.isEmpty()) "" else "  @$id")
            }
            if (expanded) {
                Text("Pasangkan kedua perangkat di setelan Bluetooth. Buka Terima lebih dulu. Pilih satu file di luar brankas (maks. 100 MiB). File diterima di luar brankas. Tetap di sini selama transfer.")
                OutlinedTextField(id, { value ->
                    if (value.length <= 24 && value.all { it in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-" }) {
                        id = value
                        prefs.edit().putString("id", value).apply()
                        peers = emptyList()
                    }
                }, enabled = link == null, singleLine = true, label = { Text("ID lokal · 2–24 karakter") })
                if (link == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ request(false) }, enabled = validId.matches(id)) { Text("Kirim") }
                        OutlinedButton({ request(true) }, enabled = validId.matches(id)) { Text("Terima") }
                    }
                    peers.forEach { device ->
                        TextButton(onClick = {
                            peer = device
                            ExternalFlow.active = true
                            pick.launch(arrayOf("*/*"))
                        }) { Text("${device.name ?: "Bluetooth"} · ${device.address}") }
                    }
                } else TextButton(onClick = { stop() }) { Text("Batalkan") }
                if (message.isNotEmpty()) Text(message)
            }
        }
    }
    offer?.let { item ->
        AlertDialog(onDismissRequest = { stop() }, title = { Text("Terima file?") },
            text = { Text("${item.from}\n${item.name} · ${item.bytes} byte\nID dipilih pengguna. Cocokkan perangkat sebelum menyimpan.") },
            confirmButton = { TextButton(onClick = {
                ExternalFlow.active = true
                save.launch(item.name)
            }) { Text("Simpan sebagai") } },
            dismissButton = { TextButton(onClick = { stop() }) { Text("Tolak") } })
    }
}
