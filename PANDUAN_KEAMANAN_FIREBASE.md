# Panduan aktivasi keamanan Firebase — Cinta Ilmu

Kode backend dan aturan keamanan sudah tersedia di repositori ini.

## Yang sudah disiapkan
- Fungsi callable `submitAnswer` di `functions/index.js`: memeriksa kunci jawaban di server, menghitung nilai/bintang, lalu menyimpan hasil.
- Kunci jawaban dipisahkan ke koleksi `kunci_soal`; siswa hanya membaca koleksi `soal`.
- `firestore.rules`: siswa tidak boleh menulis nilai atau bintang pada `pengumpulan`.
- `storage.rules`: hanya guru yang boleh mengunggah atau mengubah materi.
- Android menggunakan Firebase Functions di region `asia-southeast2`.

## Sebelum digunakan
1. Pastikan akun guru yang sudah ada mempunyai dokumen `users/{UID_GURU}` dengan `role: "guru"`. Jangan mengubah akun siswa menjadi guru.
2. Buka aplikasi dengan akun guru yang sah dan masuk ke Dashboard Guru. Aplikasi akan memindahkan kunci jawaban lama dari dokumen `soal` ke `kunci_soal`. Tunggu pesan migrasi selesai sebelum siswa memakai versi baru.
3. Perbarui aplikasi siswa ke APK yang memakai fungsi `submitAnswer`.

## Deploy ke Firebase
Deployment harus dilakukan oleh pemilik proyek Firebase yang berwenang. Dari lingkungan yang sudah memasang Firebase CLI dan sudah login dengan akun pemilik proyek, jalankan dari folder repositori:

```bash
npm --prefix functions install
firebase deploy --only functions,firestore:rules,storage
```

Deploy Cloud Functions dapat memerlukan pengaktifan penagihan (paket Blaze) dan API Google Cloud yang diminta Firebase. Jangan membagikan service-account key, password, atau token Firebase di chat atau repositori publik.

## Catatan penting
Aturan baru akan menolak penulisan langsung dari aplikasi ke koleksi `pengumpulan`. Karena itu, deploy backend dan aturan keamanan harus dilakukan bersamaan dengan pemasangan APK versi baru. Jangan aktifkan aturan baru sebelum fungsi `submitAnswer` berhasil dideploy, atau pengiriman jawaban akan gagal.

Setelah deploy, uji dengan satu akun siswa: kirim jawaban benar dan salah, lalu pastikan guru melihat nilai dan bintang; pastikan siswa tidak bisa membaca `kunci_soal` atau mengubah dokumen `pengumpulan`.
