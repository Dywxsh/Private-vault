<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/logo_putih_transparan.png">
    <img src="branding/logo_hitam_transparan.png" width="150" alt="Dhika App">
  </picture>
  <h1>Dhika App</h1>
  <p><strong>File pribadi, satu brankas.</strong><br>Foto, video, dan komik CBZ tersimpan terenkripsi di perangkat Android kamu.</p>
  <p>
    <a href="https://github.com/ardhikarijal-source/Private-vault/releases/latest"><img src="https://img.shields.io/github/v/release/ardhikarijal-source/Private-vault?label=Rilis&amp;color=65F4C4&amp;style=flat-square&amp;labelColor=102538" alt="Rilis stabil terbaru"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-8CDAFF?style=flat-square&amp;labelColor=102538" alt="Android 8.0 atau lebih baru">
    <img src="https://img.shields.io/badge/Enkripsi-AES--256-65F4C4?style=flat-square&amp;labelColor=102538" alt="Enkripsi AES-256">
  </p>
  <a href="https://github.com/ardhikarijal-source/Private-vault/releases/latest"><img src="https://img.shields.io/badge/Unduh_APK_Terbaru-65F4C4?style=for-the-badge&amp;logo=android&amp;logoColor=091522" alt="Unduh APK terbaru"></a>
  <p><a href="https://dhikaapp.spiffychili128.chatgpt.site/">Situs resmi</a> · <a href="#panduan-menu">Menu</a> · <a href="#pemasangan-dan-pembaruan">Cara pasang</a> · <a href="#berbagi-file">Berbagi</a> · <a href="#cadangan-dan-pemulihan">Cadangan</a> · <a href="https://github.com/ardhikarijal-source/Private-vault/releases">Semua rilis</a></p>
</div>

> [!NOTE]
> Panduan ini mengikuti kode di branch yang sedang kamu baca. Tombol **Unduh APK Terbaru** selalu menuju rilis stabil. Fitur yang masih diuji di [PR #27](https://github.com/ardhikarijal-source/Private-vault/pull/27) mungkin belum ada di APK tersebut.

## Build eksperimental Avault

Branch eksperimental ini menghasilkan APK debug dengan application ID `com.dhika.app.experimental`, nama aplikasi **Avault**, dan penyimpanan lokal yang terpisah dari rilis utama. Artefak Actions bernama **Avault-experimental-debug-apk**. APK debug ini tidak dapat dipasang sebagai pembaruan di atas APK rilis utama.

## Panduan menu

| Menu | Yang bisa kamu lakukan |
| --- | --- |
| **Beranda** | Cari file, tag, atau nama folder. Ketuk ikon palet di kartu untuk memilih warna tulisan. |
| **Nama serupa** | Di pencarian Beranda, aktifkan **Nama serupa** tanpa kata kunci untuk melihat semua kelompok. Misalnya, `foto.jpg`, `foto_1.jpg` dan `foto (2).jpg` dikelompokkan menurut nama dan ekstensi. Periksa folder asal dan isi sebelum menghapus file. |
| **Folder saya** | Ketuk **Lihat semua**. Geser sedikit ke kiri untuk mengganti nama atau menghapus folder. Tekan lama untuk memilih beberapa folder. |
| **Utama & Favorit** | Tekan lama file untuk mulai memilih. Ketuk **Pilih semua** lagi untuk mengosongkan pilihan sambil tetap dalam mode seleksi. |
| **Kelola tag** | Pilih beberapa foto sekaligus, lalu tambahkan tag seperti `pantai`. Pencarian memakai tag yang kamu berikan tanpa menganalisis gambar. |
| **Pembaca CBZ** | Pilih **Geser** atau **Gulir**, gunakan penggeser halaman di bawah, lalu ketuk ikon unduh untuk menyimpan satu atau semua halaman. |
| **Sampah** | Pulihkan file yang masih diperlukan sebelum membuat cadangan. |
| **Pengaturan** | Kelola PIN, biometrik, berbagi, cadangan, bahasa, dan pembaruan. Tersedia bahasa Indonesia, Inggris, Spanyol, Jerman, Mandarin, dan Jepang. |

Di **Pengaturan**, tombol **ⓘ** berada di atas sisi kanan kartu **Buat Backup**, **Quick Share**, **Bluetooth**, serta **Izinkan tangkapan dan rekaman layar**.

**Pengaturan → Keamanan** menyediakan sakelar tangkapan dan rekaman layar yang awalnya mati. Jika diaktifkan, isi brankas yang terbuka dapat terekam. Layar kunci tetap dilindungi.

### Membuka dan mengeluarkan file

- **Pratinjau dari luar** — Pilih **Buka dengan** atau **Bagikan → Dhika App** untuk melihat JPG, JPEG, PNG, WebP, GIF, atau CBZ. Pratinjau tidak meminta PIN dan hanya menampilkan file yang dibagikan. Tangkapan dan rekaman layar diizinkan di sini.
- **Ekspor dari brankas** — Pilih **Keluarkan file → Salin** untuk mempertahankan file di brankas. Pilih **Pindahkan** untuk menghapus file dari brankas setelah ekspor berhasil. Hasil ekspor di `Downloads/Dhika App` dan halaman CBZ yang disimpan bisa dibuka di luar brankas.

Ketuk **Sembunyikan** selama impor, ekspor, atau penyimpanan halaman CBZ untuk berpindah menu. Ketuk indikator progres untuk membuka kembali rinciannya. Biarkan aplikasi tetap berjalan sampai selesai.

## Berbagi file

Di **Pengaturan**, pilih bagian **Berbagi file** tepat di atas **Tentang**.

| Jalur | Pengirim | Penerima |
| --- | --- | --- |
| **Quick Share** | Buka **Pengaturan → Quick Share → Kirim**, pilih file dan buat kata sandi. Pilih **Quick Share** di menu Android, lalu **Gunakan kode QR** jika tersedia. | Pindai QR, terima file `.dhikabak`, lalu buka **Quick Share → Terima → Pilih file**. Minta kata sandi lewat jalur terpisah. |
| **Bluetooth · Beta** | Ketuk **Kirim**, cocokkan ID penerima dan pilih file. | Ketuk **Terima**, ikuti petunjuk ID dan Bluetooth, lalu periksa permintaan sebelum menerima. |

Paket Quick Share menyertakan nama folder asal. Pilih maksimal 50 file dengan total hingga 512 MiB per pengiriman.

## Pemasangan dan pembaruan

**Sudah terpasang?** Buka **Pengaturan → Periksa Pembaruan**. Jika tersedia, baca catatan rilis dan pilih **Unduh APK**. Aplikasi menampilkan ukuran dan persentase saat ukuran unduhan diketahui, lalu memeriksa SHA-256 dan sertifikat. Ketuk **Instal sekarang** dan ikuti konfirmasi Android. Unduhan rilis publik tidak memerlukan akun GitHub. Instalasi dari Google Play memakai jalur pembaruan Play.

**Instalasi awal atau pembaruan manual** — Jika tombol unduh belum tersedia di versimu, gunakan [situs resmi](https://dhikaapp.spiffychili128.chatgpt.site/#instalasi) atau ikuti langkah berikut.

1. Buka [rilis stabil terbaru](https://github.com/ardhikarijal-source/Private-vault/releases/latest). Di bagian **Assets**, unduh file `.apk` dan pasangannya yang berakhiran `.apk.sha256`.
2. [Periksa APK](#verifikasi-apk), buka berkasnya, lalu ikuti petunjuk Android dan Play Protect.
3. Saat pertama membuka aplikasi, buat PIN. Untuk memperbarui instalasi lama, gunakan APK dengan nama paket dan sertifikat yang sama.

> [!IMPORTANT]
> Menghapus aplikasi atau datanya juga menghapus brankas lokal. Jika Android menolak pembaruan, simpan dan uji cadangan sebelum mempertimbangkan pemasangan ulang.

## Cadangan dan pemulihan

1. **Backup penuh** — Buka **Pengaturan → Buat Backup**. Buat kata sandi, lalu simpan file `.dhikabak`. Ketuk teks kecil **File belum dicadangkan** di atas **Buat Backup** untuk melihat nama file dan folder asal. Sebelum ada catatan backup penuh, semua file aktif dihitung. Setelahnya, daftar ini menampilkan file baru, berpindah, atau berubah, termasuk perubahan favorit dan sampul komik. Aplikasi tidak memeriksa apakah arsip masih ada di lokasi tujuan.
2. **Backup folder tertentu** — Tekan lama folder → **Pilih beberapa** → centang folder → **Backup**. Simpan di lokasi terpisah dari backup utama. Backup pilihan tidak mengubah acuan hitungan backup penuh.
3. **Pemulihan** — Buka **Pengaturan → Pulihkan Backup**, pilih file dan masukkan kata sandi. Periksa jumlah file dan buka beberapa contoh media. PIN dan isi Sampah tidak disertakan.

> [!TIP]
> Pilih **Google Drive** jika muncul di pemilih lokasi Android. Tunggu sinkronisasi dan periksa file di Drive sebelum menghapus salinan lokal. Untuk koleksi besar atau internet lambat, gunakan penyimpanan USB yang didukung perangkat.

**Kalau nama file sama** — File di folder berbeda tetap terpisah. Saat memulihkan ke folder yang sudah memiliki `foto.jpg`, aplikasi membandingkan isi file. Salinan identik dilewati. Isi yang berbeda disimpan dengan nomor yang tersedia, misalnya `foto_1.jpg`. Impor biasa juga memberi nomor saat nama bentrok.

## Verifikasi APK

Buka terminal di folder unduhan. Ganti `NAMA_FILE.apk` dengan nama APK yang kamu unduh. Pastikan kedua file berasal dari [rilis yang sama](https://github.com/ardhikarijal-source/Private-vault/releases/latest).

```sh
apk="NAMA_FILE.apk"
sha256sum -c "$apk.sha256"
apksigner verify --verbose --print-certs "$apk"
```

Cocokkan hasil `certificate SHA-256 digest` dengan sidik jari sertifikat rilis yang digunakan oleh [workflow build](.github/workflows/build.yml).

```text
17a80e2b72166b634069c48e7938cd72040c6a0f964eb803695e864d52eaf745
```

<details>
<summary><strong>Untuk pengembang · Build dan rilis</strong></summary>

- Gunakan JDK 17, Android SDK 35 dan Gradle 8.9. Jalankan `gradle :app:assembleDebug` dari direktori utama proyek.
- Buka [Actions → Build APK](https://github.com/ardhikarijal-source/Private-vault/actions/workflows/build.yml) untuk melihat hasil build debug. Artefak **DhikaApp-debug-apk** digunakan untuk pengujian.
- Rilis resmi dipicu oleh tag `vMAJOR.MINOR.PATCH` pada commit di riwayat `main`. Versi tag harus cocok dengan `versionName`. Gunakan `versionCode` yang lebih tinggi untuk pembaruan.
- Workflow memverifikasi tanda tangan dengan `apksigner` dan mencocokkan sertifikat dengan sertifikat acuan. Jika pemilik merotasi kunci, tinjau perubahan fingerprint dan kompatibilitas pembaruan Android sebelum merilis.
- Jika Play Protect menandai APK rilis dan pengembang menduga hasilnya keliru, gunakan [jalur banding Play Protect](https://support.google.com/googleplay/answer/2812853).

</details>

---

<div align="center">
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/privasi.html">Privasi</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/ketentuan.html">Ketentuan</a> ·
  <a href="LICENSE">Apache-2.0</a> · <a href="https://dhikaapp.spiffychili128.chatgpt.site/lisensi.html">Atribusi</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/keamanan.html">Keamanan</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/hubungi.html">Hubungi pengembang</a>
</div>
