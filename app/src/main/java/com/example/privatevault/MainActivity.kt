package com.example.privatevault

import android.os.Bundle
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import com.example.privatevault.data.*
import com.example.privatevault.ui.*
import java.io.File

sealed interface Screen {
    data object Home : Screen; data object Settings : Screen; data object Fav : Screen; data object Trash : Screen; data object RootFiles : Screen
    data class Folder(val dir: File) : Screen
    data object Search : Screen
    data class View(val files: List<VaultFile>, val index: Int, val back: Screen) : Screen
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLanguage(this)
        // Blokir screenshot & thumbnail di recent apps
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        allowCapture = getSharedPreferences("appearance", 0).getBoolean("allowCapture", false)
        val repo = VaultRepository(applicationContext); val pm = PinManager(this)
        repo.clearCache(keepTransfers = Ops.running) // bersihkan sisa file sementara
        nightMode = getSharedPreferences("appearance", 0).getBoolean("dark", false)
        setContent {
            VaultTheme {
                var chooseLanguage by remember {
                    mutableStateOf(!pm.hasPin && !getSharedPreferences("appearance", 0).contains("language"))
                }
                if (chooseLanguage) {
                    LanguagePicker { chooseLanguage = false }
                    return@VaultTheme
                }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT <= 28 &&
                        checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 1001)
                    }
                }
                var locked by remember { mutableStateOf(true) }
                val canCapture = !locked && allowCapture
                SideEffect {
                    if (canCapture) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                var availableUpdate by remember { mutableStateOf<AppUpdate?>(null) }
                var checkFailed by remember { mutableStateOf(false) }
                var checkingUpdates by remember { mutableStateOf(false) }
                val updateScope = rememberCoroutineScope()
                val playInstall = remember { installedByPlay(this@MainActivity) }
                var playRequest by remember { mutableIntStateOf(0) }
                val checkUpdatesManually: () -> Unit = {
                    if (playInstall) playRequest++ else if (!checkingUpdates) {
                        checkingUpdates = true
                        updateScope.launch {
                            val result = runCatching { AppUpdater.check(this@MainActivity) }
                            checkingUpdates = false
                            result.onSuccess { update ->
                                if (update != null) availableUpdate = update
                                else Toast.makeText(this@MainActivity, tr("Aplikasi sudah menggunakan versi terbaru."), Toast.LENGTH_LONG).show()
                            }.onFailure {
                                checkFailed = true
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    if (!playInstall) availableUpdate = runCatching { AppUpdater.check(this@MainActivity) }.getOrNull()
                }
                var screen by remember { mutableStateOf<Screen>(Screen.Home) }
                var revision by remember { mutableIntStateOf(0) }
                val version = revision + Ops.completed
                var folderScrollIndex by remember { mutableIntStateOf(0) }
                var folderScrollOffset by remember { mutableIntStateOf(0) }
                var rootScrollIndex by remember { mutableIntStateOf(0) }
                var rootScrollOffset by remember { mutableIntStateOf(0) }
                var favScrollIndex by remember { mutableIntStateOf(0) }
                var favScrollOffset by remember { mutableIntStateOf(0) }
                val changed: () -> Unit = { revision++; Unit }
                val searchState = remember { SearchState() }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { repo.migrateThumbnails() } }
                    changed()
                }
                // Kunci otomatis saat aplikasi ditutup / ke background
                var stopAt by remember { mutableLongStateOf(0L) }
                val owner = LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val o = LifecycleEventObserver { _, e ->
                        if (e == Lifecycle.Event.ON_STOP) stopAt = System.currentTimeMillis()
                        if (e == Lifecycle.Event.ON_START) {
                            // Kembali dari pemilih file bukan alasan untuk mengunci (jika tidak, impor ikut batal).
                            val external = ExternalFlow.active; ExternalFlow.active = false
                            if (!external && stopAt > 0 && System.currentTimeMillis() - stopAt >= pm.autoLockMs) {
                                locked = true; screen = Screen.Home; searchState.reset(); repo.clearCache(keepTransfers = Ops.running); CbzCache.clear()
                            }
                            stopAt = 0L
                        }
                    }
                    owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
                }
                androidx.activity.compose.BackHandler(enabled = !locked && screen != Screen.Home) {
                    screen = when (val current = screen) {
                        is Screen.View -> current.back
                        else -> { if (current == Screen.Search) searchState.reset(); Screen.Home }
                    }
                }
                var clipboard by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
                var intro by androidx.compose.runtime.saveable.rememberSaveable {
                    mutableStateOf(android.animation.ValueAnimator.areAnimatorsEnabled())
                }
                if (locked && intro) {
                    val rise = remember { androidx.compose.animation.core.Animatable(0f) }
                    LaunchedEffect(Unit) {
                        rise.animateTo(1f, androidx.compose.animation.core.tween(
                            durationMillis = 1450, easing = androidx.compose.animation.core.LinearEasing))
                        kotlinx.coroutines.delay(150)
                        intro = false
                    }
                    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.size(134.dp, 12.dp).offset(y = 68.dp)) {
                            val lift = kotlin.math.sin(rise.value * 3.141593f)
                            drawOval(androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(Color.Black.copy(alpha = .24f - .12f * lift), Color.Transparent),
                                radius = size.width / 2f))
                        }
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(R.drawable.vault_mark), "Astra Vault",
                            Modifier.size(142.dp).graphicsLayer {
                                // Reference: low profile, rise, edge-on turn, settle front-facing.
                                val t = rise.value
                                fun phase(from: Float, to: Float): Float {
                                    val f = ((t - from) / (to - from)).coerceIn(0f, 1f)
                                    return f * f * (3f - 2f * f)
                                }
                                val up = phase(.13f, .62f)
                                val turn = phase(.37f, .91f)
                                cameraDistance = 22f * density
                                rotationX = -65f * (1f - up)
                                rotationY = 180f * turn
                                translationY = (27f * (1f - up) - 10f * kotlin.math.sin(turn * 3.141593f)) * density
                            })
                    }
                } else if (locked) {
                    LockScreen(pm) { locked = false }
                } else {
                    val catalog = remember(repo, version) { VaultCatalog() }
                    val homeScroll = androidx.compose.foundation.lazy.rememberLazyListState()
                    val stripScroll = androidx.compose.foundation.lazy.rememberLazyListState()
                    val directoryScroll = androidx.compose.foundation.lazy.rememberLazyListState()
                    var directoryOpen by remember { mutableStateOf(false) }
                    var requestImport by remember { mutableStateOf(false) }
                    val rootTab = screen == Screen.Home || screen == Screen.RootFiles || screen == Screen.Fav || screen == Screen.Settings
                    val frost = if (rootTab) rememberDockFrost() else null
                    val progressGlass = rememberDockFrost()
                    Scaffold(
                        modifier = progressGlass.source,
                        containerColor = Bg,
                        bottomBar = {
                            if (frost != null) VaultNavigation(frost, screen, { requestImport = false; screen = it }) {
                                requestImport = true
                            }
                        }
                    ) { outerPadding ->
                        // Keep the dock over the scrolling viewport. Only the last item needs clearance.
                        val viewport = if (rootTab) Modifier.padding(top = outerPadding.calculateTopPadding())
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        else Modifier.padding(outerPadding)
                        Box(Modifier.fillMaxSize().then(frost?.source ?: Modifier).then(viewport).skyBackdrop()) {
                            when (val s = screen) {
                                Screen.Home -> HomeScreen(repo, version,
                                    { TabMemory.set(it.absolutePath, null); screen = Screen.Folder(it) },
                                    { file, files -> screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Home) },
                                    { screen = Screen.Fav }, { screen = Screen.Settings }, { screen = Screen.Trash }, { screen = Screen.RootFiles }, changed,
                                    showBottomNav = false,
                                    catalog = catalog, listState = homeScroll, stripScroll = stripScroll, directoryScroll = directoryScroll,
                                    directoryOpen = directoryOpen, setDirectoryOpen = { directoryOpen = it }, requestImport = requestImport, onImportHandled = { requestImport = false },
                                    onOpenSearch = { searchState.reset(); screen = Screen.Search })
                                Screen.Settings -> SettingsScreen(pm, repo, changed, { screen = Screen.Home }, checkUpdatesManually, checkingUpdates)
                                Screen.Trash -> TrashScreen(repo, { screen = Screen.Home }, changed)
                                Screen.RootFiles -> FolderScreen(repo, null, version, { screen = Screen.Home },
                                    { file, files, index, offset ->
                                        rootScrollIndex = index; rootScrollOffset = offset
                                        screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.RootFiles)
                                    },
                                    changed, rootScrollIndex, rootScrollOffset, rootFiles = true, requestImport = requestImport, onImportHandled = { requestImport = false }, onHome = { screen = Screen.Home }, onRootFiles = { screen = Screen.RootFiles },
                                    onFav = { screen = Screen.Fav }, onSettings = { screen = Screen.Settings },
                                    catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                Screen.Fav -> FolderScreen(repo, null, version, { screen = Screen.Home },
                                    { file, files, index, offset ->
                                        favScrollIndex = index; favScrollOffset = offset
                                        screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Fav)
                                    },
                                    changed, favScrollIndex, favScrollOffset, onHome = { screen = Screen.Home }, onRootFiles = { screen = Screen.RootFiles },
                                    onFav = { screen = Screen.Fav }, onSettings = { screen = Screen.Settings },
                                    catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                is Screen.Folder -> FolderScreen(repo, s.dir, version, { screen = Screen.Home },
                                    { file, files, index, offset ->
                                        folderScrollIndex = index; folderScrollOffset = offset
                                        screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), s)
                                    }, changed, folderScrollIndex, folderScrollOffset,
                                    catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                Screen.Search -> SearchScreen(searchState, repo, version, { searchState.reset(); screen = Screen.Home }, changed, { TabMemory.set(it.absolutePath, null); screen = Screen.Folder(it) }) { file, files ->
                                    screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Search)
                                }
                                is Screen.View -> ViewerScreen(repo, s.files, s.index, { screen = s.back }, changed,
                                    onPageChanged = { if (s.back == Screen.Search) searchState.lastViewedPath = it.file.absolutePath })
                            }
                        }
                    }
                    if (playInstall) PlayUpdates(this@MainActivity, playRequest)
                    if (!Ops.running && availableUpdate == null && screen == Screen.Home) FeatureNotes()
                    CompositionLocalProvider(LocalProgressGlass provides progressGlass) { OpsHost() } // dialog progres/hasil backup & pemulihan
                    if (!Ops.running && (availableUpdate != null || checkFailed)) UpdatePrompt(this@MainActivity, availableUpdate) {
                        availableUpdate = null
                        checkFailed = false
                    }
                }
            }
        }
    }
}

// No repository, PIN manager, navigation into the vault or persistent URI grant.
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
class ExternalViewerActivity : androidx.activity.ComponentActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLanguage(this)
        nightMode = getSharedPreferences("appearance", 0).getBoolean("dark", false)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        // Only external documents may be captured. The vault window stays secure.
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        val sources = runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                else -> emptyList()
            }.take(100).filter {
                it.scheme == "content" && !it.authority.isNullOrBlank() &&
                    it.authority!!.substringAfterLast('@') != "$packageName.updates"
            }
        }.getOrDefault(emptyList())
        if (sources.isEmpty()) { finish(); return }
        setContent {
            VaultTheme {
                val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
                val pager = androidx.compose.foundation.pager.rememberPagerState { sources.size }
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.pager.HorizontalPager(pager,
                        Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(insets)) { index ->
                        var controls by remember { mutableStateOf(true) }
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Preview(sources[index], pager.currentPage == index, controls) { controls = it }
                        }
                    }
                    OpsHost(PreviewOps)
                }
            }
        }
    }

    private class PreviewError(message: String) : Exception(message)
    private data class Document(val file: File, val animation: Drawable? = null, val name: String = file.name)

    // RIFF size occupies bytes 4..7. The provider's name and MIME can be generic.
    private fun isAnimatedWebP(file: File): Boolean = file.inputStream().use {
        val header = ByteArray(21)
        if (it.read(header) != header.size) return false
        String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(header, 8, 8, Charsets.US_ASCII) == "WEBPVP8X" &&
            (header[20].toInt() and 0x02) != 0
    }

    private fun checkDimensions(width: Int, height: Int) {
        if (width <= 0 || height <= 0) throw PreviewError(tr("Dimensi gambar tidak terbaca."))
        if (width.toLong() * height > 100_000_000L)
            throw PreviewError(tr("Resolusi gambar melebihi 100 megapiksel."))
    }

    @androidx.annotation.RequiresApi(28)
    private fun webP(file: File): Document {
        // Do not gate animated WebP on a still-bitmap bounds probe.
        val drawable = try {
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                if (info.mimeType != "image/webp") throw PreviewError(tr("Format WebP tidak valid."))
                val size = info.size
                checkDimensions(size.width, size.height)
                val edge = maxOf(size.width, size.height)
                if (edge > 2048) decoder.setTargetSampleSize((edge + 2047) / 2048)
            }
        } catch (e: java.io.IOException) {
            throw PreviewError(tr("WebP tidak dapat didekode. Coba unduh ulang file asli."))
        }
        if (drawable !is AnimatedImageDrawable)
            throw PreviewError(tr("Perangkat tidak dapat memutar animasi WebP ini."))
        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        return Document(file, drawable)
    }

    @Composable
    private fun Preview(uri: Uri, active: Boolean, controls: Boolean, showControls: (Boolean) -> Unit) {
        var ready by remember(uri) { mutableStateOf<Document?>(null) }
        var error by remember(uri) { mutableStateOf<String?>(null) }
        val prefs = remember { getSharedPreferences("appearance", 0) }
        var vertical by remember { mutableStateOf(prefs.getBoolean("externalVertical", true)) }
        var video by remember(uri) { mutableStateOf(false) }
        var label by remember(uri) { mutableStateOf("") }
        LaunchedEffect(uri) {
            var temp: File? = null
            try {
                ready = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val name = runCatching {
                        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull()?.substringAfterLast('/')?.take(256)
                    val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
                    if (mime?.startsWith("video/") == true ||
                        (name != null && VaultFile(File(name)).type == MediaType.VIDEO) ||
                        intent.type?.startsWith("video/") == true) {
                        label = name ?: tr("Video")
                        video = true
                        return@withContext null
                    }
                    val dir = File(cacheDir, "preview").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.delete() }
                    val input = requireNotNull(contentResolver.openInputStream(uri)).buffered()
                    input.use {
                        input.mark(8)
                        val header = ByteArray(5)
                        java.io.DataInputStream(input).readFully(header)
                        input.reset()
                        val magic = String(header, Charsets.US_ASCII)
                        val ext = when {
                            magic.startsWith("PK") -> "cbz"
                            magic.startsWith("Rar!") -> "cbr"
                            magic == "%PDF-" -> "pdf"
                            else -> "img"
                        }
                        val comic = ext != "img"
                        label = name ?: if (comic) "Dokumen.$ext" else tr("Foto")
                        val file = File.createTempFile("preview", ".$ext", dir)
                        temp = file
                        file.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            var bytes = 0L
                            while (true) {
                                kotlinx.coroutines.yield()
                                val n = input.read(buffer)
                                if (n < 0) break
                                bytes += n
                                if (bytes > (if (comic) 536870912L else 67108864L))
                                    throw PreviewError(if (comic) tr("Dokumen melebihi 512 MiB.") else tr("Gambar melebihi 64 MiB."))
                                out.write(buffer, 0, n)
                            }
                        }
                        if (file.length() == 0L) throw PreviewError(tr("File kosong. Coba unduh ulang."))
                        if (!comic && isAnimatedWebP(file)) {
                            if (Build.VERSION.SDK_INT < 28)
                                throw PreviewError(tr("Pemutar WebP animasi memerlukan Android 9 atau lebih baru."))
                            return@withContext webP(file)
                        }
                        if (ext == "cbz") java.util.zip.ZipFile(file).use { zip ->
                            require(zip.size() in 1..4000)
                            var total = 0L
                            for (entry in zip.entries()) {
                                require(entry.size in 0..67108864L)
                                total += entry.size
                                require(total <= 1073741824L)
                            }
                            if (ComicPages.pages(zip).isEmpty()) throw PreviewError(tr("Arsip tidak berisi halaman gambar."))
                        } else if (!comic) {
                            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                            if (bounds.outMimeType !in listOf("image/jpeg", "image/png", "image/gif", "image/webp"))
                                throw PreviewError(tr("Format gambar tidak dikenali atau file rusak."))
                            checkDimensions(bounds.outWidth, bounds.outHeight)
                        }
                        Document(file, name = label)
                    }
                }
                kotlinx.coroutines.awaitCancellation()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: PreviewError) { error = e.message }
            catch (_: SecurityException) { error = tr("Izin baca ditolak. Bagikan ulang dari aplikasi asal.") }
            catch (_: java.io.FileNotFoundException) { error = tr("File tidak tersedia. Simpan di perangkat lalu buka lagi.") }
            catch (_: java.util.zip.ZipException) { error = tr("Arsip CBZ tidak dapat dibaca.") }
            catch (_: java.io.IOException) { error = tr("Gagal membaca atau menyalin file. Periksa ruang penyimpanan.") }
            catch (_: Exception) { error = tr("File tidak didukung atau isi arsip tidak valid.") }
            finally { temp?.delete() }
        }
        val file = ready?.file
        when {
            error != null -> Text(error.orEmpty(), Modifier.padding(24.dp), color = Color.White)
            video -> {
                val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE
                VideoPlayer(uri, "external:$uri", active, controls, showControls, landscape) {
                    requestedOrientation = if (landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
            file == null -> CircularProgressIndicator()
            file.extension in setOf("cbz", "cbr", "pdf") -> CbzReader(file, null, null, vertical, {
                vertical = it
                prefs.edit().putBoolean("externalVertical", it).apply()
            }, displayName = ready?.name ?: "Komik.cbz", fullscreen = true, onInteraction = { showControls(false) }, controlsVisible = controls, onToggleControls = { showControls(!controls) })
            else -> ZoomImage(file, animation = ready?.animation,
                onInteraction = { showControls(false) }, onTap = { showControls(!controls) })
        }
        Box(Modifier.fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.TopStart),
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val shape = androidx.compose.foundation.shape.CircleShape
                    IconButton(onClick = { finish() }, modifier = Modifier.background(Color(0xCC101827), shape)) {
                        Icon(Icons.Default.ArrowBack, tr("Kembali"), tint = Color.White)
                    }
                    if (label.isNotBlank()) Text(label,
                        Modifier.padding(start = 10.dp).weight(1f, fill = false)
                            .background(Color(0xCC101827), shape).padding(horizontal = 16.dp, vertical = 11.dp),
                        color = Color.White, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}
