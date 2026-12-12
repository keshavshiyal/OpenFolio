# Contributing to OpenFolio

Thank you for your interest in contributing to **OpenFolio**! Whether you want to report a bug, improve documentation, add CSV/broker column presets, expand `:finance-engine` calculations, or polish the Jetpack Compose UI, your contributions are welcome.

By participating in this project, please keep discussions respectful, constructive, and focused on engineering quality and user privacy.

---

## Table of Contents

1. [Ways to Contribute](#ways-to-contribute)
2. [Tech Stack & Project Architecture](#tech-stack--project-architecture)
3. [Local Development Setup](#local-development-setup)
4. [Build, Test & Lint Commands](#build-test--lint-commands)
5. [Strict Coding & Design Rules](#strict-coding--design-rules)
6. [Financial Math & Data Integrity Rules](#financial-math--data-integrity-rules)
7. [Security & Privacy Guidelines for Contributors](#security--privacy-guidelines-for-contributors)
8. [Pull Request Checklist](#pull-request-checklist)

---

## Ways to Contribute

- **Report Bugs:** Open an issue with clear reproduction steps, expected vs. actual behavior, Android version, and anonymized sample data (never attach real financial statements or personal keys).
- **Suggest Features:** Explain the user problem, proposed UX/workflow, and how it preserves OpenFolio's local-first principles.
- **Submit Code & Tests:** Fork the repository, create a focused feature/fix branch, write unit tests, and open a Pull Request.
- **Improve Documentation:** Fix typos, clarify user workflows in [README.md](README.md), or improve guides.

> [!IMPORTANT]
> For security vulnerabilities (encryption, Keystore, App Lock, PII redaction, or network exposure), **do not** open a public issue. Follow [SECURITY.md](SECURITY.md) instead.

---

## Tech Stack & Project Architecture

OpenFolio is 100% Kotlin using **MVVM + Clean Architecture** split across two Gradle modules:

```text
OpenFolio/
├── app/                     # Android app module (Jetpack Compose, ViewModels, Hilt, Room+SQLCipher, Workers, OCR/AI/Market clients)
├── finance-engine/          # Pure Kotlin JVM module (Valuation strategies, FIFO cost-basis lots, XIRR/CAGR, trajectory, validation)
├── gradle/libs.versions.toml # Centralized dependency & version catalog
└── .github/workflows/       # CI (android.yml) and signed release automation (build-release-apk.yml)
```

| Layer | Technologies |
| :--- | :--- |
| **Language** | Kotlin `2.0.21` |
| **UI** | Jetpack Compose (Material 3 — 100% Compose, zero XML layouts) |
| **DI & Async** | Hilt `2.52`, Kotlin Coroutines & `StateFlow`, `WorkManager` `2.10.1` |
| **Database** | Room `2.6.1` + SQLCipher `4.17.0` (`exportSchema = true` in `app/schemas/`) |
| **Document Parsing** | `PdfBox-Android` `2.0.27`, Google ML Kit Text Recognition `16.0.1`, custom CSV & XLSX parsers |
| **Targets** | `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, JDK 17 |

---

## Local Development Setup

### Prerequisites
- **JDK 17**
- **Android SDK** (`platforms;android-35` and `build-tools;35.0.0`)
- Either `ANDROID_HOME` exported in your shell or `sdk.dir=/path/to/Android/Sdk` in `local.properties` (git-ignored)

### Clone & Verify Locally
```bash
git clone https://github.com/keshavshiyal/OpenFolio.git
cd OpenFolio
./gradlew :finance-engine:test :app:testDebugUnitTest
```

---

## Build, Test & Lint Commands

**Linux / macOS:**
```bash
# Pure-Kotlin financial engine tests
./gradlew :finance-engine:test

# Android ViewModel, repository, crypto, and parser unit tests
./gradlew :app:testDebugUnitTest

# Release lint checks (enforced by CI)
./gradlew :app:lintRelease

# Assemble debug APK
./gradlew assembleDebug
```

**Windows (PowerShell):**
```powershell
.\gradlew.bat :finance-engine:test :app:testDebugUnitTest
.\gradlew.bat :app:lintRelease
.\gradlew.bat assembleDebug
```

---

## Strict Coding & Design Rules

Please follow the project conventions defined in [AGENTS.md](AGENTS.md):

1. **No XML layouts.** All UI is 100% Jetpack Compose.
2. **No hardcoded colors.** Always read colors from `LocalOpenFolioColors.current` (`core/ui/theme`), supporting both Light (`#FAFAF7` / `#FFFFFF`) and Dark (`#0E1113` / `#171B1E`) Teal Anchor (`#0F6E5C`) palettes.
3. **Typography & Tabular Figures.** Use `MaterialTheme.typography`, and apply `.withTabularFigures()` (`tnum`) to all financial figures, prices, percentages, and dates.
4. **State & Coroutines.** Expose reactive UI state via `StateFlow` and collect with `collectAsStateWithLifecycle()`. Run UI orchestration on `viewModelScope` and database/file I/O on `Dispatchers.IO`.
5. **Dependencies.** Never add new Gradle dependencies directly in build scripts without adding them to [gradle/libs.versions.toml](gradle/libs.versions.toml). Keep `:finance-engine` free of Android framework dependencies.
6. **Room Migrations & Transactions.** Always bump `SCHEMA_VERSION`, add an explicit `Migration`, export the schema into `app/schemas/`, and wrap multi-step writes inside atomic database transactions so failures roll back cleanly.

---

## Financial Math & Data Integrity Rules

- **Never use `Double` for money.** Always use `BigDecimal` (or minor-unit `Long` where appropriate).
- **Explicit Provenance:** Imported or manual transactions must retain provenance (`documentId`, `sourcePage`, `confidence`, `fingerprint`, and `status`).
- **Keep Valuation Pure:** Put FIFO matching, lot holding-period logic (`STCG` / `LTCG`), accrual formulas, XIRR/CAGR, and chart time series inside `:finance-engine` with deterministic unit tests.
- **Mandatory Tests:** Add unit tests for every ViewModel change and every FIFO/cost-basis calculation.

---

## Security & Privacy Guidelines for Contributors

- **Zero Secrets or Real Statements in PRs:** Never commit `.keystore`, `.jks`, `local.properties`, real broker PDFs/CSVs, or API keys. Use synthetic mock fixtures in unit tests.
- **Transport Security:** Keep `allowBackup="false"` and `network_security_config.xml` loopback-only restrictions intact. Non-local endpoints must enforce `https://`.
- **Safe Logging:** Never log extracted document text, financial balances, API keys, PINs, or file paths containing sensitive user metadata in release builds.

---

## Pull Request Checklist

Before opening a Pull Request, confirm all of the following:

- [ ] Branch created from up-to-date `main` with focused, well-scoped commits.
- [ ] `:finance-engine:test` and `:app:testDebugUnitTest` pass locally with zero failures.
- [ ] `:app:lintRelease` passes with `abortOnError = true` (no new lint errors).
- [ ] New or modified ViewModels, repositories, and `:finance-engine` calculations include unit tests.
- [ ] UI changes verified in both **Light** and **Dark** themes (and portrait + landscape orientations) with no hardcoded colors.
- [ ] Screenshots or screen recordings attached for visual UI changes.
- [ ] `README.md` or user-facing documentation updated if behavior changed.
