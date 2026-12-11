# Catatan perubahan Notula

Notula adalah fork dari [Trifer Noter](https://github.com/ICR-1/trifer-noter) buatan
Nousfercorp (rilis 1.3, lisensi Apache-2.0). Lisensi dan atribusi asli dipertahankan:
lihat `LICENSE`, `NOTICE`, dan layar Tentang/kredit di dalam aplikasi. Berkas ini mencatat
perubahan yang dibuat di fork ini, sesuai ketentuan Apache License 2.0.

## 0.1.0 — Tahap 1: desain ulang tampilan (11 Desember 2026)

Hanya tampilan yang diubah; mesin transkripsi, logika rekaman, dan data tidak disentuh.

- Nama tampilan aplikasi menjadi **Notula**, versi 0.1.0.
- Palet baru gaya minimalis: putih bersih, teks hitam, abu-abu netral, dan satu aksen
  merah untuk tombol rekam. Mode gelap disesuaikan (hitam/putih/merah).
- Beranda: daftar berkas polos dikelompokkan per hari (Hari ini/Kemarin/7 hari
  terakhir/bulan), baris dengan garis pemisah tipis dan label status kecil, navigasi
  bawah sederhana dengan tombol rekam merah besar di tengah (Berkas — Rekam — Saya).
- Layar rekam: status teks polos dengan titik merah, penghitung waktu besar tipis,
  gelombang suara hitam, transkrip live polos tanpa kartu, tombol jeda/lanjut lingkaran
  merah besar, tombol selesai hitam.
- Detail: judul besar polos, tombol Kirim ke AI hitam berbentuk pil, tab Sumber/Catatan
  bergaris bawah, pemutar datar dengan tombol putar hitam, transkrip polos dengan cap
  waktu kecil abu-abu.
- Layar Tentang: menyebut Notula sebagai fork Trifer Noter; kredit Nousfercorp dan
  komponen sumber terbuka tetap ditampilkan.
- Ditambahkan `.github/workflows/build-apk.yml` untuk membangun APK debug di
  GitHub Actions (JDK 17, Android SDK platform 37, NDK 28.2, CMake 3.22.1).

Belum termasuk di versi ini (tahap berikutnya): kamus istilah pribadi, label pembicara,
ekspor notulensi DOCX/PDF, mode lapangan, pencarian lintas rekaman, Paket AI satu
berkas, dan profil suara peserta.
