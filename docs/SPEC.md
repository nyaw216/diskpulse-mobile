# DiskPulse Mobile: spesifikasi

**Siapa dan masalahnya.** Siapa pun yang HP Android-nya penuh dan takut salah hapus, dari yang awam sampai yang teknis.

**Alur utama.** Buka → panduan singkat → izinkan akses file → lihat berapa yang bisa dibersihkan → Bersihkan, atau pilih sendiri di File saya dan Isi HP → lihat semua yang dipilih → hapus ke Sampah atau permanen → kembalikan dari Sampah atau Riwayat bila berubah pikiran.

**Kriteria terima**
1. Setelah izin diberikan, jumlah yang bisa dibersihkan muncul dalam 10 detik di HP kelas menengah.
2. Menghapus video ke Sampah lalu mengembalikannya dari Riwayat menghasilkan file yang sama persis di tempat semula.
3. Menolak setiap izin tetap memberi layar yang berguna dan jalan untuk berubah pikiran. Halaman izin tertutup sendiri begitu sakelarnya menyala. Membersihkan cache dan melihat ukurannya tidak membutuhkan akses penggunaan.
4. Aplikasi ditutup sistem di tengah penghapusan: saat dibuka lagi, laporannya sesuai keadaan sebenarnya. Hanya ditinggal ke aplikasi lain: pekerjaannya tetap berjalan sampai selesai (Android membatasinya sekitar tiga menit, sisanya lanjut saat dibuka lagi).
5. Ukuran per aplikasi sama dengan Setelan Android.
6. Seluruh aplikasi tersedia dalam bahasa Indonesia dan Inggris, dan tetap terbaca di huruf 200%.
7. Tidak ada izin internet di aplikasi yang dirilis.
8. Angka di judul, tombol, dan konfirmasi selalu sama, dan hanya menghitung yang benar-benar bisa dihapus tombol itu.
9. Ketukan beruntun pada tombol hapus mana pun tidak menghapus apa pun tanpa konfirmasi yang terbaca.
10. Tetap lancar dengan 25.000 foto: membuka, mencari, memilih semua, memindahkan ke Sampah, dan menghentikannya di tengah jalan.
11. Pilihan dari beberapa kelompok dan folder tersimpan bersama, bisa dilihat dan dibatalkan di satu layar, lalu dihapus sekaligus. Tidak ada file yang terhapus tanpa pernah tampil di layar itu.
12. Cache semua aplikasi dibersihkan tanpa meninggalkan aplikasi, dan yang dilaporkan adalah ruang kosong yang diukur. Ruang yang dipinjam selalu kembali, juga bila aplikasinya ditinggal atau dimatikan. Pinjamannya tidak membuat HP memperingatkan penyimpanan penuh; bila hampir penuh dan itu tidak bisa dihindari, konfirmasinya mengatakannya lebih dulu.
13. Bila Android mewajibkan tombolnya ditekan pengguna, halamannya terbuka tepat di sana, tertutup sendiri, dan yang berikutnya terbuka sendiri. Kembali tanpa menekan berarti aplikasi itu dilewati. Tidak ada yang harus dicari di Setelan, dan tidak ada yang harus dilanjutkan dengan tangan.
14. Di mode geser, tulisan muncul di sisi yang sama dengan arah gesernya, geseran cepat beruntun semuanya terhitung, dan bisa diulang dari awal kapan saja. Tombol hapusnya hanya mengenai kelompok yang sedang dipilah.
15. Percepat tidak membahas penyimpanan, kecuali bila hampir habis.
16. Panduan tampil lebih dulu saat aplikasi pertama kali dibuka.
17. Baris-baris di Isi HP dijumlahkan sama dengan ruang yang terpakai, dan baris teratasnya selalu bisa dibuka.
18. Tombol hapus selalu menyebut apa yang akan kena, juga bila yang dipilih ada di halaman lain.
19. Isi Sampah bisa dilihat dan dikembalikan satu per satu, tanpa baris lain berpindah tempat, juga yang dibuang lewat aplikasi lain. Foto, video, dan dokumen di dalamnya bisa dilihat dulu. Yang dikembalikan menyebut foldernya.
20. Akibat menghapus (bisa dikembalikan atau tidak, hilang juga dari chat atau tidak) terbaca tanpa menggulir di layar 360×640 dengan huruf sampai 130%. Di atas itu, akibatnya tetap di urutan pertama.
21. Tulisan punya kontras minimal 4,5:1 (WCAG) dan sekitar 60 (APCA) di kedua tema. Batang dan ikon yang membawa arti minimal 3:1.
22. Tidak ada keadaan yang disebut baik sebelum diperiksa.
23. Daftar yang lebih panjang dari layarnya selalu menampilkan batang tipis di kanan: seberapa panjang, dan sudah sampai mana.
24. Lima halaman utama bisa diperiksa ulang dengan menarik ke bawah, dan selalu juga lewat tombol.
25. Folder mana pun di dalam Isi HP bisa dimasuki, atau dicentang dan dihapus di tempat tanpa pindah halaman. Konfirmasinya menyebut nama foldernya.
26. Yang dicentang di File saya dan Isi HP tetap tercentang setelah aplikasinya ditutup Android, selama filenya tidak berubah. Yang centangnya dilepas di Bersihkan juga tetap terlepas.
27. File apa pun bisa dicari dari File saya menurut nama atau foldernya, tanpa menebak kelompoknya dulu. Mencentang hasilnya langsung memperlihatkan bilah pilihannya, tidak tertutup papan ketik.
28. Daftar di Riwayat bisa dikosongkan. File dan Sampah tidak ikut berubah.
29. Pilih otomatis hanya mencentang yang salinan atau versi lebih baiknya dibiarkan. Klip pendek dipilih lewat tombolnya sendiri.
30. Yang terdengar dari pembaca layar cukup untuk membedakan setiap centang, juga dua file yang bernama dan berukuran sama.

**Tidak termasuk.** Pembersih RAM palsu, antivirus, pendingin, pembersihan terjadwal, unggah ke cloud, fitur root, izin aksesibilitas.

**Data.** Setelan, folder terkunci, riwayat, yang centangnya dilepas di Bersihkan, dan sidik file yang dicentang atau disimpan di mode geser (bukan namanya), hanya di HP itu. Bila hilang, file pengguna tidak terpengaruh.

**Risiko terbesar.** Salah hapus. Setiap penghapusan lewat satu penjaga (`Guard`), dibaca ulang tepat sebelum dihapus, dan ditulis ke riwayat sebelum dimulai.

**Stack.** Kotlin dan Jetpack Compose. `core` berisi logika murni yang bisa diuji di laptop, `app` berisi tampilan dan semua yang menyentuh Android. Android 11 ke atas.
