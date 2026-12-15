# Muse Nexus v2.0 — Multi-Account AI Agent Orchestrator

Aplikasi Android native (**Kotlin + Jetpack Compose + Material 3**) untuk mengelola banyak akun **Muse.ai**, memantau dashboard status aktif secara *real-time*, dan menghubungkan beberapa akun agar dapat saling berkomunikasi di ruang chat grup (A2A) — 100% lokal, tanpa server berbayar, tanpa telemetri.

## Fitur Utama v2.0 (`v2-engine`)

### 1. Hybrid Warm-WebView Pool & Live Calibration Inspector
- **Isolasi Sesi Penuh (`MULTI_PROFILE`):** setiap akun Muse.ai berjalan di profil WebView terpisah (`ProfileStore.getOrCreateProfile()`), menjaga cookie, `localStorage`, dan `IndexedDB` tetap terisolasi.
- **Warm-WebView Pool (2–4 slot RAM):** 2 hingga 4 akun aktif dijaga tetap *warm* di memori dengan *LRU eviction* aman sehingga pindah akun instan tanpa reload.
- **JS Network/SSE & `MutationObserver` Bridge (`MuseJsBridge`):** hook `window.fetch`, `EventSource`, History API (menangkap `threadUrl` SPA), serta `MutationObserver` untuk menangkap balasan streaming dan sinyal rate-limit secara *real-time*.
- **Built-in Live Calibration Inspector:** pindai nama cookie, kandidat selector input/tombol/pesan, dan log endpoint `fetch`/SSE langsung dari halaman live Muse.ai di HP, lalu simpan & terapkan langsung tanpa rebuild APK.

### 2. Live Command-Center Dashboard
- Ringkasan KPI *live*: akun **Online**, akun **Aktif/Generating**, kapasitas **Warm RAM** (`X/N`), dan jumlah **Grup A2A**.
- **1-Tap Health Sweep:** cek status sesi seluruh akun memakai marker cookie terkalibrasi + *liveness ping* ke seluruh akun yang sedang *warm*.
- Filter status (`Semua`, `Online`, `Warm / Aktif`, `Bermasalah`), indikator runtime live (`Siap`, `Memproses`, `Mengetik` + snippet progres, `Aktif di Grup`, `Limit/Kuota`, `Sesi Berakhir`), serta tombol **Wake RAM / Hibernate** per kartu akun.

### 3. Persistent Group Chat Rooms (A2A) & Live WebView Peek
- Ruang grup persisten disimpan di **Room DB v5** (migrasi non-destruktif **v4 → v5** mempertahankan data akun lama).
- **4 Mode Orkestrasi** yang dapat diganti kapan saja di dalam room:
  1. **Roundtable A2A:** akun saling sahut otomatis hingga batas `maxAutoTurns` (1–20) atau sinyal berhenti (`[SELESAI]` / `[PASS]`).
  2. **@Mention Routing:** panggil akun spesifik (`@NamaAkun` atau `@all`) baik oleh pengguna maupun antar-agen.
  3. **Review & Revisi:** Akun 1 menyusun draf → Akun 2 mengkritik → Akun 1 merevisi.
  4. **Broadcast / Pool:** kirim paralel (otomatis *proxy-aware* — diserialisasi jika konfigurasi proxy antar akun berbeda agar IP tidak bocor) atau bagi multi-prompt per baris, dengan semua balasan masuk ke timeline room.
- **Dedicated `threadUrl` per Anggota + Delta-Only Sync:** tiap anggota menyimpan URL thread Muse.ai khusus room dan hanya menerima delta pesan baru berlabel pengirim (dengan *fallback* sliding window saat thread baru).
- **Step Approval Gate** opsional, kontrol **Pause / Resume / Stop**, dan **Live WebView Peek / Split-Pane** langsung di dalam ruang chat grup untuk mengintip layar, menyelesaikan CAPTCHA, atau bantuan manual tanpa keluar dari room.

### 4. Always-On Keep-Alive 24/7, Keamanan & Backup
- **Always-On Persistent Foreground Service** (`NexusKeepAliveService`, `foregroundServiceType="specialUse"` untuk Android 14/15) dengan notifikasi progres *live*, aksi `Jeda/Lanjut`, `Stop Grup`, `Matikan`, plus periodic health sweep dan fallback `WorkManager`.
- Kunci biometrik / PIN perangkat, proxy per akun, notifikasi per agen, widget home screen, tema dinamis Material You, serta ekspor/impor metadata JSON dan `.muse` terenkripsi **AES-256-GCM**.

## Tech Stack

| Komponen | Teknologi |
|---|---|
| Bahasa / UI | Kotlin 2.0, Jetpack Compose + Material 3 (4-Tab NavigationBar) |
| WebView Engine | AndroidX WebKit `1.12.0` (`MULTI_PROFILE`, `ProxyController`) + Warm Pool + JS Bridge |
| Database | Room `2.6.1` (SQLite v5, migrasi 1→2→3→4→5) |
| DI & Async | Hilt `2.51.1`, Kotlin Coroutines + StateFlow, WorkManager `2.9.1` |
| Platform & CI | Android `minSdk 26`, `targetSdk 35`, Gradle KTS, GitHub Actions |

## Build & Pengujian

GitHub Actions (`.github/workflows/android-build.yml`) otomatis menjalankan `./gradlew testDebugUnitTest` serta mem-build `assembleDebug` & `assembleRelease` pada setiap push ke `main` dan `v2-engine`.

## Dokumen

- [docs/PRD.md](docs/PRD.md) — spesifikasi awal v1.0
- [docs/ADVANCED-PRD.md](docs/ADVANCED-PRD.md) — arsitektur lanjutan
- [docs/TDD.md](docs/TDD.md) — desain teknis awal
