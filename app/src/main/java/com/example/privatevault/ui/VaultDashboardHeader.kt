package com.example.privatevault.ui

import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.time.LocalDateTime
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged

@Composable
internal fun VaultDashboardHeader(
    count: Int, folders: Int, ready: Boolean, search: () -> Unit, favorites: () -> Unit,
    background: CardBackground?, onAspect: (Float) -> Unit, onEditBackground: () -> Unit
) {
    val ink = if (nightMode) Color(0xFFE4F5FF) else Color(0xFF15374D)
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("appearance", 0)
    var tone by remember { mutableIntStateOf(prefs.getInt("cardInk", 0)) }
    val cardInk = when (tone) { 1 -> Color.White; 2 -> Color(0xFF102031); else -> ink }
    var palette by remember { mutableStateOf(false) }
    val searchGlass = rememberDockFrost(blurDp = 4)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth().onSizeChanged {
                if (it.height > 0) onAspect(it.width.toFloat() / it.height)
            }.clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 10.dp)).snowTrim()
                .background(Brush.linearGradient(if (nightMode) listOf(Card2, Card, Bg) else listOf(Color(0xFFD3EEFE), Color(0xFFE4F5FF), Color(0xFFF7FCFF))))
        ) {
            if (background != null) {
                CardPhoto(background, Modifier.matchParentSize().then(searchGlass.source))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x18FFFFFF), Color(0x440A2638)))))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Brankas saya"), Modifier.weight(1f), color = cardInk, fontSize = 27.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold)
                    FilledTonalIconButton(onClick = onEditBackground, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Default.Edit, tr("Ubah foto latar Brankas saya"), tint = ink)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (ready) "$count ${tr("file")}  ·  $folders ${tr("folder")}" else tr("Memuat koleksi…"), color = cardInk, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Box {
                        FilledTonalIconButton({ palette = true }, Modifier.size(42.dp)) { Icon(Icons.Default.Palette, tr("Warna teks kartu")) }
                        GlassActions(palette, { palette = false }) {
                            listOf(tr("Ikuti tema"), tr("Putih"), tr("Biru gelap")).forEachIndexed { i, label ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    tone = i
                                    prefs.edit().putInt("cardInk", i).apply()
                                    palette = false
                                }, trailingIcon = { if (tone == i) Icon(Icons.Default.Check, null) })
                            }
                        }
                    }
                }
                Surface(onClick = search, modifier = Modifier.then(searchGlass.bounds).dockGlass(), color = Color.Transparent, shape = CircleShape) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, null, tint = ink)
                        Spacer(Modifier.width(10.dp))
                        Text(tr("Cari file atau tag"), color = ink, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Line.copy(.7f), RoundedCornerShape(16.dp))) {
            Surface(onClick = favorites, shape = RoundedCornerShape(16.dp), color = Card2.copy(.78f)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Favorite, null, tint = Color(0xFF0075AF))
                    Text(tr("Favorit"), color = ink, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
internal fun HomeGreeting(onTrash: () -> Unit) {
    val greeting by produceState(currentGreeting()) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = currentGreeting()
        }
    }
    Column {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val wire = androidx.compose.ui.graphics.Path()
            fun drop(x: Float) = 2.dp.toPx() + 8.dp.toPx() * kotlin.math.sin(x * Math.PI).toFloat()
            wire.moveTo(0f, drop(0f))
            for (i in 1..40) wire.lineTo(size.width * i / 40f, drop(i / 40f))
            drawPath(wire, Color(0xFF507666), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            val colors = listOf(Color(0xFFFFC75C), Color(0xFFE46060), Color(0xFF34BE9A))
            repeat(11) { i ->
                val x = (i + 0.5f) / 11
                val point = androidx.compose.ui.geometry.Offset(size.width * x, drop(x) + 2.dp.toPx())
                val light = colors[i % colors.size]
                drawCircle(Brush.radialGradient(listOf(light.copy(.48f), Color.Transparent), point, 7.dp.toPx()), 7.dp.toPx(), point)
                drawCircle(light, 2.6.dp.toPx(), point)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(tr(greeting), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            FilledTonalIconButton(onClick = onTrash) { Icon(Icons.Default.DeleteOutline, tr("Sampah")) }
        }
    }
}

internal fun currentGreeting(now: LocalDateTime = LocalDateTime.now()): String {
    if (now.monthValue == 12) {
        if (now.dayOfMonth == 25) return "Selamat Hari Natal"
        if (now.dayOfMonth == 30) return "Selamat Tahun Baru"
    }
    return when (now.hour) {
        in 4..10 -> "Selamat pagi"
        in 11..14 -> "Selamat siang"
        in 15..17 -> "Selamat sore"
        else -> "Selamat malam"
    }
}
