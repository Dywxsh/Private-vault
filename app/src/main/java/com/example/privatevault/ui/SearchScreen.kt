package com.example.privatevault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.privatevault.data.MediaType
import com.example.privatevault.data.VaultFile
import com.example.privatevault.data.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Seluruh keadaan pencarian disimpan di MainActivity agar tetap ada saat berpindah ke viewer. */
@Stable
class SearchState {
    var query by mutableStateOf("")
    var similarNames by mutableStateOf(false)
    var filter by mutableStateOf<MediaType?>(null)
    var scrollIndex = 0
    var scrollOffset = 0
    var lastViewedPath: String? = null
    var autoFocus = true
    var cachedAll: List<VaultFile> = emptyList()

    fun reset() {
        query = ""; similarNames = false; filter = null; scrollIndex = 0; scrollOffset = 0
        lastViewedPath = null; autoFocus = true; cachedAll = emptyList()
    }
}

// Strip a single copy suffix so that e.g. trip_2025_1 keeps its year.
private val copySuffix = Regex("""(?:_[1-9][0-9]*| *\([1-9][0-9]*\))$""")

private fun nameGroup(item: VaultFile): String {
    val stem = item.file.nameWithoutExtension
    val base = stem.replace(copySuffix, "").ifBlank { stem }
    return "$base.${item.file.extension}".lowercase()
}

/** Beberapa kata dicari bersamaan (AND); cocok dengan nama file ATAU nama folder. */
private fun searchMatches(tags: Map<String, String>, all: List<VaultFile>, query: String, filter: MediaType?): List<VaultFile> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return all.filter { f ->
        (filter == null || f.type == filter) && words.all { w ->
            tags[f.file.absolutePath]?.contains(w) == true || f.name.lowercase().contains(w) || (f.file.parentFile?.name?.lowercase()?.contains(w) == true)
        }
    }
}

/** Tandai bagian nama yang cocok dengan kata kunci. */
private fun highlight(name: String, query: String): AnnotatedString = buildAnnotatedString {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    val lower = name.lowercase()
    val marks = BooleanArray(name.length)
    for (w in words) {
        var i = lower.indexOf(w)
        while (i >= 0) {
            for (k in i until minOf(name.length, i + w.length)) marks[k] = true
            i = lower.indexOf(w, i + w.length)
        }
    }
    var k = 0
    while (k < name.length) {
        var e = k
        while (e < name.length && marks[e] == marks[k]) e++
        if (marks[k]) withStyle(SpanStyle(color = Accent, fontWeight = FontWeight.Bold)) { append(name.substring(k, e)) }
        else append(name.substring(k, e))
        k = e
    }
}

@Composable
private fun SearchHint(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Search, null, tint = Accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(body, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchState,
    repo: VaultRepository,
    version: Int,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onFolder: (java.io.File) -> Unit,
    onFile: (VaultFile, List<VaultFile>) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val exportFiles = rememberExportUi(repo, onChanged)

    val all by produceState(state.cachedAll, version) {
        value = withContext(Dispatchers.IO) { repo.allFiles() }
        state.cachedAll = value
    }
    val query = state.query.trim()
    val dirs by produceState<List<java.io.File>>(emptyList(), version) {
        value = withContext(Dispatchers.IO) { repo.folders() }
    }
    val groups = remember(all) { all.groupBy { it.file.parentFile } }
    val similar = state.similarNames
    val folders = remember(dirs, query, state.filter, similar) {
        if (similar || query.isBlank() || state.filter != null) emptyList()
        else dirs.filter { it.name.contains(query, ignoreCase = true) }
    }
    val tags by produceState<Map<String, String>>(emptyMap(), version) {
        value = withContext(Dispatchers.IO) { repo.tagIndex() }
    }
    val clusters = remember(all, similar) {
        if (!similar) emptyMap() else all.groupBy(::nameGroup)
            .filterValues { it.size > 1 }.toSortedMap()
            .mapValues { (_, group) -> group.sortedWith(compareBy({ it.name.length }, { it.name.lowercase() })) }
    }
    val matchesAll = remember(all, query, tags, clusters, similar) {
        if (!similar) searchMatches(tags, all, query, null)
        else if (query.isBlank()) clusters.values.flatten()
        else {
            val matchedKeys = searchMatches(tags, all, query, null).mapTo(hashSetOf(), ::nameGroup)
            clusters.filterKeys { it in matchedKeys }.values.flatten()
        }
    }
    val results = remember(matchesAll, state.filter) {
        val f = state.filter
        if (f == null) matchesAll else matchesAll.filter { it.type == f }
    }
    val sections = remember(results, similar) {
        if (similar) results.groupBy(::nameGroup) else mapOf("" to results)
    }
    val counts = remember(matchesAll) { matchesAll.groupingBy { it.type }.eachCount() }

    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = state.scrollIndex, initialFirstVisibleItemScrollOffset = state.scrollOffset)
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (i, o) -> state.scrollIndex = i; state.scrollOffset = o }
    }
    var lastKey by remember { mutableStateOf(Triple(state.query, state.filter, similar)) }
    LaunchedEffect(state.query, state.filter, similar) {
        val key = Triple(state.query, state.filter, similar)
        if (key != lastKey) { lastKey = key; gridState.scrollToItem(0) }
    }
    LaunchedEffect(Unit) {
        val path = state.lastViewedPath ?: return@LaunchedEffect
        val index = results.indexOfFirst { it.file.absolutePath == path }
        if (index >= 0) {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
            val visible = gridState.layoutInfo.visibleItemsInfo.map { it.index }
            val headers = if (similar) sections.keys.indexOf(nameGroup(results[index])) + 1 else 0
            val position = index + folders.size + headers
            if (position !in visible) gridState.scrollToItem(position)
        }
        state.lastViewedPath = null
    }
    LaunchedEffect(Unit) {
        if (state.autoFocus) { state.autoFocus = false; runCatching { focusRequester.requestFocus() } }
    }

    val sel = remember { mutableStateListOf<VaultFile>() }
    var keepSelection by remember { mutableStateOf(false) }
    val selecting = keepSelection || sel.isNotEmpty()
    LaunchedEffect(sel.size) { if (sel.isNotEmpty()) keepSelection = false }
    var editingTags by remember { mutableStateOf(false) }
    if (editingTags) TagEditor(repo, sel, { editingTags = false }) { editingTags = false; sel.clear(); onChanged() }
    var selMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    BackHandler(enabled = selecting) { keepSelection = false; sel.clear() }
    LaunchedEffect(results) { sel.removeAll { f -> results.none { it.file == f.file } } }

    Scaffold(
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${sel.size} ${tr("dipilih")}") },
                    navigationIcon = { IconButton({ keepSelection = false; sel.clear() }) { Icon(Icons.Default.Close, tr("Batal pilih")) } },
                    actions = {
                        IconButton({ val allSelected = sel.size == results.size && sel.toSet().containsAll(results)
                        sel.clear()
                        keepSelection = allSelected
                        if (!allSelected) sel.addAll(results)
                    }) { ChecklistIcon(sel.size == results.size) }
                        IconButton(enabled = sel.isNotEmpty(), onClick = { sel.forEach { repo.setFav(it, true) }; sel.clear(); onChanged() }) { Icon(Icons.Default.Favorite, tr("Favorit")) }
                        Box {
                            FilledTonalIconButton(enabled = sel.isNotEmpty(), onClick = { selMenu = true }) { Icon(Icons.Default.MoreVert, tr("Tindakan lain")) }
                            GlassActions(selMenu, { selMenu = false }) {
                            DropdownMenuItem(text = { Text(tr("Kelola tag")) }, leadingIcon = { Icon(Icons.Default.Label, null) },
                                onClick = { selMenu = false; editingTags = true })
                                DropdownMenuItem(text = { Text(tr("Keluarkan file")) }, leadingIcon = { Icon(Icons.Default.FileDownload, null) },
                                    onClick = { selMenu = false; val chosen = sel.toList(); sel.clear(); exportFiles(chosen) })
                                DropdownMenuItem(text = { Text(tr("Pindahkan ke Sampah"), color = Color(0xFFFF6B73)) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF6B73)) },
                                    onClick = { selMenu = false; confirmDelete = true })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            } else {
                TopAppBar(
                    modifier = Modifier.padding(top = 12.dp),
                    title = {
                        OutlinedTextField(
                            value = state.query, onValueChange = { state.query = it },
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                            placeholder = { Text(tr("Cari file atau tag")) },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                if (state.query.isNotEmpty()) IconButton({ state.query = ""; runCatching { focusRequester.requestFocus() } }) {
                                    Icon(Icons.Default.Close, tr("Hapus pencarian"))
                                }
                            },
                            singleLine = true, shape = RoundedCornerShape(18.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Line, focusedContainerColor = Card, unfocusedContainerColor = Card)
                        )
                    },
                    navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, tr("Kembali")) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = similar, enabled = !selecting, onClick = {
                    state.similarNames = !similar
                    focusManager.clearFocus()
                }, leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp)) },
                    label = { Text(when (uiLanguage) {
                        "en" -> "Similar names"; "de" -> "Ähnliche Namen"; "es" -> "Nombres similares"
                        "zh" -> "相似文件名"; "ja" -> "類似ファイル名"; else -> "Nama serupa"
                    }) })
                listOf<Pair<MediaType?, String>>(null to tr("Semua"), MediaType.PHOTO to tr("Foto"), MediaType.VIDEO to tr("Video"), MediaType.COMIC to tr("Komik")).forEach { (type, label) ->
                    val n = if (type == null) matchesAll.size else (counts[type] ?: 0)
                    FilterChip(selected = state.filter == type, onClick = { state.filter = type }, label = { Text("$label $n") })
                }
            }
            when {
                similar && results.isEmpty() -> SearchHint(tr("Tidak ada kelompok yang cocok"),
                    tr("Contoh satu kelompok adalah foto.jpg, foto_1.jpg dan foto (2).jpg. Coba hapus kata pencarian atau ubah jenis file."))
                query.isEmpty() && !similar -> SearchHint(tr("Ketik untuk mencari"), tr("Cari nama file, folder, atau tag. Pilih beberapa foto lalu buka Kelola tag untuk menandainya sekaligus."))
                results.isEmpty() && folders.isEmpty() -> SearchHint(tr("Tidak ada hasil"), tr("Tidak ada file yang cocok dengan “%s”. Coba kata lain atau ubah filter jenis.").format(query))
                else -> {
                    if (similar) Text(tr("%d kelompok · %d file. Isi file bisa berbeda.").format(sections.size, results.size),
                        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                    else Text("${results.size + (if (selecting) 0 else folders.size)} ${tr("hasil")}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LazyVerticalGrid(
                            state = gridState, columns = GridCells.Adaptive(minSize = 104.dp), modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 10.dp, top = 4.dp, end = 10.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!selecting) items(folders, key = { "dir:" + it.absolutePath },
                                span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { dir ->
                                val files = groups[dir].orEmpty()
                                FolderLine(repo, dir, files.firstOrNull(), files.size) { focusManager.clearFocus(); onFolder(dir) }
                            }
                            sections.forEach { (label, files) ->
                                if (similar) item(key = "group:$label", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    Text("$label  ·  ${files.size}", color = Accent, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(12.dp))
                                }
                                items(files, key = { it.file.absolutePath }) { f ->
                                    Column {
                                        Thumb(repo, f,
                                            selected = if (selecting) sel.contains(f) else null,
                                            onToggle = { if (sel.contains(f)) sel.remove(f) else sel.add(f) },
                                            onLongClick = { if (!sel.contains(f)) sel.add(f) }
                                        ) {
                                            if (selecting) {
                                                if (sel.contains(f)) sel.remove(f) else sel.add(f)
                                            } else {
                                                focusManager.clearFocus()
                                                state.scrollIndex = gridState.firstVisibleItemIndex
                                                state.scrollOffset = gridState.firstVisibleItemScrollOffset
                                                state.lastViewedPath = f.file.absolutePath
                                                onFile(f, results)
                                            }
                                        }
                                        Text(highlight(f.name, query), fontSize = 11.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp))
                                        if (similar) Text(if (f.file.parentFile == repo.rootFolder()) tr("Utama") else f.file.parentFile?.name.orEmpty(),
                                            color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        FastScrollbar(gridState, results.size + (if (similar) sections.size else if (selecting) 0 else folders.size), Modifier.align(Alignment.CenterEnd).padding(vertical = 8.dp))
                    }
                }
            }
        }
    }

    if (confirmDelete) VaultDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Pindahkan %d file ke Sampah?").format(sel.size)) },
        text = { Text(tr("File bisa dipulihkan dari menu Sampah.")) },
        confirmButton = {
            ConfirmButton(tr("Pindahkan"), destructive = true) {
                confirmDelete = false
                if (Ops.running) Ops.showProgress() else {
                    trashFiles(repo, sel.toList(), onChanged)
                    sel.clear()
                }
            }
        },
        dismissButton = { CancelButton(tr("Batal")) { confirmDelete = false } }
    )
}
