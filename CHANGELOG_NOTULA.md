# Catatan perubahan Kerani (dulu Notula)

Kerani adalah fork dari [Trifer Noter](https://github.com/ICR-1/trifer-noter) buatan
Nousfercorp (rilis 1.3, lisensi Apache-2.0). Lisensi dan atribusi asli dipertahankan:
lihat `LICENSE`, `NOTICE`, dan layar Tentang/kredit di dalam aplikasi. Berkas ini mencatat
perubahan yang dibuat di fork ini, sesuai ketentuan Apache License 2.0.

## 0.4.1 — Kerani bisa dibuka lagi di pemasangan baru (HP, 2 Januari 2027)

Versi HP 0.4.1 (versionCode 35). Versi komputer tidak berubah.

- Di pemasangan baru, 0.4.0 langsung tertutup saat dibuka. Penyebabnya izin untuk membedakan Wi-Fi dan paket data
  belum dicantumkan. Kalau 0.4.0 tidak bisa dibuka, pasang 0.4.1 di atasnya; tidak perlu menghapus aplikasi.
- Cek Pembaruan memakai alamat baru, tragulus/kerani. Berkas unduhan kini berawalan kerani.

Memperbarui dari 0.3.9 atau lebih lama: cadangkan dulu, seperti dijelaskan di catatan 0.4.0.

## 0.4.0 — Tampilan baru, pemisahan pembicara, dan impor lebih cepat (HP, 2 Januari 2027)

**Sebelum memperbarui, cadangkan rekaman dan transkrip yang penting.** Basis datanya berubah, dan perpindahan data dari
versi lama belum diuji di HP sungguhan, jadi data lama bisa hilang. Caranya: sinkronkan dengan komputer, atau ekspor
transkripnya ke Word atau PDF. Ekspor di versi lama hanya menyimpan teks; audionya ikut tersimpan lewat sinkron.

Versi HP 0.4.0 (versionCode 34). Versi komputer tidak berubah. Versi ujinya dicoba di Huawei Pura 80 Pro. Yang belum
dicoba di HP: gabung label pembicara, ekspor audio, dan perpindahan data dari versi lama.

- Tampilan baru: kartu putih membulat, tombol rekam merah, tema terang dan gelap, Pengaturan lebih ringkas.
- Impor rekaman memakai TinyASR. Di Huawei Pura 80 Pro, 1 jam rekaman selesai dalam 6 sampai 11 menit, termasuk
  memisahkan pembicara.
- Pembicara dikenali sambil teks ditulis. Kalimat dipotong saat suaranya berganti, dan batas kemiripan suara mengikuti
  rekamannya. Hasilnya belum sempurna.
- Daftar pembicara: dengarkan contoh suara, centang label yang ternyata satu orang, lalu gabungkan. Bisa diurungkan.
- Kata yang mesin kurang yakin diberi garis titik-titik dan bisa diketuk untuk dibetulkan.
- Rekaman dari aplikasi lain bisa dibagikan langsung ke Kerani.
- Rekaman audio bisa dikirim lewat Ekspor.
- Cari kata di dalam satu rekaman.
- Rapikan dengan Whisper sekarang pilihan, mati dari awal, dan dinyalakan di Pengaturan.
- Rekaman tidak terpotong bila aplikasi mati mendadak, dan unduhan model yang terputus dilanjutkan.
- Aplikasi mencoba memindahkan rekaman dan pengaturan dari versi sebelumnya secara otomatis.

## 0.3.9 — TinyASR menjadi mesin transkrip langsung (HP, 31 Desember 2026)

Versi HP 0.3.9 (versionCode 33). Versi komputer tidak berubah.

## 0.3.8 — Unduhan pembaruan tidak lagi terputus (HP, 24 Desember 2026)

Versi HP 0.3.8 (versionCode 32). Versi komputer tidak berubah.

- Unduhan pembaruan tetap jalan saat Pengaturan digulir atau ditutup, dan saat HP diputar. Sebelumnya unduhan batal
  begitu bagian Pembaruan keluar dari layar, lalu harus diulang dari awal.
- Unduhan yang terputus karena jaringan dicoba lagi sendiri dan dilanjutkan dari titik terakhir.

## 0.3.7 — Notula berganti nama menjadi Kerani (24 Desember 2026)

Versi HP 0.3.7 (versionCode 31) dan versi komputer 0.3.7 (Mac, Windows, Linux). Fungsinya sama; yang berubah nama yang
terlihat di aplikasi, notifikasi, hasil ekspor, penginstal, dan situs. Belum diuji di HP, Mac, dan PC sungguhan.

- Tentang (HP dan komputer) menjelaskan arti dan asal kata kerani.
- HP: pembaruan dipasang seperti biasa di atas Notula. Rekaman, pengaturan, dan pasangan komputer tetap.
- Mac: Kerani terpasang di samping Notula, bukan menimpanya. Seret Kerani ke Applications, buka, lalu hapus Notula.
  Rekaman langsung terbaca.
- Windows: Kerani terpasang di samping Notula. **Buka Kerani dulu, baru copot Notula.** Saat pertama dibuka, Kerani
  memindahkan rekaman, model, dan pasangan HP ke folder barunya sendiri.
- Windows: rekaman tidak lagi disimpan di folder pemasangan (%LOCALAPPDATA%\Notula), karena folder itu dihapus
  penginstal saat versi lama dicopot. Data kini di %LOCALAPPDATA%\KeraniData dan tidak ikut terhapus.
- Linux: .deb dan AppImage menggantikan Notula seperti biasa.
- HP dan komputer yang salah satunya masih Notula tetap bisa sinkron, dan berkas .notula tetap bisa dibuka. Nama berkas
  unduhan (notula-...) dan alamat GitHub belum berubah supaya Cek Pembaruan di versi lama tetap jalan.

## 0.3.6 — Layout HP dirapikan (24 Desember 2026)

Versi HP 0.3.6 (versionCode 30); versi komputer tidak berubah. Diperiksa lewat gambar layar hasil render (terang, gelap,
huruf 1,3 kali, HP miring); belum diuji di HP sungguhan.

- Beranda: bilah bawah lebih pendek dan tidak lagi tembus pandang ke daftar, ikon navigasi diberi nama, dan seluruh
  kapsul "Rekam rapat" bisa diketuk. Tiap rekaman punya ikon berwarna yang sama dengan di laci. Label status hanya
  muncul bila perlu perhatian (merekam, gagal, terhenti). Hapus pindah ke menu titik tiga.
- Detail: transkrip langsung terlihat saat rekaman dibuka. Rapikan, Pembicara, Komputer, Foto, Lokasi, dan Catatan jadi
  satu baris alat; kartunya terbuka saat diketuk. Tab menempel di atas saat digulir. Teks transkrip selebar layar, tiap
  pembicara punya warna, dan kalimat yang sedang diputar disorot. Bilah bawah hanya berisi pemutar; merekam dan impor
  dilakukan dari Beranda (rekam juga dari laci).
- Rekam: saat HP dimiringkan, tombol Berhenti merekam tidak lagi terjepit dan transkrip tampil di samping kendali. Ruang
  transkrip lebih luas. Merah hanya berarti merekam: tombol jeda netral, dan jadi merah saat dijeda untuk lanjut.
- Selesai merekam, Notula langsung membuka rekaman itu dengan kartu Rapikan terbuka (atau kartu Komputer bila HP
  dipasangkan), bukan kembali ke daftar. Bila memilih Buang, kembali ke Beranda.
- Pengaturan: tiap bagian dikelompokkan dalam satu kartu.
- Semua layar: tombol abu-abu yang menyatu dengan kartunya diganti hitam atau bergaris tepi. Tulisan terkecil naik dari 10 ke 11 sp, bagian durasi yang nol tidak ditulis ("48 mnt"), bilah kemajuan
  tanpa titik di ujung, dan bilah atas di mode gelap sewarna latar. Dialog, menu, dan kartu Komputer tidak lagi
  keunguan (warna bawaan Material).

## 0.3.5 — Teks live lebih cepat muncul dan lebih teliti (24 Desember 2026)

Versi HP 0.3.5 (versionCode 29). Komputer tidak berubah. Belum diuji di HP sungguhan.

- Model transkripsi live disiapkan saat Notula dibuka dan dipakai lagi oleh rekaman berikutnya. Sebelumnya dimuat ulang
  (±340 MB) tiap kali tombol rekam ditekan. Memorinya dilepas 2 menit setelah Notula ditinggalkan, saat memori HP
  menipis, atau saat Rapikan berjalan.
- Rapikan, Kenali pembicara, dan transkripsi impor dijeda selama merekam, lalu dilanjutkan sendiri. Memori model Rapikan
  juga dilepas selama itu. Sebelumnya semuanya
  berebut prosesor dengan teks live.
- Model live dikunci ke bahasa Indonesia dan huruf Latin. Kata yang tadinya ditulis dengan aksara lain lalu hilang kini
  ikut tertulis. Kesalahan kata pada 160 ucapan uji: 16,9% menjadi 15,7% (docs/benchmark.md §10).
- Awal ucapan setelah diam lama (±10 detik) tidak lagi hilang.
- Log proses mencatat lama muat model, waktu teks pertama, dan kapan teks tertinggal.

## 0.3.4 — Sampah, tombol Berhenti merekam, dan sinkron yang lebih aman (24 Desember 2026)

Versi HP 0.3.4 (versionCode 28) dan versi komputer 0.3.4 (Mac, Windows, Linux; nomor komputer melompat dari 0.3.1 supaya
sama dengan HP). Belum diuji di HP, Mac, dan Windows sungguhan.

### HP

- Tombol di layar rekam kini "Berhenti merekam". Rekaman langsung berhenti dan tersimpan, lalu Notula menanyakan Simpan
  atau Buang. Menutup pertanyaan itu sama dengan Simpan; yang dibuang masuk Sampah.
- Sampah (Pengaturan > Ruang simpan > Sampah): rekaman yang dihapus, juga yang dihapus lewat sinkron dari komputer,
  disimpan 30 hari dan bisa dikembalikan. Sesudah itu dihapus permanen saat Notula dibuka.
- Sinkron: rekaman yang gagal dibaca di satu perangkat tidak lagi dianggap dihapus. Sebelumnya rekaman seperti itu ikut
  terhapus di perangkat lain.
- Transkrip yang dikoreksi di HP kini membawa tanda koreksi ke komputer (kolom `edited` di .notula, ditulis hanya bila
  benar), jadi tidak hilang saat Rapikan diulang di HP atau di komputer.

### Komputer

- Hapus rekaman kini minta konfirmasi dan memindahkan rekaman ke Sampah (menu Berkas > Sampah) selama 30 hari.
- Transkrip ulang dan Rapikan mempertahankan kalimat yang sudah dikoreksi di HP, sama seperti di HP.
- Rapikan dengan Paling teliti memakai jendela penuh, dan kedua model memakai saringan pengulangan serta penjaga ekor
  yang sama dengan HP 0.3.3 (docs/benchmark.md §9; diukur untuk versi HP, belum diukur ulang di komputer). Di PC tanpa
  kartu grafis, Paling teliti jadi lebih lambat per potongan pendek.
- Dokumen rekaman yang rusak tidak lagi membuat rekaman hilang: salinan terakhir dipakai bila ada, atau dipulihkan dari
  HP saat sinkron. Berkas rusaknya disimpan sebagai doc.notula.rusak.

## 0.3.3 — Rapikan di HP lebih cepat (HP, 22 Desember 2026)

Versi HP 0.3.3 (versionCode 27). Versi komputer tidak berubah. Kecepatan diukur di server ARM, belum di HP.

- Model Paling teliti (Whisper large-v3-turbo) dibuat ulang sekali di HP menjadi q8_0 saat pertama dipakai, tanpa
  unduhan baru: ±2,8 kali lebih cepat per potongan. Butuh ±1,2 GB ruang kosong sebentar; unduhan lama dihapus setelah
  model baru terbukti bisa dimuat (akhirnya ±870 MB, sebelumnya ±570 MB). Bila ruang kurang, model lama tetap dipakai.
- Model Cepat (Whisper medium) ±1,4 kali lebih cepat per potongan dengan kernel KleidiAI (Arm) dan instruksi fp16.
- Kedua model: encoder tidak lagi dijalankan dua kali hanya untuk ekor potongan yang hampir senyap.
- Paling teliti kini memakai jendela penuh. Sejak 0.2.8 jendelanya dipendekkan sehingga ia sering mengulang atau
  mengarang kalimat di akhir potongan (salah 17,9% kata pada uji, kini 6,5%; Cepat 8,5%).
- Perkiraan waktu disesuaikan; ukuran kecepatan lama untuk Paling teliti dihapus saat model dibuat ulang.
- Rincian di docs/benchmark.md §9. Alat ukur baru: tools/bench/cpp dan workflow "Ukur mesin Whisper (ARM)".

## 0.3.2 — Pilih Rapikan di HP atau di komputer (HP, 13 Desember 2026)

Versi HP 0.3.2 (versionCode 26). Versi komputer tidak berubah.

- Saat HP terpasang dengan komputer, kartu di halaman rekaman kini bernama "Proses rekaman ini" dan memberi pilihan
  Rapikan "Di HP" atau "Di <nama komputer>". Sebelumnya tombol Rapikan di kartu itu selalu mengirim ke komputer,
  sehingga Rapikan di HP seolah tidak bisa dipilih.
- Bila Rapikan di HP belum bisa (model Whisper belum diunduh, ada proses lain berjalan, atau HP tidak mendukung),
  tombol Di HP abu-abu dengan keterangan alasannya. Catatan rapat tetap dikerjakan di komputer.

## 0.3.1 — Ganti nama pembicara dan bahasa otomatis di komputer (13 Desember 2026)

Versi komputer 0.3.1 (Mac, Windows, Linux). Versi HP tetap 0.3.0 karena tidak berubah.

- Nama pembicara kini bisa diganti di komputer: klik nama (bertanda pensil) di tab Transkrip, atau di daftar Peserta
  dan lama bicara pada tab Ringkasan. Nama baru berlaku untuk semua ucapan pembicara itu, ikut mengganti nama lama di
  catatan rapat (ringkasan, keputusan, penanggung jawab tindak lanjut), dipakai di ekspor, dan tersinkron ke HP.
- Nama yang pernah dipakai di rekaman lain muncul sebagai pilihan; kosongkan nama untuk kembali ke "Pembicara N".
- Di HP, nama pembicara tetap diganti dengan mengetuk nama di atas ucapan di transkrip.
- Bahasa otomatis tanpa perlu diatur: bahasa catatan rapat kini bawaannya Otomatis, yaitu mengikuti bahasa yang
  paling banyak dipakai di rapat itu (Indonesia atau Inggris), dan halaman Catatan rapat menyebut bahasa yang
  terdeteksi. Bahasa rapat (transkrip) tetap Otomatis per potongan ±20 detik, termasuk rapat campuran, dan bahasa
  tampilan tetap mengikuti sistem. Instalasi lama yang masih memakai pilihan bawaan "Indonesia" untuk catatan
  dipindah sekali ke Otomatis. Pilihan manual tetap ada di Pengaturan.

## 0.3.0 — Sinkron Wi-Fi HP–komputer, rilis terpisah, dan Notula untuk Linux (13 Desember 2026)

Versi HP 0.3.0 (versionCode 25) dan versi komputer 0.3.0. Mulai versi ini keduanya punya nomor versi dan rilis
sendiri.

- Sinkron lewat Wi-Fi: pasangkan HP dengan Mac/PC sekali lewat kode QR (di komputer: Pengaturan > HP > Pasangkan
  HP; di HP: Pengaturan > Sinkron dengan komputer > Pindai kode QR). Sesudahnya rekaman, transkrip, catatan rapat, dan kamus istilah tersinkron
  dua arah otomatis selama keduanya di jaringan yang sama (HP memeriksa saat app dibuka dan tiap 5 menit), atau lewat
  tombol Sinkronkan sekarang. Tanpa internet, cloud, maupun API; data dienkripsi (AES-256-GCM) dengan kunci yang hanya
  dimiliki perangkat yang dipasangkan.
- Bila rekaman yang sama diubah di kedua perangkat, versi terbaru dipakai dan versi lainnya disimpan sebagai salinan.
  Rekaman yang dihapus di satu perangkat ikut terhapus di perangkat lain, kecuali sempat diubah di sana.
- Dari halaman rekaman di HP, Rapikan dan Catatan rapat bisa diminta dikerjakan oleh komputer yang dipasangkan;
  hasilnya kembali ke HP pada sinkron berikutnya.
- Protokol sinkron bernomor versi, sehingga HP dan komputer dengan versi app berbeda tetap bisa sinkron.
- Rilis terpisah: versi HP diterbitkan dengan tag android-v<versi>, versi komputer dengan tag desktop-v<versi>.
  Cek Pembaruan di tiap perangkat hanya membaca kanalnya sendiri, jadi pembaruan khusus komputer tidak meminta HP
  memperbarui, dan sebaliknya. Rilis peralihan v0.3.0 berisi semua berkas agar instalasi lama ikut naik ke 0.3.0.
- Notula untuk Linux x64: AppImage (bisa memperbarui dirinya sendiri lewat Cek Pembaruan) dan paket .deb, dengan fitur
  yang sama dengan Windows (transkrip whisper.cpp CPU, GPU Vulkan bila tersedia, kenali pembicara, catatan rapat
  dengan model lokal). M4A/MP3 dibuka lewat ffmpeg yang terpasang di PC; WAV bisa tanpa ffmpeg.

## 0.2.20 — GPU Vulkan di Windows (13 Desember 2026)

Versi 0.2.20 (versionCode 24). Notula Windows kini bisa memakai kartu grafis untuk transkripsi. HP dan Mac tidak
berubah selain nomor versi.

- Transkrip, Rapikan, dan transkrip live di Windows memakai GPU lewat Vulkan (whisper.cpp v1.9.5 dengan backend
  Vulkan, pustaka notula_whisper_vk.dll) bila PC punya driver Vulkan dari kartu grafis (NVIDIA, AMD, atau Intel).
  Bila tidak ada driver Vulkan, pustaka gagal dimuat, atau tidak ada GPU yang cocok, Notula otomatis memakai CPU
  seperti 0.2.19.
- Pengaturan > Model suara > Akselerasi GPU (khusus Windows): Pakai GPU (Vulkan) atau Hanya CPU, dengan keterangan
  GPU yang sedang dipakai. Perubahan berlaku setelah Notula dibuka ulang.
- Teks di layar menyebut GPU atau CPU sesuai yang dipakai, dan log mencatat nama GPU.
- Kenali pembicara dan Catatan rapat di Windows tetap di CPU.
- Build Windows memasang Vulkan SDK LunarG di CI; lisensinya diterima atas persetujuan pemilik aplikasi.

## 0.2.19 — Notula untuk Windows (13 Desember 2026)

Versi 0.2.19 (versionCode 23). Notula kini juga ada untuk Windows 10/11 64-bit, dari kode desktop yang sama dengan
versi Mac 0.2.18. HP tidak berubah selain nomor versi.

- Installer `notula-windows-0.2.19.exe` di rilis GitHub yang sama. Dipasang per pengguna (tanpa hak admin) di
  %LOCALAPPDATA%, dengan pintasan di menu Start dan desktop. Data dan log di %LOCALAPPDATA%\Notula.
- Installer belum ditandatangani, jadi Windows SmartScreen memperingatkan saat pertama dibuka: pilih "More info" lalu
  "Run anyway".
- Fitur sama dengan Mac: tampilan ala Duet dengan bilah samping, logo beranimasi, dua bahasa (ID/EN), rekam dari
  mikrofon dengan transkrip live, impor M4A/MP3/WAV/.notula, Transkrip, Rapikan, Kenali pembicara, Catatan rapat
  offline (Qwen3 4B atau Gemma 3 4B), format catatan bergaya Markdown, ekspor Word/PDF/.md/Paket AI/.notula,
  Pengaturan, Cek Pembaruan, Kirim log, pil perekam melayang, dan ikon di baki sistem.
- Transkripsi, Rapikan, pembicara, dan catatan rapat berjalan di CPU (AVX2). Pilihan Rapikan bawaan di Windows adalah
  Cepat (Whisper medium). GPU (Vulkan) belum disertakan.
- Apple Intelligence tidak ada di Windows; pilihannya disembunyikan dan Otomatis memakai Qwen3 4B.
- Audio dibuka dengan Media Foundation bawaan Windows (pembantu kecil notula-decode), lalu diubah ke 16 kHz mono.
  WAV tetap bisa dibuka bila Media Foundation tidak ada.
- Cek Pembaruan di Windows mengunduh installer baru, membukanya, lalu menutup Notula agar berkas bisa diganti.
- Pustaka native Windows: whisper.cpp v1.9.5 (MIT), sherpa-onnx v1.13.8 (Apache-2.0, dengan ONNX Runtime, MIT),
  llama.cpp b12939 (MIT), semuanya dengan runtime C++ statis sehingga tidak perlu Visual C++ Redistributable.
- CI baru `build-windows.yml` membangun dan menguji installer di runner Windows; rilis.yml mengunggahnya ke rilis.

## 0.2.18 — Tampilan HP mengikuti Claude Duet Android (13 Desember 2026)

Versi 0.2.18 (versionCode 22). Penyempurnaan tampilan HP berdasarkan tangkapan layar Claude Duet Android dari pemilik
aplikasi, ditambah animasi kecil logo saat memuat di HP dan Mac. Logo dan warna aksen tetap milik Notula.

- Bilah atas melayang di Beranda: tombol bulat menu di kiri, logo Notula dalam lingkaran di tengah, tombol bulat Cari
  di kanan. Kotak cari di daftar diganti tombol ini.
- Laci samping baru: logo dan nama di atas dengan garis pemisah, kapsul "Semua berkas" dengan jumlah dan durasi,
  rekaman per tanggal sebagai anak bergaris sudut dengan ikon berwarna dan titik merah bila sedang diproses,
  "+ Rekaman baru", dan tombol bulat Pengaturan di pojok kiri bawah. HP belum punya fitur folder, jadi "+ Folder baru"
  pada Duet menjadi "+ Rekaman baru".
- Daftar rekaman sebagai kartu gelap membulat besar tanpa garis pemisah.
- Bilah input melayang berbentuk kapsul: tombol + (impor), keterangan, ikon mikrofon, dan tombol bulat putih bergambar
  gelombang suara untuk mulai merekam (merah berdenyut saat merekam). Di layar rekaman, pemutar audio ada di dalam
  kapsul ini.
- Kapsul navigasi bawah di Beranda: Berkas, Proses, Kamus istilah, dan tombol bulat Pengaturan terpisah di kanan.
- Layar Proses baru: semua proses berjalan (transkripsi, Rapikan, Kenali pembicara) dengan kemajuan, Batal (titik
  lanjut tetap disimpan), dan tombol Mode proses.
- Bilah atas layar rekaman memakai tombol bulat (menu, kembali, judul, hapus).
- Logo beranimasi kecil saat memuat: titik merah berdenyut pelan dan tiga baris muncul berurutan (sekitar 1 detik).
  Di HP pada layar pembuka (Android 12 ke atas), logo bilah atas dan logo laci saat ada proses atau unduhan model.
  Di Mac pada logo bilah atas dan bilah samping saat ada proses, serta saat model transkrip live dimuat. Animasi diam
  bila animasi sistem dimatikan (HP) atau "Kurangi gerakan" menyala (Mac).
- Semua fitur lama tetap ada: Mode proses, lanjut dari titik terakhir, Cek Pembaruan, Rapikan, Kenali pembicara,
  Kirim ke AI, Ekspor.

## 0.2.17 — Transkrip live di Mac dan tampilan HP ala Claude Duet (13 Desember 2026)

Versi 0.2.17 (versionCode 21). Satu rilis untuk HP dan Mac.

### Mac: transkrip live saat merekam
- Saat merekam di Mac, teks kini muncul langsung seperti di HP. Halaman "Rekaman baru" di jendela utama menampilkan
  kalimat yang sudah jadi dan teks sementara (abu-abu, miring) untuk bagian yang sedang diucapkan. Pil perekam melayang
  menampilkan kalimat terakhir secara ringkas di bawahnya. Bilah samping punya baris "Sedang merekam".
- Suara dipotong di jeda bicara (paling lama 15 detik per potongan) lalu ditranskrip dengan Whisper model Cepat di GPU
  Mac, memakai bahasa rapat dari Pengaturan (Indonesia, Inggris, atau otomatis untuk rapat campuran). Perekaman tidak
  pernah menunggu mesin; bila mesin tertinggal, antrean dikejar dan terlihat sebagai "Mengejar … dtk".
- Setelah Berhenti, sisa antrean dituntaskan dan transkrip live disimpan sebagai transkrip rekaman, jadi Transkrip penuh
  tidak perlu diulang. Bila model Cepat belum terpasang atau transkrip live tidak lengkap, Transkrip penuh berjalan
  seperti biasa setelah rekaman disimpan.
- Mesin Whisper kini punya tombol batal per model, sehingga transkrip live dan antrean proses tidak saling membatalkan.

### HP: tampilan ala Claude Duet (selaras dengan Mac)
- Laci samping (tombol menu di kiri atas, atau geser dari kiri di Beranda): kotak cari, Semua berkas, Sedang merekam,
  daftar rekaman per tanggal dengan persentase proses, dan baris bawah berisi jumlah rekaman serta Pengaturan.
- Layar rekaman: judul di bilah atas, tab membulat Transkrip | Catatan rapat | Ringkasan, dan teks transkrip dalam
  gelembung membulat. Tab Ringkasan baru berisi durasi, jumlah pembicara, jumlah tindak lanjut, ringkasan pembahasan dan
  keputusan, serta lama bicara tiap pembicara.
- Bilah bawah melayang: tombol impor (+), pemutar ringkas (di layar rekaman) atau keterangan (di Beranda), dan tombol
  rekam merah. Pengaturan dibuka dari tombol roda gigi di Beranda atau dari laci.
- Logo, warna, dan tombol tetap. Mode proses, lanjutkan dari titik simpan, Cek Pembaruan, Rapikan, Kenali pembicara,
  Kirim ke AI, dan Ekspor tetap ada.

## 0.2.16 — Catatan rapat rapi, tampilan Mac baru, dan dua bahasa (12 Desember 2026)

Versi 0.2.16 (versionCode 20). Catatan rapat di Mac kini tersusun seperti dokumen Markdown yang rapi, dan susunan yang
sama ikut ke ekspor dan ke HP. Jendela Mac dirombak ala Claude Duet, dengan pil perekam melayang dan ikon di bilah menu.
Antarmuka Mac dan HP bisa berbahasa Indonesia atau Inggris.

### Tampilan Mac baru (ala Claude Duet)
- Satu jendela: **sidebar kiri** yang bisa disembunyikan (tombol sidebar, cari judul/isi transkrip, mundur/maju),
  navigasi **Semua berkas** dan **Proses**, lalu rekaman dikelompokkan per hari dengan ikon gelombang berwarna.
- **Panel kanan satu kolom**: judul rekaman dengan menu tarik-turun (Transkrip, Rapikan, Kenali pembicara, Buat catatan
  rapat, Ekspor, Hapus), tab **Transkrip | Catatan rapat | Ringkasan**, isi dalam kartu membulat. Transkrip tampil
  sebagai gelembung per pembicara; tab Ringkasan berisi durasi, jumlah keputusan/tindak lanjut, lama bicara tiap
  peserta, dan ringkasan.
- **Bilah bawah melayang** (mirip kolom pesan Duet): tombol + untuk impor, pemutar audio, dan tombol rekam merah.
- Bilah judul transparan; ukuran jendela paling kecil 720×520, tombol membungkus ke baris baru, sidebar menyempit atau
  tersembunyi di jendela sempit. Memperbaiki teks yang jadi tegak satu huruf per baris dan tombol "Ekspo" terpotong.
- **Pil perekam melayang**: jendela kecil berbentuk kapsul, selalu di atas, bisa digeser; berisi rekam/jeda, waktu,
  gelombang suara, berhenti, buka Notula, dan tutup. Muncul sendiri saat merekam.
- **Ikon di bilah menu macOS** (logo titik dan baris; titik merah saat merekam): mulai/jeda/berhenti, tampilkan pil,
  kemajuan proses, rekaman terakhir, buka Notula, impor, Pengaturan, keluar. Menutup jendela utama tidak menutup app;
  klik ikon Dock atau bilah menu untuk membukanya lagi.
- **Rekam dari mikrofon Mac** (`engine/Recorder.kt`): PCM 16-bit mono, disimpan bertahap ke disk lalu jadi WAV saat
  berhenti, diimpor ke pustaka dan langsung ditranskrip. Rekaman yang tertinggal (app tertutup saat merekam) dipulihkan
  saat Notula dibuka. Info.plist memuat `NSMicrophoneUsageDescription`; bila 3 detik pertama sunyi total, app
  mengingatkan untuk memeriksa izin mikrofon.

### Dua bahasa
- **Antarmuka Mac** Indonesia/Inggris (`I18n.kt`, `tr("…", "…")`), pilihan di Pengaturan: Ikuti sistem (bawaan),
  Indonesia, English.
- **Catatan rapat** bisa dibuat dalam bahasa Indonesia atau Inggris (pilihan di Pengaturan dan di sebelah tombol Buat
  catatan rapat). Kunci JSON dan tata bahasa tetap sama; hanya isinya yang berganti bahasa. Bahasa catatan disimpan di
  `MeetingNotes.language`, dan judul bagian ekspor (Word, PDF, .md) mengikutinya.
- **Transkrip rapat campuran (Mac)**: pilihan Bahasa rapat Otomatis (bawaan), Indonesia, atau English. Otomatis menebak
  bahasa tiap potongan ±20 detik lewat deteksi bahasa Whisper, hanya Indonesia atau Inggris (Melayu, Jawa, Sunda dihitung
  Indonesia; Inggris dipilih hanya bila jelas lebih kuat).
- **Antarmuka HP** dalam bahasa Inggris (`values-en/strings.xml`, semua 396 teks) dan pilihan Bahasa di Pengaturan
  (Ikuti HP, Indonesia, English). Android 13+ memakai bahasa per aplikasi (`locales_config.xml`); Android 10–12 lewat
  `AppLanguage.wrap`. Beberapa teks yang masih ditulis langsung di kode (mis. isi ekspor HP) tetap berbahasa Indonesia.
- Transkripsi di HP tetap bahasa Indonesia (mesin transkripsi HP tidak diubah).

### Susunan catatan rapat
- Bagian tetap: judul dan info rapat (tanggal, durasi, peserta), **Ringkasan** singkat, **Pembahasan** per topik
  (subjudul dan butir), **Keputusan** bernomor, dan **Tindak lanjut** sebagai tabel (Apa, Siapa, Tenggat, Menit).
- Tiap butir menyebut menit asalnya (misalnya `[12:34]`). Di Mac menit itu bisa ditekan: audio diputar dari titik itu
  dan transkrip bergulir ke sana.
- Kolom catatan punya dua mode: **Lihat** (tampilan rapi, bawaan) dan **Sunting** (Ringkasan, Pembahasan bergaya
  `### Topik` / `- poin`, Keputusan per baris, kartu Tindak lanjut).
- Logika bersama di `core/NotesFormat.kt` (dipakai Mac dan HP). Penyimpanan tetap di `MeetingNotes` .notula:
  ringkasan dan topik sebagai Markdown di `summary`, menit `[mm:ss]` di akhir butir, dan kolom baru
  `ActionItem.dueText` untuk tenggat seperti diucapkan. Catatan 0.2.15 (`[menit N]`, `(tenggat: X)`) tetap terbaca.

### Keluaran model terstruktur
- Model tidak lagi menulis teks bebas. Tiap bagian transkrip dijawab sebagai satu objek JSON
  (`ringkasan`, `topik[{judul, poin[{teks, waktu}]}]`, `keputusan`, `tindak_lanjut[{tugas, siapa, tenggat, waktu}]`),
  lalu app yang menyusun catatan.
- Qwen3/Gemma (llama.cpp): `notula-llm -g tata.gbnf` memaksa jawaban mengikuti tata bahasa GBNF, jadi selalu bisa dibaca.
  `notula-llm --info -g` memeriksa tata bahasa itu (dijalankan di uji asap CI).
- Apple Intelligence: perintah baru `notula-ai generate-notes` memakai guided generation dengan skema
  (`DynamicGenerationSchema`); bila skema ditolak, jawaban biasa tetap diurai.
- Topik bernama sama dari beberapa bagian digabung; butir kembar dibuang. Jawaban yang terpotong batas token tetap
  dibaca sampai unsur utuh terakhir. Jawaban lama berformat baris tetap terbaca sebagai cadangan.

### Ekspor
- Word, PDF, dan Paket AI memakai susunan baru (subjudul topik, keputusan bernomor, tabel 5 kolom dengan Menit).
- Format baru **Catatan rapat (.md)**: dokumen Markdown rapi (enak dibuka di Obsidian, Notion, GitHub), transkrip
  opsional sebagai lampiran.
- `Block.Heading` mendapat `level` (2 untuk subjudul); penulis DOCX HP ikut merendernya lebih kecil.

### HP
- Impor .notula dari Mac: Pembahasan jadi teks polos berbutir per topik, tenggat dari `dueText`, menit tetap di tugas.

### Uji
- `NotesFormatTest` (core, 7 uji: menit, JSON model, jawaban terpotong, simpan dan baca ulang, catatan lama, teks HP).
- `NotesParseTest` dan `ExportTest` diperbarui (susunan baru, Markdown catatan, catatan lama tetap rapi).
- Uji asap Mac: tata bahasa GBNF diperiksa pengurai llama.cpp yang dibundel; ekspor .md dan .notula membawa tenggat
  dan topik.

## 0.2.15 — Catatan rapat offline, tampilan, dan ekspor di Mac (12 Desember 2026)

Versi 0.2.15 (versionCode 19). Perubahan terbesar di Mac (DMG di rilis yang sama). Di HP: tombol Impor kini juga bisa
membuka berkas **.notula** dari Mac.

**Mac: Buat catatan rapat (offline)**

- Tombol **Buat catatan rapat** di kolom kanan mengisi **Pembahasan** (ringkasan), **Keputusan**, dan **Tindak lanjut**
  (tugas, penanggung jawab, tenggat) dari transkrip, di Mac sendiri tanpa internet setelah model ada (`engine/Notes.kt`).
- Mesin: **Apple Intelligence** (model bahasa Apple di perangkat, lewat pembantu Swift `desktop/native-ai/notula_ai.swift`,
  Foundation Models) bila macOS 26+, Apple Intelligence menyala, dan model Apple mendukung bahasa Indonesia; selain itu
  **llama.cpp + Metal** (`desktop/native-llm`, llama.cpp b12939) dengan **Qwen3 4B Instruct 2507** atau **Gemma 3 4B**
  (Q4_K_M, ±2,5 GB, diunduh sekali saat pertama dipakai, bisa dihapus di Ruang simpan). Pilihan di Pengaturan > Catatan
  rapat: Otomatis, Apple Intelligence, Qwen3 4B, Gemma 3 4B. Otomatis beralih ke Qwen3 4B bila model Apple menolak.
- Transkrip panjang dipotong per bagian (±12.000 huruf untuk llama.cpp, ±4.500 untuk Apple), tiap bagian dicatat sendiri,
  lalu ringkasan bagian digabung jadi satu; keputusan dan tindak lanjut disatukan dan yang kembar dibuang. Bagian yang
  terlalu panjang untuk konteks model dibagi dua otomatis.
- Tiap butir menyebut menit transkrip asalnya, misalnya "[menit 14]". Hasil ditandai **Draf AI** sampai disimpan.
- Sunting seperti form catatan di HP: Pembahasan, Keputusan (satu per baris), kartu Tindak lanjut (Tugas, Penanggung jawab,
  Tenggat), Tambah tindak lanjut, Simpan catatan. Buat ulang meminta konfirmasi bila catatan sudah disunting.
- Berjalan di antrean proses yang sama (kemajuan per bagian, Batal menghentikan proses model). Hasil tiap bagian disimpan,
  jadi bila dibatalkan atau Mac mati, bagian yang sudah jadi tidak diulang.
- Kedua pembantu berjalan sebagai proses terpisah, jadi model yang macet tidak menutup app. Uji asap CI memeriksa keduanya
  terbundel dan bisa dijalankan; model bahasa tidak diunduh di CI.

**Mac: tampilan dan logo sama dengan HP**

- Ikon app dan ikon DMG dari logo HP "Titik dan baris" (`desktop/icons/make_icon.py` membuat `notula.icns` dari vektor
  `ic_launcher_*`). Logo juga di kepala daftar berkas dan di Tentang.
- Tema HP dipakai apa adanya: `ui/theme/Color.kt`, `Type.kt`, `Theme.kt` disalin dari `:app` saat build (putih bersih,
  teks hitam, abu-abu netral, mode gelap yang sama; merah hanya untuk rekam). Sebelumnya Mac memakai warna bawaan Material.
- Komponen gaya HP (`desktop/.../Ui.kt`): kartu datar bergaris tipis, judul bagian kecil berhuruf kapital, label status
  pil, tombol pil, tombol bersegmen di Pengaturan, ikon dari drawable HP.
- Daftar berkas seperti layar utama HP: "Semua berkas", jumlah rekaman dan total durasi, tombol impor bundar, status pil
  (Selesai, Belum ditranskrip, Mentranskrip, …), garis kemajuan tipis.
- DMG kini berisi pintasan **Applications** untuk diseret.

**Mac: Ekspor seperti di HP**

- Tombol **Ekspor** di atas transkrip (dan menu Berkas > Ekspor…) dengan pilihan **Word (.docx)**, **PDF**, **Paket AI
  (.md)**, **Paket AI (.zip)**, dan **Berkas .notula (buka di HP)**, lalu jendela simpan Mac (`engine/Export.kt`).
- Word dan PDF berisi info rapat (tanggal, durasi, peserta), **Pembahasan**, **Keputusan**, tabel **Tindak Lanjut** (No,
  Tugas, Penanggung jawab, Tenggat), dan bila dicentang **Sertakan transkrip lengkap**, lampiran transkrip. Susunannya sama
  dengan ekspor HP. Catatan yang masih Draf AI diberi keterangan "draf yang dibuat AI, periksa sebelum dibagikan".
- Word memakai penulis DOCX HP apa adanya (`export/DocxWriter.kt` disalin saat build). PDF memakai Apache PDFBox 3.0.3
  dengan tata letak PDF HP (A4, tabel bergaris, nomor halaman) dan fon Arial Mac; huruf yang tidak ada di fon (mis. emoji)
  menjadi "?" agar PDF tetap jadi.
- Paket AI memakai prompt notulen yang sama dengan HP (`ai/AiPrompts.kt`), info rapat, catatan rapat, dan transkrip
  lengkap dengan nama pembicara dan cap waktu.
- Tenggat yang ditulis Mac di dalam teks tugas, "(tenggat: Jumat)", dipisah ke kolom Tenggat.

**HP: buka .notula dari Mac**

- Impor di Beranda kini menerima berkas **.notula** (`importer/NotulaImport.kt`): judul, audio, transkrip, nama pembicara,
  Pembahasan, Keputusan, dan Tindak lanjut (tenggat dipisah ke kolomnya) masuk langsung tanpa transkripsi ulang, lalu
  catatannya terbuka. Pembaca .notula dari `:core` dipakai bersama; `:core` kini dikompilasi untuk Java 11 agar bisa
  dipakai HP.
- Pemindahan kode tanpa perubahan perilaku di HP: template dan teks prompt AI pindah ke `ai/AiPrompts.kt`, tipe `Block`
  ekspor pindah ke `export/Blocks.kt`, agar bisa disalin ke Mac.

**Lain-lain**

- Uji unit Mac baru `ExportTest` (susunan dokumen, tenggat, Paket AI, nama berkas, DOCX dan PDF tertulis) dan langkah uji
  asap ekspor di app hasil paket (Word, PDF, Paket AI, .notula dibaca balik).
- Uji unit Mac baru `NotesParseTest` (pembaca jawaban model, pemotong transkrip, pembuang butir kembar, kutipan menit),
  dijalankan di `:desktop:build`.

## 0.2.14 — Mesin Mac (Transkrip, Rapikan, Kenali pembicara) dan Rapikan HP yang terukur (12 Desember 2026)

Versi 0.2.14 (versionCode 18). Mac ikut 0.2.14, DMG-nya diunggah ke rilis yang sama.

**Mac (Apple Silicon)**

- **Impor M4A/MP3/WAV/AAC** diubah ke WAV 16 kHz mono dengan `afconvert` bawaan macOS (`engine/Audio.kt`), bentuk yang
  sama dengan rekaman HP, sehingga pemotong audio, label pembicara, dan titik simpan Android dipakai apa adanya.
- **Pustaka rekaman** di `~/Library/Application Support/Notula` (`engine/Library.kt`): rekaman tetap ada saat app dibuka
  lagi. Menu Berkas > Ekspor .notula (dengan audio, bisa dibuka di HP) dan Hapus rekaman.
- **Pemutar** WAV dengan putar/jeda, penggeser posisi, dan klik baris transkrip untuk lompat (`engine/Player.kt`).
- **Transkrip** (Whisper medium q8_0) dan **Rapikan** (model pilihan Pengaturan; bawaan Paling teliti, large-v3-turbo)
  berjalan di GPU Mac lewat whisper.cpp v1.9.5 + Metal (`desktop/native`, JNI `whisper_mac_jni.cpp`, terpisah dari mesin
  Android). Potongan maks. 20 dtk, pengisian celah, saringan halusinasi, dan gerbang segmen sama dengan HP.
- **Kenali pembicara** dengan sherpa-onnx v1.13.8 (pyannote 3.0 + 3D-Speaker), kode `SpeakerLabeler` yang sama dengan HP.
- **Model diunduh saat pertama dipakai** (bisa dilanjutkan bila terputus), dengan kemajuan di kartu proses.
- **Kartu proses**: fase, persen, perkiraan sisa waktu, antrean, tombol **Batal**. Titik simpan tiap 10 dtk (Transkrip,
  Rapikan) dan tiap jendela 3 menit (pembicara); Batal menyimpan kemajuan, tombol berubah jadi "Lanjutkan … (X%)", dan
  proses yang berjalan saat app ditutup dilanjutkan otomatis saat app dibuka.
- **Pengaturan** (menu Notula): tema, model Rapikan Cepat/Paling teliti, ruang simpan (unduh/hapus tiap model, ukuran
  pustaka), Proses (Hentikan semua proses, Kirim log), Pembaruan, Tentang + versi.
- **Cek Pembaruan** seperti HP 0.2.4+: membaca pengalihan `releases/latest`, mencari `notula-mac-<versi>.dmg`,
  mengunduhnya ke Unduhan (bisa dilanjutkan), lalu membukanya.
- **Log proses** di `~/Library/Logs/Notula/proses.log` (model, utas, waktu muat, RTF, sisa waktu; tanpa isi transkrip).
- **CI**: whisper.cpp dibangun dari tag resmi v1.9.5 dengan Metal, pustaka JNI sherpa-onnx osx-arm64 diambil dari rilis
  resminya, dibundel di Notula.app, ditandatangani ad-hoc, lalu diuji asap (`Notula --selftest`: pustaka termuat, JNI
  tersambung, konversi M4A). `rilis.yml` memanggil `build-mac.yml` dan mengunggah DMG ke rilis GitHub.

**HP (Android)**

- **Log Rapikan** kini mencatat model (id, berkas, ukuran, waktu muat), utas, RTF Whisper dan total per menit,
  jumlah panggilan, dan perkiraan sisa waktu; awal proses mencatat chip, inti aktif, frekuensi maksimum tiap inti, SMT.
- **Jumlah utas diukur, bukan ditebak** (`refine/RefineTuning.kt`, `ThreadTuner`): kandidat 4/3/2 utas dicoba bergiliran,
  dipilih yang paling cepat (selisih <5% = utas lebih sedikit), diuji ulang tiap 40 potongan atau bila kecepatan turun
  >1,5× (HP mulai panas).
- **Perkiraan waktu Rapikan dari kecepatan nyata HP ini** (`RefineSpeed`, per model) setelah satu Rapikan ≥5 menit
  audio; kartu kemajuan menampilkan "Perkiraan sisa ±X" setelah 2 menit.
- **Rapikan sebagian**: pilih rentang menit (penggeser) dan hanya bagian itu yang dirapikan; segmen di luar rentang dan
  segmen yang sudah disunting tidak disentuh. Titik simpan per rentang.
- **Mode proses** hanya tertutup bila layar ditahan 2 detik (sebelumnya satu sentuhan), dengan petunjuk di layar.
- Uji JVM `RefineTuningTest` (pemilih utas, pengukur kecepatan, format rentang) dijalankan di CI Build APK.

## 0.2.13 — Proses yang terhenti dilanjutkan, tidak mulai dari 0 (12 Desember 2026)

Versi 0.2.13 (versionCode 17).

- **Yang rusak di 0.2.11–0.2.12**: titik simpan Rapikan dan Kenali pembicara dihapus setiap kali proses berakhir tanpa
  hasil, kecuali saat proses mati mendadak. Jadi bila penjaga macet menghentikan proses (di 0.2.11 hal ini terjadi
  begitu layar dinyalakan lagi setelah CPU tertidur), bila ada galat, atau bila Batal ditekan, kemajuan hilang dan
  proses berikutnya mulai dari 0. Kini titik simpan hanya dihapus bila proses berhasil, atau bila pengguna memilih
  **Buang** di dialog Batal (`importer/Checkpoints.kt`, `JobEnd`).
- **Batal** menanyakan: Simpan kemajuan / Buang / Kembali. Tombol Batal di notifikasi dan "Hentikan semua proses"
  selalu menyimpan kemajuan.
- **Kartu kemajuan** mulai dari titik simpan, dengan tulisan "Melanjutkan dari X%, bukan dari awal".
- **Kenali pembicara**: jendela 10 → 3 menit, sehingga paling banyak ±3 menit audio yang diulang setelah terputus.
- **Transkripsi pertama** (impor dan rekaman langsung) kini bisa dilanjutkan: impor didekode utuh ke WAV dulu, lalu
  ditranskripsi dari WAV mulai dari akhir segmen terakhir yang tersimpan. Rekaman yang terputus (proses dimatikan saat
  merekam atau saat menyelesaikan sisa teks) dan rekaman yang transkrip langsungnya tertinggal saat dihentikan
  dilanjutkan otomatis; rekaman yang berstatus Terhenti mendapat tombol **Lanjutkan transkripsi**.
- Status Finalisasi yang terputus kini dipulihkan juga saat aplikasi dibuka.
- Uji JVM `ResumeTest` (dijalankan di CI Build APK): proses "dimatikan" di tengah lalu dijalankan lagi, untuk Rapikan,
  Kenali pembicara, dan transkripsi pertama; hasilnya harus sama dengan proses yang tidak terputus.
- Log proses mencatat titik simpan yang ditemukan, titik lanjut, dan apakah kemajuan disimpan atau dihapus.
- Versi Mac ikut 0.2.13.

## 0.2.12 — Log proses, Mode proses, dan penjaga macet yang keliru (12 Desember 2026)

Versi 0.2.12 (versionCode 16).

- **Penjaga macet diperbaiki**: Rapikan dan Kenali pembicara dihentikan bila tidak maju 10/15 menit. Waktu itu diukur
  dengan jam nyata, sehingga bila HP menidurkan CPU saat layar mati, begitu layar dinyalakan lagi proses langsung
  dianggap macet dan dihentikan. Kini diukur dengan jam aktif CPU (`SystemClock.uptimeMillis`).
- **Log proses** (`util/ProcessLog.kt`, `files/logs/proses.log`, maks. ±1 MB): mulai/berhenti layanan, wake lock,
  kemajuan tiap menit, layar nyala/mati, hemat daya, Doze, suhu, memori rendah, CPU yang sempat tidur walau wake lock
  dipegang, versi Android/MagicOS, bebas optimasi baterai, kelompok standby, dan alasan proses sebelumnya berakhir
  (Android 11+). Tanpa isi transkrip atau audio. Dikirim lewat **Pengaturan > Proses > Kirim log**.
- **Mode proses** (`ui/process/ProcessModeActivity.kt`): layar hitam yang tetap menyala dengan cahaya paling redup
  selama proses berjalan; sentuh untuk keluar, tertutup sendiri saat proses selesai. Ditawarkan saat Rapikan atau
  Kenali pembicara dimulai, dan ada tombolnya di kartu kemajuan.
- Versi Mac ikut 0.2.12.

## 0.2.11 — Rapikan dan Kenali pembicara dilanjutkan bila terputus (12 Desember 2026)

Versi 0.2.11 (versionCode 15).

- **Lanjut dari titik terakhir**: Rapikan menyimpan hasil tiap ±15 detik, Kenali pembicara tiap jendela 10 menit
  (`files/jobs/`). Bila HP menghentikan Notula (mis. layar mati di Honor/Huawei), proses dilanjutkan saat layanan
  dimulai ulang sistem atau saat Notula dibuka lagi, bukan mulai dari 0. Daftar proses tertunda: `importer/PendingJobs.kt`.
- **Layanan latar depan jenis specialUse** (Android 14+) untuk Impor, Rapikan, dan Kenali pembicara. Jenis dataSync
  dibatasi 6 jam per 24 jam sejak Android 15 lalu dihentikan sistem.
- **Bergiliran**: Rapikan dan Kenali pembicara tidak lagi berjalan bersamaan (keduanya memakai semua inti cepat dan
  saling memperlambat); yang kedua menunggu dengan notifikasi "Menunggu proses lain selesai".
- **Jumlah utas** whisper dan sherpa-onnx = inti di luar gugus paling lambat (2–4), bukan selalu 4.
- Versi Mac ikut 0.2.11.

## 0.2.10 — Pembicara tidak lagi terpecah jadi puluhan label (12 Desember 2026)

Versi 0.2.10 (versionCode 14).

- **Kenali pembicara**: ambang pengelompokan di dalam jendela 10 menit dinaikkan 0,5 → 0,8 (lebih sedikit pembicara
  semu). Setelah semua jendela selesai, pembicara yang sidik suaranya mirip (kosinus > 0,45) digabung, lalu pembicara
  dengan total bicara di bawah 20 detik digabung ke pembicara utama yang paling mirip.
- Hanya pembicara yang benar-benar mendapat baris transkrip yang disimpan, dinomori ulang 1..N menurut urutan bicara.
- **Ekspor dan Paket AI**: daftar peserta otomatis hanya memuat pembicara yang muncul di transkrip (berlaku juga untuk
  rekaman yang dikenali dengan versi lama).
- Berkas: `speakers/SpeakerLabeler.kt` (consolidate, ambang), `speakers/SpeakerService.kt`,
  `export/ExportDocument.kt`, `export/AiPackage.kt`.

## 0.2.9 — Kenali pembicara lebih cepat untuk rekaman panjang (12 Desember 2026)

Versi 0.2.9 (versionCode 13).

- **Kenali pembicara**: rekaman lebih dari 20 menit memakai geser jendela segmentasi 0,5 (separuh jumlah potongan
  dan sidik suara, sekitar 2× lebih cepat); rekaman pendek tetap 0,25.
- **Notifikasi** Rapikan dan Kenali pembicara menampilkan persen di judul ("Mengenali pembicara · 12%").
- **Label status** di halaman catatan mengikuti proses yang sedang berjalan (Mengenali pembicara, Merapikan,
  Mentranskrip), tidak lagi "Selesai".

## 0.2.8 — Pilihan model lebih jelas, Rapikan lebih cepat, proses jalan di latar (12 Desember 2026)

Versi 0.2.8 (versionCode 12).

- **Pilihan model Rapikan** di kartu Rapikan kini tombol bersegmen selebar sama: yang dipilih terisi (gelap di mode
  terang, terang di mode gelap), yang lain polos. Tanda centang "sudah terunduh" dihapus karena membingungkan.
- **Nama model**: "Medium (disarankan)" menjadi **Cepat**, "Turbo (lambat)" menjadi **Paling teliti**, dengan
  keterangan singkat di bawahnya (large-v3-turbo sekitar 8 kali lebih lama di HP).
- **Rapikan lebih cepat**: jendela encoder Whisper kini sebanding dengan panjang potongan (`audio_ctx` = 50 per detik
  + 100, maks. 1500), sama dengan `-ac auto` yang diukur di docs/benchmark.md (medium q8_0 WER 4,9%, RTF ±0,5).
  Sebelumnya selalu penuh 30 detik, sehingga pengisian celah 1–3 detik sama mahalnya dengan potongan 30 detik.
  Potongan yang hampir senyap (suara < 0,4 detik) dilewati. Perkiraan waktu disesuaikan (Cepat 0,55×, Paling teliti
  4,5× durasi audio).
- **Proses di latar** (`util/WorkPower.kt`): Whisper berjalan di utas khusus berprioritas latar depan, Kenali
  pembicara juga; wake lock Rekam, Impor, Rapikan, dan Kenali pembicara memakai nama yang dikecualikan penghemat daya
  Huawei/Honor (cara dari dontkillmyapp.com) di HP tersebut.
- Selama proses berjalan dan Notula tampil, layar dibiarkan menyala (cadangan bila HP tetap menahan proses di latar).
- Petunjuk Pengaturan baterai HP ditambah langkah Honor/Huawei (Peluncuran aplikasi › matikan Kelola otomatis).

## 0.2.7 — Rekaman dan transkrip tetap jalan saat layar terkunci (11 Desember 2026)

Versi 0.2.7 (versionCode 11).

- **Pengecualian penghemat baterai**: izin `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` dan `recording/BackgroundRun.kt`.
  Saat mulai merekam, bila Notula belum dikecualikan, muncul tawaran "Biarkan Notula jalan saat layar terkunci?"
  (sekali per sesi aplikasi). Pengaturan punya bagian baru **Perekaman di latar** berisi status izin, tombol
  Izinkan, dan petunjuk untuk HP Huawei, Honor, OPPO, realme, vivo, dan Xiaomi (Baterai > Tanpa batasan,
  Mulai otomatis, kunci di daftar aplikasi terbaru).
- **Menyelesaikan transkrip**: setelah Berhenti, wake lock kini tetap dipegang sampai sisa transkrip selesai
  (sebelumnya dilepas lebih dulu, sehingga HP bisa tidur saat layar mati). Batas tunggu mengikuti panjang antrean
  (2 menit + 2× audio tertunda, maks. 45 menit), bukan 2 menit tetap, jadi bagian yang direkam saat layar terkunci
  tidak terbuang. Notifikasi menampilkan sisa audio yang diproses.
- **Notifikasi rekam** menampilkan kalimat transkrip terakhir (diperbarui tiap 3 detik bila berubah) atau status
  "mengejar", sehingga transkrip terlihat jalan dari layar kunci.
- **Mikrofon dibungkam sistem**: dipantau dengan `AudioRecordingCallback`. Bila aplikasi lain (mis. asisten suara
  yang aktif saat layar mati) mengambil mikrofon, notifikasi dan layar Rekam memberi peringatan.
- **Layar Rekam** membaca transkrip dari basis data, jadi saat aplikasi dibuka lagi semua kalimat yang ditulis
  selama layar terkunci langsung tampil (tidak terbatas 300 baris).

## 0.2.6 — Batal berlaku untuk semua proses, Rapikan diberi batas waktu (11 Desember 2026)

Versi 0.2.6 (versionCode 10).

- **Batal** untuk Mentranskrip, Merapikan, dan Mengenali pembicara kini ditangani langsung di aplikasi
  (`importer/Jobs.kt`): kartu kemajuan langsung hilang, status rekaman dipulihkan (Merapikan kembali ke Selesai),
  lalu layanan latar diminta berhenti. Pembatalan juga dicatat di `ImportController`, sehingga layanan berhenti
  walau perintah Batal tidak sampai, dan laporan kemajuan yang datang belakangan diabaikan.
- **Pengaturan > Proses > Hentikan semua proses**: jalan keluar bila ada kartu yang tetap macet.
- **Rapikan**: penjaga waktu menghentikan whisper (lewat abort) bila satu potongan tidak selesai dalam 10 menit,
  dengan pesan yang jelas. Batal yang datang saat model sedang dimuat kini juga dihormati.
- Kartu kemajuan menampilkan lama berjalan (menit:detik), agar terlihat bahwa proses masih hidup walau persen
  belum naik.
- **Model Rapikan**: keterangan Turbo diperbaiki. Menurut docs/benchmark.md, large-v3-turbo q5_0 jauh lebih lambat
  di HP (RTF ±4,6 di Galaxy S23 Ultra) daripada Medium q8_0; Medium kini ditandai disarankan, Turbo "lambat", dan
  perkiraan waktu di kartu Rapikan memakai faktor Turbo.

## 0.2.5 — Batal selalu membersihkan Kenali pembicara yang macet (11 Desember 2026)

Versi 0.2.5 (versionCode 9).

- **Batal** pada kartu "Mengenali pembicara" kini langsung menghapus kartu dan galat lama di aplikasi, tanpa
  menunggu layanan latar menjawab. Sebelumnya Batal hanya menandai pembatalan, sehingga kartu bisa tertinggal di
  0% bila prosesnya tidak berjalan lagi; tombol Kenali pembicara pun ikut terkunci.
- Pembatalan yang datang saat tidak ada proses berjalan menutup layanan latar dengan rapi.
- Kenali pembicara lebih cepat: geser jendela segmentasi 2,5 dtk (sebelumnya 1 dtk) dan hingga 4 utas CPU.
- Batas "tidak ada kemajuan" dinaikkan ke 15 menit agar tahap segmentasi yang panjang tidak dihentikan terlalu cepat.

## 0.2.4 — Kenali pembicara tidak macet, Cek Pembaruan tidak terkena HTTP 403 (11 Desember 2026)

Versi 0.2.4 (versionCode 8).

- **Kenali pembicara**: galat lama (mis. "Failed to get field ID for windowShiftRatio" dari 0.2.1) dihapus begitu
  proses baru mulai. Kemajuan kini dilaporkan per potongan di dalam tiap jendela 10 menit (lewat
  `processWithCallback` sherpa-onnx), jadi tidak lagi diam di 0% selama jendela pertama.
- Kerja native berjalan di utas sendiri: **Batal** langsung berlaku, dan proses yang tidak maju selama 10 menit
  dihentikan dengan pesan yang jelas.
- Berkas model pembicara yang tidak utuh diperiksa dulu (sebelumnya bisa menutup aplikasi), dengan saran hapus
  lalu unduh ulang.
- Konfigurasi diarisasi diuji di luar Android dengan pustaka sherpa-onnx 1.13.8 (versi yang sama dengan APK):
  semua field terbaca.
- **Cek Pembaruan** membaca rilis terbaru dari halaman github.com/tragulus/notula/releases/latest, bukan dari API
  GitHub yang dibatasi 60 permintaan per jam per alamat IP (penyebab "GitHub menjawab HTTP 403" di jaringan
  seluler). API tetap dipakai sebagai cadangan.

## 0.2.3 — Pembaruan dari aplikasi lebih andal (11 Desember 2026)

Versi 0.2.3 (versionCode 7).

- **Cek Pembaruan** kini selalu mengunduh APK dari awal, memeriksa ukuran dan tanda tangannya sebelum
  installer dibuka, dan bila gagal membuka halaman rilis di peramban sebagai jalan cadangan. Ini mencegah
  galat installer "The parser did not find any certificates in the installation package" akibat unduhan rusak.
- APK rilis kini juga bertanda tangan skema v1 (selain v2/v3), untuk installer bawaan sebagian merek HP.
- Berkas yang diubah: `update/AppUpdate.kt`, `ui/settings/SettingsScreen.kt`, `app/build.gradle.kts`
  (versi 0.2.3, tanda tangan v1).

## 0.2.2 — Perbaikan Kenali pembicara, kartu Rapikan, tombol lapangan (11 Desember 2026)

Versi 0.2.2 (versionCode 6).

- **Kenali pembicara** tidak lagi gagal dengan "Failed to get field ID for windowShiftRatio". Kelas
  konfigurasi Kotlin kini memuat semua field yang dibaca libsherpa-onnx-jni.so bawaan (windowShiftRatio
  0,1 dan computeConfidence). Pesan galat diberi keterangan "Kenali pembicara gagal: …" dan dihapus
  otomatis setelah proses berhasil.
- **Kartu Rapikan** pindah ke tab Sumber (sebelumnya hanya di tab Catatan), lengkap dengan pilihan
  model Medium/Turbo dan tombol unduh.
- Tombol **Lokasi** dan **Catatan** di halaman rekaman kini menampilkan labelnya.
- Berkas yang diubah: `com/k2fsa/sherpa/onnx/OfflineSpeakerDiarization.kt`, `speakers/SpeakerService.kt`,
  `ui/detail/DetailScreen.kt`, `ui/detail/DetailParts.kt`, `res/values/strings.xml`,
  `app/build.gradle.kts` (versi 0.2.2).

## 0.2.1 — Pilih model Rapikan (11 Desember 2026)

Versi 0.2.1 (versionCode 5).

- **Dua model Rapikan**: Whisper medium (±820 MB, bawaan) dan Whisper large-v3-turbo q5_0
  (±550 MB, biasanya lebih akurat dan lebih cepat). Keduanya bisa terpasang bersamaan.
- Pilih model bawaan di Pengaturan > Model suara, atau langsung di kartu Rapikan pada halaman
  rekaman (tanda ✓ = sudah terunduh). Memilih tidak langsung mengunduh; unduh lewat tombolnya.
  Model yang tidak dipakai boleh dihapus.
- Berkas yang diubah: `asr/WhisperModelStore.kt` (WhisperVariant), `settings/AppSettings.kt`,
  `NoterApp.kt`, `MainActivity.kt`, `ui/settings/SettingsScreen.kt`, `ui/detail/DetailScreen.kt`,
  `res/values/strings.xml`, `app/build.gradle.kts` (versi 0.2.1). Mesin transkripsi tidak diubah.

## 0.2.0 — Kamus, cari, catatan rapat, ekspor, pembicara, mode lapangan (11 Desember 2026)

Versi 0.2.0 (versionCode 4). Pasang menimpa 0.1.2 tanpa hapus data.

- **Kamus istilah** (Pengaturan > Alat): istilah benar + ejaan salahnya. Dipakai otomatis di
  transkrip langsung, impor, dan hasil Rapikan; bisa diterapkan ke transkrip lama, diimpor dan
  diekspor sebagai teks (`Istilah = salah1, salah2`). Saat Tuan membetulkan satu baris transkrip,
  aplikasi menawarkan menyimpan koreksinya ke kamus.
- **Cari** di semua rekaman dari kotak cari di Berkas. Hasil per rekaman dengan menitnya;
  ketuk untuk membuka rekaman dan memutar dari titik itu. Semua kata harus ada, cocok di awal kata.
- **Catatan rapat** di tab Catatan: tempat, peserta, pembahasan, keputusan, tabel tindak lanjut
  (tugas, penanggung jawab, tenggat), dan hal yang masih terbuka.
- **Ekspor** dari halaman rekaman: Word (.docx, tanpa foto), PDF (dengan foto), dan
  **Paket AI** satu berkas (.md, atau .zip berisi foto) yang juga ada di layar Kirim ke AI.
- **Pembicara**: kenali siapa berbicara kapan, langsung di ponsel (sherpa-onnx, pyannote 3.0 +
  3D-Speaker ERes2Net). Model ±45 MB diunduh manual sekali dari Hugging Face, bisa dihapus di
  Pengaturan. Nama pembicara bisa diganti dan diingat sebagai **profil suara** untuk rekaman
  berikutnya (Pengaturan > Alat > Profil suara). Ambang bawaan: klaster 0,5; gabung antar-jendela
  0,45; cocok profil 0,6. Rekaman panjang diproses per 10 menit.
- **Mode lapangan** saat merekam: tombol Foto, Lokasi, dan Catatan aktif. Semuanya ditandai
  dengan menit rekaman dan muncul di linimasa transkrip serta ekspor. Izin lokasi baru diminta
  saat tombol Lokasi diketuk.
- Basis data naik ke versi 2 (migrasi otomatis, data lama tetap).
- Berkas baru: `data/NotulaRepository.kt`, `glossary/Glossary.kt`, `export/*`, `speakers/*`,
  `com/k2fsa/sherpa/onnx/OfflineSpeakerDiarization.kt`, `com/k2fsa/sherpa/onnx/SpeakerEmbeddingExtractor.kt`,
  `ui/detail/DetailParts.kt`, `ui/field/FieldTools.kt`, `ui/glossary/GlossaryScreen.kt`,
  `ui/search/SearchScreen.kt`, `ui/speakers/VoiceProfilesScreen.kt`.
- Berkas yang diubah: `data/db/*`, `data/RecordingRepository.kt`, `asr/LiveTranscriber.kt`,
  `importer/ImportService.kt`, `importer/ImportController.kt`, `refine/RefineService.kt`, `NoterApp.kt`,
  `MainActivity.kt`, `ui/home/HomeScreen.kt`, `ui/detail/*`, `ui/record/RecordScreen.kt`,
  `ui/settings/SettingsScreen.kt`, `ui/send/SendToAiScreen.kt`, `AndroidManifest.xml` (layanan
  pembicara, izin lokasi, kamera), `res/xml/file_paths.xml`, `res/values/strings.xml`,
  `app/build.gradle.kts` (versi 0.2.0), debug `UiGalleryActivity.kt`. Mesin transkripsi tidak diubah.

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
