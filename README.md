# Muse Nexus — Multi-Account AI Agent Orchestrator

Satu aplikasi Android native gratis untuk mengelola, mengisolasi, dan mengorkestrasi beberapa akun **Muse.ai** secara bersamaan — tanpa login-logout berulang, tanpa langganan, tanpa server berbayar.

Dibangun dengan **Kotlin, Jetpack Compose, dan Gradle**, dan di-build sepenuhnya melalui **GitHub Actions (free tier)**.

## Fitur Inti (MVP)

| ID | Fitur | Prioritas |
|---|---|---|
| F-01 | Manajemen Akun Muse.ai — tambah, edit, hapus akun, tiap akun profil WebView terisolasi | P0 |
| F-02 | Isolasi Sesi via `MULTI_PROFILE` — `ProfileStore.getOrCreateProfile()`, cookie/localStorage/IndexedDB terpisah total per akun | P0 |
| F-03 | Deteksi Login Otomatis — cek `CookieManager` per profil | P0 |
| F-04 | Quick Switcher — pindah akun < 1 detik | P0 |
| F-05 | WebView Full-Screen dengan immersive mode | P0 |
| F-06 | Penyimpanan Lokal (Room/SQLite) untuk metadata akun | P0 |

**P1:** Group Chat Multi-Agent (F-07), Sinkronisasi Kuota (F-08), Ekspor/Impor Konfigurasi JSON (F-09), Tema Dinamis / Material You (F-10).
**P2 (roadmap):** Proxy per Akun (F-11), Notifikasi Aktivitas (F-12), Widget Home Screen (F-13).

## Tech Stack

| Komponen | Teknologi |
|---|---|
| Bahasa / UI | Kotlin, Jetpack Compose + Material 3 |
| WebView Isolation | AndroidX WebKit (`androidx.webkit:webkit` ≥ 1.12.0, `WebViewFeature.MULTI_PROFILE`) |
| Database | Room (SQLite) |
| DI | Hilt |
| Async | Kotlin Coroutines + Flow |
| Arsitektur | MVVM + Repository Pattern, Unidirectional Data Flow |
| Build / CI/CD | Gradle (Kotlin DSL), GitHub Actions |
| Platform | Android minSdk 24, targetSdk 35 |

## Prinsip

- **Isolasi 100%** — tidak ada cookie leak / session bleed antar profil.
- **Zero-cost** — tidak ada server, tidak ada database cloud, semua data lokal.
- **Privasi** — tidak ada kredensial disimpan, tidak ada telemetri, tidak ada analytics.
- **Performa** — cold start < 2 detik, switching akun < 1 detik, APK < 15 MB.

## Dokumen

- 📄 **PRD lengkap:** [docs/PRD.md](docs/PRD.md) — visi, lingkup F-01…F-13, kebutuhan fungsional & non-fungsional, arsitektur, CI/CD, roadmap, risiko, dan Definition of Done.

## Build

APK debug ter-build otomatis di GitHub Actions pada setiap push ke `main` (`.github/workflows/android-build.yml`), dan tersedia sebagai artifact `muse-nexus-debug`.

Status Fase 0: skeleton proyek (Gradle wrapper, modul `app`, `MainActivity` Compose) adalah langkah berikutnya setelah repo ini — lihat roadmap di PRD §9.

## Referensi Arsitektur

- [`ldjx7/multi-agent-account-manager`](https://github.com/ldjx7/multi-agent-account-manager) — bukti konsep isolasi sesi per-akun dengan WebView `MULTI_PROFILE` (Tauri 2). Muse Nexus menerjemahkan pelajaran arsitekturnya ke Android native Kotlin.
- AndroidX WebKit `Profile` & `ProfileStore` API.

## Definition of Done (MVP)

- [ ] Pengguna dapat menambah minimal 3 akun Muse.ai yang berbeda
- [ ] Setiap akun memiliki sesi login yang terisolasi total (tidak saling logout)
- [ ] Quick Switcher berpindah antar akun dalam < 1 detik
- [ ] APK ter-build otomatis di GitHub Actions pada setiap push ke `main`
- [ ] Tidak ada crash selama 30 menit penggunaan intensif
- [ ] Dokumentasi mencakup cara build dan cara pakai
