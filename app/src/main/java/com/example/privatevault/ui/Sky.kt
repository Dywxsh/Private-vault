package com.example.privatevault.ui

import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    val day = !nightMode
    val assets = LocalContext.current.assets
    val art = if (!day) holidayArt(false) else produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            android.util.Base64InputStream(assets.open("santa_day.b64"), android.util.Base64.DEFAULT).use {
                val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                android.graphics.BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
            }
        }
    }.value
    // The mittens extend below the measured edge and sit above the PIN card.
    androidx.compose.foundation.Canvas(Modifier.width(174.dp).height(108.dp).zIndex(1f)) {
        if (art == null) return@Canvas
        if (day) {
            // Use the supplied image's card edge as the baseline, leaving both hands over the rim.
            val factor = size.width / 1536f
            withTransform({ translate(0f, size.height - 1198f * factor); scale(factor, factor, Offset.Zero) }) {
                val silhouette = Path().apply {
                    moveTo(98f,1198f)
                    cubicTo(130f,1100f,245f,1050f,321f,1072f)
                    cubicTo(208f,978f,287f,805f,357f,718f)
                    lineTo(288f,676f); lineTo(376f,637f); lineTo(349f,565f)
                    lineTo(451f,592f); lineTo(427f,511f); lineTo(519f,552f)
                    lineTo(559f,476f); lineTo(603f,500f)
                    cubicTo(707f,366f,802f,288f,1018f,400f)
                    cubicTo(1183f,480f,1213f,626f,1271f,846f)
                    cubicTo(1445f,807f,1492f,1060f,1325f,1087f)
                    cubicTo(1382f,1123f,1390f,1150f,1418f,1198f)
                    lineTo(1329f,1198f)
                    cubicTo(1302f,1380f,1099f,1378f,1096f,1198f)
                    lineTo(425f,1198f)
                    cubicTo(388f,1356f,219f,1324f,177f,1198f)
                    close()
                }
                clipPath(silhouette) { drawImage(art, dstOffset = IntOffset.Zero, dstSize = IntSize(1536,2048)) }
            }
            return@Canvas
        }
        val k = size.width / 1086f
        withTransform({ translate(0f, size.height - 847f * k); scale(k, k, Offset.Zero) }) {
            val outline = Path().apply {
                moveTo(69f,847f)
                cubicTo(87f,785f,147f,744f,197f,751f)
                cubicTo(172f,703f,191f,616f,232f,551f)
                lineTo(264f,507f)
                cubicTo(160f,461f,217f,390f,303f,414f)
                cubicTo(250f,325f,309f,332f,369f,373f)
                cubicTo(419f,269f,483f,220f,579f,240f)
                cubicTo(722f,267f,838f,436f,894f,600f)
                cubicTo(1011f,550f,1058f,723f,923f,764f)
                cubicTo(966f,779f,986f,813f,1004f,847f)
                lineTo(941f,847f)
                cubicTo(929f,937f,797f,957f,785f,847f)
                lineTo(301f,847f)
                cubicTo(282f,948f,142f,941f,118f,847f)
                close()
            }
            clipPath(outline) { drawImage(art, dstOffset = IntOffset.Zero, dstSize = IntSize(1086,1448)) }
        }
    }
}

@Composable
internal fun HolidayShelf(close: () -> Unit) {
    val art = holidayArt(true)
    val labels = listOf(tr("Gambar"), tr("Video"), tr("Komik")).map { it.uppercase(java.util.Locale.ROOT) }
    val title = tr("Selamat datang di Astra Vault")
    val wish = tr("Rayakan liburan dengan lebih seru dan menyenangkan!")
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (art == null) CircularProgressIndicator()
        else {
            val ratio = art.width.toFloat() / art.height
            val width = minOf(maxWidth, maxOf(320.dp, maxHeight * ratio))
            Box(Modifier.width(width).verticalScroll(rememberScrollState())) {
                Image(art, (labels + title + wish).joinToString(". "),
                    Modifier.fillMaxWidth().aspectRatio(ratio).drawWithContent {
                        drawContent()
                        val canvas = drawContext.canvas.nativeCanvas
                        val saved = canvas.save()
                        // The shelf artwork is 863 × 1823. Scale overlays with the image, including on tablets.
                        canvas.scale(size.width / 863f, size.height / 1823f)
                        try {
                            drawShelfCopy(canvas, labels, title, wish)
                        } finally {
                            canvas.restoreToCount(saved)
                        }
                    })
            }
        }
        FilledTonalButton(close, Modifier.align(Alignment.TopEnd).padding(12.dp)) { Text(tr("Tutup")) }
    }
}

private fun drawShelfCopy(canvas: android.graphics.Canvas, labels: List<String>, title: String, wish: String) {
    val center = 431.5f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
    }
    fun centered(text: String, y: Float, maxWidth: Float, fontSize: Float, face: android.graphics.Typeface) {
        paint.typeface = face
        paint.textSize = fontSize
        val measured = paint.measureText(text)
        if (measured > maxWidth) paint.textSize = fontSize * maxWidth / measured
        paint.color = 0xff492611.toInt()
        canvas.drawText(text, center, y - (paint.ascent() + paint.descent()) / 2, paint)
    }
    val bold = android.graphics.Typeface.DEFAULT_BOLD
    listOf(402f, 780f, 1183f).forEachIndexed { index, y ->
        paint.color = 0xff734221.toInt()
        canvas.drawRoundRect(center - 84, y - 17, center + 84, y + 18, 8f, 8f, paint)
        paint.shader = android.graphics.LinearGradient(0f, y - 16, 0f, y + 16,
            0xffffe6b8.toInt(), 0xffeabd84.toInt(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRoundRect(center - 82, y - 16, center + 82, y + 15, 7f, 7f, paint)
        paint.shader = null
        centered(labels[index], y - 1, 147f, 23f, bold)
    }
    // Two parchment panels preserve the divider and surrounding holiday ornaments.
    fun panel(left: Float, top: Float, bottom: Float) {
        paint.color = 0xffdfb888.toInt()
        canvas.drawRoundRect(left, top, 863f - left, bottom, 26f, 26f, paint)
        paint.color = 0xffffe9cb.toInt()
        canvas.drawRoundRect(left + 2, top + 2, 861f - left, bottom - 2, 24f, 24f, paint)
    }
    panel(92f, 1331f, 1417f)
    centered(title, 1374f, 632f, 52f, android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD))
    panel(171f, 1474f, 1573f)
    val split = wish.indices.filter { wish[it] == ' ' }.minByOrNull { kotlin.math.abs(it - wish.length / 2) }
    if (split == null || wish.length < 25) {
        centered(wish, 1523f, 485f, 31f, android.graphics.Typeface.DEFAULT)
    } else {
        centered(wish.take(split), 1503f, 486f, 31f, android.graphics.Typeface.DEFAULT)
        centered(wish.drop(split + 1), 1542f, 486f, 31f, android.graphics.Typeface.DEFAULT)
    }
}
