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
* [x] Build **Assets Screen**: List grouped by class, with monochrome icons. *(Note: "By Account" toggle in Section 7 is not yet implemented.)*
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
* [ ] Build AI Provider interface (OpenAI-compatible, Ollama). *(Partial: `AiProvider` interface, `GeminiAiProvider`, and xAI `GrokAiProvider` (BYOK) are built; generic OpenAI-compatible base URLs and local Ollama are not yet implemented.)*
* [x] Implement a PII Redaction layer (strip names/account numbers before sending to cloud AI). *(`PiiRedactor` masks PAN, Aadhaar, phones, IFSC, and labeled KYC/folio/account identifiers via regex.)*
* [x] Define strict JSON schema for AI extraction (Asset, Txn Type, Qty, Price, Net Amount).
* [ ] Build **Review Split-View**: *(Partial: Core split-view, zoomable PDF/image/tabular preview, draft editing modal, and `ConfidenceBadge` are implemented; OCR bounding-box highlighting, inline trade-date editing, and an explicit "Reject -> keep as DRAFT" status are not yet implemented.)*
    *   Top 40%: PDF preview (pinch to zoom implemented; bounding-box highlighting pending).
    *   Bottom 60%: Bottom/side sheet with extracted fields.
    *   **Fields:** Editable via bottom sheet form (`ManualDraftForm`). `ConfidenceBadge` (Green >=90%, Amber 70-89%, Red <70%).
    *   **Actions:** Checkbox selection ("Save Confirmed" / "Save Selected" / "Skip All & Complete"); keeping rejected items as `DRAFT` in main ledger is not yet implemented.
* [x] Implement math validation (e.g., `Qty * Price + Fees == Net Amount`). Show warning if AI hallucinated. *(`DraftMathValidator` + `REVIEW` flag badge in `ReviewScreen.kt`.)*

### Phase 5: Audit & Calculated Wealth
**Goal:** The trust features and advanced math.
* [x] Implement FIFO lot tracking for cost-basis and capital gains (STCG/LTCG).
* [x] Implement XIRR and CAGR calculations for the portfolio.
* [ ] Build **Asset Detail Screen**: Overview (Lots, Cost), Transactions, Documents, Notes. *(Partial: Overview with Lots/Cost/XIRR/CAGR/Parameters and Transaction History + transaction notes exist; dedicated Asset Documents tab and asset-level Notes section are pending.)*
* [ ] Build the **Long-press Source Trail**: Bottom sheet tracing Net Worth → Asset → Transaction → Document → Page.
* [ ] Build **Documents Vault**: Show SHA-256 hashes, file sizes, and "Cryptographic Audit" badges. *(Partial: `InboxScreen` shows file sizes, import dates, and truncated 8-char SHA-256 prefixes; a dedicated Documents Vault view with full hashes and audit badges is pending.)*
* [x] Implement "Hide Values" global toggle (Eye icon).
* [ ] **Milestone:** Tap a number and trace it back to the exact page of a PDF.

### Phase 6: Export, Privacy, & Release
**Goal:** Ship v1.0.
* [ ] Implement Settings: AI provider/keys, App Lock (Biometrics), Theme. *(Partial: Theme, AI providers/keys, Base Currency, Compact Density, and Market Sync settings are implemented; Biometric/PIN App Lock and Wipe Data are not yet implemented.)*
* [x] Build **Data Export**: Full JSON export of all accounts, assets, transactions, and provenance.
* [x] Build **Encrypted Backup**: ZIP the database + documents, encrypt with a user passphrase. *(`.ofbackup` AES-256-GCM + PBKDF2-HMAC-SHA256 export & restore in `AppBackupManager`.)*
* [ ] Build Onboarding Flow: Privacy explanation, local-first emphasis.
* [ ] Final UI polish: Dark mode contrast check, 200% font scaling check, empty states. *(Partial: Custom empty states, responsive two-pane layouts, and Light/Dark Teal Anchor tokens are built; formal WCAG AA / 200% scaling audit and complete ViewModel test coverage remain.)*
* [ ] **Milestone:** Public open-source release.

### Implemented Beyond Original v1.0 Checklist
* [x] **Multi-Strategy Pure-Kotlin Valuation Engine (`:finance-engine`)**: 6 valuation strategies spanning 22 asset & liability classes (`LotBasedMarketStrategy`, `FixedIncomeAccrualStrategy`, `BalanceLedgerStrategy`, `DepreciatingAssetStrategy`, `AppraisalAndMetalStrategy`, `LiabilityAmortizationStrategy`).
* [x] **Keyless Live Market Data Sync & Identifier Resolver**: Automatic price & FX fetching via Yahoo Finance, AMFI India NAV index, CoinGecko/CoinCap, Gold/Silver spot rates, and Frankfurter ECB FX rates with `WorkManager` scheduling and missing-identifier discovery.
* [x] **Structured Financial CSV Reports & Legal Succession Dossier**: Multi-report CSV exporter (`CsvReportExporter`) and tamper-evident Markdown claim dossier with SHA-256 verification seal (`LegalDossierGenerator`).
* [x] **Database Key Recovery Screen**: Keystore corruption recovery & vault reset flow (`DatabasePassphraseProvider` + `DatabaseRecoveryScreen`).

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

## 9. Future Feature Roadmap (Post-v1.0)

### 9.1 Security, Privacy & Hardening
* [ ] **Biometric & PIN App Lock**: Gate app launch, sensitive exports, and API key reveals with `BiometricPrompt`, and bind Keystore keys where supported.
* [ ] **One-Tap Vault Wipe**: Add confirmed "Wipe All Local Data" action in Settings to purge SQLCipher DB, Keystore aliases, encrypted `.enc` documents, and extracted text cleanly.
* [ ] **True Air-Gapped / Local-Only Mode**: Global offline toggle that suppresses all outbound network requests (cloud AI, market quotes, and public identifier searches).
* [ ] **Stream-Verified Backup Decryption & Dir Hygiene**: Authenticate GCM tags before committing `.ofbackup` extracted payloads to disk, and clean interrupted `*.old_*` / `*.staging_*` folders inside `filesDir` on app startup.
* [ ] **Export & Network Safety Fixes**: Neutralize spreadsheet formulas (`=`, `+`, `-`, `@`, `\t`, `\r`) in `CsvReportExporter`, validate strict `^[A-Z]{3}$` currency codes in market URLs, and strip sensitive headers across HTTP redirects in `MarketHttpClient`.

### 9.2 Core Financial Accuracy & Tax Intelligence
* [ ] **Historical FX Basis & Portfolio Currency Rollups**: Use per-transaction historical FX rates for realized P&L, income, and charges consistently across `:finance-engine`, `AssetsViewModel`, and `ActivityViewModel`, and surface explicit missing-FX warnings instead of falling back to `1.0`.
* [ ] **Fixed-Income & Debt Strategy Refinements**: Support configurable fiscal year boundaries and non-March interest credit detection for EPF/PPF, preserve explicit interest credits on closed cumulative FDs, and fix chronological top-up/repayment principal vs interest accrual in `ReturnAnalyticsCalculator.calculateLoanAmortization`.
* [ ] **Corporate Actions & Specific-Lot UI**: Add dedicated user flows for Splits, Bonuses, and Mergers (`splitRatioOrAllocationFactor`), enforce date-scoped FIFO balance validation in `SellAssetDialog` / `AssetDetailViewModel`, and unify manual Sell fingerprint generation with deduplication rules.
* [ ] **Tax-Loss Harvesting & Multi-Region Capital Gains**: Configurable STCG/LTCG holding thresholds by jurisdiction and asset class (Indian equity 12m, debt/real estate rules, US 1y) plus realized/unrealized tax estimation reports.

### 9.3 Local AI, OCR & Statement Review
* [ ] **Local Ollama & Custom OpenAI-Compatible Endpoints**: Connect to self-hosted Ollama / LM Studio / OpenAI-compatible URLs for zero-cloud statement parsing.
* [ ] **Review Split-View Enhancements**: Store OCR bounding-box coordinates for page-level highlight jumping, allow inline trade-date and multi-currency editing in `ManualDraftForm`, preserve explicit `DRAFT` rejection state in the ledger, and dynamically format draft row currencies instead of hardcoding `₹`.
* [ ] **Offline Ingestion Resilience**: Keep PDF extraction purely local (`OCR_COMPLETE`) when offline instead of auto-triggering AI batches that mark documents `FAILED` during `MODE_LOCAL_EXTRACT`.

### 9.4 Wealth Management UX, Provenance & Quality
* [ ] **End-to-End Source Trail & Documents Vault**: Implement the long-press Source Trail bottom sheet (Net Worth → Asset → Transaction → Document → Page) and a dedicated Vault view with full SHA-256 digests and integrity verification badges.
* [ ] **Accounts Management & "By Account" Grouping**: Activate the `AccountEntity` ledger across Settings/Assets so users can group holdings by Broker/Bank/Depository as well as Asset Class.
* [ ] **Privacy Onboarding & Threat Model Viewer**: First-launch explainer highlighting local SQLCipher encryption, PII redaction, and backup best practices, plus an in-app Threat Model page in Settings.
* [ ] **Portfolio Analytics Expansion**: Benchmark comparison overlays (Nifty 50, S&P 500, Gold), asset allocation drift targets/rebalancing alerts, dividend calendar, and scheduled local/SAF auto-backup reminders.
* [ ] **Test & CI Completeness**: Add unit tests for `NavigationChromeViewModel`, ensure CI executes `:finance-engine:test` alongside `:app:testDebugUnitTest`, and add Compose UI tests covering 200% font scaling & dark-mode contrast checks.
