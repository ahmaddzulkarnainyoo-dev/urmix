# URMIX — Technical Blueprint v2
**Developed & fully owned by WINATRA • Built on the NewPipe codebase (forked, all official NewPipe network access removed)**

> Dokumen ini adalah **single source of truth** untuk AI coding agent (Cline, Claude Code, Copilot) yang mengerjakan proyek ini. Setiap section ditulis biar bisa langsung dieksekusi jadi task tanpa perlu tebak-tebakan konteks.

---

## 0. Executive Summary & Philosophy

URMIX adalah **fork penuh dari NewPipe** yang di-*repackage* jadi produk milik Winatra sepenuhnya — bukan kolaborasi, bukan upstream-tracking. Prinsip intinya:

- **NewPipe ketinggalan jaman di UI/UX** — engine-nya (extraction, parsing, playback core) sudah battle-tested dan tetap dipakai apa adanya. Yang diubah total adalah **lapisan presentasi**: dari "grid video YouTube" jadi "streamer audio ala Spotify".
- **Semua akses resmi NewPipe diputus total.** Tidak ada update checker, notification service, RSS/Notice, atau telemetry apa pun yang mengarah ke server/infra resmi NewPipe. Semua kontrol (update, pengumuman, donasi) sepenuhnya milik dan dikendalikan Winatra lewat remote config sendiri.
- **Bukan rewrite backend.** Fitur seperti trending, subscription feed, watch history, search, playlist — semua reuse mesin NewPipe yang sudah ada, cuma tampil dengan UI baru.
- **Tim internal Winatra** memegang penuh kontrol source, branding, distribusi, dan monetisasi. Tidak ada ketergantungan pihak ketiga selain infra yang dipilih sendiri (Supabase, Saweria).

**Constraint kunci yang mengunci seluruh arsitektur di bawah:**

| Aspek | Keputusan |
|---|---|
| Engine | Fork NewPipe — reuse extraction/parsing/feed engine, reskin UI, tambah fitur baru |
| Akun/library | Local-only (Room DB per-device), tanpa cloud sync |
| Backup data | Export/import manual (file JSON), dengan panduan jelas di dalam app |
| Konten carousel | Reuse feed/trending/subscription/history NewPipe, direskin jadi tampilan audio |
| Monetisasi | Notifikasi dukungan 1x/hari (Saweria/QRIS), non-blocking, bisa di-dismiss |
| Mekanisme update | Remote config (`force_update` / `min_extractor_version`) via Supabase — pengganti Play Store auto-update |
| Distribusi | Source code di GitHub (repo privat/tim), APK disebar lewat grup Telegram |
| Branding | Splash "Developed by WINATRA", About section transparan soal basis NewPipe |

---

## 1. Network Detachment & Remote Control System

### 1.1 Cut Upstream NewPipe Network
Task untuk agent:
- Cari dan **hapus total** (bukan cuma di-disable via flag) semua referensi ke:
  - `AppUpdateChecker` bawaan NewPipe dan endpoint update resminya
  - `NotificationService` / notice fetcher bawaan
  - Endpoint RSS/blog/Notice resmi NewPipe (biasanya di `NewPipeSettings` / `ReleaseChannel` sejenisnya)
- Audit seluruh base URL hardcoded yang menunjuk ke domain NewPipe resmi (`newpipe.net`, dst) — pastikan tidak ada satupun request keluar ke sana.
- Ganti seluruh konstanta branding string (`App name`, `about text`, `github link`) ke identitas Winatra/URMIX.

### 1.2 Winatra Remote Control Config

Config diambil dari Supabase setiap app dibuka. **Beda dari draft awal:** sekarang punya versioning, minimum-extractor-version check, dan wajib ada local cache/fallback biar app tidak stuck kalau server lambat/down.

```json
{
  "config_schema_version": 1,
  "app_version": "1.0.0",
  "min_extractor_version": "0.24.0",
  "force_update": false,
  "update_url": "https://github.com/ahmaddzulkarnainyoo-dev/urmix/releases/latest",
  "announcement": {
    "active": true,
    "title": "URMIX Update v1.0",
    "message": "Sistem audio player baru telah aktif."
  },
  "donation": {
    "title": "Dukung Winatra",
    "saweria_url": "https://saweria.co/winatra",
    "qris_url": "https://winatra.com/donate/qris.png",
    "daily_message": "Bantu kami menjaga kelangsungan server URMIX."
  }
}
```

**Field baru dan alasannya:**
- `config_schema_version` — biar app lama tau kalau struktur JSON berubah, dan bisa fallback aman kalau versi tidak dikenal (jangan crash parsing).
- `min_extractor_version` — kalau NewPipeExtractor lokal di bawah versi ini (karena YouTube ubah struktur dan extraction mulai gagal), app minta user update lewat jalur yang sama dengan `force_update`. Ini penting karena tidak ada Play Store auto-update.

**Task untuk agent:**
1. Buat `RemoteConfigRepository` yang fetch config dengan timeout pendek (misal 4 detik).
2. **Cache config terakhir** di `SharedPreferences`/DataStore. Kalau fetch gagal/timeout, pakai cache lama dan **jangan blokir user masuk ke player**, kecuali cache sebelumnya memang bilang `force_update: true`.
3. Kalau `force_update == true` **dan** versi app di bawah `app_version` yang diminta → tampilkan dialog non-dismissable, blokir akses ke player utama, arahkan ke `update_url`.
4. Kalau `force_update == false` → tampilkan `announcement` sebagai banner/dialog yang bisa di-skip, lalu lanjut normal.
5. Validasi tiap field config sebelum dipakai (null-safety, format URL) — kalau config korup, treat sebagai "tidak ada perubahan", jangan crash.

---

## 2. Splash Screen & Brand Identity

- `SplashActivity` sebagai launcher activity di `AndroidManifest.xml`.
- Durasi tampil: **1.5–2.0 detik** (pakai `Handler.postDelayed` atau `lifecycleScope.launch { delay(...) }`, bukan `Thread.sleep`).
- Visual: dark background `#121212`, logo URMIX teranimasi (fade-in/scale sederhana), teks footer "Developed by WINATRA" dan "Built on NewPipe Core" (transparan, bukan menyembunyikan asal-usul).
- Selama splash tampil, boleh sekalian trigger fetch remote config di background (§1.2) biar hasil sudah siap pas masuk main screen.

---

## 3. UI/UX Redesign — Spotify-Style Layer di Atas Engine NewPipe

**Prinsip:** ini adalah reskin, bukan penulisan ulang data layer. Setiap section di bawah menyebutkan sumber data NewPipe yang direuse.

### 3.1 Layout Paradigm
Ubah dari "YouTube Video Grid" jadi "Spotify Audio Streamer Layout":

| Section UI | Sumber Data (reuse dari NewPipe) | Catatan |
|---|---|---|
| Mini Player (sticky bottom bar) | `PlayerService` / `PlayQueue` NewPipe yang sudah ada | Thumbnail bulat/rounded, judul track, tombol Play/Pause/Next |
| "Made For You" carousel | Subscription feed + watch history NewPipe | Reskin `FeedFragment`/history data jadi horizontal card, bukan bikin algoritma baru |
| "Trending Audio" carousel | Trending page per-service NewPipe (`KioskFragment`/trending extractor) | Filter opsional berdasarkan durasi/kategori biar condong ke konten audio |
| "Podcasting" carousel | **Fitur baru** — tidak ada di NewPipe native | Perlu didefinisikan sendiri (lihat §3.3) |

Urutan section (v1.0.2): **Quick Play → Trending Audio → Made For You → Podcasting** (maksimal 10 kartu, satu baris) — homefeed harus menyerupai Spotify/YouTube Music (campuran audio, trending, rekomendasi), tidak didominasi konten podcast.

### 3.2 Theme Palette (Revisi v1.0.2 — Deep Blue Identity)
```
Primary Background : #121212
Card Surface        : #181818
Accent Brand         : #1A56DB
Text Primary         : #FFFFFF
Text Secondary       : #B3B3B3 (tambahan — dibutuhkan buat subtitle/metadata track)
```

Aturan v1.0.2 — **Deep Blue `#1A56DB` adalah aksen tunggal aplikasi**: ganti semua merah/hijau legasi NewPipe (`#e53935`, `#992722`, `#1DB954`, `#CD201F`) di `colors.xml`, `colors_services.xml` (semua service: YouTube, SoundCloud, PeerTube, dll), dan tema Compose (`Color.kt`). Ikon launcher serta toolbar/TopAppBar juga Deep Blue — tidak ada lagi elemen merah bawaan NewPipe di About atau screen mana pun.

### 3.3 "Podcasting" — Definisi Fitur Baru
Karena NewPipe tidak punya konsep podcast bawaan, agent perlu treat ini sebagai kategori konten, bukan mesin baru:
- Implementasi paling murah: kurasi channel/playlist YouTube tertentu yang berisi konten panjang (podcast) via `RemoteConfig` (daftar channel ID dikirim dari Supabase, sama seperti donation config) — jadi kurasi bisa diubah kapan saja tanpa update APK.
- UI-nya reuse komponen carousel yang sama dengan "Trending", cuma sumber datanya beda channel/playlist list.

### 3.4 Full Player Screen — Audio-First (Revisi v1.0.2)
- Expand dari mini player (swipe up / tap).
- **Default: tampilan audio-first ala Spotify** — cover art besar rasio **9:16** sebagai tampilan utama memenuhi area atas; di bawahnya: judul track, nama channel/artist, progress bar seekable, dan kontrol Play/Pause, Prev/Next, Shuffle, Repeat, Queue, Like (heart).
- **Sembunyikan semua elemen kaku ala YouTube:** jumlah view, jumlah subscriber, tombol Popup/Background/Download, tombol like/dislike YouTube (thumbs), serta tab komentar/related/deskripsi pada mode audio.
- **Satu tombol toggle minimalis ("Tonton Video"):** saat aktif, surface video tampil menggantikan cover art; saat nonaktif kembali ke cover art. Toggle hanya mengubah visibility — jangan recreate player.
- **Bukan wajib di v1:** lyrics, equalizer — bisa jadi fitur v2, tandai di roadmap (§11).

---

## 4. Playback Engine

Ini bagian paling krusial yang tidak ada di draft awal — tanpa ini, "audio player" cuma kulit tanpa nyawa.

### 4.1 Background Playback
- Implementasi `MediaSessionCompat` + `MediaBrowserServiceCompat` (atau Media3 `MediaSessionService` kalau agent memutuskan migrasi ke Media3/ExoPlayer terbaru).
- Foreground service wajib aktif selama playback, dengan notification media controls (play/pause/next/prev) yang tetap muncul di lockscreen & shade.
- Audio focus handling: duck/pause otomatis saat ada panggilan telepon atau notifikasi suara lain, resume setelah selesai (sesuai preferensi user).

### 4.2 Audio-Only Extraction
- Ambil audio-only stream dari NewPipeExtractor (itag audio-only) sebagai default untuk mode "audio player".
- **Fallback wajib:** kalau audio-only stream tidak tersedia untuk video tertentu, fallback ke video stream tapi mainkan sebagai audio (video track di-mute/tidak dirender) — jangan biarkan track gagal total tanpa fallback.

### 4.3 Queue & Playback State
- `PlayQueue` reuse dari NewPipe, tambahkan: shuffle, repeat (off/one/all), "play next" insert.
- Simpan playback state terakhir (track + posisi) di local storage biar bisa resume setelah app di-kill.

### 4.4 Error Handling & Graceful Degradation
- Extraction gagal (karena YouTube berubah / video private / region lock) → tampilkan pesan jelas ke user + skip otomatis ke track berikutnya di queue (jangan diam/hang).
- Kalau kegagalan terjadi berturut-turut (misal 3x dalam satu sesi) → munculkan hint halus ke user untuk cek update (terhubung ke §1.2 `min_extractor_version`), karena kemungkinan besar extractor sudah usang.

---

## 5. Library & Data (Local-Only + Backup)

### 5.1 Local Storage
- Room DB menyimpan: liked tracks, playlist buatan user, recently played/history, downloaded tracks (kalau ada fitur download).
- **Tidak ada akun, tidak ada cloud sync** — semua data terikat ke device.

### 5.2 Backup & Restore (Export/Import Manual)
Karena data lokal-only, wajib ada jalan keluar biar user tidak kehilangan data saat ganti device/uninstall.

**Format backup — JSON terstruktur:**
```json
{
  "backup_schema_version": 1,
  "exported_at": "2026-09-07T12:00:00Z",
  "liked_tracks": [
    { "video_id": "xxxx", "title": "...", "artist": "...", "added_at": "..." }
  ],
  "playlists": [
    { "name": "My Playlist", "track_ids": ["xxxx", "yyyy"] }
  ],
  "history": [
    { "video_id": "xxxx", "played_at": "..." }
  ]
}
```

**Task untuk agent:**
1. Buat menu **Settings → Backup & Restore** dengan dua tombol jelas: "Export Data" dan "Import Data".
2. Export → generate file `.json` (nama file: `urmix_backup_YYYYMMDD.json`), simpan lewat Storage Access Framework (`ACTION_CREATE_DOCUMENT`) biar user pilih sendiri lokasinya (Download folder, share ke Telegram Saved Messages, dll).
3. Import → `ACTION_OPEN_DOCUMENT`, validasi `backup_schema_version` sebelum parsing, tampilkan preview ringkas ("Ditemukan 42 liked tracks, 5 playlist — timpa data sekarang?") sebelum benar-benar overwrite/merge data lokal.
4. **Wajib ada in-app guide** (bisa berupa dialog step-by-step atau halaman bantuan singkat) yang menjelaskan ke user: *"Sebelum uninstall atau ganti HP, export dulu data kamu di Settings → Backup, simpan filenya (misal kirim ke diri sendiri di Telegram), lalu import lagi di HP baru."* Bahasa harus awam, bukan istilah teknis.

---

## 6. Daily Donation & Support Notification

- `WorkManager` `PeriodicWorkRequest` interval 24 jam, nama unik `WinatraDonationWorker`.
- Cek `SharedPreferences` (`last_donation_prompt_date`) supaya notifikasi **maksimal 1x per hari**.
- Notifikasi non-intrusive, bisa di-dismiss tanpa konsekuensi apa pun (beda total dari `force_update` yang blocking — jangan sampai ketuker di implementasi).
- Klik notifikasi → buka `DonationBottomSheetDialogFragment`, isinya dua opsi dari remote config: link Saweria (`saweria_url`) dan gambar QRIS (`qris_url`). Keduanya dark-themed sesuai palette §3.2.
- `saweria_url` final: `https://saweria.co/winatra` (halaman donasi resmi WINATRA). URL widget alert (`saweria.co/widgets/alert?streamKey=...`) **tidak dipakai** di UI app.

---

## 7. Update & Distribution Strategy

### 7.1 Signing
- Gunakan **satu keystore yang konsisten** untuk semua rilis. Ini wajib — kalau keystore beda, APK update tidak bisa install menimpa versi lama (user harus uninstall dulu, dan **kehilangan data lokal** karena §5 local-only). Simpan keystore aman di luar repo publik.

### 7.2 Distribusi
- **Source code** → GitHub, repository milik tim Winatra (privat atau publik sesuai kebutuhan §8).
- **APK rilis** → disebar manual lewat grup Telegram Winatra. Setiap rilis idealnya disertai changelog singkat di pesan Telegram, sinkron dengan `announcement` di remote config.
- Tidak ada distribusi ke Play Store — jadi tidak perlu optimasi untuk kebijakan Play Store (Cline tidak perlu khawatir soal itu).

### 7.3 Alur Update (ringkasan)
```
App dibuka
  → fetch remote config (timeout 4s, fallback ke cache)
  → bandingkan app_version lokal vs app_version di config
  → bandingkan extractor version lokal vs min_extractor_version
      ├─ kalau outdated & force_update=true → blokir, arahkan ke update_url
      ├─ kalau outdated & force_update=false → tampilkan banner "update tersedia", app tetap jalan
      └─ kalau up to date → lanjut normal, tampilkan announcement (kalau ada)
```

---

## 8. About Section & Transparansi (Basis Legal Praktis)

NewPipe berlisensi GPLv3 — karena URMIX adalah derivative work, klausa transparansi di About section (dari draft awal) **wajib dipertahankan**, dan source code harus tetap dapat diakses (§7.2) sebagai bentuk kepatuhan lisensi:

> "URMIX dikembangkan oleh WINATRA.
> Aplikasi ini menggunakan fondasi arsitektur dan engine open-source dari NewPipe Core.
> WINATRA merancang ulang seluruh pengalaman UI/UX, tata kelola notifikasi, serta mengoptimalkan pemutaran fokus audio bergaya Spotify."

**Header tim WINATRA (wajib, v1.0.2):** bagian paling atas halaman About menampilkan kartu tim — **@ahmddzlkrn** dan **@imamyahyaaaaa** — plus tautan Instagram resmi: https://www.instagram.com/winatra.official?stkn=cHRlc3A5eTFyM3N2

Task untuk agent: pastikan file lisensi asli NewPipe (LICENSE, GPLv3) tetap ada di repo, dan halaman About punya link ke source code repo.

---

## 9. App Identity & Permissions

- Package name baru (bukan `org.schabi.newpipe` bawaan) — sarankan: `com.winatra.urmix`.
- Icon, nama app, dan seluruh string resource yang menyebut "NewPipe" sebagai product name diganti ke "URMIX" (kecuali di About section §8 yang memang harus menyebut kredit).
- Nama resmi aplikasi murni **URMIX**; subtitle/tagline resmi: **"Developed by WINATRA"**. Kata "NewPipe" sebagai nama produk tidak boleh muncul di UI mana pun selain kartu atribusi §8.
- Permission yang dibutuhkan:
  - `INTERNET` — extraction & remote config
  - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (Android 14+) — playback service §4.1
  - `POST_NOTIFICATIONS` (Android 13+) — media controls & donation notif
  - `WAKE_LOCK` — playback tidak putus saat screen off

---

## 10. Testing & QA Checklist (Sebelum Setiap Rilis ke Telegram)

Karena tidak ada Play Store crash reporting otomatis dan tim kecil/zero-budget, checklist manual ini wajib dijalani tiap rilis:

- [ ] Playback jalan normal di background (screen off, app di-swipe dari recents tapi service tetap hidup)
- [ ] Audio focus benar (di-duck/pause saat ada telepon masuk)
- [ ] Extraction fallback teruji (coba video yang audio-only stream-nya tidak tersedia)
- [ ] Force update dialog benar-benar blocking, soft update tidak mengganggu
- [ ] Remote config fetch gagal → app tetap bisa dipakai (pakai cache)
- [ ] Export lalu import backup di device lain → data identik
- [ ] APK baru bisa install menimpa versi lama tanpa uninstall (cek signing §7.1)
- [ ] Notifikasi donasi muncul maksimal 1x/hari, bisa di-dismiss

---

## 11. Implementation Roadmap (Urutan Kerja untuk Agent)

1. **Fase 1 — Fondasi:** cut upstream network (§1.1), rebrand identity (§2, §9), setup RemoteConfigRepository dasar (§1.2 tanpa fitur lanjutan dulu).
2. **Fase 2 — Playback Core:** background service, MediaSession, audio-only extraction + fallback (§4).
3. **Fase 3 — UI Reskin:** mini player, full player, carousel yang reuse data NewPipe (§3).
4. **Fase 4 — Library & Backup:** Room DB local library, export/import (§5).
5. **Fase 5 — Monetization & Update Loop:** donation worker (§6), force/soft update lengkap dengan `min_extractor_version` (§1.2, §7.3).
6. **Fase 6 — QA & Rilis:** jalankan checklist §10, build signed APK, publish ke GitHub + Telegram.
7. **FASE UI/UX v1.0.2 (evaluasi visual v1.0.1):** identitas Deep Blue `#1A56DB` (§3.2), player detail audio-first 9:16 + sembunyikan elemen kaku YouTube (§3.4), homefeed ala Spotify/YT Music (§3.1), header tim di About (§8), Saweria final (§6), dan **lokalisasi penuh Bahasa Indonesia** untuk seluruh string UI (Home, Player, About, Settings, Donasi) — wajib rilis v1.0.2.
8. **Backlog v2 (tidak wajib di v1):** lyrics, equalizer, download offline, podcast source yang lebih canggih.

---

## 12. Lokalisasi — Bahasa Indonesia (Wajib v1.0.2)

- Seluruh string UI (Home, Player, About, Settings, Donasi) wajib punya padanan Bahasa Indonesia di `res/values-in/strings.xml` sebelum rilis v1.0.2.
- `res/values/strings.xml` (EN) tetap sebagai fallback; ID adalah bahasa utama pengguna.
- Cakupan minimal: teks home carousel & greeting, tombol Like, banner update, dialog backup + panduan, halaman About + kartu tim, dialog donasi.
- Compose layer (`composeResources`) mengikuti locale perangkat — key URMIX utama wajib punya nilai ID.
- Verifikasi: key URMIX di `values-in/strings.xml` terisi 100% (diff terhadap `values/strings.xml`); lint `MissingTranslation` hijau di CI.

---

## 13. Execution Blueprint — URMIX Dual Playback Experience — Audio-First & Video-Ready

> Status: ACTIVE PLAN (2026-12-02). Bagian ini menjadi panduan kerja untuk AI agent dan developer manusia pada seluruh pekerjaan playback berikutnya.

> Progress note: shell playback, mode persistence, progress feedback, polish artwork square, accessibility artwork/loading state, guard transisi fullscreen pada Audio/Video Mode, validasi duration untuk seek/progress, fallback artwork untuk item tanpa video, queue-duration safety, dan perlindungan metadata MediaSession untuk durasi yang tidak diketahui sudah diimplementasikan secara incremental. Hardening terbaru memastikan mode tersimpan dipulihkan sebelum keputusan auto-fullscreen tablet; Audio Mode keluar dari fullscreen, tidak memicu auto-landscape, dan mempertahankan service saat task ditutup, sementara queue panel aman saat index berubah sementara. Perubahan berikutnya tetap wajib menjaga service/player state yang sudah ada.
> Tujuan: satu pengalaman pemutar yang nyaman untuk dua kebiasaan pengguna: mendengarkan seperti Spotify dan menonton seperti YouTube.

### 13.1 Keputusan Produk

URMIX memakai **satu playback session** dengan dua presentation mode. Mode tidak boleh membuat player baru atau memutus antrean; mode hanya mengubah cara konten disajikan.

1. **Audio Mode (Spotify-like)**
   - Artwork, judul, channel/artist, progress, seek, play/pause, next/previous, shuffle, repeat, queue, dan favorite.
   - Tetap berjalan saat layar mati, aplikasi diminimalkan, atau pengguna berpindah aplikasi.
   - Mini player menjadi jalur kembali tercepat ke full player.
   - Kontrol penting dapat dipakai dari notification dan media controls perangkat.

2. **Video Mode (YouTube-like)**
   - Video menjadi fokus utama dengan play/pause, seek, volume, fullscreen, subtitle bila tersedia, speed, dan quality bila didukung source.
   - Pergantian portrait/landscape tidak boleh menghilangkan posisi playback, queue, atau pilihan pengguna.
   - Jika video disembunyikan atau aplikasi masuk background, audio tetap boleh berlanjut sesuai kebijakan playback yang ada.

3. **Shared behavior**
   - Satu sumber kebenaran untuk current item, playback position, duration, playing state, queue, repeat/shuffle, dan error state.
   - Semua UI hanya observer/controller; UI tidak boleh memiliki state playback yang berdiri sendiri.
   - Error harus memberi tindakan yang jelas: retry, ganti mode, pilih item lain, atau kembali ke queue.

### 13.2 Batasan Arsitektur

- Reuse playback engine, service, MediaSession, queue, dan lifecycle yang sudah ada di repository. Jangan menambahkan engine kedua tanpa keputusan arsitektur tertulis.
- Perubahan mode harus mempertahankan instance player dan service. Hindari recreate yang menyebabkan audio restart atau posisi hilang.
- `VideoPlayerUi`, `VideoDetailFragment`, mini player, notification, dan background UI harus membaca state yang sama dari layer playback yang sudah tersedia.
- Semua teks baru masuk ke resource string dan wajib punya terjemahan Bahasa Indonesia.
- Gunakan token warna, dimens, icon, dan komponen yang sudah ada sebelum membuat asset atau dependency baru.
- Dukungan feature yang belum tersedia di source (misalnya quality atau subtitle) harus graceful: sembunyikan kontrol atau tampilkan alasan yang mudah dipahami, bukan tombol palsu.

### 13.3 Urutan Implementasi

**P0 — Audit dan kontrak state**

- Petakan lifecycle service, player, queue, MediaSession, mini player, dan full player.
- Tulis state transition untuk idle, loading, playing, paused, buffering, ended, dan error.
- Pastikan seek/progress memakai duration yang valid dan tidak menyebabkan update UI tanpa batas.

**P1 — Playback shell**

- Rapikan mini player, full player entry point, back behavior, dan restoration setelah rotation/background.
- Pastikan notification serta media controls mencerminkan state aktual.
- Verifikasi audio focus, screen-off playback, dan recovery setelah service reconnect.

**P2 — Audio Mode**

- Selesaikan hierarchy visual audio-first: artwork, metadata, primary control, secondary control, queue, dan progress.
- Tambahkan feedback untuk loading/buffering/error tanpa mengganggu kontrol utama.
- Jaga touch target, kontras, accessibility label, dan penggunaan satu tangan.

**P3 — Video Mode**

- Sediakan toggle audio/video yang mudah ditemukan tetapi tidak mengganggu konten.
- Implementasikan fullscreen, orientation handling, seek, subtitle/speed/quality hanya jika didukung.
- Pastikan kembali dari fullscreen, background, dan mini player tidak mereset player.

**P4 — Queue dan persistence**

- Pastikan next/previous, shuffle, repeat, remove/reorder queue, favorite, dan resume position konsisten di dua mode.
- Uji item yang gagal diekstrak: queue tetap hidup dan pengguna mendapat pilihan pemulihan.

**P5 — UX polish dan accessibility**

- Tambahkan empty/loading/error states, feedback visual yang proporsional, reduced-motion consideration, dan RTL/locale safety.
- Validasi portrait, landscape, layar kecil, tablet, dark theme, font besar, dan screen reader labels.

**P6 — QA, CI, dan release gate**

- Jalankan compile/test/lint yang relevan setelah setiap batch.
- GitHub Actions dipakai bila workflow yang ada memang dibutuhkan untuk validasi; jangan mengubah workflow hanya untuk formalitas.
- Rilis hanya setelah acceptance checklist di bawah terpenuhi dan hasil build dicatat.

### 13.4 Panduan untuk AI Agent

Sebelum mengubah kode, agent wajib membaca blueprint ini, struktur player terkait, dan status git. Agent harus mencari implementasi yang sudah ada sebelum membuat class, state, resource, atau dependency baru.

- Pecah pekerjaan menjadi patch kecil yang bisa direview; satu patch sebaiknya punya satu tujuan playback/UX.
- Pertahankan API dan lifecycle yang ada kecuali perubahan memang diperlukan dan dijelaskan.
- Jangan mengarang kemampuan backend/source. Verifikasi dukungan aktual sebelum menampilkan kontrol.
- Jangan menghapus perubahan user atau merapikan file yang tidak terkait.
- Setelah edit: jalankan `git diff --check`, pemeriksaan IDE/problems, lalu build/test paling fokus yang tersedia.
- Jika build penuh terhambat resource mesin, jalankan validasi paling dekat, catat keterbatasannya, dan jangan mengklaim build penuh berhasil.
- Verifikasi APK/build penuh dilakukan melalui GitHub Actions karena keterbatasan infrastruktur laptop; jangan mengulang build lokal yang diketahui tidak andal. Perubahan harus berada di push/PR sebelum hasil CI dapat memvalidasi commit tersebut.
- Dalam laporan, selalu tulis: tujuan, file yang berubah, keputusan UX, validasi yang dijalankan, warning/error yang tersisa, dan langkah berikutnya.

### 13.5 Panduan Review untuk Developer Manusia

Reviewer menilai perilaku end-to-end, bukan hanya screenshot. Minimal periksa:

- Play dari detail -> audio mode -> lock screen -> kembali ke app.
- Play dari detail -> video mode -> fullscreen -> rotation -> kembali ke portrait.
- Toggle audio/video tanpa restart, kehilangan position, atau mengubah queue.
- Mini player, notification, headset/media button, audio focus, buffering, dan error extraction.
- Queue dengan satu item, banyak item, item gagal, shuffle/repeat, next/previous, dan resume.
- Dark theme, Bahasa Indonesia, font besar, touch target, dan accessibility labels.
- Diff hanya menyentuh scope plan; dependency, manifest, permission, dan workflow berubah hanya bila ada alasan tertulis.

### 13.6 Acceptance Criteria

- [ ] Audio Mode dapat dipakai sebagai pemutar background dengan state yang konsisten setelah screen-off dan app switch.
- [ ] Video Mode memberi pengalaman menonton normal dengan seek, fullscreen, orientation, dan kontrol yang tersedia dari source.
- [ ] Toggle mode tidak membuat playback restart, menghilangkan queue, atau mereset posisi.
- [ ] Mini player, full player, notification, dan media controls menampilkan item/state yang sama.
- [ ] Loading, buffering, ended, dan error memiliki feedback serta recovery yang jelas.
- [ ] UI nyaman di portrait, landscape, layar kecil, dark theme, dan Bahasa Indonesia.
- [ ] Tidak ada string baru yang hardcoded, kontrol palsu, atau dependency tidak perlu.
- [ ] Validasi build/test yang relevan berhasil; keterbatasan environment dicatat bila ada.

### 13.7 Status Implementasi Saat Blueprint Diperbarui

Baseline repository sudah memiliki service/background playback, queue, MediaSession, mini/popup player, dan konsep audio-first. Perubahan awal pada jalur playback menambahkan progress overlay pada detail, persistence mode Audio/Video pada Main Player, polish artwork square untuk Audio Mode, dan memperbaiki compile blocker Java yang ditemukan saat validasi. Validasi terakhir yang berhasil adalah `:app:compileDebugJavaWithJavac`; full `assembleDebug` belum diklaim berhasil karena keterbatasan memori host.

Backlog yang sengaja tidak menjadi syarat awal plan ini: lyrics, equalizer, download offline, dan sumber podcast baru. Fitur tersebut baru masuk setelah acceptance criteria playback inti terpenuhi.

### 13.8 Status Eksekusi — 2026-12-03

- Implementasi dan audit source untuk P0–P5 sudah dilakukan; queue mengabaikan durasi tidak diketahui pada total waktu dan MediaSession tidak mengirim metadata durasi yang invalid.
- Checkstyle lulus setelah perubahan terakhir. `:app:testDebugUnitTest` terakhir lulus dengan 206 test tanpa failure sebelum hardening metadata queue terakhir; perubahan setelahnya belum divalidasi oleh suite tersebut.
- Build APK lokal tidak menjadi release gate karena keterbatasan infrastruktur laptop. `build.yml` dan `ci.yml` adalah validasi build/test yang dituju setelah perubahan dipush atau dibuka sebagai pull request.
- Uji UI manual (background/screen-off, rotasi/fullscreen, notification/media controls, dan variasi ukuran/font) belum dijalankan karena tidak ada device Android tersambung.

---

*End of blueprint. Dokumen ini adalah acuan tunggal — kalau ada perubahan keputusan produk, update dokumen ini dulu sebelum lanjut instruksikan agent.*
