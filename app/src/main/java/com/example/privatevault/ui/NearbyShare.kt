@file:Suppress("MissingPermission", "DEPRECATION")
package com.example.privatevault.ui

import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.privatevault.data.VaultFile
import com.example.privatevault.data.VaultRepository
import kotlinx.coroutines.*
import java.io.*
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

private const val MAGIC = 0x44484B32
private const val LIMIT = 512L * 1024 * 1024
private val validId = Regex("[A-Za-z0-9_-]{2,12}")
private data class Peer(val device: BluetoothDevice, val id: String)

// A discoverable RFCOMM service carries the public alias, leaving the phone name unchanged.
private fun service(id: String): UUID {
    require(validId.matches(id))
    val data = ByteBuffer.allocate(16).putInt(MAGIC).put(id.toByteArray()).array()
    val buffer = ByteBuffer.wrap(data)
    return UUID(buffer.long, buffer.long)
}

private fun alias(uuid: UUID): String? {
    val data = ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits)
    if (data.getInt(0) != MAGIC) return null
    return String(data.array(), 4, 12, Charsets.US_ASCII).trimEnd('\u0000')
        .takeIf { validId.matches(it) && service(it) == uuid }
}

private fun wireName(name: String): String {
    val base = name.substringBeforeLast('.').filter { it.isLetterOrDigit() || it in " ._-" }
        .trim(' ', '.').take(48).trimEnd(' ', '.').ifBlank { "Media" }
    return base + "." + File(name).extension.lowercase()
}

private class Channel {
    private val current = AtomicReference<Closeable?>()
    private val closed = Closeable {}
    fun stop() { runCatching { current.getAndSet(closed)?.close() } }
    private fun <T : Closeable> track(item: T): T {
        if (!current.compareAndSet(null, item)) {
            item.close()
            throw IOException()
        }
        return item
    }
    fun connect(peer: Peer) = track(peer.device.createRfcommSocketToServiceRecord(service(peer.id))).apply { connect() }
    fun listen(adapter: BluetoothAdapter, id: String): BluetoothSocket {
        val server = track(adapter.listenUsingRfcommWithServiceRecord("Astra Vault", service(id)))
        val socket = server.use { it.accept(120000) }
        current.compareAndSet(server, null)
        return track(socket)
    }
}

private class Session(val mine: String) {
    val channel = Channel()
    val chosen = CompletableDeferred<List<VaultFile>>()
    val consent = CompletableDeferred<Boolean>()
    val save = CompletableDeferred<Boolean>()
    var status by mutableStateOf(tr("Menyambungkan…"))
    var picking by mutableStateOf(false)
    var preview by mutableStateOf("")
    var ready by mutableStateOf(false)
    var progress by mutableIntStateOf(0)
    var finished by mutableStateOf(false)
    var task: Job? = null
    fun cancel() { channel.stop(); task?.cancel() }

    suspend fun send(repo: VaultRepository, peer: Peer) {
        channel.connect(peer).use { socket ->
            val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
            val input = DataInputStream(socket.inputStream)
            output.writeInt(MAGIC)
            output.writeUTF(mine)
            output.flush()
            check(input.readUTF() == peer.id)
            status = tr("Kirim ke @%s").format(peer.id)
            picking = true
            val files = chosen.await()
            picking = false
            status = tr("Menunggu persetujuan @%s…").format(peer.id)
            val sizes = files.map { it.file.length() }
            val total = sizes.sum()
            require(files.size in 1..50 && total in 1..LIMIT)
            output.writeInt(files.size)
            files.forEachIndexed { i, f ->
                output.writeUTF(wireName(f.name))
                output.writeLong(sizes[i])
            }
            output.flush()
            check(input.readBoolean())
            val buf = ByteArray(32768)
            var sent = 0L
            files.forEachIndexed { i, item ->
                status = "${tr("Mengirim")} ${i+1}/${files.size} · ${item.name}"
                repo.shareInput(item).use { stream ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = stream.read(buf)
                        if (n < 0) break
                        output.writeInt(n)
                        output.write(buf, 0, n)
                        sent += n
                        progress = (sent * 100 / total).toInt().coerceAtMost(99)
                    }
                }
                output.writeInt(0)
            }
            output.flush()
            status = tr("Menunggu konfirmasi penerima…")
            check(input.readBoolean())
            progress = 100
            status = tr("Semua file diterima @%s.").format(peer.id)
        }
    }

    suspend fun receive(repo: VaultRepository, adapter: BluetoothAdapter, changed: () -> Unit) {
        status = tr("Menunggu pengirim · 120 detik")
        channel.listen(adapter, mine).use { socket ->
            val input = DataInputStream(BufferedInputStream(socket.inputStream))
            val output = DataOutputStream(socket.outputStream)
            check(input.readInt() == MAGIC)
            val sender = input.readUTF()
            require(validId.matches(sender))
            output.writeUTF(mine)
            output.flush()
            status = tr("@%s sedang memilih file…").format(sender)
            val count = input.readInt()
            require(count in 1..50)
            val files = List(count) {
                val name = input.readUTF()
                val size = input.readLong()
                require(name == wireName(name) && VaultFile(File(name)).type != null && size in 1..LIMIT)
                name to size
            }
            val total = files.sumOf { it.second }
            require(total <= LIMIT)
            status = "${tr("Terima dari @%s?").format(sender)}\n${socket.remoteDevice.address} · ${(total+1023)/1024} KiB"
            preview = files.joinToString("\n") { it.first }
            val accepted = consent.await()
            preview = ""
            output.writeBoolean(accepted)
            output.flush()
            if (!accepted) { status = tr("Permintaan ditolak."); return }
            val stage = repo.stageIncoming()
            try {
                require(stage.usableSpace > total + 10485760L)
                val buf = ByteArray(32768)
                var received = 0L
                files.forEachIndexed { i, (name, bound) ->
                    status = "${tr("Menerima")} ${i+1}/$count · $name"
                    var size = 0L
                    repo.incomingOutput(stage, name).use { dest ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.readInt()
                            if (n == 0) break
                            require(n in 1..buf.size && size + n <= bound)
                            input.readFully(buf, 0, n)
                            dest.write(buf, 0, n)
                            size += n
                            received += n
                            progress = (received * 100 / total).toInt().coerceAtMost(99)
                        }
                        require(size > 0)
                    }
                }
                output.writeBoolean(true)
                output.flush()
                progress = 100
                status = tr("%d file diterima. Simpan ke folder baru di brankas?").format(count)
                ready = true
                if (save.await()) {
                    currentCoroutineContext().ensureActive()
                    check(stage.listFiles()?.size == count)
                    val folder = repo.acceptIncoming(stage)
                    withContext(NonCancellable + Dispatchers.Main) { changed() }
                    status = tr("Tersimpan di %s").format(folder)
                } else status = tr("Salinan sementara dibuang.")
            } finally {
                ready = false
                stage.deleteRecursively()
            }
        }
    }
}

@Composable
private fun Radar(adapter: BluetoothAdapter, select: (Peer) -> Unit) {
    val ctx = LocalContext.current
    val peers = remember { mutableStateMapOf<String, Peer>() }
    var round by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    val found = remember(round) { linkedSetOf<BluetoothDevice>() }
    DisposableEffect(round) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!scanning) return
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> found.add(device)
                    BluetoothDevice.ACTION_UUID -> if (device in found) {
                        val id = intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                            ?.filterIsInstance<ParcelUuid>()?.firstNotNullOfOrNull { alias(it.uuid) }
                        if (id != null) peers[device.address] = Peer(device, id)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_UUID)
        }, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            ctx.unregisterReceiver(receiver)
            runCatching { adapter.cancelDiscovery() }
        }
    }
    LaunchedEffect(round) {
        peers.clear()
        scanning = true
        try {
            note = tr("Mencari penerima di sekitar…")
            found.addAll(adapter.bondedDevices)
            if (adapter.isDiscovering) { adapter.cancelDiscovery(); delay(500) }
            val started = adapter.startDiscovery()
            if (started) {
                delay(1500)
                for (i in 1..18) {
                    if (!adapter.isDiscovering) break
                    delay(1000)
                }
                adapter.cancelDiscovery()
            }
            note = tr("Mencocokkan ID Astra Vault…")
            for (device in found.toList().take(32)) {
                if (device.fetchUuidsWithSdp()) delay(550)
            }
            delay(5500)
            note = if (peers.isEmpty()) tr("Belum ditemukan. Pastikan penerima membuka Terima dan mengizinkan perangkat terlihat. Di Android lama, aktifkan Lokasi.") else tr("Ketuk ID yang sesuai dan cocokkan alamat perangkat.")
        } catch (e: SecurityException) {
            note = tr("Periksa izin perangkat sekitar.")
        } finally { scanning = false }
    }
    val ink = Accent
    val phase by produceState(0f, scanning) {
        while (scanning) { value = (value + .018f) % 1f; delay(48) }
    }
    Canvas(Modifier.fillMaxWidth().height(116.dp)) {
        val r = size.height * .46f
        drawCircle(ink.copy(.07f), r)
        for (i in 1..3) drawCircle(ink.copy(.35f), r*i/3, style = Stroke(1.dp.toPx()))
        drawCircle(ink, 4.dp.toPx())
        if (scanning) {
            val angle = phase * 2 * Math.PI
            drawLine(ink, center, center + Offset(kotlin.math.cos(angle).toFloat()*r,
                kotlin.math.sin(angle).toFloat()*r), 2.dp.toPx())
        }
    }
    Text(note)
    peers.values.toList().forEach { peer ->
        OutlinedButton({ select(peer) }, Modifier.fillMaxWidth()) { Text("@${peer.id} · ${peer.device.address}") }
    }
    if (!scanning) TextButton({ round++ }) { Text(tr("Cari lagi")) }
}

@Composable
private fun Selection(repo: VaultRepository, session: Session? = null, share: (List<VaultFile>) -> Unit = {}) {
    val files by produceState<List<VaultFile>?>(null, session) {
        value = withContext(Dispatchers.IO) { repo.allFiles() }
    }
    val chosen = remember { mutableStateListOf<VaultFile>() }
    val bytes = chosen.sumOf { it.file.length() }
    val list = files
    if (list == null) CircularProgressIndicator()
    else if (list.isEmpty()) Text(tr("Belum ada file di brankas."))
    else {
        Text(tr("Pilih maksimal 50 file · 512 MiB. Penerima mendapatkan salinan yang bisa dibuka."))
        var folder by remember { mutableStateOf<File?>(null) }
        val grouped = remember(list) { list.groupBy { requireNotNull(it.file.parentFile) } }
        val root = repo.rootFolder()
        val current = folder
        if (current != null) TextButton(onClick = { folder = null }) {
            Icon(Icons.Default.ArrowBack, tr("Kembali"))
            Text(if (current == root) tr("Utama") else current.name, maxLines = 1)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
            if (current == null) {
                items((listOf(root) + grouped.keys.sortedBy { it.name.lowercase() }).distinct(), key = { it.path }) { dir ->
                    val entries = grouped[dir].orEmpty()
                    Row(Modifier.fillMaxWidth().clickable { folder = dir }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val first = entries.firstOrNull()
                        if (first != null) Thumb(repo, first, Modifier.size(48.dp)) { folder = dir }
                        else Icon(Icons.Default.Folder, null, Modifier.size(48.dp))
                        Text(if (dir == root) tr("Utama") else dir.name, Modifier.weight(1f).padding(8.dp))
                        Text(entries.size.toString())
                    }
                }
            } else {
                val entries = grouped[current].orEmpty()
                if (entries.isEmpty()) item { Text(tr("Folder kosong")) }
                items(entries, key = { it.file.absolutePath }) { item ->
                    val marked = item in chosen
                    val toggle: () -> Unit = {
                        if (marked) chosen.remove(item)
                        else if (chosen.size < 50) chosen.add(item)
                    }
                    Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Thumb(repo, item, Modifier.size(52.dp), onClick = toggle)
                        Text(item.name, Modifier.weight(1f).padding(8.dp), maxLines = 2)
                        Checkbox(marked, null)
                    }
                }
            }
        }
        if (bytes > LIMIT) Text(tr("Ukuran pilihan melebihi 512 MiB."))
        Button({
            if (session == null) share(chosen.toList()) else session.chosen.complete(chosen.toList())
        }, enabled = bytes in 1..LIMIT && session?.chosen?.isCompleted != true) {
            Text(tr("Kirim %d file").format(chosen.size))
        }
    }
}

@Composable
private fun TransferCard(
    title: String, badge: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    help: String, send: () -> Unit, receive: () -> Unit, busy: Boolean = false
) {
    SettingCard(title, icon, help, trailing = {
        Text(badge, Modifier.background(Accent.copy(.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val shape = RoundedCornerShape(16.dp)
            val btn = Modifier.weight(1f).heightIn(min = 48.dp)
            val padding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
            Button(onClick = send, modifier = btn, shape = shape, contentPadding = padding, enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.NorthEast, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Kirim"))
            }
            OutlinedButton(onClick = receive, modifier = btn, shape = shape, contentPadding = padding,
                border = BorderStroke(1.dp, Accent.copy(.55f)), enabled = !busy) {
                Icon(Icons.Default.SouthWest, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Terima"))
            }
        }
    }
}

@Composable
private fun PairingStep(number: Int, label: String, complete: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(if (complete) Accent else Card2, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center) {
            if (complete) Icon(Icons.Default.Check, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onPrimary)
            else Text(number.toString(), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun NearbySharePanel(repo: VaultRepository, onChanged: () -> Unit, restore: () -> Unit) {
    var mode by remember { mutableStateOf<String?>(null) }
    QuickTransfer(repo, restore)
    TransferCard("Bluetooth", "Beta", Icons.Default.Bluetooth,
        "Buat ID dan aktifkan Bluetooth di kedua perangkat. Pilih Terima di perangkat tujuan lalu cocokkan ID dan kode pemasangan sebelum mengirim.",
        send = { mode = "Kirim" }, receive = { mode = "Terima" })
    val page = mode ?: return
    val ctx = LocalContext.current
    val adapter = remember { ctx.getSystemService(BluetoothManager::class.java)?.adapter }
    if (adapter == null) {
        VaultDialog(onDismissRequest = { mode = null }, title = { Text(tr("Bluetooth tidak tersedia")) },
            confirmButton = { TextButton({ mode = null }) { Text(tr("Tutup")) } })
        return
    }
    val receive = page == "Terima"
    val prefs = remember { ctx.getSharedPreferences("dhika_share", Context.MODE_PRIVATE) }
    var id by remember { mutableStateOf(prefs.getString("id", "").orEmpty()) }
    var draft by remember { mutableStateOf(id) }
    val permissions = if (Build.VERSION.SDK_INT >= 31) arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT,
        if (receive) android.Manifest.permission.BLUETOOTH_ADVERTISE else android.Manifest.permission.BLUETOOTH_SCAN)
        else if (!receive) arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION) else emptyArray()
    fun granted() = permissions.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(granted()) }
    var enabled by remember { mutableStateOf(allowed && adapter.isEnabled) }
    var session by remember { mutableStateOf<Session?>(null) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val changed by rememberUpdatedState(onChanged)
    fun start(peer: Peer?) {
        if (session != null || !validId.matches(id)) return
        val active = Session(id)
        session = active
        active.task = scope.launch {
            val timer = launch {
                delay(30 * 60_000L)
                active.cancel()
            }
            try {
                withContext(Dispatchers.IO) {
                    if (peer == null) active.receive(repo, adapter) { changed() }
                    else { adapter.cancelDiscovery(); active.send(repo, peer) }
                }
            } catch (e: CancellationException) {
                active.status = tr("Sesi dihentikan.")
                throw e
            } catch (e: Exception) {
                active.status = tr("Transfer ditolak, terputus, atau waktu habis. Periksa Bluetooth dan ruang kosong, lalu coba lagi.")
            } finally {
                timer.cancel()
                active.channel.stop()
                active.finished = true
            }
        }
    }
    DisposableEffect(Unit) { onDispose { session?.cancel() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = granted()
        enabled = allowed && adapter.isEnabled
        if (!allowed) error = tr("Berikan izin Bluetooth di setelan aplikasi untuk melanjutkan.")
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        enabled = granted() && adapter.isEnabled
    }
    val visible = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode > 0 && granted() && adapter.isEnabled) start(null)
        else error = tr("Izinkan perangkat terlihat untuk menerima.")
    }
    LaunchedEffect(Unit) {
        while (true) {
            allowed = granted()
            enabled = allowed && runCatching { adapter.isEnabled }.getOrDefault(false)
            if (!enabled && session?.finished == false) session?.cancel()
            delay(1200)
        }
    }
    Dialog(onDismissRequest = { mode = null }, properties = DialogProperties(usePlatformDefaultWidth = false,
        dismissOnClickOutside = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.Inherit)) {
        FrostWindow()
        Surface(Modifier.fillMaxSize(), color = glassTint) {
            Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bluetooth, null, Modifier.size(30.dp), tint = Accent)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(tr(page), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Bluetooth · Astra Vault", color = Muted, style = MaterialTheme.typography.labelMedium)
                    }
                }
                HorizontalDivider(color = Line)
                val active = session
                if (active == null) {
                    val valid = validId.matches(id) && draft == id
                    PairingStep(1, if (valid) "@$id" else tr("Buat ID perangkat"), valid)
                    OutlinedTextField(draft, { draft = it.take(12); error = "" }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                        label = { Text(tr("ID · 2–12 huruf, angka, _ atau -")) })
                    if (!valid) Button({ id = draft; prefs.edit().putString("id", id).apply() },
                        enabled = validId.matches(draft)) { Text(tr("Simpan ID")) }
                    PairingStep(2, tr("Akses perangkat sekitar"), allowed)
                    if (!allowed) Button({ error = ""; permission.launch(permissions) }, enabled = valid) { Text(tr("Beri izin")) }
                    PairingStep(3, if (enabled) tr("Bluetooth aktif") else tr("Aktifkan Bluetooth"), enabled)
                    if (allowed && !enabled) Button({ enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        enabled = valid) { Text(tr("Nyalakan Bluetooth")) }
                    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    if (enabled && valid) {
                        Text(tr("ID bisa sama. Cocokkan perangkat dan kode pemasangan Android di kedua ponsel."))
                        if (receive) {
                            Button({ error = ""; visible.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)) }) { Text(tr("Terlihat selama 2 menit")) }
                        } else Radar(adapter) { start(it) }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(18.dp), color = Card, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("@$id", color = Accent, fontWeight = FontWeight.Bold)
                            Text(active.status, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (!active.finished) {
                        when {
                            active.picking -> Selection(repo, active)
                            active.preview.isNotEmpty() -> {
                                Text(active.preview)
                                Button({ active.consent.complete(true) }) { Text(tr("Terima file")) }
                                OutlinedButton({ active.consent.complete(false) }) { Text(tr("Tolak")) }
                            }
                            active.ready -> {
                                LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
                                Button({ active.save.complete(true) }) { Text(tr("Simpan ke brankas")) }
                            }
                            active.progress > 0 -> {
                                LinearProgressIndicator(progress = { active.progress / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("${active.progress}%")
                            }
                            else -> CircularProgressIndicator()
                        }
                    }
                }
                TextButton({ mode = null }) {
                    Text(if (active?.ready == true) tr("Buang salinan sementara") else if (active?.finished == false) tr("Batalkan") else tr("Tutup"))
                }
            }
        }
    }
}

@Composable
private fun QuickTransfer(repo: VaultRepository, restore: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<List<VaultFile>?>(null) }
    var preparing by remember { mutableStateOf(false) }
    val folder = remember { File(ctx.cacheDir, "sealed-share") }
    LaunchedEffect(folder) {
        withContext(Dispatchers.IO) {
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }
                ?.forEach { it.delete() }
        }
    }
    var receiving by remember { mutableStateOf(false) }
    TransferCard("Quick Share", "QR", Icons.Default.QrCode,
        "Pilih file dan buat password paket. Di menu Android, pilih Quick Share dan gunakan QR jika tersedia. Sampaikan password secara terpisah. Batas kirim 50 file dan 512 MiB.",
        send = { if (Ops.running) Ops.showProgress() else choosing = true },
        receive = { receiving = true }, busy = preparing)
    if (receiving) VaultDialog(onDismissRequest = { receiving = false },
        title = { Text("Quick Share · ${tr("Terima")}") },
        text = { Text(tr("Terima paket melalui Quick Share atau pindai QR pengirim dengan kamera. Setelah selesai, pilih file .dhikabak dan masukkan password dari pengirim.")) },
        confirmButton = { Button(onClick = {
            receiving = false
            if (Ops.running) Ops.showProgress() else restore()
        }) { Text(tr("Pilih file")) } },
        dismissButton = { CancelButton(tr("Tutup")) { receiving = false } })
    if (choosing) VaultDialog(onDismissRequest = { choosing = false },
        title = { Text(tr("Pilih file")) },
        text = { Column {
            Selection(repo) { files -> choosing = false; pending = files }
        } }, confirmButton = { CancelButton(tr("Batal")) { choosing = false } })
    pending?.let { files ->
        PasswordDialog(tr("Lindungi paket"), tr("Gunakan password khusus dan beri tahu penerima secara terpisah. Paket menyertakan nama folder asal."), true) { password ->
            pending = null
            if (password != null) {
                preparing = true
                scope.launch {
                    val out = File(folder, "AstraVault-${UUID.randomUUID()}.dhikabak")
                    try {
                        withContext(Dispatchers.IO) {
                            val job = currentCoroutineContext()
                            folder.mkdirs()
                            val plan = repo.planBackup(items = files)
                            out.outputStream().buffered().use {
                                repo.backupTo(it, password.toCharArray(), { _, _ -> }, plan) { job.ensureActive() }
                            }
                        }
                        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", out)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/octet-stream"
                            clipData = ClipData.newRawUri("Astra Vault", uri)
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(intent, tr("Pilih Quick Share")))
                    } catch (e: CancellationException) {
                        out.delete()
                        throw e
                    } catch (_: Exception) {
                        out.delete()
                        android.widget.Toast.makeText(ctx, tr("Tidak dapat berbagi paket"), android.widget.Toast.LENGTH_LONG).show()
                    } finally { preparing = false }
                }
            }
        }
    }
}
