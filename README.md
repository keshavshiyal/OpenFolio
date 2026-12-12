<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_openfolio_logo.png" width="88" height="88" alt="OpenFolio Icon" />

# OpenFolio

**Your personal wealth ledger, stored privately on your phone.**

Track stocks, mutual funds, fixed deposits, gold, real estate, crypto, and loans in one calm place—by importing your real broker PDFs, CSV/Excel exports, and scanned statements.

[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-0F6E5C.svg)](LICENSE)
[![Platform: Android 8.0+](https://img.shields.io/badge/Platform-Android%208.0%2B-0F6E5C.svg)](#getting-started)
[![Privacy: Local-First](https://img.shields.io/badge/Privacy-100%25%20On--Device-0F6E5C.svg)](#your-privacy-comes-first)

[Features](#what-you-can-do) • [Screenshots](#screenshots) • [How to Use](#how-to-use-openfolio) • [Privacy](#your-privacy-comes-first) • [Contribute](contribution.md)

</div>

---

## About OpenFolio

Most finance apps ask you to hand over bank logins, upload sensitive statements to third-party servers, or sit through ads and upsells.

**OpenFolio works differently.** Everything lives on your Android device in an encrypted local vault. No account sign-up, no tracking, no subscriptions, and no cloud servers reading your finances. Import messy broker statements, review every single entry side-by-side with the original document, and keep full control over your numbers.

---

## Screenshots

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/home-dashboard.jpg" alt="OpenFolio Home Dashboard" width="100%" /><br/>
      <strong>Home Dashboard</strong><br/>
      <sub>Net worth, daily change, XIRR, and invested amount trend across 1M, 6M, 1Y & ALL</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/assets-portfolio.jpg" alt="OpenFolio Assets Portfolio" width="100%" /><br/>
      <strong>Holdings by Class & Account</strong><br/>
      <sub>Organized breakdown across stocks, funds, fixed income, physical assets & loans</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/document-review.jpg" alt="OpenFolio Statement Review Split View" width="100%" /><br/>
      <strong>Side-by-Side Statement Review</strong><br/>
      <sub>Verify extracted transactions right next to your highlighted statement before saving</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/dark-vault-security.jpg" alt="OpenFolio Dark Mode Privacy & Settings" width="100%" /><br/>
      <strong>Dark Mode & Vault Controls</strong><br/>
      <sub>Biometrics/PIN lock, screenshot shield, Local-Only mode & encrypted backups</sub>
    </td>
  </tr>
</table>

---

## What You Can Do

### 📊 See Your Full Wealth Picture (`Home`)
- **Unified Net Worth:** Tracks total assets minus loans and credit cards in your chosen home currency (`INR`, `USD`, `EUR`, `GBP`, `AED`, `SGD`, and more).
- **Invested Amount Trend:** Watch how your deployed capital has grown or changed over `1M`, `6M`, `1Y`, and `ALL`.
- **Category Allocation & Quick Privacy:** Spot your top asset categories at a glance, and tap the header eye icon anytime to mask monetary amounts around others.

### 💼 Organize Every Asset & Liability (`Assets` & `Asset Detail`)
Track **22 asset & liability types** cleanly:
- **Market Investments:** Stocks, Mutual Funds, REITs/InvITs, Bonds, Sovereign Gold Bonds (SGB), ESOP/RSU, Crypto, Commodities
- **Fixed Income & Retirement:** Fixed Deposits (FD), Recurring Deposits (RD), PPF, EPF, NPS, Insurance
- **Physical Assets & Cash:** House, Land, Vehicle, Gold, Cash / Bank Balances
- **Debts:** Loans and Credit Cards

Inside each holding, inspect purchase lots, short-term vs. long-term capital gains (`STCG` / `LTCG`), XIRR/CAGR returns, linked documents, and personal notes. You can also update valuations, switch asset categories, or adjust interest/loan terms anytime.

### 📄 Turn Statements into Clean Records (`Inbox` & `Review`)
- **Import Real Files:** Open **PDFs**, **CSV / Excel (`.xlsx`)** exports, and **JPG/PNG scans**, or enter transactions manually.
- **Unlock Password-Protected PDFs:** Enter statement passwords directly inside the app when needed.
- **Smart Spreadsheet Mapping:** Map CSV/Excel columns once and save broker templates for future imports.
- **AI Extraction — Your Key or Offline:** Connect your own API key (Gemini, Grok, or OpenAI-compatible) or use local Ollama on your own machine/network—with sensitive personal identifiers (PAN, Aadhaar, phone numbers, account/folio numbers) automatically masked before any cloud request.
- **Review Before Saving:** Check confidence scores, fix asset names/types/dates/currencies, delete or keep uncertain rows as drafts, and automatically skip duplicates.

### 🔍 Trace & Verify Any Number (`Activity` & `Source Trail`)
- **Search Everything:** Instantly search transactions, assets, documents, and settings.
- **Tap & Edit Anywhere:** Update transaction amounts, dates, notes, or asset types cleanly—all holdings recalculate automatically.
- **Long-Press for Proof:** Long-press any balance, holding, or transaction to inspect its **Source Trail** and jump straight back to the imported statement page it came from.

### 🔄 Optional Price Updates & Safe Backups (`Settings`)
- **Market Price Sync:** Refresh prices manually or on a background schedule (with optional Wi-Fi-only mode) using free public feeds, or pause all external calls with **Local-Only Mode**.
- **Encrypted Backups (`.ofbackup`):** Create password-protected full backups to move to a new phone or store safely off-device.
- **Reports & Claim Dossier:** Export your portfolio to **PDF** (Capital Gains, Portfolio Snapshot, Transaction Ledger), **CSV**, **JSON**, or a Markdown **Succession & Legal Dossier**.

---

## How to Use OpenFolio

1. **Install & Complete Quick Setup**
   Download the APK from the [Releases](../../releases) page (requires **Android 8.0 or later**) and pick your home currency, theme (Light, Dark, or System), and optional App Lock on first launch.
2. **Import Your First Statement or Entry**
   Tap **Import** on **Home** or **Inbox** to choose a PDF, CSV, Excel sheet, or photo—or choose **Add Manually**.
3. **Review & Confirm**
   - For **CSV / Excel** files, match your file's columns and tap **Process** (save the template to auto-map next time).
   - For **PDFs / Images**, unlock if password-protected, review extracted entries side-by-side with the statement preview, adjust anything needed, and tap **Save Confirmed**.
4. **Stay Protected & Backed Up**
   Turn on **App Lock (Biometrics / PIN)** in **Settings → Security & Privacy**, and export an encrypted `.ofbackup` archive regularly from **Settings → Data, Backups & Reports**.

---

## Your Privacy Comes First

- **No Accounts or Tracking:** Zero analytics, ads, telemetry, or developer servers.
- **Encrypted on Your Device:** Your database, imported files, and extracted text are encrypted locally using Android's hardware-backed Keystore, and Android cloud backups are turned off.
- **Screen & Background Protection:** Enable **App Lock** to require biometrics or a fallback Vault PIN when reopening the app and block screenshots (`FLAG_SECURE`).
- **Local-Only Mode:** One toggle in Settings blocks external market fetches and cloud AI calls completely.
- **One-Tap Erase:** Permanently wipe all local data, files, and keys anytime from Settings.

For security reporting instructions, see [SECURITY.md](SECURITY.md).

---

## Want to Contribute?

We welcome bug reports, feature suggestions, broker CSV mapping improvements, translations, documentation updates, and pull requests!

All technical setup, architecture overview, coding rules, and pull request guidelines live in **[contribution.md](contribution.md)**.

---

## Disclaimer & License

- OpenFolio is a personal record-keeping tool provided **"AS-IS"** for informational purposes only and **does not provide financial, investment, tax, or legal advice**. Always verify figures and tax calculations against your official broker/depository statements.
- Source code is licensed under the [Apache License 2.0](LICENSE). Prebuilt releases include Google ML Kit (`com.google.mlkit:text-recognition`) for on-device text recognition under Google's ML Kit Terms of Service.
