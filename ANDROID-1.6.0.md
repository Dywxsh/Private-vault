# Astra Vault Android 1.6.0 · Keamanan dan privasi

Basis pengembangan adalah commit `0906d7d` dari v1.5.3 (25). Versi yang disiapkan adalah 1.6.0 (26). Belum siap untuk tag atau distribusi umum.

## Tahap 1 · Akses dan cache pembaca

- [x] Pertahankan ID `com.dhika.app`, konfigurasi tanda tangan, lokasi brankas dan format cadangan.
- [x] PIN baru terdiri dari enam digit dengan konfirmasi. PIN lama tetap empat digit sampai pemilik mengubahnya. Verifikasi PIN lama saat mengganti PIN berjalan di luar thread UI.
- [x] Biometrik bersifat opsional pada instalasi baru. Gunakan kelas kuat untuk pengecekan perangkat dan permintaan autentikasi. Pilihan lama dipertahankan pada perangkat yang mendukung. Pengguna yang selama ini hanya memakai pengenal wajah kelas lemah perlu memastikan PIN lama masih diketahui sebelum memperbarui.
- [x] Lindungi dialog PIN dan kata sandi dengan flag layar aman, termasuk ketika perekaman layar diizinkan di bagian lain brankas.
- [x] Cadangan dan paket Quick Share baru memerlukan kata sandi minimal 12 karakter. Pemulihan format lama tidak menggunakan batas baru.
- [x] Pisahkan cache pembaca proses sebelumnya saat proses dimulai. Hapus di latar belakang dan coba lagi setelah gangguan. Biarkan cache pembaca aktif, direktori pembaruan dan paket berbagi tetap terpisah. Ini pembersihan biasa, tanpa jaminan penghapusan fisik media penyimpanan.

## Tahap 2 · Sesi dan penyimpanan privat

- [x] Kunci otomatis memakai waktu monoton yang terus menghitung selama perangkat tidur. Batas waktu berlaku selama pemilih dokumen eksternal terbuka. Saat terkunci, tutup tampilan brankas dan kosongkan pencarian serta daftar salin.
- [x] Tunda hasil pilihan dokumen sampai brankas terbuka dan aplikasi aktif. Serahkan hasil satu kali. Permintaan impor, pemulihan, latar kartu, backup dan penyimpanan halaman komik dipertahankan di memori selama aktivitas masih ada. Jika proses mati, pengguna perlu mengulangi pilihan. Cadangan yang belum mulai ditulis dapat meninggalkan dokumen kosong di penyedia eksternal.
- [x] Pisahkan ruang kerja transfer dari cache tampilan. Gunakan nama sementara tanpa nama asli media. Pertahankan sumber komik selama pemilihan tujuan dan ekspor. Lepaskan sumber saat batal, aktivitas berakhir atau ekspor selesai.
- [x] Migrasikan preferensi favorit, sampul, urutan, riwayat cadangan dan asal file Sampah ke dua penyimpanan terenkripsi. Periksa isi hasil penyalinan sebelum menandai migrasi selesai. Jika migrasi gagal, tahan tampilan brankas dan tawarkan percobaan ulang. Jangan menginisialisasi indeks kosong sebagai pengganti data yang gagal dibaca.
- [x] Gunakan operasi Android Keystore per autentikasi biometrik dengan kunci sesi tersendiri. Bila kunci tidak berlaku, gunakan PIN lalu nonaktifkan dan aktifkan ulang biometrik. Kunci file lama tidak diganti.

### Nama privat dan pemulihan

- [x] Simpan nama logis, jenis entri dan nama saat enkripsi dalam rekaman berversi. Tink AES-GCM mengikat rekaman ke ID induk dan ID objek. SQLite menyimpan ID acak dan muatan terenkripsi. Kunci indeks terpisah dari kunci media dan dilindungi Android Keystore.
- [x] Setelah pengguna membuka brankas, siapkan indeks di luar thread UI. Untuk setiap direktori, tulis dan baca kembali rekaman di dalam transaksi. Setelah commit, ganti nama setiap entri secara atomik di direktori yang sama. Jika proses berhenti, pembukaan berikutnya mengenali campuran nama lama dan ID baru. Bila indeks hilang atau gagal diverifikasi, hentikan pemuatan dan tampilkan pilihan untuk mencoba lagi.
- [x] Pertahankan byte terenkripsi, inode dan waktu modifikasi. Pembaca biasa dan pembaca acak menggunakan nama pada saat enkripsi sebagai data autentikasi. Nama tampilan tetap dipakai untuk favorit, tag, sampul, posisi folder dan pembanding backup. Thumbnail lama dipindah terpisah dan dapat dibaca dengan nama autentikasi semula.
- [x] Tulis impor ke direktori persiapan dengan ID akhir. Simpan indeks sebelum menerbitkan item. Saat memindahkan ke Sampah dan memulihkan, siapkan rekaman tujuan sebelum memindahkan file. Konflik nama hanya mengubah nama tampilan.
- [x] Uji gangguan sebelum dan sesudah penggantian nama, kegagalan penyimpanan, indeks hilang, autentikasi rekaman, tabrakan nama, akses acak dan pembacaan berurutan dengan data sintetis.

**Sebelum memasang versi uji** buat backup penuh dari versi lama dan uji pemulihannya di perangkat terpisah. Setelah migrasi, aplikasi 1.5.3 tidak mengenali tata letak privat baru. Jangan turun versi di atas data ini. Format arsip cadangan tetap sama. Sampah tidak termasuk dalam cadangan penuh. Pulihkan dahulu item yang perlu disimpan.

Penggantian nama tidak menyalin atau mendekripsi seluruh media. Masih dibutuhkan ruang untuk indeks, jurnal SQLite dan operasi direktori. Ukuran, jumlah, susunan fisik dan waktu perubahan file masih dapat diamati oleh pihak yang dapat mengakses penyimpanan privat. Perubahan ini tidak menjamin penghapusan nama lama dari blok penyimpanan yang telah dilepas. Nama hasil ekspor tetap mengikuti pilihan pengguna.

### Pemeriksaan perangkat yang masih diperlukan

- [ ] Jangan mewajibkan biometrik pada kunci utama media sebelum jalur pemulihan dengan PIN dan cadangan tervalidasi. Uji perubahan sensor, kunci layar, pemulihan pada ponsel lain, dan penghentian transfer.
- [ ] Uji mode kunci langsung, satu menit dan lima menit dengan pemilih dokumen lokal dan Drive. Periksa juga layar terkunci, pembatalan, penghentian proses, ruang habis dan impor serentak. Uji pemulihan cadangan sebelum rilis ke pengguna.

## Tahap 3 · Situs dan izin

- [x] Tampilkan pemberitahuan libarchive dan pustaka native, Public Suffix List dan Apache-2.0 di Dukungan & tips → Lisensi dan atribusi. Gradle membuat inventaris modul rilis saat build. Inventaris dapat memuat BOM dan kode yang dibuang R8. Tinjau ulang teks atribusi bila dependensi berubah.
- [x] Siapkan pembaruan privasi, ketentuan, keamanan, lisensi dan tautan unduh cadangan pada [branch pengembangan situs](https://github.com/Dywxsh/astra-vault-web/tree/feature/web-1.6.0-privacy). Siapkan penghapusan laporan lebih dari 30 hari lewat Worker terjadwal. Uji dengan data sintetis.
- [ ] Uji Worker pada D1 terpisah, tinjau akses dan log, lalu aktifkan dan verifikasi jadwal produksi sebelum menyatakan penghapusan berkala sudah berjalan. Periksa kembali retensi setelah pemulihan D1.
- [ ] Sediakan kontak privat untuk permintaan privasi dan pastikan jalur pelaporan keamanan benar-benar tersedia. Jangan meminta laporan sensitif di Issues.
- [ ] Periksa bukti hak pakai logo, ilustrasi, animasi dan media demo. Tinjau merek sebelum promosi. Jangan mengubah identitas aplikasi atau titik akses APK lama tanpa keputusan pemilik.

## Pemeriksaan sebelum rilis

Gunakan data contoh serta perangkat uji. Jangan menghapus instalasi yang berisi satu-satunya salinan data. APK debug memakai kunci berbeda dari rilis. Untuk simulasi pembaruan, buat dua APK uji dengan identitas dan kunci uji yang sama di perangkat terpisah.

| Skenario | Hasil yang diharapkan |
|---|---|
| Instalasi baru di Android 8, 14 dan 15 | Konfirmasi PIN enam digit, pengulangan salah ditolak, biometrik nonaktif secara bawaan. |
| Perbarui dari 1.5.3 dengan PIN berawalan nol | Buka dengan empat digit, lihat file contoh, ganti PIN, mulai ulang, masuk dengan enam digit. PIN lama ditolak. |
| Biometrik kuat, lemah, tidak tersedia dan dibatalkan | Hanya metode kuat ditawarkan. PIN selalu dapat dipakai. Coba juga lima PIN salah dan tunggu jeda. |
| Tangkapan layar diizinkan | Rekaman tidak memperlihatkan dialog ubah PIN, buat cadangan, pulihkan maupun paket Quick Share. |
| Cadangan penuh dan per folder | Pulihkan cadangan asli 1.5.3 dengan sandi lama. Bandingkan isi file, nama, folder, tag dan favorit. Uji juga sandi salah serta paket baru. |
| Dua pembaca dan penghentian paksa | Buka komik internal dan pratinjau eksternal. Hentikan proses, buka kembali melalui pratinjau dahulu. Pastikan cache lama dibuang dan halaman baru tetap terbaca. |
| Migrasi nama dengan contoh data 1.5.3 | Sertakan dua nama identik di folder berbeda, sampul pilihan, tag, favorit, Sampah dan satu video besar. Bandingkan isi hasil ekspor, pemutaran, daftar dan status backup sebelum serta sesudah migrasi. |
| Interupsi di perangkat | Hentikan proses di tengah migrasi pada perangkat uji. Pastikan pembukaan ulang melanjutkan migrasi, jumlah file tetap sama, dan item dapat dibuka. Ulangi dengan ruang hampir habis. |
| Distribusi | Jalankan unit test dan build bersih, validasi PR dan commit di main. Verifikasi APK bertanda tangan, sertifikat dan checksum sebelum publikasi. |

Perintah lokal dengan Gradle 8.9 dan SDK 35 adalah `gradle :app:testDebugUnitTest :app:assembleDebug`. Unit test tidak menggantikan pemeriksaan perangkat di atas.
