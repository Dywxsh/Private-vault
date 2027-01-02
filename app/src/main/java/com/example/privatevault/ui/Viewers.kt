package com.example.privatevault.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.foundation.layout.aspectRatio
import com.example.privatevault.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.IOException

// A fling can cross several pages. Acquire a decoder only for the final one.
internal fun isVideoPageReady(index: Int, current: Int, settled: Int) =
    index == current && current == settled

// Only draw the effect on media pixels, never on controls or exported data.
internal val LocalHd = compositionLocalOf { false }

// RenderEffect/RuntimeShader on a transformed layer can sample outside the media
// on some GPUs. Apply tone directly to the drawable or TextureView instead.
// No resizing, per-frame readback or additional video decoder.
internal fun detailMatrix(): FloatArray {
    val contrast = 1.14f
    val saturation = 1.08f
    val weights = floatArrayOf(.213f, .715f, .072f)
    return FloatArray(20).apply {
        for (row in 0..2) {
            for (channel in 0..2) {
                val base = weights[channel] * (1f - saturation)
                this[row * 5 + channel] = contrast * (base + if (channel == row) saturation else 0f)
            }
            this[row * 5 + 4] = (1f - contrast) * 127.5f
        }
        this[18] = 1f
    }
}

private val detailFilter by lazy {
    androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(detailMatrix()))
}

// Bounded luminance unsharp mask. Skip transparent edges and small noise.
// The output row never becomes input for another pixel.
internal fun enhanceRow(top: IntArray, mid: IntArray, bottom: IntArray, out: IntArray, radius: Int) {
    fun light(pixel: Int) = ((pixel ushr 16 and 255) * 54 +
        (pixel ushr 8 and 255) * 183 + (pixel and 255) * 19) ushr 8
    for (x in mid.indices) {
        val c = mid[x]
        val left = mid[(x - radius).coerceAtLeast(0)]
        val right = mid[(x + radius).coerceAtMost(mid.lastIndex)]
        if ((c and left and right and top[x] and bottom[x]) ushr 24 != 255) {
            out[x] = c
            continue
        }
        val mean = (light(left) + light(right) + light(top[x]) + light(bottom[x]) + 2) / 4
        val edge = light(c) - mean
        val delta = ((edge - edge.coerceIn(-2, 2)) * 3 / 2).coerceIn(-24, 24)
        val r = ((c ushr 16 and 255) + delta).coerceIn(0, 255)
        val g = ((c ushr 8 and 255) + delta).coerceIn(0, 255)
        val b = ((c and 255) + delta).coerceIn(0, 255)
        out[x] = (255 shl 24) or (r shl 16) or (g shl 8) or b
    }
}

private val detailLock = kotlinx.coroutines.sync.Mutex()

private suspend fun enhanceBitmap(source: Bitmap): Bitmap? = withContext(Dispatchers.Default) {
    detailLock.withLock {
        val w = source.width
        val h = source.height
        // Oversize pages still get the live color filter, without a second huge bitmap.
        if (source.config == Bitmap.Config.HARDWARE || w.toLong() * h > 4_500_000L || w > 8192)
            return@withLock null
        val radius = if (maxOf(w, h) >= 900) 2 else 1
        val rows = Array(radius * 2 + 1) { IntArray(w) }
        val out = IntArray(w)
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var loaded = -1
        for (y in 0 until h) {
            ensureActive()
            while (loaded < minOf(y + radius, h - 1)) {
                loaded++
                source.getPixels(rows[loaded % rows.size], 0, w, 0, loaded, w, 1)
            }
            enhanceRow(rows[(y - radius).coerceAtLeast(0) % rows.size], rows[y % rows.size],
                rows[loaded % rows.size], out, radius)
            result.setPixels(out, 0, w, 0, y, w, 1)
        }
        result.prepareToDraw()
        result
    }
}

@Composable
private fun StillMedia(source: Bitmap, description: String, modifier: Modifier,
                       scale: ContentScale, active: Boolean = true) {
    val hd = LocalHd.current
    // Keep the source on screen until the new bitmap is complete. A key change
    // drops the old result immediately, including on a recycled comic page.
    val bitmap = if (hd && active) key(source) {
        val enhanced by produceState<Bitmap?>(null, source) {
            delay(90) // skip pages crossed by a fling or a quick A/B toggle
            value = try { enhanceBitmap(source) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: RuntimeException) { null }
            catch (_: OutOfMemoryError) { null }
        }
        enhanced ?: source
    } else source
    Image(bitmap.asImageBitmap(), description, modifier, contentScale = scale,
        colorFilter = if (hd) detailFilter else null)
}

// Deliver the first tap on release, even when double-tap is supported.
// Keep both taps on this gesture target, never forward touches from overlay buttons.
internal fun secondMediaTap(elapsed: Long, distance: Float, slop: Float, min: Long, max: Long) =
    elapsed in min..max && distance <= slop * 4f

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.mediaTaps(
    single: () -> Unit, double: (Offset) -> Unit
) {
    var last: Long? = null
    var point = Offset.Zero
    detectTapGestures(onTap = { at ->
        val now = android.os.SystemClock.uptimeMillis()
        val prior = last
        if (prior != null && secondMediaTap(now - prior, (at - point).getDistance(),
                viewConfiguration.touchSlop, viewConfiguration.doubleTapMinTimeMillis,
                viewConfiguration.doubleTapTimeoutMillis)) {
            last = null
            double(at)
        } else {
            last = now
            point = at
            single()
        }
    })
}


@Composable
internal fun HdToggle(enabled: Boolean, modifier: Modifier, change: (Boolean) -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    IconToggleButton(checked = enabled, onCheckedChange = change, modifier = modifier.size(48.dp)) {
        Box(Modifier.size(44.dp, 32.dp).background(if (enabled) Color(0xFF99E4FF) else Color(0xDD101827), shape)
            .border(1.dp, if (enabled) Color(0xFFC5F3FF) else Color(0x779DAABF),shape),
            contentAlignment = Alignment.Center) {
            Text("HD", color = if (enabled) Color(0xFF052438) else Color.White, fontSize = 13.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ViewerScreen(comicShelf: ComicShelf, repo: VaultRepository, files: List<VaultFile>, initialIndex: Int, onBack: () -> Unit, onChanged: () -> Unit, onPageChanged: (VaultFile) -> Unit = {}) {
    val safeFiles = remember(files) { files.ifEmpty { emptyList() } }
    if (safeFiles.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val pager = rememberPagerState(initialPage = initialIndex.coerceIn(safeFiles.indices)) { safeFiles.size }
    var controlsVisible by remember { mutableStateOf(true) }
    var hd by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var infoVisible by remember { mutableStateOf(false) }
    var favorite by remember(safeFiles[pager.currentPage].file.absolutePath) { mutableStateOf(repo.isFav(safeFiles[pager.currentPage])) }
    val export = rememberExportUi(repo, onChanged, onStarted = onBack)
    val current = safeFiles[pager.currentPage]
    var scrollComics by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var comicLocked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(pager.currentPage) { onPageChanged(safeFiles[pager.currentPage.coerceIn(0, safeFiles.lastIndex)]) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = remember(ctx) { ctx.findActivity() }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Mode landscape: sembunyikan status bar & navigation bar agar konten penuh layar; kembalikan saat portrait/keluar.
    LaunchedEffect(landscape) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (landscape) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else controller.show(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED // kembali mengikuti pengaturan sistem
            activity?.window?.let { WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
    val toggleOrientation = {
        activity?.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    if (confirmDelete) VaultDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Hapus file?")) },
        text = { Text(tr("File akan dipindahkan ke Sampah selama 30 hari.")) },
        confirmButton = { ConfirmButton(tr("Hapus"), destructive = true) {
            confirmDelete = false
            scope.launch { withContext(Dispatchers.IO) { repo.delete(current) }; onChanged(); onBack() }
        } },
        dismissButton = { CancelButton(tr("Batal")) { confirmDelete = false } }
    )
    if (infoVisible) VaultDialog(
        onDismissRequest = { infoVisible = false },
        title = { Text(tr("Informasi File")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${tr("Nama")}: ${current.name}")
            Text("${tr("Jenis")}: ${current.file.extension.uppercase()}")
            Text("${tr("Ukuran")}: ${android.text.format.Formatter.formatShortFileSize(LocalContext.current, current.file.length())}")
            Text("${tr("Folder asal")}: ${current.origin(repo)}")
            Text("${tr("Diubah")}: ${java.util.Date(current.file.lastModified())}")
        } },
        confirmButton = { ConfirmButton(tr("Tutup")) { infoVisible = false } }
    )

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CompositionLocalProvider(LocalHd provides hd) {
            HorizontalPager(state = pager, beyondViewportPageCount = if (current.type == MediaType.PHOTO) 1 else 0,
                userScrollEnabled = !comicLocked || safeFiles[pager.settledPage].type != MediaType.COMIC, modifier = Modifier.fillMaxSize(), key = { safeFiles[it].file.absolutePath }) { page ->
                val f = safeFiles[page]
                // Keep the two neighboring photo compositions alive, never pre-open a comic or video.
                if (page != pager.currentPage && f.type != MediaType.PHOTO) return@HorizontalPager
                // Use the displayed sort order, skipping other media and other directories.
                val neighbors = remember(safeFiles, page) {
                    fun adjacent(indices: IntProgression) = indices.firstOrNull { index ->
                        val candidate = safeFiles[index]
                        candidate.file.parentFile == f.file.parentFile && candidate.type == MediaType.COMIC
                    }
                    if (f.type == MediaType.COMIC)
                        adjacent(page - 1 downTo 0) to adjacent(page + 1 until safeFiles.size)
                    else null to null
                }
                fun jump(target: Int) {
                    if (pager.settledPage == page && !pager.isScrollInProgress) {
                        scope.launch { pager.scrollToPage(target) }
                    }
                }
                if (f.type == MediaType.VIDEO) {
                    if (isVideoPageReady(page, pager.currentPage, pager.settledPage)) {
                        VideoPlayer(android.net.Uri.fromFile(f.file), f.file.absolutePath,
                            true, controlsVisible, { controlsVisible = it }, landscape, toggleOrientation, repo to f)
                    } else Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = Color.White)
                    }
                } else key(f.file.absolutePath) {
                    val archive = f.type == MediaType.COMIC && !f.file.extension.equals("pdf", true)
                    val opened by produceState<Pair<Boolean, File?>>(false to null, f.file.absolutePath) {
                        if (archive) {
                            // The comic reader owns the decrypted archive and its session cache.
                            value = true to f.file
                            return@produceState
                        }
                        var temp: File? = null
                        try {
                            withContext(Dispatchers.IO) { temp = repo.open(f) }
                            value = true to temp
                            kotlinx.coroutines.awaitCancellation()
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { value = true to null }
                        finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { temp?.delete() } }
                    }
                    val plain = opened.second
                    if (plain != null) {
                        when (f.type) {
                            MediaType.PHOTO -> ZoomImage(plain, active = page == pager.settledPage,
                                onInteraction = { controlsVisible = false },
                                onTap = { controlsVisible = !controlsVisible })
                            MediaType.VIDEO -> Unit // Videos use a seekable encrypted source above.
                            MediaType.COMIC -> CbzReader(plain, displayName = f.name,
                                vault = if (archive) repo to comicShelf else null,
                                previous = neighbors.first?.let { index -> { jump(index) } },
                                next = neighbors.second?.let { index -> { jump(index) } },
                                verticalMode = scrollComics, setVertical = { scrollComics = it },
                                locked = comicLocked, toggleLock = { comicLocked = !comicLocked },
                                onInteraction = { controlsVisible = false },
                                controlsVisible = controlsVisible,
                                onToggleControls = { controlsVisible = !controlsVisible },
                                onSetCover = { entry ->
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) { repo.setComicCover(current, entry) }
                                        android.widget.Toast.makeText(ctx,
                                            if (ok) tr("Sampul CBZ berhasil diperbarui") else tr("Gagal menyimpan sampul CBZ"),
                                            android.widget.Toast.LENGTH_SHORT).show()
                                        if (ok) onChanged()
                                    }
                                })
                            null -> Unit
                        }
                    } else Box(Modifier.fillMaxSize(), Alignment.Center) {
                        if (!opened.first) CircularProgressIndicator() else Text(tr("File tidak dapat dibuka"), color = Color.White)
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(controlsVisible, Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(90)),
            exit = androidx.compose.animation.ExitTransition.None) {
            Box(Modifier.fillMaxSize()) {
                // Bayangan tipis di atas supaya tombol tetap terbaca di atas foto terang.
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent))))
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                        .background(Color(0xAA101827), androidx.compose.foundation.shape.CircleShape)
                ) { Icon(Icons.Default.ArrowBack, tr("Kembali"), tint = Color.White) }
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                        .background(Color(0xCC111827), androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        favorite = !favorite
                        repo.setFav(current, favorite)
                        onChanged()
                    }) { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, tr("Favorit"), tint = if (favorite) Color(0xFFFF6685) else Color.White) }
                    if (current.type != MediaType.COMIC) IconButton(onClick = { export(listOf(current)) }, enabled = !Ops.running) {
                        Icon(Icons.Default.FileDownload, tr("Keluarkan file"), tint = Color.White)
                    }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Hapus"), tint = Color.White) }
                    IconButton(onClick = { infoVisible = true }) { Icon(Icons.Default.Info, tr("Informasi"), tint = Color.White) }
                }
                // Tombol putar layar (portrait <-> landscape), berguna saat rotasi otomatis di HP mati.
                IconButton(
                    onClick = toggleOrientation,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                        .background(Color(0xAA101827), androidx.compose.foundation.shape.CircleShape)
                ) { Icon(Icons.Default.ScreenRotation, tr("Putar layar"), tint = Color.White) }
                HdToggle(hd, Modifier.align(Alignment.TopEnd).padding(top = 68.dp, end = 12.dp)) { hd = it }
                // Penghitung file hanya untuk foto; video dan komik punya kontrol sendiri di bagian bawah.
                if (safeFiles.size > 1 && current.type == MediaType.PHOTO) Text(
                    "${pager.currentPage + 1} / ${safeFiles.size}",
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                        .background(Color(0xAA101827), androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    color = Color.White, fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun ZoomImage(file: File, animation: android.graphics.drawable.Drawable? = null, active: Boolean = true, onInteraction: () -> Unit = {}, onTap: () -> Unit = {}) {
    val tap by rememberUpdatedState(onTap)
    val interact by rememberUpdatedState(onInteraction)
    var scale by remember(file) { mutableFloatStateOf(1f) }
    var offsetX by remember(file) { mutableFloatStateOf(0f) }
    var offsetY by remember(file) { mutableFloatStateOf(0f) }
    val hd = LocalHd.current
    val modifier = Modifier.fillMaxSize().clipToBounds()
             .pointerInput(file) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false).position
                    var dragging = false
                    do {
                        val event = awaitPointerEvent()
                        val active = event.changes.filter { it.pressed }
                        if (!dragging && (active.size > 1 || active.any {
                                (it.position - down).getDistance() > viewConfiguration.touchSlop
                            })) {
                            dragging = true
                            interact()
                        }
                        if (active.size >= 2) {
                            val a = active[0]; val b = active[1]
                            val oldDx = a.previousPosition.x - b.previousPosition.x
                            val oldDy = a.previousPosition.y - b.previousPosition.y
                            val newDx = a.position.x - b.position.x
                            val newDy = a.position.y - b.position.y
                            val oldDistance = kotlin.math.sqrt(oldDx * oldDx + oldDy * oldDy)
                            val newDistance = kotlin.math.sqrt(newDx * newDx + newDy * newDy)
                            val zoom = if (oldDistance > 0f) newDistance / oldDistance else 1f
                            val next = (scale * zoom).coerceIn(1f, 5f)
                            val factor = next / scale
                            val panX = ((a.position.x + b.position.x) - (a.previousPosition.x + b.previousPosition.x)) / 2f
                            val panY = ((a.position.y + b.position.y) - (a.previousPosition.y + b.previousPosition.y)) / 2f
                            scale = next
                            val limitX = size.width.toFloat() * (scale - 1f) / 2f
                            val limitY = size.height.toFloat() * (scale - 1f) / 2f
                            offsetX = if (scale == 1f) 0f else (offsetX * factor + panX).coerceIn(-limitX, limitX)
                            offsetY = if (scale == 1f) 0f else (offsetY * factor + panY).coerceIn(-limitY, limitY)
                            event.changes.forEach { it.consume() }
                        } else if (active.size == 1 && dragging && scale > 1f) {
                            val change = active.first()
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            val maxX = size.width.toFloat() * (scale - 1f) / 2f
                            val maxY = size.height.toFloat() * (scale - 1f) / 2f
                            val atHorizontalEdge = (dx > 0f && offsetX >= maxX - 1f) || (dx < 0f && offsetX <= -maxX + 1f)
                            // Saat foto sudah mencapai tepi dan pengguna terus menggeser ke luar,
                            // jangan konsumsi gesture agar HorizontalPager dapat berpindah foto.
                            if (!atHorizontalEdge || kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                                offsetX = (offsetX + dx).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + dy).coerceIn(-maxY, maxY)
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(file) {
                mediaTaps(
                    single = { tap() },
                    double = {
                        if (scale > 1f) { scale = 1f; offsetX = 0f; offsetY = 0f }
                        else scale = 2f
                    }
                )
            }
            .graphicsLayer {
                if (animation != null || file.extension.lowercase() in listOf("gif","webp")) {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
    if (animation != null) {
        val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = modifier,
            factory = { context -> android.widget.ImageView(context).apply {
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = tr("Animasi WebP, cubit untuk memperbesar")
            } },
            update = {
                if (it.drawable !== animation) it.setImageDrawable(animation)
                it.colorFilter = if (hd) android.graphics.ColorMatrixColorFilter(detailMatrix()) else null
            }
        )
        DisposableEffect(animation, owner) {
            val player = animation as android.graphics.drawable.Animatable
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_START -> player.start()
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.stop()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose {
                owner.lifecycle.removeObserver(observer)
                player.stop()
            }
        }
        return
    }
    val ctx = LocalContext.current
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.coerceAtLeast(1)
        val h = constraints.maxHeight.coerceAtLeast(1)
        val request = remember(file, w, h) {
            coil.request.ImageRequest.Builder(ctx).data(file).size(w, h).scale(coil.size.Scale.FIT)
                .allowHardware(false).crossfade(false)
                .memoryCachePolicy(coil.request.CachePolicy.DISABLED).build()
        }
        val painter = coil.compose.rememberAsyncImagePainter(request, ViewerImages.loader(ctx))
        val drawable = (painter.state as? coil.compose.AsyncImagePainter.State.Success)?.result?.drawable
        val label = tr("Foto, cubit untuk memperbesar")
        if (drawable is android.graphics.drawable.BitmapDrawable) {
            StillMedia(drawable.bitmap, label, Modifier.fillMaxSize(), ContentScale.Fit, active)
        } else {
            Image(painter, label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                colorFilter = if (hd) detailFilter else null)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600; val m = (total % 3600) / 60; val sec = total % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(java.util.Locale.US, "%02d:%02d", m, sec)
}

/** Posisi terakhir tiap video (hanya di memori) supaya dilanjutkan dari tempat terakhir ditonton. */
private object VideoPositions {
    private val map = HashMap<String, Long>()
    fun get(key: String): Long? = map[key]
    fun put(key: String, pos: Long, duration: Long) { if (duration > 0 && pos > 3_000 && pos < duration - 3_000) map[key] = pos else map.remove(key) }
    fun clear() = map.clear()
}

/**
 * Pemutar video dengan kontrol sendiri: putar/jeda, mundur/maju 10 dtk (juga ketuk dua kali di sisi layar),
 * bilah geser, kecepatan 0,5x-2x, ulangi, bisukan, layar penuh/landscape, geser vertikal kiri = kecerahan,
 * kanan = volume, dan melanjutkan dari posisi terakhir.
 */
@Composable
fun VideoPlayer(
    uri: android.net.Uri,
    positionKey: String,
    active: Boolean,
    controlsVisible: Boolean,
    onControlsChange: (Boolean) -> Unit,
    landscape: Boolean,
    onToggleOrientation: () -> Unit,
    vault: Pair<VaultRepository,VaultFile>? = null
) {
    if (!active) return
    var attempt by remember(uri) { mutableIntStateOf(0) }
    key(uri, attempt) {
        VideoSession(uri, positionKey, controlsVisible, onControlsChange, landscape, onToggleOrientation,
            vault, automaticRetry = attempt == 0, retry = { attempt++ })
    }
}

@Composable
private fun VideoSession(
    uri: android.net.Uri, positionKey: String, controlsVisible: Boolean,
    onControlsChange: (Boolean) -> Unit, landscape: Boolean, onToggleOrientation: () -> Unit,
    vault: Pair<VaultRepository,VaultFile>?, automaticRetry: Boolean, retry: () -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = remember(ctx) { ctx.findActivity() }
    var playbackError by remember { mutableStateOf(false) }
    var firstFrame by remember { mutableStateOf(false) }
    var wantsPlay by remember { mutableStateOf(true) }
    val texture = remember { android.view.TextureView(ctx) }
    val hd = LocalHd.current
    val tone = remember { android.graphics.Paint().apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(detailMatrix())
    } }
    LaunchedEffect(texture, hd) { texture.setLayerPaint(if (hd) tone else null) }
    val player = remember {
        val renderers = androidx.media3.exoplayer.DefaultRenderersFactory(ctx).setEnableDecoderFallback(true)
        ExoPlayer.Builder(ctx, renderers).build()
    }
    var isPlaying by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loop by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var interaction by remember { mutableIntStateOf(0) }
    var seekShown by remember { mutableStateOf(false) }
    var seekForward by remember { mutableStateOf(true) }
    var seekTick by remember { mutableIntStateOf(0) }
    var hudIcon by remember { mutableStateOf<ImageVector?>(null) }
    var hudValue by remember { mutableFloatStateOf(0f) }
    var hudTick by remember { mutableIntStateOf(0) }
    val controls by rememberUpdatedState(controlsVisible)
    val setControls by rememberUpdatedState(onControlsChange)

    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }
    var brightness by remember {
        mutableFloatStateOf(((activity?.window?.attributes?.screenBrightness ?: -1f).takeIf { it >= 0f }) ?: 0.5f)
    }
    var volumeFraction by remember {
        mutableFloatStateOf(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration
        val target = (player.currentPosition + deltaMs).coerceAtLeast(0L).let { if (dur > 0) it.coerceAtMost(dur) else it }
        player.seekTo(target); position = target
    }
    fun togglePlay() {
        if (playbackError) { retry(); return }
        if (ended) { player.seekTo(0); player.play() }
        else if (player.playWhenReady) player.pause() else player.play()
        interaction++
    }
    fun setBrightness(v: Float) {
        brightness = v.coerceIn(0.02f, 1f)
        activity?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = brightness; w.attributes = lp }
        hudIcon = Icons.Default.BrightnessMedium; hudValue = brightness; hudTick++
    }
    fun setVolume(f: Float) {
        volumeFraction = f.coerceIn(0f, 1f)
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (volumeFraction * max).roundToInt(), 0)
        hudIcon = if (volumeFraction == 0f) Icons.Default.VolumeOff else Icons.Default.VolumeUp; hudValue = volumeFraction; hudTick++
    }

    var ratio by remember(player) { mutableFloatStateOf(1f) }
    var videoScale by remember(player) { mutableFloatStateOf(1f) }
    var pan by remember(player) { mutableStateOf(Offset.Zero) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.height > 0 && videoSize.width > 0)
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { wantsPlay = playWhenReady }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackError = true
                buffering = false
            }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose {
            if (firstFrame) VideoPositions.put(positionKey, player.currentPosition, player.duration)
            player.clearVideoTextureView(texture)
            player.removeListener(listener)
            player.release()
        }
    }
    DisposableEffect(Unit) {
        onDispose { // kembalikan kecerahan layar ke pengaturan sistem
            activity?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; w.attributes = lp }
        }
    }
    DisposableEffect(isPlaying) { view.keepScreenOn = isPlaying; onDispose { view.keepScreenOn = false } }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(player) {
        // Wait until the old pager item has released its codec and this surface is attached.
        withFrameNanos { }
        val ready = kotlinx.coroutines.withTimeoutOrNull(4000L) {
            while (!texture.isAvailable || !texture.isAttachedToWindow) withFrameNanos { }
            true
        }
        if (ready != true) { playbackError = true; return@LaunchedEffect }
        player.setVideoTextureView(texture)
        if (vault == null) player.setMediaItem(MediaItem.fromUri(uri))
        else {
            val factory = androidx.media3.datasource.DataSource.Factory { VaultVideoSource(vault.first,vault.second) }
            player.setMediaSource(androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(factory)
                .createMediaSource(MediaItem.fromUri(uri)))
        }
        VideoPositions.get(positionKey)?.let { player.seekTo(it) }
        player.prepare()
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) player.play()
    }
    LaunchedEffect(player, firstFrame, wantsPlay, playbackError) {
        if (!firstFrame && wantsPlay && !playbackError) {
            delay(15_000)
            if (player.playWhenReady && !firstFrame &&
                (player.playbackState == Player.STATE_BUFFERING || player.videoSize.width > 0 || !player.isPlaying)) {
                playbackError = true
                player.pause()
            }
        }
    }
    LaunchedEffect(playbackError) {
        if (playbackError) {
            buffering = false
            setControls(true)
            if (automaticRetry) {
                delay(350)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) retry()
            }
        }
    }
    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LaunchedEffect(loop) { player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(player) {
        while (true) {
            if (controls && !dragging) position = player.currentPosition
            if (duration <= 0L) duration = player.duration.coerceAtLeast(0L)
            delay(250)
        }
    }
    // Kontrol hilang sendiri setelah beberapa detik saat video diputar.
    LaunchedEffect(controls, isPlaying, dragging, interaction, speedMenu, hd) {
        if (controls && isPlaying && !dragging && !speedMenu) { delay(3500); setControls(false) }
    }
    LaunchedEffect(seekTick) { if (seekTick > 0) { seekShown = true; delay(600); seekShown = false } }
    LaunchedEffect(hudTick) { if (hudTick > 0) { delay(900); hudIcon = null } }
    // Jangan biarkan suara video terus berjalan saat aplikasi ke background / terkunci.
    DisposableEffect(lifecycleOwner, player) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { texture }, modifier = Modifier.aspectRatio(ratio).graphicsLayer {
                scaleX = videoScale
                scaleY = videoScale
                translationX = pan.x
                translationY = pan.y
            })
        }

        // Lapisan gestur: ketuk = tampil/sembunyi kontrol, ketuk dua kali = loncat 10 dtk, geser vertikal = kecerahan/volume.
        Box(Modifier.fillMaxSize()
            .pointerInput(player, ratio) {
                awaitEachGesture {
                    val down = awaitFirstDown(false, PointerEventPass.Initial).position
                    var pinch = false
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val count = e.changes.count { it.pressed }
                        if (count >= 2 || (videoScale > 1f && e.changes.any {
                                it.pressed && (it.position - down).getDistance() > viewConfiguration.touchSlop
                            })) pinch = true
                        if (pinch) {
                            if (count > 0 && e.changes.any { it.pressed && it.previousPressed }) {
                                val next = (videoScale * e.calculateZoom()).coerceIn(1f, 4f)
                                val center = e.calculateCentroid(false) - Offset(size.width/2f, size.height/2f)
                                val proposed = center + (pan - center) * (next / videoScale) + e.calculatePan()
                                val dx = ((minOf(size.width.toFloat(), size.height * ratio) * next - size.width)/2).coerceAtLeast(0f)
                                val dy = ((minOf(size.height.toFloat(), size.width / ratio) * next - size.height)/2).coerceAtLeast(0f)
                                pan = Offset(proposed.x.coerceIn(-dx,dx), proposed.y.coerceIn(-dy,dy))
                                videoScale = next
                            }
                            e.changes.forEach { it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                mediaTaps(
                    single = { setControls(!controls) },
                    double = { offset ->
                        if (videoScale > 1f) {
                            videoScale = 1f
                            pan = Offset.Zero
                            return@mediaTaps
                        }
                        val forward = offset.x > size.width / 2f
                        seekBy(if (forward) 10_000L else -10_000L)
                        seekForward = forward; seekTick++
                    })
            }
            .pointerInput(Unit) {
                var leftSide = true
                detectVerticalDragGestures(
                    onDragStart = { leftSide = it.x < size.width / 2f },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        val delta = -dy / size.height * 1.2f
                        if (leftSide) setBrightness(brightness + delta) else setVolume(volumeFraction + delta)
                    })
            })

        if (seekShown) Row(
            Modifier.align(if (seekForward) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 40.dp)
                .background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(if (seekForward) Icons.Default.Forward10 else Icons.Default.Replay10, null, tint = Color.White)
            Spacer(Modifier.width(6.dp))
            Text(if (seekForward) tr("+10 dtk") else tr("-10 dtk"), color = Color.White, fontSize = 13.sp)
        }
        if (playbackError) {
            Button(onClick = retry, modifier = Modifier.align(Alignment.Center).offset(y = (-64).dp)) {
                Icon(Icons.Default.Refresh, null)
                Spacer(Modifier.width(6.dp))
                Text(tr("Coba lagi"))
            }
        }
        hudIcon?.let { icon ->
            Column(Modifier.align(Alignment.Center).background(Color(0xAA000000), androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { hudValue }, modifier = Modifier.width(96.dp), color = Accent, trackColor = Color(0x55FFFFFF))
            }
        }

        androidx.compose.animation.AnimatedVisibility(controlsVisible, Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(90)),
            exit = androidx.compose.animation.ExitTransition.None) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ seekBy(-10_000L); interaction++ }, Modifier.size(52.dp)) { Icon(Icons.Default.Replay10, tr("Mundur 10 detik"), tint = Color.White, modifier = Modifier.size(34.dp)) }
                    Box(Modifier.size(68.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x99101827)).clickable { togglePlay() }, contentAlignment = Alignment.Center) {
                        if (buffering && !isPlaying) CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp)
                        else Icon(if (ended) Icons.Default.Replay else if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, tr("Putar atau jeda"), tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    IconButton({ seekBy(10_000L); interaction++ }, Modifier.size(52.dp)) { Icon(Icons.Default.Forward10, tr("Maju 10 detik"), tint = Color.White, modifier = Modifier.size(34.dp)) }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val maxPos = duration.coerceAtLeast(1L).toFloat()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatTime(if (dragging) dragValue.toLong() else position), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = (if (dragging) dragValue else position.toFloat()).coerceIn(0f, maxPos),
                            onValueChange = { dragging = true; dragValue = it },
                            onValueChangeFinished = { player.seekTo(dragValue.toLong()); position = dragValue.toLong(); dragging = false; interaction++ },
                            valueRange = 0f..maxPos,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(thumbColor = Color(0xFFB8CBFF), activeTrackColor = Accent, inactiveTrackColor = Color(0x66FFFFFF))
                        )
                        Text(formatTime(duration), color = Color.White, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                TextButton({ speedMenu = true }) {
                                    Icon(Icons.Default.Speed, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text((if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()) + "x", color = Color.White)
                                }
                                DropdownMenu(speedMenu, { speedMenu = false }) {
                                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp ->
                                        val label = (if (sp == sp.toInt().toFloat()) sp.toInt().toString() else sp.toString()) + "x"
                                        DropdownMenuItem({ Text(if (sp == speed) "$label  ✓" else label) }, { speed = sp; speedMenu = false })
                                    }
                                }
                            }
                            IconButton({ loop = !loop; interaction++ }) { Icon(if (loop) Icons.Default.RepeatOne else Icons.Default.Repeat, tr("Ulangi video"), tint = if (loop) Accent else Color.White) }
                            IconButton({ muted = !muted; interaction++ }) { Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, tr("Bisukan"), tint = Color.White) }
                        }
                        IconButton(onToggleOrientation) { Icon(if (landscape) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, tr("Layar penuh / landscape"), tint = Color.White) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CbzCoverPicker(book: CbzBook, names: List<String>, initial: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(
        initialFirstVisibleItemIndex = (names.indexOf(initial).coerceAtLeast(0) / 3) * 3
    )
    VaultDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Pilih sampul komik")) },
        text = {
            Column {
                Text(tr("Ketuk halaman yang ingin dijadikan sampul."), color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    state = gridState,
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(names.size, key = { names[it] }) { i ->
                        val name = names[i]
                        var failed by remember(book, name) { mutableStateOf(false) }
                        val bmp by produceState<Bitmap?>(null, book, name) {
                            value = try { book.poster(i) }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) { null }
                            failed = value == null
                        }
                        val picked = name == selected
                        val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
                        Box(
                            Modifier.aspectRatio(0.7f).clip(shape).background(Color(0xFF18243A))
                                .border(if (picked) 3.dp else 1.dp, if (picked) Accent else Color(0xFF53627A), shape)
                                .clickable { selected = name },
                            contentAlignment = Alignment.Center
                        ) {
                            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                ?: if (failed) Text("—", color = Color.White) else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("${i + 1}", color = Color.White, fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                    .background(Color(0x99000000), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 5.dp))
                            if (picked) Icon(Icons.Default.CheckCircle, null, tint = Accent, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { ConfirmButton(tr("Jadikan sampul")) { onPick(selected) } },
        dismissButton = { CancelButton(tr("Batal")) { onDismiss() } }
    )
}

// Reuse prepared pages of the last in-vault comic only during this unlocked session.
internal class ComicShelf : java.io.Closeable {
    class Entry(val key: String, val temporary: File?, val book: CbzBook) {
        fun discard() {
            runCatching { book.close() }
            CbzCache.evictPrefix(book.dir.absolutePath)
            book.dir.deleteRecursively()
            temporary?.delete()
        }
    }
    private var parked: Entry? = null
    private var closed = false

    fun take(key: String): Entry? {
        // Locking the vault must not wait for validation or removal of thousands of files.
        val entry = synchronized(this) { parked.also { parked = null } } ?: return null
        if (entry.key == key && entry.temporary?.isFile != false && entry.book.dir.isDirectory) return entry
        entry.discard()
        return null
    }

    fun save(entry: Entry): Boolean {
        if (entry.book.pages.none { it.extracted } ||
            entry.book.dir.usableSpace < 128L * 1024 * 1024) return false
        return synchronized(this) {
            if (closed || parked != null) return false
            parked = entry
            true
        }
    }

    @Synchronized override fun close() {
        closed = true
        val old = parked
        parked = null
        if (old != null) kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { old.discard() }
    }
}

@Composable
internal fun CbzReader(
    file: File,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    verticalMode: Boolean,
    setVertical: (Boolean) -> Unit,
    locked: Boolean = false,
    toggleLock: (() -> Unit)? = null,
    fullscreen: Boolean = false,
    onInteraction: () -> Unit = {},
    controlsVisible: Boolean = true,
    onToggleControls: () -> Unit = {},
    onSetCover: ((String) -> Unit)? = null,
    displayName: String = file.name,
    vault: Pair<VaultRepository, ComicShelf>? = null
) {
    if (file.extension.equals("pdf", true)) {
        PdfPages(file, controlsVisible, onToggleControls)
        return
    }
    val ctx = LocalContext.current
    var input by remember(file) { mutableStateOf(file) }
    var finished by remember(file) { mutableStateOf(false) }
    val book by produceState<CbzBook?>(null, file.absolutePath) {
        var opened: CbzBook? = null
        var key = ""
        var prepared = file
        try {
            withContext(Dispatchers.IO) {
                if (vault != null) {
                    key = file.path + "|" + vault.first.indexKey(file)
                    val cached = vault.second.take(key)
                    if (cached != null) {
                        prepared = cached.temporary ?: file
                        opened = cached.book
                        return@withContext
                    }
                    if (file.extension.lowercase() in setOf("cbz", "zip")) {
                        // Read the index through the vault's authenticated channel. No full
                        // plaintext copy for ordinary CBZ files, even on the first open.
                        val source = try {
                            val channel = vault.first.comicChannel(VaultFile(file))
                            try { IndexedComic(channel) { vault.first.shareInput(VaultFile(file)) } }
                            catch (error: Throwable) { channel.close(); throw error }
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) { null }
                        if (source != null) {
                            opened = prepareCbzBook(ctx, source)
                            return@withContext
                        }
                    }
                    ensureActive()
                    prepared = vault.first.open(VaultFile(file))
                }
                if (file.extension.equals("cbr", true)) {
                    val job = coroutineContext
                    val original = prepared
                    prepared = convertCbr(original, original.parentFile ?: ctx.cacheDir) { job.ensureActive() }
                    if (original != file) original.delete()
                }
                opened = prepareCbzBook(ctx, prepared)
            }
            input = prepared
            value = opened
            finished = true
            kotlinx.coroutines.awaitCancellation()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            finished = true
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                val old = opened
                if (old != null) {
                    if (vault != null && vault.second.save(ComicShelf.Entry(key, prepared.takeUnless { it == file }, old))) return@withContext
                    runCatching { old.close() }
                    CbzCache.evictPrefix(old.dir.absolutePath)
                    old.dir.deleteRecursively()
                }
                if (prepared != file) prepared.delete()
            }
        }
    }
    val ready = book
    when {
        ready != null && ready.pages.isNotEmpty() ->
            CbzReaderContent(input, displayName, ready, previous, next, verticalMode, setVertical, locked, toggleLock, fullscreen, onInteraction, controlsVisible, onToggleControls, onSetCover)
        finished -> Box(Modifier.fillMaxSize().background(Color(0xFF090C12)), Alignment.Center) {
            Text(tr("Arsip tidak berisi gambar, rusak, atau terkunci"), color = Color(0xFFB8DAFF))
        }
        else -> Box(Modifier.fillMaxSize().background(Color(0xFF090C12)), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Color(0xFFB8DAFF))
                Text(tr("Membuka komik…"), color = Color(0xFFB8DAFF), fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CbzReaderContent(
    file: File,
    displayName: String,
    book: CbzBook,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    verticalMode: Boolean,
    setVertical: (Boolean) -> Unit,
    locked: Boolean,
    toggleLock: (() -> Unit)?,
    fullscreen: Boolean,
    onInteraction: () -> Unit,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onSetCover: ((String) -> Unit)?
) {
    var coverCandidate by remember(file) { mutableStateOf<String?>(null) }
    val names = remember(book) { book.pages.map { it.name } }
    val pager = rememberPagerState { names.size }
    val verticalListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentIndex = if (verticalMode) verticalListState.firstVisibleItemIndex else pager.currentPage

    val transfers = if (fullscreen) PreviewOps else Ops
    var exportMenu by remember(book) { mutableStateOf(false) }
    var exportRange by remember(book) { mutableStateOf(0..0) }
    val exportContext = LocalContext.current.applicationContext
    val documents = LocalDocuments.current
    fun exportPages(uri: android.net.Uri?, archive: ComicSource?) {
        if (uri == null) {
            if (archive != null) book.releaseSource()
            return
        }
        if (archive == null) {
            transfers.result = tr("Arsip tidak dapat dibuka kembali.")
            return
        }
        val range = exportRange
        transfers.start(tr("Menyimpan halaman komik"), cleanup = { book.releaseSource() }) { report ->
            val total = range.count()
            var saved = 0
            try {
                val target = requireNotNull(androidx.documentfile.provider.DocumentFile.fromTreeUri(exportContext, uri))
                val prefix = File(displayName).nameWithoutExtension.replace('/', '_').replace('\\', '_')
                    .trim().take(60).ifBlank { "Komik" }
                val buffer = ByteArray(65536)
                for (i in range) {
                    kotlinx.coroutines.yield()
                    val name = names[i]
                    val pageSize = archive.size(name)
                    require(pageSize in 1L..67108864L)
                    val ext = name.substringAfterLast('.').lowercase()
                    require(ext in setOf("jpg","jpeg","png","webp","gif","bmp","avif","heic","heif"))
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    val doc = requireNotNull(target.createFile(mime, "$prefix-${(i+1).toString().padStart(4,'0')}.$ext"))
                    try {
                        archive.open(name).use { input ->
                            requireNotNull(exportContext.contentResolver.openOutputStream(doc.uri)).use { out ->
                                var remaining = pageSize
                                while (true) {
                                    kotlinx.coroutines.yield()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    remaining -= n
                                    check(remaining >= 0)
                                    out.write(buffer, 0, n)
                                }
                                check(remaining == 0L)
                            }
                        }
                    } catch (e: Exception) {
                        runCatching { doc.delete() }
                        throw e
                    }
                    saved++
                    report(saved.toFloat() / total, "$saved ${tr("dari")} $total ${tr("halaman")}")
                }
                "$saved ${tr("halaman disimpan")}"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                "${tr("Penyimpanan terhenti.")} $saved ${tr("dari")} $total ${tr("halaman disimpan")}."
            }
        }
    }
    val externalDestination = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null && fullscreen) exportPages(uri, book.retainForExport()) }
    if (exportMenu) VaultDialog(onDismissRequest = { exportMenu = false },
        title = { Text(tr("Simpan gambar di luar brankas")) },
        text = { Column {
            listOf("${tr("Halaman")} ${currentIndex+1}" to currentIndex..currentIndex, "${tr("Semua halaman")} (${names.size})" to names.indices).forEach { (label, range) ->
                FilledTonalButton(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), onClick = {
                    exportMenu = false
                    exportRange = range
                    if (fullscreen) externalDestination.launch(null)
                    else if (documents != null) {
                        val archive = book.retainForExport()
                        if (archive == null) transfers.result = tr("Arsip tidak dapat dibuka kembali.")
                        else documents.choose(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
                            null, cancel = { book.releaseSource() }) { uri -> exportPages(uri, archive) }
                    }
                }) {
                    Icon(if (range == names.indices && names.size > 1) Icons.Default.Collections else Icons.Default.Image, null)
                    Text(label, Modifier.weight(1f).padding(horizontal = 12.dp))
                    Icon(Icons.Default.FileDownload, null)
                }
            }
        } }, confirmButton = { CancelButton(tr("Batal")) { exportMenu = false } })

    // Visible pages request their own slot immediately. Prefetch only one
    // page at a time, starting with the current one and following the reader.
    val focus by rememberUpdatedState(currentIndex)
    LaunchedEffect(book) {
        withContext(Dispatchers.IO) {
            val queue = ComicQueue(book.pages.size)
            while (true) {
                ensureActive()
                val index = queue.next(focus) ?: break
                val page = book.pages[index]
                if (!page.extracted && book.dir.usableSpace < 128L * 1024 * 1024) break
                try {
                    if (book.ensureExtracted(page, allowRecovery = false) && !page.animated && index in focus..focus + 1)
                        loadCbzBitmap(page, page.file.absolutePath)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { /* Visible pages can retry independently. */ }
                delay(24)
            }
        }
    }
    val zoom = remember(file) { CbzZoom() }
    zoom.vertical = verticalMode
    val zoomed by remember(zoom) { derivedStateOf { zoom.scale > 1.001f } }
    var lastMode by remember(file) { mutableStateOf(verticalMode) }
    LaunchedEffect(verticalMode) {
        zoom.reset()
        if (verticalMode != lastMode && names.isNotEmpty()) {
            val page = if (verticalMode) pager.currentPage else verticalListState.firstVisibleItemIndex
            lastMode = verticalMode
            if (verticalMode) verticalListState.scrollToItem(page.coerceIn(names.indices))
            else pager.scrollToPage(page.coerceIn(names.indices))
        }
    }
    LaunchedEffect(pager.currentPage) { if (!verticalMode) zoom.reset() } // halaman baru mulai dari ukuran normal
    val density = LocalDensity.current
    var scrub by remember(book, verticalMode) { mutableStateOf<Float?>(null) }
    val scrollConnection = remember(onInteraction) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f && source == NestedScrollSource.UserInput) onInteraction()
                return Offset.Zero
            }
        }
    }
    var previousPage by remember(file) { mutableIntStateOf(pager.currentPage) }
    LaunchedEffect(pager.currentPage) {
        if (pager.currentPage != previousPage && pager.isScrollInProgress) onInteraction()
        previousPage = pager.currentPage
    }
    if (names.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text(tr("Arsip tidak berisi gambar, rusak, atau terkunci"), color = Color.White) }
        return
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF090C12))) {
        Box(Modifier.fillMaxSize().cbzZoom(zoom, zoomed, onTap = onToggleControls, onInteraction = onInteraction)) {
        if (verticalMode) {
            // Saat diperbesar, konten terpotong di bagian bawah; tambah ruang agar halaman terakhir tetap bisa dibaca.
            val extraBottom = with(density) { (zoom.height * (1f - 1f / zoom.scale)).toDp() }
            androidx.compose.foundation.lazy.LazyColumn(
                state = verticalListState,
                modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection),
                contentPadding = PaddingValues(bottom = extraBottom),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                items(names.size, key = { names[it] }) { index ->
                    CbzPage(book, index, vertical = true)
                }
            }
        } else {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, userScrollEnabled = !zoomed) { page ->
                CbzPage(book, page, vertical = false, active = page == pager.currentPage)
            }
        }
        }
        if (verticalMode) {
            var dragPage by remember(book) { mutableStateOf<Int?>(null) }
            if (controlsVisible) Canvas(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(.46f).width(28.dp)
                    .pointerInput(book) {
                        fun target(y: Float) = (y / size.height.coerceAtLeast(1) * names.size)
                            .toInt().coerceIn(names.indices)
                        detectDragGestures(
                            onDragStart = { dragPage = target(it.y) },
                            onDrag = { change, _ -> change.consume(); dragPage = target(change.position.y) },
                            onDragEnd = {
                                val destination = dragPage
                                dragPage = null
                                if (destination != null) scope.launch { verticalListState.scrollToItem(destination) }
                            },
                            onDragCancel = { dragPage = null }
                        )
                    }
            ) {
                val h = size.height
                val thumbH = (h / names.size.coerceAtLeast(1)).coerceAtLeast(30.dp.toPx())
                val first = verticalListState.layoutInfo.visibleItemsInfo.firstOrNull()
                val fraction = verticalListState.firstVisibleItemScrollOffset.toFloat() / (first?.size ?: 1).coerceAtLeast(1)
                val ratio = dragPage?.let { it.toFloat() / names.lastIndex.coerceAtLeast(1) } ?: if (!verticalListState.canScrollForward) 1f else
                    (verticalListState.firstVisibleItemIndex + fraction) / names.size.coerceAtLeast(1)
                val y = (h - thumbH) * ratio.coerceIn(0f, 1f)
                drawRoundRect(Color(0x55888888), Offset(size.width / 2 - 2.dp.toPx(), 0f),
                    androidx.compose.ui.geometry.Size(4.dp.toPx(), h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                drawRoundRect(Color.White, Offset(size.width / 2 - 3.dp.toPx(), y),
                    androidx.compose.ui.geometry.Size(6.dp.toPx(), thumbH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
            }
        }
        androidx.compose.animation.AnimatedVisibility(controlsVisible, Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(90)),
            exit = androidx.compose.animation.ExitTransition.None) { Box(Modifier.fillMaxSize()) {
            // Zoom tetap aktif lewat pinch dua jari dan ketuk dua kali; tombol samping dihilangkan.
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .background(Color(0xCC101827), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val contrast = FilterChipDefaults.filterChipColors(
                    containerColor = Color(0xFF26384D), labelColor = Color.White,
                    selectedContainerColor = Color(0xFF91DEFF), selectedLabelColor = Color(0xFF072238))
                if (toggleLock != null) IconButton(onClick = toggleLock, modifier = Modifier.size(40.dp)) {
                    Icon(if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                        if (locked) tr("Buka kunci perpindahan file") else tr("Kunci perpindahan file"),
                        tint = if (locked) Color(0xFFFFD574) else Color.White)
                }
                FilterChip(selected = !verticalMode, onClick = { setVertical(false) }, colors = contrast, label = { Text(tr("Geser")) })
                FilterChip(selected = verticalMode, onClick = { setVertical(true) }, colors = contrast, label = { Text(tr("Gulir")) })
                IconButton({ if (transfers.running) transfers.showProgress() else exportMenu = true }, Modifier.size(36.dp)) {
                    Icon(Icons.Default.FileDownload, tr("Simpan halaman"), tint = Color.White)
                }
                if (onSetCover != null) IconButton(onClick = { coverCandidate = names[currentIndex.coerceIn(0, names.lastIndex)] }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AddPhotoAlternate, tr("Jadikan sampul"), tint = Color.White)
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).widthIn(max = 360.dp).fillMaxWidth(if (fullscreen) .72f else .90f)
                    .background(Color(0xDD101827), androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (toggleLock != null) IconButton(onClick = { previous?.invoke() }, enabled = previous != null) {
                    Icon(Icons.Default.SkipPrevious, tr("Komik sebelumnya"), tint = Color.White.copy(alpha = if (previous == null) .32f else 1f))
                }
                Text("${(scrub?.roundToInt()?.coerceIn(names.indices) ?: currentIndex) + 1}", color = Color.White)
                Slider(
                    value = scrub ?: currentIndex.toFloat(),
                    onValueChange = { scrub = it },
                    onValueChangeFinished = {
                        val target = (scrub ?: currentIndex.toFloat()).roundToInt().coerceIn(names.indices)
                        scrub = null
                        if (verticalMode) scope.launch { verticalListState.scrollToItem(target) }
                        else scope.launch { pager.scrollToPage(target) }
                    },
                    valueRange = 0f..names.lastIndex.toFloat().coerceAtLeast(1f),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFB8CBFF), activeTrackColor = Color(0xFF1D69D8), inactiveTrackColor = Color(0xFF667085))
                )
                Text("${names.size}", color = Color.White)
                if (toggleLock != null) IconButton(onClick = { next?.invoke() }, enabled = next != null) {
                    Icon(Icons.Default.SkipNext, tr("Komik berikutnya"), tint = Color.White.copy(alpha = if (next == null) .32f else 1f))
                }
            }
        } }
    }
    coverCandidate?.let { entry ->
        CbzCoverPicker(book, names, entry, onPick = { chosen ->
            coverCandidate = null
            onSetCover?.invoke(chosen)
        }, onDismiss = { coverCandidate = null })
    }
}

/** Status zoom pembaca komik. Skala 1x-5x; offset dibatasi agar konten tidak keluar dari layar. */
@Stable
class CbzZoom {
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
    var width = 0f
    var height = 0f
    /** Mode gulir panjang: zoom berpusat di tepi atas dan hanya bergeser horizontal (vertikal dipegang daftar). */
    var vertical = false

    fun reset() { scale = 1f; offsetX = 0f; offsetY = 0f }

    fun clamp() {
        val mx = width * (scale - 1f) / 2f
        val my = if (vertical) 0f else height * (scale - 1f) / 2f
        offsetX = offsetX.coerceIn(-mx, mx)
        offsetY = offsetY.coerceIn(-my, my)
    }

    /** Ubah skala dengan faktor [f] di sekitar titik fokus ([cx], [cy] relatif terhadap pusat layar), plus geseran [panX]/[panY]. */
    fun zoomBy(f: Float, cx: Float = 0f, cy: Float = 0f, panX: Float = 0f, panY: Float = 0f) {
        val next = (scale * f).coerceIn(1f, 5f)
        val real = next / scale
        scale = next
        if (scale <= 1.001f) { reset(); return }
        offsetX = real * offsetX + (1f - real) * cx + panX
        offsetY = if (vertical) 0f else real * offsetY + (1f - real) * cy + panY
        clamp()
    }
}

/**
 * Zoom + geser untuk pembaca komik: cubit dua jari memperbesar/memperkecil, ketuk dua kali memperbesar/mengembalikan,
 * seret saat diperbesar untuk menggeser, ketuk sekali menampilkan/menyembunyikan kontrol.
 * Cubitan dibaca di fase Initial sehingga daftar/pager di dalamnya tidak ikut bergulir.
 */
private fun Modifier.cbzZoom(z: CbzZoom, zoomed: Boolean, onTap: () -> Unit, onInteraction: () -> Unit): Modifier = composed {
    val tap by rememberUpdatedState(onTap)
    val interact by rememberUpdatedState(onInteraction)
    this
        .onSizeChanged { z.width = it.width.toFloat(); z.height = it.height.toFloat(); z.clamp() }
        .clipToBounds()
        .pointerInput(z) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val active = event.changes.filter { it.pressed }
                    if (active.size >= 2) {
                        val a = active[0]; val b = active[1]
                        val oldDistance = (a.previousPosition - b.previousPosition).getDistance()
                        val newDistance = (a.position - b.position).getDistance()
                        val factor = if (oldDistance > 0f) newDistance / oldDistance else 1f
                        val cx = (a.position.x + b.position.x) / 2f - size.width / 2f
                        val cy = (a.position.y + b.position.y) / 2f - size.height / 2f
                        val panX = ((a.position.x + b.position.x) - (a.previousPosition.x + b.previousPosition.x)) / 2f
                        val panY = ((a.position.y + b.position.y) - (a.previousPosition.y + b.previousPosition.y)) / 2f
                        z.zoomBy(factor, cx, cy, panX, panY)
                        interact()
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .pointerInput(z) {
            mediaTaps(
                single = { tap() },
                double = { p ->
                    if (z.scale > 1.001f) z.reset()
                    else z.zoomBy(2.5f, p.x - size.width / 2f, p.y - size.height / 2f)
                }
            )
        }
        .then(
            if (!zoomed) Modifier else Modifier.pointerInput(z, z.vertical) {
                if (z.vertical) detectHorizontalDragGestures { change, dx -> change.consume(); z.offsetX += dx; z.clamp() }
                else detectDragGestures { change, drag -> change.consume(); z.offsetX += drag.x; z.offsetY += drag.y; z.clamp() }
            }
        )
        .graphicsLayer {
            scaleX = z.scale; scaleY = z.scale
            translationX = z.offsetX; translationY = z.offsetY
            transformOrigin = TransformOrigin(0.5f, if (z.vertical) 0f else 0.5f)
        }
}

/** Memory cache for decoded CBZ pages. */
object CbzCache {
    private val cache = object : android.util.LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 4).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
    fun remove(key: String) { cache.remove(key) }
    fun evictPrefix(prefix: String) {
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
    }
    fun clear() { cache.evictAll(); VideoPositions.clear() }
}

/** Satu ImageLoader bersama, dengan dukungan GIF animasi. */
private object ViewerImages {
    private var instance: coil.ImageLoader? = null
    fun loader(ctx: android.content.Context): coil.ImageLoader = instance ?: coil.ImageLoader.Builder(ctx.applicationContext).components {
        if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory()) else add(coil.decode.GifDecoder.Factory())
    }.build().also { instance = it }
}

@Composable
private fun CbzPage(book: CbzBook, index: Int, vertical: Boolean, active: Boolean = true) {
    val page = book.pages[index]
    val context = LocalContext.current
    val pageModifier = if (vertical) Modifier.fillMaxWidth().aspectRatio(page.ratio) else Modifier.fillMaxSize()
    var retry by remember(book, index) { mutableIntStateOf(0) }
    // A retry owns new extraction + decode state, including a new Coil request.
    // Never leave the previous error or a stale bitmap visible during recovery.
    key(book, index, retry) {
        val cacheKey = page.file.absolutePath
        val cached = if (retry == 0 && page.extracted) CbzCache.get(cacheKey) else null
        var bitmap by remember { mutableStateOf(cached) }
        var ready by remember { mutableStateOf(cached != null) }
        var failed by remember { mutableStateOf(false) }
        var animationFailed by remember { mutableStateOf(false) }
        LaunchedEffect(active, animationFailed) {
            if (failed || (ready && !animationFailed)) return@LaunchedEffect
            try {
                if (!active && !page.extracted) snapshotFlow { page.extracted }.first { it }
                if (!ready) {
                    if (retry > 0) CbzCache.remove(cacheKey)
                    book.ensureExtracted(page, refresh = retry > 0, allowRecovery = active)
                }
                if (!page.animated || animationFailed) {
                    bitmap = loadCbzBitmap(page, cacheKey)
                    failed = bitmap == null
                }
                ready = true
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                failed = true
            }
        }
        val image = bitmap
        val scale = if (vertical) ContentScale.FillWidth else ContentScale.Fit
        val description = "${tr("Halaman")} ${index + 1}"
        val background = pageModifier.background(Color(0xFF090C12))
        when {
            failed -> CbzPageError(pageModifier, index) { retry++ }
            image != null -> StillMedia(image, description, background, scale, active)
            ready && page.animated && !animationFailed -> {
                val request = remember(page.file) {
                    coil.request.ImageRequest.Builder(context).data(page.file).allowHardware(false)
                        .memoryCachePolicy(coil.request.CachePolicy.DISABLED).crossfade(false).build()
                }
                coil.compose.AsyncImage(
                    model = request,
                    imageLoader = ViewerImages.loader(context),
                    contentDescription = description,
                    modifier = background.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen },
                    colorFilter = if (LocalHd.current) detailFilter else null,
                    contentScale = scale,
                    onError = { animationFailed = true }
                )
            }
            else -> CbzPageLoading(pageModifier)
        }
    }
}

@Composable
private fun CbzPageLoading(modifier: Modifier) {
    Box(modifier.background(Color(0xFF090C12)), Alignment.Center) {
        CircularProgressIndicator(color = Color(0xFFB8DAFF), modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun CbzPageError(modifier: Modifier, index: Int, retry: () -> Unit) {
    Box(modifier.background(Color(0xFF090C12)), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr("Halaman %d tidak dapat dibuka").format(index + 1), color = Color(0xFFB8DAFF), fontSize = 13.sp)
            TextButton(onClick = retry) { Text(tr("Coba lagi"), color = Color(0xFF89D7FF)) }
        }
    }
}

private suspend fun loadCbzBitmap(page: CbzPageInfo, key: String): Bitmap? =
    page.decodeLock.withLock { decodePage(page,key) }

private suspend fun decodePage(page: CbzPageInfo, key: String): Bitmap? {
    CbzCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            var sample = 1
            val longest = maxOf(page.width, page.height)
            while (longest / (sample * 2) >= 1800) sample *= 2
            val decoded = BitmapFactory.decodeFile(page.file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
            if (decoded != null || android.os.Build.VERSION.SDK_INT < 28) decoded
            else android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(page.file)) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 1800).coerceAtLeast(1))
            }
        }.getOrNull()?.also { CbzCache.put(key, it) }
    }
}

@Composable
private fun PdfPages(file: File, controls: Boolean, toggle: () -> Unit) {
    val total by produceState(-1, file) {
        value = withContext(Dispatchers.IO) { runCatching { openPdf(file).use { it.pageCount } }.getOrDefault(0) }
    }
    if (total <= 0) {
        Box(Modifier.fillMaxSize().background(Color(0xFF090C12)), Alignment.Center) {
            if (total < 0) CircularProgressIndicator() else Text(tr("PDF rusak atau dilindungi kata sandi."), color = Color(0xFFB8DAFF))
        }
        return
    }
    val pager = rememberPagerState { total }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Color(0xFF090C12))) {
        HorizontalPager(pager, modifier = Modifier.fillMaxSize()) { index ->
            var done by remember(file, index) { mutableStateOf(false) }
            val bitmap by produceState<Bitmap?>(null, file, index) {
                value = withContext(Dispatchers.IO) {
                    runCatching { openPdf(file).use { it.pageBitmap(index, 2048) } }.getOrNull()
                }
                done = true
            }
            val zoom = remember(file, index) { CbzZoom() }
            val image = bitmap
            Box(Modifier.fillMaxSize().cbzZoom(zoom, zoom.scale > 1.001f, toggle, {}), Alignment.Center) {
                if (done && image == null) Text(tr("Halaman gagal dimuat."), color = Color(0xFFB8DAFF))
                else if (image == null) Text(tr("Memuat halaman %d…").format(index + 1), color = Color(0xFFB8DAFF))
                else StillMedia(image, "${tr("Halaman")} ${index + 1}", Modifier.fillMaxSize(), ContentScale.Fit, index == pager.settledPage)
            }
        }
        if (controls) {
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)
                .background(Color(0xDC101827), androidx.compose.foundation.shape.CircleShape),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } },
                    enabled = pager.currentPage > 0) { Icon(Icons.Default.ChevronLeft, tr("Sebelumnya"), tint = Color.White) }
                Text("${pager.currentPage + 1} / $total", color = Color.White)
                IconButton({ scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(total - 1)) } },
                    enabled = pager.currentPage < total - 1) { Icon(Icons.Default.ChevronRight, tr("Selanjutnya"), tint = Color.White) }
            }
        }
    }
}

private class VaultVideoSource(private val repo: VaultRepository, private val item: VaultFile) :
    androidx.media3.datasource.BaseDataSource(false) {
    private var channel: java.nio.channels.SeekableByteChannel? = null
    private var remaining = 0L
    override fun getUri() = android.net.Uri.fromFile(item.file)
    override fun open(spec: androidx.media3.datasource.DataSpec): Long {
        transferInitializing(spec)
        try {
            val stream = repo.videoChannel(item)
            channel = stream
            // Tink resolves the key on first read. Seek back to the requested byte below.
            if (stream.read(java.nio.ByteBuffer.allocate(1)) != 1) throw java.io.EOFException()
            remaining = stream.size() - spec.position
            if (remaining < 0) throw java.io.EOFException()
            if (spec.length >= 0) remaining = minOf(remaining, spec.length)
            stream.position(spec.position)
            transferStarted(spec)
            return remaining
        } catch (e: Exception) {
            channel?.close()
            channel = null
            throw java.io.IOException("Cannot open video",e)
        }
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return -1
        val n = checkNotNull(channel).read(java.nio.ByteBuffer.wrap(buffer,offset,minOf(length.toLong(),remaining).toInt()))
        if (n > 0) { remaining -= n; bytesTransferred(n) }
        return n
    }
    override fun close() {
        val old = channel ?: return
        channel = null
        try { old.close() } finally { transferEnded() }
    }
}
