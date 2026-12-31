# Astra Vault Android · Rancangan v1.5.3

Basis main 9a9aa13 (1.5.2, kode 24). Usulan kode berikutnya 25. Dokumen ini merupakan spesifikasi sebelum implementasi. Jangan membuat tag rilis dari commit rancangan.

## Tahap 1 · Tampilan media dan navigasi

### 01 · WebP dan GIF saat diperbesar
- [ ] Reproduksi di Android 14 dengan gambar transparan, animasi perubahan sebagian bingkai dan gambar besar. Bandingkan pembuka eksternal di MainActivity.kt dengan ZoomImage dan halaman komik di ui/Viewers.kt. Simpan contoh uji sintetis. Penyebab garis belum terkonfirmasi.
- [ ] Pertahankan satu drawable per berkas, perbarui seluruh area bingkai, dan gunakan satu transformasi skala serta posisi pada lapisan gambar. Bandingkan akselerasi perangkat keras dan jalur alternatif hanya untuk animasi bermasalah.
- [ ] Uji 1×, 2×, 4×, geser, rotasi dan tiga putaran. Tidak ada garis, sisa bingkai, animasi berhenti, atau perubahan pada sumber.

### 02 · Video tetap berjalan saat dicubit
- [ ] Di VideoPlayer gunakan satu pemutar Media3. Transformasi hanya permukaan video dengan titik tengah dua jari sebagai pusat. Usulan 1–4×, geser terbatas saat diperbesar dan ketuk dua kali untuk kembali ke 1×.
- [ ] Saat dua jari aktif, cegah gestur jeda, pindah file dan perubahan posisi waktu. Kontrol tetap seukuran semula. Uji video internal dan eksternal, audio sinkron, posisi waktu terus maju dan video yang dijeda tetap dijeda.

### 03 · Filter awal folder
- [ ] Di ui/Screens.kt mulai sesi masuk folder dengan **Semua**. Pertahankan filter dan posisi gulir ketika kembali dari pratinjau dalam sesi yang sama. Keluar dan masuk lagi harus kembali ke Semua, termasuk folder berisi video saja.

### 04 · Urutan Folder Saya dan Beranda
- [ ] Tambahkan **Urutkan** di Folder Saya. Usulan nama A–Z atau Z–A, terbaru atau terlama, dan jumlah file terbanyak. Gunakan satu preferensi tersimpan dan satu fungsi pengurutan di kedua layar. Gunakan ID sebagai pemutus seri.
- [ ] Setelah Buat folder berhasil, tampilkan ID baru sekali di paling kiri dan gulir ke awal. Jika membuat beberapa folder berturut-turut, tampilkan yang paling baru dahulu. Hapus prioritas sementara saat menyegarkan atau berpindah menu. Jangan menulis ulang tanggal pembuatan.
- [ ] Uji urutan A–Z dengan membuat Zebra. Zebra muncul di kiri, lalu kembali di Z setelah refresh. Pastikan tidak ada kartu ganda atau pilihan urut hilang setelah aplikasi ditutup.

## Tahap 2 · Beranda, bantuan dan pembaruan

### 05 · Latar video kartu
- [ ] ui/CardBackground.kt → Pilih video → pangkas waktu → geser dan cubit dalam bingkai rasio kartu aktual → pratinjau berulang → Simpan. Usulan 1–8 detik, awal 4 detik atau sepanjang sumber bila lebih pendek. Tampilkan posisi awal, akhir dan durasi.
- [ ] Buat klip lokal tanpa audio, lindungi seperti media brankas, simpan gambar diam cadangan. Ganti latar lama hanya setelah klip baru terbaca. Bersihkan berkas sementara bila batal, gagal atau ruang habis. Jangan mengubah sumber.
- [ ] Putar berulang hanya ketika kartu terlihat dan brankas terbuka. Saat terkunci sembunyikan seluruh media. Uji potret, lanskap, rotasi, mulai ulang, sumber dihapus dan latar foto lama.

### 06 · Logo sebelum PIN
- [ ] Referensi 720×1280, 24 fps. Logo biru-toska berawal mendatar, naik tegak lalu menetap di tengah dengan bayangan lembut. Gunakan versi tanpa trek suara. Usulan ringkas gerakan menjadi 1,2 detik, skala proporsional, lalu transisi ke PIN.
- [ ] Hanya pada pembukaan awal. Lewati saat animasi sistem dimatikan atau pemuatan gagal. Uji bahwa PIN tetap wajib, tanpa kilatan isi brankas, suara maupun pengulangan setelah rotasi.

### 07 · Dukungan dan panduan
- [ ] ui/FeatureExtras.kt hapus Saran dan laporan masalah. Pertahankan situs resmi. Ganti tombol donasi menjadi [request cosplayer](https://sociabuzz.com/dywxsh/tribe). Sinkronkan teks dan bahasa di ui/Theme.kt.
- [ ] Tombol **Panduan fitur & tips** membuka panduan lokal dengan pencarian topik. Gunakan tangkapan layar build uji berisi data fiktif, sorotan tombol bernomor dan teks alternatif. Jangan tampilkan PIN, nama pribadi atau isi brankas asli.

| Topik | Langkah yang ditampilkan | Gambar panduan |
|---|---|---|
| Kartu | Pilih video, tarik kedua penanda waktu, atur bingkai, simpan | Penanda waktu dan batas kartu |
| Folder | Buka Folder Saya, pilih Urutkan, segarkan Beranda | Tombol urut dan folder baru |
| Pemutar | Cubit dua jari lalu geser area yang diperbesar | Posisi jari di luar kontrol |
| Quick Share | Pilih sumber, centang thumbnail, buat paket dan bagikan | Pilihan Utama dan folder |
| Duplikat | Bandingkan file, sisakan satu, pindahkan ke Sampah | Label kemiripan dan tombol pulihkan |
| Cadangan | Buat cadangan, simpan di lokasi terpisah dan uji pemulihan | Pemilih tujuan tanpa data pribadi |

### 08 · Unduhan ringkas
- [ ] Di AppUpdater.kt hapus daftar fitur dan teks pengganti catatan rilis saat menawarkan serta mengunduh pembaruan. Pertahankan versi, ukuran, progres, kesalahan koneksi, verifikasi, instalasi dan jalur situs cadangan. Catatan rilis di GitHub tetap tersedia.
- [ ] Uji respons dengan dan tanpa catatan, unduhan terputus dan checksum keliru. Jangan tawarkan instalasi setelah verifikasi gagal.

## Tahap 3 · Berbagi dan penyimpanan

### 09 · Quick Share
- [ ] ui/NearbyShare.kt → Kirim → Utama atau kartu folder dengan thumbnail dan jumlah file → kisi pratinjau → ringkasan jumlah dan ukuran → buat paket dengan kata sandi → pemilih Android.
- [ ] Simpan pilihan berdasarkan ID lintas folder. Kembali tidak mengosongkan pilihan, batal membuang pilihan dan paket sementara. Uji dua nama sama, folder kosong, kembali ke Utama dan penerimaan paket di perangkat kedua.

### 10 · Kapasitas di atas Pengaturan
- [ ] Tampilkan contoh **Astra Vault 3,2 GB dari 128 GB · 2,5%** dengan batang proporsional. Hitung 100 × (ukuran aplikasi + data aplikasi termasuk cache sekali) / kapasitas total volume internal. Kecualikan kartu SD dan cadangan di luar aplikasi.
- [ ] Hitung di luar utas UI, perbarui setelah impor atau pengosongan Sampah. Bila statistik gagal, tampilkan Tidak tersedia. Uji pembagi nol dan penggunaan di bawah 0,1%.

### 11 · Deteksi foto dan video duplikat
- [ ] Pengaturan → Cari duplikat → Foto, Video atau keduanya → Pindai. Proses lokal hanya ketika brankas terbuka, dengan progres dan Batal. Kecualikan Sampah. Batasi memori dengan pratinjau kecil dan indeks lokal terlindungi.
- [ ] Kelompokkan **Identik** berdasarkan isi asli, **Mirip** berdasarkan sidik visual gambar atau beberapa bingkai video, dan **Durasi sama** sebagai petunjuk tersendiri. Periksa orientasi dan ambil sampel pada 10%, 30%, 50%, 70% dan 90% durasi. Kalibrasi kemiripan dengan salinan terkompresi dan media berbeda.
- [ ] Tampilkan perbandingan thumbnail, lokasi, ukuran, resolusi, durasi dan alasan kecocokan. Tidak ada pilihan otomatis. Pengguna memilih salinan, mengonfirmasi jumlah, lalu memindahkannya ke Sampah. Pertahankan minimal satu per kelompok, cek ulang ID sebelum tindakan dan sediakan Pulihkan.
- [ ] Uji video berbeda berdurasi sama, gambar identik beda nama, foto serupa, file rusak, pembatalan dan penguncian saat pemindaian. Jangan mengklaim ruang sudah bebas sebelum Sampah dikosongkan.

## Sebelum rilis

- [ ] Uji unit pengurutan, filter awal, batas potongan, perhitungan kapasitas dan pemilihan duplikat. Jalankan build debug, lint dan CodeQL pada PR.
- [ ] Uji migrasi dari 1.5.2 dengan data contoh di perangkat Android 14 dan versi minimum. Periksa mode gelap/terang, layar sempit, terjemahan, pembukaan eksternal, pemulihan cadangan dan penggunaan memori.
- [ ] Lampirkan bukti uji dan gambar panduan. Pastikan kode versi masih tersedia sebelum menetapkan versi. Jangan mengubah application ID atau kunci penandatanganan.
