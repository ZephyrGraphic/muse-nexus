# Advanced PRD: Muse Nexus (Enterprise-Grade)
**Multi-Account AI Agent Orchestrator & Workspace**

| Field | Value |
|---|---|
| **Versi** | 2.0 (Advanced / Enterprise) |
| **Status** | Approved for Engineering |
| **Target Platform** | Android 8.0+ (minSdk 26, targetSdk 35) |
| **Tech Stack** | Kotlin, Jetpack Compose, Coroutines, Room, Hilt, AndroidX WebKit |
| **Build & Infrastructure** | GitHub Actions, Gradle KTS, Firebase Crashlytics (Free Tier) |
| **Arsitektur** | Modularized Clean Architecture + MVVM + UDF (Unidirectional Data Flow) |
| **Sumber** | Diserahkan Haikal 2026-12-06 (lanjutan PRD v1.0 di `docs/PRD.md`) |

> **Catatan versi (Refa):** Dokumen ini menggantikan PRD v1.0 pada titik yang berbeda, antara lain: minSdk naik 24 → **26**, arsitektur menjadi modular (lihat §2), dan penambahan Firebase Crashlytics (§7). Konflik telemetri **SUDAH DIPUTUSKAN (Haikal, 2026-12-06): PRD v1.0 §6 yang berlaku — TANPA telemetri.** Firebase Crashlytics dan Analytics TIDAK dipasang; rilis v1.0.0 terbit tanpa SDK Firebase apa pun. Crashlytics boleh dipertimbangkan lagi hanya bila aplikasi disebar publik, dan hanya dengan opt-in pengguna.

---

## 1. Executive Summary

Muse Nexus adalah aplikasi Android *local-first* yang memungkinkan pengguna mengelola, mengisolasi, dan mengorkestrasi beberapa akun **Muse.ai** secara bersamaan. Berbeda dengan *browser* biasa yang membagikan *cookies* dan *cache*, Muse Nexus menggunakan **AndroidX WebKit `MULTI_PROFILE` API** untuk menciptakan *sandbox* isolasi total per akun.

Aplikasi ini dirancang untuk *power-user*, kreator konten, dan peneliti yang membutuhkan paralelisasi agen AI. Infrastruktur dirancang 100% gratis (tanpa server, tanpa database cloud) dengan memanfaatkan GitHub Actions untuk CI/CD dan penyimpanan lokal terenkripsi.

## 2. Arsitektur Sistem (Advanced Modularization)

Aplikasi dipecah menjadi beberapa modul Gradle (`:app`, `:core`, `:data`, `:domain`, `:feature-*`).

### 2.1 Peta Modul
*   **`:app`** — Entry point, konfigurasi Hilt, navigasi utama.
*   **`:core:ui`** — Design system (Material 3), komponen Compose reusable, tema dinamis.
*   **`:core:common`** — Utilitas, ekstensi Kotlin, *DispatcherProvider*.
*   **`:data:local`** — Room Database, DataStore, enkripsi SQLCipher (opsional).
*   **`:data:webview`** — Implementasi `ProfileStore` AndroidX WebKit, manajemen *cookies*, dan *webview pool*.
*   **`:domain`** — *Use Cases* murni (tanpa dependensi Android), model bisnis, *Repository Interfaces*.
*   **`:feature:accounts`** — UI & ViewModel untuk manajemen akun.
*   **`:feature:switcher`** — UI & ViewModel untuk *Quick Switcher*.
*   **`:feature:groupchat`** — UI & ViewModel untuk *Multi-Agent Chat*.

### 2.2 Diagram Alur Data (UDF)
```
UI (Compose) -> Event -> ViewModel -> UseCase (Domain) -> Repository (Data) -> Database/WebView
UI (Compose) <- StateFlow <- ViewModel <- UseCase (Domain) <- Repository (Data) <- Database/WebView
```

## 3. Fitur Lanjutan (Advanced Features)

| ID | Fitur | Deskripsi Teknis | Prioritas |
|---|---|---|---|
| **AF-01** | **Isolasi Sesi via MULTI_PROFILE** | Menggunakan `ProfileStore.getInstance().getOrCreateProfile("muse_uuid")`. Mencegah *session bleed* antar akun. | P0 (Must) |
| **AF-02** | **Concurrent Multi-Agent Chat** | Mengirim prompt ke N akun secara paralel menggunakan `CoroutineScope(Dispatchers.IO)`. Menggabungkan *stream* jawaban ke UI. | P1 (Should) |
| **AF-03** | **Biometric App Lock** | Menggunakan `androidx.biometric` untuk mengunci aplikasi. Mencegah akses fisik jika HP terbuka. | P1 (Should) |
| **AF-04** | **Quota & Token Sync** | Parsing DOM (JavaScript Injection) via WebView untuk mengekstrak sisa kuota/limit dari Muse.ai. | P1 (Should) |
| **AF-05** | **Per-Profile Proxy** | Menggunakan `ProxyController` (AndroidX WebKit) untuk memberikan IP berbeda per profil akun. | P2 (Could) |
| **AF-06** | **Encrypted Export/Import** | Menyimpan metadata akun (bukan cookies) ke file `.muse` menggunakan AES-256-GCM via `EncryptedFile` AndroidX Security. | P2 (Could) |
| **AF-07** | **Headless Background Sync** | Menggunakan `WorkManager` untuk ngecek status login/sesi secara berkala, memastikan tidak ada sesi yang *expired*. | P2 (Could) |

## 4. Spesifikasi Teknis Detail (Deep Dive)

### 4.1 Manajemen WebView & Lifecycle
*   **Masalah:** WebView memakan banyak RAM jika dibiarkan terbuka.
*   **Solusi:** Implementasikan **WebView Pooling**. Hanya simpan 1-2 WebView di memori. Jika pengguna pindah akun, simpan *state* WebView (URL terakhir) dan matikan WebView lama (`webView.destroy()`). Saat kembali, *load* ulang profil dan URL tersebut.
*   **Profile ID:** Gunakan `UUID.randomUUID()` yang disimpan di Room. **Jangan pernah** menggunakan email atau nama sebagai ID profil (rawan *injection* dan *privacy leak*).

### 4.2 Deteksi Login (Cookie Interception)
*   Gunakan `CookieManager` dari instance `Profile` yang aktif.
*   Buat *Worker* di background untuk mengecek domain `muse.ai`. Jika ada *cookie* tertentu (misal: `session_token`, `__Secure-next-auth`), tandai `isLoggedIn = true` di Room.
*   **Teknik Alternatif:** Injeksi JavaScript ke WebView (`evaluateJavascript`) untuk mengecek keberadaan elemen DOM (misal: tombol profil user) sebagai konfirmasi sekunder.

### 4.3 Multi-Agent Group Chat (Algoritma)
1. User memasukkan prompt (misal: "Buatkan cerpen sci-fi").
2. UI menampilkan *loading state* di N-akun.
3. *Use Case* mengeksekusi instruksi di N-WebView secara *headless* (jika memungkinkan) atau via UI secara bergantian.
4. Gunakan `Flow<List<AgentResponse>>` untuk merender jawaban secara *real-time* seiring masing-masing agen merespons.

## 5. Keamanan & Privasi (Enterprise-Grade)

| Aspek | Implementasi |
|---|---|
| **Data at Rest** | Room DB dienkripsi menggunakan SQLCipher (open-source). |
| **Session Isolation** | Dijamin oleh WebKit `MULTI_PROFILE`. Tidak ada berbagi direktori data. |
| **Network Security** | `network_security_config.xml` dikonfigurasi untuk hanya mempercayai *Certificate Authority* yang valid (mencegah MITM). |
| **App Hardening** | Aktifkan R8/ProGuard, *Obfuscation*, dan *Resource Shrinking*. Matikan fitur `android:debuggable` di rilis. |
| **Screenshot Prevention** | Terapkan `WindowManager.LayoutParams.FLAG_SECURE` pada *Activity* utama. |

## 6. CI/CD & GitHub Actions (Pipeline Otomatis)

Workflow `build_and_release.yml` (di dokumen sumber): checkout, JDK 17 temurin, setup-gradle dengan cache, `chmod +x gradlew`, `testDebugUnitTest`, `assembleDebug`, upload artifact `muse-nexus-debug`; pada tag `v*`: `assembleRelease`, signing via `r0adkll/sign-android-release` dari GitHub Secrets (`SIGNING_KEY`, `KEY_ALIAS`, `KEY_STORE_PASSWORD`, `KEY_PASSWORD`), lalu GitHub Release via `softprops/action-gh-release`.

> **Catatan implementasi (Refa):** Workflow yang pertama dipasang di repo adalah versi sederhana dari PRD v1.0 §8 (`android-build.yml`). Workflow rilis bertag ini dipasang saat Sprint 4, ketika keystore & Secrets sudah disiapkan.

## 7. Observability & Crash Reporting (Gratis)

*   **Firebase Crashlytics:** memantau *crash* secara *real-time*. Gratis untuk penggunaan normal.
*   **Timber:** Library *logging* untuk *debugging* di fase *development*.
*   **Firebase Analytics (Opsional):** melacak pemakaian fitur tanpa mengumpulkan data PII.

## 8. UI/UX & Design System

*   **Material You (Dynamic Color):** Warna aplikasi menyesuaikan *wallpaper* HP pengguna.
*   **Motion & Animation:** Gunakan `AnimatedVisibility` dan `Crossfade` dari Compose untuk transisi antar akun yang mulus.
*   **Empty States & Error Handling:** Jika WebView gagal *load* (misal: offline), tampilkan UI *error* yang estetik beserta tombol "Retry", bukan layar putih kosong.

## 9. Testing Strategy

*   **Unit Tests (JUnit5 + MockK):** Menguji *Use Cases* dan *ViewModel* (StateFlow emissions).
*   **Instrumentation Tests (Espresso):** Menguji UI (klik tombol, navigasi).
*   **WebView Profile Tests:** Pastikan saat akun A login, akun B tidak ikut login (uji isolasi sesi secara otomatis di `androidTest`).

## 10. Risiko & Mitigasi (Enterprise View)

| Risiko | Tingkat | Mitigasi |
|---|---|---|
| **API `ProfileStore` di-*deprecate* Google** | Sedang | Arsitektur dibuat dengan *interface* `WebViewProfileManager`. Jika API berubah, cukup ubah implementasi di modul `:data:webview`. |
| **Muse.ai mendeteksi *automation* (bot)** | Tinggi | Gunakan *proxy* per profil (AF-05), tambahkan *delay* acak (Jitter) saat *Group Chat*, dan hindari *headless WebView*. |
| **Kebocoran memori (OOM) karena banyak WebView** | Tinggi | Implementasi *WebView Pooling* (hanya simpan maks 2 WebView aktif di memori). |
| **GitHub Actions limit (2000 menit)** | Rendah | Gunakan *Gradle Build Cache*, jadikan repo publik, atau gunakan *self-hosted runner* di PC lokal (jika ada). |

## 11. Milestones & Timeline (Advanced)

*   **Sprint 1 (Minggu 1-2): Fondasi & Setup** — Setup *multimodule* Gradle, Setup GitHub Actions CI, Implementasi Room DB & Hilt.
*   **Sprint 2 (Minggu 3-4): Core Feature (MVP)** — Implementasi `MULTI_PROFILE` WebView, UI Manajemen Akun (Tambah/Hapus), Deteksi *Cookie* Login.
*   **Sprint 3 (Minggu 5-6): Group Chat & Polish** — Multi-Agent parallel execution, UI *Group Chat* (tab/grid), Biometric Lock.
*   **Sprint 4 (Minggu 7-8): Rilis & Hardening** — R8/ProGuard, Firebase Crashlytics, Rilis v1.0 di GitHub Releases.

## 12. Kesimpulan

Dokumen ini memberikan peta jalan (blueprint) yang sangat detail, aman, dan *enterprise-ready* tanpa memerlukan biaya *cloud* sepeser pun. Dengan arsitektur modular, keamanan berlapis, dan otomatisasi via GitHub Actions, **Muse Nexus** akan menjadi alat manajemen multi-akun AI paling powerful dan elegan di ekosistem Android.

## Dokumen lanjutan (siklus Enterprise)

Setelah PRD: (1) Technical Design Document / Engineering Spec — lihat `docs/TDD.md`; (2) UI/UX Design Spec (Figma/Penpot); (3) Security Threat Model & Audit Plan (STRIDE); (4) QA & Test Plan; (5) Go-to-Market & Release Strategy (SemVer, GitHub Releases / F-Droid).
