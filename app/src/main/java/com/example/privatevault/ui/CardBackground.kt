package com.example.privatevault.ui

import android.content.Context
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
    val bitmap: Bitmap? = null
)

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
            val crop = CardBackground(input.readUTF(), input.readFloat(), input.readFloat(), input.readFloat())
            val bytes = input.readBytes()
            crop.copy(bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)))
        }

    private fun write(ctx: Context, crop: CardBackground) {
        val photo = requireNotNull(crop.bitmap)
        val dest = target(ctx)
        // EncryptedFile authenticates the basename, so only the parent directory differs.
        val staging = File(ctx.noBackupFilesDir, "card-staging").apply { mkdirs() }
        val pending = File(staging, dest.name)
        pending.delete()
        try {
            DataOutputStream(encrypted(ctx, pending).openFileOutput().buffered()).use { out ->
                out.writeUTF(crop.uri)
                out.writeFloat(crop.zoom)
                out.writeFloat(crop.x)
                out.writeFloat(crop.y)
                check(photo.compress(Bitmap.CompressFormat.PNG, 100, out))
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
private fun cardPainter(uri: String): AsyncImagePainter {
    val context = LocalContext.current
    return rememberAsyncImagePainter(remember(uri, context) { photoRequest(context, uri) })
}

private fun Size.cover(frame: Size, zoom: Float): Size {
    val factor = maxOf(frame.width / width, frame.height / height) * zoom
    return Size(width * factor, height * factor)
}

@Composable
internal fun CardPhoto(crop: CardBackground, modifier: Modifier, preview: Painter? = null) {
    val painter = preview ?: remember(crop.bitmap) { crop.bitmap?.let { BitmapPainter(it.asImageBitmap()) } } ?: return
    Canvas(modifier) {
        val image = painter.intrinsicSize.cover(size, crop.zoom)
        translate((size.width - image.width) * crop.x, (size.height - image.height) * crop.y) {
            with(painter) { draw(image) }
        }
    }
}

@Composable
internal fun CardCropDialog(initial: CardBackground, aspect: Float, cancel: () -> Unit, save: (CardBackground) -> Unit) {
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
            TextButton(enabled = !saving, onClick = { crop = CardBackground(initial.uri) }) { Text(tr("Atur ulang")) }
        }
    }, confirmButton = {
        TextButton(enabled = ready, onClick = {
            if (loaded != null && !saving) {
                saving = true
                val selected = crop
                scope.launch {
                    try {
                        val photo = withContext(Dispatchers.IO) { loaded.result.drawable.toBitmap() }
                        val next = selected.copy(bitmap = photo)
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
