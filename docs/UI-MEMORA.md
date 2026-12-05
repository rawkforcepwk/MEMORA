# Mengedit antarmuka MEMORA 3.3

Buka folder proyek yang berisi `run.ps1` di IntelliJ. Ubah satu halaman, simpan, lalu jalankan ulang `.\run.ps1` untuk melihat hasilnya. Kamu hanya perlu membuat ulang installer ketika akan membagikan versi baru.

## Peta halaman

Tata letak berada di [resources/kilas/fx](../resources/kilas/fx). Pengendali berada di [src/kilas/fx](../src/kilas/fx). [Memora.java](../src/kilas/fx/Memora.java) mengatur perpindahan tahap dan menjaga data sesi.

| Bagian | FXML | Pengendali dan isi utama |
| --- | --- | --- |
| Jendela | Shell | ShellController mengatur judul, menu kiri, konten, dan tombol navigasi bawah |
| Beranda dan panduan | Home, Guide | FxHome menghubungkan tombol mulai dan delapan kartu panduan |
| Bingkai dan galeri | Frames, Gallery | FxHome menangani pilihan dan impor PNG. GalleryController memuat foto, halaman berikutnya, dan konfirmasi hapus |
| Sesi foto | Capture, CaptureSettings | FxCapture menghubungkan kamera, hitung mundur, impor, pratinjau dan pengaturan |
| Penyuntingan | Editor, EditorFrames, EditorLayout, EditorFilters, EditorVideo, EditorTimelapse | FxEditor menghubungkan pratinjau di kiri dengan kontrol tiap tahap di kanan |
| Pemrosesan | Processing | ProcessingController mengikat indikator kemajuan ke pekerjaan ekspor |
| Hasil | Results | FxResults menampilkan foto dan QR, menyimpan berkas, serta meminta izin sebelum menambahkan foto ke galeri |

Untuk mengubah tulisan tombol, cari atribut `text` di FXML. Pertahankan `fx:id` dan `onAction` jika nama di Java tetap sama. [FxViews.load](../src/kilas/fx/FxViews.java) memasang pengendali saat memuat FXML. Jangan menambahkan `fx:controller` kedua. Java membuat komponen yang jumlahnya bergantung pada data, seperti kartu foto dan thumbnail.

## Warna, ukuran, dan jarak

- [memora.css](../resources/kilas/fx/memora.css) mengatur gaya bersama. Gunakan [home.css](../resources/kilas/fx/home.css), [capture.css](../resources/kilas/fx/capture.css), atau [editor.css](../resources/kilas/fx/editor.css) untuk perubahan lokal.
- Logo serta tiga ikon navigasi ada di [folder aset](../resources/kilas/assets). Tombol menu dan tanda tanya panduan digambar di JavaFX.
- Untuk layar 1280 × 720, gunakan teks isi 14 px, judul 18–22 px, jarak kontrol 8–16 px, dan tepi konten 18–24 px. Sudut kartu 8 px. Panel panjang bisa digulir.
- Pada 1920 × 1080, pertahankan ukuran teks dasar dan manfaatkan ruang untuk pratinjau serta kolom tambahan. Lebar menu berubah antara 208 dan 72 px. Bilah atas menampilkan judul halaman atau nomor tahap.

## Animasi

[UIAnimator.java](../src/kilas/fx/UIAnimator.java) menggunakan JavaFX dengan `Interpolator.EASE_OUT`. Tombol membesar saat disorot dan mengecil saat ditekan dalam 150 ms. Halaman bergeser 9 px selama 190 ms. Dialog JavaFX bergeser 6 px selama 180 ms. Pemilih berkas dan folder mengikuti tampilan Windows.

Contoh berikut menunjukkan cara memakai helper pada pengendali baru dengan komponen yang sudah dihubungkan melalui `fx:id`.

```java
@FXML private void initialize() {
    UIAnimator.fadeIn(logo, 180);
    UIAnimator.slideAndFadeIn(panel, 9, 190);
    UIAnimator.applyHoverScale(tombol, 1.02);
    menu.setOnAction(event -> UIAnimator.toggleSidebar(sidebar, 208, 72));
}
```

Tombol yang dimuat lewat `FxViews.load` atau dibuat lewat `FxViews.button` sudah mendapat efek otomatis. Untuk mengurangi gerakan, tambahkan `-Dmemora.reduceMotion=true` di VM options saat menjalankan Java.

## Pemeriksaan

Jalankan `.\run.ps1 -UiTest` untuk membuka jendela pengujian, mencoba menu, mengimpor gambar sementara, dan melewati semua tahap. Jalankan `.\run.ps1 -SelfTest` untuk memeriksa ekspor media. Kedua uji ini tidak memerlukan kamera fisik. Untuk menguji pemindaian QR secara langsung, gunakan ponsel di jaringan yang sama dan biarkan layar hasil terbuka.
