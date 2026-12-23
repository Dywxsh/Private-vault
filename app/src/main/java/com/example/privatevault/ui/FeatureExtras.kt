package com.example.privatevault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun FeatureNotes() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("appearance", 0) }
    val versionName = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown" }
    val key = remember(versionName) { "feature-notes-$versionName" }
    var show by remember { mutableStateOf(!prefs.getBoolean(key, false)) }
    val close = { prefs.edit().putBoolean(key, true).apply(); show = false }
    if (show) VaultDialog(close, title = { Text(tr("Yang baru di Astra Vault")) },
        text = { Text(tr("• Cari file dengan tag yang bisa ditambahkan sekaligus.\n• Geser folder ke kanan di Lihat semua untuk mengedit atau menghapus.\n• Buka gambar, video, komik, dan PDF dari galeri tanpa membuka brankas.\n• Pantau progres impor, ekspor, dan pemulihan.\n• Unduh dan verifikasi pembaruan langsung di aplikasi.")) },
        confirmButton = { ConfirmButton(tr("Mengerti"), onClick = close) })
}

@Composable
internal fun SupportLinks() {
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun visit(address: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))); open = false }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, tr("Tidak ada aplikasi untuk membuka tautan."), 0).show()
        }
    }
    Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
        Icon(Icons.Default.VolunteerActivism, null)
        Spacer(Modifier.width(12.dp))
        Text(tr("Dukung Astra Vault"), Modifier.weight(1f))
        Icon(Icons.Default.ChevronRight, null)
    }
    if (open) VaultDialog({ open = false }, title = { Text(tr("Dukungan")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Bantu pengembangan fitur baru atau bagikan masukanmu."), color = Muted)
            ActionRow(Icons.Default.Favorite, tr("Traktir lewat SociaBuzz")) { visit("https://sociabuzz.com/dywxsh") }
            ActionRow(Icons.Default.Feedback, tr("Saran dan laporan masalah")) { visit("https://github.com/Dywxsh/Private-vault/issues") }
            ActionRow(Icons.Default.Language, tr("Situs resmi Astra Vault")) { visit("https://astravault.spiffychili128.chatgpt.site/#atas") }
        }
    }, confirmButton = { CancelButton(tr("Tutup")) { open = false } })
}
