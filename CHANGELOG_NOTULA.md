# Catatan perubahan Notula

Notula adalah fork dari [Trifer Noter](https://github.com/ICR-1/trifer-noter) buatan
Nousfercorp (rilis 1.3, lisensi Apache-2.0). Lisensi dan atribusi asli dipertahankan:
lihat `LICENSE`, `NOTICE`, dan layar Tentang/kredit di dalam aplikasi. Berkas ini mencatat
perubahan yang dibuat di fork ini, sesuai ketentuan Apache License 2.0.

## 0.1.2 — Cek Pembaruan dari dalam aplikasi (11 Desember 2026)

- Menu **Cek Pembaruan** baru di layar Pengaturan: memeriksa rilis terbaru repo
  publik tragulus/notula di GitHub lewat API publik (tanpa token/key),
  membandingkan tag rilis dengan versi terpasang, lalu mengunduh aset .apk
  rilis itu dan memicu installer Android (termasuk arahan izin "pasang
  aplikasi tidak dikenal" bila belum diizinkan).
- **Syarat rilis:** setiap rilis GitHub Notula harus memakai tag versi seperti
  `v0.1.2` dan menyertakan berkas `.apk` sebagai aset rilis, agar menu ini
  bisa menawarkan dan memasang pembaruan. Rilis tanpa aset .apk dilaporkan
  apa adanya di aplikasi.
- Alur rilis `.github/workflows/rilis.yml`: tiap versionName baru di main diterbitkan sebagai
  rilis `v<versi>` berisi `notula-<versi>.apk` (bertanda tangan kunci tetap dari secret
  `NOTULA_KEYSTORE_BASE64`, `NOTULA_KEYSTORE_PASSWORD` dan `NOTULA_KEY_ALIAS`). Tanpa secret itu
  rilis dilewati. Lint tidak lagi menggagalkan build rilis.
- Berkas baru: `update/AppUpdate.kt`, `res/xml/file_paths.xml`. Berkas yang
  diubah: `ui/settings/SettingsScreen.kt`, `AndroidManifest.xml` (izin
  REQUEST_INSTALL_PACKAGES + FileProvider), `res/values/strings.xml`,
  `app/build.gradle.kts` (versi 0.1.2).

## 0.1.1 — Revisi setelah uji di HP (11 Desember 2026)

- ID aplikasi menjadi `id.tragulus.notula` (namespace kode tetap, karena dipakai JNI).
  Aplikasi terpasang terpisah dari Trifer Noter.
- Logo baru "Titik dan baris": titik rekam merah di depan baris catatan, latar putih
  (ikon adaptif dan ikon monokrom).
- Tombol rekam di navigasi bawah tidak lagi terpotong garis atas.
- Layar **Pengaturan** baru, dibuka dari "Saya": tema (Ikuti sistem/Terang/Gelap),
  model suara (unduh atau hapus), ruang simpan, pengingat minta izin sebelum merekam,
  izin aplikasi, serta Tentang dan lisensi. Berkas baru: `settings/AppSettings.kt`,
  `ui/settings/SettingsScreen.kt`. Berkas yang diubah: `MainActivity.kt`, `NoterApp.kt`,
  `ui/home/HomeScreen.kt`, `res/values/strings.xml`, `res/drawable/ic_launcher_*.xml`.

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

- Penyesuaian dengan mockup final tahap 1 yang disetujui (11 Desember 2026):
  - Rekam: baris alat Foto / Lokasi / Catatan / Penanda; tiga yang pertama masih tempat
    (garis putus-putus, belum aktif, mode lapangan tahap 6). Tombol jeda merah 72dp dan
    tombol hitam berbentuk pil "Selesai & buat notulensi" (tetap menghentikan rekaman seperti
    tombol Selesai lama; pembuatan notulensi menyusul di tahap 3).
  - Berkas: kotak "Cari di semua rekaman" sebagai tempat (aktif di tahap 2).
  - Catatan: tombol Kirim ke AI berbentuk pil di samping tempat Ekspor (aktif di tahap 3).
  - Ikon baru `ic_foto`, `ic_lokasi`, `ic_catatan`; `ic_cari` dan `ic_ekspor` diambil dari
    `design/out/`. Komponen bantu `dashedOutline` dan `SoonBadge` di `Common.kt`.
- Workflow build: `setup-android` tidak lagi memasang paket `tools` yang sudah dihapus dari
  cmdline-tools (penyebab build gagal di langkah Set up Android SDK).

Belum termasuk di versi ini (tahap berikutnya): kamus istilah pribadi, label pembicara,
ekspor notulensi DOCX/PDF, mode lapangan, pencarian lintas rekaman, Paket AI satu
berkas, dan profil suara peserta.
