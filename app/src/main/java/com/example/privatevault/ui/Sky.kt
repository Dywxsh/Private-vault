package com.example.privatevault.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.compose.material3.*
import androidx.compose.ui.unit.dp

internal fun Modifier.skyBackdrop() = drawWithCache {
    val band = 230.dp.toPx().coerceAtMost(size.height).coerceAtLeast(1f)
    val sky = Brush.verticalGradient(
        listOf(if (nightMode) Color(0xFF10283B) else Color(0xFFB0E0F7),
            if (nightMode) Color(0xFF1B3C50) else Color(0xFFE5F4FD), Bg), endY = band
    )
    val cloudRadius = 22.dp.toPx()
    val centers = listOf(0.03f to 0.51f, 0.31f to 0.27f, 0.79f to 0.36f, 1.02f to 0.20f)
    onDrawBehind {
        drawRect(sky)
        if (nightMode) {
            val moon = Offset(size.width * 0.86f, band * 0.25f)
            drawCircle(Color(0xFFFFE8A3), 13.dp.toPx(), moon)
            drawCircle(Color(0xFF163748), 12.dp.toPx(), moon + Offset(6.dp.toPx(), -4.dp.toPx()))
            val stars = listOf(0.70f to 0.16f, 0.94f to 0.48f, 0.62f to 0.36f, 0.78f to 0.58f, 0.49f to 0.20f, 0.56f to 0.47f)
            stars.forEachIndexed { i, (x, y) ->
                val c = Offset(size.width * x, band * y)
                drawCircle(Color(0xFFFFE8A3), if (i % 2 == 0) 2.4.dp.toPx() else 1.6.dp.toPx(), c)
            }
        } else {
            val sun = Offset(size.width * 0.72f, band * 0.22f)
            val halo = 56.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFED96), Color(0x00FFED96)), sun, halo), halo, sun)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFCDD), Color(0xFFFFBD43)),
                sun, 21.dp.toPx()), 21.dp.toPx(), sun)
        }
        // Soft snow particles in the sky.
        listOf(0.11f to 0.16f, 0.23f to 0.38f, 0.42f to 0.13f, 0.56f to 0.33f, 0.92f to 0.61f).forEachIndexed { i, (x, y) ->
            val c = Offset(size.width * x, band * y)
            drawCircle(Color.White.copy(alpha = if (nightMode) 0.55f else 0.72f), (1.2f + (i % 2) * 0.7f).dp.toPx(), c)
        }
        for ((x, y) in centers) {
            val center = Offset(size.width * x, band * y)
            for (i in -2..2) {
                val r = cloudRadius * (1f - kotlin.math.abs(i) * 0.16f)
                drawCircle(if (nightMode) Color(0xFF263D4B) else Color(0xFFF0FAFF), r,
                    center + Offset(i * cloudRadius * 0.7f, (cloudRadius - r) * 0.9f))
            }
        }
    }
}

@Composable
private fun holidayArt(shelf: Boolean): androidx.compose.ui.graphics.ImageBitmap? {
    val assets = LocalContext.current.assets
    return produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, shelf) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val encoded = assets.open("holiday.b64").bufferedReader().useLines { lines ->
                val parts = lines.iterator()
                val data = StringBuilder()
                var second = false
                while (parts.hasNext()) {
                    val line = parts.next()
                    if (line == "---") {
                        if (!shelf) break
                        second = true
                    } else if (second == shelf) data.append(line)
                }
                data.toString()
            }
            val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }.value
}

@Composable
internal fun PeekingSanta() {
    val art = holidayArt(false)
    // The mittens extend below the measured edge and sit above the PIN card.
    androidx.compose.foundation.Canvas(Modifier.width(174.dp).height(108.dp).zIndex(1f)) {
        if (art == null) return@Canvas
        val k = size.width / 736f
        withTransform({ translate(0f, size.height - 565f * k); scale(k, k, Offset.Zero) }) {
            val outline = Path().apply {
                moveTo(55f,565f)
                cubicTo(74f,525f,115f,499f,161f,505f)
                cubicTo(126f,456f,130f,388f,184f,345f)
                cubicTo(155f,325f,141f,309f,142f,284f)
                cubicTo(143f,266f,155f,251f,171f,249f)
                cubicTo(173f,219f,192f,220f,209f,239f)
                cubicTo(229f,236f,243f,250f,259f,257f)
                cubicTo(305f,222f,332f,157f,399f,169f)
                cubicTo(515f,184f,587f,316f,607f,403f)
                cubicTo(690f,395f,722f,506f,631f,526f)
                lineTo(673f,565f); lineTo(653f,565f)
                cubicTo(651f,636f,534f,641f,528f,565f)
                lineTo(198f,565f)
                cubicTo(191f,639f,85f,635f,81f,565f)
                close()
            }
            clipPath(outline) { drawImage(art, dstOffset = IntOffset.Zero, dstSize = IntSize(736,981)) }
        }
    }
}

@Composable
internal fun HolidayShelf(close: () -> Unit) {
    val art = holidayArt(true)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (art == null) CircularProgressIndicator()
        else Image(art, "Selamat datang di Dhika App. Rak gambar, video, dan komik. Rayakan liburan dengan lebih seru dan menyenangkan!",
            Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        FilledTonalButton(close, Modifier.align(Alignment.TopEnd).padding(12.dp)) { Text("Tutup") }
    }
}
