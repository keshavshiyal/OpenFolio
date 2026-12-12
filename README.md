# OpenFolio

**Local-first, encrypted personal wealth tracker and document-to-ledger portfolio analyzer for Android.**

OpenFolio ingests messy financial documents—PDF statements, scanned images, CSV exports, and Excel workbooks—and turns them into a unified, auditable net worth ledger stored on your device.

> [!NOTE]
> OpenFolio is now at **`v1.0.0`**. All core Phases 1–6 milestones are implemented and verified. For the completed checklist and Post-v1.0 roadmap, see [ROADMAP.md](ROADMAP.md).

---

## Why OpenFolio?

- **Local-First & Encrypted Storage:** Your ledger lives in an encrypted local SQLCipher database wrapped with an Android Keystore key. Imported statements and extracted text are stored privately on-device using chunked AES-256-GCM file encryption. Android cloud backup and device-to-device data extraction are disabled by default.
- **No Spreadsheet-Only Limitations:** Supports **22 asset and liability classes** across **6 dedicated valuation strategies** in a pure-Kotlin financial engine (`:finance-engine`) using arbitrary-precision `BigDecimal` arithmetic for money, lots, and returns.
- **Auditability Over Blind Automation:** Every imported document is hashed with SHA-256, duplicate transactions are fingerprinted, AI-extracted entries are math-checked before commit, and you review extracted rows side-by-side against the source file.
- **Zero Lock-In:** Export your entire SQLCipher schema to JSON, generate CSV financial sheets, produce a SHA-256-sealed Legal & Succession Dossier, or create passphrase-protected `.ofbackup` archives.

---

## Implemented Features

### 1. Portfolio Dashboard & Wealth Analytics (`Home`)
- **Net Worth Summary:** Real-time net worth calculation (`Total Assets − Total Liabilities`) normalized into your selected portfolio base currency.
- **Invested Amount Trend Chart:** Smooth Compose Canvas time series of deployed invested capital across `1M`, `6M`, `1Y`, and `ALL` horizons.
- **Asset Allocation & Breakdown:** Interactive donut ring and top-5 category allocation legend, paired with asset/liability summary cards and recent transactions.
- **Privacy Mode:** Instant eye toggle on the header to mask all monetary balances across screens.

### 2. Multi-Asset Holdings, Activity & Asset Detail (`Assets`, `Activity`, `Asset Detail`)
Supported classes span equities, funds, fixed income, physical assets, crypto, and debt:
- **Market & Lot-Tracked:** `STOCK`, `MUTUAL_FUND`, `REIT_INVIT`, `BOND`, `SGB`, `ESOP_RSU`, `CRYPTO`, `COMMODITY`
- **Fixed Income & Retirement:** `FD` (Fixed Deposit), `RD` (Recurring Deposit), `PPF`, `EPF`, `NPS`, `INSURANCE`
- **Real Assets & Liquidity:** `HOUSE`, `LAND`, `VEHICLE`, `GOLD`, `CASH`
- **Liabilities:** `LOAN`, `CREDIT_CARD`

Per-holding & ledger capabilities include:
- **By Class & By Account Views:** Toggle between Asset Class grouping and Account grouping in `Assets`, with monochrome icons and sorting.
- **4-Tab Asset Detail Workspace:** Switch between **Overview** (FIFO lots, cost basis, XIRR, CAGR, parameters), **Transactions** (chronological ledger with `DRAFT` exclusion & confirmation), **Documents** (linked files, copyable SHA-256 digests, live Cryptographic Audit badges, page jumps), and **Notes** (encrypted local research notes).
- **Sticky Activity Timeline:** Chronological sticky day headers, `Confirmed` vs `Drafts` filters, and source provenance indicators (`●` Manual, `○` Parsed, `◐` AI).
- **Long-Press Source Trail:** Long-press Net Worth cards, assets, or transactions on any main screen to open `SourceTrailBottomSheet`, inspect transaction fingerprints & live file SHA-256 verification, and jump directly to the highlighted source PDF page.
- **FIFO & Specific-Lot Accounting:** Active tax lots with holding duration (`STCG` / `LTCG` badges at 365-day threshold and lock-in tracking).
- **Performance Metrics:** Portfolio & asset-level **XIRR** and **CAGR**, invested capital, unrealized gain/loss, realized P&L, income, and charges.
- **Manual Entry & Overrides:** Full forms for buying, selling (FIFO or specific lots), logging income/charges, adjusting asset parameters (interest rate, compounding frequency, tenure, residual depreciation, gold purity), and manual appraisal updates.

### 3. Document Ingestion, Vault & Split-View Verification (`Inbox` & `Review`)
- **Multi-Format Imports:** Open PDF, CSV, XLSX, PNG, JPG, and JPEG files via Android Storage Access Framework (SAF).
- **Local Text & OCR Extraction:** Extracts text natively from PDFs via `PdfBox-Android` (and stores encrypted `.bounds` line coordinate sidecars) and runs on-device OCR on scanned PDF pages and images using Google ML Kit.
- **Password-Protected PDFs:** Detects encrypted statements and unlocks them locally via an in-app password prompt.
- **Zero-AI Tabular Mapping:** Parse CSV and `.xlsx` exports directly on-device with column mapping and reusable broker/institution presets.
- **Flexible AI Extraction (Gemini, Grok, OpenAI-Compatible & Local Ollama):**
  - Choose between **Google Gemini**, **xAI Grok**, any **OpenAI-Compatible** `/chat/completions` base URL (OpenAI, OpenRouter, LM Studio, vLLM, etc.), or local/self-hosted **Ollama** (`/api/chat`, no API key required; loopback cleartext permitted for local servers).
  - Applies local regex-based PII redaction (`PiiRedactor`) to mask PAN, Aadhaar, `+91` phone numbers, IFSC codes, and labeled KYC/folio/account identifiers before sending statement text.
  - Supports batched page processing with pause/resume carryover across multi-page statements, and stays cleanly offline (`OCR_COMPLETE`) when Local-Only Mode is active or offline.
- **Enhanced Review Split-View:** Multi-page PDF/image viewer with bounding-box highlight overlays when selecting draft items, inline quick-edit, Trade Date & multi-currency editing, dynamic currency formatting, explicit **Reject -> keep as `DRAFT`** persistence in the ledger, math validation warnings (`DraftMathValidator`), confidence badges, and duplicate fingerprint detection.
- **Documents Vault & Cryptographic Audit:** Filter **Inbox → Vault** to view encrypted statement files, copy full SHA-256 digests, and run streaming AES-256-GCM decryption + SHA-256 integrity checks (`CryptographicVaultAuditor`).

### 4. Keyless Live Market Sync (`Settings → Market Data`)
Syncs prices and exchange rates on demand or in the background via `WorkManager` (configurable interval and optional Wi-Fi-only constraint):
- **Stocks, ETFs, REITs/InvITs & SGBs:** Yahoo Finance
- **Indian Mutual Funds:** AMFI India NAV index (`amfiindia.com`) & MFAPI search
- **Cryptocurrencies:** CoinGecko (with CoinCap fallback)
- **Precious Metals:** Spot Gold & Silver (`goldprice.org`) with selectable Indian customs/duty pricing basis
- **Foreign Exchange:** Frankfurter (ECB) exchange rates (`INR`, `USD`, `EUR`, `GBP`, and more)
- **Identifier Lookup:** Helps resolve missing ISIN, Yahoo symbol, AMFI scheme code, or CoinGecko IDs for unlinked holdings.

### 5. Backups, Exports & Reports (`Settings`)
- **Encrypted App Backup (`.ofbackup`):** Exports or restores an encrypted ZIP archive (PBKDF2-HMAC-SHA256 + AES-256-GCM) containing the ledger database, encrypted documents, and extracted text (optionally excluding API keys).
- **Database Export (JSON):** Complete streaming JSON dump of all SQLCipher tables and schema metadata.
- **CSV Financial Reports:** Generates standalone CSV sheets for holdings summary, complete transaction ledger, realized capital gains, and tax/income summaries.
- **Succession & Legal Dossier:** Produces a structured Markdown manifest of holdings, account references, document SHA-256 hashes, and a tamper-evident SHA-256 cryptographic seal.

---

## Privacy & Security Overview

- **Encryption at Rest & App Lock:**
  - Database: Room + SQLCipher (`4.17.0`), keyed by a 32-byte random passphrase encrypted via Android Keystore (`AES/GCM/NoPadding`).
  - Files & Extracted Sidecars: Chunked `AES-256-GCM` (`OPENFOLIO_ENC_V1`) keyed via Android Keystore for imported statements, extracted page text, and bounding-box sidecars.
  - Biometric & PIN Gate: Optional **App Lock** using Android `BiometricPrompt` (`BIOMETRIC_STRONG` / `BIOMETRIC_WEAK`) and PBKDF2-HMAC-SHA256 salted Vault PIN, paired with `FLAG_SECURE` screen-capture protection and automatic lock on backgrounding.
  - Privacy Onboarding & Threat Model: First-run 3-step onboarding flow plus an in-app **Threat Model** reference under **Settings → Help & About**.
  - One-Tap Vault Wipe: Confirmed `WIPE` action in Settings (`VaultWipeManager`) to purge WorkManager jobs, the SQLCipher database, Keystore keys, encrypted `.enc` files, caches, and encrypted settings.
  - Cloud Backups Blocked: `android:allowBackup="false"` and `data_extraction_rules.xml` / `backup_rules.xml` exclude local data from cloud backup and device transfer.
  - Network & Export Hardening: Strict HTTPS enforcement (loopback HTTP allowed only for local `localhost`/`127.0.0.1`/`10.0.2.2` Ollama servers), cross-host redirect header stripping in `MarketHttpClient`, strict currency code validation, and CSV formula neutralization (`CsvReportExporter`).
- **When Network Calls Happen & Local-Only Mode:**
  - OpenFolio does **not** run analytics, ads, or developer backend servers.
  - Enable **Local-Only Mode** in Settings to suppress all outbound cloud AI requests, market quote fetches, and identifier catalog searches (only loopback/LAN Ollama remains permitted if configured).
  - Outside Local-Only Mode, network calls occur only when you run **AI Extraction** (sends PII-redacted text to Gemini, Grok, or your custom OpenAI-compatible endpoint) or **Market Data Sync / Identifier Lookup**.
- **Post-v1.0 Roadmap:**
  - Upcoming v1.1+ enhancements (historical FX realized P&L rollups, corporate action flows, tax harvesting reports, and instrumentation test automation) are tracked in Section 9 of [ROADMAP.md](ROADMAP.md).

---

## Architecture & Tech Stack

OpenFolio follows **MVVM + Clean Architecture** organized into two Gradle modules:

```text
openfolio/
├── app/                     # Android app module (Compose UI, ViewModels, Hilt, Room/SQLCipher, Workers, Market & AI clients)
└── finance-engine/          # Pure Kotlin JVM module (Portfolio valuation strategies, FIFO lots, XIRR/CAGR, math validation)
```

| Layer | Technologies |
| :--- | :--- |
| **Language** | Kotlin `2.0.21` |
| **UI** | Jetpack Compose (Material 3, 100% Compose — no XML layouts), Teal Anchor Design System |
| **DI & Async** | Hilt `2.52`, Kotlin Coroutines & `StateFlow`, `WorkManager` `2.10.1` |
| **Persistence** | Room `2.6.1` + SQLCipher `4.17.0`, Android Keystore |
| **Document Parsing** | `PdfBox-Android` `2.0.27`, Google ML Kit Text Recognition `16.0.1`, custom RFC 4180 CSV & streaming XLSX parsers |
| **Requirements** | Android 8.0+ (`minSdk = 26`), `compileSdk = 35`, `targetSdk = 35`, JDK 17 |

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (Platform 35 / build tools installed via Android Studio or `sdkmanager`)
- Define `ANDROID_HOME` (or set `sdk.dir=/path/to/Android/Sdk` in `local.properties`)

### Build & Test Commands

**Linux / macOS:**
```bash
# Run pure-Kotlin financial calculation engine tests
./gradlew :finance-engine:test

# Run Android ViewModel, repository, crypto, and parser unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

**Windows (PowerShell):**
```powershell
# Run pure-Kotlin financial calculation engine tests
.\gradlew.bat :finance-engine:test

# Run Android unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK
.\gradlew.bat assembleDebug
```

Debug APKs are built to `app/build/outputs/apk/debug/app-debug.apk`. Pushing to `main` or tagging `v[0-9]*.[0-9]*.[0-9]*` triggers GitHub Actions CI workflows (`.github/workflows/android.yml` and `.github/workflows/build-release-apk.yml`).

---

## Quick Usage Guide

1. **Set Your Base Currency & Theme:** Open **Settings → Appearance & Display** to choose Light/Dark/System mode and your portfolio currency (`INR`, `USD`, `EUR`, etc.).
2. **Add Holdings:** Tap **Import** on **Home** or **Inbox** to pick a statement (PDF, CSV, XLSX, image) or enter a manual transaction.
3. **Extract & Review:**
   - For **CSV/XLSX**, map columns once and save the broker preset.
   - For **PDF/Images**, wait for local text/OCR extraction, unlock password-protected PDFs if prompted, choose your AI backend (Gemini, Grok, OpenAI-compatible, or local Ollama) in **Settings → AI Extraction** (or keep **Local-Only Mode** on with local Ollama), verify confidence, highlighted bounding boxes & math flags, keep uncertain rows as `DRAFT` or edit inline, and tap **Save Confirmed**.
4. **Track, Audit & Back Up:** Explore holdings by Class or Account, long-press any figure for its **Source Trail**, run **Cryptographic Audit** in **Inbox → Vault**, enable **App Lock** in Settings, and periodically export an encrypted `.ofbackup` archive off-device.

---

## Disclaimer

OpenFolio is an open-source personal record-keeping tool and **does not provide financial, investment, tax, or legal advice**. Always verify imported quantities, corporate actions, prices, and capital-gains classifications against your official broker, depository, and tax statements, and keep external encrypted backups of your `.ofbackup` vault.

---

## License & Third-Party Notices

- **Source Code License:** Licensed under the [Apache License 2.0](LICENSE).
- **Third-Party SDK Notice:** Release builds bundle `com.google.mlkit:text-recognition` for on-device OCR; use of the ML Kit binary SDK is subject to Google's ML Kit Terms of Service.
