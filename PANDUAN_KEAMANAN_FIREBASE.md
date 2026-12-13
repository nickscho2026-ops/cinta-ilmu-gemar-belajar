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


## Langkah perbaikan Permission Denied melalui HP

File aturan di GitHub tidak otomatis aktif di Firebase. Error `Migrasi kunci jawaban gagal: PERMISSION_DENIED` paling mungkin terjadi karena aturan aktif di Firebase Console belum sama dengan file `firestore.rules`, atau profil guru tidak memiliki `role: "guru"`.

1. Buka https://console.firebase.google.com/ dan pilih proyek **cinta-ilmu-gemar-belajar**.
2. Buka **Firestore Database** > **Rules / Aturan**.
3. Buka https://github.com/nickscho2026-ops/cinta-ilmu-gemar-belajar/blob/main/firestore.rules di tab lain, lalu salin seluruh isi file.
4. Kembali ke Firebase Console, tempel seluruh isi file ke editor Rules, lalu tekan **Publish / Terbitkan**.
5. Di tab **Data**, buka koleksi `users` dan dokumen UID akun guru. Pastikan field `role` bertipe string dan nilainya persis `guru`.
6. Tutup aplikasi Cinta Ilmu sepenuhnya, buka kembali, lalu masuk sebagai guru. Jangan menghapus koleksi atau dokumen yang sudah ada.

Aturan Firestore yang diterbitkan mengizinkan guru mengelola `soal` dan `kunci_soal`, tetapi melarang siswa membaca kunci atau mengubah nilai. Jangan mengganti aturan dengan aturan publik seperti `allow read, write: if true`.

## Catatan deployment backend

Cloud Function `submitAnswer` juga harus dideploy agar siswa dapat mengirim jawaban dengan penilaian di server. Deployment fungsi memerlukan Firebase CLI dan dapat memerlukan paket Blaze. Perintah dari lingkungan yang memiliki Firebase CLI dan sudah login sebagai pemilik proyek:

```bash
npm --prefix functions install
firebase deploy --only functions,firestore:rules,storage
```

Jangan membagikan password, token, atau service-account key di chat atau repositori publik. Jangan aktifkan aturan baru sebelum fungsi tersedia bila APK siswa sudah memakai alur `submitAnswer`.
