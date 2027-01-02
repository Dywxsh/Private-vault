@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.privatevault.ui

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.example.privatevault.R
import androidx.compose.ui.res.painterResource
import com.example.privatevault.data.*
import java.io.File
import java.util.Date
import java.util.zip.ZipFile

/* ---------- LOCK ---------- */
private fun supportsStrongBiometrics(ctx: android.content.Context) =
    BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

@Composable
fun LockScreen(pm: PinManager, interactive: Boolean = true, onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var shakeTick by remember { mutableIntStateOf(0) }
    val shake = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(shakeTick) {
        if (shakeTick > 0) {
            repeat(3) {
                shake.animateTo(16f, androidx.compose.animation.core.tween(40))
                shake.animateTo(-16f, androidx.compose.animation.core.tween(40))
            }
            shake.animateTo(0f, androidx.compose.animation.core.tween(40))
        }
    }
    val scope = rememberCoroutineScope()
    val setup = !pm.hasPin
    val digits = remember(pm, setup) { pm.pinDigits }
    val canBio = remember(ctx, interactive) { interactive && !setup && supportsStrongBiometrics(ctx) }
    val showBio = interactive && !setup && pm.biometric && canBio
    val title = when { !setup -> tr("Masukkan PIN"); first == null -> tr("Buat PIN baru (6 digit)"); else -> tr("Ulangi PIN") }
    val hint = when {
        showBio -> tr("Buka Astra Vault dengan PIN atau biometrik")
        !setup -> tr("Buka Astra Vault dengan PIN")
        first == null -> tr("Pilih PIN 6 digit untuk melindungi file")
        else -> tr("Masukkan kembali PIN yang baru dibuat")
    }

    var prompting by remember { mutableStateOf(false) }
    fun bio() {
        if (!showBio || checking || prompting) return
        val a = ctx as? FragmentActivity ?: return
        prompting = true
        scope.launch {
            fun requirePin() {
                prompting = false
                error = tr("Gunakan PIN. Aktifkan ulang biometrik di Pengaturan.")
            }
            val challenge = ByteArray(32)
            val operation = try {
                withContext(Dispatchers.IO) {
                    java.security.SecureRandom().nextBytes(challenge)
                    pm.prepareBiometric()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                requirePin()
                return@launch
            }
            fun active() = scope.isActive && pm.biometric &&
                a.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            if (!active()) { prompting = false; return@launch }
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(code: Int, message: CharSequence) { prompting = false }

                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                    if (!prompting || !active()) return
                    prompting = false
                    if (r.cryptoObject?.mac !== operation) { requirePin(); return }
                    scope.launch {
                        val authorized = withContext(Dispatchers.IO) {
                            runCatching { operation.doFinal(challenge).isNotEmpty() }.getOrDefault(false)
                        }
                        if (authorized && active()) onUnlocked() else requirePin()
                    }
                }
            }
            val prompt = BiometricPrompt(a, ContextCompat.getMainExecutor(a), callback)
            val info = BiometricPrompt.PromptInfo.Builder()
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setTitle(tr("Buka Astra Vault")).setNegativeButtonText(tr("Gunakan PIN")).build()
            try { prompt.authenticate(info, BiometricPrompt.CryptoObject(operation)) }
            catch (_: RuntimeException) { requirePin() }
        }
    }
    LaunchedEffect(showBio) { if (showBio) bio() }

    fun press(k: String) {
        if (!interactive || checking) return
        error = ""
        if (k == "⌫") pin = pin.dropLast(1) else if (pin.length < digits) pin += k
        if (pin.length == digits) {
            val entered = pin
            when {
                !setup -> {
                    checking = true
                    scope.launch {
                        val (valid, wait) = withContext(Dispatchers.IO) { val ok = pm.verify(entered); ok to pm.lockRemainingMs() }
                        checking = false
                        if (valid) onUnlocked() else {
                            vibrateError(ctx); shakeTick++
                            error = if (wait > 0) tr("Terlalu banyak percobaan. Coba lagi dalam %d detik").format((wait + 999) / 1000) else tr("PIN salah, coba lagi")
                            pin = ""
                        }
                    }
                }
                first == null -> { first = entered; pin = "" }
                first == entered -> {
                    checking = true
                    scope.launch {
                        withContext(Dispatchers.IO) { pm.set(entered) }
                        checking = false
                        onUnlocked()
                    }
                }
                else -> { vibrateError(ctx); shakeTick++; error = tr("PIN tidak sama"); first = null; pin = "" }
            }
        }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.fillMaxSize().skyBackdrop().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        PeekingSanta()
        Column(Modifier.widthIn(max = 380.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(36.dp))
            .background(Card).padding(horizontal = 12.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.vault_mark), "Astra Vault", Modifier.size(54.dp))
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.animation.AnimatedContent(
                        targetState = title,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(tween(180)) +
                                androidx.compose.animation.slideInVertically(tween(180)) { it / 4 }) togetherWith
                                (androidx.compose.animation.fadeOut(tween(120)) +
                                    androidx.compose.animation.slideOutVertically(tween(120)) { -it / 4 })
                        },
                        label = "pin-title"
                    ) { currentTitle ->
                        Text(currentTitle, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    }
                    Text(
                        if (checking) tr("Memeriksa PIN…") else hint,
                        Modifier.padding(top = 6.dp),
                        fontSize = 13.sp,
                        color = Muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    Row(
                        Modifier.offset { androidx.compose.ui.unit.IntOffset(shake.value.toInt(), 0) },
                        horizontalArrangement = Arrangement.spacedBy(17.dp)
                    ) {
                        repeat(digits) { i ->
                            val filled = i < pin.length
                            val dotScale by animateFloatAsState(
                                targetValue = if (filled) 1.22f else 1f,
                                animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                                label = "pin-dot-$i"
                            )
                            val ringColor by androidx.compose.animation.animateColorAsState(
                                targetValue = if (error.isNotEmpty()) Color(0xFFFF6B73) else if (filled) Color(0xFF0878AD) else Color(0xFF7186A5),
                                animationSpec = tween(180),
                                label = "pin-dot-color-$i"
                            )
                            Box(
                                Modifier.size(19.dp).graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                                    .clip(CircleShape)
                                    .background(if (filled) Color(0xFF0878AD) else Color(0xFFE0EFF8))
                                    .border(1.5.dp, ringColor, CircleShape)
                            )
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = error.isNotEmpty(),
                        enter = androidx.compose.animation.fadeIn(tween(140)) + androidx.compose.animation.expandVertically(tween(160)),
                        exit = androidx.compose.animation.fadeOut(tween(100)) + androidx.compose.animation.shrinkVertically(tween(120))
                    ) {
                        Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 12.dp)) {
                listOf("123", "456", "789", " 0⌫").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 14.dp)) {
                        row.forEach { ch ->
                            when (ch) {
                                ' ' -> if (showBio) PinKey(onClick = ::bio) { Icon(Icons.Default.Fingerprint, tr("Biometrik"), Modifier.size(30.dp), tint = ink) }
                                       else Spacer(Modifier.size(62.dp))
                                '⌫' -> PinKey(onClick = { press("⌫") }) { Icon(Icons.Default.Backspace, tr("Hapus digit"), Modifier.size(26.dp), tint = ink) }
                                else -> PinKey(onClick = { press(ch.toString()) }) { Text(ch.toString(), fontSize = 28.sp, fontWeight = FontWeight.Light, color = ink) }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Suppress("DEPRECATION")
private fun vibrateError(ctx: android.content.Context) {
    runCatching {
        val vibrator: android.os.Vibrator? = if (android.os.Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
        } else {
            ctx.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }
        vibrator?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 70, 60, 150), -1))
    }
}

/* Batasi decode/dekripsi thumbnail paralel agar scroll panjang tidak membanjiri CPU dan storage. */
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(2)

/* ---------- THUMBNAIL (didekripsi dari thumbnail terenkripsi) ---------- */
/** Mengingat tab terakhir yang dibuka per folder, supaya tidak kembali ke "Foto" setelah menutup viewer. */
internal object TabMemory {
    private val map = mutableMapOf<String, MediaType?>()
    fun get(key: String): MediaType? = if (map.containsKey(key)) map[key] else null
    fun set(key: String, type: MediaType?) { map[key] = type }
}

/** Posisi scroll tiap folder/tab dipertahankan saat pengguna berpindah menu. */
internal fun VaultFile.origin(repo: VaultRepository): String =
    if (file.parentFile == repo.rootFolder()) tr("Utama") else file.parentFile?.name ?: "-"

// Retained only while the list or its viewer is on screen, never in saved state.
internal class FolderQuery {
    var open by mutableStateOf(false)
    var text by mutableStateOf("")
    var grid: androidx.compose.foundation.lazy.grid.LazyGridState? = null
}

private object GridScrollMemory {
    private val positions = mutableMapOf<String, Pair<Int, Int>>()
    fun get(key: String): Pair<Int, Int> = positions[key] ?: (0 to 0)
    fun set(key: String, index: Int, offset: Int) { positions[key] = index.coerceAtLeast(0) to offset.coerceAtLeast(0) }
}

/** Urutan kelompok ekstensi; WebP dan GIF sengaja ditempatkan paling atas. */
private fun fileTypeSortRank(file: VaultFile): Int = when (file.file.extension.lowercase()) {
    "webp" -> 0
    "gif" -> 1
    "png" -> 2
    "jpg" -> 3
    "jpeg" -> 4
    "cbz", "zip", "pdf", "cbr" -> 5
    else -> 6
}

/** Klik dengan efek "membal": item mengecil sedikit saat ditekan lalu kembali dengan pegas. */
private fun Modifier.bouncyClick(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, pressedScale: Float = 0.95f): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) pressedScale else 1f, spring(dampingRatio = 0.55f, stiffness = 450f))
    this.graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(interactionSource = source, indication = null, onClick = onClick, onLongClick = onLongClick)
}

@Composable
private fun PinKey(onClick: () -> Unit, content: @Composable () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        Modifier.size(62.dp).shadow(3.dp, CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Card, Card2)))
            .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x1AFFFFFF))), CircleShape)
            .bouncyClick(onClick = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }, pressedScale = 0.9f),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** true saat pengguna menggulir ke atas (atau di posisi awal): dipakai untuk melipat tombol Tambah. */
@Composable
private fun LazyGridState.isScrollingUp(): Boolean {
    var expanded by remember(this) { mutableStateOf(true) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.roundToPx() }
    LaunchedEffect(this, threshold) {
        var anchor = firstVisibleItemScrollOffset
        var row = firstVisibleItemIndex
        snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }.collect { (index, offset) ->
            when {
                index == 0 && offset == 0 -> expanded = true
                index != row -> expanded = index < row
                offset - anchor > threshold -> expanded = false
                anchor - offset > threshold -> expanded = true
                else -> return@collect
            }
            anchor = offset
            row = index
        }
    }
    return expanded
}

@Composable
private fun androidx.compose.foundation.lazy.LazyListState.isScrollingUp(): Boolean {
    var prevIndex by remember(this) { mutableIntStateOf(firstVisibleItemIndex) }
    var prevOffset by remember(this) { mutableIntStateOf(firstVisibleItemScrollOffset) }
    return remember(this) {
        derivedStateOf {
            val up = if (prevIndex != firstVisibleItemIndex) prevIndex > firstVisibleItemIndex else prevOffset >= firstVisibleItemScrollOffset
            prevIndex = firstVisibleItemIndex; prevOffset = firstVisibleItemScrollOffset
            up
        }
    }.value
}

private fun greetingNow(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 4..10 -> tr("Selamat pagi")
    in 11..14 -> tr("Selamat siang")
    in 15..17 -> tr("Selamat sore")
    else -> tr("Selamat malam")
}

/** Pemilih jenis media (Foto / Video / Komik) berbentuk pil, lengkap dengan jumlah file. */
@Composable
private fun MediaTabs(selected: MediaType?, onSelect: (MediaType?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            .glassSurface(RoundedCornerShape(20.dp)).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        listOf(
            Triple(tr("Semua"), null as MediaType?, Icons.Default.GridView),
            Triple(tr("Foto"), MediaType.PHOTO, Icons.Default.Image),
            Triple(tr("Video"), MediaType.VIDEO, Icons.Default.PlayCircle),
            Triple(tr("Komik"), MediaType.COMIC, Icons.Default.MenuBook)
        ).forEach { (label, type, icon) ->
            val active = selected == type
            val bg by androidx.compose.animation.animateColorAsState(if (active) Accent else Color.Transparent)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(bg)
                    .clickable { onSelect(type) }.padding(vertical = 10.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(icon, null, tint = if (active) Color.White else Muted, modifier = Modifier.size(21.dp))
                Text(label, color = if (active) Color.White else Muted, fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EmptyState(type: MediaType?, hint: String) {
    val (icon, label) = when (type) {
        null -> Icons.Default.GridView to "file"
        MediaType.PHOTO -> Icons.Default.Image to "foto"
        MediaType.VIDEO -> Icons.Default.PlayCircle to "video"
        MediaType.COMIC -> Icons.Default.MenuBook to "komik"
    }
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(tr("Belum ada $label"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(hint, color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun FolderCover(repo: VaultRepository, file: VaultFile) {
    val bmp by produceState<android.graphics.Bitmap?>(null, file.file.absolutePath, repo.thumbRevision(file)) { value = withContext(thumbnailDispatcher) { repo.thumb(file) } }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    if (image != null) Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(38.dp))
}

@Composable
fun Thumb(repo: VaultRepository, f: VaultFile, modifier: Modifier = Modifier, selected: Boolean? = null, onToggle: () -> Unit = {}, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val result by produceState<Pair<Boolean, android.graphics.Bitmap?>>(false to null, f.file.absolutePath, repo.thumbRevision(f)) {
        value = true to withContext(thumbnailDispatcher) { repo.thumb(f) }
    }
    val bmp = result.second
    val image = remember(bmp) { bmp?.asImageBitmap() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Item yang dipilih sedikit mengecil (efek pegas) supaya status pilihan terasa jelas.
    val shrink by animateFloatAsState(if (selected == true) 0.88f else 1f, spring(dampingRatio = 0.7f, stiffness = 400f))
    Box(modifier.aspectRatio(1f).graphicsLayer { scaleX = shrink; scaleY = shrink }.clip(RoundedCornerShape(14.dp)).background(Card2)
        .bouncyClick(onClick = onClick, onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLongClick() }),
        contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (result.first && bmp == null && f.type != MediaType.PHOTO) ThumbPlaceholder(f)
        if (f.type == MediaType.VIDEO) Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x77000000)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        if (f.type == MediaType.COMIC) Text(f.file.extension.uppercase(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
        if (selected == true) Box(Modifier.fillMaxSize().background(Color(0x552F7BFF)))
        if (selected != null) Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
            .background(if (selected) Accent else Color(0x66000000)).border(2.dp, Color.White, CircleShape).clickable(onClick = onToggle),
            contentAlignment = Alignment.Center) { if (selected) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}
 
@Composable
private fun ThumbPlaceholder(f: VaultFile) {
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF28457F), Color(0xFF16264A)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
            Icon(if (f.type == MediaType.VIDEO) Icons.Default.Videocam else Icons.Default.MenuBook, null,
                tint = Color(0xFFB8CBFF), modifier = Modifier.size(30.dp))
            Text(f.name.substringBeforeLast('.'), color = Color(0xCCFFFFFF), fontSize = 10.sp, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** Beri tahu pengguna hasil impor (berapa file masuk, berapa dilewati). */
internal class VaultCatalog {
    internal var home: HomeData? = null
    internal var wallpaper: CardBackground? = null
    internal val lists = mutableMapOf<String, List<VaultFile>>()
}

internal class HomeData(val media: List<VaultFile>, val folders: List<File>, val counts: Map<File, Int>, val covers: Map<File, VaultFile?>, val byType: Map<MediaType?, List<VaultFile>>) {
    val created = folders.associateWith { dir ->
        runCatching { java.nio.file.Files.readAttributes(dir.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java).creationTime().toMillis() }
            .getOrDefault(dir.lastModified())
    }
}

@Composable
private fun FileInfoDialog(repo: VaultRepository, file: VaultFile, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    VaultDialog(onDismissRequest = onDismiss, title = { Text(tr("Informasi File")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${tr("Nama")}: ${file.name}")
            Text("${tr("Jenis")}: ${file.file.extension.uppercase()}")
            Text("${tr("Ukuran")}: ${android.text.format.Formatter.formatShortFileSize(ctx, file.file.length())}")
            Text("${tr("Folder asal")}: ${file.origin(repo)}")
            Text("${tr("Diubah")}: ${Date(file.file.lastModified())}")
        } },
        confirmButton = { ConfirmButton(tr("Tutup")) { onDismiss() } })
}

@Composable
private fun FolderInfoDialog(folder: File, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val files = remember(folder) { folder.listFiles()?.filter { it.isFile } ?: emptyList() }
    val total = remember(files) { files.sumOf { it.length() } }
    VaultDialog(onDismissRequest = onDismiss, title = { Text(tr("Informasi Folder")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${tr("Nama")}: ${folder.name}")
            Text("${tr("Jumlah file")}: ${files.size}")
            Text("${tr("Ukuran total")}: ${android.text.format.Formatter.formatShortFileSize(ctx, total)}")
            Text("${tr("Dibuat/diubah")}: ${Date(folder.lastModified())}")
        } },
        confirmButton = { ConfirmButton(tr("Tutup")) { onDismiss() } })
}



/* ---------- HOME ---------- */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(repo: VaultRepository, version: Int, onFolder: (File) -> Unit, onFile: (VaultFile, List<VaultFile>) -> Unit, onFav: () -> Unit, onSettings: () -> Unit, onTrash: () -> Unit, onRootFiles: () -> Unit, onChanged: () -> Unit, showBottomNav: Boolean = true, onOpenSearch: () -> Unit = {}, requestImport: Boolean = false, onImportHandled: () -> Unit = {}, catalog: VaultCatalog, listState: androidx.compose.foundation.lazy.LazyListState,
    stripScroll: androidx.compose.foundation.lazy.LazyListState,
    directoryScroll: androidx.compose.foundation.lazy.LazyListState,
    directoryOpen: Boolean, setDirectoryOpen: (Boolean) -> Unit) {
    // Baca daftar file di thread IO (bukan di main thread); data lama tetap tampil selama memuat ulang.
    var home by remember { mutableStateOf(catalog.home) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshId by remember { mutableIntStateOf(0) }
    val refreshContext = LocalContext.current
    // This catalog lives only while the vault is unlocked. Avoid a blank frame on tab changes.
    var dashboardBackground by remember { mutableStateOf(catalog.wallpaper) }
    SideEffect { catalog.wallpaper = dashboardBackground }
    LaunchedEffect(Unit) {
        if (dashboardBackground != null) return@LaunchedEffect
        try {
            val stored = CardStore.load(refreshContext.applicationContext)
            if (dashboardBackground == null) dashboardBackground = stored
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            android.widget.Toast.makeText(refreshContext,
                tr("Latar lama tidak dapat dibuka. Pilih ulang foto melalui ikon pensil."), 1).show()
        }
    }
    var pendingCrop by remember { mutableStateOf<CardBackground?>(null) }
    var cardAspect by remember { mutableFloatStateOf(1.8f) }
    val documents = checkNotNull(LocalDocuments.current)
    LaunchedEffect(documents.wallpaper) {
        documents.wallpaper?.let { uri ->
            pendingCrop = dashboardBackground?.takeIf { it.uri == uri.toString() } ?: CardBackground(uri.toString())
            documents.wallpaper = null
        }
    }
    pendingCrop?.let { initial ->
        CardCropDialog(initial, cardAspect, cancel = { pendingCrop = null }) { crop ->
            dashboardBackground = crop
            pendingCrop = null
        }
    }
    LaunchedEffect(catalog, refreshId) {
        try {
            val snapshot = catalog.home?.takeUnless { refreshing } ?: withContext(Dispatchers.IO) {
            val fs = repo.folders(); val everything = repo.allFiles(fs)
            val byFolder = everything.groupBy { it.file.parentFile }
            HomeData(everything, fs,
                fs.associateWith { d -> byFolder[d]?.size ?: 0 },
                fs.associateWith { d -> repo.folderCover(d, byFolder[d].orEmpty()) },
                everything.groupBy { it.type })
            }
            catalog.home = snapshot
            home = snapshot
            if (refreshing) {
                catalog.lists.clear()
                kotlinx.coroutines.delay(350)
            }
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.widget.Toast.makeText(refreshContext, tr("Gagal memuat brankas. Tarik untuk mencoba lagi."), android.widget.Toast.LENGTH_LONG).show()
        } finally {
            refreshing = false
        }
    }
    val all = home?.media ?: emptyList()
    val orderPrefs = remember { refreshContext.getSharedPreferences("appearance", 0) }
    var folderOrder by remember { mutableIntStateOf(orderPrefs.getInt("folder_order", 0).coerceIn(0, 4)) }
    var fresh by remember { mutableStateOf<List<File>>(emptyList()) }
    val ordered = remember(home, folderOrder) {
        val base = home?.folders.orEmpty()
        when (folderOrder) {
            1 -> base.reversed()
            2 -> base.sortedByDescending { home?.created?.get(it) ?: 0L }
            3 -> base.sortedBy { home?.created?.get(it) ?: 0L }
            4 -> base.sortedByDescending { home?.counts?.get(it) ?: 0 }
            else -> base
        }
    }
    val folders = if (fresh.isEmpty()) ordered else fresh.filter { it in ordered } + ordered.filterNot { it in fresh }
    LaunchedEffect(fresh, ordered) {
        if (fresh.isNotEmpty() && fresh.first() in ordered) stripScroll.scrollToItem(0)
    }
    var filterName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val visibleMedia = if (filterName == null) all else home?.byType?.get(MediaType.valueOf(filterName!!)).orEmpty()
    val cols = (LocalConfiguration.current.screenWidthDp / 115).coerceIn(3, 8)
    var retainedRows by remember { mutableIntStateOf(0) }
    val shown = remember(visibleMedia, cols) { visibleMedia.take(cols * 4).chunked(cols) }
    var chooseDest by remember { mutableStateOf(false) }
    var newDialog by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val backup = rememberBackupUi(repo, onChanged)
    val exportFiles = rememberExportUi(repo, onChanged)
    val selectedFiles = remember { mutableStateListOf<VaultFile>() }

    var tagHome by remember { mutableStateOf(false) }
    if (tagHome) TagEditor(repo, selectedFiles, { tagHome = false }) { tagHome = false; selectedFiles.clear(); onChanged() }
    androidx.activity.compose.BackHandler(enabled = selectedFiles.isNotEmpty()) { selectedFiles.clear() }
    var actionFile by remember { mutableStateOf<VaultFile?>(null) }
    var infoFile by remember { mutableStateOf<VaultFile?>(null) }
    var deleteFile by remember { mutableStateOf<VaultFile?>(null) }
    var actionFolder by remember { mutableStateOf<File?>(null) }
    var renameFolderTarget by remember { mutableStateOf<File?>(null) }
    var infoFolder by remember { mutableStateOf<File?>(null) }
    var deleteFolder by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    fun launchPicker(dest: File) = documents.importFiles(repo, dest)
    fun addFiles() {
            when (folders.size) {
                0 -> { android.widget.Toast.makeText(ctx, tr("Buat folder dulu untuk menyimpan file"), android.widget.Toast.LENGTH_SHORT).show(); newDialog = true }
                else -> chooseDest = true
            }
    }
    LaunchedEffect(requestImport, home != null) {
        if (requestImport && home != null) {
            onImportHandled()
            addFiles()
        }
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { if (selectedFiles.isEmpty()) HomeGreeting(onTrash) else TopAppBar(title = { Text("${selectedFiles.size} ${tr("dipilih")}") },
            navigationIcon = { IconButton(onClick = { selectedFiles.clear() }) { Icon(Icons.Default.Close, tr("Batal pilih")) } },
            actions = {
                IconButton(onClick = { tagHome = true }) { Icon(Icons.Default.Label, tr("Kelola tag")) }
                IconButton(onClick = { val chosen = selectedFiles.toList(); selectedFiles.clear(); exportFiles(chosen) }) { Icon(Icons.Default.FileDownload, tr("Keluarkan file")) }
                IconButton(onClick = { selectedFiles.forEach { repo.setFav(it, true) }; selectedFiles.clear(); onChanged() }) { Icon(Icons.Default.Favorite, tr("Favorit")) }
                IconButton(onClick = {
                    if (Ops.running) Ops.showProgress() else {
                        trashFiles(repo, selectedFiles.toList(), onChanged)
                        selectedFiles.clear()
                    }
                }) { Icon(Icons.Default.Delete, tr("Pindahkan ke Sampah")) }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) },
        floatingActionButton = { if (showBottomNav) ExtendedFloatingActionButton(onClick = {
            addFiles()
        }, expanded = listState.isScrollingUp(), containerColor = Accent, contentColor = Color.White,
            icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("Tambah")) }) },
        bottomBar = { if (showBottomNav) NavigationBar(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp))
                .border(1.dp, Color(0x66708D7D), RoundedCornerShape(26.dp)),
            containerColor = Color(0xFF0D1527)
        ) {
                NavigationBarItem(true, {}, { Icon(Icons.Default.Home, null) }, label = { Text(tr("Beranda")) })
                NavigationBarItem(false, onRootFiles, { Icon(Icons.Default.Folder, null) }, label = { Text(tr("File")) })
                NavigationBarItem(false, onFav, { Icon(Icons.Default.FavoriteBorder, null) }, label = { Text(tr("Favorit")) })
                NavigationBarItem(false, onSettings, { Icon(Icons.Default.Settings, null) }, label = { Text(tr("Pengaturan")) })
            }
        }) { pad ->
        val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        PullToRefreshBox(state = pull, indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = Card, color = Accent
            )
        }, isRefreshing = refreshing, onRefresh = {
            if (!refreshing) { fresh = emptyList(); refreshing = true; refreshId++ }
        }, modifier = Modifier.fillMaxSize().padding(pad)) {
        val folderWidth = (LocalConfiguration.current.screenWidthDp * .415f).dp.coerceIn(136.dp, 174.dp)
        val coverHeight = folderWidth * .68f
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item(key = "cover", contentType = "cover") {
                VaultDashboardHeader(all.size, folders.size, home != null, onOpenSearch, onFav,
                    dashboardBackground, { cardAspect = it }) {
                    documents.choose(ActivityResultContracts.OpenDocument(), arrayOf("image/*", "video/*")) {
                        documents.wallpaper = it
                    }
                }
            }
            item(key = "folders-heading", contentType = "heading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { setDirectoryOpen(true) }.padding(vertical = 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Default.ViewList, null, Modifier.offset(y = 3.dp).size(23.dp), tint = Accent)
                            Text(tr("Folder saya"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text("${tr("Lihat semua")} (${folders.size})", Modifier.padding(start = 30.dp), color = Accent, fontSize = 10.sp, lineHeight = 13.sp)
                    }
                    if (folders.isNotEmpty()) TextButton(modifier = Modifier.offset(y = (-6).dp), onClick = { newDialog = true }) { Icon(Icons.Default.Add, null); Text(tr("Buat folder")) }
                }
            }
            if (home != null && folders.isEmpty()) item(key = "first-folder") {
                Box(Modifier.fillMaxWidth()) {
                    Column(Modifier.width(folderWidth).border(1.dp, Accent.copy(.46f), RoundedCornerShape(15.dp)).glassSurface(RoundedCornerShape(15.dp))
                        .clip(RoundedCornerShape(15.dp)).clickable { newDialog = true },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(coverHeight).background(Accent.copy(.12f)), Alignment.Center) {
                            Icon(Icons.Default.Add, null, Modifier.size(34.dp), tint = Accent)
                        }
                        Text(tr("Buat folder"), Modifier.padding(vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (folders.isNotEmpty()) item(key = "folder-strip", contentType = "folder-strip") {
                LazyRow(state = stripScroll, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(folders, key = { it.absolutePath }, contentType = { "folder" }) { f ->
                        val cover = home?.covers?.get(f)
                        Column(Modifier.width(folderWidth).border(1.dp, Accent.copy(.46f), RoundedCornerShape(15.dp)).glassSurface(RoundedCornerShape(15.dp)).clip(RoundedCornerShape(15.dp))
                            .bouncyClick(onClick = { onFolder(f) }, onLongClick = { actionFolder = f })) {
                            Box(Modifier.fillMaxWidth().height(coverHeight).background(Brush.linearGradient(listOf(Color(0xFFB3DCF1), Color(0xFFE5F4FC)))), contentAlignment = Alignment.Center) {
                                if (cover != null) FolderCover(repo, cover) else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(32.dp))
                                Text("${home?.counts?.get(f) ?: 0}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(f.name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                
                            }
                        }
                    }
                }
            }
            item(key = "recent-heading", contentType = "heading") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.PhotoLibrary, null, Modifier.size(23.dp), tint = Accent)
                    Text(tr("Media terbaru"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            item(key = "filters", contentType = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to tr("Semua"), MediaType.PHOTO to tr("Foto"), MediaType.VIDEO to tr("Video"), MediaType.COMIC to tr("Komik")).forEach { (type, label) ->
                        FilterChip(selected = filterName == type?.name, onClick = {
                            retainedRows = if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                                maxOf(retainedRows, shown.size) else 0
                            filterName = type?.name
                        },
                            label = { Text(label) }, shape = CircleShape)
                    }
                }
            }
            if (home != null && all.isNotEmpty() && shown.isEmpty()) item(key = "empty-category") {
                // Keep enough scroll range for the filter row even when the grid disappears.
                val viewport = with(androidx.compose.ui.platform.LocalDensity.current) {
                    listState.layoutInfo.viewportSize.height.toDp()
                }
                Text(tr("Belum ada file dalam kategori ini."), Modifier.fillMaxWidth().heightIn(min = (viewport - dockClearance).coerceAtLeast(72.dp)), color = Muted)
            }
            if (home != null && all.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.vault_mark), null, Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Brankas masih kosong.\nTekan + untuk menambah foto, video, atau komik."),
                        color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(onClick = backup.startRestore, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Restore, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(tr("Pulihkan dari backup"))
                    }
                }
            }
            items(shown, key = { it.first().file.absolutePath }, contentType = { "media-row" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { file -> Thumb(repo, file, Modifier.weight(1f), selected = if (selectedFiles.isNotEmpty()) selectedFiles.contains(file) else null, onToggle = { if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file) }, onLongClick = { if (file !in selectedFiles) selectedFiles.add(file) }) { if (selectedFiles.isNotEmpty()) { if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file) } else onFile(file, visibleMedia) } }; repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } }
            }
            if (shown.isNotEmpty() && retainedRows > shown.size) item(key = "filter-space") {
                val cell = ((LocalConfiguration.current.screenWidthDp - 32 - 6 * (cols - 1)) / cols + 14).dp
                Spacer(Modifier.height(cell * (retainedRows - shown.size).toFloat()))
            }
            item { Spacer(Modifier.height(dockClearance)) }
        }
        }
    }
    if (directoryOpen && home != null) FolderDirectory(repo, ordered, home, folderOrder, { order ->
        fresh = emptyList()
        folderOrder = order
        orderPrefs.edit().putInt("folder_order", order).apply()
        scope.launch { directoryScroll.scrollToItem(0); stripScroll.scrollToItem(0) }
    }, directoryScroll, { setDirectoryOpen(false) },
        { onFolder(it) }, { renameFolderTarget = it }, { deleteFolder = it }, { newDialog = true }, { actionFolder = it })
    if (chooseDest) VaultDialog(onDismissRequest = { chooseDest = false }, title = { Text(tr("Simpan ke folder")) }, confirmButton = {},
        dismissButton = { CancelButton(tr("Batal")) { chooseDest = false } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { chooseDest = false; newDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text(tr("Buat folder baru"))
                }
                folders.forEach { d ->
                    FolderLine(repo, d, home?.covers?.get(d), home?.counts?.get(d) ?: 0) {
                        chooseDest = false
                        launchPicker(d)
                    }
                }
            }
        })
    if (newDialog) NameDialog(tr("Folder Baru"), "") { n -> newDialog = false; if (n != null) { if (repo.createFolder(n)) {
        fresh = (repo.folders() - ordered.toSet()) + fresh
        setDirectoryOpen(false)
        onChanged()
    } else android.widget.Toast.makeText(ctx, tr("Nama folder tidak valid atau sudah digunakan"), android.widget.Toast.LENGTH_SHORT).show() } }
    actionFile?.let { file ->
        VaultDialog(
            onDismissRequest = { actionFile = null },
            icon = { Icon(Icons.Default.Description, null, tint = Accent) },
            title = { Text(file.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(file.file.extension.uppercase(), color = Muted, style = MaterialTheme.typography.labelMedium)
                    ActionRow(Icons.Default.CheckCircle, tr("Pilih beberapa")) { actionFile = null; selectedFiles.add(file) }
                    ActionRow(Icons.Default.Info, tr("Informasi")) { actionFile = null; infoFile = file }
                    ActionRow(Icons.Default.Delete, tr("Pindahkan ke Sampah"), destructive = true) { actionFile = null; deleteFile = file }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton(tr("Tutup")) { actionFile = null } }
        )
    }
    infoFile?.let { FileInfoDialog(repo, it) { infoFile = null } }
    deleteFile?.let { file -> VaultDialog(onDismissRequest = { deleteFile = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text(tr("Hapus file?")) }, text = { Text(tr("File akan dipindahkan ke Sampah selama 30 hari.")) }, confirmButton = { ConfirmButton(tr("Ya, hapus"), destructive = true) { deleteFile = null; scope.launch { withContext(Dispatchers.IO) { repo.delete(file) }; onChanged() } } }, dismissButton = { CancelButton(tr("Tidak")) { deleteFile = null } }) }
    var chosen by remember { mutableStateOf(emptySet<File>()) }
    var chooseFolders by remember { mutableStateOf(false) }
    var confirmFolders by remember { mutableStateOf(false) }
    if (chooseFolders) VaultDialog(onDismissRequest = { chooseFolders = false },
        title = { Text("${tr("Pilih folder")} · ${chosen.size}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(folders, key = { it.absolutePath }) { dir ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(dir in chosen, { checked -> chosen = if (checked) chosen + dir else chosen - dir })
                            Box(Modifier.weight(1f)) {
                                FolderLine(repo, dir, home?.covers?.get(dir), home?.counts?.get(dir) ?: 0) {
                                    chosen = if (dir in chosen) chosen - dir else chosen + dir
                                }
                            }
                        }
                    }
                }
                if (chosen.isNotEmpty()) {
                    Text(tr("Simpan backup terpisah dari backup utama agar tidak tertimpa."), color = Muted, fontSize = 12.sp)
                    ActionRow(Icons.Default.Backup, tr("Backup")) { chooseFolders = false; backup.startFolders(chosen) }
                    ActionRow(Icons.Default.FileDownload, tr("Ekspor ke Downloads")) {
                        chooseFolders = false
                        val dirs = chosen.toList()
                        scope.launch {
                            val files = withContext(Dispatchers.IO) { dirs.flatMap { repo.files(it) } }
                            if (files.isEmpty()) android.widget.Toast.makeText(ctx, tr("Folder kosong"), 0).show()
                            else exportFiles(files)
                        }
                    }
                    ActionRow(Icons.Default.DeleteOutline, tr("Hapus folder"), destructive = true) {
                        chooseFolders = false; confirmFolders = true
                    }
                }
            }
        }, confirmButton = {}, dismissButton = { CancelButton { chooseFolders = false } })
    if (confirmFolders) VaultDialog({ confirmFolders = false },
        title = { Text(tr("Hapus %d folder?").format(chosen.size)) },
        text = { Text(tr("Isi folder akan dipindahkan ke Sampah selama 30 hari.")) },
        confirmButton = { ConfirmButton(tr("Hapus"), destructive = true) {
            confirmFolders = false
            trashFolders(repo, chosen.toList(), onChanged)
        } }, dismissButton = { CancelButton { confirmFolders = false } })
    actionFolder?.let { folder ->
        VaultDialog(
            onDismissRequest = { actionFolder = null },
            icon = { Icon(Icons.Default.Folder, null, tint = Accent) },
            title = { Text(folder.name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) },
            text = {
                Column {
                    Text("${home?.counts?.get(folder) ?: 0} ${tr("file")}", color = Muted)
                    DropdownMenuItem(text = { Text(tr("Pilih beberapa")) }, leadingIcon = { Icon(Icons.Default.CheckCircle, null) },
                        onClick = { actionFolder = null; chosen = setOf(folder); chooseFolders = true })
                    DropdownMenuItem(text = { Text(tr("Ganti Nama")) }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { actionFolder = null; renameFolderTarget = folder })
                    DropdownMenuItem(text = { Text(tr("Informasi")) }, leadingIcon = { Icon(Icons.Default.Info, null) },
                        onClick = { actionFolder = null; infoFolder = folder })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(tr("Hapus Folder"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { actionFolder = null; deleteFolder = folder })
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton(tr("Tutup")) { actionFolder = null } }
        )
    }
    renameFolderTarget?.let { folder -> NameDialog(tr("Ganti Nama Folder"), folder.name) { name ->
        renameFolderTarget = null
        if (name != null) {
            if (repo.renameFolder(folder, name)) onChanged()
            else android.widget.Toast.makeText(ctx, tr("Nama folder tidak valid atau sudah digunakan"), android.widget.Toast.LENGTH_SHORT).show()
        }
    } }
    infoFolder?.let { FolderInfoDialog(it) { infoFolder = null } }
    deleteFolder?.let { folder -> VaultDialog(onDismissRequest = { deleteFolder = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text(tr("Hapus folder?")) }, text = { Text(tr("Isi folder akan dipindahkan ke Sampah selama 30 hari.")) }, confirmButton = { ConfirmButton(tr("Ya, hapus"), destructive = true) { deleteFolder = null; trashFolders(repo, listOf(folder), onChanged) } }, dismissButton = { CancelButton(tr("Tidak")) { deleteFolder = null } }) }
}
private val Color0d get() = if (nightMode) Card else androidx.compose.ui.graphics.Color(0xFFF1F9FF)

private fun Modifier.glassSurface(shape: RoundedCornerShape = RoundedCornerShape(20.dp)): Modifier =
    this.clip(shape)
        .background(Brush.linearGradient(listOf(Card, Card2, Bg)))
        .border(1.dp, Brush.linearGradient(listOf(Color(0x99B9D2FF), Color(0x224F83D8), Color(0x667A91B8))), shape)

@Composable
fun NameDialog(title: String, init: String, done: (String?) -> Unit) {
    var t by remember { mutableStateOf(init) }
    VaultDialog(onDismissRequest = { done(null) }, title = { Text(title) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text(tr("Nama folder")) }) },
        confirmButton = { ConfirmButton(tr("Simpan")) { done(t.ifBlank { null }) } },
        dismissButton = { CancelButton(tr("Batal")) { done(null) } })
}

/* ---------- FOLDER / FAVORIT ---------- */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderScreen(repo: VaultRepository, folder: File?, version: Int, onBack: () -> Unit, onFile: (VaultFile, List<VaultFile>, Int, Int) -> Unit, onChanged: () -> Unit, initialScrollIndex: Int = 0, initialScrollOffset: Int = 0, rootFiles: Boolean = false, onHome: () -> Unit = onBack, onRootFiles: () -> Unit = onBack, onFav: () -> Unit = onBack, onSettings: () -> Unit = onBack, clipboard: List<VaultFile> = emptyList(), onClipboardChange: (List<VaultFile>) -> Unit = {}, showBottomNav: Boolean = true, queryState: FolderQuery, catalog: VaultCatalog, requestImport: Boolean = false, onImportHandled: () -> Unit = {}) {
    val tabKey = if (rootFiles) "root" else folder?.absolutePath ?: "fav"
    var tab by remember(tabKey) { mutableStateOf(TabMemory.get(tabKey)) }
    val sel = remember { mutableStateListOf<VaultFile>() }
    var keepSelection by remember { mutableStateOf(false) }
    val selecting = keepSelection || sel.isNotEmpty()
    LaunchedEffect(sel.size) { if (sel.isNotEmpty()) keepSelection = false }
    androidx.activity.compose.BackHandler(enabled = selecting) { keepSelection = false; sel.clear() }
    var menu by remember { mutableStateOf(false) }; var rename by remember { mutableStateOf(false) }; var moveDlg by remember { mutableStateOf(false) }
    var sortSheet by remember { mutableStateOf(false) }
    val returningToResults = remember(queryState) { queryState.open }
    val folderSearchOpen = queryState.open
    val folderSearch = queryState.text
    var editingTags by remember { mutableStateOf(false) }
    if (editingTags) TagEditor(repo, sel, { editingTags = false }) { editingTags = false; sel.clear(); onChanged() }
    var selMenu by remember { mutableStateOf(false) }
    var sortSpec by remember(tabKey) { mutableStateOf(SortSpec.decode(repo.sortSpecFor(tabKey))) }
    // Menu "Gambar" kini menampilkan semua jenis media (foto, video, komik) lewat tab, bukan hanya foto.
    val loaded by produceState<List<VaultFile>?>(catalog.lists[tabKey], catalog, tabKey) {
        value = catalog.lists[tabKey] ?: withContext(Dispatchers.IO) {
            if (rootFiles) repo.rootFiles() else if (folder == null) repo.favorites() else repo.files(folder)
        }.also { if (rootFiles || folder == null) catalog.lists[tabKey] = it }
    }
    val source = loaded.orEmpty()
    val tabCounts = remember(source) { source.groupingBy { it.type }.eachCount() + (null to source.size) }
    // null means loading. A loaded empty list is a final result, even when tags are absent.
    val needsTags = folderSearch.isNotBlank() && source.isNotEmpty()
    val tags by produceState<Map<String, String>?>(null, version, needsTags) {
        value = if (needsTags) withContext(Dispatchers.IO) { repo.tagIndex() } else null
    }
    val sorted by produceState<List<VaultFile>?>(null, loaded, tab, sortSpec, folderSearch, tags) {
        val files = loaded ?: return@produceState
        if (files.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        val type = tab
        val query = folderSearch
        val tagSnapshot = tags
        if (query.isNotBlank() && tagSnapshot == null) return@produceState
        val order = sortSpec
        value = withContext(Dispatchers.IO) {
            sortFiles(files.filter { (type == null || it.type == type) &&
                (query.isBlank() || it.name.contains(query, ignoreCase = true) || tagSnapshot?.get(it.file.absolutePath)?.contains(query.trim(), true) == true) }, order, ::fileTypeSortRank)
        }
    }
    val items = sorted.orEmpty()
    // Bila tab aktif kosong tetapi tab lain berisi, pindah otomatis supaya file yang baru diunggah langsung terlihat.
    LaunchedEffect(source) {
        if (source.isNotEmpty() && tab != null && (tabCounts[tab] ?: 0) == 0) {
            listOf(MediaType.PHOTO, MediaType.VIDEO, MediaType.COMIC).firstOrNull { (tabCounts[it] ?: 0) > 0 }?.let { tab = it; TabMemory.set(tabKey, it) }
        }
    }
    val savedGridPosition = GridScrollMemory.get(tabKey)
    val baseGrid = rememberLazyGridState(
        initialFirstVisibleItemIndex = if (savedGridPosition.first > 0 || savedGridPosition.second > 0) savedGridPosition.first else initialScrollIndex,
        initialFirstVisibleItemScrollOffset = if (savedGridPosition.first > 0 || savedGridPosition.second > 0) savedGridPosition.second else initialScrollOffset
    )
    val gridState = if (folderSearchOpen) remember(queryState) {
        queryState.grid ?: androidx.compose.foundation.lazy.grid.LazyGridState().also { queryState.grid = it }
    } else baseGrid
    LaunchedEffect(gridState, tabKey) {
        if (folderSearchOpen) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> GridScrollMemory.set(tabKey, index, offset) }
    }
    val ctx = LocalContext.current
    val exportFiles = rememberExportUi(repo, onChanged)
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var actionFile by remember { mutableStateOf<VaultFile?>(null) }
    var coverTarget by remember { mutableStateOf<VaultFile?>(null) }
    var infoFile by remember { mutableStateOf<VaultFile?>(null) }
    var deleteFile by remember { mutableStateOf<VaultFile?>(null) }
    var actionFolder by remember { mutableStateOf(false) }
    var infoFolder by remember { mutableStateOf(false) }
    var deleteFolder by remember { mutableStateOf(false) }
    val documents = checkNotNull(LocalDocuments.current)
    fun pickFiles() {
        val destination = folder ?: if (rootFiles) repo.rootFolder() else return
        documents.importFiles(repo, destination)
    }
    LaunchedEffect(requestImport) {
        if (rootFiles && requestImport) {
            onImportHandled()
            pickFiles()
        }
    }
    val searchGlass = if (folderSearchOpen && !selecting) rememberDockFrost() else null
    if (searchGlass != null) Box(Modifier.fillMaxSize().then(searchGlass.source).skyBackdrop())
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { TopAppBar(title = {
                val heading = if (selecting) "${sel.size} ${tr("dipilih")}"
                    else if (rootFiles) tr("Di Luar Folder") else folder?.name ?: tr("Favorit")
                Text(heading, Modifier.fillMaxWidth().padding(end = 6.dp).basicMarquee(iterations = Int.MAX_VALUE),
                    maxLines = 1, fontSize = 21.sp)
            },
            navigationIcon = { if (selecting) IconButton({ keepSelection = false; sel.clear() }) { Icon(Icons.Default.Close, tr("Batal pilih")) } else if (!rootFiles && folder != null) IconButton(onBack) { Icon(Icons.Default.ArrowBack, tr("Kembali")) } },
            actions = {
                if (!selecting) {
                    if (searchGlass == null) IconButton(onClick = { queryState.open = true }) {
                        Icon(Icons.Default.Search, tr("Cari file di sini"))
                    } else {
                        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                        val close = { queryState.text = ""; queryState.open = false; queryState.grid = null }
                        LaunchedEffect(Unit) { if (!returningToResults || folderSearch.isEmpty()) focus.requestFocus() }
                        androidx.activity.compose.BackHandler(onBack = close)
                        Row(Modifier.padding(end = 4.dp).width((LocalConfiguration.current.screenWidthDp * .45f).dp.coerceIn(124.dp, 232.dp))
                            .height(44.dp).then(searchGlass.bounds).background(glassBrush, CircleShape)
                            .border(1.dp, Line.copy(.6f), CircleShape).padding(start = 11.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.text.BasicTextField(folderSearch, { queryState.text = it },
                                modifier = Modifier.weight(1f).focusRequester(focus), singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
                                decorationBox = { field ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (folderSearch.isEmpty()) Text(tr("Cari…"), fontSize = 13.sp, color = Muted, maxLines = 1)
                                        field()
                                    }
                                })
                            IconButton(onClick = close, modifier = Modifier.size(42.dp)) {
                                Icon(Icons.Default.Close, tr("Tutup pencarian"), Modifier.size(17.dp))
                            }
                        }
                    }
                    if (folder != null) Box {
                        FilledTonalIconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, tr("Tindakan folder")) }
                        GlassActions(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text(tr("Ubah Nama")) }, onClick = { menu = false; rename = true })
                            DropdownMenuItem(text = { Text(tr("Informasi Folder")) }, onClick = { menu = false; infoFolder = true })
                            DropdownMenuItem(text = { Text(tr("Hapus Folder")) }, onClick = { menu = false; deleteFolder = true })
                        }
                    }
                } else {
                    val inFav = folder == null && !rootFiles
                    IconButton(onClick = { val allSelected = sel.size == items.size && sel.toSet().containsAll(items)
                        sel.clear()
                        keepSelection = allSelected
                        if (!allSelected) sel.addAll(items)
                    }) { ChecklistIcon(sel.size == items.size) }
                    IconButton(enabled = sel.isNotEmpty(), onClick = { sel.forEach { repo.setFav(it, !inFav) }; sel.clear(); onChanged() }) {
                        Icon(if (inFav) Icons.Default.FavoriteBorder else Icons.Default.Favorite, if (inFav) tr("Hapus dari favorit") else tr("Favorit"))
                    }
                    Box {
                        FilledTonalIconButton(enabled = sel.isNotEmpty(), onClick = { selMenu = true }) { Icon(Icons.Default.MoreVert, tr("Tindakan lain")) }
                        GlassActions(selMenu, { selMenu = false }) {
                            val photo = sel.singleOrNull()
                            if (folder != null && photo != null && photo.type == MediaType.PHOTO && photo.file.parentFile == folder)
                                DropdownMenuItem(text = { Text(tr("Jadikan sampul folder")) },
                                    leadingIcon = { Icon(Icons.Default.Image, null) }, onClick = {
                                        repo.chooseFolderCover(folder, photo)
                                        selMenu = false; sel.clear(); keepSelection = false; onChanged()
                                    })
                            DropdownMenuItem(text = { Text(tr("Kelola tag")) }, leadingIcon = { Icon(Icons.Default.Label, null) },
                                onClick = { selMenu = false; editingTags = true })
                            DropdownMenuItem(text = { Text(tr("Pindahkan file")) }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
                                onClick = { selMenu = false; moveDlg = true })
                            if (folder != null) DropdownMenuItem(text = { Text(tr("Salin")) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                                onClick = { selMenu = false; onClipboardChange(sel.toList()); sel.clear() })
                            DropdownMenuItem(text = { Text(tr("Keluarkan file")) }, leadingIcon = { Icon(Icons.Default.FileDownload, null) },
                                onClick = { selMenu = false; val chosen = sel.toList(); sel.clear(); exportFiles(chosen) })
                            DropdownMenuItem(text = { Text(tr("Pindahkan ke Sampah"), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF6B73)) },
                                onClick = { selMenu = false; confirmDelete = true })
                        }
                    }
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) },
        floatingActionButton = { if (folder != null || (rootFiles && showBottomNav)) FloatingActionButton(
            onClick = { pickFiles() },
            containerColor = Accent, contentColor = Color.White
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Add, tr("Tambah file"))
                androidx.compose.animation.AnimatedVisibility(
                    visible = gridState.isScrollingUp() || items.size < 12,
                    enter = androidx.compose.animation.expandHorizontally(tween(230), expandFrom = Alignment.Start) +
                        androidx.compose.animation.fadeIn(tween(160)),
                    exit = androidx.compose.animation.shrinkHorizontally(tween(230), shrinkTowards = Alignment.Start) +
                        androidx.compose.animation.fadeOut(tween(120))
                ) { Text(tr("Tambah"), Modifier.padding(start = 8.dp)) }
            }
        } },
        bottomBar = {
            if (showBottomNav && (folder == null || rootFiles)) NavigationBar(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0x66708D7D), RoundedCornerShape(26.dp)),
                containerColor = Color0d
            ) {
                NavigationBarItem(false, onHome, { Icon(Icons.Default.Home, null) }, label = { Text(tr("Beranda")) })
                NavigationBarItem(rootFiles, onRootFiles, { Icon(Icons.Default.Image, null) }, label = { Text(tr("Gambar")) })
                NavigationBarItem(!rootFiles, onFav, { Icon(Icons.Default.FavoriteBorder, null) }, label = { Text(tr("Favorit")) })
                NavigationBarItem(false, onSettings, { Icon(Icons.Default.Settings, null) }, label = { Text(tr("Pengaturan")) })
            } else if (folder != null && !selecting && clipboard.isNotEmpty()) BottomAppBar(containerColor = Color0d) {
                TextButton(onClick = {
                    val pending = clipboard.toList()
                    val copied = mutableSetOf<VaultFile>()
                    Ops.start(tr("Menyalin file"), onDone = {
                        onClipboardChange(pending.filterNot { it in copied })
                        onChanged()
                    }) { report ->
                        pending.forEachIndexed { i, item ->
                            kotlinx.coroutines.yield()
                            report(i.toFloat() / pending.size, "${i + 1} ${tr("dari")} ${pending.size} · ${item.name}")
                            if (repo.copy(item, folder)) copied.add(item)
                            report((i + 1f) / pending.size, "${i + 1} ${tr("dari")} ${pending.size} · ${item.name}")
                        }
                        "${copied.size} ${tr("dari")} ${pending.size} ${tr("file disalin.")}"
                    }
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentPaste, null)
                    Spacer(Modifier.width(8.dp))
                    Text("${tr("Tempel")} ${clipboard.size} ${tr("file")}")
                }
                IconButton(onClick = { onClipboardChange(emptyList()) }) { Icon(Icons.Default.Close, tr("Batalkan salin")) }
            }
        }) { pad ->
        Column(Modifier.padding(pad)) {
            MediaTabs(tab) { tab = it; TabMemory.set(tabKey, it); sel.clear() }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${items.size} ${tr("file")}", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                AssistChip(
                    onClick = { sortSheet = true },
                    label = { Text(sortSpec.summary()) },
                    leadingIcon = { Icon(Icons.Default.Sort, null, Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(12.dp)
                )
            }
            if (loaded == null || sorted == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (items.isEmpty()) EmptyState(tab, if (folder == null && !rootFiles) tr("Tandai file dengan ikon hati supaya muncul di sini.") else tr("Tekan Tambah untuk menyimpan file ke sini."))
            if (items.isNotEmpty()) Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(state = gridState, columns = GridCells.Adaptive(minSize = 104.dp), contentPadding = PaddingValues(start = 10.dp, top = 4.dp, end = 10.dp, bottom = if (folder == null) dockClearance else 88.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items, key = { it.file.absolutePath }) { f ->
                        Thumb(repo, f,
                            selected = if (selecting) sel.contains(f) else null,
                            onToggle = { if (sel.contains(f)) sel.remove(f) else sel.add(f) },
                            onLongClick = { if (f !in sel) sel.add(f) }
                        ) {
                            if (selecting) {
                                if (sel.contains(f)) sel.remove(f) else sel.add(f)
                            } else onFile(f, items, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
                        }
                    }
                }
                FastScrollbar(gridState, items.size, Modifier.align(Alignment.CenterEnd).padding(top = 8.dp, bottom = if (folder == null) dockClearance else 92.dp))
            }
        }
    }
    if (confirmDelete) VaultDialog(onDismissRequest = { confirmDelete = false }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text(tr("Konfirmasi Hapus")) }, text = { Text("${sel.size} ${tr("file akan dipindahkan ke Sampah selama 30 hari.")}") }, confirmButton = { ConfirmButton(tr("Ya, hapus"), destructive = true) { confirmDelete = false
            if (Ops.running) Ops.showProgress() else {
                trashFiles(repo, sel.toList(), onChanged)
                sel.clear()
                keepSelection = false
            } } }, dismissButton = { CancelButton(tr("Tidak")) { confirmDelete = false } })
    if (rename && folder != null) NameDialog(tr("Ubah Nama"), folder.name) { n -> rename = false; if (n != null) { if (repo.renameFolder(folder, n)) { onChanged(); onBack() } else android.widget.Toast.makeText(ctx, tr("Nama folder tidak valid atau sudah digunakan"), android.widget.Toast.LENGTH_SHORT).show() } }
    if (moveDlg) VaultDialog({ moveDlg = false }, title = { Text(tr("Pindahkan ke")) }, confirmButton = {},
        text = {
            val destinations by produceState<List<Pair<File, List<VaultFile>>>?>(null, version) {
                value = withContext(Dispatchers.IO) { (listOf(repo.rootFolder()) + repo.folders()).filter { dest ->
                    sel.any { it.file.parentFile != dest }
                }.map { it to repo.files(it) } }
            }
            if (destinations == null) CircularProgressIndicator()
            else if (destinations.isNullOrEmpty()) Text(tr("Belum ada folder tujuan."))
            else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(destinations.orEmpty(), key = { it.first.absolutePath }) { (d, files) ->
                    FolderLine(repo, d, repo.folderCover(d, files), files.size) {
                        val selected = sel.toList()
                        moveDlg = false
                        if (Ops.running) Ops.showProgress() else {
                            sel.clear(); keepSelection = false
                            val pending = selected.filter { it.file.parentFile != d }
                            Ops.start(tr("Memindahkan file"), onDone = onChanged) { report ->
                                var moved = 0
                                pending.forEachIndexed { index, file ->
                                    kotlinx.coroutines.yield()
                                    report(index.toFloat() / pending.size, file.name)
                                    if (repo.move(file, d)) moved++
                                    report((index + 1f) / pending.size, file.name)
                                }
                                "$moved ${tr("dari")} ${pending.size} ${tr("file dipindahkan.")}"
                            }
                        }
                    }
                }
            }
        }, dismissButton = { CancelButton { moveDlg = false } })
    actionFile?.let { file ->
        VaultDialog(
            onDismissRequest = { actionFile = null },
            icon = { Icon(Icons.Default.Description, null, tint = Accent) },
            title = { Text(file.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(file.file.extension.uppercase(), color = Muted, style = MaterialTheme.typography.labelMedium)
                    ActionRow(Icons.Default.CheckCircle, tr("Pilih beberapa")) { actionFile = null; sel.add(file) }
                    ActionRow(Icons.Default.Info, tr("Informasi")) { actionFile = null; infoFile = file }
                    ActionRow(Icons.Default.Delete, tr("Pindahkan ke Sampah"), destructive = true) { actionFile = null; deleteFile = file }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton(tr("Tutup")) { actionFile = null } }
        )
    }
    infoFile?.let { FileInfoDialog(repo, it) { infoFile = null } }
    deleteFile?.let { file -> VaultDialog(onDismissRequest = { deleteFile = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text(tr("Hapus file?")) }, text = { Text(tr("File akan dipindahkan ke Sampah selama 30 hari.")) }, confirmButton = { ConfirmButton(tr("Ya, hapus"), destructive = true) { deleteFile = null; scope.launch { withContext(Dispatchers.IO) { repo.delete(file) }; onChanged() } } }, dismissButton = { CancelButton(tr("Tidak")) { deleteFile = null } }) }

    if (infoFolder && folder != null) FolderInfoDialog(folder) { infoFolder = false }
    if (deleteFolder && folder != null) VaultDialog(onDismissRequest = { deleteFolder = false }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text(tr("Hapus folder?")) }, text = { Text(tr("Isi folder akan dipindahkan ke Sampah selama 30 hari.")) }, confirmButton = { ConfirmButton(tr("Ya, hapus"), destructive = true) { deleteFolder = false; trashFolders(repo, listOf(folder)) {
            onChanged()
            if (scope.isActive && !folder.exists()) onBack()
        } } }, dismissButton = { CancelButton(tr("Tidak")) { deleteFolder = false } })
    if (sortSheet) SortSheet(
        current = sortSpec,
        onChange = { new ->
            sortSpec = new
            repo.saveSortSpec(tabKey, new.encode())
            if (new.field == SortField.TYPE) { tab = null; TabMemory.set(tabKey, null) }
        },
        onDismiss = { sortSheet = false }
    )
}

/* ---------- PENGATURAN ---------- */
@Composable
private fun SettingHelp(title: String, explanation: String) {
    var visible by remember { mutableStateOf(false) }
    IconButton(onClick = { visible = true }, modifier = Modifier.width(48.dp).height(36.dp)) {
        Icon(Icons.Default.Info, "Info · $title", tint = Accent.copy(.85f), modifier = Modifier.size(18.dp))
    }
    if (visible) VaultDialog(onDismissRequest = { visible = false },
        title = { Text(title) },
        text = { Text(tr(explanation), Modifier.verticalScroll(rememberScrollState()), color = MaterialTheme.colorScheme.onSurface) },
        confirmButton = { ConfirmButton(tr("Tutup")) { visible = false } })
}

@Composable
internal fun SettingCard(
    title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, explanation: String? = null,
    caption: (@Composable () -> Unit)? = null,
    action: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { Icon(Icons.Default.ChevronRight, null, tint = Muted) },
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth()) {
        if (explanation != null || caption != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { caption?.invoke() }
                if (explanation != null) SettingHelp(title, explanation)
            }
        }
        Column(Modifier.fillMaxWidth().clip(shape).background(Card).border(1.dp, Line.copy(.5f), shape)) {
            Row(Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(onClick = action) else Modifier)
                .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(Accent.copy(.11f), RoundedCornerShape(12.dp)), Alignment.Center) {
                    Icon(icon, null, tint = Accent, modifier = Modifier.size(21.dp))
                }
                Text(title, Modifier.weight(1f).padding(horizontal = 10.dp).basicMarquee(), maxLines = 1, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold)
                trailing()
            }
            if (content != null) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), content = content)
        }
    }
}

@Composable
private fun PendingFiles(repo: VaultRepository, revision: Int) {
    var show by remember { mutableStateOf(false) }
    val status by produceState<VaultRepository.BackupStatus?>(null, repo, revision, Ops.completed, Ops.running) {
        value = null
        if (!Ops.running) value = withContext(Dispatchers.IO) { repo.backupStatus() }
    }
    val snapshot = status
    val ready = snapshot != null && !Ops.running
    val count = snapshot?.pending?.size
    val label = tr("File belum dicadangkan")
    Text(if (ready) "$label · $count" else "$label …",
        modifier = Modifier.clickable(enabled = ready) { show = true }.padding(horizontal = 4.dp, vertical = 7.dp),
        color = Muted, fontSize = 12.sp)
    if (show && snapshot != null && ready) VaultDialog(onDismissRequest = { show = false },
        title = { Text("$label · $count") },
        text = { LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(when {
                    !snapshot.recorded -> tr("Belum ada catatan backup penuh.")
                    snapshot.completedAt > 0 -> tr("Backup penuh") + " · " + java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(snapshot.completedAt))
                    else -> tr("Berdasarkan catatan backup sebelumnya.")
                }, color = Muted, fontSize = 12.sp)
            }
            if (snapshot.pending.isEmpty()) item { Text(tr("Tidak ada file yang perlu dicadangkan.")) }
            items(snapshot.pending, key = { it.file.absolutePath }) { file ->
                Column {
                    Text(file.name, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold)
                    Text(if (file.file.parentFile == repo.rootFolder()) tr("Utama") else file.file.parentFile?.name.orEmpty(),
                        color = Muted, fontSize = 12.sp)
                }
            }
        } }, confirmButton = { ConfirmButton(tr("Tutup")) { show = false } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(pm: PinManager, repo: VaultRepository, onChanged: () -> Unit, onBack: () -> Unit, onCheckUpdates: () -> Unit, checkingUpdates: Boolean) {
    val ctx = LocalContext.current
    val canBio = remember(pm) { supportsStrongBiometrics(ctx) }
    var bio by remember { mutableStateOf(pm.biometric && canBio) }
    var auto by remember { mutableStateOf(pm.autoLockMs) }
    var pinDlg by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val backup = rememberBackupUi(repo, onChanged)
    var moveOrig by remember { mutableStateOf(repo.moveOriginals) }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { TopAppBar(title = { Text(tr("Pengaturan")) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = dockClearance).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StoragePanel(repo, onChanged)
            SettingCard(tr("Tema gelap"), Icons.Default.DarkMode,
                trailing = { Switch(nightMode, onCheckedChange = {
                    nightMode = it
                    ctx.getSharedPreferences("appearance", 0).edit().putBoolean("dark", it).apply()
                }) })
            Text(tr("Keamanan"), color = Muted, fontWeight = FontWeight.SemiBold)
            SettingCard(tr("Izinkan tangkap layar"), Icons.Default.Screenshot,
                "Saat aktif, isi brankas yang terbuka bisa terlihat dalam rekaman dan pratinjau aplikasi terbaru.",
                trailing = { Switch(allowCapture, onCheckedChange = { enabled ->
                    allowCapture = enabled
                    ctx.getSharedPreferences("appearance", 0).edit().putBoolean("allowCapture", enabled).apply()
                }) })
            SettingCard(tr("Ubah PIN"), Icons.Default.Lock,
                action = { pinDlg = true })
            SettingCard(tr("Aktifkan Biometrik"), Icons.Default.Fingerprint,
                action = {
                    if (canBio) { bio = !bio; pm.biometric = bio }
                    else android.widget.Toast.makeText(ctx, tr("Biometrik kuat tidak tersedia"), android.widget.Toast.LENGTH_SHORT).show()
                }, trailing = { Switch(bio, { bio = it; pm.biometric = it }, enabled = canBio) })
            SettingCard(tr("Kunci Otomatis"), Icons.Default.Timer,
                trailing = {}) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("Langsung") to 0L, tr("1 menit") to 60_000L, tr("5 menit") to 300_000L).forEach { (l, v) ->
                        FilterChip(auto == v, { auto = v; pm.autoLockMs = v }, { Text(l) }) }
                }
            }
            Text(tr("File"), color = Muted, fontWeight = FontWeight.SemiBold)
            SettingCard(tr("Pindahkan file asli"), Icons.Default.DriveFileMove,
                tr("Setelah impor berhasil, Astra Vault meminta penghapusan file asli dari lokasi asal. Nonaktifkan untuk menyimpan kedua salinan."),
                action = { moveOrig = !moveOrig; repo.moveOriginals = moveOrig },
                trailing = { Switch(moveOrig, { moveOrig = it; repo.moveOriginals = it }) })
            Text(tr("Cadangan"), color = Muted, fontWeight = FontWeight.SemiBold)
            var received by remember { mutableIntStateOf(0) }
            SettingCard(tr("Buat Backup"), Icons.Default.Backup,
                "Cadangan .dhikabak dilindungi password dan tidak menyertakan PIN. Cadangkan sebelum menghapus aplikasi.",
                caption = { PendingFiles(repo, received) }, action = backup.startBackup)
            SettingCard(tr("Pulihkan Backup"), Icons.Default.Restore,
                action = backup.startRestore)
            Text(tr("Berbagi file"), color = Muted, fontWeight = FontWeight.SemiBold)
            NearbySharePanel(repo, { received++; onChanged() }, backup.startRestore)
            Text(tr("Tentang"), color = Muted, fontWeight = FontWeight.SemiBold)
            LanguageSetting()
            val versionName = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "-"
            SettingCard(tr("Periksa Pembaruan"), Icons.Default.SystemUpdate,
                action = if (checkingUpdates) null else onCheckUpdates, trailing = {
                    if (checkingUpdates) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("v$versionName", color = Muted, fontSize = 12.sp)
                })
            SupportLinks()
        }
    }
    if (pinDlg) {
        var old by remember { mutableStateOf("") }
        var new by remember { mutableStateOf("") }
        var repeatPin by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        val currentDigits = remember(pm) { pm.pinDigits }
        val kb = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword)
        val hide = androidx.compose.ui.text.input.PasswordVisualTransformation()
        VaultDialog({ if (!saving) pinDlg = false }, secure = true, title = { Text(tr("Ubah PIN")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(old, { if (PinPolicy.acceptsInput(it, currentDigits)) old = it },
                    enabled = !saving, label = { Text(tr("PIN lama")) }, singleLine = true, keyboardOptions = kb, visualTransformation = hide)
                OutlinedTextField(new, { if (PinPolicy.acceptsInput(it, PinPolicy.NEW_DIGITS)) new = it },
                    enabled = !saving, label = { Text(tr("PIN baru (6 digit)")) }, singleLine = true, keyboardOptions = kb, visualTransformation = hide)
                OutlinedTextField(repeatPin, { if (PinPolicy.acceptsInput(it, PinPolicy.NEW_DIGITS)) repeatPin = it },
                    enabled = !saving, label = { Text(tr("Ulangi PIN")) }, singleLine = true, keyboardOptions = kb, visualTransformation = hide)
                if (PinPolicy.validNew(repeatPin) && new != repeatPin) Text(tr("PIN tidak sama"), color = MaterialTheme.colorScheme.error)
            } },
            confirmButton = { ConfirmButton(tr(if (saving) "Memeriksa PIN…" else "Simpan"),
                enabled = !saving && old.length == currentDigits && PinPolicy.validNew(new) && new == repeatPin) {
                saving = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { pm.changePin(old, new) }
                    saving = false
                    old = ""
                    android.widget.Toast.makeText(ctx, if (ok) tr("PIN diubah") else tr("PIN lama salah / PIN baru tidak valid"), android.widget.Toast.LENGTH_SHORT).show()
                    if (ok) pinDlg = false
                }
            } },
            dismissButton = { CancelButton(tr("Batal")) { if (!saving) pinDlg = false } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(repo: VaultRepository, onBack: () -> Unit, onChanged: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<List<VaultRepository.TrashedFile>>(emptyList()) }
    val busy = Ops.running
    val selected = remember { mutableStateListOf<String>() }
    var keepSelection by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty() || keepSelection
    fun clearSelection() {
        selected.clear()
        keepSelection = false
    }
    androidx.activity.compose.BackHandler(enabled = selecting) { clearSelection() }
    val items by produceState(emptyList<VaultRepository.TrashedFile>(), version, Ops.completed) {
        value = withContext(Dispatchers.IO) { repo.trashedFiles() }
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = {
        TopAppBar(title = {
            Text(if (selecting) "${selected.size} ${tr("dipilih")}" else tr("Sampah"), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }, navigationIcon = {
            IconButton({ if (selecting) clearSelection() else onBack() }) {
                Icon(if (selecting) Icons.Default.Close else Icons.Default.ArrowBack, tr("Kembali"))
            }
        }, actions = {
            if (busy) {
                IconButton(onClick = { Ops.showProgress() }) { CircularProgressIndicator(Modifier.size(24.dp)) }
            } else if (selecting) {
                val all = items.isNotEmpty() && selected.size == items.size
                IconButton(onClick = {
                    selected.clear()
                    keepSelection = all
                    if (!all) selected.addAll(items.map { it.file.absolutePath })
                }) { ChecklistIcon(all) }
                IconButton(enabled = selected.isNotEmpty(), onClick = {
                    val paths = selected.toSet()
                    val targets = items.filter { it.file.absolutePath in paths }
                    clearSelection()
                    Ops.start(tr("Memulihkan file"), onDone = onChanged) { report ->
                        var restored = 0
                        targets.forEachIndexed { i, item ->
                            kotlinx.coroutines.yield()
                            if (repo.restore(item)) restored++
                            report((i + 1f) / targets.size, "${i + 1} ${tr("dari")} ${targets.size} · ${item.originalName}")
                        }
                        "$restored ${tr("dari")} ${targets.size} ${tr("file dipulihkan")}."
                    }
                }) { Icon(Icons.Default.Restore, tr("Pulihkan")) }
                IconButton(enabled = selected.isNotEmpty(), onClick = {
                    val paths = selected.toSet()
                    pending = items.filter { it.file.absolutePath in paths }
                }) { Icon(Icons.Default.Delete, tr("Hapus permanen"), tint = MaterialTheme.colorScheme.error) }
            } else if (items.isNotEmpty()) {
                TextButton(onClick = { pending = items }) { Text(tr("Hapus semua"), color = MaterialTheme.colorScheme.error) }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) }) { pad ->
        if (items.isEmpty()) Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { Text(tr("Sampah kosong"), color = Muted) }
        else LazyColumn(Modifier.padding(pad)) { items(items, key = { it.file.absolutePath }) { item ->
            val bitmap by produceState<android.graphics.Bitmap?>(null, item.file.absolutePath) {
                value = withContext(Dispatchers.IO) { repo.trashThumb(item) }
            }
            val isSelected = selected.contains(item.file.absolutePath)
            Row(
                Modifier.fillMaxWidth()
                    .background(if (isSelected) Color(0x332F7BFF) else Color.Transparent)
                    .clickable(enabled = !busy) { if (isSelected) selected.remove(item.file.absolutePath) else selected.add(item.file.absolutePath) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
                    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        ?: Icon(Icons.Default.Image, null, tint = Muted)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(item.originalName, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("${tr("Dihapus")}: " + java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.forLanguageTag(uiLanguage)).format(java.util.Date(item.deletedAt)), color = Muted, fontSize = 12.sp)
                }
                if (isSelected) Icon(Icons.Default.CheckCircle, null, tint = Accent)
                else if (!selecting) IconButton(enabled = !busy, onClick = { if (repo.restore(item)) { selected.remove(item.file.absolutePath); version++; onChanged() } }) {
                    Icon(Icons.Default.Restore, tr("Pulihkan"), tint = Accent)
                }
            }
        } }
    }
    if (pending.isNotEmpty()) VaultDialog(
        onDismissRequest = { pending = emptyList() },
        title = { Text(if (pending.size == items.size) tr("Kosongkan sampah?") else tr("Hapus file terpilih?")) },
        text = { Text("${pending.size} ${tr("file akan dihapus permanen dan tidak dapat dipulihkan.")}") },
        confirmButton = {
            ConfirmButton(tr("Hapus permanen"), destructive = true) {
                val targets = pending
                pending = emptyList()
                if (Ops.running) Ops.showProgress() else {
                    clearSelection()
                    deleteBatch(targets, tr("Menghapus permanen"), { it.originalName },
                        repo::permanentlyDelete, onChanged)
                }
            }
        },
        dismissButton = { CancelButton(tr("Batal")) { pending = emptyList() } }
    )
}

@Composable
internal fun FolderLine(repo: VaultRepository, dir: File, cover: VaultFile?, count: Int, hold: (() -> Unit)? = null, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp))
        .background(if (nightMode) Color(0xFF213949) else Color.White)
        .border(1.dp, Accent.copy(.44f), RoundedCornerShape(21.dp))
        .bouncyClick(onClick = open, onLongClick = hold).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(15.dp)).background(Card2), Alignment.Center) {
            if (cover != null) FolderCover(repo, cover)
            else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(if (dir == repo.rootFolder()) tr("Utama") else dir.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("$count ${tr("file")}", color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

@Composable
private fun FolderDirectory(repo: VaultRepository, dirs: List<File>, home: HomeData?, order: Int, sort: (Int) -> Unit, scroll: androidx.compose.foundation.lazy.LazyListState, close: () -> Unit,
    open: (File) -> Unit, edit: (File) -> Unit, delete: (File) -> Unit, create: () -> Unit, longPress: (File) -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = close, properties = androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.Inherit)) {
        FrostWindow()
        var active by remember { mutableStateOf<File?>(null) }
        Surface(Modifier.fillMaxSize(), color = Bg.copy(.95f)) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(close) { Icon(Icons.Default.ArrowBack, tr("Kembali")) }
                    Text(tr("Folder saya"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Box {
                        var showing by remember { mutableStateOf(false) }
                        IconButton({ showing = true }) { Icon(Icons.Default.Sort, tr("Urutkan")) }
                        DropdownMenu(showing, { showing = false }) {
                            listOf("A → Z","Z → A","Terbaru","Terlama","File terbanyak").forEachIndexed { index, name ->
                                DropdownMenuItem(text = { Text(tr(name)) }, onClick = { showing = false; sort(index) },
                                    trailingIcon = { if (index == order) Icon(Icons.Default.Check, null) })
                            }
                        }
                    }
                    FilledTonalIconButton(create) { Icon(Icons.Default.Add, tr("Buat folder")) }
                }
                Text(if (dirs.isEmpty()) tr("Belum ada folder") else tr("Geser ke kanan untuk mengedit atau menghapus"),
                    Modifier.padding(vertical = 4.dp), color = Muted, fontSize = 13.sp)
                LazyColumn(state = scroll, contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(dirs, key = { it.absolutePath }) { dir ->
                        val width = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                        var offset by remember(width) { mutableFloatStateOf(if (active == dir) width else 0f) }
                        var dragging by remember { mutableStateOf(false) }
                        LaunchedEffect(active == dir, dragging, width) {
                            if (!dragging) androidx.compose.animation.core.animate(
                                initialValue = offset, targetValue = if (active == dir) width else 0f,
                                animationSpec = tween(120)
                            ) { value, _ -> if (!dragging) offset = value }
                        }
                        Box(Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(21.dp)).clip(RoundedCornerShape(21.dp)).background(Card2)) {
                            if (active == dir || offset > 0f) Column(Modifier.align(Alignment.CenterStart).width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton({ active = null; edit(dir) }, Modifier.height(40.dp)) { Icon(Icons.Default.Edit, tr("Edit"), tint = Accent) }
                                IconButton({ active = null; delete(dir) }, Modifier.height(40.dp)) { Icon(Icons.Default.DeleteOutline, tr("Hapus"), tint = MaterialTheme.colorScheme.error) }
                            }
                            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(offset.toInt(), 0) }
                                .pointerInput(dir, width) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { dragging = true },
                                        onDragCancel = { dragging = false },
                                        onDragEnd = { active = if (offset > width * (if (active == dir) .8f else .18f)) dir else null; dragging = false }
                                    ) { change, delta ->
                                        change.consume()
                                        offset = (offset + delta).coerceIn(0f, width)
                                    }
                                }) {
                                FolderLine(repo, dir, home?.covers?.get(dir), home?.counts?.get(dir) ?: 0, hold = { active = null; longPress(dir) }) {
                                    if (active == null) open(dir) else active = null
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
