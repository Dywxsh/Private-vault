package com.example.privatevault

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.privatevault.ui.VaultDialog
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

data class AppUpdate(val versionName: String, val code: Long, val notes: String, val size: Long) {
    val url get() = "https://github.com/ardhikarijal-source/Private-vault/releases/download/v$versionName/PrivateVault-v$versionName-code$code.apk"
}

object AppUpdater {
    private const val REPO = "ardhikarijal-source/Private-vault"
    private const val CERT = "17a80e2b72166b634069c48e7938cd72040c6a0f964eb803695e864d52eaf745"
    private fun <T> request(url: String, read: (HttpsURLConnection) -> T): T {
        val http = URL(url).openConnection() as HttpsURLConnection
        try {
            http.connectTimeout = 15000
            http.readTimeout = 30000
            http.setRequestProperty("User-Agent", "${BuildConfig.APP_BRAND}-Android")
            http.useCaches = false
            require(http.responseCode == 200 && http.url.protocol == "https")
            return read(http)
        } finally { http.disconnect() }
    }

    private fun text(url: String) = request(url) { it.inputStream.bufferedReader().use { input -> input.readText() } }

    suspend fun check(context: Context): AppUpdate? = withContext(Dispatchers.IO) {
        if (BuildConfig.IS_EXPERIMENTAL) return@withContext null
        val release = try {
            val json = JSONObject(text("https://api.github.com/repos/$REPO/releases/latest"))
            val version = json.getString("tag_name").removePrefix("v")
            require(Regex("""\d+\.\d+\.\d+""").matches(version))
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.first {
                it.getString("name").matches(Regex("""PrivateVault-v${Regex.escape(version)}-code(\d+)\.apk"""))
            }
            val code = apk.getString("name").substringAfterLast("-code").substringBefore(".").toLong()
            AppUpdate(version, code, json.optString("body").take(3500), apk.getLong("size"))
        } catch (e: Exception) {
            val page = "https://github.com/$REPO/releases"
            val tag = request("$page/latest") { it.url.path.substringAfterLast('/') }
            require(tag.matches(Regex("""v\d+\.\d+\.\d+""")))
            val assets = text("$page/expanded_assets/$tag")
            val code = Regex("""PrivateVault-${Regex.escape(tag)}-code(\d+)\.apk""" ).find(assets)!!.groupValues[1].toLong()
            AppUpdate(tag.drop(1), code, "", 0L)
        }
        release.takeIf { it.code > androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)) }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Suppress("DEPRECATION")
    suspend fun download(ctx: Context, update: AppUpdate, report: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        check(!BuildConfig.IS_EXPERIMENTAL) { "Pembaruan tidak tersedia pada build eksperimental." }
        val expected = text(update.url + ".sha256").trim().takeWhile { !it.isWhitespace() }
        require(expected.matches(Regex("[a-fA-F0-9]{64}")))
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val file = File.createTempFile("release", ".apk", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            request(update.url) { http ->
                val total = update.size.takeIf { it > 0 } ?: http.contentLengthLong
                require(total in 1..536870912L)
                var count = 0L
                http.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            count += n
                            require(count <= total)
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            report(count, total)
                        }
                    }
                }
                require(count == total && digest.digest().hex().equals(expected, true))
            }
            val info = requireNotNull(ctx.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES))
            require(info.packageName == ctx.packageName && androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info) == update.code)
            val signer = requireNotNull(info.signatures).single()
            require(digest.digest(signer.toByteArray()).hex() == CERT)
            file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
}

@Composable
fun UpdatePrompt(ctx: Context, release: AppUpdate?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0L to 0L) }
    var verified by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    fun open(intent: Intent) {
        try { ctx.startActivity(intent) } catch (_: Exception) { error = "Tidak dapat membuka tindakan ini." }
    }
    VaultDialog(onDismissRequest = close, title = { Text(release?.let { "${BuildConfig.APP_BRAND} v${it.versionName}" } ?: "Gagal memeriksa versi") },
        text = {
            Column(Modifier.heightIn(max = 290.dp).verticalScroll(rememberScrollState())) {
                Text(release?.notes?.ifBlank { "Catatan rilis tersedia di situs Dhika App." } ?: "Periksa koneksi atau buka situs resmi.")
                val (done, total) = progress
                if (total > 0) {
                    LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    Text("%d%% · %.1f / %.1f MB".format(done * 100 / total, done / 1e6, total / 1e6))
                } else if (busy) CircularProgressIndicator()
                if (verified != null) Text("SHA-256 dan tanda tangan terverifikasi.")
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://dhikaapp.spiffychili128.chatgpt.site/#instalasi"))) }) { Text("Situs Dhika App") }
            }
        }, dismissButton = { TextButton(onClick = close) { Text(if (busy) "Batalkan" else "Tutup") } },
        confirmButton = {
            if (release != null) Button(enabled = !busy, onClick = {
                val file = verified
                error = ""
                if (file == null || !file.exists()) {
                    busy = true
                    progress = 0L to 0L
                    scope.launch {
                        try {
                            verified = AppUpdater.download(ctx, release) { done, total -> progress = done to total }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = "Unduhan atau verifikasi gagal. Coba lagi." }
                        finally { busy = false }
                    }
                } else if (!ctx.packageManager.canRequestPackageInstalls()) {
                    error = "Izinkan instalasi, lalu ketuk Instal sekarang lagi."
                    open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                } else {
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", file)
                    open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }) { Text(if (verified != null) "Instal sekarang" else "Unduh APK") }
        })
}
