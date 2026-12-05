# MEMORA Photobooth

MEMORA adalah aplikasi photobooth desktop JavaFX untuk Windows x64. Buka **Mulai sesi foto** dari Beranda atau **Cara Kerja**. Untuk memulai dengan bingkai tertentu, buka **Bingkai** dari menu kiri, lalu pilih desain atau gunakan **Tambah bingkai** untuk mengimpor PNG. **Galeri** menampilkan foto sesi yang dipilih pengguna untuk dibagikan di perangkat ini.

## Memasang di Windows

Jalankan [MEMORA-Setup.exe](Installer%20Windows/MEMORA-Setup.exe) di Windows x64. Installer menyertakan runtime Java dan dependensi. Setelah pemasangan, buka **MEMORA** dari menu Start.

## Menjalankan dari kode sumber

Gunakan JDK 17 atau lebih baru. Pastikan `java` dan `javac` tersedia di PATH, lalu jalankan perintah ini di PowerShell dari folder proyek.

```powershell
.\run.ps1
```

Saat pertama dijalankan, skrip mengunduh dan memeriksa checksum JavaFX, OpenCV, ZXing, dan JCodec. Setelah itu, pengambilan foto dan ekspor dapat berjalan tanpa internet.

Jika memakai IntelliJ IDEA, buka folder yang berisi `run.ps1` dan jalankan skrip sekali untuk mengisi folder `.deps`. Kelas utama adalah `kilas.fx.Memora`.

## Struktur proyek

| Folder | Isi |
| --- | --- |
| [src/kilas](src/kilas) | Kode Java untuk kamera, editor, ekspor, galeri, unduhan, dan antarmuka JavaFX |
| [resources/kilas](resources/kilas) | Layout FXML, CSS, logo, dan ikon |
| [tests](tests) | Pengujian alur antarmuka |
| [docs](docs) | [Panduan mengedit antarmuka](docs/UI-MEMORA.md) dan [riwayat perubahan](docs/PERUBAHAN.md) |
| `Installer Windows` | Installer yang bisa dibagikan |
| `.deps` | Pustaka Java dan salinan lokal WiX jika tersedia |
| `build` dan `out` | Hasil kompilasi yang dibuat ulang oleh skrip dan IntelliJ |

## Alur sesi

1. **Sesi foto.** Gunakan **Pengaturan** untuk memilih jumlah foto, jeda, perangkat kamera, resolusi, atau batas FPS. Jika kamu sudah memilih bingkai sebelum sesi, jumlah foto mengikuti slot bingkai. Klik **Ambil foto** untuk memulai hitung mundur atau **Impor foto** untuk memakai foto dari komputer. Pratinjau bingkai diperbarui setiap kali foto masuk.
2. **Pilih bingkai.** Pilih Lavender, Krem, atau Tinta, atau klik **Impor PNG** untuk memakai desain sendiri. Tombol **Simpan template** menyediakan template yang bisa kamu edit di aplikasi desain.
3. **Tata letak.** Klik foto di pratinjau atau pilih nomor slot. Geser horizontal atau vertikal, ubah zoom, putar, atau balik foto agar pas.
4. **Filter.** Pilih Asli, Hitam putih, Sepia, Hangat, Dingin, atau Cerah. Terapkan ke satu foto atau semua foto.
5. **Video frame.** Putar pratinjau GIF berulang. Setiap slot webcam menampilkan cuplikan dua detik sebelum fotonya diambil. Foto impor tampil diam. Pilih filter GIF tersendiri di tahap ini.
6. **Timelapse.** Gunakan **Sebelumnya** dan **Berikutnya** untuk melihat satu foto per frame, atau **Putar** untuk memutar rangkaian. Pilih kecepatan 0,5×, 1×, atau 2×.
7. **Pemrosesan.** MEMORA membuat foto PNG, GIF, dan timelapse MP4. Jika sesi merekam gerakan kamera, MEMORA juga mengekspor cuplikan MP4 hingga 120 FPS. GIF memakai paling banyak sekitar 25 FPS.
8. **Hasil akhir.** Simpan berkas di komputer atau pindai QR untuk mengunduhnya dari Android atau iPhone. Klik **Tampilkan di galeri** dan konfirmasi jika kamu ingin foto muncul di Galeri untuk pengunjung berikutnya. Untuk menghapus salinannya, buka foto di Galeri lalu pilih **Hapus dari galeri**.

## Bingkai buatan sendiri

Siapkan PNG dengan latar desain dan 3, 4, atau 5 lubang transparan sesuai jumlah foto sesi. Pisahkan setiap lubang dan beri jarak dari tepi gambar. Kotak pembatas lubang juga harus terpisah. Ukuran maksimum 4.096 piksel per sisi dan 8,5 megapiksel.

## Kamera eksternal dan kualitas video

Gunakan webcam USB, kamera dengan perangkat tangkap, atau ponsel yang sudah terhubung sebagai webcam di Windows. Android yang kompatibel di Windows 11 dapat memakai fitur **Use as connected camera**. Untuk iPhone di Windows, gunakan aplikasi atau driver webcam virtual yang kompatibel. Pilih perangkatnya di MEMORA setelah kamera tersedia di Windows. [Panduan kamera Android dari Microsoft](https://support.microsoft.com/en-us/windows/apps/phonelink/use-your-mobile-device-s-camera)

Pilih kualitas dari mode otomatis hingga 4K UHD dan batas 30, 60, atau 120 FPS. MEMORA menunjukkan resolusi aktual dan FPS terukur. Hasil bergantung pada mode kamera, driver, koneksi, dan kecepatan komputer. Cuplikan dua detik sebelum jepretan menyimpan sampai 1.920 piksel di sisi terpanjang dengan anggaran 32 MiB per pose. MEMORA mengurangi jumlah frame bila perlu untuk menjaga pemakaian memori.

## Unduh lewat QR

Hubungkan ponsel dan komputer ke jaringan lokal yang sama. Biarkan halaman **Hasil akhir** tetap terbuka, lalu pindai QR dengan kamera ponsel dan buka halaman unduhan di browser. Tautan memakai HTTP lokal selama hasil sesi ditampilkan. Semua berkas dilayani dari komputer melalui jaringan lokal.

Jika halaman tidak terbuka, periksa apakah ponsel bisa menjangkau komputer. Jika Windows Firewall meminta izin jaringan untuk Java, izinkan akses di jaringan **Privat** yang kamu gunakan. Jaringan tamu dapat memblokir koneksi antarperangkat.

## Memeriksa aplikasi

```powershell
.\run.ps1 -BuildOnly
.\run.ps1 -SelfTest
.\run.ps1 -UiTest
```

## Membuat installer

Di Windows x64, gunakan JDK 21 dan WiX 3.x di PATH atau `.deps/wix314`. Jalankan `.\build-installer.ps1` dari folder proyek. Setelah installer berhasil disalin, skrip membersihkan folder sementara yang dibuat untuk paket tersebut.
