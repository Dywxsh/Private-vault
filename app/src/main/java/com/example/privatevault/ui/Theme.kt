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
import androidx.compose.ui.graphics.Brush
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
val Bg get() = tone(0xFFF4FAFE, 0xFF0D1922)
val Card get() = tone(0xFFEAF3FA, 0xFF192A36)
val Card2 get() = tone(0xFFD2E5F1, 0xFF263C4A)
val Line get() = tone(0xFF96B6CA, 0xFF496272)
val Accent get() = tone(0xFF006A96, 0xFF83D4FC)
val Muted get() = tone(0xFF455F70, 0xFFB6CADA)

/** Tandai bahwa aplikasi sengaja keluar sebentar (mis. membuka pemilih file) agar tidak ikut terkunci saat kembali. */
object ExternalFlow { @Volatile var active = false }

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
    SettingCard(tr("Bahasa"), Icons.Default.Language, "Ubah bahasa tampilan tanpa mengubah nama file atau folder.",
        action = { open = true }, trailing = {
            Text(languages.getValue(uiLanguage).second, color = Muted, fontSize = 12.sp)
        })
    if (open) androidx.compose.ui.window.Dialog(
        onDismissRequest = { open = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) { LanguagePicker(onCancel = { open = false }, done = { open = false }) }
}

@Composable
internal fun LanguagePicker(onCancel: (() -> Unit)? = null, done: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(uiLanguage) }
    Surface(Modifier.fillMaxSize(), color = Bg) {
        BoxWithConstraints(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            val compact = maxHeight < 520.dp
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF112F50), Color(0xFF006D96))))) {
                    Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 8.dp else 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!compact) {
                            Image(painterResource(com.example.privatevault.R.drawable.dhika_holiday), null,
                                Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)))
                            Text("Dhika App", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                                modifier = Modifier.padding(vertical = 6.dp))
                        }
                        Text(tr("Pilih bahasa", selected), color = Color.White, fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 48.dp, vertical = 4.dp))
                    }
                    if (onCancel != null) IconButton(onCancel) {
                        Icon(Icons.Default.ArrowBack, tr("Kembali"), tint = Color.White)
                    }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(18.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    languages.forEach { (code, option) ->
                        val active = selected == code
                        val shape = RoundedCornerShape(18.dp)
                        Row(Modifier.fillMaxWidth().clip(shape).background(if (active) Card2 else Card)
                            .border(if (active) 2.dp else 1.dp, if (active) Accent else Line.copy(.54f), shape)
                            .selectable(active, role = Role.RadioButton) { selected = code }
                            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(option.first, fontSize = 21.sp)
                            Text(option.second, Modifier.weight(1f).padding(horizontal = 14.dp),
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                            RadioButton(selected = active, onClick = null)
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp)).background(glassBrush)
                    .border(1.dp, Line, RoundedCornerShape(28.dp)).padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(languages.getValue(selected).first, Modifier.padding(horizontal = 10.dp), fontSize = 20.sp)
                    Text(languages.getValue(selected).second, Modifier.weight(1f), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    Button(onClick = {
                    ctx.getSharedPreferences("appearance", 0).edit().putString("language", selected).apply()
                    uiLanguage = selected
                    done()
                }, shape = RoundedCornerShape(22.dp), modifier = Modifier.heightIn(min = 46.dp)) {
                    Text(tr(if (onCancel == null) "Lanjutkan" else "Simpan", selected), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private val translations = mapOf(
    "File belum dicadangkan" to listOf("Files to back up", "Sin copia", "Noch zu sichern", "待备份文件", "未バックアップ"),
    "Backup penuh" to listOf("Full backup", "Copia completa", "Vollsicherung", "完整备份", "完全バックアップ"),
    "Belum ada catatan backup penuh." to listOf("No full backup recorded.", "Sin copia completa registrada.", "Noch keine Vollsicherung erfasst.", "暂无完整备份记录。", "完全バックアップの記録はありません。"),
    "Tidak ada file yang perlu dicadangkan." to listOf("No files need backing up.", "No hay archivos pendientes.", "Keine Dateien ausstehend.", "没有待备份的文件。", "未バックアップのファイルはありません。"),
    "Pilih file" to listOf("Choose file", "Elegir archivo", "Datei wählen", "选择文件", "ファイルを選択"),
    "Izinkan tangkapan dan rekaman layar" to listOf("Allow screenshots and recording", "Permitir capturas y grabación", "Screenshots und Aufnahmen erlauben", "允许截屏和录屏", "スクリーンショットと録画を許可"),
    "Gunakan warna yang lebih redup saat membaca dalam gelap." to listOf("Use dimmer colors in low light.", "Usa colores suaves con poca luz.", "Gedämpfte Farben bei wenig Licht.", "在弱光下使用深色界面。", "暗い場所で画面の色を抑えます。"),
    "Saat aktif, isi brankas yang terbuka bisa terlihat dalam rekaman dan pratinjau aplikasi terbaru." to listOf("An unlocked vault can appear in recordings and recent apps.", "La bóveda abierta puede verse en grabaciones y aplicaciones recientes.", "Der offene Tresor kann in Aufnahmen und der App-Übersicht sichtbar sein.", "开启后，录屏和最近任务可显示已解锁的内容。", "録画や最近使ったアプリに保管庫の内容が表示されます。"),
    "Masukkan PIN lama lalu pilih empat angka baru. PIN berbeda dari password backup." to listOf("Enter your old PIN and choose four new digits. The backup password is separate.", "Introduce tu PIN anterior y elige cuatro dígitos nuevos. La contraseña de copia es independiente.", "Alte PIN eingeben und vier neue Ziffern wählen. Das Backup-Passwort ist separat.", "输入旧 PIN 并设置四位新 PIN。备份密码是独立的。", "古い PIN を入力して新しい4桁の PIN を選びます。バックアップのパスワードとは別です。"),
    "Buka brankas menggunakan biometrik yang terdaftar di perangkat ini. PIN tetap bisa digunakan." to listOf("Unlock with registered biometrics or your PIN.", "Usa la biometría registrada o el PIN.", "Mit registrierten biometrischen Daten oder PIN entsperren.", "使用已注册的生物识别信息或 PIN 解锁。", "登録済みの生体認証または PIN で解除できます。"),
    "Tentukan kapan brankas kembali terkunci setelah kamu meninggalkan aplikasi." to listOf("Choose how soon the vault locks after you leave the app.", "Elige cuándo se bloquea la bóveda al salir.", "Sperrzeit nach Verlassen der App wählen.", "设置退出应用后的锁定时间。", "アプリを離れてからロックするまでの時間を選びます。"),
    "Ubah bahasa tampilan tanpa mengubah nama file atau folder." to listOf("Change the display language without renaming files or folders.", "Cambia el idioma sin cambiar los nombres de archivos ni carpetas.", "Die Sprache ändern, ohne Dateien oder Ordner umzubenennen.", "更改显示语言不会改变文件或文件夹名称。", "表示言語を変更してもファイルやフォルダの名前は変わりません。"),
    "Periksa versi terbaru dan ikuti petunjuk pemasangan." to listOf("Check for a new version and follow the installation steps.", "Busca la última versión y sigue los pasos de instalación.", "Nach Updates suchen und den Installationshinweisen folgen.", "检查新版本并按照提示安装。", "最新版を確認し、手順に従ってインストールします。"),
    "Pilih file .dhikabak dan masukkan password yang digunakan saat membuatnya. File bernama sama dengan isi berbeda akan diberi nomor." to listOf("Choose a .dhikabak file and enter its password. Different files with matching names get a number.", "Elige el archivo .dhikabak e introduce su contraseña. Se numeran los archivos distintos con el mismo nombre.", ".dhikabak auswählen und Passwort eingeben. Bei gleichem Namen und unterschiedlichem Inhalt wird eine Nummer angehängt.", "选择 .dhikabak 并输入密码。内容不同的同名文件会自动编号。", ".dhikabak を選びパスワードを入力します。同名で内容が異なる場合は番号が付きます。"),
    "Belum ada catatan backup penuh di perangkat ini. Semua file aktif dihitung sampai backup penuh pertama berhasil. Backup folder saja tidak mengubah angka ini." to listOf("All active files count until a full backup succeeds. Folder backups do not reset this count.", "Se cuentan todos los archivos hasta completar una copia completa. Las copias parciales no cambian la cifra.", "Bis zur ersten Vollsicherung zählen alle Dateien. Ordnersicherungen ändern die Anzahl nicht.", "首次完整备份成功前会统计所有活动文件。文件夹备份不会重置计数。", "完全バックアップが成功するまで全ファイルが対象です。フォルダ単位のバックアップではリセットされません。"),
    "File baru, berpindah, atau berubah sejak backup penuh terakhir. Backup folder saja tidak mengubah angka ini. Status ini tidak memeriksa apakah arsip masih tersedia di lokasi tujuan." to listOf("New, moved or changed files since the last full backup. Folder backups do not reset this count. Archive availability is not checked.", "Archivos nuevos, movidos o modificados desde la última copia completa. Las copias parciales no reinician el contador. No se comprueba si el archivo sigue disponible.", "Neue, verschobene oder geänderte Dateien seit der letzten Vollsicherung. Teilbackups ändern die Zahl nicht. Die Verfügbarkeit des Archivs wird nicht geprüft.", "上次完整备份后新增、移动或修改的文件。文件夹备份不会重置计数。不检查备份是否仍然存在。", "前回の完全バックアップ以降に追加、移動、変更されたファイルです。部分バックアップではリセットされません。保存先の確認は行いません。"),
    "Buat ID dan aktifkan Bluetooth di kedua perangkat. Pilih Terima di perangkat tujuan lalu cocokkan ID dan kode pemasangan sebelum mengirim." to listOf("Set an ID and turn on Bluetooth on both devices. Tap Receive on the destination and confirm the ID and pairing code.", "Crea un ID y activa Bluetooth en ambos dispositivos. Pulsa Recibir y confirma el ID y el código.", "Auf beiden Geräten ID festlegen und Bluetooth aktivieren. Empfangen auswählen und ID sowie Kopplungscode prüfen.", "在两台设备上创建 ID 并开启蓝牙。在接收设备上选择接收并核对 ID 和配对码。", "両端末で ID を作り Bluetooth をオンにします。受信側で受信を選び ID とペアリングコードを確認します。"),
    "Pilih file dan buat password paket. Di menu Android, pilih Quick Share dan gunakan QR jika tersedia. Sampaikan password secara terpisah. Batas kirim 50 file dan 512 MiB." to listOf("Choose up to 50 files (512 MiB total), set a password and select Quick Share. Use QR if available. Send the password separately.", "Elige hasta 50 archivos (512 MiB), crea una contraseña y usa Quick Share con QR si está disponible. Envía la contraseña aparte.", "Bis zu 50 Dateien (512 MiB) wählen, Passwort festlegen und Quick Share öffnen. QR falls verfügbar. Passwort separat senden.", "选择最多 50 个文件（共 512 MiB），设置密码后选择 Quick Share。可用时使用二维码。请单独发送密码。", "最大50件（合計512 MiB）を選び、パスワードを設定して Quick Share を選びます。可能なら QR を使い、パスワードは別途伝えてください。"),
    "Terima paket melalui Quick Share atau pindai QR pengirim dengan kamera. Setelah selesai, pilih file .dhikabak dan masukkan password dari pengirim." to listOf("Receive with Quick Share or scan the sender’s QR code. Select the .dhikabak file and enter the sender’s password.", "Recibe con Quick Share o escanea el QR. Selecciona el archivo .dhikabak e introduce la contraseña del remitente.", "Mit Quick Share empfangen oder QR-Code scannen. .dhikabak auswählen und Passwort eingeben.", "用 Quick Share 接收或扫描发送者的二维码。选择 .dhikabak 并输入对方提供的密码。", "Quick Share で受信するか QR コードを読み取り、.dhikabak を選んでパスワードを入力します。"),
    "Pilih bahasa" to listOf("Choose a language", "Elige un idioma", "Sprache wählen", "选择语言", "言語を選択"),
    "Lanjutkan" to listOf("Continue", "Continuar", "Weiter", "继续", "続ける"),
    "Gambar" to listOf("Images", "Imágenes", "Bilder", "图片", "画像"),
    "Video" to listOf("Videos", "Vídeos", "Videos", "视频", "動画"),
    "Selamat datang di Dhika App" to listOf("Welcome to Dhika App", "Te damos la bienvenida a Dhika App", "Willkommen bei Dhika App", "欢迎使用 Dhika App", "Dhika App へようこそ"),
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
    "PIN baru (4 digit)" to listOf("New PIN (4 digits)", "Nuevo PIN (4 dígitos)", "Neue PIN (4 Ziffern)", "新 PIN 码（4 位）", "新しい PIN（4桁）"),
    "Masukkan PIN" to listOf("Enter PIN", "Introduce el PIN", "PIN eingeben", "输入 PIN 码", "PIN を入力"),
    "Buat PIN baru (4 digit)" to listOf("Create a 4-digit PIN", "Crea un PIN de 4 dígitos", "Vierstellige PIN erstellen", "创建 4 位 PIN 码", "4桁の PIN を作成"),
    "Ulangi PIN" to listOf("Repeat PIN", "Repite el PIN", "PIN wiederholen", "再次输入 PIN 码", "PIN を再入力"),
    "Buka brankas pribadi Anda dengan aman" to listOf("Unlock your private vault", "Abre tu caja fuerte", "Privaten Tresor öffnen", "安全解锁您的私人保险库", "個人用保管庫のロックを解除"),
    "Pilih PIN 4 digit untuk melindungi file" to listOf("Choose a 4-digit PIN to protect your files", "Elige un PIN de 4 dígitos para proteger tus archivos", "Wähle eine vierstellige PIN für deine Dateien", "选择 4 位 PIN 码保护文件", "ファイルを保護する4桁の PIN を設定"),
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
    "Geser ke kiri untuk mengedit atau menghapus" to listOf("Swipe left to edit or delete", "Desliza a la izquierda para editar o eliminar", "Zum Bearbeiten oder Löschen nach links wischen", "向左滑动即可编辑或删除", "左にスワイプして編集・削除"),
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
    "Memindahkan file ke Downloads/Dhika App" to listOf("Moving files to Downloads/Dhika App", "Moviendo a Downloads/Dhika App", "Verschieben nach Downloads/Dhika App", "正在移至 Downloads/Dhika App", "Downloads/Dhika App に移動中"),
    "Jangan tutup aplikasi sampai selesai." to listOf("Keep the app open until finished.", "Mantén la aplicación abierta hasta que termine.", "App bis zum Abschluss geöffnet lassen.", "完成前请勿关闭应用。", "完了するまでアプリを閉じないでください。"),
    "Selesai" to listOf("Done", "Listo", "Fertig", "完成", "完了"),
    "Geser" to listOf("Swipe", "Deslizar", "Blättern", "横向滑动", "横読み"),
    "Gulir" to listOf("Scroll", "Desplazar", "Scrollen", "纵向滚动", "縦読み"),
    "Pratinjau" to listOf("Preview", "Vista previa", "Vorschau", "预览", "プレビュー"),
    "Pilih semua" to listOf("Select all", "Seleccionar todo", "Alle auswählen", "全选", "すべて選択"),
    "Kelola tag" to listOf("Manage tags", "Gestionar etiquetas", "Tags verwalten", "管理标签", "タグを管理"),
    "Keluarkan file" to listOf("Export files", "Exportar archivos", "Dateien exportieren", "导出文件", "ファイルを書き出す"),
    "Pindahkan ke folder" to listOf("Move to folder", "Mover a carpeta", "In Ordner verschieben", "移至文件夹", "フォルダへ移動"),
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
