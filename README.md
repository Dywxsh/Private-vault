<div align="center">
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.webp" width="120" alt="Ikon Dhika App edisi Natal"></a>
  <h1>Dhika App</h1>
  <p><strong>File pribadi, satu brankas.</strong><br>Foto, video, dan komik CBZ tersimpan terenkripsi di perangkat Android kamu.</p>
  <p>
    <a href="https://github.com/ardhikarijal-source/Private-vault/releases/tag/v1.4.8"><img src="https://img.shields.io/badge/Holiday-v1.4.8-65F4C4?style=flat-square&amp;labelColor=102538" alt="Holiday v1.4.8"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-8CDAFF?style=flat-square&amp;labelColor=102538" alt="Android 8.0 atau lebih baru">
    <img src="https://img.shields.io/badge/Enkripsi-AES--256-65F4C4?style=flat-square&amp;labelColor=102538" alt="Enkripsi AES-256">
  </p>
  <a href="https://github.com/ardhikarijal-source/Private-vault/releases/download/v1.4.8/PrivateVault-v1.4.8-code20.apk"><img src="https://img.shields.io/badge/Unduh_APK_v1.4.8-65F4C4?style=for-the-badge&amp;logo=android&amp;logoColor=091522" alt="Unduh APK v1.4.8"></a>
  <p><a href="https://dhikaapp.spiffychili128.chatgpt.site/">Situs resmi</a> · <a href="#pemasangan-dan-pembaruan">Cara pasang</a> · <a href="#cadangan-dan-pemulihan">Cadangan</a> · <a href="https://github.com/ardhikarijal-source/Private-vault/releases">Semua rilis</a></p>
</div>

## Yang baru di edisi Holiday

<img align="right" src="app/src/main/res/drawable-nodpi/santa_flight.webp" width="165" alt="Santa dan kereta rusa di layar PIN mode gelap">

**Beranda yang lebih personal.** Pilih foto latar kartu *Brankas saya*, lalu geser dan perbesar foto untuk mengatur potongannya. Sapaan mengikuti waktu setempat dan tetap terlihat saat kamu menggulir koleksi.

**Navigasi lebih halus.** Seret bilah di sisi kanan untuk berpindah di dalam folder. Tarik beranda ke bawah untuk menyegarkan daftar file. Di Sampah, pilih **Hapus semua** untuk mengosongkannya setelah konfirmasi.

## Di dalam brankas

| Aktivitas | Cara menggunakan |
| --- | --- |
| Mengunci koleksi | Atur PIN dan aktifkan biometrik di perangkat yang mendukungnya. |
| Mengatur file | Ketuk **+** di Beranda atau Utama, pilih file, lalu kelompokkan dalam folder. |
| Menemukan media | Cari nama file atau folder, gunakan filter jenis media, atau buka Favorit. |
| Menikmati koleksi | Buka foto, putar video, dan baca komik CBZ langsung dari brankas. |

## Pemasangan dan pembaruan

1. Unduh [APK v1.4.8](https://github.com/ardhikarijal-source/Private-vault/releases/download/v1.4.8/PrivateVault-v1.4.8-code20.apk) untuk Android 8.0 atau lebih baru.
2. [Periksa APK](#verifikasi-apk), buka berkasnya, lalu ikuti petunjuk Android dan Play Protect.
3. Saat pertama membuka aplikasi, buat PIN. Untuk memperbarui instalasi lama, gunakan APK dengan nama paket dan sertifikat yang sama.

> [!IMPORTANT]
> Menghapus aplikasi atau datanya juga menghapus brankas lokal. Jika Android menolak pembaruan, simpan dan uji cadangan sebelum mempertimbangkan pemasangan ulang.

## Cadangan dan pemulihan

- **Simpan** · Buka **Pengaturan → Buat Backup**, buat kata sandi cadangan, lalu pilih folder tujuan. Simpan salinan berkas `.dhikabak` di perangkat lain.
- **Pulihkan** · Buka **Pengaturan → Pulihkan Backup**, pilih berkas tadi, lalu masukkan kata sandi cadangan. Periksa jumlah file dan buka beberapa contoh media.

Pulihkan dulu file yang masih diperlukan dari Sampah karena cadangan hanya memuat koleksi aktif.

## Verifikasi APK

Rilis **v1.4.8** menggunakan paket `com.dhika.app` dan kode versi `20`. Simpan [checksum SHA-256](https://github.com/ardhikarijal-source/Private-vault/releases/download/v1.4.8/PrivateVault-v1.4.8-code20.apk.sha256) bersama APK, lalu jalankan perintah berikut dari folder unduhan.

```sh
sha256sum -c PrivateVault-v1.4.8-code20.apk.sha256
apksigner verify --verbose --print-certs PrivateVault-v1.4.8-code20.apk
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
- Workflow memverifikasi tanda tangan dengan `apksigner` dan mencocokkan sertifikat dengan APK rilis v1.4.6. Jika pemilik merotasi kunci, tinjau perubahan fingerprint dan kompatibilitas pembaruan Android sebelum merilis.
- Jika Play Protect menandai APK rilis dan pengembang menduga hasilnya keliru, gunakan [jalur banding Play Protect](https://support.google.com/googleplay/answer/2812853).

</details>

---

<div align="center">
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/privasi.html">Privasi</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/ketentuan.html">Ketentuan</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/lisensi.html">Lisensi</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/keamanan.html">Keamanan</a> ·
  <a href="https://dhikaapp.spiffychili128.chatgpt.site/hubungi.html">Hubungi pengembang</a>
</div>
