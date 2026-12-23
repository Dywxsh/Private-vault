# Astra Vault untuk iOS

Prototipe native SwiftUI untuk iPhone dan iPad mulai iOS 17. Gunakan foto uji dan pertahankan salinan asli. Aplikasi ini belum tersedia di TestFlight atau App Store.

## Menjalankan dari Xcode

Siapkan Mac dengan Xcode, simulator iOS, dan XcodeGen. Jalankan perintah berikut dari direktori repositori.

```sh
cd ios
brew install xcodegen
xcodegen generate
open AstraVault.xcodeproj
```

Pilih skema **AstraVault** dan simulator iPhone. Jalankan **Product → Test** untuk menguji penyimpanan dengan kunci sementara. Untuk pengujian autentikasi, gunakan perangkat berkode sandi. Pilih tim di **Signing & Capabilities** dan sesuaikan bundle ID pengembangan bila diperlukan. Proyek Xcode dihasilkan dari `project.yml`, jadi simpan perubahan permanen di sana.

## Alur uji di perangkat

1. Buka brankas dengan Face ID, Touch ID, atau kode sandi perangkat. Batalkan autentikasi sekali dan pastikan koleksi tetap terkunci.
2. Impor foto uji dari **Foto** atau **File**. Batas per gambar 20 MB. Nama dari pemilih Foto dibuat otomatis. Pemilih File mempertahankan nama asli dan menambahkan nomor untuk nama kembar.
3. Cari berdasarkan nama, ketuk hati, lalu buka tab **Favorit**. Ketuk foto untuk melihat pratinjau dan pilih **Ekspor** untuk menyimpan salinan tanpa enkripsi di luar brankas.
4. Pindah ke aplikasi lain, lalu kembali. Pastikan brankas terkunci dan favorit tetap ada setelah dibuka kembali.

## Penyimpanan dan batasan

CryptoKit mengenkripsi setiap foto dan indeks metadata dengan AES-GCM menggunakan kunci 256 bit. Keychain mensyaratkan autentikasi pengguna dan kode sandi perangkat. Direktori brankas dikecualikan dari pencadangan perangkat. Menghapus aplikasi atau menonaktifkan kode sandi dapat menghilangkan akses secara permanen.

Belum ada pemulihan cadangan Android, video, animasi, CBZ, folder, penghapusan, atau sinkronisasi. Pratinjau menampilkan bingkai pertama. Pengujian otomatis belum mencakup biometrik, interaksi pemilih file, siklus hidup aplikasi, ataupun audit keamanan.
