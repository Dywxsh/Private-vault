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
  <p><a href="https://dhikaapp.spiffychili128.chatgpt.site/">Situs resmi</a> · <a href="#pemasangan-dan-pembaruan">Cara pasang</a> · <a href="#cadangan-dan-pemulihan">Cadangan</a> · <a href="https://github.com/ardhikarijal-source/Private-vault/releases">Semua rilis</a></p>
</div>

## Di dalam brankas

| Aktivitas | Cara menggunakan |
| --- | --- |
| Mengunci koleksi | Atur PIN dan aktifkan biometrik di perangkat yang mendukungnya. |
| Mengatur file | Ketuk **+** di Beranda atau Utama, pilih file, lalu kelompokkan dalam folder. |
| Menemukan media | Cari nama file atau folder, gunakan filter jenis media, atau buka Favorit. |
| Menikmati koleksi | Buka foto, putar video, atau baca komik CBZ dalam mode geser dan gulir. |
| Berbagi lewat Bluetooth | Di Pengaturan, pilih **Kirim** atau **Terima**. Cocokkan perangkat sebelum menyetujui transfer. |
| Memulihkan file | Buka Sampah untuk mengembalikan file yang terhapus. |

## Pemasangan dan pembaruan

1. Buka [rilis stabil terbaru](https://github.com/ardhikarijal-source/Private-vault/releases/latest). Di bagian **Assets**, unduh file `.apk` dan pasangannya yang berakhiran `.apk.sha256`.
2. [Periksa APK](#verifikasi-apk), buka berkasnya, lalu ikuti petunjuk Android dan Play Protect.
3. Saat pertama membuka aplikasi, buat PIN. Untuk memperbarui instalasi lama, gunakan APK dengan nama paket dan sertifikat yang sama.

> [!IMPORTANT]
> Menghapus aplikasi atau datanya juga menghapus brankas lokal. Jika Android menolak pembaruan, simpan dan uji cadangan sebelum mempertimbangkan pemasangan ulang.

## Cadangan dan pemulihan

- **Simpan** · Buka **Pengaturan → Buat Backup**, buat kata sandi cadangan, lalu pilih folder tujuan. Simpan salinan berkas `.dhikabak` di perangkat lain.
- **Pulihkan** · Buka **Pengaturan → Pulihkan Backup**, pilih berkas tadi, lalu masukkan kata sandi cadangan. Periksa jumlah file dan buka beberapa contoh media.

Pulihkan dulu file yang masih diperlukan dari Sampah karena cadangan hanya memuat koleksi aktif.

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
