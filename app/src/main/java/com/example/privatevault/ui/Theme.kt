package com.example.privatevault.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

internal var nightMode by androidx.compose.runtime.mutableStateOf(false)
private fun tone(light: Long, night: Long) = Color(if (nightMode) night else light)
val Bg get() = tone(0xFFDFEBF4, 0xFF0D1922)
val Card get() = tone(0xFFE4EFF7, 0xFF192A36)
val Card2 get() = tone(0xFFD2E5F1, 0xFF263C4A)
val Line get() = tone(0xFF96B6CA, 0xFF496272)
val Accent get() = tone(0xFF006A96, 0xFF83D4FC)
val Muted get() = tone(0xFF455F70, 0xFFB6CADA)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun VaultTheme(content: @Composable () -> Unit) = MaterialTheme(
    shapes = Shapes(small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
    colorScheme = if (nightMode) darkColorScheme(primary = Accent, onPrimary = Color(0xFF00364B),
        background = Bg, surface = Card, surfaceVariant = Card2, surfaceContainer = Card, surfaceContainerHigh = Card2,
        onSurfaceVariant = Muted, outline = Line) else lightColorScheme(
        primary = Accent, onPrimary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC2DFEE), onSecondaryContainer = Color(0xFF14364B),
        background = Bg, surface = Card,
        onBackground = Color(0xFF14364B), onSurface = Color(0xFF14364B),
        surfaceVariant = Card2, onSurfaceVariant = Muted,
        outline = Line, outlineVariant = Line,
        surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2),
    content = { androidx.compose.runtime.CompositionLocalProvider(LocalRippleConfiguration provides RippleConfiguration(color = Accent), content = content) })

private val languages = linkedMapOf(
    "id" to ("🇮🇩" to "Bahasa Indonesia"), "en" to ("🇬🇧" to "English"),
    "es" to ("🇪🇸" to "Español"), "de" to ("🇩🇪" to "Deutsch"),
    "zh" to ("🇨🇳" to "简体中文"), "ja" to ("🇯🇵" to "日本語")
)
internal var uiLanguage by androidx.compose.runtime.mutableStateOf("id")

internal fun loadLanguage(ctx: android.content.Context) {
    uiLanguage = ctx.getSharedPreferences("appearance", 0).getString("language", "id")
        ?.takeIf { it in languages } ?: "id"
}

@Composable
internal fun LanguageSetting() {
    var open by remember { mutableStateOf(false) }
    SettingCard(tr("Bahasa"), Icons.Default.Language,
        action = { open = true }, trailing = {
            Text(languages.getValue(uiLanguage).second, color = Muted, fontSize = 12.sp)
        })
    if (open) androidx.compose.ui.window.Dialog(
        onDismissRequest = { open = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) { LanguagePicker(onCancel = { open = false }, done = { open = false }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguagePicker(onCancel: (() -> Unit)? = null, done: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(uiLanguage) }
    val firstRun = onCancel == null
    Surface(Modifier.fillMaxSize(), color = Bg, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.safeDrawingPadding().widthIn(max = 520.dp).fillMaxSize()) {
            if (onCancel != null) {
                TopAppBar(
                    title = { Text(tr("Pilih bahasa", selected)) },
                    navigationIcon = {
                        IconButton(onClick = onCancel) { Icon(Icons.Default.ArrowBack, tr("Kembali")) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (firstRun) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(com.example.privatevault.R.drawable.vault_mark), null,
                            Modifier.size(60.dp))
                        Text(tr("Selamat datang", selected), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(tr("Pilih bahasa", selected), color = Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    languages.forEach { (code, option) ->
                        val active = selected == code
                        val shape = RoundedCornerShape(18.dp)
                        Row(Modifier.fillMaxWidth().clip(shape).background(if (active) Card2 else Card)
                            .border(if (active) 1.5.dp else 1.dp, if (active) Accent else Line.copy(.5f), shape)
                            .selectable(active, role = Role.RadioButton) { selected = code }
                            .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).background(Accent.copy(.11f), RoundedCornerShape(12.dp)), Alignment.Center) {
                                Text(option.first, fontSize = 20.sp)
                            }
                            Text(option.second, Modifier.weight(1f).padding(horizontal = 10.dp),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            RadioButton(selected = active, onClick = null)
                        }
                    }
                }
            }
            Button(onClick = {
                ctx.getSharedPreferences("appearance", 0).edit().putString("language", selected).apply()
                uiLanguage = selected
                done()
            }, shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 52.dp)) {
                Text(tr(if (firstRun) "Lanjutkan" else "Simpan", selected), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun additionalTranslations() = mapOf(
    "Tidak bisa membuka pemilih file" to listOf("Cannot open file picker", "No se puede abrir el selector de archivos", "Dateiauswahl nicht verfügbar", "无法打开文件选择器", "ファイルを選択できません"),
    "Metadata belum dapat dibuka. Periksa ruang penyimpanan lalu coba lagi." to listOf("Cannot open metadata. Check free space and try again.", "No se pueden abrir los metadatos. Comprueba el espacio libre e inténtalo de nuevo.", "Metadaten nicht verfügbar. Speicherplatz prüfen und erneut versuchen.", "无法打开元数据。请检查可用空间后重试。", "メタデータを開けません。空き容量を確認して再試行してください。"),
    "Backup tidak lengkap" to listOf("Incomplete backup", "Copia incompleta", "Sicherung unvollständig", "备份不完整", "バックアップが不完全です"),
    "Backup tidak lengkap (file terpotong)" to listOf("Incomplete backup (truncated file)", "Copia incompleta (archivo truncado)", "Sicherung unvollständig (Datei abgeschnitten)", "备份不完整（文件被截断）", "バックアップの末尾が欠けています"),
    "Bukan file backup Astra Vault" to listOf("Not an Astra Vault backup", "No es una copia de Astra Vault", "Keine Astra Vault-Sicherung", "不是 Astra Vault 备份", "Astra Vault のバックアップではありません"),
    "File backup rusak" to listOf("Damaged backup", "Copia dañada", "Sicherung beschädigt", "备份已损坏", "バックアップが破損しています"),
    "File berubah saat pencadangan." to listOf("File changed during backup.", "El archivo cambió durante la copia.", "Datei während der Sicherung geändert.", "备份时文件发生变化。", "バックアップ中にファイルが変更されました。"),
    "File kosong atau gagal dibaca" to listOf("Empty or unreadable file", "Archivo vacío o ilegible", "Datei leer oder unlesbar", "文件为空或不可读", "ファイルが空か読み取れません"),
    "Password salah atau file backup rusak" to listOf("Incorrect password or damaged backup", "Contraseña incorrecta o copia dañada", "Falsches Passwort oder beschädigte Sicherung", "密码错误或备份已损坏", "パスワードが違うかバックアップが破損しています"),
    "Sumber tidak dapat dihapus" to listOf("Cannot delete original", "No se puede eliminar el original", "Original nicht löschbar", "无法删除原文件", "元のファイルを削除できません"),
    "Tidak bisa membuat file tujuan" to listOf("Cannot create destination file", "No se puede crear el archivo de destino", "Zieldatei nicht erstellbar", "无法创建目标文件", "保存先のファイルを作成できません"),
    "Tidak bisa membuka file tujuan" to listOf("Cannot open destination file", "No se puede abrir el archivo de destino", "Zieldatei lässt sich nicht öffnen", "无法打开目标文件", "保存先のファイルを開けません"),
    "Tidak dapat membuat file di Downloads" to listOf("Cannot create file in Downloads", "No se puede crear el archivo en Descargas", "Datei in Downloads nicht erstellbar", "无法在下载目录创建文件", "ダウンロードにファイルを作成できません"),
    "Tidak dapat membuat folder Downloads/Astra Vault" to listOf("Cannot create Downloads/Astra Vault", "No se puede crear Downloads/Astra Vault", "Downloads/Astra Vault nicht erstellbar", "无法创建 Downloads/Astra Vault", "Downloads/Astra Vault を作成できません"),
    "Tidak dapat menulis file tujuan" to listOf("Cannot write destination file", "No se puede escribir en el destino", "Schreiben in Zieldatei fehlgeschlagen", "无法写入目标文件", "保存先に書き込めません"),
    "Tidak dapat menyelesaikan file tujuan" to listOf("Cannot finish writing destination file", "No se pudo finalizar el archivo de destino", "Zieldatei nicht fertiggestellt", "无法完成目标文件写入", "保存先への書き込みを完了できません"),
    "Tidak semua byte file asli tersimpan" to listOf("Original not fully copied", "Copia incompleta del original", "Original nicht vollständig kopiert", "未完整复制原文件", "コピーが不完全です"),
    "Versi backup tidak didukung. Perbarui aplikasi." to listOf("Unsupported backup version. Update the app.", "Versión de copia incompatible. Actualiza la aplicación.", "Sicherungsversion nicht unterstützt. App aktualisieren.", "不支持此备份版本。请更新应用。", "未対応のバックアップです。アプリを更新してください。"),
    "Buka Astra Vault" to listOf("Unlock Astra Vault", "Abrir Astra Vault", "Astra Vault entsperren", "解锁 Astra Vault", "Astra Vault のロックを解除"),
    "Gunakan PIN. Aktifkan ulang biometrik di Pengaturan." to listOf("Use your PIN. Re-enable biometrics in Settings.", "Usa el PIN y reactiva la biometría en Ajustes.", "PIN verwenden und Biometrie in den Einstellungen erneut aktivieren.", "请使用 PIN 码，然后在设置中重新启用生物识别。", "PIN で開き、設定で生体認証を再度有効にしてください。"),
    "Gunakan PIN" to listOf("Use PIN", "Usar PIN", "PIN verwenden", "使用 PIN", "PIN を使用"),
    "PIN salah, coba lagi" to listOf("Incorrect PIN. Try again.", "PIN incorrecto. Inténtalo de nuevo.", "Falsche PIN. Erneut versuchen.", "PIN 错误，请重试。", "PIN が違います。再試行してください。"),
    "PIN tidak sama" to listOf("PINs do not match", "Los PIN no coinciden", "PINs stimmen nicht überein", "PIN 不一致", "PIN が一致しません"),
    "Biometrik" to listOf("Biometrics", "Biometría", "Biometrie", "生物识别", "生体認証"),
    "Hapus digit" to listOf("Delete digit", "Borrar dígito", "Ziffer löschen", "删除数字", "数字を削除"),
    "Latar lama tidak dapat dibuka. Pilih ulang foto melalui ikon pensil." to listOf("Use the pencil to reselect the missing background.", "Vuelve a elegir el fondo con el lápiz.", "Hintergrund nicht verfügbar. Foto über das Stiftsymbol neu auswählen.", "背景不可用，请点击铅笔重新选择。", "背景を読み込めません。鉛筆から選び直してください。"),
    "Gagal memuat brankas. Tarik untuk mencoba lagi." to listOf("Could not load vault. Pull to retry.", "No se pudo cargar la bóveda. Desliza para reintentar.", "Laden fehlgeschlagen. Zum Wiederholen ziehen.", "加载失败，下拉重试。", "読み込み失敗。下に引いて再試行してください。"),
    "Buat folder dulu untuk menyimpan file" to listOf("Create a folder first", "Primero crea una carpeta", "Zuerst einen Ordner erstellen", "请先创建文件夹", "先にフォルダを作成してください"),
    "Batal pilih" to listOf("Clear selection", "Cancelar selección", "Auswahl aufheben", "取消选择", "選択解除"),
    "Pilih beberapa" to listOf("Select multiple", "Selección múltiple", "Mehrere auswählen", "多选", "複数選択"),
    "Informasi" to listOf("Info", "Información", "Informationen", "信息", "情報"),
    "Simpan backup terpisah dari backup utama agar tidak tertimpa." to listOf("Save separately to avoid overwriting the main backup.", "Guarda aparte para no sobrescribir la copia principal.", "Separat speichern, um die Hauptsicherung nicht zu überschreiben.", "请单独保存，避免覆盖主备份。", "メインのバックアップを上書きしないよう別の場所に保存してください。"),
    "Backup" to listOf("Back up", "Crear copia", "Sichern", "备份", "バックアップ"),
    "Ekspor ke Downloads" to listOf("Export to Downloads", "Exportar a Descargas", "Nach Downloads exportieren", "导出到下载目录", "ダウンロードに書き出す"),
    "Folder kosong" to listOf("Empty folder", "Carpeta vacía", "Leerer Ordner", "空文件夹", "空のフォルダ"),
    "Hapus folder" to listOf("Delete folder", "Eliminar carpeta", "Ordner löschen", "删除文件夹", "フォルダを削除"),
    "Nama folder tidak valid atau sudah digunakan" to listOf("Invalid or duplicate folder name", "Nombre de carpeta no válido o repetido", "Ordnername ungültig oder vergeben", "文件夹名无效或已存在", "フォルダ名が無効または使用中です"),
    "Cari file di sini" to listOf("Search here", "Buscar aquí", "Hier suchen", "在此搜索", "ここで検索"),
    "Tutup pencarian" to listOf("Close search", "Cerrar búsqueda", "Suche schließen", "关闭搜索", "検索を閉じる"),
    "Tindakan folder" to listOf("Folder actions", "Acciones de carpeta", "Ordneraktionen", "文件夹操作", "フォルダ操作"),
    "Hapus dari favorit" to listOf("Remove from favorites", "Quitar de favoritos", "Aus Favoriten entfernen", "取消收藏", "お気に入りから削除"),
    "Tindakan lain" to listOf("More actions", "Más acciones", "Weitere Aktionen", "更多操作", "その他の操作"),
    "Jadikan sampul folder" to listOf("Set as folder cover", "Usar como portada", "Als Ordnerbild festlegen", "设为文件夹封面", "フォルダの表紙に設定"),
    "Tambah file" to listOf("Add files", "Añadir archivos", "Dateien hinzufügen", "添加文件", "ファイルを追加"),
    "Menyalin file" to listOf("Copying files", "Copiando archivos", "Dateien werden kopiert", "正在复制文件", "ファイルをコピー中"),
    "Tempel" to listOf("Paste", "Pegar", "Einfügen", "粘贴", "貼り付け"),
    "Batalkan salin" to listOf("Cancel copy", "Cancelar copia", "Kopieren abbrechen", "取消复制", "コピーをキャンセル"),
    "Memindahkan file" to listOf("Moving files", "Moviendo archivos", "Dateien werden verschoben", "正在移动文件", "ファイルを移動中"),
    "Berdasarkan catatan backup sebelumnya." to listOf("Based on the previous backup.", "Según la copia anterior.", "Stand der letzten Sicherung.", "依据上次备份。", "前回のバックアップに基づきます。"),
    "Setelah impor berhasil, Astra Vault meminta penghapusan file asli dari lokasi asal. Nonaktifkan untuk menyimpan kedua salinan." to listOf("After import, Astra Vault asks to delete the originals. Turn this off to keep both copies.", "Tras importar, se solicita borrar los originales. Desactiva esta opción para conservar ambas copias.", "Nach dem Import wird das Löschen der Originale angefragt. Deaktivieren, um beide Kopien zu behalten.", "导入后会请求删除原文件。关闭此选项可保留两份副本。", "取り込み後に元のファイルの削除を確認します。両方残すにはオフにしてください。"),
    "PIN diubah" to listOf("PIN updated", "PIN actualizado", "PIN geändert", "PIN 已修改", "PIN を変更しました"),
    "PIN lama salah / PIN baru tidak valid" to listOf("Incorrect old PIN or invalid new PIN", "PIN anterior incorrecto o nuevo PIN no válido", "Alte PIN falsch oder neue PIN ungültig", "旧 PIN 错误或新 PIN 无效", "旧 PIN が違うか新 PIN が無効です"),
    "Memulihkan file" to listOf("Restoring files", "Restaurando archivos", "Dateien werden wiederhergestellt", "正在恢复文件", "ファイルを復元中"),
    "Menghapus permanen" to listOf("Deleting permanently", "Eliminando definitivamente", "Endgültiges Löschen", "正在永久删除", "完全に削除中"),
    "Edit" to listOf("Edit", "Editar", "Bearbeiten", "编辑", "編集"),
    "Jenis" to listOf("Type", "Tipo", "Typ", "类型", "種類"),
    "Folder" to listOf("Folder", "Carpeta", "Ordner", "文件夹", "フォルダ"),
    "Folder asal" to listOf("Source folder", "Carpeta de origen", "Ursprungsordner", "来源文件夹", "元のフォルダ"),
    "Grup duplikat" to listOf("Duplicate groups", "Grupos de duplicados", "Duplikatgruppen", "重复组", "重複グループ"),
    "Disimpan" to listOf("Keep", "Conservar", "Behalten", "保留", "残す"),
    "Cari file duplikat" to listOf("Find duplicate files", "Buscar duplicados", "Duplikate suchen", "查找重复文件", "重複ファイルを検索"),
    "Dukungan & tips" to listOf("Support & tips", "Ayuda y consejos", "Hilfe & Tipps", "支持和提示", "サポートとヒント"),
    "Pilih grup" to listOf("Select group", "Seleccionar grupo", "Gruppe auswählen", "选择分组", "グループ選択"),
    "Sisakan satu file per grup" to listOf("Keep one file per group", "Conserva un archivo por grupo", "Eine Datei pro Gruppe behalten", "每组至少保留一个文件", "各グループに1つ残してください"),
    "Lokasi" to listOf("Location", "Ubicación", "Speicherort", "位置", "場所"),
    "Diubah" to listOf("Modified", "Modificado", "Geändert", "修改时间", "更新日"),
    "Dihapus" to listOf("Deleted", "Eliminado", "Gelöscht", "删除时间", "削除日"),
    "Jumlah file" to listOf("Files", "Archivos", "Dateien", "文件数量", "ファイル数"),
    "Ukuran total" to listOf("Total size", "Tamaño total", "Gesamtgröße", "总大小", "合計サイズ"),
    "Dibuat/diubah" to listOf("Created/modified", "Creado o modificado", "Erstellt/geändert", "创建或修改", "作成・更新"),
    "Pilih folder" to listOf("Select folders", "Elegir carpetas", "Ordner auswählen", "选择文件夹", "フォルダを選択"),
    "Yang baru di Astra Vault" to listOf("What’s new in Astra Vault", "Novedades de Astra Vault", "Neu in Astra Vault", "Astra Vault 新功能", "Astra Vault の新機能"),
    "Mengerti" to listOf("Got it", "Entendido", "Verstanden", "知道了", "了解"),
    "Tidak ada aplikasi untuk membuka tautan." to listOf("No app can open this link.", "No hay una app para abrir el enlace.", "Keine App zum Öffnen des Links.", "没有应用可打开此链接。", "リンクを開けません。"),
    "Dukung Astra Vault" to listOf("Support Astra Vault", "Apoya Astra Vault", "Astra Vault unterstützen", "支持 Astra Vault", "Astra Vault を応援"),
    "Dukungan" to listOf("Support", "Ayuda", "Unterstützung", "支持", "サポート"),
    "Bantu pengembangan fitur baru atau bagikan masukanmu." to listOf("Help fund new features or share feedback.", "Apoya nuevas funciones o envía comentarios.", "Unterstütze neue Funktionen oder gib Feedback.", "支持新功能开发或提供反馈。", "新機能の開発支援やご意見をお待ちしています。"),
    "Traktir lewat SociaBuzz" to listOf("Donate via SociaBuzz", "Donar por SociaBuzz", "Über SociaBuzz spenden", "通过 SociaBuzz 捐赠", "SociaBuzz で寄付"),
    "Saran dan laporan masalah" to listOf("Feedback and issues", "Sugerencias y problemas", "Feedback und Probleme", "反馈与问题报告", "ご意見・不具合報告"),
    "Situs resmi Astra Vault" to listOf("Astra Vault website", "Sitio oficial de Astra Vault", "Astra Vault Webseite", "Astra Vault 官网", "Astra Vault 公式サイト"),
    "Atur latar kartu" to listOf("Card background", "Fondo de tarjeta", "Kartenhintergrund", "卡片背景", "カードの背景"),
    "Geser foto dan cubit untuk mengatur bagian yang terlihat." to listOf("Drag and pinch to adjust the crop.", "Arrastra y pellizca para ajustar el recorte.", "Zum Zuschneiden verschieben und zoomen.", "拖动和缩放以调整裁剪区域。", "ドラッグとピンチで表示範囲を調整します。"),
    "Foto gagal dibuka. Pilih gambar lain." to listOf("Cannot open photo. Choose another.", "Elige otra foto.", "Anderes Bild auswählen.", "无法打开，请另选图片。", "別の画像を選んでください。"),
    "Atur ulang" to listOf("Reset", "Restablecer", "Zurücksetzen", "重置", "リセット"),
    "Gagal menyimpan latar. Periksa ruang penyimpanan." to listOf("Cannot save background. Check storage.", "No se pudo guardar el fondo. Revisa el espacio.", "Speichern fehlgeschlagen. Speicherplatz prüfen.", "保存失败，请检查存储空间。", "保存できません。空き容量を確認してください。"),
    "Menyimpan…" to listOf("Saving…", "Guardando…", "Speichern…", "正在保存…", "保存中…"),
    "Ubah foto latar Brankas saya" to listOf("Change vault background", "Cambiar fondo", "Hintergrund ändern", "更改背景", "背景を変更"),
    "Warna teks kartu" to listOf("Card text color", "Color del texto", "Textfarbe", "卡片文字颜色", "カードの文字色"),
    "Ikuti tema" to listOf("Match theme", "Usar tema", "Wie im Design", "跟随主题", "テーマに合わせる"),
    "Putih" to listOf("White", "Blanco", "Weiß", "白色", "白"),
    "Biru gelap" to listOf("Dark blue", "Azul oscuro", "Dunkelblau", "深蓝色", "濃紺"),
    "Buka sambutan liburan" to listOf("Holiday greeting", "Saludo festivo", "Festtagsgruß", "节日问候", "季節のご挨拶"),
    "Lihat progres" to listOf("View progress", "Ver progreso", "Fortschritt anzeigen", "查看进度", "進捗を表示"),
    "Tampilkan progres" to listOf("Show progress", "Mostrar progreso", "Fortschritt anzeigen", "显示进度", "進捗を表示"),
    "pantai, liburan" to listOf("beach, vacation", "playa, vacaciones", "Strand, Urlaub", "海滩，假期", "海, 旅行"),
    "• Cari file dengan tag yang bisa ditambahkan sekaligus.\n• Geser folder ke kanan di Lihat semua untuk mengedit atau menghapus.\n• Buka gambar, video, komik, dan PDF dari galeri tanpa membuka brankas.\n• Pantau progres impor, ekspor, dan pemulihan.\n• Unduh dan verifikasi pembaruan langsung di aplikasi." to listOf("• Tag multiple files at once.\\n• Swipe right to edit or delete folders in See all.\\n• Open media and PDFs externally.\\n• Track transfers and restores.\\n• Download and verify updates in the app.", "• Etiqueta varios archivos.\\n• Desliza a la derecha en Ver todo para editar o borrar carpetas.\\n• Abre contenido y PDF externos.\\n• Sigue transferencias y restauraciones.\\n• Descarga y verifica actualizaciones.", "• Mehrere Dateien markieren.\\n• Unter Alle anzeigen nach rechts wischen, um Ordner zu bearbeiten oder zu löschen.\\n• Externe Medien und PDFs öffnen.\\n• Übertragungen und Wiederherstellung verfolgen.\\n• Updates laden und prüfen.", "• 批量添加标签。\\n• 在全部文件夹中右滑编辑或删除。\\n• 直接打开外部媒体和 PDF。\\n• 查看传输和恢复进度。\\n• 在应用内下载并验证更新。", "• タグを一括追加。\\n• 一覧で右にスワイプしてフォルダを編集・削除。\\n• 外部のメディアや PDF を表示。\\n• 転送や復元の進捗を確認。\\n• アプリ内で更新をダウンロードして検証。"),
    "Dibatalkan." to listOf("Cancelled.", "Cancelado.", "Abgebrochen.", "已取消。", "キャンセルしました。"),
    "Gagal: password yang kamu masukan salah" to listOf("Failed: incorrect password", "Error: contraseña incorrecta", "Fehler: falsches Passwort", "失败：密码错误", "失敗：パスワードが違います"),
    "Memindahkan ke Sampah" to listOf("Moving to trash", "Moviendo a la papelera", "In den Papierkorb verschieben", "正在移至回收站", "ゴミ箱に移動中"),
    "Menghapus folder" to listOf("Deleting folders", "Eliminando carpetas", "Ordner werden gelöscht", "正在删除文件夹", "フォルダを削除中"),
    "Impor dibatalkan. File yang belum diproses tetap di perangkat." to listOf("Import cancelled. Unprocessed files remain on the device.", "Importación cancelada. Los archivos pendientes siguen en el dispositivo.", "Import abgebrochen. Ausstehende Dateien bleiben auf dem Gerät.", "已取消导入。未处理的文件仍保留在设备上。", "インポートを中止しました。未処理のファイルは端末に残ります。"),
    "Hapus dari brankas setelah berhasil disalin" to listOf("Delete from vault after copying successfully", "Eliminar de la bóveda al terminar la copia correctamente", "Nach erfolgreicher Kopie aus dem Tresor löschen", "复制成功后从保险库删除", "コピー成功後に保管庫から削除"),
    " Proses dibatalkan; file yang belum diproses tetap di brankas." to listOf(" Cancelled. Unprocessed files remain in the vault.", " Cancelado. Los archivos pendientes siguen en la bóveda.", " Abgebrochen. Ausstehende Dateien bleiben im Tresor.", "已取消。未处理的文件仍在保险库中。", "中止しました。未処理のファイルは保管庫に残ります。"),
    "Gagal" to listOf("Failed", "Error", "Fehler", "失败", "失敗"),
    "Sembunyikan password" to listOf("Hide password", "Ocultar contraseña", "Passwort ausblenden", "隐藏密码", "パスワードを隠す"),
    "Lihat password" to listOf("Show password", "Mostrar contraseña", "Passwort anzeigen", "显示密码", "パスワードを表示"),
    "Password backup" to listOf("Backup password", "Contraseña de la copia", "Backup-Passwort", "备份密码", "バックアップのパスワード"),
    "Ulangi password" to listOf("Repeat password", "Repetir contraseña", "Passwort wiederholen", "重复密码", "パスワードを再入力"),
    "Lanjut" to listOf("Continue", "Continuar", "Weiter", "继续", "続ける"),
    "Password minimal 12 karakter" to listOf("Use at least 12 characters", "Usa al menos 12 caracteres", "Mindestens 12 Zeichen", "密码至少为 12 位", "12 文字以上で入力してください"),
    "Kedua password tidak sama" to listOf("Passwords do not match", "Las contraseñas no coinciden", "Passwörter stimmen nicht überein", "密码不一致", "パスワードが一致しません"),
    "Masukkan password" to listOf("Enter password", "Introduce la contraseña", "Passwort eingeben", "输入密码", "パスワードを入力"),
    "Membuat backup" to listOf("Backing up", "Creando copia", "Sicherung läuft", "正在备份", "バックアップ中"),
    "Tidak bisa menulis backup" to listOf("Cannot write backup", "No se puede guardar la copia", "Sicherung nicht speicherbar", "无法写入备份", "バックアップを書き込めません"),
    "Tidak bisa membaca file backup" to listOf("Cannot read backup", "No se puede leer la copia", "Sicherung nicht lesbar", "无法读取备份", "バックアップを読み込めません"),
    "Pilih file dengan ekstensi .dhikabak." to listOf("Select a .dhikabak file.", "Elige un archivo .dhikabak.", "Eine .dhikabak-Datei auswählen.", "请选择 .dhikabak 文件。", ".dhikabak ファイルを選択してください。"),
    "Isi file bukan backup Astra Vault." to listOf("Not an Astra Vault backup.", "No es una copia de Astra Vault.", "Keine Astra Vault-Sicherung.", "不是 Astra Vault 备份。", "Astra Vault のバックアップではありません。"),
    "Backup tidak lengkap atau tidak dapat dibaca." to listOf("Backup incomplete or unreadable.", "Copia incompleta o ilegible.", "Sicherung unvollständig oder unlesbar.", "备份不完整或无法读取。", "バックアップが不完全か読み込めません。"),
    "Backup folder terpilih" to listOf("Back up selected folders", "Respaldar carpetas seleccionadas", "Ausgewählte Ordner sichern", "备份所选文件夹", "選択したフォルダをバックアップ"),
    "Simpan sebagai file baru di perangkat atau pilih Drive jika tersedia. Simpan password untuk pemulihan." to listOf("Save a new file on your device or Drive if available. Keep the password for recovery.", "Guarda un archivo nuevo en el dispositivo o en Drive si está disponible. Conserva la contraseña para restaurar.", "Neue Datei auf dem Gerät oder in Drive speichern, falls verfügbar. Passwort zur Wiederherstellung aufbewahren.", "在设备或可用的云端硬盘中新建文件。请保存密码以便恢复。", "端末または利用可能なドライブに新規保存します。復元用にパスワードを保管してください。"),
    "Pilih lokasi terpisah dari backup utama agar tidak tertimpa. Password diperlukan saat memulihkan." to listOf("Choose a separate location to avoid overwriting your main backup. Keep the password for recovery.", "Elige otra ubicación para no sobrescribir la copia principal. Guarda la contraseña para restaurar.", "Separat speichern, um die Hauptsicherung nicht zu überschreiben. Passwort zur Wiederherstellung aufbewahren.", "请另选位置以免覆盖主备份。恢复时需要密码。", "メインのバックアップを上書きしないよう別の場所に保存してください。復元にはパスワードが必要です。"),
    "Masukkan password yang dipakai saat backup dibuat." to listOf("Enter the password used to create the backup.", "Introduce la contraseña usada al crear la copia.", "Passwort der Sicherung eingeben.", "输入创建备份时的密码。", "作成時のパスワードを入力してください。"),
    "Galeri" to listOf("Gallery", "Galería", "Galerie", "图库", "ギャラリー"),
    "Hapus pencarian" to listOf("Clear search", "Borrar búsqueda", "Suche löschen", "清除搜索", "検索をクリア"),
    "Tidak ada kelompok yang cocok" to listOf("No matching groups", "Sin grupos coincidentes", "Keine passenden Gruppen", "没有匹配的组", "一致するグループはありません"),
    "Contoh satu kelompok adalah foto.jpg, foto_1.jpg dan foto (2).jpg. Coba hapus kata pencarian atau ubah jenis file." to listOf("Example group: foto.jpg, foto_1.jpg, foto (2).jpg. Clear the search or change the filter.", "Ejemplo: foto.jpg, foto_1.jpg y foto (2).jpg. Borra la búsqueda o cambia el filtro.", "Beispiel: foto.jpg, foto_1.jpg und foto (2).jpg. Suche löschen oder Filter ändern.", "例如 foto.jpg、foto_1.jpg 和 foto (2).jpg。请清除搜索或更换筛选条件。", "例：foto.jpg、foto_1.jpg、foto (2).jpg。検索をクリアするかフィルターを変更してください。"),
    "dari" to listOf("of", "de", "von", "/", "/"),
    "file berhasil diproses." to listOf("files processed.", "archivos procesados.", "Dateien verarbeitet.", "个文件已处理。", "件を処理しました。"),
    "folder dihapus." to listOf("folders deleted.", "carpetas eliminadas.", "Ordner gelöscht.", "个文件夹已删除。", "個のフォルダを削除しました。"),
    "file diamankan" to listOf("files secured", "archivos protegidos", "Dateien gesichert", "个文件已保护", "件を保護しました"),
    "file asli dihapus dari perangkat" to listOf("originals deleted from device", "originales eliminados del dispositivo", "Originale vom Gerät gelöscht", "个原文件已从设备删除", "件の元ファイルを端末から削除しました"),
    "dilewati (format tidak didukung atau gagal dibaca)" to listOf("skipped (unsupported or unreadable)", "omitidos (incompatibles o ilegibles)", "übersprungen (nicht unterstützt oder unlesbar)", "个文件已跳过（格式不支持或不可读）", "件をスキップ（非対応または読み取り不可）"),
    "file akan disalin ke Downloads/Astra Vault dan dapat dilihat di luar brankas." to listOf("files will be copied to Downloads/Astra Vault and visible outside the vault.", "archivos se copiarán a Downloads/Astra Vault y serán visibles fuera de la bóveda.", "Dateien werden nach Downloads/Astra Vault kopiert und außerhalb des Tresors sichtbar.", "个文件将复制到 Downloads/Astra Vault，在保险库外可见。", "件を Downloads/Astra Vault にコピーし、保管庫の外から閲覧できるようにします。"),
    "dipindahkan" to listOf("moved", "movidos", "verschoben", "已移动", "移動済み"),
    "disalin" to listOf("copied", "copiados", "kopiert", "已复制", "コピー済み"),
    "gagal dan tetap tersimpan di brankas." to listOf("failed and remain in the vault.", "fallaron y siguen en la bóveda.", "fehlgeschlagen und weiterhin im Tresor.", "个失败，仍在保险库中。", "件は失敗し、保管庫に残ります。"),
    "file dicadangkan. Jika memakai Drive, tunggu hingga sinkronisasi selesai." to listOf("files backed up. If using Drive, wait for sync to finish.", "archivos respaldados. Si usas Drive, espera a que se sincronice.", "Dateien gesichert. Bei Drive die Synchronisierung abwarten.", "个文件已备份。使用云端硬盘时请等待同步完成。", "件をバックアップしました。ドライブの同期完了をお待ちください。"),
    "Pemulihan selesai." to listOf("Restore complete.", "Restauración completa.", "Wiederherstellung abgeschlossen.", "恢复完成。", "復元完了。"),
    "file dipulihkan" to listOf("files restored", "archivos restaurados", "Dateien wiederhergestellt", "个文件已恢复", "件を復元しました"),
    "dilewati (sudah ada atau tidak valid)." to listOf("skipped (duplicate or invalid).", "omitidos (duplicados o no válidos).", "übersprungen (doppelt oder ungültig).", "个已跳过（重复或无效）。", "件をスキップ（重複または無効）。"),
    "file asli belum terhapus (lokasinya tidak mengizinkan). Hapus manual lewat Galeri/File." to listOf("originals could not be deleted. Delete manually in Gallery or Files.", "originales sin borrar. Elimínalos en Galería o Archivos.", "Originale nicht gelöscht. Manuell in Galerie oder Dateien löschen.", "个原文件无法删除。请在图库或文件管理器中手动删除。", "件の元ファイルを削除できません。ギャラリーなどで手動で削除してください。"),
    "file disalin." to listOf("files copied.", "archivos copiados.", "Dateien kopiert.", "个文件已复制。", "件をコピーしました。"),
    "file dipindahkan." to listOf("files moved.", "archivos movidos.", "Dateien verschoben.", "个文件已移动。", "件を移動しました。"),
    "file akan dipindahkan ke Sampah selama 30 hari." to listOf("files will stay in trash for 30 days.", "archivos se conservarán en la papelera 30 días.", "Dateien bleiben 30 Tage im Papierkorb.", "个文件将移至回收站并保留 30 天。", "件をゴミ箱に移し、30 日間保管します。"),
    "Hapus %d folder?" to listOf("Delete %d folders?", "¿Eliminar %d carpetas?", "%d Ordner löschen?", "删除 %d 个文件夹？", "%d 個のフォルダを削除しますか？"),
    "Terlalu banyak percobaan. Coba lagi dalam %d detik" to listOf("Too many attempts. Try again in %d seconds", "Demasiados intentos. Reintenta en %d segundos", "Zu viele Versuche. In %d Sekunden erneut versuchen", "尝试次数过多。请在 %d 秒后重试", "試行回数が多すぎます。%d 秒後に再試行してください"),
    "Tidak ada file yang cocok dengan “%s”. Coba kata lain atau ubah filter jenis." to listOf("No matches for “%s”. Try another term or filter.", "Sin resultados para «%s». Prueba otra palabra o filtro.", "Keine Treffer für „%s“. Anderen Begriff oder Filter versuchen.", "未找到“%s”。请更改搜索词或筛选条件。", "「%s」に一致する結果はありません。キーワードかフィルターを変更してください。"),
    "%d kelompok · %d file. Isi file bisa berbeda." to listOf("%d groups · %d files. Contents may differ.", "%d grupos · %d archivos. El contenido puede variar.", "%d Gruppen · %d Dateien. Inhalte können abweichen.", "%d 组 · %d 个文件。内容可能不同。", "%d グループ · %d 件。内容が異なる場合があります。"),
    "Pindahkan %d file ke Sampah?" to listOf("Move %d files to trash?", "¿Mover %d archivos a la papelera?", "%d Dateien in den Papierkorb verschieben?", "将 %d 个文件移至回收站？", "%d 件をゴミ箱に移動しますか？"),
    "Menyambungkan…" to listOf("Connecting…", "Conectando…", "Verbinden…", "连接中…", "接続中…"),
    "Menunggu konfirmasi penerima…" to listOf("Awaiting confirmation…", "Esperando confirmación…", "Warte auf Bestätigung…", "等待确认…", "確認待ち…"),
    "Menunggu pengirim · 120 detik" to listOf("Waiting for sender · 120 s", "Esperando al remitente · 120 s", "Warte auf Sender · 120 s", "等待发送方 · 120 秒", "送信者を待機中 · 120 秒"),
    "Permintaan ditolak." to listOf("Request declined.", "Solicitud rechazada.", "Anfrage abgelehnt.", "请求被拒绝。", "拒否されました。"),
    "Salinan sementara dibuang." to listOf("Temporary copy discarded.", "Copia temporal eliminada.", "Temporäre Kopie verworfen.", "临时副本已删除。", "一時コピーを削除しました。"),
    "Mencari penerima di sekitar…" to listOf("Finding nearby receivers…", "Buscando destinatarios…", "Empfänger in der Nähe suchen…", "正在搜索附近的接收方…", "近くの受信者を検索中…"),
    "Mencocokkan ID Astra Vault…" to listOf("Checking Astra Vault IDs…", "Verificando ID de Astra Vault…", "Astra Vault-IDs prüfen…", "正在核对 Astra Vault ID…", "Astra Vault ID を確認中…"),
    "Belum ditemukan. Pastikan penerima membuka Terima dan mengizinkan perangkat terlihat. Di Android lama, aktifkan Lokasi." to listOf("No results. Ask the receiver to open Receive and allow discovery. On older Android, enable Location.", "Sin resultados. Abre Recibir y permite la visibilidad en el otro dispositivo. En Android antiguo activa Ubicación.", "Kein Treffer. Empfänger muss Empfangen öffnen und Sichtbarkeit erlauben. Bei älterem Android Standort aktivieren.", "未找到。请接收方打开接收并允许被发现。旧版 Android 需开启定位。", "見つかりません。相手側で受信を開き、検出を許可してください。旧 Android では位置情報も有効にしてください。"),
    "Ketuk ID yang sesuai dan cocokkan alamat perangkat." to listOf("Tap the ID and verify the device address.", "Toca el ID y verifica la dirección.", "ID antippen und Geräteadresse prüfen.", "点击 ID 并核对设备地址。", "ID をタップして端末アドレスを確認してください。"),
    "Periksa izin perangkat sekitar." to listOf("Check nearby device permissions.", "Verifica los permisos de dispositivos cercanos.", "Berechtigungen für Geräte in der Nähe prüfen.", "检查附近设备权限。", "付近のデバイスの権限を確認してください。"),
    "Cari lagi" to listOf("Search again", "Volver a buscar", "Erneut suchen", "重新搜索", "再検索"),
    "Belum ada file di brankas." to listOf("Vault empty.", "Bóveda vacía.", "Tresor leer.", "保险库为空。", "保管庫は空です。"),
    "Pilih maksimal 50 file · 512 MiB. Penerima mendapatkan salinan yang bisa dibuka." to listOf("Up to 50 files · 512 MiB. The recipient gets a readable copy.", "Máximo 50 archivos · 512 MiB. El destinatario recibirá una copia legible.", "Max. 50 Dateien · 512 MiB. Der Empfänger erhält eine lesbare Kopie.", "最多 50 个文件 · 512 MiB。接收方将获得可读取的副本。", "最大 50 件 · 512 MiB。相手に閲覧可能なコピーが届きます。"),
    "Ukuran pilihan melebihi 512 MiB." to listOf("Selection exceeds 512 MiB.", "La selección supera 512 MiB.", "Auswahl über 512 MiB.", "已超过 512 MiB。", "512 MiB を超えています。"),
    "Bluetooth tidak tersedia" to listOf("Bluetooth unavailable", "Bluetooth no disponible", "Bluetooth nicht verfügbar", "蓝牙不可用", "Bluetooth が利用できません"),
    "Sesi dihentikan." to listOf("Session ended.", "Sesión finalizada.", "Sitzung beendet.", "会话结束。", "セッション終了。"),
    "Transfer ditolak, terputus, atau waktu habis. Periksa Bluetooth dan ruang kosong, lalu coba lagi." to listOf("Transfer failed. Check Bluetooth and free space, then retry.", "Error de transferencia. Comprueba Bluetooth y el espacio libre y reintenta.", "Übertragung fehlgeschlagen. Bluetooth und Speicher prüfen und erneut versuchen.", "传输失败。请检查蓝牙和可用空间后重试。", "転送失敗。Bluetooth と空き容量を確認して再試行してください。"),
    "Berikan izin Bluetooth di setelan aplikasi untuk melanjutkan." to listOf("Allow Bluetooth in app settings to continue.", "Permite Bluetooth en los ajustes de la aplicación.", "Bluetooth in den App-Einstellungen erlauben.", "请在应用设置中允许蓝牙。", "アプリ設定で Bluetooth を許可してください。"),
    "Izinkan perangkat terlihat untuk menerima." to listOf("Allow discovery to receive files.", "Permite la visibilidad para recibir archivos.", "Sichtbarkeit zum Empfangen erlauben.", "请允许被发现以接收文件。", "受信には検出を許可してください。"),
    "Buat ID perangkat" to listOf("Create device ID", "Crear ID del dispositivo", "Geräte-ID erstellen", "创建设备 ID", "端末 ID を作成"),
    "ID · 2–12 huruf, angka, _ atau -" to listOf("ID · 2–12 letters, digits, _ or -", "ID · 2–12 letras, números, _ o -", "ID · 2–12 Buchstaben, Ziffern, _ oder -", "ID · 2–12 位字母、数字、_ 或 -", "ID · 英数字、_、- の 2～12 文字"),
    "Simpan ID" to listOf("Save ID", "Guardar ID", "ID speichern", "保存 ID", "ID を保存"),
    "Akses perangkat sekitar" to listOf("Nearby device access", "Acceso a dispositivos cercanos", "Geräte in der Nähe", "访问附近设备", "付近のデバイスへのアクセス"),
    "Bluetooth aktif" to listOf("Bluetooth on", "Bluetooth activado", "Bluetooth aktiv", "蓝牙已开启", "Bluetooth 有効"),
    "Aktifkan Bluetooth" to listOf("Enable Bluetooth", "Activar Bluetooth", "Bluetooth aktivieren", "启用蓝牙", "Bluetooth を有効にする"),
    "Nyalakan Bluetooth" to listOf("Turn on Bluetooth", "Encender Bluetooth", "Bluetooth einschalten", "打开蓝牙", "Bluetooth をオン"),
    "ID bisa sama. Cocokkan perangkat dan kode pemasangan Android di kedua ponsel." to listOf("IDs can match. Verify the devices and Android pairing code on both phones.", "Los ID pueden coincidir. Verifica los dispositivos y el código de vinculación en ambos teléfonos.", "IDs können gleich sein. Geräte und Kopplungscode auf beiden Handys prüfen.", "ID 可能重复。请核对两部手机的设备信息和配对码。", "ID が重複する場合があります。両端末で機器とペア設定コードを確認してください。"),
    "Terlihat selama 2 menit" to listOf("Visible for 2 minutes", "Visible por 2 minutos", "2 Minuten sichtbar", "可见 2 分钟", "2 分間検出可能"),
    "Terima file" to listOf("Receive files", "Recibir archivos", "Dateien empfangen", "接收文件", "ファイルを受信"),
    "Tolak" to listOf("Decline", "Rechazar", "Ablehnen", "拒绝", "拒否"),
    "Simpan ke brankas" to listOf("Save to vault", "Guardar en bóveda", "Im Tresor speichern", "保存到保险库", "保管庫に保存"),
    "Buang salinan sementara" to listOf("Discard temporary copy", "Eliminar copia temporal", "Temporäre Kopie verwerfen", "删除临时副本", "一時コピーを破棄"),
    "Lindungi paket" to listOf("Protect package", "Proteger paquete", "Paket schützen", "保护文件包", "パッケージを保護"),
    "Gunakan password khusus dan beri tahu penerima secara terpisah. Paket menyertakan nama folder asal." to listOf("Use a dedicated password and share it separately. The package includes original folder names.", "Usa una contraseña exclusiva y compártela por separado. El paquete incluye los nombres de las carpetas originales.", "Eigenes Passwort verwenden und getrennt mitteilen. Das Paket enthält die ursprünglichen Ordnernamen.", "请使用专用密码并单独告知接收方。文件包包含原文件夹名称。", "専用のパスワードを別途伝えてください。元のフォルダ名も含まれます。"),
    "Pilih Quick Share" to listOf("Choose Quick Share", "Elegir Quick Share", "Quick Share wählen", "选择 Quick Share", "Quick Share を選択"),
    "Tidak dapat berbagi paket" to listOf("Cannot share package", "No se puede compartir", "Teilen nicht möglich", "无法分享", "共有できません"),
    "Kirim ke @%s" to listOf("Send to @%s", "Enviar a @%s", "An @%s senden", "发送给 @%s", "@%s に送信"),
    "Menunggu persetujuan @%s…" to listOf("Waiting for @%s…", "Esperando a @%s…", "Warte auf @%s…", "等待 @%s 确认…", "@%s の承認待ち…"),
    "Mengirim" to listOf("Sending", "Enviando", "Senden", "发送中", "送信中"),
    "Menerima" to listOf("Receiving", "Recibiendo", "Empfangen", "接收中", "受信中"),
    "Semua file diterima @%s." to listOf("@%s received all files.", "@%s recibió todo.", "@%s hat alles empfangen.", "@%s 已收到所有文件。", "@%s がすべて受信しました。"),
    "@%s sedang memilih file…" to listOf("@%s is selecting files…", "@%s está seleccionando archivos…", "@%s wählt Dateien aus…", "@%s 正在选择文件…", "@%s が選択中…"),
    "Terima dari @%s?" to listOf("Receive from @%s?", "¿Recibir de @%s?", "Von @%s empfangen?", "接收 @%s 的文件？", "@%s から受信しますか？"),
    "%d file diterima. Simpan ke folder baru di brankas?" to listOf("%d files received. Save in a new vault folder?", "%d archivos recibidos. ¿Guardar en una nueva carpeta de la bóveda?", "%d Dateien empfangen. In neuem Tresorordner speichern?", "已收到 %d 个文件。保存到保险库的新文件夹？", "%d 件受信。保管庫の新しいフォルダに保存しますか？"),
    "Tersimpan di %s" to listOf("Saved in %s", "Guardado en %s", "Gespeichert in %s", "已保存到 %s", "%s に保存しました"),
    "Kirim %d file" to listOf("Send %d files", "Enviar %d archivos", "%d Dateien senden", "发送 %d 个文件", "%d 件送信"),
    "Beri izin" to listOf("Grant access", "Dar permiso", "Zugriff erlauben", "授予权限", "許可する"),
    "Penyimpanan" to listOf("Storage", "Almacenamiento", "Speicher", "存储", "ストレージ"),
    "Sampul CBZ berhasil diperbarui" to listOf("CBZ cover updated", "Portada actualizada", "CBZ-Cover aktualisiert", "封面已更新", "表紙を更新しました"),
    "Gagal menyimpan sampul CBZ" to listOf("Cannot save CBZ cover", "No se pudo guardar la portada", "CBZ-Cover nicht gespeichert", "无法保存封面", "表紙を保存できません"),
    "File tidak dapat dibuka" to listOf("Cannot open file", "No se puede abrir el archivo", "Datei nicht lesbar", "无法打开文件", "ファイルを開けません"),
    "Putar layar" to listOf("Rotate screen", "Girar pantalla", "Bildschirm drehen", "旋转屏幕", "画面を回転"),
    "Animasi WebP, cubit untuk memperbesar" to listOf("Animated WebP, pinch to zoom", "WebP animado, pellizca para ampliar", "Animiertes WebP, mit zwei Fingern zoomen", "动态 WebP，双指缩放", "動く WebP、ピンチで拡大"),
    "Foto, cubit untuk memperbesar" to listOf("Photo, pinch to zoom", "Foto, pellizca para ampliar", "Foto, mit zwei Fingern zoomen", "照片，双指缩放", "写真、ピンチで拡大"),
    "Video tidak bisa diputar. Periksa izin dan format file." to listOf("Cannot play video. Check permissions and format.", "No se puede reproducir. Revisa permisos y formato.", "Wiedergabe nicht möglich. Rechte und Format prüfen.", "视频无法播放。请检查权限和格式。", "動画を再生できません。権限と形式を確認してください。"),
    "+10 dtk" to listOf("+10 s", "+10 s", "+10 s", "+10 秒", "+10 秒"),
    "-10 dtk" to listOf("-10 s", "-10 s", "-10 s", "-10 秒", "-10 秒"),
    "Mundur 10 detik" to listOf("Back 10 seconds", "Retroceder 10 segundos", "10 Sekunden zurück", "后退 10 秒", "10 秒戻る"),
    "Putar atau jeda" to listOf("Play or pause", "Reproducir o pausar", "Wiedergabe oder Pause", "播放或暂停", "再生または一時停止"),
    "Maju 10 detik" to listOf("Forward 10 seconds", "Avanzar 10 segundos", "10 Sekunden vor", "前进 10 秒", "10 秒進む"),
    "Ulangi video" to listOf("Loop video", "Repetir vídeo", "Video wiederholen", "循环播放", "リピート"),
    "Bisukan" to listOf("Mute", "Silenciar", "Stummschalten", "静音", "ミュート"),
    "Layar penuh / landscape" to listOf("Full screen / landscape", "Pantalla completa / horizontal", "Vollbild / Querformat", "全屏 / 横屏", "全画面 / 横向き"),
    "Pilih sampul komik" to listOf("Choose comic cover", "Elegir portada", "Comic-Cover auswählen", "选择漫画封面", "表紙を選択"),
    "Ketuk halaman yang ingin dijadikan sampul." to listOf("Tap a page to use as the cover.", "Toca la página que usarás como portada.", "Seite als Cover antippen.", "点按要设为封面的页面。", "表紙にするページをタップしてください。"),
    "Jadikan sampul" to listOf("Set as cover", "Usar como portada", "Als Cover festlegen", "设为封面", "表紙に設定"),
    "Arsip tidak berisi gambar, rusak, atau terkunci" to listOf("Archive is empty, damaged or locked", "Archivo vacío, dañado o bloqueado", "Archiv leer, beschädigt oder gesperrt", "压缩包无图片、已损坏或已锁定", "画像がないか、破損またはロックされています"),
    "Membuka komik…" to listOf("Opening comic…", "Abriendo cómic…", "Comic wird geöffnet…", "正在打开漫画…", "漫画を開いています…"),
    "Arsip tidak dapat dibuka kembali." to listOf("Cannot reopen archive.", "No se puede volver a abrir el archivo.", "Archiv lässt sich nicht erneut öffnen.", "无法重新打开压缩包。", "アーカイブを再度開けません。"),
    "Menyimpan halaman komik" to listOf("Saving comic pages", "Guardando páginas", "Comicseiten speichern", "正在保存漫画页面", "ページを保存中"),
    "Simpan gambar di luar brankas" to listOf("Save images outside the vault", "Guardar imágenes fuera de la bóveda", "Bilder außerhalb des Tresors speichern", "将图片保存到保险库外", "保管庫の外に画像を保存"),
    "Buka kunci perpindahan file" to listOf("Allow switching files", "Permitir cambiar de archivo", "Dateiwechsel erlauben", "允许切换文件", "ファイル切替を許可"),
    "Kunci perpindahan file" to listOf("Lock file switching", "Bloquear cambio de archivo", "Dateiwechsel sperren", "锁定文件切换", "ファイル切替をロック"),
    "Simpan halaman" to listOf("Save page", "Guardar página", "Seite speichern", "保存页面", "ページを保存"),
    "Komik sebelumnya" to listOf("Previous comic", "Cómic anterior", "Vorheriger Comic", "上一部漫画", "前の漫画"),
    "Komik berikutnya" to listOf("Next comic", "Cómic siguiente", "Nächster Comic", "下一部漫画", "次の漫画"),
    "Coba lagi" to listOf("Retry", "Reintentar", "Erneut versuchen", "重试", "再試行"),
    "PDF rusak atau dilindungi kata sandi." to listOf("PDF damaged or password protected.", "PDF dañado o protegido con contraseña.", "PDF beschädigt oder passwortgeschützt.", "PDF 已损坏或有密码保护。", "PDF が破損しているかパスワードで保護されています。"),
    "Halaman gagal dimuat." to listOf("Failed to load page.", "Error al cargar la página.", "Seite konnte nicht geladen werden.", "页面加载失败。", "読み込みに失敗しました。"),
    "Selanjutnya" to listOf("Next", "Siguiente", "Weiter", "下一页", "次へ"),
    "Halaman" to listOf("Page", "Página", "Seite", "页码", "ページ"),
    "Semua halaman" to listOf("All pages", "Todas las páginas", "Alle Seiten", "全部页面", "全ページ"),
    "halaman" to listOf("pages", "páginas", "Seiten", "页", "ページ"),
    "halaman disimpan" to listOf("pages saved", "páginas guardadas", "Seiten gespeichert", "页已保存", "ページを保存しました"),
    "Penyimpanan terhenti." to listOf("Saving stopped.", "Se detuvo el guardado.", "Speichern gestoppt.", "保存已停止。", "保存を中断しました。"),
    "Halaman %d tidak dapat dibuka" to listOf("Cannot open page %d", "No se puede abrir la página %d", "Seite %d lässt sich nicht öffnen", "无法打开第 %d 页", "%d ページを開けません"),
    "Memuat halaman %d…" to listOf("Loading page %d…", "Cargando página %d…", "Seite %d wird geladen…", "正在加载第 %d 页…", "%d ページを読み込み中…"),
    "Aplikasi sudah menggunakan versi terbaru." to listOf("The app is up to date.", "La aplicación está actualizada.", "Die App ist aktuell.", "已是最新版本。", "最新版です。"),
    "Dimensi gambar tidak terbaca." to listOf("Cannot read image dimensions.", "Dimensiones ilegibles.", "Bildgröße nicht lesbar.", "无法读取尺寸。", "画像サイズを取得できません。"),
    "Resolusi gambar melebihi 100 megapiksel." to listOf("Image exceeds 100 megapixels.", "Imagen superior a 100 megapíxeles.", "Bild über 100 Megapixel.", "图像超过 1 亿像素。", "画像が 1 億画素を超えています。"),
    "Format WebP tidak valid." to listOf("Invalid WebP.", "WebP no válido.", "Ungültiges WebP.", "WebP 格式无效。", "無効な WebP です。"),
    "WebP tidak dapat didekode. Coba unduh ulang file asli." to listOf("WebP decoding failed. Download the original again.", "Error de WebP. Descarga el original de nuevo.", "WebP nicht lesbar. Original erneut laden.", "WebP 解码失败。请重新下载原文件。", "WebP を読み込めません。再ダウンロードしてください。"),
    "Perangkat tidak dapat memutar animasi WebP ini." to listOf("This device cannot play this WebP animation.", "El dispositivo no admite esta animación WebP.", "Gerät unterstützt diese WebP-Animation nicht.", "设备无法播放此 WebP 动画。", "この端末では WebP 動画を再生できません。"),
    "Dokumen melebihi 512 MiB." to listOf("Document exceeds 512 MiB.", "Documento superior a 512 MiB.", "Dokument über 512 MiB.", "文档超过 512 MiB。", "文書が 512 MiB を超えています。"),
    "Gambar melebihi 64 MiB." to listOf("Image exceeds 64 MiB.", "Imagen superior a 64 MiB.", "Bild über 64 MiB.", "图片超过 64 MiB。", "画像が 64 MiB を超えています。"),
    "File kosong. Coba unduh ulang." to listOf("Empty file. Download again.", "Archivo vacío. Descárgalo de nuevo.", "Leere Datei. Erneut herunterladen.", "空文件。请重新下载。", "空のファイルです。再ダウンロードしてください。"),
    "Pemutar WebP animasi memerlukan Android 9 atau lebih baru." to listOf("Animated WebP requires Android 9 or later.", "WebP animado requiere Android 9 o posterior.", "Animiertes WebP erfordert Android 9 oder neuer.", "WebP 动画需要 Android 9 或更高版本。", "動く WebP には Android 9 以降が必要です。"),
    "Arsip tidak berisi halaman gambar." to listOf("Archive contains no image pages.", "Archivo sin páginas de imágenes.", "Archiv enthält keine Bilder.", "压缩包中没有图片。", "画像がありません。"),
    "Format gambar tidak dikenali atau file rusak." to listOf("Unknown image format or damaged file.", "Formato desconocido o archivo dañado.", "Unbekanntes Format oder beschädigte Datei.", "图片格式未知或文件损坏。", "形式が不明か破損しています。"),
    "Izin baca ditolak. Bagikan ulang dari aplikasi asal." to listOf("Read access denied. Share again from the source app.", "Acceso denegado. Comparte de nuevo desde la aplicación original.", "Lesen verweigert. Erneut aus der Quell-App teilen.", "无读取权限。请从原应用重新分享。", "読み取れません。元のアプリから再共有してください。"),
    "File tidak tersedia. Simpan di perangkat lalu buka lagi." to listOf("File unavailable. Save locally and reopen.", "Archivo no disponible. Guárdalo y vuelve a abrirlo.", "Datei nicht verfügbar. Lokal speichern und erneut öffnen.", "文件不可用。请保存到本机后重新打开。", "端末に保存してから開き直してください。"),
    "Arsip CBZ tidak dapat dibaca." to listOf("Cannot read CBZ.", "No se puede leer el CBZ.", "CBZ nicht lesbar.", "无法读取 CBZ。", "CBZ を読み込めません。"),
    "Gagal membaca atau menyalin file. Periksa ruang penyimpanan." to listOf("Cannot read or copy. Check free space.", "Error de lectura o copia. Revisa el espacio libre.", "Lesen oder Kopieren fehlgeschlagen. Speicher prüfen.", "无法读取或复制。请检查可用空间。", "読み取りまたはコピー失敗。空き容量を確認してください。"),
    "File tidak didukung atau isi arsip tidak valid." to listOf("Unsupported file or invalid archive.", "Archivo incompatible o no válido.", "Datei nicht unterstützt oder Archiv ungültig.", "文件不受支持或压缩包无效。", "非対応のファイルまたは無効なアーカイブです。"),
    "Tidak dapat membuka tindakan ini." to listOf("Cannot open this action.", "Acción no disponible.", "Aktion nicht verfügbar.", "无法执行此操作。", "この操作を実行できません。"),
    "Gagal memeriksa versi" to listOf("Update check failed", "Error al buscar actualizaciones", "Updateprüfung fehlgeschlagen", "检查更新失败", "更新確認に失敗"),
    "Catatan rilis tersedia di situs Astra Vault." to listOf("Release notes are on the Astra Vault website.", "Consulta las novedades en el sitio de Astra Vault.", "Versionshinweise auf der Astra Vault-Website.", "请在 Astra Vault 网站查看更新说明。", "更新内容は Astra Vault サイトにあります。"),
    "Periksa koneksi atau buka situs resmi." to listOf("Check your connection or visit the official site.", "Revisa tu conexión o visita el sitio oficial.", "Verbindung prüfen oder offizielle Website öffnen.", "请检查网络或访问官网。", "接続を確認するか公式サイトをご覧ください。"),
    "SHA-256 dan tanda tangan terverifikasi." to listOf("SHA-256 and signature verified.", "SHA-256 y firma verificados.", "SHA-256 und Signatur geprüft.", "已验证 SHA-256 和签名。", "SHA-256 と署名を確認しました。"),
    "Situs Astra Vault" to listOf("Astra Vault website", "Sitio de Astra Vault", "Astra Vault-Website", "Astra Vault 网站", "Astra Vault 公式サイト"),
    "Unduhan atau verifikasi gagal. Coba lagi." to listOf("Download or verification failed. Retry.", "Error de descarga o verificación. Reintenta.", "Download oder Prüfung fehlgeschlagen. Erneut versuchen.", "下载或验证失败。请重试。", "ダウンロードまたは検証に失敗しました。再試行してください。"),
    "Izinkan instalasi, lalu ketuk Instal sekarang lagi." to listOf("Allow installation, then tap Install now again.", "Permite la instalación y vuelve a tocar Instalar ahora.", "Installation erlauben und erneut auf Jetzt installieren tippen.", "允许安装后再次点击立即安装。", "インストールを許可してから、再度「今すぐインストール」を押してください。"),
    "Instal sekarang" to listOf("Install now", "Instalar ahora", "Jetzt installieren", "立即安装", "今すぐインストール"),
    "Unduh APK" to listOf("Download APK", "Descargar APK", "APK herunterladen", "下载 APK", "APK をダウンロード"),
    "Pembaruan tidak dapat dibuka." to listOf("Cannot open update.", "No se puede abrir la actualización.", "Update lässt sich nicht öffnen.", "无法打开更新。", "更新を開けません。"),
    "Google Play tidak dapat diperiksa." to listOf("Cannot check Google Play.", "No se puede consultar Google Play.", "Google Play nicht erreichbar.", "无法检查 Google Play。", "Google Play を確認できません。"),
    "Tidak ada pembaruan langsung yang tersedia." to listOf("No immediate update available.", "Sin actualizaciones inmediatas.", "Kein sofortiges Update verfügbar.", "没有可立即安装的更新。", "すぐに適用できる更新はありません。"),
)

private val translations = additionalTranslations() + mapOf(
    "Simpan cadangan di lokasi terpisah dan periksa bahwa salinannya bisa dipulihkan." to listOf("Keep backups separately and test restoring a copy.", "Guarda las copias por separado y prueba la restauración.", "Sicherung separat speichern und Wiederherstellung testen.", "请单独保存备份并测试恢复。", "バックアップは別の場所に保存し、復元をテストしてください。"),
    "Bandingkan gambar sebelum menghapus. Durasi sama belum tentu berarti video sama. Pulihkan pilihan yang keliru dari Sampah." to listOf("Compare before deleting. Equal length alone does not prove a match. Restore mistakes from Trash.", "Compara antes de borrar. La duración no garantiza una copia. Recupera desde la papelera.", "Vor dem Löschen vergleichen. Gleiche Länge allein reicht nicht. Aus dem Papierkorb wiederherstellen.", "删除前先比较。时长相同不一定是同一个视频。可从回收站恢复。", "削除前に比較してください。同じ長さでも別の動画の場合があります。ゴミ箱から復元できます。"),
    "Pilih Utama atau folder. Centang file, kembali untuk memilih dari folder lain, lalu tekan Kirim. Berikan password secara terpisah." to listOf("Choose Main or a folder. Select files across folders and tap Send. Share the password separately.", "Elige Principal o una carpeta. Selecciona archivos y pulsa Enviar. Comparte la contraseña por separado.", "Dateien im Hauptbereich oder in Ordnern wählen und senden. Passwort separat teilen.", "选择主目录或文件夹。跨文件夹选择文件并发送。请另行分享密码。", "メインまたはフォルダでファイルを選び送信。パスワードは別途共有してください。"),
    "Cubit dengan dua jari untuk memperbesar tanpa jeda. Ketuk dua kali saat diperbesar untuk kembali." to listOf("Pinch to zoom during playback. Double tap to reset zoom.", "Amplía con dos dedos sin pausar. Toca dos veces para restablecer.", "Mit zwei Fingern beim Abspielen zoomen. Doppeltippen zum Zurücksetzen.", "双指缩放不会暂停播放。双击恢复。", "再生中にピンチで拡大し、ダブルタップで戻します。"),
    "Buka Folder saya, lalu pilih ikon urutan. Folder baru muncul di kiri sampai Beranda disegarkan atau ditinggalkan." to listOf("Tap Sort in My folders. New folders stay left until you refresh or leave Home.", "Pulsa Ordenar en Mis carpetas. Las nuevas quedan a la izquierda hasta actualizar o salir del inicio.", "In Meine Ordner sortieren. Neue Ordner bleiben bis zum Aktualisieren oder Verlassen links.", "在我的文件夹中排序。新文件夹会在刷新或离开首页前显示在左侧。", "マイフォルダで並べ替えます。新規フォルダは更新またはホームを離れるまで左に表示されます。"),
    "Ketuk pensil di kartu. Pilih video, atur awal dan durasi, lalu cubit atau geser pratinjau dan simpan." to listOf("Tap the pencil, pick a video and set its start and length. Pinch or drag, then save.", "Pulsa el lápiz, elige un vídeo y ajusta el inicio y la duración. Amplía o arrastra y guarda.", "Stift antippen, Video wählen, Start und Dauer einstellen. Mit zwei Fingern zoomen, verschieben und speichern.", "点击铅笔，选择视频并调整起点和时长。双指缩放或拖动后保存。", "鉛筆から動画を選び、開始位置と長さを調整。拡大や移動後に保存します。"),
    "Latar kartu" to listOf("Card background", "Fondo de tarjeta", "Kartenhintergrund", "卡片背景", "カードの背景"),
    "Panduan fitur & tips" to listOf("Guide & tips", "Guía y consejos", "Anleitung und Tipps", "功能指南与技巧", "使い方とヒント"),
    "File terbanyak" to listOf("Most files", "Más archivos", "Meiste Dateien", "文件最多", "ファイル数順"),
    "Terlama" to listOf("Oldest", "Más antiguos", "Älteste", "最早", "古い順"),
    "Terbaru" to listOf("Newest", "Más recientes", "Neueste", "最新", "新しい順"),
    "Pindahkan ke Sampah?" to listOf("Move to Trash?", "¿Mover a la papelera?", "In den Papierkorb verschieben?", "移至回收站？", "ゴミ箱に移動しますか？"),
    "Dilewati" to listOf("Skipped", "Omitidos", "Übersprungen", "已跳过", "スキップ"),
    "pasangan" to listOf("pairs", "pares", "Paare", "对", "組"),
    "Durasi" to listOf("Duration", "Duración", "Dauer", "时长", "長さ"),
    "Durasi sama" to listOf("Same duration", "Misma duración", "Gleiche Dauer", "时长相同", "同じ長さ"),
    "Mirip" to listOf("Similar", "Similares", "Ähnlich", "相似", "類似"),
    "Identik" to listOf("Identical", "Idénticos", "Identisch", "完全相同", "同一"),
    "Cari duplikat" to listOf("Find duplicates", "Buscar duplicados", "Duplikate finden", "查找重复项", "重複を検索"),
    "Tidak tersedia" to listOf("Unavailable", "No disponible", "Nicht verfügbar", "不可用", "利用不可"),
    "Penyimpanan internal" to listOf("Internal storage", "Almacenamiento interno", "Interner Speicher", "内部存储", "内部ストレージ"),
    "Selamat datang" to listOf("Welcome", "Te damos la bienvenida", "Willkommen", "欢迎", "ようこそ"),
    "File belum dicadangkan" to listOf("Files to back up", "Sin copia", "Noch zu sichern", "待备份文件", "未バックアップ"),
    "Backup penuh" to listOf("Full backup", "Copia completa", "Vollsicherung", "完整备份", "完全バックアップ"),
    "Belum ada catatan backup penuh." to listOf("No full backup recorded.", "Sin copia completa registrada.", "Noch keine Vollsicherung erfasst.", "暂无完整备份记录。", "完全バックアップの記録はありません。"),
    "Tidak ada file yang perlu dicadangkan." to listOf("No files need backing up.", "No hay archivos pendientes.", "Keine Dateien ausstehend.", "没有待备份的文件。", "未バックアップのファイルはありません。"),
    "Pilih file" to listOf("Choose file", "Elegir archivo", "Datei wählen", "选择文件", "ファイルを選択"),
    "Izinkan tangkap layar" to listOf("Allow screen capture", "Permitir capturas", "Aufnahmen erlauben", "允许截屏和录屏", "画面収録を許可"),
    "Saat aktif, isi brankas yang terbuka bisa terlihat dalam rekaman dan pratinjau aplikasi terbaru." to listOf("An unlocked vault can appear in recordings and recent apps.", "La bóveda abierta puede verse en grabaciones y aplicaciones recientes.", "Der offene Tresor kann in Aufnahmen und der App-Übersicht sichtbar sein.", "开启后，录屏和最近任务可显示已解锁的内容。", "録画や最近使ったアプリに保管庫の内容が表示されます。"),
    "Buat ID dan aktifkan Bluetooth di kedua perangkat. Pilih Terima di perangkat tujuan lalu cocokkan ID dan kode pemasangan sebelum mengirim." to listOf("Set an ID and turn on Bluetooth on both devices. Tap Receive on the destination and confirm the ID and pairing code.", "Crea un ID y activa Bluetooth en ambos dispositivos. Pulsa Recibir y confirma el ID y el código.", "Auf beiden Geräten ID festlegen und Bluetooth aktivieren. Empfangen auswählen und ID sowie Kopplungscode prüfen.", "在两台设备上创建 ID 并开启蓝牙。在接收设备上选择接收并核对 ID 和配对码。", "両端末で ID を作り Bluetooth をオンにします。受信側で受信を選び ID とペアリングコードを確認します。"),
    "Pilih file dan buat password paket. Di menu Android, pilih Quick Share dan gunakan QR jika tersedia. Sampaikan password secara terpisah. Batas kirim 50 file dan 512 MiB." to listOf("Choose up to 50 files (512 MiB total), set a password and select Quick Share. Use QR if available. Send the password separately.", "Elige hasta 50 archivos (512 MiB), crea una contraseña y usa Quick Share con QR si está disponible. Envía la contraseña aparte.", "Bis zu 50 Dateien (512 MiB) wählen, Passwort festlegen und Quick Share öffnen. QR falls verfügbar. Passwort separat senden.", "选择最多 50 个文件（共 512 MiB），设置密码后选择 Quick Share。可用时使用二维码。请单独发送密码。", "最大50件（合計512 MiB）を選び、パスワードを設定して Quick Share を選びます。可能なら QR を使い、パスワードは別途伝えてください。"),
    "Terima paket melalui Quick Share atau pindai QR pengirim dengan kamera. Setelah selesai, pilih file .dhikabak dan masukkan password dari pengirim." to listOf("Receive with Quick Share or scan the sender’s QR code. Select the .dhikabak file and enter the sender’s password.", "Recibe con Quick Share o escanea el QR. Selecciona el archivo .dhikabak e introduce la contraseña del remitente.", "Mit Quick Share empfangen oder QR-Code scannen. .dhikabak auswählen und Passwort eingeben.", "用 Quick Share 接收或扫描发送者的二维码。选择 .dhikabak 并输入对方提供的密码。", "Quick Share で受信するか QR コードを読み取り、.dhikabak を選んでパスワードを入力します。"),
    "Pilih bahasa" to listOf("Choose a language", "Elige un idioma", "Sprache wählen", "选择语言", "言語を選択"),
    "Lanjutkan" to listOf("Continue", "Continuar", "Weiter", "继续", "続ける"),
    "Gambar" to listOf("Images", "Imágenes", "Bilder", "图片", "画像"),
    "Video" to listOf("Videos", "Vídeos", "Videos", "视频", "動画"),
    "Selamat datang di Astra Vault" to listOf("Welcome to Astra Vault", "Te damos la bienvenida a Astra Vault", "Willkommen bei Astra Vault", "欢迎使用 Astra Vault", "Astra Vault へようこそ"),
    "Rayakan liburan dengan lebih seru dan menyenangkan!" to listOf("Make the holidays even more fun!", "¡Disfruta aún más de las fiestas!", "Genieße die Feiertage mit noch mehr Freude!", "祝你度过一个欢乐的假期！", "もっと楽しい休日を過ごそう！"),
    "Sebelumnya" to listOf("Previous", "Anterior", "Zurück", "上一个", "前へ"),
    "Berikutnya" to listOf("Next", "Siguiente", "Weiter", "下一个", "次へ"),
    "Bahasa" to listOf("Language", "Idioma", "Sprache", "语言", "言語"),
    "Beranda" to listOf("Home", "Inicio", "Start", "首页", "ホーム"),
    "Utama" to listOf("Main", "Principal", "Dateien", "主要", "メイン"),
    "Favorit" to listOf("Favorites", "Favoritos", "Favoriten", "收藏", "お気に入り"),
    "Setelan" to listOf("Settings", "Ajustes", "Optionen", "设置", "設定"),
    "Pengaturan" to listOf("Settings", "Ajustes", "Einstellungen", "设置", "設定"),
    "Tema gelap" to listOf("Dark theme", "Tema oscuro", "Dunkles Design", "深色主题", "ダークテーマ"),
    "Keamanan" to listOf("Security", "Seguridad", "Sicherheit", "安全", "セキュリティ"),
    "Ubah PIN" to listOf("Change PIN", "Cambiar PIN", "PIN ändern", "更改 PIN 码", "PIN を変更"),
    "Aktifkan Biometrik" to listOf("Biometric unlock", "Desbloqueo biométrico", "Biometrisch entsperren", "启用生物识别", "生体認証を使う"),
    "Kunci Otomatis" to listOf("Auto-lock", "Bloqueo automático", "Automatisch sperren", "自动锁定", "自動ロック"),
    "Langsung" to listOf("Now", "Ahora", "Sofort", "立即", "すぐ"),
    "1 menit" to listOf("1 min", "1 min", "1 Min.", "1 分钟", "1 分"),
    "5 menit" to listOf("5 min", "5 min", "5 Min.", "5 分钟", "5 分"),
    "File" to listOf("Files", "Archivos", "Dateien", "文件", "ファイル"),
    "Pindahkan file asli" to listOf("Move originals", "Mover originales", "Originale verschieben", "移动原始文件", "元のファイルを移動"),
    "Hapus file asli setelah berhasil diimpor." to listOf("Delete originals after successful import.", "Eliminar originales tras importarlos.", "Originale nach dem Import löschen.", "成功导入后删除原始文件。", "読み込み後に元のファイルを削除します。"),
    "Perbarui thumbnail" to listOf("Refresh thumbnails", "Actualizar miniaturas", "Vorschaubilder aktualisieren", "刷新缩略图", "サムネイルを更新"),
    "Segarkan pratinjau video dan komik. Sampul pilihan tetap tersimpan." to listOf("Refresh video and comic previews. Keep custom covers.", "Actualizar vistas previas sin cambiar las portadas.", "Vorschau für Videos und Comics erneuern. Eigene Cover bleiben erhalten.", "刷新视频和漫画预览，保留自定义封面。", "動画とマンガのプレビューを更新します。選択した表紙は保持されます。"),
    "Perbarui thumbnail?" to listOf("Refresh thumbnails?", "¿Actualizar miniaturas?", "Vorschaubilder aktualisieren?", "要刷新缩略图吗？", "サムネイルを更新しますか？"),
    "Perbarui" to listOf("Refresh", "Actualizar", "Aktualisieren", "刷新", "更新"),
    "Semua file & thumbnail dienkripsi AES-256 di penyimpanan privat aplikasi." to listOf("Files and thumbnails are encrypted with AES-256 in private app storage.", "Archivos y miniaturas cifrados con AES-256 en el almacenamiento privado.", "Dateien und Vorschaubilder werden im privaten App-Speicher mit AES-256 verschlüsselt.", "所有文件和缩略图均使用 AES-256 加密并存储在应用私有空间。", "ファイルとサムネイルは AES-256 で暗号化され、アプリ専用領域に保存されます。"),
    "Cadangan" to listOf("Backup", "Copia de seguridad", "Sicherung", "备份", "バックアップ"),
    "Buat Backup" to listOf("Create backup", "Crear copia", "Sicherung erstellen", "创建备份", "バックアップを作成"),
    "Simpan semua isi brankas ke satu file" to listOf("Save the vault in one file", "Guardar la caja fuerte en un archivo", "Tresor in einer Datei speichern", "将保险库的内容保存到一个文件", "保管庫の内容を1つのファイルに保存"),
    "Pulihkan Backup" to listOf("Restore backup", "Restaurar copia", "Sicherung wiederherstellen", "恢复备份", "バックアップを復元"),
    "Pulihkan isi brankas dari cadangan." to listOf("Restore the vault from a backup.", "Restaurar la caja fuerte desde una copia.", "Tresor aus einer Sicherung wiederherstellen.", "从备份恢复保险库内容。", "バックアップから保管庫を復元します。"),
    "Cadangan .dhikabak dilindungi password dan tidak menyertakan PIN. Cadangkan sebelum menghapus aplikasi." to listOf(".dhikabak backups are password protected and exclude the PIN. Back up before uninstalling.", "Las copias .dhikabak se protegen con contraseña y no incluyen el PIN. Crea una antes de desinstalar.", ".dhikabak-Sicherungen sind passwortgeschützt und enthalten keine PIN. Vor der Deinstallation sichern.", ".dhikabak 备份受密码保护，不包含 PIN 码。卸载前请先备份。", ".dhikabak はパスワードで保護され、PIN は含まれません。アンインストール前にバックアップしてください。"),
    "Tentang" to listOf("About", "Acerca de", "Info", "关于", "アプリ情報"),
    "Periksa Pembaruan" to listOf("Check for updates", "Buscar actualizaciones", "Nach Updates suchen", "检查更新", "アップデートを確認"),
    "Versi terpasang" to listOf("Installed version", "Versión instalada", "Installierte Version", "已安装版本", "現在のバージョン"),
    "PIN lama" to listOf("Current PIN", "PIN actual", "Aktuelle PIN", "原 PIN 码", "現在の PIN"),
    "PIN baru (6 digit)" to listOf("New PIN (6 digits)", "Nuevo PIN (6 dígitos)", "Neue PIN (6 Ziffern)", "新 PIN 码（6 位）", "新しい PIN（6桁）"),
    "Masukkan PIN" to listOf("Enter PIN", "Introduce el PIN", "PIN eingeben", "输入 PIN 码", "PIN を入力"),
    "Buat PIN baru (6 digit)" to listOf("Create a 6-digit PIN", "Crea un PIN de 6 dígitos", "Sechsstellige PIN erstellen", "创建 6 位 PIN 码", "6桁の PIN を作成"),
    "Ulangi PIN" to listOf("Repeat PIN", "Repite el PIN", "PIN wiederholen", "再次输入 PIN 码", "PIN を再入力"),
    "Buka Astra Vault dengan PIN atau biometrik" to listOf("Unlock Astra Vault with your PIN or biometrics", "Abre Astra Vault con tu PIN o biometría", "Astra Vault mit PIN oder Biometrie entsperren", "使用 PIN 码或生物识别解锁 Astra Vault", "PIN または生体認証で Astra Vault を開く"),
    "Buka Astra Vault dengan PIN" to listOf("Unlock Astra Vault with your PIN", "Abre Astra Vault con tu PIN", "Astra Vault mit PIN entsperren", "使用 PIN 码解锁 Astra Vault", "PIN で Astra Vault を開く"),
    "Biometrik kuat tidak tersedia" to listOf("Strong biometrics unavailable", "Biometría de clase 3 no disponible", "Starke Biometrie nicht verfügbar", "无法使用强生物识别", "強力な生体認証は利用できません"),
    "Pilih PIN 6 digit untuk melindungi file" to listOf("Choose a 6-digit PIN to protect your files", "Elige un PIN de 6 dígitos para proteger tus archivos", "Wähle eine sechsstellige PIN für deine Dateien", "选择 6 位 PIN 码保护文件", "ファイルを保護する6桁の PIN を設定"),
    "Masukkan kembali PIN yang baru dibuat" to listOf("Enter your new PIN again", "Vuelve a introducir tu PIN", "Neue PIN erneut eingeben", "请再次输入新 PIN 码", "新しい PIN をもう一度入力"),
    "Memeriksa PIN…" to listOf("Checking PIN…", "Comprobando PIN…", "PIN wird geprüft…", "正在验证 PIN 码…", "PIN を確認中…"),
    "Brankas saya" to listOf("My vault", "Mi caja fuerte", "Mein Tresor", "我的保险库", "マイ保管庫"),
    "Memuat koleksi…" to listOf("Loading…", "Cargando…", "Wird geladen…", "正在加载…", "読み込み中…"),
    "Cari file atau tag" to listOf("Search files or tags", "Buscar archivos o etiquetas", "Datei oder Tag suchen", "搜索文件或标签", "ファイルやタグを検索"),
    "Cari…" to listOf("Search…", "Buscar…", "Suche…", "搜索…", "検索…"),
    "Folder saya" to listOf("My folders", "Mis carpetas", "Meine Ordner", "我的文件夹", "マイフォルダ"),
    "Lihat semua" to listOf("View all", "Ver todo", "Alle anzeigen", "查看全部", "すべて表示"),
    "Buat folder" to listOf("New folder", "Nueva carpeta", "Neuer Ordner", "新建文件夹", "新規フォルダ"),
    "Media terbaru" to listOf("Recent media", "Multimedia reciente", "Letzte Medien", "最近的媒体", "最近のメディア"),
    "Semua" to listOf("All", "Todo", "Alle", "全部", "すべて"),
    "Foto" to listOf("Photos", "Fotos", "Fotos", "照片", "写真"),
    "Komik" to listOf("Comics", "Cómics", "Comics", "漫画", "マンガ"),
    "Di Luar Folder" to listOf("Main files", "Archivos sueltos", "Ohne Ordner", "未归类文件", "フォルダ外"),
    "Selamat pagi" to listOf("Good morning", "Buenos días", "Guten Morgen", "早上好", "おはようございます"),
    "Selamat siang" to listOf("Good afternoon", "Buenas tardes", "Guten Tag", "中午好", "こんにちは"),
    "Selamat sore" to listOf("Good afternoon", "Buenas tardes", "Guten Nachmittag", "下午好", "こんにちは"),
    "Selamat malam" to listOf("Good evening", "Buenas noches", "Guten Abend", "晚上好", "こんばんは"),
    "Selamat Hari Natal" to listOf("Merry Christmas", "Feliz Navidad", "Frohe Weihnachten", "圣诞快乐", "メリークリスマス"),
    "Selamat Tahun Baru" to listOf("Happy New Year", "Feliz Año Nuevo", "Frohes neues Jahr", "新年快乐", "明けましておめでとうございます"),
    "Belum ada folder" to listOf("No folders yet", "No hay carpetas", "Noch keine Ordner", "暂无文件夹", "フォルダがありません"),
    "Geser ke kanan untuk mengedit atau menghapus" to listOf("Swipe right to edit or delete", "Desliza a la derecha para editar o eliminar", "Zum Bearbeiten oder Löschen nach rechts wischen", "向右滑动即可编辑或删除", "右にスワイプして編集・削除"),
    "Belum ada file dalam kategori ini." to listOf("No files in this category.", "No hay archivos en esta categoría.", "Keine Dateien in dieser Kategorie.", "此类别暂无文件。", "このカテゴリにはファイルがありません。"),
    "Pulihkan dari backup" to listOf("Restore backup", "Restaurar copia", "Sicherung wiederherstellen", "从备份恢复", "バックアップから復元"),
    "Sampah" to listOf("Trash", "Papelera", "Papierkorb", "回收站", "ゴミ箱"),
    "Hapus semua" to listOf("Delete all", "Eliminar todo", "Alle löschen", "全部删除", "すべて削除"),
    "Hapus Semua" to listOf("Delete all", "Eliminar todo", "Alle löschen", "全部删除", "すべて削除"),
    "Tambah" to listOf("Add", "Añadir", "Hinzufügen", "添加", "追加"),
    "Tambahkan" to listOf("Add", "Añadir", "Hinzufügen", "添加", "追加"),
    "Tutup" to listOf("Close", "Cerrar", "Schließen", "关闭", "閉じる"),
    "Batal" to listOf("Cancel", "Cancelar", "Abbrechen", "取消", "キャンセル"),
    "Batalkan" to listOf("Cancel", "Cancelar", "Abbrechen", "取消", "キャンセル"),
    "Simpan" to listOf("Save", "Guardar", "Speichern", "保存", "保存"),
    "Kembali" to listOf("Back", "Volver", "Zurück", "返回", "戻る"),
    "Hapus" to listOf("Delete", "Eliminar", "Löschen", "删除", "削除"),
    "Pulihkan" to listOf("Restore", "Restaurar", "Wiederherstellen", "恢复", "復元"),
    "Sembunyikan" to listOf("Hide", "Ocultar", "Ausblenden", "隐藏", "非表示"),
    "Mengimpor file" to listOf("Importing files", "Importando archivos", "Dateien importieren", "正在导入文件", "ファイルを読み込み中"),
    "Impor berjalan" to listOf("Importing", "Importando", "Import läuft", "正在导入", "読み込み中"),
    "Memulihkan backup" to listOf("Restoring backup", "Restaurando copia", "Wiederherstellung", "正在恢复备份", "バックアップを復元中"),
    "Memperbarui backup" to listOf("Updating backup", "Actualizando copia", "Sicherung aktualisieren", "正在更新备份", "バックアップを更新中"),
    "Memindahkan file ke Downloads/Astra Vault" to listOf("Moving files to Downloads/Astra Vault", "Moviendo a Downloads/Astra Vault", "Verschieben nach Downloads/Astra Vault", "正在移至 Downloads/Astra Vault", "Downloads/Astra Vault に移動中"),
    "Jangan tutup aplikasi sampai selesai." to listOf("Keep the app open until finished.", "Mantén la aplicación abierta hasta que termine.", "App bis zum Abschluss geöffnet lassen.", "完成前请勿关闭应用。", "完了するまでアプリを閉じないでください。"),
    "Selesai" to listOf("Done", "Listo", "Fertig", "完成", "完了"),
    "Geser" to listOf("Swipe", "Deslizar", "Blättern", "横向滑动", "横読み"),
    "Gulir" to listOf("Scroll", "Desplazar", "Scrollen", "纵向滚动", "縦読み"),
    "Pratinjau" to listOf("Preview", "Vista previa", "Vorschau", "预览", "プレビュー"),
    "Pilih semua" to listOf("Select all", "Seleccionar todo", "Alle auswählen", "全选", "すべて選択"),
    "Kelola tag" to listOf("Manage tags", "Gestionar etiquetas", "Tags verwalten", "管理标签", "タグを管理"),
    "Keluarkan file" to listOf("Export files", "Exportar archivos", "Dateien exportieren", "导出文件", "ファイルを書き出す"),
    "Pindahkan file" to listOf("Move files", "Mover archivos", "Dateien verschieben", "移动文件", "ファイルを移動"),
    "Pindahkan ke Sampah" to listOf("Move to trash", "Mover a papelera", "In Papierkorb", "移至回收站", "ゴミ箱へ移動"),
    "Pindahkan ke" to listOf("Move to", "Mover a", "Verschieben nach", "移至", "移動先"),
    "Salin" to listOf("Copy", "Copiar", "Kopieren", "复制", "コピー"),
    "Ubah Nama" to listOf("Rename", "Renombrar", "Umbenennen", "重命名", "名前を変更"),
    "Informasi Folder" to listOf("Folder details", "Datos de carpeta", "Ordnerdetails", "文件夹信息", "フォルダ情報"),
    "Hapus Folder" to listOf("Delete folder", "Eliminar carpeta", "Ordner löschen", "删除文件夹", "フォルダを削除"),
    "Folder Baru" to listOf("New folder", "Nueva carpeta", "Neuer Ordner", "新建文件夹", "新規フォルダ"),
    "Nama folder" to listOf("Folder name", "Nombre de carpeta", "Ordnername", "文件夹名称", "フォルダ名"),
    "Ganti Nama" to listOf("Rename", "Renombrar", "Umbenennen", "重命名", "名前を変更"),
    "Ganti Nama Folder" to listOf("Rename folder", "Renombrar carpeta", "Ordner umbenennen", "重命名文件夹", "フォルダ名を変更"),
    "Hapus folder?" to listOf("Delete folder?", "¿Eliminar carpeta?", "Ordner löschen?", "删除文件夹？", "フォルダを削除しますか？"),
    "Ya, hapus" to listOf("Delete", "Eliminar", "Löschen", "确认删除", "削除する"),
    "Tidak" to listOf("No", "No", "Nein", "否", "いいえ"),
    "Isi folder akan dipindahkan ke Sampah selama 30 hari." to listOf("Contents will stay in trash for 30 days.", "El contenido permanecerá en la papelera 30 días.", "Der Inhalt bleibt 30 Tage im Papierkorb.", "文件夹内容将移至回收站并保留 30 天。", "フォルダの内容はゴミ箱に移動され、30日間保持されます。"),
    "Simpan ke folder" to listOf("Save to folder", "Guardar en carpeta", "In Ordner speichern", "保存至文件夹", "フォルダに保存"),
    "Buat folder baru" to listOf("Create folder", "Crear carpeta", "Ordner erstellen", "新建文件夹", "フォルダを作成"),
    "Ketik untuk mencari" to listOf("Type to search", "Escribe para buscar", "Zum Suchen tippen", "输入关键词搜索", "キーワードを入力"),
    "Tidak ada hasil" to listOf("No results", "Sin resultados", "Keine Ergebnisse", "无结果", "結果なし"),
    "Kirim" to listOf("Send", "Enviar", "Senden", "发送", "送信"),
    "Terima" to listOf("Receive", "Recibir", "Empfangen", "接收", "受信"),
    "Berbagi file" to listOf("Share files", "Compartir archivos", "Dateien teilen", "分享文件", "ファイルを共有"),
    "Urutkan" to listOf("Sort", "Ordenar", "Sortieren", "排序", "並べ替え"),
    "Informasi File" to listOf("File details", "Datos del archivo", "Dateidetails", "文件信息", "ファイル情報"),
    "dipilih" to listOf("selected", "seleccionados", "ausgewählt", "项已选", "件選択中"),
    "file" to listOf("files", "archivos", "Dateien", "个文件", "件のファイル"),
    "Belum ada file" to listOf("No files yet", "Sin archivos", "Noch keine Dateien", "暂无文件", "ファイルがありません"),
    "Belum ada foto" to listOf("No photos yet", "Sin fotos", "Noch keine Fotos", "暂无照片", "写真がありません"),
    "Belum ada video" to listOf("No videos yet", "Sin vídeos", "Noch keine Videos", "暂无视频", "動画がありません"),
    "Belum ada komik" to listOf("No comics yet", "Sin cómics", "Noch keine Comics", "暂无漫画", "マンガがありません"),
    "Tandai file dengan ikon hati supaya muncul di sini." to listOf("Tap the heart to add a favorite.", "Toca el corazón para añadir un favorito.", "Tippe auf das Herz, um Favoriten hinzuzufügen.", "点按心形图标添加收藏。", "ハートをタップしてお気に入りに追加できます。"),
    "Tekan Tambah untuk menyimpan file ke sini." to listOf("Tap Add to save files here.", "Pulsa Añadir para guardar archivos aquí.", "Tippe auf Hinzufügen, um hier Dateien zu speichern.", "点按添加将文件保存到此处。", "追加をタップしてファイルを保存できます。"),
    "Brankas masih kosong.\nTekan + untuk menambah foto, video, atau komik." to listOf("Your vault is empty.\nTap + to add photos, videos or comics.", "Tu caja fuerte está vacía.\nPulsa + para añadir fotos, vídeos o cómics.", "Dein Tresor ist leer.\nMit + kannst du Fotos, Videos und Comics hinzufügen.", "保险库为空。点击 + 添加照片、视频或漫画。", "保管庫は空です。＋で写真、動画、マンガを追加できます。"),
    "Sampah kosong" to listOf("Trash is empty", "Papelera vacía", "Papierkorb ist leer", "回收站为空", "ゴミ箱は空です"),
    "Kosongkan sampah?" to listOf("Empty trash?", "¿Vaciar papelera?", "Papierkorb leeren?", "清空回收站？", "ゴミ箱を空にしますか？"),
    "Hapus file terpilih?" to listOf("Delete selected files?", "¿Eliminar archivos seleccionados?", "Auswahl löschen?", "删除所选文件？", "選択したファイルを削除しますか？"),
    "Hapus permanen" to listOf("Delete permanently", "Eliminar para siempre", "Endgültig löschen", "永久删除", "完全に削除"),
    "file akan dihapus permanen dan tidak dapat dipulihkan." to listOf("files will be deleted permanently. This cannot be undone.", "archivos se eliminarán para siempre y no se podrán recuperar.", "Dateien werden unwiderruflich gelöscht.", "个文件将被永久删除且无法恢复。", "件のファイルが完全に削除されます。復元できません。"),
    "Hapus file?" to listOf("Delete file?", "¿Eliminar archivo?", "Datei löschen?", "删除文件？", "ファイルを削除しますか？"),
    "File akan dipindahkan ke Sampah selama 30 hari." to listOf("The file will stay in trash for 30 days.", "El archivo permanecerá en la papelera 30 días.", "Die Datei bleibt 30 Tage im Papierkorb.", "文件将移至回收站并保留 30 天。", "ファイルはゴミ箱に移動され、30日間保持されます。"),
    "Konfirmasi Hapus" to listOf("Confirm deletion", "Confirmar eliminación", "Löschen bestätigen", "确认删除", "削除の確認"),
    "Belum ada folder tujuan." to listOf("No destination folders yet.", "No hay carpetas de destino.", "Keine Zielordner vorhanden.", "暂无目标文件夹。", "移動先のフォルダがありません。"),
    "Pindahkan" to listOf("Move", "Mover", "Verschieben", "移动", "移動"),
    "File bisa dipulihkan dari menu Sampah." to listOf("Files can be restored from Trash.", "Puedes restaurar los archivos desde la papelera.", "Dateien können aus dem Papierkorb wiederhergestellt werden.", "可从回收站恢复文件。", "ゴミ箱から復元できます。"),
    "Cari nama file, folder, atau tag. Pilih beberapa foto lalu buka Kelola tag untuk menandainya sekaligus." to listOf("Search by file, folder or tag. Select multiple photos and choose Manage tags to tag them together.", "Busca por archivo, carpeta o etiqueta. Selecciona varias fotos y usa Gestionar etiquetas.", "Suche nach Datei, Ordner oder Tag. Markiere mehrere Fotos und wähle Tags verwalten.", "搜索文件、文件夹或标签。选择多张照片后点击管理标签可批量添加标签。", "ファイル、フォルダ、タグを検索できます。複数の写真を選び、タグを管理で一括設定できます。"),
    "hasil" to listOf("results", "resultados", "Ergebnisse", "个结果", "件の結果"),
    "Thumbnail video dan komik akan dibuat ulang saat terlihat. Proses berjalan di latar belakang." to listOf("Video and comic previews will refresh in the background when visible.", "Las vistas previas se actualizarán en segundo plano cuando estén visibles.", "Vorschaubilder werden beim Anzeigen im Hintergrund erneuert.", "视频和漫画缩略图将在显示时于后台重新生成。", "動画とマンガのサムネイルは表示時にバックグラウンドで更新されます。"),
    "Tanggal" to listOf("Date", "Fecha", "Datum", "日期", "日付"),
    "Nama" to listOf("Name", "Nombre", "Name", "名称", "名前"),
    "Ukuran" to listOf("Size", "Tamaño", "Größe", "大小", "サイズ"),
    "Jenis file" to listOf("File type", "Tipo de archivo", "Dateityp", "文件类型", "ファイル形式"),
    "Naik" to listOf("Ascending", "Ascendente", "Aufsteigend", "升序", "昇順"),
    "Turun" to listOf("Descending", "Descendente", "Absteigend", "降序", "降順"),
    "Intensitas warna" to listOf("Color intensity", "Intensidad del color", "Farbintensität", "色彩强度", "色の強さ"),
    "Kecerahan" to listOf("Brightness", "Brillo", "Helligkeit", "亮度", "明るさ"),
    "Ketajaman" to listOf("Sharpness", "Nitidez", "Schärfe", "锐度", "シャープネス"),
    "Terlama dulu" to listOf("Oldest first", "Más antiguos primero", "Älteste zuerst", "最早优先", "古い順"),
    "Terbaru dulu" to listOf("Newest first", "Más recientes primero", "Neueste zuerst", "最新优先", "新しい順"),
    "Terkecil dulu" to listOf("Smallest first", "Más pequeños primero", "Kleinste zuerst", "最小优先", "小さい順"),
    "Terbesar dulu" to listOf("Largest first", "Más grandes primero", "Größte zuerst", "最大优先", "大きい順"),
    "Foto → Video → Komik" to listOf("Photos → Videos → Comics", "Fotos → Vídeos → Cómics", "Fotos → Videos → Comics", "照片 → 视频 → 漫画", "写真 → 動画 → マンガ"),
    "Komik → Video → Foto" to listOf("Comics → Videos → Photos", "Cómics → Vídeos → Fotos", "Comics → Videos → Fotos", "漫画 → 视频 → 照片", "マンガ → 動画 → 写真"),
    "Pisahkan dengan koma" to listOf("Separate with commas", "Separar con comas", "Mit Kommas trennen", "用逗号分隔", "カンマ区切り"),
    "Hapus tag ini" to listOf("Remove these tags", "Quitar etiquetas", "Tags entfernen", "移除这些标签", "このタグを削除"),
    "Tag gagal disimpan." to listOf("Could not save tags.", "No se pudieron guardar las etiquetas.", "Tags konnten nicht gespeichert werden.", "标签保存失败。", "タグを保存できませんでした。"),
    "Tag terpasang" to listOf("Current tags", "Etiquetas actuales", "Vorhandene Tags", "已添加的标签", "設定済みのタグ"),
    "Belum ada tag" to listOf("No tags yet", "Sin etiquetas", "Noch keine Tags", "暂无标签", "タグなし"),
    "Tag tidak dapat dimuat" to listOf("Cannot load tags", "Error al cargar las etiquetas", "Tags konnten nicht geladen werden", "无法加载标签", "タグを読み込めません"),
    "folder" to listOf("folders", "carpetas", "Ordner", "个文件夹", "個のフォルダ"),
)

internal fun tr(key: String, language: String = uiLanguage): String {
    val index = when (language) {
        "en" -> 0
        "es" -> 1
        "de" -> 2
        "zh" -> 3
        "ja" -> 4
        else -> return key
    }
    return translations[key]?.get(index) ?: key
}
