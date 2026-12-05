# Riwayat perubahan MEMORA

## MEMORA 3.3.1

- Antarmuka Swing lama dan installer Kilas dikeluarkan dari proyek. JavaFX tetap memakai penghubung Swing untuk konversi gambar dan koordinasi kamera.
- Pengujian ekspor pindah ke `src/kilas/export/StudioSelfTest.java`. Perintah `.\run.ps1 -SelfTest` dan `.\run.ps1 -UiTest` tetap sama.
- Dokumentasi tambahan berada di `docs`. IntelliJ memakai kelas utama `kilas.fx.Memora` dan mengenali folder `tests`.
- WiX lokal pindah ke `.deps/wix314`. Setelah installer berhasil dibuat, skrip menghapus folder sementara untuk paket tersebut.

## MEMORA 3.3

- Tata letak halaman dan pengaturan kamera kini memakai FXML. CSS mengatur tampilan, sedangkan pengendali Java menangani aksi dan data. Lihat [peta file dan contoh animasi](UI-MEMORA.md).
- Menu kiri bisa diringkas menjadi ikon. Saat sesi foto, menu disembunyikan agar pratinjau mendapat lebih banyak ruang. Logo dan ikon Beranda, Bingkai, serta Galeri tetap memakai aset Figma yang tersimpan di proyek.
- Tombol merespons sorotan dan tekanan. Halaman dan dialog JavaFX muncul dengan transisi singkat. Kartu bingkai, galeri, dan panduan menyesuaikan jumlah kolom dengan lebar jendela.
- Pemrosesan menampilkan persentase ekspor. Persetujuan untuk menampilkan foto di galeri tetap diperlukan.
- Skrip peluncur, IntelliJ, dan installer Windows menyertakan modul JavaFX FXML. Jalankan `.\run.ps1 -UiTest` untuk menguji alur antarmuka memakai gambar sementara.

## MEMORA 3.2

- Beranda, panduan, katalog bingkai, galeri, pemotretan, editor, dan hasil akhir kini dibuka melalui antarmuka JavaFX.
- Logo dan ikon Figma dipakai di navigasi. Gaya komponen berada di `resources/kilas/fx`, dengan transisi halaman dan animasi hitung mundur di JavaFX.
- Launcher sumber dan installer Windows x64 menyertakan JavaFX. Logika pemotretan, komposisi, ekspor, galeri, dan QR dipakai kembali dari MEMORA.

## MEMORA 3.0

- Nama aplikasi berubah menjadi **MEMORA**. Beranda dengan tombol **Mulai sesi foto** membawa pengguna langsung ke alur fotobooth.
- Galeri beranda menyimpan salinan PNG dari sesi yang dibagikan setelah konfirmasi. Foto disimpan di `%LOCALAPPDATA%\MEMORA\gallery` dan bisa dihapus melalui galeri.
- Desain bingkai bisa diimpor dari PNG dengan lubang transparan terpisah sesuai jumlah slot. Tambahan **Simpan template** menyediakan desain awal yang bisa diedit. Berkas PNG dapat mencapai 4.096 piksel per sisi dan 8,5 megapiksel.
- Pengaturan kamera dapat memilih webcam bawaan, kamera eksternal, atau ponsel yang sudah tersedia sebagai webcam di Windows. Pilihan resolusi sampai 4K dan batas sampai 120 FPS memakai kemampuan nyata kamera. [Panduan kamera Android dari Microsoft](https://support.microsoft.com/en-us/windows/apps/phonelink/use-your-mobile-device-s-camera)
- Cuplikan pra-jepret dua detik mendukung sisi terpanjang hingga 1.920 piksel, dengan anggaran 32 MiB per pose. Jika kamera merekam gerakan, tambahan `memora-cuplikan.mp4` bisa mencapai 120 FPS sesuai hasil tangkapan. GIF dibatasi sekitar 25 FPS. Foto PNG, GIF, dan timelapse MP4 tetap tersedia untuk sesi impor foto.
- QR tetap memberi akses unduhan melalui jaringan lokal. Halaman ponsel juga menampilkan cuplikan MP4 jika tersedia.
- Installer [MEMORA-Setup.exe](../Installer%20Windows/MEMORA-Setup.exe) untuk Windows x64 menyertakan runtime dan dependensi. `build-installer.ps1` bisa digunakan untuk membuat installer kembali dengan JDK 21 dan WiX 3.x.

## Kilas Photobooth

Versi sebelumnya menggabungkan kamera, pilihan tata letak, dan ekspor PNG di satu layar. Kilas sekarang memandu pengguna melalui delapan tahap, dari sesi foto sampai unduhan hasil lewat ponsel. Tangkapan layar yang dilampirkan memandu urutan tahap dan fungsi kontrol. Bingkai dan tampilan desktop dirancang untuk Kilas. [Referensi Funcam](https://funcam.id/id)

### Yang berubah di aplikasi

1. **Sesi foto.** Pengguna dapat mengambil 3, 4, atau 5 foto dengan hitung mundur, mengimpor foto, dan mengambil ulang foto yang dipilih. Setiap jepretan webcam menyimpan cuplikan dua detik sebelum foto diambil.
2. **Pilih frame.** Desain Lavender, Krem, dan Tinta punya pratinjau. Tiga foto memakai strip 640 × 1290 piksel, empat foto memakai grid 1220 × 918 piksel, dan lima foto memakai Cerita 896 × 1280 piksel.
3. **Tata letak.** Setiap slot dapat digeser, diperbesar, diputar, dan dibalik secara horizontal atau vertikal. Foto tetap dipotong pada batas slot.
4. **Filter.** Enam pilihan warna tersedia per foto, dengan tombol untuk menerapkan pilihan yang sama ke semua foto.
5. **Video frame.** GIF berulang memperlihatkan gerakan webcam dua detik sebelum jepretan pada masing-masing slot. Slot dari foto impor mengulang gambar yang sama. Pilihan filter GIF tersendiri tersedia.
6. **Timelapse.** Pratinjau berpindah satu foto setiap kali pengguna menekan **Sebelumnya** atau **Berikutnya**. Pemutaran otomatis dan tiga pilihan kecepatan ikut menentukan jeda antar-foto di MP4.
7. **Pemrosesan.** Progres ekspor ditampilkan saat aplikasi membuat `kilas-foto.png`, `kilas-video-frame.gif`, dan `kilas-timelapse.mp4` (H.264).
8. **Hasil akhir.** Ketiga berkas dapat disimpan ke komputer dan diunduh melalui QR di browser Android atau iPhone. URL sesi membuka unduhan melalui HTTP lokal saat layar hasil terbuka. Pengiriman berjalan langsung dari komputer ke ponsel di jaringan yang sama.

### Letak kode

| Lokasi | Tanggung jawab |
| --- | --- |
| `src/kilas/capture/` | Webcam, hitung mundur, foto diam, dan cuplikan dua detik per slot. |
| `src/kilas/edit/` | Desain bingkai, posisi dan filter per slot, serta pengaturan sesi edit. |
| `src/kilas/export/` | Komposisi akhir dalam PNG, pengodean GIF, dan pengodean timelapse MP4. |
| `src/kilas/share/` | Server HTTP lokal, URL sesi, QR, dan halaman unduh untuk ponsel. |
| `src/kilas/fx/` | Antarmuka JavaFX, panel kamera dan editor, pratinjau, serta navigasi delapan tahap. |
| `src/kilas/gallery/` | Penyimpanan foto yang disetujui untuk tampil di galeri. |
| `run.ps1` | Pengunduhan dependensi dengan checksum, kompilasi sumber Java, dan perintah untuk menjalankan atau menguji aplikasi. |
| `.idea/libraries/kilas_media.xml`, `TUBES PO1.iml` | Classpath ZXing dan JCodec untuk IntelliJ IDEA. |
| `README.md` | Cara menjalankan aplikasi, memakai setiap tahap, dan menghubungkan ponsel. |

### Repositori GitHub

- OpenPnP OpenCV 4.9.0-0, dependensi webcam dari versi sebelumnya. [openpnp/opencv](https://github.com/openpnp/opencv)
- ZXing Core 3.5.3, pustaka Apache-2.0 untuk membuat QR. [zxing/zxing](https://github.com/zxing/zxing)
- JCodec dan JCodec JavaSE 0.2.5, pustaka BSD-2-Clause untuk membuat timelapse MP4 dengan H.264. [jcodec/jcodec](https://github.com/jcodec/jcodec)
- Dua proyek photobooth dipelajari sebagai referensi pratinjau kamera, komposisi foto, dan animasi. Aplikasi Kilas memakai implementasi Java sendiri. [PhotoboothProject/photobooth](https://github.com/PhotoboothProject/photobooth) · [photobooth-app/photobooth-app](https://github.com/photobooth-app/photobooth-app)
