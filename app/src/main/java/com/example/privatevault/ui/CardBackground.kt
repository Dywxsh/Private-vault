package com.example.privatevault.ui

import android.content.Context
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.core.graphics.drawable.toBitmap
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.MasterKey
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.SuccessResult
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import androidx.lifecycle.lifecycleScope
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest

internal data class CardBackground(
    val uri: String, val zoom: Float = 1f, val x: Float = .5f, val y: Float = .5f,
    val bitmap: Bitmap? = null, val frames: List<ByteArray> = emptyList(), val animated: ByteArray? = null, val brightness: Float = 0f, val sharpness: Float = 0f,
    val saturation: Float = 1f
)

internal fun readCardCrop(input: DataInputStream): CardBackground {
    val first = input.readUTF()
    val version = when (first) {
        "astra-card-v4" -> 4
        "astra-card-v3" -> 3
        "astra-card-v2" -> 2
        else -> 1
    }
    val light = if (version >= 2) input.readFloat().coerceIn(-1f, 1f) else 0f
    val sharp = if (version >= 3) input.readFloat().coerceIn(0f, 1f) else 0f
    val saturation = if (version >= 4) input.readFloat().coerceIn(0f, 2f) else 1f
    val id = if (version >= 2) input.readUTF() else first
    return CardBackground(id, input.readFloat(), input.readFloat(), input.readFloat(),
        brightness = light, sharpness = sharp, saturation = saturation)
}

internal fun writeCardCrop(out: DataOutputStream, crop: CardBackground) {
    out.writeUTF("astra-card-v4")
    out.writeFloat(crop.brightness)
    out.writeFloat(crop.sharpness)
    out.writeFloat(crop.saturation)
    out.writeUTF(crop.uri)
    out.writeFloat(crop.zoom)
    out.writeFloat(crop.x)
    out.writeFloat(crop.y)
}

private fun photoRequest(ctx: Context, uri: String) = ImageRequest.Builder(ctx)
    .data(uri).size(2048).allowHardware(false)
    .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED).build()

// Keep the rendered source and its crop in one private file, independent of the gallery.
internal object CardStore {
    private val lock = Mutex()

    private fun encrypted(ctx: Context, file: File) = EncryptedFile.Builder(
        ctx, file, MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
    ).build()

    private fun target(ctx: Context) = File(ctx.noBackupFilesDir, "home-card.v1")

    private fun read(ctx: Context, file: File): CardBackground =
        DataInputStream(encrypted(ctx, file).openFileInput().buffered()).use { input ->
            val crop = readCardCrop(input)
            if (crop.uri == "astra-animation-v1") {
                val n = input.readInt()
                require(n in 1..24_000_000)
                return@use crop.copy(animated = ByteArray(n).also { input.readFully(it) })
            }
            if (crop.uri == "astra-loop-v1") {
                val count = input.readInt()
                require(count in 1..96)
                var budget = 24_000_000
                val frames = List(count) {
                    val length = input.readInt()
                    require(length in 1..budget)
                    budget -= length
                    ByteArray(length).also { input.readFully(it) }
                }
                val poster = frames.first()
                return@use crop.copy(frames = frames, bitmap = requireNotNull(BitmapFactory.decodeByteArray(poster, 0, poster.size)))
            }
            val bytes = input.readBytes()
            crop.copy(bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)))
        }

    private fun write(ctx: Context, crop: CardBackground) {
        val photo = crop.bitmap
        val dest = target(ctx)
        // EncryptedFile authenticates the basename, so only the parent directory differs.
        val staging = File(ctx.noBackupFilesDir, "card-staging").apply { mkdirs() }
        val pending = File(staging, dest.name)
        pending.delete()
        try {
            DataOutputStream(encrypted(ctx, pending).openFileOutput().buffered()).use { out ->
                writeCardCrop(out, crop)
                if (crop.animated != null) {
                    out.writeInt(crop.animated.size)
                    out.write(crop.animated)
                } else if (crop.frames.isEmpty()) check(requireNotNull(photo).compress(Bitmap.CompressFormat.PNG, 100, out))
                else {
                    out.writeInt(crop.frames.size)
                    crop.frames.forEach { bytes -> out.writeInt(bytes.size); out.write(bytes) }
                }
            }
            android.system.Os.rename(pending.path, dest.path)
        } finally { pending.delete() }
    }

    suspend fun load(ctx: Context): CardBackground? = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = target(ctx)
            if (file.exists()) return@withLock read(ctx, file)
            val prefs = ctx.getSharedPreferences("appearance", 0)
            val uri = prefs.getString("home_background_uri", null) ?: return@withLock null
            val result = ctx.imageLoader.execute(photoRequest(ctx, uri)) as? SuccessResult
                ?: error("Foto lama tidak tersedia")
            val crop = CardBackground(uri, prefs.getFloat("card_zoom", 1f), prefs.getFloat("card_x", .5f),
                prefs.getFloat("card_y", .5f), result.drawable.toBitmap())
            write(ctx, crop)
            prefs.edit().remove("home_background_uri").apply()
            crop
        }
    }

    suspend fun save(ctx: Context, crop: CardBackground) = withContext(Dispatchers.IO) {
        lock.withLock {
            write(ctx, crop)
            ctx.getSharedPreferences("appearance", 0).edit().remove("home_background_uri").apply()
        }
    }
}

@Composable
private fun cardPainter(source: Any): AsyncImagePainter {
    val context = LocalContext.current
    val loader = remember(context) {
        context.imageLoader.newBuilder().components {
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory())
            else add(coil.decode.GifDecoder.Factory())
        }.build()
    }
    val request = remember(source, context) {
        ImageRequest.Builder(context).data(source).size(1280).allowHardware(false)
            .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED).build()
    }
    return rememberAsyncImagePainter(request, imageLoader = loader)
}

private fun animationBytes(context: Context, uri: String): ByteArray =
    requireNotNull(context.contentResolver.openInputStream(Uri.parse(uri))).use { source ->
        val sink = java.io.ByteArrayOutputStream()
        val block = ByteArray(65536)
        while (true) {
            val n = source.read(block)
            if (n < 0) break
            require(sink.size() + n <= 24_000_000)
            sink.write(block, 0, n)
        }
        sink.toByteArray()
    }

private fun Size.cover(frame: Size, zoom: Float): Size {
    val factor = maxOf(frame.width / width, frame.height / height) * zoom
    return Size(width * factor, height * factor)
}

@Composable
internal fun CardPhoto(crop: CardBackground, modifier: Modifier, preview: Painter? = null) {
    var image by remember(crop.frames, crop.bitmap) { mutableStateOf(crop.bitmap) }
    if (crop.frames.isNotEmpty()) {
        val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
        DisposableEffect(owner, crop.frames) {
            var job: kotlinx.coroutines.Job? = null
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    job?.cancel()
                    job = owner.lifecycleScope.launch {
                        val start = android.os.SystemClock.uptimeMillis()
                        while (isActive) {
                            val tick = (android.os.SystemClock.uptimeMillis() - start) * 12 / 1000
                            val bytes = crop.frames[(tick % crop.frames.size).toInt()]
                            image = withContext(Dispatchers.Default) {
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            } ?: crop.bitmap
                            kotlinx.coroutines.delay((start + (tick + 1) * 1000 / 12 - android.os.SystemClock.uptimeMillis()).coerceAtLeast(1L))
                        }
                    }
                } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) job?.cancel()
            }
            owner.lifecycle.addObserver(observer)
            onDispose { job?.cancel(); owner.lifecycle.removeObserver(observer) }
        }
    }
    val moving = if (preview == null && crop.animated != null) cardPainter(crop.animated) else null
    if (moving != null && moving.state !is AsyncImagePainter.State.Success) return
    val painter = preview ?: moving ?: remember(image) { image?.let { BitmapPainter(it.asImageBitmap()) } } ?: return
    val tint = remember(crop.saturation) {
        if (crop.saturation == 1f) null else androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(crop.saturation) })
    }
    Canvas(modifier.sharpen(crop.sharpness)) {
        val image = painter.intrinsicSize.cover(size, crop.zoom)
        translate((size.width - image.width) * crop.x, (size.height - image.height) * crop.y) {
            with(painter) { draw(image, colorFilter = tint) }
        }
        drawRect(shade(crop.brightness))
    }
}

@Composable
internal fun Modifier.sharpen(amount: Float): Modifier {
    if (amount <= 0f || android.os.Build.VERSION.SDK_INT < 33) return this
    return sharpenGpu(amount)
}

@androidx.annotation.RequiresApi(33)
@Composable
private fun Modifier.sharpenGpu(amount: Float): Modifier {
    val shader = remember { android.graphics.RuntimeShader("""
        uniform shader src;
        uniform float strength;
        half4 main(float2 p) {
            half4 c = src.eval(p);
            float2 x = float2(1.0, 0.0);
            float2 y = float2(0.0, 1.0);
            half3 mean = (src.eval(p+x).rgb + src.eval(p-x).rgb +
                          src.eval(p+y).rgb + src.eval(p-y).rgb) * 0.25;
            return half4(clamp(c.rgb + (c.rgb - mean) * half(strength), half3(0.0), half3(c.a)), c.a);
        }
    """) }
    val effect = remember(amount) {
        shader.setFloatUniform("strength", amount * 2f)
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "src").asComposeRenderEffect()
    }
    return graphicsLayer { renderEffect = effect }
}

private fun shade(value: Float) = if (value < 0) Color.Black.copy(-value*.85f) else Color.White.copy(value*.65f)

@Composable
private fun LightControl(crop: CardBackground, update: (CardBackground)->Unit) {
    Text(tr("Intensitas warna") + " · " + "%.0f%%".format(crop.saturation * 100))
    Slider(crop.saturation, { update(crop.copy(saturation = it)) }, valueRange = 0f..2f)
    Text(tr("Kecerahan") + " · " + "%+.0f%%".format(crop.brightness*100))
    Slider(crop.brightness,{ update(crop.copy(brightness = it)) },valueRange = -1f..1f)
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        Text(tr("Ketajaman") + " · " + "%.0f%%".format(crop.sharpness * 100))
        Slider(crop.sharpness, { update(crop.copy(sharpness = it)) })
    }
}

@Composable
internal fun CardCropDialog(initial: CardBackground, aspect: Float, cancel: () -> Unit, save: (CardBackground) -> Unit) {
    val context = LocalContext.current
    val video = remember(initial.uri) {
        runCatching { context.contentResolver.getType(Uri.parse(initial.uri))?.startsWith("video/") == true }.getOrDefault(false)
    }
    if (video) {
        LoopEditor(initial.uri, aspect, cancel, save)
        return
    }
    var crop by remember(initial) { mutableStateOf(initial) }
    val painter = cardPainter(initial.uri)
    val loaded = painter.state as? AsyncImagePainter.State.Success
    var saving by remember { mutableStateOf(false) }
    val ready = loaded != null && !saving
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    VaultDialog(onDismissRequest = { if (!saving) cancel() }, title = { Text(tr("Atur latar kartu")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Geser foto dan cubit untuk mengatur bagian yang terlihat."))
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(aspect).clip(MaterialTheme.shapes.large),
                contentAlignment = Alignment.Center) {
                when {
                    loaded != null -> CardPhoto(crop, Modifier.matchParentSize().pointerInput(painter, aspect) {
                        detectTransformGestures { center, pan, scale, _ ->
                            val frame = Size(size.width.toFloat(), size.height.toFloat())
                            val zoom = (crop.zoom * scale).coerceIn(1f, 5f)
                            val old = painter.intrinsicSize.cover(frame, crop.zoom)
                            val next = painter.intrinsicSize.cover(frame, zoom)
                            fun focus(value: Float, before: Float, after: Float, pivot: Float, delta: Float): Float {
                                if (after < 0.5f) return .5f
                                return (((value * before + pivot) * zoom / crop.zoom - pivot - delta) / after).coerceIn(0f, 1f)
                            }
                            crop = crop.copy(zoom = zoom,
                                x = focus(crop.x, old.width - frame.width, next.width - frame.width, center.x, pan.x),
                                y = focus(crop.y, old.height - frame.height, next.height - frame.height, center.y, pan.y))
                        }
                    }, painter)
                    painter.state is AsyncImagePainter.State.Error -> Text(tr("Foto gagal dibuka. Pilih gambar lain."))
                    else -> CircularProgressIndicator()
                }
            }
            Slider(value = crop.zoom, onValueChange = { crop = crop.copy(zoom = it) }, valueRange = 1f..5f, enabled = ready)
            if (ready) LightControl(crop) { crop = it }
            TextButton(enabled = !saving, onClick = { crop = CardBackground(initial.uri) }) { Text(tr("Atur ulang")) }
        }
    }, confirmButton = {
        TextButton(enabled = ready, onClick = {
            if (loaded != null && !saving) {
                saving = true
                val selected = crop
                scope.launch {
                    try {
                        val next = withContext(Dispatchers.IO) {
                            if (loaded.result.drawable is android.graphics.drawable.Animatable)
                                selected.copy(uri = "astra-animation-v1", bitmap = null,
                                    animated = animationBytes(ctx, initial.uri))
                            else selected.copy(bitmap = loaded.result.drawable.toBitmap())
                        }
                        CardStore.save(ctx.applicationContext, next)
                        save(next)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(ctx, tr("Gagal menyimpan latar. Periksa ruang penyimpanan."), 1).show()
                    } finally { saving = false }
                }
            }
        }) { Text(if (saving) tr("Menyimpan…") else tr("Simpan")) }
    }, dismissButton = { if (!saving) CancelButton(onClick = cancel) })
}

private inline fun <T> readClip(ctx: Context, uri: String, block: (MediaMetadataRetriever) -> T): T {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(ctx, Uri.parse(uri))
        return block(reader)
    } finally { reader.release() }
}

private fun MediaMetadataRetriever.frame(ms: Long): Bitmap {
    val w = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 640
    val h = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 360
    val factor = (640f / maxOf(w,h)).coerceAtMost(1f)
    val option = MediaMetadataRetriever.OPTION_CLOSEST
    if (android.os.Build.VERSION.SDK_INT >= 27)
        return requireNotNull(getScaledFrameAtTime(ms*1000, option, (w*factor).toInt().coerceAtLeast(1), (h*factor).toInt().coerceAtLeast(1)))
    val raw = requireNotNull(getFrameAtTime(ms*1000, option))
    val scaled = Bitmap.createScaledBitmap(raw, (raw.width*factor).toInt().coerceAtLeast(1),
        (raw.height*factor).toInt().coerceAtLeast(1), true)
    if (raw !== scaled) raw.recycle()
    return scaled
}

@Composable
private fun LoopEditor(uri: String, aspect: Float, cancel: () -> Unit, save: (CardBackground) -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var length by remember { mutableLongStateOf(0L) }
    var start by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(true) }
    var playhead by remember { mutableFloatStateOf(0f) }
    var crop by remember { mutableStateOf(CardBackground("astra-loop-v1")) }
    var error by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }
    val busy = progress >= 0
    val player = remember(uri) {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO,true).build()
        }
    }
    var video by remember(uri) { mutableStateOf(Size.Zero) }
    var ready by remember(uri) { mutableStateOf(false) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var visible by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            visible = owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(player) {
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onVideoSizeChanged(v: androidx.media3.common.VideoSize) {
                if (v.width > 0 && v.height > 0) video = Size(v.width*v.pixelWidthHeightRatio, v.height.toFloat())
            }
            override fun onRenderedFirstFrame() { ready = true }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = true }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == androidx.media3.common.Player.STATE_READY && length == 0L) {
                    if (player.duration <= 0) error = true
                    else {
                        length = player.duration
                        duration = minOf(4000f,length.toFloat())
                    }
                }
            }
        })
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(uri))
        player.prepare()
        onDispose { player.release() }
    }
    // Limit seeks to ten per second and always pick up the latest handle position.
    var pending by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(player,visible,busy,playing) {
        if (!visible || busy) { player.pause(); return@LaunchedEffect }
        while (isActive) {
            val target = pending
            if (target != null) {
                player.pause()
                playhead = target.toFloat()
                pending = null
                player.seekTo(target)
                kotlinx.coroutines.delay(100)
                continue
            }
            val position = player.currentPosition
            if (duration > 0 && playing && (position >= start+duration || position < start.toLong() || player.playbackState == androidx.media3.common.Player.STATE_ENDED)) {
                player.seekTo(start.toLong())
            }
            if (player.playWhenReady != playing) player.playWhenReady = playing
            playhead = player.currentPosition.toFloat()
            kotlinx.coroutines.delay(33)
        }
    }
    VaultDialog({ if (!busy) cancel() }, confirmButton = {
        TextButton(enabled = !busy && ready && duration > 0 && !error, onClick = {
            progress = 0
            val selected = crop
            val offset = start.toLong()
            val count = (duration * 12 / 1000).toInt().coerceIn(1,96)
            scope.launch {
                try {
                    val frames = withContext(Dispatchers.IO) {
                        readClip(ctx,uri) { reader ->
                            var budget = 24_000_000
                            List(count) { i ->
                                ensureActive()
                                val bmp = reader.frame(offset + i*1000L/12)
                                try {
                                    val buffer = java.io.ByteArrayOutputStream()
                                    check(bmp.compress(Bitmap.CompressFormat.JPEG,84,buffer))
                                    budget -= buffer.size()
                                    check(budget >= 0)
                                    progress = (i+1)*100/count
                                    buffer.toByteArray()
                                } finally { bmp.recycle() }
                            }
                        }
                    }
                    val result = selected.copy(frames = frames, bitmap = BitmapFactory.decodeByteArray(frames.first(),0,frames.first().size))
                    CardStore.save(ctx,result)
                    save(result)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) {
                    progress = -1
                    android.widget.Toast.makeText(ctx,tr("Gagal menyimpan latar. Periksa ruang penyimpanan."),1).show()
                }
            }
        }) { Text(if (busy) "$progress%" else tr("Simpan")) }
    }, dismissButton = { CancelButton(enabled = !busy, onClick = cancel) },
    title = { Text(tr("Atur latar kartu")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().aspectRatio(aspect).clip(MaterialTheme.shapes.large),
                contentAlignment = Alignment.Center) {
                if (error) Text(tr("Video tidak bisa diputar. Periksa izin dan format file."))
                else {
                    val paint = remember(crop.saturation) {
                        if (crop.saturation == 1f) null else android.graphics.Paint().apply {
                            colorFilter = android.graphics.ColorMatrixColorFilter(
                                android.graphics.ColorMatrix().apply { setSaturation(crop.saturation) })
                        }
                    }
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { android.view.TextureView(it).also(player::setVideoTextureView) },
                        update = { it.setLayerPaint(paint) },
                        modifier = Modifier.matchParentSize().sharpen(crop.sharpness).graphicsLayer {
                            if (video != Size.Zero && size.width > 0 && size.height > 0) {
                                val shown = video.cover(size,crop.zoom)
                                scaleX = shown.width / size.width
                                scaleY = shown.height / size.height
                                translationX = (size.width-shown.width)*(crop.x-.5f)
                                translationY = (size.height-shown.height)*(crop.y-.5f)
                            }
                        })
                    Box(Modifier.matchParentSize().background(shade(crop.brightness)))
                    Box(Modifier.matchParentSize().pointerInput(busy) {
                        if (!busy) detectTransformGestures { _, pan, scale, _ ->
                            if (video == Size.Zero) return@detectTransformGestures
                            val zoom = (crop.zoom * scale).coerceIn(1f,5f)
                            val shown = video.cover(Size(size.width.toFloat(),size.height.toFloat()),zoom)
                            crop = crop.copy(zoom = zoom,
                                x = (crop.x - pan.x / (shown.width - size.width).coerceAtLeast(1f)).coerceIn(0f,1f),
                                y = (crop.y - pan.y / (shown.height - size.height).coerceAtLeast(1f)).coerceIn(0f,1f))
                        }
                    })
                }
            }
            if (!error && (busy || !ready || duration <= 0f)) {
                val percent = when {
                    busy -> progress
                    duration > 0 -> 75
                    video != Size.Zero -> 50
                    else -> 0
                }
                Column(Modifier.fillMaxWidth().height(168.dp),horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(tr(if (busy) "Menyimpan" else "Menyiapkan video") + " · $percent%")
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { percent / 100f },modifier = Modifier.fillMaxWidth(.8f))
                }
            } else if (duration > 0f && !error) {
                FilmStrip(uri, length.toFloat(), start, duration, { playhead }, playing, !busy,
                    { playing = !playing }) { offset, span ->
                    pending = if (offset == start && span != duration) (offset + span - 80).coerceAtLeast(offset).toLong() else offset.toLong()
                    start = offset
                    duration = span
                }
                Text("%.2f – %.2f s   ·   %.2f s".format(start/1000, (start+duration)/1000, duration/1000),
                    style = MaterialTheme.typography.labelMedium)
                Text("Zoom · %.1f×".format(crop.zoom))
                Slider(crop.zoom, { crop = crop.copy(zoom = it) }, enabled = !busy, valueRange = 1f..5f)
                LightControl(crop) { crop = it }
            }
        }
    })
}

// Keep handles usable even for long videos by displaying a movable 10-second window.
@Composable
private fun FilmStrip(uri: String, length: Float, start: Float, duration: Float,
    playhead: () -> Float, playing: Boolean, enabled: Boolean, toggle: () -> Unit,
    change: (Float,Float) -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val window = minOf(10000f,length)
    var origin by remember(uri) { mutableFloatStateOf(0f) }
    val currentStart by rememberUpdatedState(start)
    val currentSpan by rememberUpdatedState(duration)
    val frames by produceState<List<Bitmap>>(emptyList(), uri, origin) {
        kotlinx.coroutines.delay(120)
        try {
            value = withContext(Dispatchers.IO) {
                readClip(ctx,uri) { reader ->
                    List(8) { i ->
                        ensureActive()
                        val ms = (origin + window * (i + .5f) / 8).toLong()
                        val bitmap = if (android.os.Build.VERSION.SDK_INT >= 27)
                            reader.getScaledFrameAtTime(ms*1000, MediaMetadataRetriever.OPTION_CLOSEST, 128,128)
                                ?: reader.frame(ms)
                        else reader.frame(ms)
                        val small = Bitmap.createScaledBitmap(bitmap, 96, 96, true)
                        if (small !== bitmap) bitmap.recycle()
                        small
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { value = emptyList() }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(10.dp))
        .background(Color(0xFF353845)), verticalAlignment = Alignment.CenterVertically) {
        IconButton(toggle, enabled = enabled) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (playing) tr("Jeda") else tr("Putar"), tint = Color.White)
        }
        Box(Modifier.weight(1f).height(64.dp)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 4.dp)) {
                frames.forEach { bmp ->
                    Image(bmp.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                }
            }
            Canvas(Modifier.matchParentSize().pointerInput(origin, window, enabled) {
                if (!enabled) return@pointerInput
                val inset = 11.dp.toPx()
                val width = (size.width - 2*inset).coerceAtLeast(1f)
                val minSpan = minOf(1000f,window)
                var side = 0
                var left = 0f
                var right = 0f
                var delta = 0f
                detectDragGestures(onDragStart = { point ->
                    left = currentStart
                    right = left + currentSpan
                    delta = 0f
                    val x = origin + (point.x - inset) / width * window
                    val grip = minOf(16.dp.toPx() / width * window, currentSpan * .33f)
                    side = when {
                        x <= left + grip -> -1
                        x >= right - grip -> 1
                        else -> 0
                    }
                }) { event, movement ->
                    event.consume()
                    delta += movement.x / width * window
                    when (side) {
                        -1 -> {
                            val lo = maxOf(origin, right - 8000f)
                            val pos = (left + delta).coerceIn(lo, maxOf(lo,right-minSpan))
                            change(pos,right-pos)
                        }
                        1 -> change(left,(right + delta - left).coerceIn(minSpan,
                            maxOf(minSpan,minOf(8000f,origin+window-left))))
                        else -> change((left + delta).coerceIn(origin,maxOf(origin,origin+window-(right-left))),right-left)
                    }
                }
            }) {
                val inset = 11.dp.toPx()
                val w = size.width - inset*2
                fun x(t: Float) = inset + w*((t-origin)/window).coerceIn(0f,1f)
                val a = x(start)
                val b = x(start+duration)
                val gold = Color(0xFFFFC827)
                val h = size.height
                drawRect(Color.Black.copy(.55f), size = Size(a,h))
                drawRect(Color.Black.copy(.55f), Offset(b,0f), Size(size.width-b,h))
                for (y in listOf(2.dp.toPx(), h-2.dp.toPx()))
                    drawLine(gold, Offset(a,y),Offset(b,y),4.dp.toPx())
                drawLine(Color.White, Offset(x(playhead()),0f),Offset(x(playhead()),h),2.dp.toPx())
                for (edge in listOf(a,b)) {
                    drawRoundRect(gold,Offset(edge-inset,0f),Size(2*inset,h),androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                    val dx = if (edge == a) -3.dp.toPx() else 3.dp.toPx()
                    for (dy in listOf(-8.dp.toPx(),8.dp.toPx()))
                        drawLine(Color.Black,Offset(edge-dx,h/2+dy), Offset(edge+dx,h/2),2.dp.toPx())
                }
            }
        }
    }
    if (length > window) Slider(value = origin, enabled = enabled, valueRange = 0f..(length-window),
        onValueChange = {
            val shift = it-origin
            origin = it
            change((start + shift).coerceIn(it,maxOf(it,it+window-duration)),duration)
        })
}
