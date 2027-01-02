package com.example.privatevault

import android.os.Bundle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        FailureReport.install(applicationContext)
        loadLanguage(this)
        // Blokir screenshot & thumbnail di recent apps
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        allowCapture = getSharedPreferences("appearance", 0).getBoolean("allowCapture", false)
        val repo = VaultRepository(applicationContext); val pm = PinManager(this)
        repo.clearCache()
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
                var clipboard by remember { mutableStateOf<List<VaultFile>>(emptyList()) }
                var ready by remember { mutableStateOf(false) }
                var failed by remember { mutableStateOf(false) }
                var retry by remember { mutableIntStateOf(0) }
                val documents = rememberVaultDocuments(locked || !ready)
                LaunchedEffect(locked, retry) {
                    if (!locked && !ready) {
                        failed = false
                        try {
                            withContext(Dispatchers.IO) { repo.prepareMetadata() }
                            ready = true
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        }
                    }
                }
                LaunchedEffect(ready, locked) {
                    if (ready && !locked) {
                        withContext(Dispatchers.IO) { runCatching { repo.migrateThumbnails() } }
                        changed()
                    }
                }
                val owner = LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val timer = SessionTimeout()
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    fun now() = android.os.SystemClock.elapsedRealtime()
                    fun lock() {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        locked = true
                        screen = Screen.Home
                        searchState.reset()
                        clipboard = emptyList()
                        repo.clearCache()
                        CbzCache.clear()
                    }
                    val expire = Runnable { if (timer.elapsed(now(), pm.autoLockMs)) lock() }
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_STOP -> {
                                timer.stop(now())
                                handler.removeCallbacks(expire)
                                if (pm.autoLockMs <= 0L) lock() else handler.postDelayed(expire, pm.autoLockMs)
                            }
                            Lifecycle.Event.ON_START -> {
                                handler.removeCallbacks(expire)
                                if (timer.start(now(), pm.autoLockMs)) lock()
                            }
                            else -> Unit
                        }
                    }
                    owner.lifecycle.addObserver(observer)
                    onDispose {
                        owner.lifecycle.removeObserver(observer)
                        handler.removeCallbacks(expire)
                    }
                }
                androidx.activity.compose.BackHandler(enabled = !locked && screen != Screen.Home) {
                    screen = when (val current = screen) {
                        is Screen.View -> current.back
                        else -> { if (current == Screen.Search) searchState.reset(); Screen.Home }
                    }
                }
                var intro by androidx.compose.runtime.saveable.rememberSaveable {
                    mutableStateOf(android.animation.ValueAnimator.areAnimatorsEnabled())
                }
                if (locked) {
                    if (intro) {
                        val scale = remember { androidx.compose.animation.core.Animatable(.60f) }
                        val fade = remember { androidx.compose.animation.core.Animatable(1f) }
                        LaunchedEffect(Unit) {
                            scale.animateTo(.86f, androidx.compose.animation.core.tween(540))
                            launch { scale.animateTo(1f, androidx.compose.animation.core.tween(300)) }
                            fade.animateTo(0f, androidx.compose.animation.core.tween(300))
                            intro = false
                        }
                        Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                            if (fade.value < 1f) {
                                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fade.value }) {
                                    LockScreen(pm, interactive = false) {}
                                }
                            }
                            // Draw the full vector at its final size. Never enlarge a raster frame.
                            androidx.compose.foundation.Image(
                                androidx.compose.ui.res.painterResource(R.drawable.vault_mark), null,
                                Modifier.size(178.dp).graphicsLayer {
                                    scaleX = scale.value
                                    scaleY = scale.value
                                    alpha = fade.value
                                })
                        }
                    } else LockScreen(pm) {
                        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) locked = false
                    }
                } else if (!ready) {
                    Box(Modifier.fillMaxSize().background(Bg).padding(24.dp), contentAlignment = Alignment.Center) {
                        if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr("Metadata belum dapat dibuka. Periksa ruang penyimpanan lalu coba lagi."))
                            Button(onClick = { retry++ }) { Text(tr("Coba lagi")) }
                        } else CircularProgressIndicator()
                    }
                } else CompositionLocalProvider(LocalDocuments provides documents) {
                    PendingReport()
                    val catalog = remember(repo, version) { VaultCatalog() }
                    val gridSearch = remember((screen as? Screen.View)?.back ?: screen) { FolderQuery() }
                    val comicShelf = remember { ComicShelf() }
                    DisposableEffect(comicShelf) { onDispose { comicShelf.close() } }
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
                                    queryState = gridSearch, catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                Screen.Fav -> FolderScreen(repo, null, version, { screen = Screen.Home },
                                    { file, files, index, offset ->
                                        favScrollIndex = index; favScrollOffset = offset
                                        screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Fav)
                                    },
                                    changed, favScrollIndex, favScrollOffset, onHome = { screen = Screen.Home }, onRootFiles = { screen = Screen.RootFiles },
                                    onFav = { screen = Screen.Fav }, onSettings = { screen = Screen.Settings },
                                    queryState = gridSearch, catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                is Screen.Folder -> FolderScreen(repo, s.dir, version, { screen = Screen.Home },
                                    { file, files, index, offset ->
                                        folderScrollIndex = index; folderScrollOffset = offset
                                        screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), s)
                                    }, changed, folderScrollIndex, folderScrollOffset,
                                    queryState = gridSearch, catalog = catalog, clipboard = clipboard, onClipboardChange = { clipboard = it }, showBottomNav = false)
                                Screen.Search -> SearchScreen(searchState, repo, version, { searchState.reset(); screen = Screen.Home }, changed, { TabMemory.set(it.absolutePath, null); screen = Screen.Folder(it) }) { file, files ->
                                    screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Search)
                                }
                                is Screen.View -> ViewerScreen(comicShelf, repo, s.files, s.index, { screen = s.back }, changed,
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
        FailureReport.install(applicationContext)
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
                var hd by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.pager.HorizontalPager(pager,
                        Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(insets),
                        beyondViewportPageCount = if (intent.type?.startsWith("image/") == true) 1 else 0) { index ->
                        var controls by remember { mutableStateOf(true) }
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            CompositionLocalProvider(LocalHd provides (hd && index == pager.settledPage)) {
                                Preview(sources[index], isVideoPageReady(index, pager.currentPage, pager.settledPage), controls) { controls = it }
                            }
                            if (controls) HdToggle(hd, Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 66.dp)) { hd = it }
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
                VideoPlayer(uri, "external:$uri", active, controls, showControls, landscape, onToggleOrientation = {
                    requestedOrientation = if (landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                })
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

// Only the newest sanitized stack is retained, outside Android backup.
private object FailureReport {
    private var installed = false
    private fun file(ctx: android.content.Context) = java.io.File(ctx.noBackupFilesDir,"last-failure.json")
    @Synchronized fun install(ctx: android.content.Context) {
        if (installed) return
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        installed = true
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { record(ctx,error) } finally { previous.uncaughtException(thread,error) }
        }
    }
    fun record(ctx: android.content.Context, error: Throwable) {
        runCatching {
            val cause = generateSequence(error) { it.cause }.take(6).last()
            val trace = cause.stackTrace.take(22).joinToString("\n") {
                "${it.className}.${it.methodName}:${it.lineNumber}"
            }
            val mem = android.app.ActivityManager.MemoryInfo()
            ctx.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(mem)
            val data = org.json.JSONObject().put("version",ctx.packageManager.getPackageInfo(ctx.packageName,0).versionName)
                .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".take(100))
                .put("sdk",Build.VERSION.SDK_INT).put("ramMB",mem.totalMem/1048576)
                .put("abi",Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown")
                .put("error",cause.javaClass.name.take(180)).put("trace",trace.take(3000))
            file(ctx).writeText(data.toString())
        }
    }
    fun read(ctx: android.content.Context) = runCatching {
        val f = file(ctx)
        if (f.isFile && f.length() in 1..8192 && System.currentTimeMillis()-f.lastModified() < 7*86400000L)
            f.readText().also { org.json.JSONObject(it) }
        else { f.delete(); null }
    }.getOrNull()
    fun discard(ctx: android.content.Context) { file(ctx).delete() }

    fun send(data: String): Boolean = runCatching {
        val http = java.net.URL("https://astravaultapp.pages.dev/api/crash").openConnection() as java.net.HttpURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 7000
            http.readTimeout = 10000
            http.requestMethod = "POST"
            http.setRequestProperty("Content-Type","application/json")
            http.doOutput = true
            http.outputStream.use { it.write(data.toByteArray()) }
            http.responseCode == 201 && http.getHeaderField("X-Astra-Report") == "stored"
        } finally { http.disconnect() }
    }.getOrDefault(false)
}

@Composable
private fun PendingReport() {
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var pending by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { pending = withContext(Dispatchers.IO) { FailureReport.read(ctx) } }
    val data = pending ?: return
    fun discard() { if (!busy) { FailureReport.discard(ctx); pending = null } }
    AlertDialog(onDismissRequest = { discard() }, title = { Text("Laporkan masalah?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Astra Vault mengalami masalah. Jika kamu setuju, data berikut dikirim secara privat ke pengembang lewat Cloudflare. Tanpa isi brankas atau PIN.")
            Text(org.json.JSONObject(data).toString(2).replace("\\n","\n"),style = MaterialTheme.typography.bodySmall)
            TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://astravaultapp.pages.dev/privasi")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Kebijakan privasi") }
            if (failed) Text("Belum terkirim. Coba lagi nanti atau hapus laporan.")
        } },
        dismissButton = { TextButton({ discard() },enabled = !busy) { Text("Hapus laporan") } },
        confirmButton = { TextButton(enabled = !busy,onClick = {
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { FailureReport.send(data) }
                busy = false
                failed = !ok
                if (ok) { discard(); Toast.makeText(ctx,"Laporan terkirim",Toast.LENGTH_SHORT).show() }
            }
        }) { Text(if (busy) "Mengirim…" else "Kirim laporan") } })
}
