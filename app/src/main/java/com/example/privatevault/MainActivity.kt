package com.example.privatevault

import android.os.Bundle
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
        val repo = VaultRepository(this); val pm = PinManager(this)
        repo.clearCache() // bersihkan sisa file sementara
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
                                else Toast.makeText(this@MainActivity, "Aplikasi sudah menggunakan versi terbaru.", Toast.LENGTH_LONG).show()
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
                var version by remember { mutableIntStateOf(0) }
                var folderScrollIndex by remember { mutableIntStateOf(0) }
                var folderScrollOffset by remember { mutableIntStateOf(0) }
                var rootScrollIndex by remember { mutableIntStateOf(0) }
                var rootScrollOffset by remember { mutableIntStateOf(0) }
                var favScrollIndex by remember { mutableIntStateOf(0) }
                var favScrollOffset by remember { mutableIntStateOf(0) }
                val changed: () -> Unit = { version++; Unit }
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
                                locked = true; screen = Screen.Home; searchState.reset(); repo.clearCache(); CbzCache.clear()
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
                if (locked) {
                    LockScreen(pm) { locked = false }
                } else {
                    val catalog = remember(repo, version) { VaultCatalog() }
                    val homeScroll = androidx.compose.foundation.lazy.rememberLazyListState()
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
                        val entry = remember(screen) { androidx.compose.animation.core.Animatable(if (rootTab) 0f else 1f) }
                        LaunchedEffect(screen) {
                            if (rootTab) entry.animateTo(1f, androidx.compose.animation.core.tween(210))
                        }
                        // Keep the dock over the scrolling viewport. Only the last item needs clearance.
                        val viewport = if (rootTab) Modifier.padding(top = outerPadding.calculateTopPadding())
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        else Modifier.padding(outerPadding)
                        Box(Modifier.fillMaxSize().then(frost?.source ?: Modifier).then(viewport).skyBackdrop().graphicsLayer {
                            alpha = 0.72f + 0.28f * entry.value
                        }) {
                            when (val s = screen) {
                                Screen.Home -> HomeScreen(repo, version,
                                    { screen = Screen.Folder(it) },
                                    { file, files -> screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Home) },
                                    { screen = Screen.Fav }, { screen = Screen.Settings }, { screen = Screen.Trash }, { screen = Screen.RootFiles }, changed,
                                    showBottomNav = false,
                                    catalog = catalog, listState = homeScroll, requestImport = requestImport, onImportHandled = { requestImport = false },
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
                                Screen.Search -> SearchScreen(searchState, repo, version, { searchState.reset(); screen = Screen.Home }, changed) { file, files ->
                                    screen = Screen.View(files, files.indexOfFirst { it.file == file.file }.coerceAtLeast(0), Screen.Search)
                                }
                                is Screen.View -> ViewerScreen(repo, s.files, s.index, { screen = s.back }, changed,
                                    onPageChanged = { if (s.back == Screen.Search) searchState.lastViewedPath = it.file.absolutePath })
                            }
                        }
                    }
                    if (playInstall) PlayUpdates(this@MainActivity, playRequest)
                    if (availableUpdate == null && screen == Screen.Home) FeatureNotes()
                    CompositionLocalProvider(LocalProgressGlass provides progressGlass) { OpsHost() } // dialog progres/hasil backup & pemulihan
                    if (availableUpdate != null || checkFailed) UpdatePrompt(this@MainActivity, availableUpdate) {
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
                var index by remember { mutableIntStateOf(0) }
                var controls by remember(index) { mutableStateOf(true) }
                val bars = remember { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView) }
                LaunchedEffect(controls) {
                    bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    val mask = androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    if (controls) bars.show(mask) else bars.hide(mask)
                }
                // Keep the reader at a fixed size while system bars animate.
                val stableInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
                Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(stableInsets), Alignment.Center) {
                    val uri = sources[index]
                    val title by produceState<String?>(null, uri) {
                        value = null
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val name = android.provider.OpenableColumns.DISPLAY_NAME
                            runCatching {
                                contentResolver.query(uri, arrayOf(name), null, null, null)?.use { cursor ->
                                    if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(name)) else null
                                }
                            }.getOrNull()?.substringAfterLast('/')?.take(200)
                        }
                    }
                    key(index) { Preview(uri, controls) { controls = it } }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = controls, modifier = Modifier.align(Alignment.TopCenter),
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220))
                    ) {
                        Surface(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).widthIn(max = 560.dp).fillMaxWidth(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x42BCE8FF)),
                            color = Color(0xDA101F30), contentColor = Color.White) {
                            Row(Modifier.padding(horizontal = 4.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, tr("Tutup")) }
                                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                                    Text(title?.takeIf { it.isNotBlank() } ?: tr("Pratinjau"),
                                        style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    val type = title?.substringAfterLast('.', "")?.uppercase()?.takeIf {
                                        it in listOf("CBZ", "GIF", "WEBP", "JPG", "JPEG", "PNG")
                                    } ?: "Dhika App"
                                    Text(if (sources.size > 1) "$type  ·  ${index + 1} / ${sources.size}" else type,
                                        style = MaterialTheme.typography.labelSmall, color = Color(0xFF9BDAFF))
                                }
                                if (sources.size > 1) {
                                    IconButton(enabled = index > 0, onClick = { index-- }) { Icon(Icons.Default.ChevronLeft, tr("Sebelumnya")) }
                                    IconButton(enabled = index < sources.lastIndex, onClick = { index++ }) { Icon(Icons.Default.ChevronRight, tr("Berikutnya")) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Preview(uri: Uri, controls: Boolean, showControls: (Boolean) -> Unit) {
        var ready by remember { mutableStateOf<File?>(null) }
        var failed by remember { mutableStateOf(false) }
        val prefs = remember { getSharedPreferences("appearance", 0) }
        var vertical by remember { mutableStateOf(prefs.getBoolean("externalVertical", true)) }
        LaunchedEffect(uri) {
            var temp: File? = null
            try {
                ready = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val dir = File(cacheDir, "preview").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.delete() }
                    val input = requireNotNull(contentResolver.openInputStream(uri)).buffered()
                    input.use {
                        input.mark(4)
                        val comic = input.read() == 80 && input.read() == 75
                        input.reset()
                        val file = File.createTempFile("preview", if (comic) ".cbz" else ".img", dir)
                        temp = file
                        file.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            var bytes = 0L
                            while (true) {
                                kotlinx.coroutines.yield()
                                val n = input.read(buffer)
                                if (n < 0) break
                                bytes += n
                                require(bytes <= if (comic) 536870912L else 67108864L)
                                out.write(buffer, 0, n)
                            }
                        }
                        if (comic) java.util.zip.ZipFile(file).use { zip ->
                            require(zip.size() in 1..4000)
                            var total = 0L
                            for (entry in zip.entries()) {
                                require(entry.size in 0..67108864L)
                                total += entry.size
                                require(total <= 1073741824L)
                            }
                            require(ComicPages.pages(zip).isNotEmpty())
                        } else {
                            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                            require(bounds.outMimeType in listOf("image/jpeg", "image/png", "image/gif", "image/webp"))
                            require(bounds.outWidth.toLong() * bounds.outHeight in 1..100000000L)
                        }
                        file
                    }
                }
                kotlinx.coroutines.awaitCancellation()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { temp?.delete() }
        }
        val file = ready
        when {
            failed -> Text("File tidak didukung, terlalu besar, atau tidak dapat dibaca.", color = Color.White)
            file == null -> CircularProgressIndicator()
            file.extension == "cbz" -> CbzReader(file, null, null, vertical, {
                vertical = it
                prefs.edit().putBoolean("externalVertical", it).apply()
            }, onInteraction = { showControls(false) }, controlsVisible = controls, onToggleControls = { showControls(!controls) })
            else -> ZoomImage(file, onInteraction = { showControls(false) }, onTap = { showControls(!controls) })
        }
    }
}
