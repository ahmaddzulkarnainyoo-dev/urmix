# URMIX Home UX & “Lagi Ramai” — Rencana Bertahap

## Tujuan

Ada dua pekerjaan yang perlu dikerjakan berurutan dan direview sebelum implementasi:

1. Membuat beranda lebih rapi, konsisten, terasa responsif, dan nyaman dipakai.
2. Memastikan “Musik yang Lagi Ramai” berisi sumber tren yang benar-benar tren, bukan riwayat tontonan pengguna.

Rencana ini mengikuti struktur Android/XML yang sudah dipakai URMIX dan mempertahankan player, extractor NewPipe, Room, serta navigasi yang ada. Tidak ada redesign backend atau dependensi UI baru.

## Diagnosis saat ini

- Beranda screenshot menampilkan greeting, “Lanjutkan mendengarkan”, carousel “Musik yang Lagi Ramai”, dan mini-player. Implementasi layout home yang ditemukan berada di `app/src/main/res/layout/fragment_home.xml`, dengan wiring layar di `home/HomeFragment.kt` dan data di `home/HomeDataLoader.kt`.
- Loader trending meminta **default kiosk** dari service terpilih, lalu hanya menampilkan item yang lolos filter audio/video dan durasi 60 detik–15 menit. Kiosk default belum tentu chart musik; bisa jadi trending umum, livestream, atau konten populer lain.
- Lebih penting, saat kiosk gagal atau hasilnya kosong, `loadTrendingHistoryFallback()` memasukkan item dari history lokal ke adapter yang sama dan label yang sama. Akibatnya riwayat pribadi tampak seperti tren publik. History sendiri diurutkan berdasarkan waktu akses terbaru, bukan popularitas.
- `stream_history` hanya merekam tontonan lokal (dan dapat dimatikan melalui setting); data ini berguna untuk personalisasi “Lanjutkan”, bukan bukti tren global. Tanpa sumber chart/provider eksternal, aplikasi tidak bisa mengklaim lagu “sedang ramai” secara global.
- Carousel saat ini memakai kartu 156dp dengan artwork 140dp, judul/subtitle, dan badge video. Adapter mengganti semua data dengan `notifyDataSetChanged()`; belum ada skeleton/placeholder khusus saat loading section, dan heading tidak memberi affordance eksplisit untuk sumber atau refresh.
- Tema dasar sudah punya palet dark/deep-blue. Karena screenshot saja tidak menunjukkan seluruh state layar, audit visual lanjutan harus mencakup ukuran layar, teks panjang, loading/error/offline, serta mini-player saat playback.

## Arah produk yang disarankan

Pisahkan dua maksud berikut agar nama dan isi tidak menyesatkan:

- **Lanjutkan mendengarkan**: empat item history/recent playback milik pengguna; offline-capable dan tetap memakai Room.
- **Lagi Ramai**: hanya hasil chart/trending musik publik yang benar-benar disediakan service terpilih. Jangan pernah mengisi section ini dari history.

Kalau sumber publik tidak tersedia, sembunyikan section dengan empty state yang jujur atau tampilkan aksi coba lagi. Jangan diam-diam mengubahnya menjadi history. Jika produk memang menginginkan rekomendasi personal ketika offline, tampilkan sebagai section terpisah berlabel “Dari riwayatmu”, bukan sebagai trending.

## Tahapan kerja

### Tahap 1 — Konfirmasi scope dan kontrak perilaku

- Setujui pemisahan “Lanjutkan mendengarkan” (personal) vs “Lagi Ramai” (publik).
- Tentukan fallback saat chart publik gagal: rekomendasi menampilkan error/retry secara inline, atau section disembunyikan dengan pesan non-intrusif. Saran: pesan/retry hanya untuk kegagalan eksplisit; saat hasil memang kosong, section disembunyikan.
- Tetapkan batas item yang tampil (sekarang maksimal 10) dan kriteria konten yang boleh disebut musik.

**Hasil review:** keputusan perilaku dan definisi “ramai” yang disepakati sebelum coding.

### Tahap 2 — Perbaiki sumber “Lagi Ramai”

- Ganti pemilihan default kiosk dengan kiosk musik/chart yang eksplisit bila service terpilih menyediakannya; validasi jenis kiosk dan tangani ketidaktersediaan per service.
- Pertahankan extractor yang ada; jangan menambah scraping/API chart baru pada tahap ini.
- Hapus fallback history dari jalur trending. Pastikan kegagalan network, kiosk kosong, serta offline tidak dapat merender data pribadi di section publik.
- Gunakan history khusus untuk “Lanjutkan mendengarkan”, deduplikasi empat item terbaru bila query saat ini bisa mengembalikan record stream berulang, dan abaikan URL invalid.
- Tambahkan state per section (loading, success, empty, error/offline) agar kegagalan bisa dijelaskan dan dicoba ulang tanpa mengganggu bagian lain.
- Jika service terpilih memang tidak punya chart musik, jangan menyebut data kiosk umum sebagai musik ramai. Tampilkan unavailable state yang jelas atau sembunyikan section sesuai keputusan Tahap 1.

**Hasil:** definisi data tidak menyesatkan dan fallback terpisah jelas.

### Tahap 3 — Polish UI/UX beranda

- Rapikan hierarki: greeting/hero, recent listening, trending publik, lalu bagian personal lain; konsistenkan margin, ukuran heading, tinggi kartu, dan jarak antar-section.
- Pertahankan dark/deep-blue sebagai identitas; gunakan aksen seperlunya untuk state aktif, bukan menambah warna dekoratif acak.
- Tampilkan skeleton ringan saat memuat dan empty/error state yang punya aksi yang masuk akal. Hindari lompatan layout ketika section muncul/hilang.
- Perhalus animasi masuk section/card dan transisi state dengan durasi singkat; hormati Android “remove animations”/animator scale 0 dan jangan animasikan scrolling atau playback berlebihan.
- Periksa clipping/ellipsize judul panjang, metadata uploader, target sentuh, focus/keyboard, content description, kontras, dan kartu di layar kecil/landscape serta font besar.
- Perjelas affordance kartu/playing state dan pastikan mini-player tetap terlihat, tidak menutupi konten atau kontrol sistem. Reuse kontrol player yang ada; tidak membuat player state kedua.
- Optimalkan update carousel dengan diff sederhana hanya bila implementasi yang ada terbukti menimbulkan flicker; jangan menambah abstraksi atau animasi kompleks tanpa manfaat terukur.

**Hasil:** layar rapi dan state-state utamanya dapat dipakai, bukan sekadar mockup screenshot.

### Tahap 4 — Validasi dan rollout

- Regression test kontrak sumber: trending hanya dari kiosk/chart publik; fallback history hanya memengaruhi recent listening; offline/error/empty tidak bocor antar-section.
- Cek extractor untuk service terpilih dan minimal satu service yang tidak mendukung chart musik.
- Review tampilan loading, data panjang, empty/error/offline, playback aktif di mini-player, dan layar kecil.
- Build/check yang relevan setelah implementasi; jangan mengubah database schema kecuali ditemukan kebutuhan yang tidak dapat dipenuhi dengan query yang ada.

**Kriteria selesai:** tidak ada history personal di section publik, nama section cocok dengan asal data, playback existing tetap bekerja, dan state visual utama terbaca serta dapat diakses.

## File dan area yang kemungkinan tersentuh

- UI/wiring: `app/src/main/res/layout/fragment_home.xml`, layout kartu home terkait, `app/src/main/java/com/winatra/urmix/home/HomeFragment.kt`, `HomeCarouselAdapter.kt`, dan resource string/drawable/dimen yang benar-benar dibutuhkan.
- Data: `app/src/main/java/com/winatra/urmix/home/HomeDataLoader.kt`; query Room hanya jika deduplikasi/urutan recent memang belum sesuai kebutuhan.
- Cakupan regression: tes sumber home yang ada dan tes terarah untuk kontrak data/state baru. Jangan memodifikasi schema atau history global tanpa kebutuhan.
- Mini-player kemungkinan dimiliki layar/player host di luar `home/`; saat implementasi perlu telusuri owner dan binding aktual sebelum mengeditnya.

## Risiko dan keputusan yang sengaja tidak diasumsikan

- **Ketersediaan chart per service:** NewPipe kiosk tidak menjamin chart musik global/harian pada semua service. Tanpa provider yang memberi data chart, hasil publik mungkin tidak ada. Rencana ini tidak mengarang ranking atau mengklaim popularitas dari history lokal.
- **Makna “ramai”:** bisa berarti chart global, trending pada service, atau konten yang paling sering diputar pengguna. Saran di atas menggunakan chart/trending publik untuk section itu; history tetap personal.
- **Ruang lingkup visual:** screenshot menunjukkan home Android portrait, tetapi bukan seluruh aplikasi. Iterasi awal fokus beranda dan mini-player yang terlihat; audit menyeluruh semua screen adalah pekerjaan terpisah.
- **Animasi:** prioritasnya feedback/state dan polish ringan, bukan motion berlebihan yang mengganggu aksesibilitas atau performa.

## Yang sengaja belum dikerjakan

- Belum ada perubahan schema, provider/API chart baru, atau animasi masuk; animasi ditahan sampai state UI dan build bisa diverifikasi agar tidak menambah gerakan yang salah/jank.
- Belum menambah login, telemetry, atau dependensi baru.
- Belum mengklaim audit visual semua halaman karena bukti yang tersedia saat ini screenshot home dan source home.

## Progres implementasi

- **Langkah data (selesai):** home hanya meminta kiosk dengan ID `trending_music`; fallback ke riwayat lokal dihapus. Service tanpa kiosk tersebut, hasil kosong, dan error menghasilkan section trending kosong.
- **Langkah polish aksesibilitas (selesai):** heading section ditandai sebagai heading aksesibilitas dan carousel tidak lagi menampilkan overscroll glow.
- **Langkah status trending (selesai):** section sekarang memberi status loading, kosong/tidak tersedia, gagal beserta tombol coba lagi, dan offline; status diterjemahkan untuk Indonesia.
- **Build (belum terverifikasi):** pemeriksaan IDE melaporkan tidak ada error pada loader. Gradle compile belum dapat dijalankan karena wrapper harus mengunduh Gradle 9.6.1 tetapi akses jaringan proses ditolak (`Permission denied: getsockopt`).
- **Langkah akhir (selesai):** state konten tanpa layout jump, feedback gagal/offline dengan retry, heading aksesibilitas, dan overscroll glow carousel dibersihkan. Tidak ada animasi dekoratif baru: belum ada interaksi baru yang membenarkan gerakan tambahan, dan perubahan list sudah ditangani adapter RecyclerView.
- **Validasi akhir:** pemeriksaan IDE tidak menemukan error pada file Kotlin/XML/string yang diubah; `git diff --check` bersih. Build dan tes tidak dijalankan sesuai instruksi pengguna.
