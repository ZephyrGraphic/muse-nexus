# Muse Nexus v3.0.2 — Multi-Provider AI Account & A2A Orchestration Command Center

Native Android application built with **Kotlin**, **Jetpack Compose (Material 3 — Obsidian Command-Center)**, **Room (v6)**, **Hilt**, **OkHttp 4**, and **AndroidX WebKit `MULTI_PROFILE`**.

## Key Capabilities (v3.0.0)

1. **Multi-Provider Support**
   - **Muse · Meta (`MUSE`):** Full native Kotlin protocol acceleration (`POST /api/auth/check`, Next.js RSC real Quota % + Extra Quota + Reset Countdown sync, Hatch VM lease + `Noise_XX_25519_AESGCM_SHA256` encrypted WebSocket + Protobuf stream framing, safe inline Auto-Approve) with transparent fallback to isolated Warm WebView.
   - **OpenAI-Compatible API (`OPENAI_API`):** Direct streaming SSE client supporting Gemini (OpenAI-compat), DeepSeek, OpenAI, OpenRouter, Ollama, and custom gateways with live `/models` discovery and true per-account proxy routing.
   - **Custom Isolated Sites (`CUSTOM_SITE`):** ChatGPT, Claude, Gemini Web, Grok, or any custom URL running in isolated `MULTI_PROFILE` storage with verified host DOM selectors.

2. **5-Mode Multi-Account Group Chat Orchestrator**
   - **Roundtable A2A:** Automatic turn-taking discussion with delta-only context sync and `[SELESAI]` stop detection.
   - **@Mention Routing:** Route prompts to specific accounts (`@Name` or `@all`), including agent-to-agent mentions.
   - **Review & Revisi:** Structured Author -> Reviewer -> Author revision chain.
   - **Broadcast / Pool:** Parallel execution (when proxy-safe / native) or multi-line batch distribution.
   - **Commander Dispatch (New in v3.0):** Designated Commander breaks user goals into subtasks -> dispatches to workers (parallel when safe) -> synthesizes final answer across 1–3 rounds.

3. **3-Tab WeChat/QQ Mobile Layout (`Pesan` · `Kontak` · `Saya`)**
   - **Pesan:** Unified chronological hub merging Group Rooms + Direct Chats, live orchestration banner, and top-right `+` quick menu.
   - **Kontak:** QQ-style collapsible provider groups (`Grup Saya`, `Muse · Meta`, `OpenAI API`, `Situs Kustom`), compact Quota Progress Bar + Reset Countdown, **Smart Switch** (jump to highest remaining quota account), **Lightweight Direct Chat (⚡)**, WebView Pro, and **Import / Copy Cookie** (`cookies.txt`, JSON array, raw `Cookie:` header).
   - **Saya:** Native Muse Protocol & Safe Auto-Approve toggles, Keep-Alive 24/7 Foreground Service, Warm WebView Pool capacity, Router Proxy Pool manager, Biometric Lock, Theme, Encrypted `.muse`/JSON backup, and Live Calibration Inspector.

4. **Router Proxy Pool & Dynamic IP Rotation**
   - Supports `HTTP`, `HTTPS`, and `SOCKS5` (with optional `user:pass` auth), port range expansion (`:17891-17895`), `{account}`/`{session}`/`{rand}` templates, live **Latency & Exit IP** probing, and 1-tap **"Ganti IP"** per account.

## Build & Verification

- Pure-Kotlin protocol, crypto (`X25519`, `Noise_XX_25519_AESGCM_SHA256`), Protobuf codec, JSON parser, Cookie importer, Proxy Pool resolver, Commander planner, and orchestration policies are covered by JVM unit tests (`./gradlew testDebugUnitTest`).
- Release & Debug APKs are built via GitHub Actions (`.github/workflows/android-build.yml`).

## Changelog

### v3.0.2 — Polish & stabilitas
- `evalJs` WebView kini ber-timeout (15 dtk): turn tidak lagi menggantung selamanya bila WebView di-destroy sebelum callback JS kembali.
- Group orchestrator: run baru menunggu run lama selesai unwind, state run lama tidak mereset run baru (generation guard), exception di tengah run tidak lagi crash app, dan gate approval/manual punya timeout (10/15 menit → Skip).
- Exception protokol native tak terduga jatuh ke fallback WebView (bukan crash / registry macet); deteksi rate-limit tidak lagi salah mengira kata "generated".
- Detach WebView basi tidak membunuh callback attach yang lebih baru; client WebView dilepas sebelum destroy.
- Hapus grup kini minta konfirmasi (target sentuh 48dp); route WebView tidak lagi diam-diam membuka akun lain bila id tidak ditemukan.
- Prompt permission/file/geolokasi WebView yang pending dibatalkan saat keluar screen; ekspor yang gagal membuka file tidak lagi dilaporkan sukses; passphrase ekspor selalu dibersihkan; impor `.muse` dibatasi 5 MB.
- DAO memakai `@Upsert` (bukan REPLACE) agar update akun/room/member tidak menghapus data anak via FK CASCADE.
- Deteksi login mencocokkan marker hanya pada nama cookie, bukan value.
- Semua launch di AccountViewModel ber-jaring pengaman: error jadi pesan, bukan crash.
