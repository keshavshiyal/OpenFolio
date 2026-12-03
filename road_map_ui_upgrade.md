# OpenFolio: Major UI/UX Upgrade Roadmap (`major_ui_upgrade`)

> **Status:** Draft for Review  
> **Target Branch:** `major_ui_upgrade` (branched from `main`, pushed at completion of implementation)  
> **Core Constraint:** Preserve 100% of existing working functionality, local-first privacy guarantees, `BigDecimal` math, Room/SQLCipher encryption, and automated tests while upgrading the entire visual language for calm, comfortable, long-session readability.

---

## 1. Design Philosophy & Reference Adaptation Strategy

The 6 provided UI screenshots serve as **visual and structural inspiration**, not literal specs to copy pixel-for-pixel. Our goal is a **"Serene Editorial Ledger"** — refined, spacious, low-glare, and restful to view over long portfolio review sessions.

### Key Principles for Long-Session Comfort ("Graceful to View for Long Time")
1. **Low-Glare, Warm Paper & Deep Slate Surfaces:**
   - Maintain OpenFolio's signature **Teal Anchor** palette from `AGENTS.md`:
     - Light: Warm off-white background `#FAFAF7`, crisp card surface `#FFFFFF`, primary deep teal `#0F6E5C`.
     - Dark: Deep slate background `#0E1113`, elevated surface `#171B1E`, luminous muted teal `#2A9C86`.
   - Use **hairline `1.dp` borders (`colors.border`) and subtle tonal elevation** instead of heavy drop shadows or overly saturated neon blocks.
   - Keep Hero surfaces desaturated and balanced in Dark Mode (deep slate-teal `#132B26` -> `#0E1F1C` instead of bright teal glare).
2. **Strict Financial Readability (`AGENTS.md` Gain/Loss Rule 1B):**
   - Financial numbers are **always neutral text** (`colors.content` on standard surfaces, `onHero` on hero surfaces).
   - Only the compact direction indicator (`▲` / `▼`) or whisper-light pill tint uses `colors.gainGlyph` (`#1F7A4D`) or `colors.lossGlyph` (`#A93226`), with WCAG AA contrast verification in both Light and Dark themes.
   - Enforce tabular figures (`fontFeatureSettings = "tnum"`) on every currency figure, unit count, percentage, XIRR, date, and stat counter so columns never jitter.
3. **Calm Grouping & Reduced Box Noise:**
   - Replace repetitive standalone bordered cards inside lists (e.g., Activity rows, Settings sections, Detail rows) with **unified grouped surface cards** separated by subtle hairline dividers (`1.dp`).
   - Collapse secondary/dense controls cleanly (e.g., inline expandable Search bars, grouped Settings cards, collapsible Asset Class groups) so screens breathe while keeping power features 1 tap away.
4. **Honest, Local-First Product Identity (No Fake SaaS Chrome):**
   - **Excluded from screenshots:** Fake user account/email headers, `"Premium"` crown badges, `"Sign Out"` buttons, hardcoded static advice strings (`"You are well diversified..."` unless dynamically computed), and non-functional toggles (`Language`, fake `Biometric Login` / `Master Password` / `Clear Cache` / `Push Notifications` that do not exist yet in OpenFolio).
   - **Adapted in their place:** Factual local-vault indicators (`SQLCipher AES-256 Encrypted`, schema/record count, app version, developer attribution), computed portfolio insights (real class concentration %, unquoted-asset alerts), and **real** persisted display settings (`Theme Mode: Light / Dark / System`, `Hide Monetary Values`, and `Compact Mode`).

---

## 2. Design System & Shared Component Upgrades (`core/ui/`)

### 2.1 Extended Theme Tokens (`core/ui/theme/OpenFolioColors.kt` & `OpenFolioTheme.kt`)
Preserve all existing tokens (`background`, `surface`, `brand`, `brandSubtle`, `onAccent`, `content`, `muted`, `border`, `chartPalette`, `gainGlyph`, `lossGlyph`) and extend `OpenFolioColors` with semantic UI-upgrade tokens (zero hardcoded colors allowed inside feature screens):
- `surfaceSubtle`: Soft recessed background for metric strips, segmented tracks, and chart containers (Light `#F4F3EE`, Dark `#1D2226`).
- `divider`: Softened hairline separator (`border` at subtle opacity for grouped lists).
- `heroStart` / `heroEnd` / `onHero` / `onHeroMuted`: Deep editorial teal gradient for primary Net Worth Hero card (Light `#0F6E5C` -> `#0A4D40` with `#FFFFFF`; Dark `#132E29` -> `#0D201C` with `#E6E8E6`).
- `heroSoftStart` / `heroSoftEnd`: Soft mint-sage wash for secondary hero banners like Assets (`brandSubtle` -> `surface`).
- `gainSubtle` / `lossSubtle` / `warningGlyph` / `warningSubtle`: Calm, low-saturation pill tints for transaction badges, AI confidence/paused states, and inbox statuses.
- **Accessibility / Contrast Audit:** Tighten `muted` in Light Mode (e.g., `#63696E` vs `#8B9094`) and ensure `gainGlyph` / `lossGlyph` pass >= 4.5:1 WCAG AA contrast on both `#FAFAF7`/`#FFFFFF` and `#171B1E`.

### 2.2 Typography & Numeric Formatting (`OpenFolioTheme.kt`, `MoneyText.kt`)
- Refine `OpenFolioTypography` line heights and letter-spacing for Inter (`Regular`, `Medium`, `SemiBold`, `Bold`), keeping `displaySmall`/`headlineMedium` calm and tightly tracked (`-0.02em`) for large balances.
- Extend `MoneyText.kt` with a `formatCompactCurrency(amount, currencyCode)` helper for chart Y-axis ticks (e.g., `5.2L`, `1.4Cr`, `42.5K` respecting `INR` vs international `USD`/`EUR` grouping) while keeping `MoneyText` full-precision formatting and `"— — —"` masking intact for `MoneyTextTest` and `OpenFolioUiSmokeTest`.

### 2.3 Real Appearance Preferences (`SettingsRepository.kt` & `MainActivity.kt`)
- Add `ThemeMode` enum (`SYSTEM`, `LIGHT`, `DARK`) and `compactMode` boolean to `SettingsRepository` (`uiPrefs`), exposed as `StateFlow`s (with null-safe handling in ViewModels for existing Mockito tests).
- Wire `themeModeFlow` into `MainActivity.kt` so `OpenFolioTheme(darkTheme = ...)` updates immediately across the whole app and updates system status/navigation bar icon contrast via `WindowCompat.getInsetsController`.

### 2.4 Reusable UI Primitives (`core/ui/components/`)
Create clean, shared composables so all 5 tabs and secondary screens feel cut from the same cloth:
- `OpenFolioHeaders.kt`:
  - `OpenFolioBrandHeader`: Used on **Home** — `ic_openfolio_logo`, `"OpenFolio"`, subtle tagline (`"Local-First Wealth Ledger"`), and circular surface action buttons (Privacy Eye toggle, Settings shortcut).
  - `OpenFolioScreenHeader`: Used on **Assets, Activity, Inbox, Settings** — subtle vertical teal accent pill (`3.dp × 22.dp`), bold title, live tabular subtitle, and contextual circular action buttons (Search toggle, Eye toggle, Filter/Sort shortcut).
- `OpenFolioCards.kt`:
  - `SectionSurfaceCard`: Rounded `16.dp` surface with `1.dp` hairline border (`colors.border`) and consistent internal padding.
  - `GroupedListCard`: Single card container rendering items separated by `HorizontalDivider(color = colors.divider)` to eliminate nested-box clutter.
  - `SummaryMetricTile`: Compact KPI cell with soft circular tinted icon badge, muted label, and tabular value.
  - `StatusPill` & `DeltaBadge`: Unified status pills and `▲`/`▼` neutral-text delta indicators.
- `AnimatedSearchField.kt`: Expandable/collapsible rounded pill search bar with smooth `AnimatedVisibility` and clear button.

---

## 3. Navigation Shell Upgrade (`feature/navigation/OpenFolioApp.kt`)

- Keep all 5 destinations (`Home`, `Assets`, `Activity`, `Inbox`, `Settings`) and all existing `OpenFolioRoutes` (`asset_detail/{assetId}`, `review/{documentId}`).
- **Bottom Navigation Bar:**
  - Clean `colors.surface` (or `colors.background` with crisp `1.dp` top `colors.border`), active top accent indicator or whisper-soft `colors.brandSubtle` pill, outlined/inactive monochrome icons (`colors.muted`) transitioning to filled `colors.brand` when active.
  - **Live Inbox Badge:** Observe pending/actionable documents count (`status != COMPLETED`) from `DocumentRepository` (or a lightweight `NavigationBadgeViewModel` / `HomeViewModel` stream) and display a compact count badge on the `Inbox` tab icon whenever count > 0.
- **Tablet / Wide Screen (`maxWidth >= 600.dp`):**
  - Align `NavigationRail` styling, active indicator, and Inbox badge with the mobile bottom bar while keeping the `840.dp` readable content container.

---

## 4. Screen-by-Screen Upgrade Plan

### Tab 1: Home (`HomeScreen.kt`)
*Adapts Reference Screenshot 3 while keeping every existing Home metric, period selector, chart, allocation, and recent activity flow.*

| Zone | Upgraded Design | Preserved Functionality |
|---|---|---|
| **Top Bar** | `OpenFolioBrandHeader`: `ic_openfolio_logo` + `"OpenFolio"` + subtle subtitle + circular Eye (`Hide/Show values`) & Settings icon buttons. | `onToggleValues`, `onSettings`, exact `"OpenFolio"` text & `"Hide values"`/`"Show values"` contentDescriptions (`OpenFolioUiSmokeTest`). |
| **Net Worth Hero Card** | Serene gradient card (`heroStart` -> `heroEnd`, `20.dp` radius) with subtle Canvas bar/trend watermark on right, `"Your Net Worth"` + inline Eye toggle, `MoneyText` Display figure, period `%` delta, `1D` change row (when present), and `"asOf • Based on X unique transactions"`. | All `HomeUiState.Success` net worth, 1D change, period change, and `showValues` masking behaviors. |
| **Telemetry Strip** | Clean 2-column / `FlowRow` `SummaryMetricTile` pills below hero for `Invested`, `Unrealized` (`%`), `XIRR`, and `Realized + Income` (only shown when non-zero/available). | All existing valuation & XIRR metrics in `HomeUiState.Success`. |
| **Period Selector** | Unified segmented capsule track (`surface` + `border`) with active `brand` teal pill for `1M`, `6M`, `1Y`, `ALL`. | `onSelectPeriod` and `SavedStateHandle` persistence. |
| **Net Worth Trend Card** | `SectionSurfaceCard` with `"Net Worth Trend"` header, delta/Low–High summary pill, custom Compose `Canvas` chart featuring compact Y-axis labels, ultra-faint horizontal dotted guide lines, smooth spline curve, gradient fill, endpoint dot, and start/end date labels. Optional subtle touch-drag readout for inspecting points. | `TrajectoryCalculator` points, `minAmount`, `maxAmount`, `startLabel`, `endLabel`, `showValues` masking. |
| **Assets & Liabilities** | Paired cards (stacking `< 340.dp`) with circular icon badges (`Assets`, `Liabilities`) and tabular `MoneyText`. | Exact `totalAssets` & `totalLiabilities` display. |
| **Asset Allocation** | `SectionSurfaceCard` with `"Asset Allocation"` + `"View All →"` (navigates to `Assets` tab). Left: custom Canvas **Donut Ring** (`chartPalette`, max 5 slices, `"100% Assets"` center label); Right: clean dot + label + `%` legend (stacks vertically on `< 340.dp` or large font scales). | Exact `uiState.allocations` slices & percentages. |
| **Recent Activity** | `GroupedListCard` with `"Recent Activity"` + `"View All →"` (navigates to `Activity` tab), up to 5 latest rows with circular type icon, asset name, trade date, and `MoneyText`. | `recentActivityItems.take(5)`, currency formatting, `showValues` masking. |
| **Empty & Import** | Upgraded `EmptyScreen` with branded emblem + `"Import"` & `"Add Manually"` CTAs; Extended `"Import"` FAB opening `ImportOptionsBottomSheet` -> `AssetTypeSelectionBottomSheet` / `ManualEntryBottomSheet`. | Complete import, manual transaction, and snackbar flows. |

---

### Tab 2: Assets (`AssetsScreen.kt`)
*Adapts Reference Screenshot 5 while preserving search, sorting, class filtering, valuation tags, 1D change, XIRR, and drill-down.*

- **Header:** `OpenFolioScreenHeader` (`"Assets"`, `"X active holdings"`), Search toggle button (revealing `AnimatedSearchField`), Eye visibility toggle, and Sort pill/menu trigger.
- **Portfolio Value Banner:** Soft `heroSoftStart` -> `heroSoftEnd` card displaying `Total Portfolio Value` (`totalPortfolioCurrentValue`), `Invested` vs `Unrealized P&L` summary line, Liabilities summary (if > 0), and a subtle custom Compose Canvas rising-bars graphic on the right.
- **Filter Strip:** Horizontal pill bar (`All` + `uiState.availableClasses`) with active `brand` filled capsule styling + active `AssetSortOption` dropdown chip.
- **Class Overview + Collapsible Holding Cards:**
  - Each `AssetGroup` renders an upgraded **Class Summary Card** (matching Screenshot 5's clean 3-column layout: `Invested` | `Current Value` | `Gain/Loss`, class icon badge, holding count, return `%`, and proportional portfolio-weight progress bar).
  - Tapping a Class Card expands/collapses (via `animateContentSize`) the individual `AssetCard`s inside that class (auto-expanded when filtered to 1 class, searching, or when total holdings are small; with a subtle `"Expand All / Collapse"` toggle).
  - Inside each `AssetCard`, preserve all existing details cleanly: `displayName`, `valuationMethod` tag (`Accrued`, `IDV`, `Liability`, `Appraised`, `Balance`), `status` badge (`Sold Out`, `Matured`, `Closed`), 3-col holdings/invested/realized metrics, current value + `1D` change + `"Unquoted (Tap to update)"`, `Unrealized P&L`, `XIRR`, and `onAssetClick(asset.id)`.
  - Preserve 2-column grid layout on wide screens (`>= 600.dp`).
- **Dynamic Insight Banner (Bottom):** Computed strictly from real portfolio state (e.g., top allocation concentration `%` or count of unquoted assets awaiting valuation).

---

### Tab 3: Activity (`ActivityScreen.kt`)
*Adapts Reference Screenshot 4 while preserving search, date/type/class filters, FIFO realized gains, details sheet, and transaction deletion.*

- **Header:** `OpenFolioScreenHeader` (`"Activity"`, `"X of Y transactions"`), Search toggle button, Eye visibility toggle.
- **2x2 KPI Summary Grid:** Clean 2x2 grid of `SummaryMetricTile` cards (stacking cleanly on `< 320.dp` / 200% font scale):
  1. `Total Buys` (teal/green circular downward-inflow icon + `MoneyText`)
  2. `Total Sells` (muted red circular upward-outflow icon + `MoneyText`)
  3. `Realized Profit` (bar icon + neutral `MoneyText` + colored `▲`/`▼` glyph)
  4. `Total Transactions` (wallet/receipt icon + `uiState.totalCount`)
- **Search & Filter Controls:**
  - `AnimatedSearchField` for searching by asset, type, or note.
  - Primary Date Range pill strip (`All Time`, `This Month`, `Last 3 Months`, `This Year`) + compact `"Filters"` toggle pill (or scrollable secondary row) for `TransactionType` and `AssetClass` filters + `"Clear all"` reset chip.
- **Grouped Transaction Cards (`GroupedListCard`):**
  - Each Month-Year group (`uiState.groupedTransactions`) renders inside one unified `GroupedListCard` with a subtle header bar (`MMMM yyyy` on left, transaction count / net volume on right) and hairline-separated rows.
  - Each row shows: soft circular transaction-type icon, `assetDisplayName`, class tag, `"TYPE • dd MMM yyyy • broker"`, `"qty units @ price"`, right-aligned tinted amount pill (`MoneyText`), concise type label (`BUY`, `SELL`, `DIVIDEND`), and optional `realizedPnL` badge.
  - Tapping a row opens the upgraded `TransactionDetailsSheet` (with `"View Asset"` & `"Delete"` + FIFO recalculation confirmation dialog).

---

### Tab 4: Inbox (`InboxScreen.kt`)
*Adapts Reference Screenshot 1 while preserving SHA-256 verification, OCR/AI batch progress, password-locked status, retry/resume, undo import, and manual entry.*

- **Header:** `OpenFolioScreenHeader` (`"Inbox"`, `"Your documents & import pipeline"`), Search toggle, and compact Filter dropdown pill (`All`, `Pending / Review`, `Processed`, `Failed` with live count badge).
- **4-Column Pipeline Status Strip:** Unified `SectionSurfaceCard` with 4 equal cells separated by subtle vertical hairlines:
  - `Total` | `Processed` (`COMPLETED`) | `Pending` (`PENDING_OCR`, `PROCESSING`, `OCR_COMPLETE`, `READY_FOR_MAPPING`, `AI_PAUSED`, `AI_COMPLETE`) | `Failed` (`FAILED`, `OCR_FAILED`).
  - Tapping any cell filters the document list to that status (tap again to clear)!
- **Upgraded Document Cards:**
  - Left: Rounded tinted category icon badge (PDF/CSV/Image/Manual).
  - Middle: `fileName`, asset class pill + `fileSize`, compact verified `SHA-256` monospace tag (`8` chars + verified shield icon).
  - Right: Semantic `StatusPill` (`New / Ready for AI`, `Map Columns`, `Extracting...`, `Paused`, `Ready for Review`, `Completed`, `Failed`, `Locked`) + subtle chevron `>`.
  - Live Extraction Progress: Clean `Processing page X of Y` + rounded `LinearProgressIndicator` when in progress, or concise error banner when failed.
  - Bottom Action Bar: Cohesive 1-to-2 button row matching Screenshot 1's clean rhythm — Primary filled button (`Process with AI`, `Review`, `Continue (X/Y)`, `Map Columns`, or `Unlock PDF`) + Secondary outlined button (`View` / `Resume` / `Retry` / `Undo` with rollback confirmation dialog).
- **FAB & Sheets:** Extended `"Import"` FAB launching `ImportOptionsBottomSheet`, `AssetTypeSelectionBottomSheet`, and `ManualEntryBottomSheet`.

---

### Tab 5: Settings (`SettingsScreen.kt`)
*Adapts the clean grouped-preference organization of Reference Screenshots 2 & 6 while keeping 100% real OpenFolio capabilities and zero fake profile/cloud chrome.*

- **Header:** `OpenFolioScreenHeader` (`"Settings"`, `"Vault preferences, AI & backups"`).
- **Local Encrypted Vault Header Card** *(replaces fake login/Premium card)*:
  - OpenFolio emblem + `"OpenFolio Local Vault"` + `"SQLCipher AES-256 • Offline-First"` pill + live metadata strip (`v0.1.0 • Schema vX • Y Tables • Z Records`).
- **Section 1: Appearance & Portfolio Display (`GroupedListCard`)**
  - **Theme Mode:** Segmented 3-option pill (`Light` / `Dark` / `System` with sun/moon/monitor icons) persisted via `SettingsRepository`.
  - **Hide Monetary Values:** Real `Switch` bound to `SettingsRepository.showValuesFlow`.
  - **Compact List Mode:** Real `Switch` bound to `SettingsRepository.compactModeFlow`.
  - **Portfolio Base Currency:** Clean selector row showing current currency (`₹ INR`, `$ USD`, etc.) expanding inline or opening a crisp selection sheet for `SettingsRepository.SUPPORTED_BASE_CURRENCIES`.
- **Section 2: AI Extraction (`GroupedListCard`)**
  - **Gemini API (BYOK):** Status row showing `"Configured"` green pill or `"Not Configured"` muted pill; tapping expands cleanly to edit the masked API key, visibility toggle, Gemini Model preset chips + custom model field, `"Save Key"` button, corrupted-storage reset action, and `"Stored locally via Android Keystore"` security badge.
- **Section 3: Backup, Export & Reports (`GroupedListCard`)**
  - **Encrypted App Backup (`.ofbackup`):** Export, Share, and Import & Restore rows wired to existing SAF/FileProvider + `BackupExportPasswordDialog` / `BackupRestorePasswordDialog`.
  - **Database Export (JSON):** Export File & Share rows with schema summary.
  - **Succession & Legal Claim Dossier (`.md`):** Export Dossier & Share rows.
  - **CSV Financial Reports:** Expandable list / modal sheet exposing all `CsvReportType.entries` with `Download CSV` & `Share` actions and busy spinners.
- **Section 4: About OpenFolio (`GroupedListCard`)**
  - Version (`v0.1.0`), local-first open-source summary, `Developed by : Keshav shiyal`, and clickable GitHub link (`https://www.github.com/keshavshiyal`).

---

### Secondary Screens, Sheets & Recovery UI (Visual Parity)
To ensure zero jarring transitions between upgraded tabs and sub-screens:
1. **`AssetDetailScreen.kt`:**
   - Upgrade `AssetSummaryCard` to the new editorial hero card language (`SectionSurfaceCard` with soft `surfaceSubtle` valuation block, clean `AnalyticsChip` wrap row, hairline dividers, and primary `Sell / Exit Asset` button).
   - Upgrade `FifoLotsCard` and `TransactionLedgerRow` into `GroupedListCard` containers.
   - Align `SellAssetDialog`, `UpdateValuationDialog`, `EditAssetParametersDialog`, `EditAssetDetailsDialog`, `RenameAssetDialog`, `ChangeAssetClassDialog`, `EditTransactionDialog`, and `DeleteTransactionConfirmDialog` corner radii (`16.dp` dialogs, `10.dp` inputs/buttons) and token usage.
2. **`ReviewScreen.kt`:**
   - Cohesive rounded surface split frame (`24.dp`), calmer `Password-Protected PDF` card, cleaner `NonBlockingAiProgressCard` & `BatchProgressControlsCard`, grouped `DraftTransactionRow` styling with refined `ConfidenceBadge`, and crisp bottom save bar.
3. **Bottom Sheets & `MainActivity.kt`:**
   - Harmonize `ImportOptionsBottomSheet`, `AssetTypeSelectionBottomSheet`, `ManualEntryBottomSheet`, `EmptyScreen`, and `DatabaseRecoveryScreen` with the updated typography, padding, shapes, and `LocalOpenFolioColors.current` tokens.

---

## 5. Technical Implementation Phases & Verification Checklist

### Phase 0: Branching & Baseline Verification
- [ ] Create feature branch `major_ui_upgrade` from `main` (`git checkout -b major_ui_upgrade`).
- [ ] Run baseline tests (`./gradlew :app:testDebugUnitTest :finance-engine:test`) to confirm green starting state.

### Phase 1: Theme Tokens, Preferences & Shared Components
- [ ] Extend `OpenFolioColors.kt` & `OpenFolioTheme.kt` (new semantic surface/hero/status tokens + WCAG AA contrast audit).
- [ ] Add `ThemeMode` and `compactMode` flows to `SettingsRepository.kt` (preserve backward compatibility for unit tests).
- [ ] Wire `themeModeFlow` and edge-to-edge system bar appearance in `MainActivity.kt`.
- [ ] Add `formatCompactCurrency` to `MoneyText.kt` + unit tests in `MoneyTextTest.kt`.
- [ ] Build shared composables in `core/ui/components/`: `OpenFolioHeaders.kt`, `OpenFolioCards.kt`, `AnimatedSearchField.kt`, `StatusIndicators.kt`.

### Phase 2: Navigation Shell & Home Dashboard
- [ ] Update `OpenFolioApp.kt` bottom bar, `NavigationRail`, and live Inbox actionable badge count.
- [ ] Redesign `HomeScreen.kt` (Brand header, calm Hero Net Worth card, Telemetry strip, segmented Period selector, refined Canvas Trend Chart with compact Y-axis & dotted guides, Assets/Liabilities cards, Donut Asset Allocation with `"View All"` -> Assets, Recent Activity `GroupedListCard` with `"View All"` -> Activity).
- [ ] Preserve default parameters and test labels so `OpenFolioUiSmokeTest` remains valid.

### Phase 3: Assets, Activity & Inbox Screens
- [ ] Upgrade `AssetsScreen.kt` (soft hero banner, custom Canvas motif, filter pills, collapsible class summary cards + weight bar, individual `AssetCard`s, dynamic diversification/unquoted insight strip).
- [ ] Upgrade `ActivityScreen.kt` (2x2 KPI summary grid including `Total Transactions`, expandable search + filter pills, `GroupedListCard` month groups, upgraded `TransactionDetailsSheet`).
- [ ] Upgrade `InboxScreen.kt` (4-col clickable pipeline summary strip, status filter pill, upgraded `DocumentCard` with category icon, verified SHA-256 tag, `StatusPill`, and cohesive 2-button action row).
- [ ] Update ViewModel unit tests (`HomeViewModelTest`, `AssetsViewModelTest`, `ActivityViewModelTest`, `InboxViewModelTest`) for any added UI helper state.

### Phase 4: Settings, Asset Detail, Review & Modals
- [ ] Redesign `SettingsScreen.kt` (Local Vault header card, Appearance & Theme segmented control, expandable Gemini BYOK card, Backup/Export/Dossier/CSV grouped rows, About section).
- [ ] Update `SettingsViewModel.kt` + `SettingsViewModelTest.kt` for `ThemeMode`, `showValues`, and `compactMode`.
- [ ] Upgrade `AssetDetailScreen.kt`, `ReviewScreen.kt`, `SellAssetDialog.kt`, `ChangeAssetClassDialog.kt`, `ImportOptionsBottomSheet.kt`, `AssetTypeSelectionBottomSheet.kt`, `ManualTransactionDialog.kt`, `EmptyScreen.kt`, and `DatabaseRecoveryScreen`.

### Phase 5: Polish, Accessibility & Full Verification
- [ ] Verify Light Mode and Dark Mode across all 5 tabs, `AssetDetailScreen`, and `ReviewScreen`.
- [ ] Verify `200%` font scaling and narrow `< 340.dp` / tablet `>= 600.dp` layouts (`BoxWithConstraints` / `FlowRow` no text clipping or overlap).
- [ ] Expand `OpenFolioUiSmokeTest.kt` for new navigation/theme/home interactions.
- [ ] Run full verification suite:
  - `./gradlew --no-daemon :app:compileDebugKotlin`
  - `./gradlew --no-daemon :app:testDebugUnitTest`
  - `./gradlew --no-daemon :finance-engine:test`
  - `./gradlew --no-daemon lintDebug`
  - `./gradlew --no-daemon assembleDebug`

### Phase 6: Final Commit & Push to `major_ui_upgrade`
- [ ] Review `git diff` to ensure zero hardcoded hex colors outside `core/ui/theme/`, zero `Double` money types, and zero broken existing workflows.
- [ ] Commit cleanly and push branch to remote: `git push -u origin major_ui_upgrade`.

---

## 6. Review Decisions for Confirmation Before Implementation

1. **Home Hero Card Tone (Light Mode):** Should the Net Worth card use the **deep forest-teal editorial gradient** (`#0F6E5C` -> `#0A4D40`, closer to Screenshot 3) or a **soft warm mint-tinted surface** (`brandSubtle` wash, closer to Screenshot 5) for maximum long-viewing softness? *(Note: Dark Mode will always use a calm deep slate-teal `#132E29` -> `#0D201C` to prevent glare.)*
2. **Assets Tab Default Grouping:** Should asset class groups in `AssetsScreen` **start expanded** (showing summary header + holdings immediately, collapsible on tap) or **start collapsed as class summary cards** (like Screenshot 5, tap to expand individual holdings)?
3. **Activity Grouping Granularity:** Keep OpenFolio's **Month-Year** card groups (`December 2026`) or switch to **Daily** card groups (`Today, 02 Dec 2026` as in Screenshot 4)?
4. **Settings `Gemini API` & `CSV Reports` Layout:** Prefer **inline expandable sections** inside the grouped Settings list (clean and quick without leaving the screen) or dedicated **modal bottom sheets**?
