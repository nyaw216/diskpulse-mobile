# DiskPulse Mobile: spesifikasi

**Siapa dan masalahnya.** Siapa pun yang HP Android-nya penuh dan takut salah hapus, dari yang awam sampai yang teknis.

**Alur utama.** Buka → Mulai periksa → izinkan akses file → lihat berapa yang bisa dibersihkan → Bersihkan, atau pilih sendiri video dan file besar → hapus ke Sampah atau permanen → kembalikan dari Riwayat bila berubah pikiran.

**Kriteria terima**
1. Setelah izin diberikan, jumlah yang bisa dibersihkan muncul dalam 10 detik di HP kelas menengah.
2. Menghapus video ke Sampah lalu mengembalikannya dari Riwayat menghasilkan file yang sama persis di tempat semula.
3. Menolak setiap izin tetap memberi layar yang berguna dan jalan untuk berubah pikiran.
4. Aplikasi ditutup sistem di tengah penghapusan: saat dibuka lagi, laporannya sesuai keadaan sebenarnya.
5. Ukuran per aplikasi sama dengan Setelan Android.
6. Seluruh aplikasi tersedia dalam bahasa Indonesia dan Inggris, dan tetap terbaca di huruf 200%.
7. Tidak ada izin internet di aplikasi yang dirilis.
8. Angka di judul, tombol, dan konfirmasi selalu sama, dan hanya menghitung yang benar-benar bisa dihapus tombol itu.
9. Ketukan beruntun pada tombol hapus mana pun tidak menghapus apa pun tanpa konfirmasi yang terbaca.
10. Tetap lancar dengan 25.000 foto: membuka, mencari, memilih semua, memindahkan ke Sampah, dan menghentikannya di tengah jalan.

**Tidak termasuk.** RAM booster, antivirus, pendingin, pembersihan terjadwal, unggah ke cloud, fitur root, izin aksesibilitas.

**Data.** Setelan, folder terkunci, riwayat, dan sidik foto yang sudah disimpan di mode geser, hanya di HP itu. Bila hilang, file pengguna tidak terpengaruh.

**Risiko terbesar.** Salah hapus. Setiap penghapusan lewat satu penjaga (`Guard`), dibaca ulang tepat sebelum dihapus, dan ditulis ke riwayat sebelum dimulai.

**Stack.** Kotlin dan Jetpack Compose. `core` berisi logika murni yang bisa diuji di laptop, `app` berisi tampilan dan semua yang menyentuh Android. Android 11 ke atas.
