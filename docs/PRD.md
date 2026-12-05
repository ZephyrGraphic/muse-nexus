# Product Requirements Document (PRD)
## Muse Nexus — Multi-Account AI Agent Orchestrator

| Field | Value |
|---|---|
| **Versi** | 1.0 (Draft) |
| **Status** | Proposed |
| **Platform** | Android (minSdk 24, targetSdk 35) |
| **Tech Stack** | Kotlin, Jetpack Compose, Gradle, AndroidX WebKit, Room, Hilt |
| **Build & CI/CD** | GitHub Actions (free tier) |
| **Referensi Arsitektur** | [`ldjx7/multi-agent-account-manager`](https://github.com/ldjx7/multi-agent-account-manager) |
| **Sumber** | PRD dari Haikal via DeepSeek share `u0dxc62gwahhukqq0s`, diserahkan langsung 2026-12-06 |

---

## 1. Visi Produk

Menyediakan **satu aplikasi Android gratis** yang memungkinkan pengguna mengelola, mengisolasi, dan mengorkestrasi beberapa akun Muse.ai secara bersamaan — tanpa perlu login-logout berulang, tanpa langganan, dan tanpa ketergantungan pada layanan berbayar. Aplikasi ini dirancang untuk kreator, peneliti, dan power-user yang membutuhkan *multi-account parallelism* dan *group chat* antar agen AI.

## 2. Latar Belakang & Referensi

Proyek `ldjx7/multi-agent-account-manager` membuktikan bahwa isolasi sesi per-akun dapat dilakukan di Android menggunakan **WebView `MULTI_PROFILE`** dari AndroidX WebKit. Proyek tersebut mendukung Muse · Meta dan Hark, dengan fitur seperti deteksi email, sinkronisasi kuota, dan *multi-account group chat*. Namun, proyek tersebut berbasis Tauri 2 (Rust + WebView), bukan native Android Kotlin.

**Muse Nexus** mengambil pelajaran dari arsitektur tersebut dan menerjemahkannya ke dalam ekosistem Android native yang lebih ringan, lebih mudah di-*maintain* oleh developer Kotlin, dan sepenuhnya dapat di-*build* melalui GitHub Actions tanpa biaya.

## 3. Tujuan & Metrik Keberhasilan

| Tujuan | Metrik |
|---|---|
| Isolasi sesi 100% antar akun | Tidak ada *cookie leak* atau *session bleed* antar profil |
| Waktu switching antar akun < 1 detik | Perpindahan profil tanpa reload penuh |
| Build gratis & otomatis | APK ter-*generate* di setiap push ke `main` via GitHub Actions |
| Pengalaman pengguna mulus | Jetpack Compose, animasi transisi, tanpa *jank* |
| Zero-cost infrastructure | Tidak ada server, tidak ada database cloud, semua lokal |

## 4. Lingkup Produk

### 4.1 Fitur Inti (Wajib — MVP)

| ID | Fitur | Deskripsi | Prioritas |
|---|---|---|---|
| F-01 | **Manajemen Akun Muse.ai** | Tambah, edit, hapus akun. Setiap akun memiliki profil WebView terisolasi. | P0 |
| F-02 | **Isolasi Sesi via `MULTI_PROFILE`** | Menggunakan `ProfileStore.getOrCreateProfile()` untuk membuat profil unik per akun. Cookie, localStorage, dan IndexedDB terpisah total. | P0 |
| F-03 | **Deteksi Login Otomatis** | Mengecek `CookieManager` per profil untuk mendeteksi status login. Jika cookie sesi Muse.ai ada, akun dianggap *logged in*. | P0 |
| F-04 | **Quick Switcher** | Sidebar / bottom sheet untuk switching antar akun dalam < 1 detik. | P0 |
| F-05 | **WebView Full-Screen** | Setiap akun dirender dalam WebView full-screen dengan *immersive mode*. | P0 |
| F-06 | **Penyimpanan Lokal (Room)** | Data akun (nama, email, provider, path profil) disimpan di SQLite via Room. | P0 |

### 4.2 Fitur Lanjutan (P1 — Setelah MVP)

| ID | Fitur | Deskripsi | Referensi |
|---|---|---|---|
| F-07 | **Group Chat Multi-Agent** | Kirim satu prompt ke beberapa akun Muse.ai sekaligus, tampilkan jawaban berdampingan. | `ldjx7/multi-agent-account-manager` |
| F-08 | **Sinkronisasi Kuota** | Scrape / deteksi kuota dari halaman Muse.ai per akun, tampilkan di dashboard. | Fitur serupa di repo referensi |
| F-09 | **Ekspor/Impor Konfigurasi** | Backup daftar akun (tanpa kredensial) dalam format JSON. | — |
| F-10 | **Tema Dinamis** | Dark/Light mode, Material You (dynamic color). | — |

### 4.3 Fitur Eksperimental (P2 — Roadmap)

| ID | Fitur | Deskripsi |
|---|---|---|
| F-11 | **Proxy per Akun** | Setiap profil WebView dapat menggunakan proxy berbeda (via `ProxyController`). |
| F-12 | **Notifikasi Aktivitas** | Notifikasi lokal ketika ada balasan baru dari akun tertentu. |
| F-13 | **Widget Home Screen** | Widget untuk switching akun cepat. |

## 5. Kebutuhan Fungsional (Detail)

### 5.1 F-01 & F-02: Manajemen Akun + Isolasi Sesi

**Alur:**
1. Pengguna menekan tombol **"+ Tambah Akun"**.
2. Aplikasi membuat `Profile` baru via `ProfileStore.getInstance().getOrCreateProfile("muse_${UUID}")`.
3. Aplikasi membuat `WebView` baru dan mengaitkannya dengan profil tersebut.
4. Pengguna diarahkan ke halaman login Muse.ai.
5. Setelah login, `CookieManager` dari profil tersebut dicek. Jika cookie sesi ditemukan, status akun di database di-*update* menjadi `LOGGED_IN`.
6. Akun muncul di daftar dengan indikator status.

**Aturan Bisnis:**
- Nama profil harus unik dan **tidak boleh mengandung email** (gunakan UUID).
- Profil tidak boleh dihapus jika masih ada WebView aktif yang menggunakannya (`IllegalStateException`).
- Setiap akun hanya boleh memiliki **satu profil** yang persisten.

### 5.2 F-04: Quick Switcher

- UI berupa *bottom navigation* atau *navigation drawer* yang menampilkan daftar akun.
- Menekan akun akan mengganti *current WebView* ke profil akun tersebut.
- Animasi transisi halus (Compose `AnimatedContent`).
- Mendukung *keyboard shortcut* (opsional, untuk perangkat dengan keyboard eksternal).

### 5.3 F-07: Group Chat (P1)

- Pengguna memilih beberapa akun (multi-select).
- Prompt dikirim ke semua akun secara paralel.
- Respons ditampilkan dalam *grid* atau *tab* berdampingan.
- Harus ada mekanisme *timeout* dan *error handling* per akun.

## 6. Kebutuhan Non-Fungsional

| Kategori | Requirement |
|---|---|
| **Performa** | Waktu *cold start* < 2 detik. Switching akun < 1 detik. |
| **Keamanan** | Tidak ada data kredensial yang disimpan. Cookie hanya tersimpan di sandbox WebView. Tidak ada *network call* ke server pihak ketiga. |
| **Privasi** | Semua data lokal. Tidak ada telemetri. Tidak ada analytics. |
| **Ukuran APK** | < 15 MB (tanpa aset besar). |
| **Kompatibilitas** | Android 7.0 (API 24) hingga Android 15 (API 35). |
| **Arsitektur** | MVVM + Repository Pattern, Unidirectional Data Flow. |
| **Build** | GitHub Actions, tanpa server, gratis (2000 menit/bulan). |

## 7. Arsitektur Teknis

### 7.1 Diagram Arsitektur (Konseptual)

```
┌─────────────────────────────────────────────────────┐
│                   UI Layer (Compose)                │
│  ┌──────────┐  ┌──────────┐  ┌──────────────────┐  │
│  │ Account  │  │ Quick    │  │ Group Chat       │  │
│  │ List     │  │ Switcher │  │ Screen           │  │
│  └──────────┘  └──────────┘  └──────────────────┘  │
└─────────────────────┬───────────────────────────────┘
                      │ ViewModel (StateFlow)
┌─────────────────────▼───────────────────────────────┐
│                Domain Layer                         │
│  ┌─────────────────────────────────────────────┐   │
│  │ AccountRepository                           │   │
│  │  - addAccount()                             │   │
│  │  - switchAccount()                          │   │
│  │  - checkLoginStatus()                       │   │
│  └─────────────────────────────────────────────┘   │
└─────────────────────┬───────────────────────────────┘
                      │
┌─────────────────────▼───────────────────────────────┐
│                Data Layer                           │
│  ┌──────────────┐  ┌────────────────────────────┐  │
│  │ Room DB      │  │ WebView ProfileStore       │  │
│  │ (Account)    │  │ (AndroidX WebKit)          │  │
│  └──────────────┘  └────────────────────────────┘  │
└─────────────────────────────────────────────────────┘
```

### 7.2 Komponen Kunci

| Komponen | Teknologi | Fungsi |
|---|---|---|
| **UI** | Jetpack Compose + Material 3 | Seluruh antarmuka |
| **WebView Isolation** | `androidx.webkit:webkit` (ProfileStore) | Membuat profil terisolasi per akun |
| **Database** | Room (SQLite) | Menyimpan metadata akun |
| **DI** | Hilt | Injeksi dependensi |
| **Async** | Kotlin Coroutines + Flow | Operasi asynchronous |
| **Build** | Gradle (Kotlin DSL) | Konfigurasi build |
| **CI/CD** | GitHub Actions | Build APK otomatis |

### 7.3 Detail Implementasi Isolasi Sesi

```kotlin
// Membuat profil baru
val profileStore = ProfileStore.getInstance()
val profile = profileStore.getOrCreateProfile("muse_${UUID.randomUUID()}")

// Mengaitkan WebView dengan profil
val webView = WebView(context)
WebViewCompat.setProfile(webView, profile) // atau via WebViewFeature

// Mengecek cookie login
val cookieManager = profile.getCookieManager()
val cookies = cookieManager.getCookie("https://muse.ai")
val isLoggedIn = cookies?.contains("session_token") == true
```

> **Catatan:** API `Profile` dan `ProfileStore` memerlukan `WebViewFeature.MULTI_PROFILE` yang didukung sejak AndroidX WebKit 1.10.0-alpha01. Pastikan dependensi `androidx.webkit:webkit:1.12.0` atau lebih baru.

## 8. CI/CD: Build Gratis via GitHub Actions

Workflow: `.github/workflows/android-build.yml` — checkout, setup JDK 17 (temurin), setup Gradle, `./gradlew assembleDebug`, upload artifact `muse-nexus-debug` (`app/build/outputs/apk/debug/app-debug.apk`). File workflow ini sudah ada di repo.

### 8.2 Batasan Free Tier

| Resource | Limit Gratis |
|---|---|
| **Menit build** | 2.000 menit/bulan untuk repo privat; **unlimited untuk repo publik** |
| **Penyimpanan artifact** | 500 MB |
| **Concurrent jobs** | 20 |

> **Rekomendasi:** Jadikan repo **publik** agar build sepenuhnya gratis dan tanpa batas menit. → Dipilih: repo publik.

## 9. Roadmap Pengembangan

| Fase | Durasi | Deliverable |
|---|---|---|
| **Fase 0: Setup** | 2 hari | Project skeleton, Gradle, GitHub Actions |
| **Fase 1: Isolasi Sesi** | 5 hari | F-01, F-02, F-03 (WebView + ProfileStore) |
| **Fase 2: UI & Quick Switcher** | 5 hari | F-04, F-05, F-06 |
| **Fase 3: Polish MVP** | 3 hari | Error handling, testing, dokumentasi |
| **Fase 4: Group Chat (P1)** | 7 hari | F-07 |
| **Fase 5: Fitur Lanjutan** | 5 hari | F-08, F-09, F-10 |

**Total estimasi MVP:** ~15 hari kerja.

## 10. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
|---|---|---|
| **`MULTI_PROFILE` tidak didukung di perangkat lama** | Tinggi | Fallback ke `CookieManager` manual atau `WebView` terpisah dengan `dataDirectorySuffix` (meskipun kurang ideal) |
| **Muse.ai mengubah kebijakan login / anti-bot** | Tinggi | Desain modular; mudah mengganti target provider |
| **Kebocoran cookie antar profil** | Kritis | Gunakan `ProfileStore` yang sudah diuji; unit test untuk isolasi |
| **Build Actions gagal karena dependensi** | Sedang | Pin versi dependensi; cache Gradle |
| **APK size membengkak** | Rendah | R8/ProGuard, hapus aset tidak perlu |

## 11. Definisi Selesai (Definition of Done)

MVP dianggap selesai jika:
- [ ] Pengguna dapat menambah **minimal 3 akun** Muse.ai yang berbeda.
- [ ] Setiap akun memiliki sesi login yang **terisolasi total** (tidak saling logout).
- [ ] Quick Switcher berpindah antar akun dalam **< 1 detik**.
- [ ] APK ter-*build* otomatis di GitHub Actions pada setiap push ke `main`.
- [ ] Tidak ada *crash* selama 30 menit penggunaan intensif.
- [ ] Dokumentasi (README) mencakup cara build dan cara pakai.

## 12. Lampiran: Referensi Teknis

- **AndroidX WebKit `Profile` & `ProfileStore`:** API untuk multi-profil WebView.
- **Repo Referensi:** `ldjx7/multi-agent-account-manager` — implementasi Tauri 2 dengan `MULTI_PROFILE` di Android.
- **Muse.ai:** Layanan AI agent dari Meta; mendukung generasi gambar dan video 10 detik.
- **GitHub Actions Free Tier:** 2.000 menit/bulan untuk repo privat; unlimited untuk repo publik.

---

PRD ini dirancang agar **seluruh ekosistem tetap gratis**: tidak ada server, tidak ada database cloud, tidak ada layanan berbayar. Semua berjalan lokal di perangkat pengguna, dan build dilakukan sepenuhnya melalui GitHub Actions.
