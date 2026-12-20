package com.example.privatevault.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.example.privatevault.R
import com.example.privatevault.BuildConfig
import androidx.compose.material.icons.filled.Language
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
    if (show) VaultDialog(close, title = { Text("Yang baru di ${BuildConfig.APP_BRAND}") },
        text = { Text(if (BuildConfig.IS_EXPERIMENTAL) "• Build eksperimental terpisah dari aplikasi rilis utama.\n• Pilih beberapa file lalu ganti nama secara berurutan.\n• Fitur berbagi Bluetooth, Quick Share, dan pembukaan file eksternal dinonaktifkan." else "• Cari file dengan tag yang bisa ditambahkan sekaligus.\n• Geser folder ke kiri di Lihat semua untuk mengedit atau menghapus.\n• Buka gambar dan CBZ dari galeri tanpa membuka brankas.\n• Pantau progres impor, ekspor, dan pemulihan.\n• Unduh dan verifikasi pembaruan langsung di aplikasi.") },
        confirmButton = { ConfirmButton("Mengerti", onClick = close) })
}

@Composable
internal fun SupportLinks() {
    var open by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun visit(address: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))); open = false }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, "Tidak ada aplikasi untuk membuka tautan.", 0).show()
        }
    }
    TextButton(onClick = { open = true }) { Text("Support me") }
    if (open) VaultDialog({ open = false }, title = { Text("Support me") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionRow(ImageVector.vectorResource(R.drawable.instagram_outline), "Instagram · @xiaowxsh") { visit("https://www.instagram.com/xiaowxsh/") }
            ActionRow(Icons.Default.Language, "Website Dhika App") { visit("https://dhikaapp.spiffychili128.chatgpt.site/#atas") }
        }
    }, confirmButton = { CancelButton("Tutup") { open = false } })
}
