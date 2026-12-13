# Cinta Ilmu – Gemar Belajar

Aplikasi Android berbahasa Indonesia untuk pembelajaran kelas 2 SD.

## Login versi 1.1
- Guru: autentikasi menggunakan biometrik Android (sidik jari atau wajah yang didukung perangkat).
- Siswa: masuk menggunakan User ID dan PIN yang dibuat oleh guru.
- Guru dapat membuat akun siswa, mengganti PIN dengan menyimpan ulang User ID, menonaktifkan, mengaktifkan, dan menghapus akun.

## Catatan penting
Versi ini adalah prototipe login awal. Akun siswa dan hash PIN saat ini disimpan lokal di perangkat guru. Data belum tersinkron ke perangkat siswa lain. Untuk pemakaian kelas secara online, tahap berikutnya wajib menghubungkan autentikasi dan database cloud yang aman, termasuk penyimpanan materi, tugas, pengumpulan jawaban, dan nilai. Jangan gunakan data siswa sungguhan untuk pengujian prototipe lokal.

Biometrik menggunakan AndroidX BiometricPrompt. Data sidik jari/wajah tidak dibaca atau disimpan oleh aplikasi; verifikasi dilakukan oleh Android.

## Build
GitHub Actions membangun APK debug setiap ada push ke branch main.
