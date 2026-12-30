# PLAN: URMIX Audio Enhancement Suite

**Lokasi file:** `f:\urmix/PLAN_AUDIO_FEATURES.md`
**Status:** Kode fitur selesai; build sengaja tidak dijalankan sesuai instruksi peminta
**Basis:** URMIX Blueprint v2 (`URMIX_Winatra_Blueprint_v2.md`), NewPipe Extractor, ExoPlayer, Room DB, Supabase Remote Config, Kotlin + Java, Android View system
**Mode:** Act — agent AI dapat langsung melanjutkan implementasi berdasarkan dokumen ini

---

## 0. Ringkasan Eksekutif

URMIX saat ini sudah memiliki pemutaran audio-first dasar (mini player, full player, background playback, queue). Rencana ini menambahkan 6 fitur inti untuk memperkuat pengalaman pemutar musik ala Spotify/YouTube Music:

| # | Fitur | Deskripsi Singkat | Prioritas |
|---|-------|-------------------|-----------|
| 1 | **Lyrics / Lirik** | Tampilkan lirik lagu (tersinkronisasi waktu) dari sumber eksternal | Tinggi |
| 2 | **Equalizer** | 5-10 band EQ + preset + bass boost/virtualizer, disimpan di SharedPreferences/DataStore | Tinggi |
| 3 | **Crossfade & Gapless** | Transisi halus antar track dalam queue tanpa jeda audibel | Menengah |
| 4 | **Home Screen Widget** | Widget layar utama Android untuk kontrol cepat pemutaran | Menengah |
| 5 | **Android Auto** | MediaBrowserService lengkap untuk layar mobil | Menengah |
| 6 | **Podcast Detection** | Deteksi otomatis konten podcast (durasi panjang/kategori/remote config) | Rendah |

---

## 1. Batasan & Prinsip Arsitektur

Adaptasi langsung dari `URMIX_Winatra_Blueprint_v2.md` §13.2:

1. **Satu playback session saja.** Tidak boleh membuat instance player baru saat switch mode/fitur.
2. **UI hanya observer/controller.** State playback tidak boleh hidup di UI.
3. **Reuse engine yang ada.** ExoPlayer, MediaSession, PlayQueue, PlayerService — jangan tambah engine kedua tanpa keputusan tertulis.
4. **Semua teks baru masuk ke resource string** dan wajib punya terjemahan Bahasa Indonesia (`values-in/strings.xml`).
5. **Gunakan token warna/dimens/icon yang ada** sebelum membuat asset baru.
6. **Fitur yang belum didukung source harus graceful:** sembunyikan kontrol atau tampilkan alasan, jangan tombol palsu.
7. **Tidak ada cloud sync.** Data tetap lokal-only (Room + SharedPreferences/DataStore).

---

## 2. Rincian Per Fitur

### 2.1 Lyrics / Lirik Lagu

**Tujuan:** Pengguna bisa melihat lirik lagu yang sedang diputar, idealnya tersinkron dengan posisi playback.

**Sumber data (urutan preferensi):**
1. Lirik yang disertakan dalam metadata stream (jika ada dari extractor).
2. Sumber eksternal ringan (MisicMatch/Genius/LRC) — ambil via HTTP ringan dengan timeout pendek, cache lokal.
3. Fallback: tampilkan "Lirik tidak tersedia" dengan tombol coba lagi.

**Komponen UI:**
- Panel lirik di full player (audio mode) — bisa toggle show/hide.
- Mode layar penuh untuk lirik (karaoke-style, teks besar, highlight baris saat ini).
- Sinkronisasi: highlight baris lirik berdasarkan posisi playback saat ini (dari `PlaybackListener` / `MediaSession`).

**File yang terlibat:**
- `player/ui/VideoPlayerUi.java` — tambah toggle/tampilkan panel lirik.
- `player/ui/MainPlayerUi.java` — integrasi lirik di audio mode.
- Buat `player/lyrics/LyricsRepository.kt` — fetch + cache lirik.
- Buat `player/lyrics/LyricsView.kt` + layout XML — rendering baris lirik dengan highlight.
- `res/values/strings.xml` + `res/values-in/strings.xml` — string lirik.

**Catatan AI agent:** Verifikasi dulu apakah NewPipeExtractor menyediakan lirik dalam `StreamingService` sebelum menambah scraping eksternal. Jika tidak, implementasi sederhana via HTTP ke sumber publik dengan cache 24 jam.

---

### 2.2 Equalizer & Sound Enhancement

**Tujuan:** Pengaturan suara (equalizer, bass boost, virtualizer, reverb) yang tersimpan per pengguna.

**Implementasi:**
- Gunakan `android.media.audiofx.Equalizer`, `BassBoost`, `Virtualizer` bawaan Android (terkait dengan `AudioSessionId` ExoPlayer).
- UI: 5 band equalizer dengan slider, preset bawaan (Normal, Bass Boost, Classical, Dance, Flat, Vocal, etc.), opsi simpan preset kustom.
- Simpan pengaturan ke `SharedPreferences` atau `DataStore` (tidak perlu Room untuk ini).
- Terapkan ke `PlayerService` saat playback dimulai; persist di seluruh sesi.

**File yang terlibat:**
- Buat `player/equalizer/EqualizerManager.kt` — inisialisasi dan penerapan EFX Android.
- Buat `settings/equalizer/EqualizerSettingsFragment.kt` — UI pengaturan equalizer.
- `res/values/colors.xml` — gunakan aksen Deep Blue `#1A56DB` untuk slider aktif.
- `AndroidManifest.xml` — pastikan `FOREGROUND_SERVICE` dan audio focus tetap aktif saat equalizer berubah.

**Catatan AI agent:** Equalizer Android memerlukan `AudioSessionId` dari ExoPlayer. Pastikan tidak bermasalah saat audio session berubah antar track. Jika ExoPlayer tidak expose audio session id dengan mudah, gunakan `AudioAttributes` saat membangun player.

---

### 2.3 Crossfade & Gapless Playback

**Tujuan:** Transisi halus antar track dalam queue (crossfade) dan tanpa jeda (gapless).

**Implementasi dan batas arsitektur:**
- `MediaSourceManager` sudah memuat jendela track sekitar track aktif; pertahankan satu `ExoPlayer` dan playlist yang ada. Ini adalah gapless/preload, bukan fitur kedua.
- ExoPlayer 2.19.1 tidak memberi overlap dua window pada satu player. Jangan menyebut fade berurutan sebagai crossfade dan jangan membuat player kedua. Implementasikan **transition fade** satu player: turunkan volume sebelum perpindahan otomatis lalu pulihkan volume setelah track baru mulai. Jika sumber/seek/manual next tidak aman, lewati fade dan lanjutkan biasa.
- Default transition fade off (`0 ms`); saat aktif durasi 1–5 detik, default 2 detik. Volume asli/mute harus dipulihkan dan timer dibatalkan saat pause, seek, error, perubahan queue, pergantian mode, atau destroy.
- Gapless tidak punya toggle palsu: jika preload gagal, pemutaran tetap mengikuti perilaku queue standar dan tidak menjanjikan tanpa jeda.

**Acceptance:** preferensi lokal tervalidasi; hanya transisi otomatis audio-ke-audio yang menerima fade; tidak ada player/session tambahan; lifecycle tidak meninggalkan player senyap.

### 2.4 Home Screen Widget

**Tujuan:** widget Android yang mengontrol sesi `PlayerService` yang sama.

- Tambahkan `AppWidgetProvider`, deklarasi receiver/widget provider XML, layout `RemoteViews`, dan ikon monochrome yang sudah ada.
- Tampilkan judul/artis (fallback URMIX), play/pause, previous, next, serta artwork bila metadata tersedia. Semua aksi menuju `MediaSessionCompat`/`PlayerService`; jangan buat playback atau queue sendiri.
- Perbarui saat metadata, state, queue, dan artwork berubah; gunakan `MediaControllerCompat.Callback` atau jalur notifikasi yang sudah ada. `PendingIntent` harus immutable pada API yang mensyaratkan dan request code/action membedakan kontrol.
- Tidak ada akses jaringan dari widget; artwork yang belum ada memakai ikon bawaan. Tap body membuka app/player.
- Sediakan ukuran minimum/resize dan description/accessibility untuk kontrol.

**Acceptance:** widget bisa ditambah dari launcher, menampilkan state aktif, mengontrol sesi yang sama, dan tetap aman ketika service belum berjalan (play membuka app; kontrol lain no-op).

### 2.5 Android Auto

Android Auto **sudah** memakai `PlayerService : MediaBrowserServiceCompat`, `MediaSessionCompat`, `MediaBrowserImpl`, dan `MediaBrowserPlaybackPreparer`. Jangan membuat service/session kedua.

- Audit tree browse, package validation, metadata, browse actions, search/voice intents dan media button pada implementasi tersebut.
- Sajikan root yang stabil, playable item dengan ID unik dan metadata minimum, pagination/limit, serta error compat untuk caller tidak sah/konten gagal.
- Semua pemilihan item/transport diarahkan ke queue dan session aktif. Hindari artwork besar/call jaringan pada main thread.
- Hanya ubah hal yang belum terpenuhi; tulis hasil audit dan device/manual validation yang belum bisa dijalankan.

**Acceptance:** client media mobil dapat connect/browse/play/pause/skip/search tanpa membuat playback kedua; untrusted caller ditolak sesuai kebijakan yang ada.

### 2.6 Podcast Detection

**Tujuan:** klasifikasi lokal untuk memberi pengalaman audio/podcast yang tepat tanpa menebak lewat durasi saja.

- Tambah satu classifier deterministik yang memakai `StreamType`, durasi, title/uploader/category/tags/description yang tersedia. Bukti eksplisit seperti kategori/tag podcast atau kata kunci episode lebih kuat daripada ambang durasi; durasi panjang saja hanya kandidat, bukan kepastian.
- Provider tanpa metadata memadai hasilnya `UNKNOWN`, bukan podcast. Jangan lakukan scraping baru atau call remote config untuk klasifikasi.
- Gunakan hasil untuk menampilkan badge/section podcast dan mempertahankan urutan; jangan mengubah item, URL, history, queue, autoplay, atau kecepatan playback.
- Aktifkan kembali carousel Podcast home yang sudah ada hanya bila dapat diisi dari sumber yang tersedia; bila tidak ada item, sembunyikan section. Jangan pin URL channel hard-coded.
- Tests deterministik mencakup podcast eksplisit, video musik panjang, short, audio unknown, dan metadata kosong.

**Acceptance:** tidak ada false positive hanya karena durasi, section kosong tidak tampil, dan tidak ada data pengguna yang dikirim ke cloud.

## 3. Spesifikasi lintas fitur dan urutan kerja

1. Audit API/dependency dan callers; pertahankan perubahan lokal. Implementasikan tanpa build (kecuali diminta kemudian).
2. Tambah string Inggris + Indonesia, preferensi lokal dengan default yang aman, dan semua lifecycle cleanup.
3. Lyrics: gunakan metadata extractor jika tersedia; jika tidak, satu repository LRCLIB HTTPS dengan query title+artist, timeout pendek, parsing LRC/plain text, cache Room/local 24 jam, dan cancel request ketika lagu berubah. Jangan kirim URL stream, account ID, atau histori; jangan scrape Genius/Musixmatch. Jika match tidak cukup yakin/network gagal, state unavailable + retry. Panel hanya di audio full-player, fullscreen lyrics, seek-aware current-line highlight, teks lirik tidak masuk log.
4. Equalizer: satu manager dimiliki `Player`, terkait `AudioSessionId` ExoPlayer; reattach dan release saat session berubah/player destroy. Preferences lokal menyimpan enabled, preset, lima gain (clamp ke rentang device), bass/virtualizer hanya jika efek didukung. UI menampilkan kemampuan perangkat dan menjelaskan unavailable; jangan mengklaim efek bila gagal.
5. Transition fade & gapless: gunakan kebijakan §2.3; tidak ada overlap palsu. Uji state machine/unit logic tanpa audio device.
6. Widget; kemudian audit Android Auto yang sudah ada; kemudian classifier podcast dan home section.
7. Validasi source-level/tests yang relevan tanpa build sesuai instruksi peminta, cek `git diff`, commit hanya file fitur/rencana; jangan stage file tak terkait.

## 4. Batasan kompatibilitas dan kegagalan

- Semua request jaringan lyrics asynchronous, timeout, bounded response, cancellation, dan cache; failure tidak menghambat playback.
- Android AudioFX bersifat device/OEM-dependent; `RuntimeException`/unsupported effects harus menghasilkan keadaan disabled yang bisa dipulihkan, bukan crash.
- Widget dan Auto mengikuti batas background/foreground service Android; hanya tindakan user/MediaSession yang memulai playback.
- Jika API yang dibutuhkan tidak ada dalam versi dependency lokal atau perubahan melanggar satu-player invariant, pertahankan fallback graceful dan catat keterbatasannya; jangan menambah dependency/engine tanpa kebutuhan yang terverifikasi.

## 5. Hasil implementasi

- **Lyrics:** LRCLIB HTTPS, cache lokal 24 jam, batas respons/timeout, parser LRC/plain text, cancel stale subscription, fallback + retry, karaoke highlight pada audio full player. Extractor lokal tidak menyediakan field lyrics.
- **Equalizer:** native Android EFX tied to ExoPlayer AudioSessionId, reattach/release lifecycle, 5 band + preset + one named saved preset + bass/virtualizer/reverb settings; efek tidak didukung ditangani per-effect.
- **Transition fade/gapless:** single-player transition fade opsional, default off; overlap crossfade sengaja tidak diklaim karena arsitektur satu ExoPlayer tidak dapat overlap track. Existing MediaSourceManager queue preloading dipakai sebagai gapless fallback.
- **Widget:** Android home-screen widget memantau MediaSession yang sama dan mengirim transport control yang sama.
- **Android Auto:** existing MediaBrowserService dipertahankan; menambah paging terbatas dan `PLAY_FROM_SEARCH`; browse/history/bookmarks/transport tetap memakai service/session yang sama.
- **Audit Android Auto:** `PlayerService` tetap menjadi satu-satunya `MediaBrowserServiceCompat` dan session; root stabil berisi bookmarks/history; `PackageValidator` menolak caller tidak dikenal; item browse memakai ID media dan metadata; pagination dibatasi; browse/search bekerja asynchronous di IO; `PLAY_FROM_MEDIA_ID` dan `PLAY_FROM_SEARCH` menyalurkan playback lewat queue aktif. Koneksi, voice intent, transport, dan kebijakan caller tetap perlu validasi pada head unit/emulator Android Auto.
- **Podcast:** classifier lokal konservatif + carousel dari daftar sumber podcast Remote Config yang sudah tersedia; tidak ada URL channel hard-coded, section kosong disembunyikan.
- **Validasi:** `git diff --check` berhasil; test classifier deterministik mencakup podcast eksplisit, video musik panjang, short video, audio panjang yang tidak dapat dipastikan, dan metadata kosong. Build dan test tidak dijalankan sesuai instruksi. Device validation (Android AudioFX/OEM, widget launcher, Android Auto) tetap perlu dilakukan pada perangkat karena tidak tersedia di workspace ini.
