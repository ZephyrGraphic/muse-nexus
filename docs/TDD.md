# Technical Design Document (TDD) — Muse Nexus

Engineering Blueprint: Skema Database (Room) + Arsitektur State/ViewModel + UI Flow.
Sumber: diserahkan Haikal 2026-12-06, pendamping `docs/PRD.md` (v1.0) dan `docs/ADVANCED-PRD.md` (v2.0).

> **Kenapa dokumen ini dulu:** kode dibangun lewat GitHub Actions; tanpa cetak biru database dan state management yang jelas dari awal, akan terjadi refactor berulang hanya karena salah relasi tabel atau salah penempatan state di ViewModel.

---

## 1. Skema Database (Room)

Hanya 1 tabel utama: `Account`. **Jangan simpan password atau cookie di sini.** Cookie diurus WebView `ProfileStore`.

```kotlin
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val displayName: String,       // Misal: "Akun Utama", "Akun Kerja"
    val email: String? = null,     // Opsional, buat info aja
    val profileId: String,         // Wajib unik, dipake buat ProfileStore
    val isLoggedIn: Boolean = false,
    val lastUsedTimestamp: Long = 0L
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY lastUsedTimestamp DESC")
    fun getAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccountById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: AccountEntity)

    @Query("UPDATE accounts SET isLoggedIn = :isLoggedIn WHERE id = :id")
    suspend fun updateLoginStatus(id: String, isLoggedIn: Boolean)

    @Query("UPDATE accounts SET lastUsedTimestamp = :timestamp WHERE id = :id")
    suspend fun updateLastUsed(id: String, timestamp: Long)

    @Delete
    suspend fun deleteAccount(account: AccountEntity)
}
```

> **Catatan (Refa):** `profileId` sebaiknya juga diberi unique index (`@Entity(indices = [Index(value = ["profileId"], unique = true)])`) agar aturan "satu akun = satu profil unik" dijamin database, bukan hanya konvensi. Diterapkan saat kode Sprint 1 ditulis.

## 2. Arsitektur State & ViewModel (MVVM)

Jangan taruh logic WebView di dalam Composable. Pisahkan!

```kotlin
// State UI
data class AccountUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val activeAccount: AccountEntity? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

// ViewModel
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val repository: AccountRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    init {
        observeAccounts()
    }

    private fun observeAccounts() {
        viewModelScope.launch {
            repository.getAllAccounts().collect { accounts ->
                _uiState.update { it.copy(accounts = accounts) }
            }
        }
    }

    fun addAccount(name: String) {
        viewModelScope.launch {
            val newAccount = AccountEntity(
                displayName = name,
                profileId = "muse_${UUID.randomUUID()}" // Harus unik!
            )
            repository.insertAccount(newAccount)
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            repository.updateLastUsed(accountId, System.currentTimeMillis())
            val account = repository.getAccountById(accountId)
            _uiState.update { it.copy(activeAccount = account) }
        }
    }
}
```

State holder yang dipilih: **StateFlow** (bukan SharedFlow) untuk UI state — sesuai pola UDF di Advanced PRD §2.2.

## 3. UI Flow (Jetpack Compose)

Menggunakan `Navigation Compose` dengan *nested graph*.

### Screen 1: `DashboardScreen` (Daftar Akun)
*   **UI:** `LazyColumn` berisi *Card* tiap akun.
*   **Elemen:** Nama akun, status (Online/Offline), tombol "Switch".
*   **Tombol FAB:** `FloatingActionButton` buat nambah akun baru.
*   **Aksi:** Klik Card -> Panggil `switchAccount()` -> Navigasi ke `WebViewScreen`.

### Screen 2: `AddAccountDialog`
*   **UI:** `AlertDialog` sederhana dengan `OutlinedTextField` buat masukin nama akun (misal "Akun 1").

### Screen 3: `WebViewScreen` (The Core)
*   **UI:** `AndroidView` yang nge-*render* `WebView`.
*   **Logic:**
    *   *Inject* `ProfileStore.getOrCreateProfile(activeAccount.profileId)` sebelum `webView.loadUrl("https://muse.ai")`.
    *   **Progress Bar:** Tampilkan `LinearProgressIndicator` pas halaman lagi *loading*.
    *   **Cookie Check:** Di `WebViewClient.onPageFinished`, panggil fungsi buat cek cookie profil tersebut. Kalau login, *update* database (isLoggedIn = true).
    *   **TopAppBar:** Ada tombol "Back" buat balik ke Dashboard.

### Screen 4: `GroupChatScreen` (Fase Lanjutan)
*   **UI:** `LazyVerticalGrid` (2 kolom) nampilin N WebView *headless* atau *split screen*.

## 4. GitHub Actions: Workflow CI

Workflow TDD ini (`android.yml` di dokumen sumber: checkout, JDK 17 + `cache: gradle`, `chmod +x gradlew`, `testDebugUnitTest`, `assembleDebug`, upload artifact `Muse-Nexus-Debug` retention 7 hari) adalah **pengganti bertahap** untuk workflow sederhana PRD v1.0 yang sudah terpasang di repo (`.github/workflows/android-build.yml`, commit 2339555). Konsolidasi jadi satu workflow dilakukan di Sprint 1 bersama skeleton Gradle — dua workflow yang sama-sama jalan di push ke `main` hanya membuang menit Actions.

### Tips Eksekusi di GitHub Actions
1.  **Gradle Cache:** workflow meng-cache Gradle; edit 1 file Kotlin → build berikutnya ~1-2 menit (bukan 5 menit).
2.  **Jangan Build Release Dulu:** fokus `assembleDebug` dulu. `assembleRelease` butuh *keystore* di GitHub Secrets.
3.  **Dependencies Penting** (`build.gradle.kts` module app):
    ```kotlin
    implementation("androidx.webkit:webkit:1.12.0") // Wajib buat MULTI_PROFILE
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("com.google.dagger:hilt-android:2.51.1")
    ksp("com.google.dagger:hilt-compiler:2.51.1")
    ```

## 5. Keputusan & pertanyaan terbuka untuk Sprint 1

- minSdk: Advanced PRD v2.0 menetapkan **26** (menggantikan 24 di v1.0) — dipakai di skeleton.
- Modularisasi penuh (`:core`, `:data`, `:domain`, `:feature-*`) vs modul tunggal dulu: TDD di dokumen ini menulis kode dalam satu struktur `app` (AccountEntity/ViewModel di app). Rekomendasi Refa: mulai **satu modul `:app` dengan package per-layer** (`data/`, `domain/`, `ui/`), pecah modul fisik di Sprint 3 — menghindari overhead Gradle multi-modul sebelum fitur inti terbukti.
- Crashlytics vs "no telemetry" (lihat catatan di `docs/ADVANCED-PRD.md`) — keputusan Haikal sebelum Sprint 4.
