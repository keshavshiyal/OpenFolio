# OpenFolio: Project Roadmap & Build Plan (v1.0)

## 1. Vision & Core Philosophy
OpenFolio is a local-first, privacy-respecting, open-source personal wealth tracker. 
* **The Problem:** Existing apps are either ad-heavy, gamified, cloud-dependent, or lack transparency in how they calculate your wealth.
* **The Solution:** A tool that ingests messy financial documents (PDFs, CSVs, images) and turns them into a clean, auditable portfolio. 
* **Trust is the feature:** AI extracts data, but the user is always presented with the source document, the confidence score, and the math checksums. We never silently alter financial data. Every number is traceable to its source.

## 2. Tech Stack & Architecture
* **Language:** Kotlin
* **UI:** Jetpack Compose (100% — no XML layouts), Material 3.
* **Architecture:** MVVM + Clean Architecture (UI → ViewModel → UseCase → Repository → Data Source).
* **Dependency Injection:** Hilt.
* **Database:** Room + SQLCipher (local encryption at rest).
* **Async:** Kotlin Coroutines & StateFlow.
* **Navigation:** Jetpack Navigation Compose.
* **Document Processing:** `PdfBox-Android` (text extraction), `ML Kit` (OCR for images).
* **AI Integration:** OpenAI-compatible API (BYOK), Gemini, Anthropic, or local Ollama.
* **CI/CD:** GitHub Actions (Builds APK on push to `main`).

## 3. Development Workflow (AI Agent & CI)
1. **Agent writes code** based on the specs below.
2. **Agent pushes to `main`**.
3. **GitHub Action triggers**, compiles the code, and publishes a downloadable `app-debug.apk` artifact.
4. **Human Developer downloads the APK** to a physical device to review the UI/UX and provide feedback to the Agent.
5. **Zero Android Studio dependency** for the build process.

## 4. Design System Rules (The "Teal Anchor")
The AI must strictly adhere to these rules. No hardcoded colors outside of `core/ui/theme/`.

* **Brand Color:** Deep Teal `#0F6E5C` (Light) / `#2A9C86` (Dark).
* **Backgrounds:** Warm Off-white `#FAFAF7` (Light) / Deep Gray `#0E1113` (Dark).
* **Surfaces:** Pure White `#FFFFFF` (Light) / `#171B1E` (Dark).
* **Typography:** Inter font. All financial numbers MUST use tabular figures (`tnum` feature in Compose).
* **Gain/Loss Rule (1B):** Numbers are ALWAYS neutral text color (e.g., `#1A1D1F`). Only the tiny direction glyph (▲/▼) is colored Green (`#1F7A4D`) or Red (`#A93226`).
* **Icons (2B):** Monochrome in lists. Tinted using the chart palette only on the Asset Detail header.
* **Navigation (3A):** 5-Tab Bottom Navigation: `Home`, `Assets`, `Activity`, `Inbox`, `Settings`.
* **Empty States:** Every screen must have a specific, actionable empty state (e.g., "No assets yet. Import a statement or add one manually."). No generic "You're all set!" screens.
* **Accessibility:** All text/background pairs must pass WCAG AA (4.5:1). Font scaling up to 200% must not break layouts.

## 5. Data Model & Math Rules
* **Money:** Never use `Double`. Use `BigDecimal` for all financial calculations.
* **Assets:** Generic `Asset` table with an `assetClass` enum (STOCK, MF, FD, HOUSE, LAND, VEHICLE, CRYPTO, CASH, GOLD, BOND) and a JSON `detailsJson` string for class-specific fields.
* **Transactions:** Generic `Transaction` table. Tracks `tradeDate`, `settlementDate`, `quantity`, `grossAmount`, `fees`, `taxes`, `netAmount`, `currency`.
* **Provenance:** Every transaction must have a `fingerprint` (for deduplication), `documentId`, `sourcePage`, `confidenceScore`, and `status` (DRAFT, REVIEWED, CONFIRMED).
* **Idempotency:** Document imports must hash the file (SHA-256). If the file was already imported, abort silently. If the file has overlapping transactions, use the transaction fingerprint to skip duplicates.
* **Multi-Currency:** All foreign transactions must store the `fxRate` at the time of transaction and the `baseCurrencyAmount`.
* **Corporate Actions:** Must explicitly handle Splits, Bonuses, and Mergers, adjusting historical cost basis and lot quantities automatically.

---

## 6. Phased Build Plan

### Phase 1: The Skeleton (CI & Navigation)
**Goal:** Get the app compiling, themed, and navigating.
* [x] Initialize Gradle, Hilt, Room, and Compose. Setup `libs.versions.toml`.
* [x] Add `OpenFolioTheme.kt` with Teal Anchor tokens (Light/Dark).
* [x] Build 5-tab `BottomNav` with monochrome icons.
* [x] Setup `NavHost` with 5 empty screens (Home, Assets, Activity, Inbox, Settings).
* [x] Ensure GitHub Action builds `app-debug.apk` successfully. *(Configured in `.github/workflows/android.yml` & `.github/workflows/build-release-apk.yml`.)*
* [x] **Milestone:** APK installs and shows 5 tabs with correct colors.

### Phase 2: Core Ledger (UI & Local DB)
**Goal:** See the dashboard and manually add data.
* [x] Implement Room Entities (`Account`, `Asset`, `Transaction`, `Lot`). *(Plus `Document`, `DraftTransaction`, `ColumnMapping`, `AssetValuation`, `FxRate`.)*
* [x] Build `MoneyText` composable (tabular numerals, hide-values state, currency formatting).
* [x] Build **Home Screen UI**: Net Worth, Trajectory Chart (Canvas), Allocation Bar, Recent Activity. *(Allocation uses a multi-segment Donut Ring + Legend in `HomeScreen.kt`.)*
* [x] Build **Assets Screen**: List grouped by class or by account (`By Class` / `By Account` toggle), with monochrome icons and sorting.
* [x] Build **Manual Entry Forms**: Add Asset, Add Transaction (Buy/Sell), Add Valuation (for Real Estate/Gold).
* [x] **Milestone:** App can save manual transactions, calculate basic net worth, and reflect it on the dashboard.

### Phase 3: Ingestion Engine (Files & PDF)
**Goal:** Import documents and extract raw text.
* [x] Implement SAF (Storage Access Framework) file picker (PDF, CSV, XLSX, PNG, JPG).
* [x] Implement SHA-256 file hashing to prevent duplicate file imports.
* [x] Store imported files in app-private storage and track them in the Room Inbox. *(Encrypted at rest via `LocalFileCrypto` `.enc` chunks.)*
* [x] Setup `PdfBox` to extract raw text from local PDFs.
* [x] Setup ML Kit to OCR scanned PDF pages locally.
* [x] Parse CSV/XLSX directly and persist reusable broker column mappings.
* [x] Setup password-protected PDF handling (prompt for password, decrypt locally in memory). *(Prompt in `ReviewScreen.kt`, `PdfPasswordStore`, `StreamingPdfProcessor`; preview decrypts to a short-lived cleaned cache file.)*
* [x] Build **Inbox Screen**: Show files processing, failed jobs, and awaiting review.

### Phase 4: AI Extraction & Review Loop
**Goal:** Send text to AI, parse JSON, and let user review.
* [x] Extract local text from PDFs and images during ingestion.
* [x] Map structured CSV/XLSX columns directly into review drafts without OCR or AI.
* [x] Add a batch split-view review screen with confidence indicators.
* [x] Persist draft transactions and deduplicate confirmed records by fingerprint.
* [x] Add manual draft entry and editing to the review flow.
* [x] Add mock chunked extraction to validate the review pipeline without network calls.
* [x] Build AI Provider interface (`GeminiAiProvider`, xAI `GrokAiProvider`, generic `OpenAiCompatibleAiProvider`, and local/self-hosted `OllamaAiProvider` behind `RoutingAiProvider`).
* [x] Implement a PII Redaction layer (strip names/account numbers before sending to cloud AI). *(`PiiRedactor` masks PAN, Aadhaar, phones, IFSC, and labeled KYC/folio/account identifiers via regex.)*
* [x] Define strict JSON schema for AI extraction (Asset, Txn Type, Qty, Price, Net Amount, Currency).
* [x] Build **Review Split-View**:
    *   Top 40%: Multi-page PDF/image/tabular preview with pinch-to-zoom, page navigation, and OCR/PDF `NormalizedBoundingBox` coordinate highlighting (`BoundingBoxMatcher`, encrypted `.bounds` sidecar).
    *   Bottom 60%: Draft cards and bottom-sheet `ManualDraftForm` with inline quick-edit, Trade Date & multi-currency editing, dynamic currency formatting (`currencySymbolFor`), and `ConfidenceBadge` (Green >=90%, Amber 70-89%, Red <70%).
    *   **Actions:** Multi-select checkbox acceptance, explicit **Reject -> keep as `DRAFT`** persistence (`saveDraftTransactionsWithDecisions` -> `TransactionStatus.DRAFT`), and Math Checksum (`DraftMathValidator`) + duplicate fingerprint detection.
* [x] Implement math validation (e.g., `Qty * Price + Fees == Net Amount`). Show warning if AI hallucinated. *(`DraftMathValidator` + `REVIEW` flag badge in `ReviewScreen.kt`.)*

### Phase 5: Audit & Calculated Wealth
**Goal:** The trust features and advanced math.
* [x] Implement FIFO lot tracking for cost-basis and capital gains (STCG/LTCG).
* [x] Implement XIRR and CAGR calculations for the portfolio.
* [x] Build **Asset Detail Screen**: 4-tab segmented workspace (`Overview` with FIFO Lots/Cost/XIRR/CAGR/Parameters, `Transactions` with `DRAFT` exclusion & one-tap confirmation, `Documents` with SHA-256 digests & live Cryptographic Audit badges, and encrypted persistent `Notes`).
* [x] Build the **Long-press Source Trail**: Shared `SourceTrailBottomSheet` + `SourceTrailUseCase` tracing Net Worth → Asset → Transaction (`fingerprint`, confidence, provenance) → Vault Document (full copyable SHA-256, live audit status) → exact source page viewer navigation (`OpenFolioRoutes.review(documentId, page)`).
* [x] Build **Documents Vault**: Dedicated Vault filter & Cryptographic Audit banner in `InboxScreen` displaying full copyable SHA-256 digests, AES-256 encryption pills, file sizes, and streaming verification (`CryptographicVaultAuditor`).
* [x] Implement "Hide Values" global toggle (Eye icon).
* [x] **Milestone:** Tap or long-press portfolio numbers, holdings, or transactions and trace them back to verified SHA-256 digests and exact PDF pages.

### Phase 6: Export, Privacy, & Release
**Goal:** Ship v1.0.
* [x] Implement Settings: Multi-provider AI configs & encrypted keys, **Local-Only Mode**, **Biometric + PBKDF2 Vault PIN App Lock** (`AppLockScreen`, `FLAG_SECURE`), **One-Tap Vault Wipe** (`VaultWipeManager`), Theme/Density/Currency, Market Sync, Threat Model sheet, and `v1.0.0` About section.
* [x] Build **Data Export**: Full JSON export of all accounts, assets, transactions, and provenance, plus formula-neutralized CSV reports (`CsvReportExporter`) and SHA-256-sealed Legal Dossier (`LegalDossierGenerator`).
* [x] Build **Encrypted Backup**: ZIP the database + documents, encrypt with a user passphrase. *(`.ofbackup` AES-256-GCM + PBKDF2-HMAC-SHA256 export & stream-verified restore in `AppBackupManager`.)*
* [x] Build Onboarding Flow: 3-step `OnboardingScreen` explaining local-first encryption, PII redaction, and quick setup (auto-skipped for existing vaults).
* [x] Final UI polish: Dark mode WCAG AA contrast adjustments (`onAccent`, `warningGlyph`), 200% font scaling accessibility pass (`defaultMinSize(minHeight = 48.dp)`), Activity sticky day headers / status filters / provenance dots (`●`, `○`, `◐`), custom empty states, `lintDebug` 0 errors, `:finance-engine:test` (17/17), and `:app:testDebugUnitTest` (377/377).
* [x] **Milestone:** v1.0.0 feature complete and verified for public open-source release.

### Implemented Beyond Original v1.0 Checklist
* [x] **Multi-Strategy Pure-Kotlin Valuation Engine (`:finance-engine`)**: 6 valuation strategies spanning 22 asset & liability classes (`LotBasedMarketStrategy`, `FixedIncomeAccrualStrategy`, `BalanceLedgerStrategy`, `DepreciatingAssetStrategy`, `AppraisalAndMetalStrategy`, `LiabilityAmortizationStrategy`).
* [x] **Keyless Live Market Data Sync & Identifier Resolver**: Automatic price & FX fetching via Yahoo Finance, AMFI India NAV index, CoinGecko/CoinCap, Gold/Silver spot rates, and Frankfurter ECB FX rates with `WorkManager` scheduling and missing-identifier discovery.
* [x] **Structured Financial CSV Reports & Legal Succession Dossier**: Multi-report CSV exporter (`CsvReportExporter`) with formula injection neutralization and tamper-evident Markdown claim dossier (`LegalDossierGenerator`).
* [x] **Database Key Recovery Screen**: Keystore corruption recovery & vault reset flow (`DatabasePassphraseProvider` + `DatabaseRecoveryScreen`).
* [x] **Audit & Security Hardening**: Redirect header stripping in `MarketHttpClient`, strict `^[A-Z]{3}$` FX currency validation, `currentCoroutineContext().ensureActive()` cancellation fix in `GeminiAiProvider`, XLSX `MaxRowsReachedException` graceful handling, offline `OCR_COMPLETE` resilience in `DocumentImportWorker`, and stale `*.old_*` / `*.staging_*` cache cleanup at startup.

---

## 7. Detailed UI Specs (For the AI Agent)

### Tab 1: Home Dashboard
* **Top Bar:** "OpenFolio" text. Eye icon (toggle `showValues`), Gear icon (Settings).
* **Net Worth:** `MoneyText` at `Display` size (32sp). Neutral text color. Subtitle "as of [Time]".
* **Chart:** Custom Compose Canvas line chart. Smooth teal line, no grid lines, dotted baseline.
* **Allocation:** Stacked horizontal bar. Max 5 segments. Legend below.
* **Recent Activity:** List of last 3 transactions. Icon + Name + Amount (neutral).
* **FAB:** Extended "Import" FAB (opens file picker).

### Tab 2: Assets
* **Header:** Toggle between "By Class" and "By Account".
* **Rows:** Class Icon (monochrome), Asset Name, Ticker (Monospace), Total Value, Gain/Loss (Neutral number + colored ▲/▼).
* **Sort:** By value, by last updated, by name.

### Tab 3: Activity (Transactions)
* **Sticky Day Headers** (e.g., "12 Mar 2025").
* **Filter Chips:** Type, Asset, Account, Status (DRAFT, CONFIRMED).
* **Rows:** Icon, Description (Monospace for tickers), Qty/Price, Net Amount. 
* **Provenance Dot:** `●` Manual, `○` Parsed, `◐` AI-reviewed.

### Tab 4: Inbox
* **Tabs:** "Awaiting Review", "Needs Attention", "Processed".
* **Review Card:** File name, detected type, extraction count, "Review X items" button.
* **Needs Attention:** Cards for password-protected PDFs, low confidence extractions, or stale prices.

### Tab 5: Settings
* **Security:** App Lock, Backup Passphrase.
* **AI Extraction:** Provider selection, API Key entry (encrypted), Local-only mode toggle.
* **Data:** Export JSON, Encrypted Backup, Wipe Data.
* **About:** Version, License, GitHub Repo, Threat Model.

---

## 8. Instructions for the AI Agent

When prompted to build a feature, the AI Agent MUST follow this protocol:
1. **Read `AGENTS.md`** for coding rules and strict architecture guidelines.
2. **Read this `ROADMAP.md`** to understand the current phase and the specific feature scope.
3. **Use the Design System:** Never hardcode Hex values in Compose. Always use `LocalOpenFolioColors.current`.
4. **Write Tests:** Any logic dealing with math (FIFO, Net Worth, FX rates) MUST have a corresponding unit test.
5. **Update `libs.versions.toml`** before adding any new dependency.
6. **Commit & Push:** Write descriptive commit messages. Pushing to `main` triggers the CI APK build.

---

## 9. Future Feature Roadmap (Post-v1.0 / v1.1+)

### 9.1 Core Financial Accuracy & Tax Intelligence
* [ ] **Historical FX Basis & Portfolio Currency Rollups**: Use per-transaction historical FX rates for realized P&L, income, and charges consistently across `:finance-engine`, `AssetsViewModel`, and `ActivityViewModel`, and surface explicit missing-FX warnings instead of falling back to `1.0`.
* [ ] **Fixed-Income & Debt Strategy Refinements**: Support configurable fiscal year boundaries and non-March interest credit detection for EPF/PPF, preserve explicit interest credits on closed cumulative FDs, and fix chronological top-up/repayment principal vs interest accrual in `ReturnAnalyticsCalculator.calculateLoanAmortization`.
* [ ] **Corporate Actions & Specific-Lot UI**: Add dedicated user flows for Splits, Bonuses, and Mergers (`splitRatioOrAllocationFactor`), enforce date-scoped FIFO balance validation in `SellAssetDialog` / `AssetDetailViewModel`, and unify manual Sell fingerprint generation with deduplication rules.
* [ ] **Tax-Loss Harvesting & Multi-Region Capital Gains**: Configurable STCG/LTCG holding thresholds by jurisdiction and asset class (Indian equity 12m, debt/real estate rules, US 1y) plus realized/unrealized tax estimation reports.

### 9.2 Wealth Management, Security & Accounts Management
* [ ] **Full Accounts & Institution Editor**: Add UI flows in Settings/Onboarding to create, rename, and reconcile `AccountEntity` records (brokers, bank accounts, folios) and assign transactions during manual entry or review.
* [ ] **Keystore Biometric-Bound Key Operations**: Optionally gate underlying Android Keystore cryptographic key unlock via `BiometricPrompt.CryptoObject` in addition to the app-session biometric & PBKDF2 PIN gate.
* [ ] **Portfolio Analytics Expansion**: Benchmark comparison overlays (Nifty 50, S&P 500, Gold), asset allocation drift targets/rebalancing alerts, dividend calendar, and scheduled local/SAF auto-backup reminders.

### 9.3 Automated UI & Device Instrumentation Testing
* [ ] **Compose Instrumentation & Screenshot Regression Suite**: Add `androidTest` Compose UI tests automating 200% font scaling (`fontScale = 2.0f`) layout verification, Light/Dark contrast snapshots, and end-to-end PDF/CSV import-to-Source-Trail instrumentation flows on emulator/device.
