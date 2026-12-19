package com.example.privatevault.ui

import androidx.compose.foundation.layout.fillMaxWidth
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

private val languages = linkedMapOf("id" to "Bahasa Indonesia", "en" to "English", "es" to "Español", "de" to "Deutsch")
internal var uiLanguage by androidx.compose.runtime.mutableStateOf("id")

internal fun loadLanguage(ctx: android.content.Context) {
    uiLanguage = ctx.getSharedPreferences("appearance", 0).getString("language", "id") ?: "id"
}

@Composable
internal fun LanguageSetting() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
        Text(tr("Bahasa") + " · " + languages[uiLanguage].orEmpty())
    }
    if (open) VaultDialog({ open = false }, title = { Text(tr("Bahasa")) }, text = {
        androidx.compose.foundation.layout.Column {
            languages.forEach { (code, name) ->
                TextButton(onClick = {
                    ctx.getSharedPreferences("appearance", 0).edit().putString("language", code).apply()
                    uiLanguage = code
                    open = false
                }, modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
                    Text(if (uiLanguage == code) "✓ $name" else name)
                }
            }
        }
    }, confirmButton = { CancelButton(tr("Tutup")) { open = false } })
}

private val translations = mapOf(
    "Bahasa" to listOf("Language", "Idioma", "Sprache"),
    "Beranda" to listOf("Home", "Inicio", "Start"),
    "Utama" to listOf("Main", "Principal", "Dateien"),
    "Favorit" to listOf("Favorites", "Favoritos", "Favoriten"),
    "Setelan" to listOf("Settings", "Ajustes", "Optionen"),
    "Pengaturan" to listOf("Settings", "Ajustes", "Einstellungen"),
    "Tema gelap" to listOf("Dark theme", "Tema oscuro", "Dunkles Design"),
    "Keamanan" to listOf("Security", "Seguridad", "Sicherheit"),
    "Ubah PIN" to listOf("Change PIN", "Cambiar PIN", "PIN ändern"),
    "Aktifkan Biometrik" to listOf("Biometric unlock", "Desbloqueo biométrico", "Biometrisch entsperren"),
    "Kunci Otomatis" to listOf("Auto-lock", "Bloqueo automático", "Automatisch sperren"),
    "Langsung" to listOf("Now", "Ahora", "Sofort"),
    "1 menit" to listOf("1 min", "1 min", "1 Min."),
    "5 menit" to listOf("5 min", "5 min", "5 Min."),
    "File" to listOf("Files", "Archivos", "Dateien"),
    "Pindahkan file asli" to listOf("Move originals", "Mover originales", "Originale verschieben"),
    "Hapus file asli setelah berhasil diimpor." to listOf("Delete originals after successful import.", "Eliminar originales tras importarlos.", "Originale nach dem Import löschen."),
    "Perbarui thumbnail" to listOf("Refresh thumbnails", "Actualizar miniaturas", "Vorschaubilder aktualisieren"),
    "Segarkan pratinjau video dan komik. Sampul pilihan tetap tersimpan." to listOf("Refresh video and comic previews. Keep custom covers.", "Actualizar vistas previas sin cambiar las portadas.", "Vorschau für Videos und Comics erneuern. Eigene Cover bleiben erhalten."),
    "Perbarui thumbnail?" to listOf("Refresh thumbnails?", "¿Actualizar miniaturas?", "Vorschaubilder aktualisieren?"),
    "Perbarui" to listOf("Refresh", "Actualizar", "Aktualisieren"),
    "Semua file & thumbnail dienkripsi AES-256 di penyimpanan privat aplikasi." to listOf("Files and thumbnails are encrypted with AES-256 in private app storage.", "Archivos y miniaturas cifrados con AES-256 en el almacenamiento privado.", "Dateien und Vorschaubilder werden im privaten App-Speicher mit AES-256 verschlüsselt."),
    "Cadangan" to listOf("Backup", "Copia de seguridad", "Sicherung"),
    "Buat Backup" to listOf("Create backup", "Crear copia", "Sicherung erstellen"),
    "Simpan semua isi brankas ke satu file" to listOf("Save the vault in one file", "Guardar la caja fuerte en un archivo", "Tresor in einer Datei speichern"),
    "Pulihkan Backup" to listOf("Restore backup", "Restaurar copia", "Sicherung wiederherstellen"),
    "Pulihkan isi brankas dari cadangan." to listOf("Restore the vault from a backup.", "Restaurar la caja fuerte desde una copia.", "Tresor aus einer Sicherung wiederherstellen."),
    "Cadangan .dhikabak dilindungi password dan tidak menyertakan PIN. Cadangkan sebelum menghapus aplikasi." to listOf(".dhikabak backups are password protected and exclude the PIN. Back up before uninstalling.", "Las copias .dhikabak se protegen con contraseña y no incluyen el PIN. Crea una antes de desinstalar.", ".dhikabak-Sicherungen sind passwortgeschützt und enthalten keine PIN. Vor der Deinstallation sichern."),
    "Tentang" to listOf("About", "Acerca de", "Info"),
    "Periksa Pembaruan" to listOf("Check for updates", "Buscar actualizaciones", "Nach Updates suchen"),
    "Versi terpasang" to listOf("Installed version", "Versión instalada", "Installierte Version"),
    "PIN lama" to listOf("Current PIN", "PIN actual", "Aktuelle PIN"),
    "PIN baru (4 digit)" to listOf("New PIN (4 digits)", "Nuevo PIN (4 dígitos)", "Neue PIN (4 Ziffern)"),
    "Masukkan PIN" to listOf("Enter PIN", "Introduce el PIN", "PIN eingeben"),
    "Buat PIN baru (4 digit)" to listOf("Create a 4-digit PIN", "Crea un PIN de 4 dígitos", "Vierstellige PIN erstellen"),
    "Ulangi PIN" to listOf("Repeat PIN", "Repite el PIN", "PIN wiederholen"),
    "Buka brankas pribadi Anda dengan aman" to listOf("Unlock your private vault", "Abre tu caja fuerte", "Privaten Tresor öffnen"),
    "Pilih PIN 4 digit untuk melindungi file" to listOf("Choose a 4-digit PIN to protect your files", "Elige un PIN de 4 dígitos para proteger tus archivos", "Wähle eine vierstellige PIN für deine Dateien"),
    "Masukkan kembali PIN yang baru dibuat" to listOf("Enter your new PIN again", "Vuelve a introducir tu PIN", "Neue PIN erneut eingeben"),
    "Memeriksa PIN…" to listOf("Checking PIN…", "Comprobando PIN…", "PIN wird geprüft…"),
    "Brankas saya" to listOf("My vault", "Mi caja fuerte", "Mein Tresor"),
    "Memuat koleksi…" to listOf("Loading…", "Cargando…", "Wird geladen…"),
    "Cari file atau tag" to listOf("Search files or tags", "Buscar archivos o etiquetas", "Datei oder Tag suchen"),
    "Cari…" to listOf("Search…", "Buscar…", "Suche…"),
    "Folder saya" to listOf("My folders", "Mis carpetas", "Meine Ordner"),
    "Lihat semua" to listOf("View all", "Ver todo", "Alle anzeigen"),
    "Buat folder" to listOf("New folder", "Nueva carpeta", "Neuer Ordner"),
    "Media terbaru" to listOf("Recent media", "Multimedia reciente", "Letzte Medien"),
    "Semua" to listOf("All", "Todo", "Alle"),
    "Foto" to listOf("Photos", "Fotos", "Fotos"),
    "Komik" to listOf("Comics", "Cómics", "Comics"),
    "Di Luar Folder" to listOf("Main files", "Archivos sueltos", "Ohne Ordner"),
    "Selamat pagi" to listOf("Good morning", "Buenos días", "Guten Morgen"),
    "Selamat siang" to listOf("Good afternoon", "Buenas tardes", "Guten Tag"),
    "Selamat sore" to listOf("Good afternoon", "Buenas tardes", "Guten Nachmittag"),
    "Selamat malam" to listOf("Good evening", "Buenas noches", "Guten Abend"),
    "Selamat Hari Natal" to listOf("Merry Christmas", "Feliz Navidad", "Frohe Weihnachten"),
    "Selamat Tahun Baru" to listOf("Happy New Year", "Feliz Año Nuevo", "Frohes neues Jahr"),
    "Belum ada folder" to listOf("No folders yet", "No hay carpetas", "Noch keine Ordner"),
    "Geser ke kiri untuk mengedit atau menghapus" to listOf("Swipe left to edit or delete", "Desliza a la izquierda para editar o eliminar", "Zum Bearbeiten oder Löschen nach links wischen"),
    "Belum ada file dalam kategori ini." to listOf("No files in this category.", "No hay archivos en esta categoría.", "Keine Dateien in dieser Kategorie."),
    "Pulihkan dari backup" to listOf("Restore backup", "Restaurar copia", "Sicherung wiederherstellen"),
    "Sampah" to listOf("Trash", "Papelera", "Papierkorb"),
    "Hapus semua" to listOf("Delete all", "Eliminar todo", "Alle löschen"),
    "Hapus Semua" to listOf("Delete all", "Eliminar todo", "Alle löschen"),
    "Tambah" to listOf("Add", "Añadir", "Hinzufügen"),
    "Tambahkan" to listOf("Add", "Añadir", "Hinzufügen"),
    "Tutup" to listOf("Close", "Cerrar", "Schließen"),
    "Batal" to listOf("Cancel", "Cancelar", "Abbrechen"),
    "Batalkan" to listOf("Cancel", "Cancelar", "Abbrechen"),
    "Simpan" to listOf("Save", "Guardar", "Speichern"),
    "Kembali" to listOf("Back", "Volver", "Zurück"),
    "Hapus" to listOf("Delete", "Eliminar", "Löschen"),
    "Pulihkan" to listOf("Restore", "Restaurar", "Wiederherstellen"),
    "Sembunyikan" to listOf("Hide", "Ocultar", "Ausblenden"),
    "Mengimpor file" to listOf("Importing files", "Importando archivos", "Dateien importieren"),
    "Impor berjalan" to listOf("Importing", "Importando", "Import läuft"),
    "Memulihkan backup" to listOf("Restoring backup", "Restaurando copia", "Wiederherstellung"),
    "Memperbarui backup" to listOf("Updating backup", "Actualizando copia", "Sicherung aktualisieren"),
    "Memindahkan file ke Downloads/Dhika App" to listOf("Moving files to Downloads/Dhika App", "Moviendo a Downloads/Dhika App", "Verschieben nach Downloads/Dhika App"),
    "Jangan tutup aplikasi sampai selesai." to listOf("Keep the app open until finished.", "Mantén la aplicación abierta hasta que termine.", "App bis zum Abschluss geöffnet lassen."),
    "Selesai" to listOf("Done", "Listo", "Fertig"),
    "Geser" to listOf("Swipe", "Deslizar", "Blättern"),
    "Gulir" to listOf("Scroll", "Desplazar", "Scrollen"),
    "Pratinjau" to listOf("Preview", "Vista previa", "Vorschau"),
    "Pilih semua" to listOf("Select all", "Seleccionar todo", "Alle auswählen"),
    "Kelola tag" to listOf("Manage tags", "Gestionar etiquetas", "Tags verwalten"),
    "Keluarkan file" to listOf("Export files", "Exportar archivos", "Dateien exportieren"),
    "Pindahkan ke folder" to listOf("Move to folder", "Mover a carpeta", "In Ordner verschieben"),
    "Pindahkan ke Sampah" to listOf("Move to trash", "Mover a papelera", "In Papierkorb"),
    "Pindahkan ke" to listOf("Move to", "Mover a", "Verschieben nach"),
    "Salin" to listOf("Copy", "Copiar", "Kopieren"),
    "Ubah Nama" to listOf("Rename", "Renombrar", "Umbenennen"),
    "Informasi Folder" to listOf("Folder details", "Datos de carpeta", "Ordnerdetails"),
    "Hapus Folder" to listOf("Delete folder", "Eliminar carpeta", "Ordner löschen"),
    "Folder Baru" to listOf("New folder", "Nueva carpeta", "Neuer Ordner"),
    "Nama folder" to listOf("Folder name", "Nombre de carpeta", "Ordnername"),
    "Ganti Nama" to listOf("Rename", "Renombrar", "Umbenennen"),
    "Ganti Nama Folder" to listOf("Rename folder", "Renombrar carpeta", "Ordner umbenennen"),
    "Hapus folder?" to listOf("Delete folder?", "¿Eliminar carpeta?", "Ordner löschen?"),
    "Ya, hapus" to listOf("Delete", "Eliminar", "Löschen"),
    "Tidak" to listOf("No", "No", "Nein"),
    "Isi folder akan dipindahkan ke Sampah selama 30 hari." to listOf("Contents will stay in trash for 30 days.", "El contenido permanecerá en la papelera 30 días.", "Der Inhalt bleibt 30 Tage im Papierkorb."),
    "Simpan ke folder" to listOf("Save to folder", "Guardar en carpeta", "In Ordner speichern"),
    "Buat folder baru" to listOf("Create folder", "Crear carpeta", "Ordner erstellen"),
    "Ketik untuk mencari" to listOf("Type to search", "Escribe para buscar", "Zum Suchen tippen"),
    "Tidak ada hasil" to listOf("No results", "Sin resultados", "Keine Ergebnisse"),
    "Kirim" to listOf("Send", "Enviar", "Senden"),
    "Terima" to listOf("Receive", "Recibir", "Empfangen"),
    "Berbagi file" to listOf("Share files", "Compartir archivos", "Dateien teilen"),
    "Urutkan" to listOf("Sort", "Ordenar", "Sortieren"),
    "Informasi File" to listOf("File details", "Datos del archivo", "Dateidetails"),
    "dipilih" to listOf("selected", "seleccionados", "ausgewählt"),
    "file" to listOf("files", "archivos", "Dateien"),
    "Belum ada file" to listOf("No files yet", "Sin archivos", "Noch keine Dateien"),
    "Belum ada foto" to listOf("No photos yet", "Sin fotos", "Noch keine Fotos"),
    "Belum ada video" to listOf("No videos yet", "Sin vídeos", "Noch keine Videos"),
    "Belum ada komik" to listOf("No comics yet", "Sin cómics", "Noch keine Comics"),
    "Tandai file dengan ikon hati supaya muncul di sini." to listOf("Tap the heart to add a favorite.", "Toca el corazón para añadir un favorito.", "Tippe auf das Herz, um Favoriten hinzuzufügen."),
    "Tekan Tambah untuk menyimpan file ke sini." to listOf("Tap Add to save files here.", "Pulsa Añadir para guardar archivos aquí.", "Tippe auf Hinzufügen, um hier Dateien zu speichern."),
    "Brankas masih kosong.\nTekan + untuk menambah foto, video, atau komik." to listOf("Your vault is empty.\nTap + to add photos, videos or comics.", "Tu caja fuerte está vacía.\nPulsa + para añadir fotos, vídeos o cómics.", "Dein Tresor ist leer.\nMit + kannst du Fotos, Videos und Comics hinzufügen."),
    "Sampah kosong" to listOf("Trash is empty", "Papelera vacía", "Papierkorb ist leer"),
    "Kosongkan sampah?" to listOf("Empty trash?", "¿Vaciar papelera?", "Papierkorb leeren?"),
    "Hapus file terpilih?" to listOf("Delete selected files?", "¿Eliminar archivos seleccionados?", "Auswahl löschen?"),
    "Hapus permanen" to listOf("Delete permanently", "Eliminar para siempre", "Endgültig löschen"),
    "file akan dihapus permanen dan tidak dapat dipulihkan." to listOf("files will be deleted permanently. This cannot be undone.", "archivos se eliminarán para siempre y no se podrán recuperar.", "Dateien werden unwiderruflich gelöscht."),
    "Hapus file?" to listOf("Delete file?", "¿Eliminar archivo?", "Datei löschen?"),
    "File akan dipindahkan ke Sampah selama 30 hari." to listOf("The file will stay in trash for 30 days.", "El archivo permanecerá en la papelera 30 días.", "Die Datei bleibt 30 Tage im Papierkorb."),
    "Konfirmasi Hapus" to listOf("Confirm deletion", "Confirmar eliminación", "Löschen bestätigen"),
    "Belum ada folder tujuan." to listOf("No destination folders yet.", "No hay carpetas de destino.", "Keine Zielordner vorhanden."),
    "Pindahkan" to listOf("Move", "Mover", "Verschieben"),
    "File bisa dipulihkan dari menu Sampah." to listOf("Files can be restored from Trash.", "Puedes restaurar los archivos desde la papelera.", "Dateien können aus dem Papierkorb wiederhergestellt werden."),
    "Cari nama file, folder, atau tag. Pilih beberapa foto lalu buka Kelola tag untuk menandainya sekaligus." to listOf("Search by file, folder or tag. Select multiple photos and choose Manage tags to tag them together.", "Busca por archivo, carpeta o etiqueta. Selecciona varias fotos y usa Gestionar etiquetas.", "Suche nach Datei, Ordner oder Tag. Markiere mehrere Fotos und wähle Tags verwalten."),
    "hasil" to listOf("results", "resultados", "Ergebnisse"),
    "Thumbnail video dan komik akan dibuat ulang saat terlihat. Proses berjalan di latar belakang." to listOf("Video and comic previews will refresh in the background when visible.", "Las vistas previas se actualizarán en segundo plano cuando estén visibles.", "Vorschaubilder werden beim Anzeigen im Hintergrund erneuert."),
    "Tanggal" to listOf("Date", "Fecha", "Datum"),
    "Nama" to listOf("Name", "Nombre", "Name"),
    "Ukuran" to listOf("Size", "Tamaño", "Größe"),
    "Jenis file" to listOf("File type", "Tipo de archivo", "Dateityp"),
    "Naik" to listOf("Ascending", "Ascendente", "Aufsteigend"),
    "Turun" to listOf("Descending", "Descendente", "Absteigend"),
    "Terlama dulu" to listOf("Oldest first", "Más antiguos primero", "Älteste zuerst"),
    "Terbaru dulu" to listOf("Newest first", "Más recientes primero", "Neueste zuerst"),
    "Terkecil dulu" to listOf("Smallest first", "Más pequeños primero", "Kleinste zuerst"),
    "Terbesar dulu" to listOf("Largest first", "Más grandes primero", "Größte zuerst"),
    "Foto → Video → Komik" to listOf("Photos → Videos → Comics", "Fotos → Vídeos → Cómics", "Fotos → Videos → Comics"),
    "Komik → Video → Foto" to listOf("Comics → Videos → Photos", "Cómics → Vídeos → Fotos", "Comics → Videos → Fotos"),
    "Pisahkan dengan koma" to listOf("Separate with commas", "Separar con comas", "Mit Kommas trennen"),
    "Hapus tag ini" to listOf("Remove these tags", "Quitar etiquetas", "Tags entfernen"),
    "Tag gagal disimpan." to listOf("Could not save tags.", "No se pudieron guardar las etiquetas.", "Tags konnten nicht gespeichert werden."),
    "Tag terpasang" to listOf("Current tags", "Etiquetas actuales", "Vorhandene Tags"),
    "Belum ada tag" to listOf("No tags yet", "Sin etiquetas", "Noch keine Tags"),
    "Tag tidak dapat dimuat" to listOf("Cannot load tags", "Error al cargar las etiquetas", "Tags konnten nicht geladen werden"),
    "folder" to listOf("folders", "carpetas", "Ordner"),
)

internal fun tr(key: String): String {
    val index = when (uiLanguage) {
        "en" -> 0
        "es" -> 1
        "de" -> 2
        else -> return key
    }
    return translations[key]?.get(index) ?: key
}
