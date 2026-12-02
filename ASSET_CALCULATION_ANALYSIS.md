# OpenFolio Asset Calculation Analysis & Architecture Improvement Plan

**Scope:** Codebase-grounded audit of all financial calculations across existing `AssetClass` types (`STOCK`, `MUTUAL_FUND`, `BOND`, `SGB`, `FD`, `HOUSE`, `LAND`, `VEHICLE`, `CRYPTO`, `GOLD`, `CASH`, `OTHER`), portfolio-level dashboard/trajectory/export math, and implementation specifications for improved calculations and newly recommended asset & liability classes.

**Rules & Constraints Respected:** Kotlin 100%, Jetpack Compose + Material 3 (`LocalOpenFolioColors.current`, tabular figures), Clean Architecture + MVVM, Room + SQLCipher, exact `BigDecimal` arithmetic (no `Double` for money), no unapproved Gradle dependencies (`libs.versions.toml` already includes `org.json:json`).

---

## 1. Executive Summary

Today, OpenFolio defines **12 `AssetClass` variants** in [`Enums.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/entity/Enums.kt#L11-L24), **14 `TransactionType` variants** ([`Enums.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/entity/Enums.kt#L33-L47)), and **4 `AssetStatus` variants** (`ACTIVE`, `SOLD`, `MATURED`, `CLOSED`).

However, **every single asset class is routed through one identical equity-centric FIFO pipeline** (`FifoCostBasisCalculator`). There is currently **zero `assetClass`-aware branching** in cost basis, valuation, status derivation, yield/accrual, dashboard aggregation, trajectory calculation, CSV reporting, or math validation.

### Key Systemic Findings
1. **Non-unitized and fixed-income assets are forced into share-lot FIFO:** `FD`, `CASH`, `HOUSE`, `LAND`, and `VEHICLE` must be modeled as `quantity × unitPrice` purchases, with no interest compounding (`FD`), no running balance (`CASH`), no depreciation (`VEHICLE`), and no appraisal history (`HOUSE`, `LAND`, `GOLD`).
2. **Valuation & FX schemas are dead/unwired:** `AssetEntity.currentPrice` and `AssetEntity.detailsJson` ([`AssetEntity.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/entity/AssetEntity.kt#L18-L20)) and `TransactionEntity.fxRate` / `baseCurrencyAmount` ([`TransactionEntity.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/entity/TransactionEntity.kt#L53-L55)) are never populated by any production UI, parser, or repository. `currency` is hardcoded to `"INR"` and formatted unconditionally with `₹` in [`MoneyText.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/ui/components/MoneyText.kt#L38-L50). The legacy `valuation` and `corporate_action` tables from DB v1 were dropped in [`MIGRATION_1_2`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/OpenFolioDatabase.kt#L56-L62).
3. **Portfolio Net Worth, Allocation, and Trajectory math contradict each other:**
   - [`GetDashboardDataUseCase`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/domain/usecase/GetDashboardDataUseCase.kt#L44-L62) adds cumulative `realizedPnL` on top of active holdings valuation (double-counting gains once proceeds are reinvested or held in cash), subtracts sunk `FEE`/`TAX`/`CHARGE` transactions as `totalLiabilities`, and ignores `INTEREST`/`DIVIDEND` while its fallback path includes them.
   - [`TransactionDao.getAllocationEntriesFlow()`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/dao/TransactionDao.kt#L104-L111) sums historical `BUY + DIVIDEND + INTEREST` `grossAmount` without ever subtracting `SELL`s.
   - [`TrajectoryCalculator`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/home/TrajectoryCalculator.kt#L87-L93) sums cumulative signed `grossAmount` cashflows where `SELL` subtracts full sale proceeds, causing profitable sales to crash the plotted curve negative and diverge from `DashboardData.netWorth`.
4. **Critical FIFO semantic bugs:** `TRANSFER_OUT` computes realized capital gains/losses; unmatched sells add 100% of proceeds into `realizedPnL`; `IDCW_REINVESTMENT` maps to `DIVIDEND` (a FIFO no-op instead of adding units); `MERGER` and `VALUATION` are no-ops; and scale `6` division truncates sub-paise crypto unit costs.
5. **True liabilities & key return metrics are missing:** There is no debt/loan model (mortgages, auto loans, credit cards), and no XIRR, CAGR, or STCG/LTCG tax-lot classification.

---

## 2. Audit of Current Cross-Portfolio Calculations

### 2.1 Cost-Basis & Lot Engine ([`FifoCostBasisCalculator.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/domain/calculator/FifoCostBasisCalculator.kt))

| TransactionType | Current Behavior in `simulateFifo` | Observed Issue / Gap |
| :--- | :--- | :--- |
| `BUY`, `TRANSFER_IN` | `qty = tx.quantity ?: (netAmount / unitPrice, scale 6)`. `costPerUnit = netAmount / qty` (scale 6). Appends `MutableLot`. | `TRANSFER_IN` resets acquisition date and cost basis instead of preserving original lots; scale 6 rounds micro-priced crypto tokens to `0`. |
| `BONUS` | Appends `MutableLot` with `costPerUnit = 0`. | Works for 100% free bonus shares; does not handle taxable bonus/airdrop FMV options. |
| `SPLIT` | Multiplies `lot.remainingQuantity * splitRatio` and divides `lot.costPerUnit / splitRatio` (scale 6) for active lots. | `LotEntity.originalQuantity` is not updated; `splitRatio` scale-6 division loses precision on reverse splits (e.g., `0.1`); `splitRatio == 1` skipped. |
| `SELL`, `TRANSFER_OUT` | Consumes active lots FIFO; `saleGain = netAmount - costOfSoldShares`; adds `saleGain` to `cumulativeRealizedPnL`. | **Bug 1:** `TRANSFER_OUT` realizes fake P&L (or huge loss if `netAmount = 0`).<br>**Bug 2:** When `remainingToSell > 0` (`hasUnknownCostBasis = true`), unmatched proceeds are still counted as 100% profit inside `realizedPnL`. |
| `DIVIDEND`, `INTEREST` | No-op. | Excluded from total return, yield, `CASH` balance, and cumulative `FD`/`PPF` accrual. Also `SYNONYM_MAP` maps `"IDCW_REINVESTMENT"` to `DIVIDEND` ([`Enums.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/entity/Enums.kt#L71)), dropping reinvested units. |
| `FEE`, `TAX`, `CHARGE` | No-op. | Standalone charges (AMC fees, depository charges, stamp duty, TDS) are not reflected in asset-level net return or cost adjustments. |
| `MERGER`, `VALUATION`, `OTHER` | No-op. | `MERGER`/`DEMERGER` cannot transfer/split cost basis across securities; `VALUATION` never updates `AssetEntity.currentPrice`. |

**Aggregate formulas (`calculate`):**
- `totalQuantity = sum(activeLots.remainingQuantity)`
- `totalInvested = sum(activeLots.remainingQuantity * lot.costPerUnit).setScale(2, HALF_UP)`
- `averageCost = totalInvested / totalQuantity` (scale 4, `HALF_UP`)
- `status`: `ACTIVE` (`totalQuantity > 0`), `SOLD` (`txns.isNotEmpty()`), `CLOSED` (`txns.isEmpty()`). `AssetStatus.MATURED` is never assigned anywhere.

**Multi-place drift:** `AssetRepositoryImpl.recalculateInternal` ([`AssetRepositoryImpl.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/repository/AssetRepositoryImpl.kt#L419-L441)), `DocumentRepositoryImpl.saveDraftTransactions` ([`DocumentRepositoryImpl.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/repository/DocumentRepositoryImpl.kt#L419-L440)), and `rollbackDocumentImport` ([`DocumentRepositoryImpl.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/repository/DocumentRepositoryImpl.kt#L662-L680)) duplicate this recalculation block, while `ActivityViewModel` ([`ActivityViewModel.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/activity/ActivityViewModel.kt#L106-L113)) and `CsvReportExporter` ([`CsvReportExporter.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/export/CsvReportExporter.kt#L458-L460)) re-run FIFO dynamically on read.

### 2.2 Dashboard Net Worth, Allocation & Trajectory Math

1. **Net Worth Formula ([`GetDashboardDataUseCase.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/domain/usecase/GetDashboardDataUseCase.kt#L44-L62)):**
   ```text
   activeHoldingsValuation = sum over ACTIVE assets of (currentPrice * totalQuantity if currentPrice > 0 && totalQuantity > 0 else totalInvested)
   totalRealizedPnL        = sum over ALL assets of realizedPnL
   totalAssets             = max(0, activeHoldingsValuation + totalRealizedPnL)
   totalLiabilities        = sum(grossAmount where type IN ('FEE', 'TAX', 'CHARGE'))
   netWorth                = totalAssets - totalLiabilities
   ```
   - **Double-Counting:** If you buy ₹100 of Stock A, sell it for ₹150 (`realizedPnL = +50`), and reinvest ₹150 into Stock B (or record ₹150 in `CASH`), `activeHoldingsValuation` is ₹150 **and** `totalRealizedPnL` is `+50`, inflating `totalAssets` to ₹200. Conversely, a realized loss (`-50`) shrinks unrelated active holdings, and `.max(BigDecimal.ZERO)` masks negative equity.
   - **Misclassified Liabilities:** Brokerage, STT, GST, and stamp duty are expenses, not debt liabilities. Worse, `ManualTransactionDialog` already adds `fees + taxes` into `BUY.netAmount` and subtracts them from `SELL.netAmount`, so any standalone `FEE`/`TAX`/`CHARGE` entries behave like permanent phantom debt.
   - **Dividend/Interest Inconsistency:** With `assetDao != null`, `DIVIDEND` and `INTEREST` add ₹0 to `totalAssets` and `netWorth`, whereas the fallback path (`getTotalAssetAmountsFlow`), `getAllocationEntriesFlow`, and `dailyDeltas` all add them!

2. **Allocation Bar ([`TransactionDao.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/dao/TransactionDao.kt#L104-L111), [`GetDashboardDataUseCase.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/domain/usecase/GetDashboardDataUseCase.kt#L74-L96)):**
   - Aggregates `grossAmount` for `type IN ('BUY', 'DIVIDEND', 'INTEREST')` grouped by `assetClass`.
   - **Flaw:** Never subtracts `SELL` or `TRANSFER_OUT`. A completely liquidated asset class still occupies its full historical buy volume in the allocation chart, and `DIVIDEND`/`INTEREST` cashflows distort portfolio weights. Integer rounding (`HALF_UP`) does not guarantee percentages sum to 100%, nor does it collapse >5 classes into `"Other"` as specified in [`ROADMAP.md`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/ROADMAP.md#L128).

3. **Trajectory Chart ([`TrajectoryCalculator.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/home/TrajectoryCalculator.kt#L27-L150)):**
   - Sums `DailyNetWorthDelta` (`BUY, TRANSFER_IN, INTEREST, DIVIDEND, BONUS -> +grossAmount`; `SELL, TRANSFER_OUT, FEE, TAX, CHARGE -> -grossAmount`; `VALUATION -> 0`).
   - **Flaw:** Buying at ₹100 and selling at ₹150 produces `delta = +100 - 150 = -50`! The chart plots net deployed cost minus gross proceeds rather than portfolio value, ignores `currentNetWorth` whenever `dailyDeltas` is non-empty, and uses `+grossAmount` on `BONUS` (which should be `0` or market value).

### 2.3 Ingestion, Math Check, UI & Export Discrepancies

- **Math Validation ([`DocumentRepositoryImpl.hasMathMismatch`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/repository/DocumentRepositoryImpl.kt#L2196-L2215), [`ReviewViewModel.isDraftFlaggedForReview`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/review/ReviewViewModel.kt#L745-L762)):** Applies `|qty * price - netAmount| > max(1.00, 5%)` uniformly to `BUY`/`SELL`/`TRANSFER_IN`/`TRANSFER_OUT`. If `qty=0`, `price=0`, or `net=0` (common on non-unitized assets), it silently returns `false`; on real estate with stamp duty/registration or gold jewellery with 15% making charges, it false-flags valid records.
- **CSV / XLSX Mapping Fallback ([`DocumentRepositoryImpl.computeMissingFinancials`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/repository/DocumentRepositoryImpl.kt#L1901-L1951)):** Defaults missing quantity to `"1"` and missing price/amount to `"0"`, and `normalizeTransactionType` only maps `PURCHASE/BOUGHT`, `SALE/SOLD`, `DIV` instead of using `TransactionType.normalizeOrOther`.
- **UI Type & Class Restrictions:**
  - [`AssetTypeSelectionBottomSheet.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/ui/components/AssetTypeSelectionBottomSheet.kt#L48-L85) surfaces 6 of 12 classes; [`ActivityScreen.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/ActivityScreen.kt#L507-L512) filter chips surface 4 (`STOCK`, `MUTUAL_FUND`, `CRYPTO`, `FD`).
  - [`ReviewScreen.ManualDraftForm`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/ReviewScreen.kt#L1516-L1519) & [`ReviewViewModel.SUPPORTED_TRANSACTION_TYPES`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/review/ReviewViewModel.kt#L787) only allow `BUY, SELL, DIVIDEND, INTEREST, FEE, TAX` and demand `quantity > 0` even for `DIVIDEND` and `INTEREST`.
  - [`EditTransactionDialog`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/AssetDetailScreen.kt#L1078-L1108) overwrites `netAmount = qty * price` whenever `qty` or `price` changes, silently dropping `fees` and `taxes`.
  - [`SellAssetDialog`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/SellAssetDialog.kt#L65-L98) estimates realized P&L using `averageCost` instead of actual FIFO lot cost, and does not subtract `fees` + `taxes` when auto-computing proceeds.
- **Exports ([`CsvReportExporter.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/export/CsvReportExporter.kt#L154-L499), [`LegalDossierGenerator.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/export/LegalDossierGenerator.kt#L45-L85)):** `CsvReportExporter` formats `costPerUnit` with `setScale(2, HALF_UP)` (hiding sub-paise crypto unit costs as `0.00`), computes `currentValue = totalQuantity * currentPrice` even if non-unitized or multi-currency, and formats everything via `formatIndianRupees` in the dossier.

---

## 3. Asset-Class-by-Asset-Class Analysis & Improvements

### 3.1 `STOCK` (Listed Equities & ETFs)
* **Current Calculation:** FIFO lots on `BUY`/`TRANSFER_IN`, `BONUS` (zero cost), `SPLIT` (ratio on `remainingQuantity` and `costPerUnit`), `SELL`/`TRANSFER_OUT` FIFO match. `currentPrice` always `null`.
* **Gaps:**
  1. `MERGER` / `DEMERGER` / `SPINOFF` / `BUYBACK` / `RIGHTS_ISSUE` unimplemented.
  2. `TRANSFER_OUT` / `TRANSFER_IN` (e.g., Zerodha → Groww demat transfer) generates false realized P&L and loses original `acquiredDate`.
  3. Same-day intraday/short sells (`SELL` before `BUY`) blocked in manual entry or flagged as unknown basis in imports.
  4. `DIVIDEND` omitted from asset total return (`Realized P&L + Unrealized P&L + Dividends - Charges`).
  5. Foreign equities (US stocks/RSUs) lack `fxRate` and `baseCurrencyAmount` conversion.
  6. No STCG (< 12 months) vs LTCG (≥ 12 months) split on realized gains.
* **Recommended Improvements:**
  * Separate `TRANSFER_OUT`/`TRANSFER_IN` into **account-to-account lot migration** (move `LotEntity` across `accountId` keeping original `acquiredDate` and `costPerUnit`, realizing ₹0 P&L) vs true disposal (`SELL`).
  * Implement `MERGER` / `DEMERGER`: given cost-allocation ratio $k \in (0, 1]$ (e.g., demerger split ratio from BSE/NSE filing) and new-company share allotment ratio $r$:
    $$\text{ChildLot.costPerUnit} = \frac{\text{ParentLot.costPerUnit} \times k}{r}, \quad \text{ParentLot.costPerUnit}' = \text{ParentLot.costPerUnit} \times (1 - k)$$
  * Add `Total Return = Realized P&L + Unrealized P&L + Net Dividends - Standalone Fees/Taxes` and `Dividend Yield on Cost = Annualized Dividends / Total Invested`.
  * Store `exchange` (`NSE`, `BSE`, `NASDAQ`, `NYSE`), `sector`, `isEtf`, and `lastPriceSource` (`MANUAL` / `STATEMENT` / `API`) in `detailsJson`.

### 3.2 `MUTUAL_FUND` (Equity, Debt, Hybrid, ELSS, Index Funds)
* **Current Calculation:** Identical to `STOCK` FIFO. `SYNONYM_MAP` maps `SIP`, `STP_IN`, `SWITCH_IN`, `NFO` → `BUY`, `REDEMPTION`, `SWP`, `STP_OUT`, `SWITCH_OUT` → `SELL`, and `IDCW` / `IDCW_REINVESTMENT` → `DIVIDEND`.
* **Gaps:**
  1. **IDCW Reinvestment bug:** Mapping `IDCW_REINVESTMENT` to `DIVIDEND` makes it a FIFO no-op, so reinvested units are never added to holdings or cost basis.
  2. **No XIRR:** Essential for SIP/STP/SWP cashflows; simple percentage return is distorted by staggered cashflows.
  3. **Stamp Duty & Exit Load:** Stamp duty (0.005% in India) increases purchase cash outflow while units are allotted on `(amount - stampDuty) / NAV`. Currently `EditTransactionDialog` clobbers this on edit.
  4. **Segregated portfolio (side-pocketing), folio consolidation (`TRANSFER`), and scheme mergers (`MERGER`)** are unsupported.
  5. **ELSS 3-year per-lot lock-in** is not tracked (`lockedUntilDate` per lot), so `SellAssetDialog` may allow selling locked ELSS units.
  6. **NAV updates:** No mechanism to update `currentPrice` from CAS closing value or AMFI `NAVAll.txt`.
* **Recommended Improvements:**
  * Split `IDCW_PAYOUT` (maps to `DIVIDEND` cash income) from `IDCW_REINVESTMENT` (new `TransactionType.REINVESTMENT` or dual action: records `DIVIDEND` income + creates a new FIFO `LotEntity` at the reinvestment NAV & date).
  * Enforce at least **scale 4** for MF units and **scale 8** for intermediate `costPerUnit`, reconciling `lotRemaining * costPerUnit` residuals on final lot closure.
  * Store `folioNumber` (encrypted/masked), `schemeCode` (AMFI code), `plan` (`DIRECT`/`REGULAR`), `option` (`GROWTH`/`IDCW`), `category` (`EQUITY`/`DEBT`/`HYBRID`/`ELSS`), and `lockInDays` (`1095` for ELSS) in `detailsJson`.
  * Compute **XIRR** per MF scheme and across all MFs. Validate `SellAssetDialog` against unlocked lots (`acquiredDate.plusYears(3) <= sellDate`) for ELSS.

### 3.3 `BOND` (Government Securities, Corporate Bonds, NCDs, T-Bills, Zero-Coupon)
* **Current Calculation:** Treated as `STOCK` FIFO (`qty × unitPrice`). `INTEREST` ignored in asset return; `MATURED` status never assigned.
* **Gaps:**
  1. **Clean vs Dirty Price:** Secondary bond purchases include accrued interest in the dirty price; treating dirty price purely as principal cost basis misstates capital gain and overstates first coupon income.
  2. **Discount / Zero-Coupon Bonds & T-Bills:** Gain comes from `(faceValue - issuePrice)` at maturity rather than periodic coupons, and redemption at maturity should mark `AssetStatus.MATURED`, not `SOLD`.
  3. **YTM, Current Yield & Coupon Schedule:** No calculation of Yield to Maturity, Current Yield ($\frac{\text{Annual Coupon}}{\text{Current Price}}$), or upcoming coupon cashflows.
  4. **TDS on Coupons:** Coupon `TAX` deducted at source is misrouted to global liabilities instead of tracking Gross Coupon − TDS = Net Coupon.
* **Recommended Improvements:**
  * Add bond metadata in `detailsJson`: `faceValue`, `couponRatePct`, `couponFrequency` (`ANNUAL`, `SEMI_ANNUAL`, `QUARTERLY`, `MONTHLY`, `ZERO`), `issueDate`, `maturityDate`, `dayCountConvention` (`ACT_ACT`, `ACT_365`, `30_360`), `taxStatus` (`TAXABLE`, `TAX_FREE`), `accruedInterestPaidOnBuy`.
  * Calculate **Principal Cost Basis** excluding `accruedInterestPaidOnBuy` (offsetting the first coupon received), **Yield to Maturity (YTM)** via Newton-Raphson/bisection on remaining coupon schedule + redemption `faceValue`, and auto-transition `status = AssetStatus.MATURED` on maturity settlement (`MATURITY` or full `SELL` on `>= maturityDate`).

### 3.4 `SGB` (Sovereign Gold Bonds)
* **Current Calculation:** Treated as `STOCK` FIFO (1 unit = 1 gram). Semi-annual 2.5% coupon (`INTEREST`) ignored in total return; no gold spot linkage.
* **Gaps:**
  1. **Dual-component return:** SGBs pay **2.5% p.a. simple interest semi-annually on the original issue price** (NOT on current market gold price, and NOT on secondary-market purchase price!) plus gold price appreciation.
  2. **Tax exemption at maturity:** Holding SGB to 8-year maturity makes capital gains tax-exempt in India, whereas selling on the exchange before maturity incurs STCG/LTCG.
  3. **Tranche identity & premature exit windows:** Tranches (`SGBMAR31IV`, etc.) have fixed `issuePrice`, `issueDate`, `maturityDate`, and 5th/6th/7th-year RBI redemption windows.
* **Recommended Improvements:**
  * Store `issuePricePerGram`, `issueDate`, `maturityDate`, `couponRatePct` (default `2.5`), `trancheCode` in `detailsJson`.
  * Compute:
    - **Projected Semi-Annual Interest:** $\text{units (grams)} \times \text{issuePricePerGram} \times \frac{2.5\%}{2}$
    - **Capital Appreciation:** $\text{units} \times (\text{currentPrice} - \text{averageCost})$
    - **Total Return:** $\text{Capital Gain} + \sum \text{Coupon Interest Received}$
    - **Tax Flag:** `MATURITY_EXEMPT` vs `SECONDARY_MARKET_EXIT`.

### 3.5 `FD` (Fixed Deposits)
* **Current Calculation:** Forced into `BUY` (`qty=1, unitPrice=principal`) in FIFO. Zero interest accrual; `INTEREST` entries do not increase asset value in `GetDashboardDataUseCase`; `MATURED` status never triggers.
* **Gaps:**
  1. **Static Principal Valuation:** A ₹1,00,000 7.5% FD sits at ₹1,00,000 until closed, understating true Net Worth by all accrued interest.
  2. **Cumulative vs Non-Cumulative:** Cumulative FDs capitalize compounded interest into maturity value; payout FDs remit monthly/quarterly interest to a bank account (`CASH`) while principal stays constant.
  3. **Premature closure & TDS:** Premature withdrawal applies a penalty rate (e.g., `-1%` on applicable card rate for elapsed tenure); banks deduct TDS (`10%` above threshold) which lowers actual reinvestment compounding if deducted annually.
* **Recommended Improvements (Dedicated `FixedIncomeAccrualStrategy`):**
  * Store in `detailsJson`: `principal`, `annualRatePct`, `compoundingFrequency` (`MONTHLY=12`, `QUARTERLY=4`, `HALF_YEARLY=2`, `ANNUAL=1`, `SIMPLE=0`), `payoutType` (`CUMULATIVE`, `NON_CUMULATIVE`), `startDate`, `maturityDate`, `autoRenew`, `prematurePenaltyPct`, `tdsDeducted`.
  * **Accrued Value as of date $d$** ($\text{asOf} = \min(d, \text{maturityDate})$):
    - Let $t = \frac{\text{daysBetween}(\text{startDate}, \text{asOf})}{365}$ (or exact quarter/month count + simple days fraction per Indian bank convention).
    - **Cumulative ($n > 0$):**
      $$V(t) = P \left(1 + \frac{r}{n}\right)^{n t}, \quad \text{AccruedInterest}(t) = V(t) - P - \text{TDS}_{\text{deducted}}$$
    - **Simple ($n = 0$) or Non-Cumulative Payout:**
      $$V_{\text{principal}} = P, \quad \text{AccruedUnpaidInterest} = P \cdot r \cdot t_{\text{sinceLastPayout}}$$
  * Automatically derive `status = AssetStatus.MATURED` when `LocalDate.now() >= maturityDate` (unless `autoRenew = true`), and use `V(t)` directly in Dashboard Net Worth & Allocation without needing `qty × price`.

### 3.6 `HOUSE` & `LAND` (Real Estate)
* **Current Calculation:** Forced into `BUY` (`qty=1, unitPrice=price`). `VALUATION` transactions are ignored; no `currentPrice` input exists.
* **Gaps:**
  1. **All-in Cost Basis:** Stamp duty, registration fees, brokerage, and capital improvements (renovations) increase property cost basis (`totalInvested`), whereas currently `FEE`/`TAX`/`CHARGE` are dumped into global `totalLiabilities` and never added to property basis.
  2. **No Appraisal History:** No way to log periodic circle-rate / broker market estimates (`VALUATION`).
  3. **No Co-Ownership %:** Joint ownership (e.g., 50%) is counted at 100%.
  4. **No Linked Mortgage / Home Loan:** Net Worth overstates real estate when a home loan exists (`Gross Property Value` without `- Outstanding Loan Principal`).
  5. **Rental Income & Holding Costs:** Rent (`RENTAL_INCOME`) and property tax/maintenance (`MAINTENANCE`) aren't tracked for **Net Rental Yield**.
* **Recommended Improvements:**
  * Store in `detailsJson`: `areaValue`, `areaUnit` (`SQ_FT`, `SQ_YD`, `ACRE`, `HECTARE`), `ownershipPct` (default `100`), `stampDutyAndReg`, `improvementCapex`, `linkedLoanId`, `lastValuationValue`, `lastValuationDate`.
  * **Formulas:**
    - `adjustedCostBasis = (purchasePrice + stampDutyAndReg + improvementCapex) * (ownershipPct / 100)`
    - `grossMarketValue = (latestValuation ?: adjustedCostBasis) * (ownershipPct / 100)`
    - `netPropertyEquity = grossMarketValue - (linkedLoanOutstanding * ownershipPct / 100)`
    - `netRentalYieldPct = ((annualGrossRent - annualMaintenanceAndPropertyTax) / grossMarketValue) * 100`
  * Wire `TransactionType.VALUATION` (and restored `asset_valuation` table) so logging an appraisal updates current value and creates a historical trajectory point.

### 3.7 `VEHICLE` (Depreciating Physical Assets)
* **Current Calculation:** Forced into `BUY` FIFO at original purchase price forever (`totalInvested = purchasePrice`).
* **Gaps:**
  1. **Zero Depreciation Modeling:** Keeping a ₹15,00,000 vehicle at ₹15,00,000 in Net Worth indefinitely causes progressive wealth overstatement.
  2. **Linked Auto Loan & Consumption vs Investment Separation:** Selling a 5-year-old car for ₹6,00,000 records a `-₹9,00,000` "Realized Capital Loss" inside investment P&L, distorting portfolio performance.
* **Recommended Improvements (`DepreciatingAssetStrategy`):**
  * Store in `detailsJson`: `purchasePrice`, `purchaseDate`, `depreciationMethod` (`IDV_SLAB`, `DECLINING_BALANCE`, `STRAIGHT_LINE`, `MANUAL_ONLY`), `annualDepreciationRatePct` (default e.g. `15%` or `20%` WDV), `salvageFloorPct` (default `10%`), `linkedLoanId`.
  * **Automated Valuation when no recent manual `VALUATION` exists:**
    - **Declining Balance (WDV):** $V(t) = \max\left(P_{\text{salvage}}, \; P_0 (1 - d)^t\right)$ where $t = \frac{\text{daysElapsed}}{365}$.
    - **Indian IDV Schedule (optional preset):** 5% (≤6m), 15% (6m–1y), 20% (1–2y), 30% (2–3y), 40% (3–4y), 50% (4–5y), then manual/residual curve.
  * Separate **Net Worth Category** (`Investment Assets` vs `Personal / Depreciating Assets` toggle or badge) so depreciation doesn't pollute Investment XIRR/P&L.

### 3.8 `CRYPTO` (Cryptocurrencies & Digital Tokens)
* **Current Calculation:** `STOCK` FIFO with intermediate division scale `6`.
* **Gaps:**
  1. **Precision Loss:** `FifoCostBasisCalculator` uses scale `6` for `costPerUnit` and derived `qty`. BTC uses `8` decimals (`1e-8`), ETH uses `18` decimals, and micro-cap tokens (unit price `< ₹0.000001`) truncate `costPerUnit` to `0.000000`. `CsvReportExporter.formatMoney` truncates `costPerUnit` to 2 decimals (`0.00`).
  2. **Self-Custody Wallet Transfers:** Moving BTC from exchange to cold wallet (`TRANSFER_OUT` / `TRANSFER_IN`) realizes fake gains/losses and resets lot dates.
  3. **Swaps, Staking, Airdrops, Gas Fees:** Crypto-to-crypto swaps (`BTC -> ETH`), staking yields (`STAKING_REWARD`), airdrops (`AIRDROP`), and gas fees paid in native token (which reduce token quantity!) are unsupported.
  4. **Dust Balances:** Rounding residuals like `0.00000001` keep closed tokens `ACTIVE`.
* **Recommended Improvements:**
  * Raise internal `BigDecimal` division scale to **18** (`RoundingMode.HALF_UP`) for `CRYPTO` quantities and **12–18** for `costPerUnit`; expose full-precision formatting in `CsvReportExporter` (`stripTrailingZeros()`) when `costPerUnit < 1`.
  * Treat `TRANSFER_OUT`/`TRANSFER_IN` between owned `WALLET`/`BROKER` accounts as **cost-basis-preserving lot moves**.
  * Add `STAKING_REWARD` / `AIRDROP` (lot with cost basis = `0` or FMV at receipt, configurable per tax rule), `SWAP` (paired `SELL` + `BUY` at FMV), and native-gas fee deduction (`unitFeeQty` deducted from holdings + added to cost basis / deducted from proceeds).
  * Apply configurable dust threshold (e.g., `1e-10`) to auto-close zeroed positions cleanly.

### 3.9 `GOLD` (Physical Gold, Bullion, Jewellery, Digital Gold)
* **Current Calculation:** Generic `qty × unitPrice` FIFO.
* **Gaps:**
  1. **Purity & Weight Unit Mixing:** 22K (91.6%) jewellery grams, 18K (75%) ornaments, and 24K (99.9%) coins/digital gold are summed raw as `totalQuantity` without normalizing to fine 24K grams.
  2. **Making Charges & GST Distortion:** A ₹1,00,000 jewellery purchase might contain ₹80,000 gold + ₹17,000 making charges + ₹3,000 GST. Intrinsic melt value on day 1 is ₹80,000, not ₹1,00,000; comparing spot gold price × raw grams gives misleading P&L.
* **Recommended Improvements:**
  * Store in `detailsJson`: `form` (`BULLION_24K`, `JEWELLERY`, `DIGITAL_GOLD`, `GOLD_COIN`), `purityKarat` (`24`, `22`, `18`, `14`) or `purityFraction` (`0.999`, `0.916`, `0.750`), `weightUnit` (`GRAM`, `TOLA`, `OUNCE`), `grossWeight`, `makingCharges`, `gstPaid`.
  * **Normalization & Valuation:**
    - $\text{fineGrams}_{24K} = \text{grossGrams} \times \text{purityFraction}$
    - $\text{intrinsicValue} = \text{fineGrams}_{24K} \times \text{spot24KPricePerGram}$
    - $\text{totalAcquisitionCost} = \text{metalCost} + \text{makingCharges} + \text{gstPaid}$
    - Display both **Total Paid Cost** and **Intrinsic Melt P&L** vs **Total P&L (incl. making charges)**.

### 3.10 `CASH` (Bank Balances, Savings Accounts, Liquid Cash, Foreign Currency)
* **Current Calculation:** Treated as `STOCK` FIFO (`BUY 1 unit @ balance` or `balance units @ 1`). `INTEREST` does not increase balance; `WITHDRAWAL` (`SELL`) can fail or produce fake `realizedPnL`.
* **Gaps:**
  1. Cash does not have share lots or capital gains (except FX gain/loss on foreign currency!).
  2. `INTEREST` payouts do not increment `CASH` balance.
  3. Multi-currency cash (`USD`, `EUR`, `AED`) is forced to `INR` and formatted with `₹`.
* **Recommended Improvements (`BalanceLedgerStrategy`):**
  * Store `unitPrice = 1` implicitly in native currency (`totalQuantity = currentBalance`, `averageCost = 1`, `realizedPnL = 0` for base currency).
  * Balance update rule:
    $$\text{Balance} = \sum (\text{DEPOSIT} / \text{BUY} / \text{TRANSFER\_IN} / \text{INTEREST} / \text{DIVIDEND}) - \sum (\text{WITHDRAWAL} / \text{SELL} / \text{TRANSFER\_OUT} / \text{FEE} / \text{TAX} / \text{CHARGE})$$
  * For foreign currency cash (`currency != baseCurrency`): track **FX-weighted cost basis** in base currency (`baseCurrencyBalanceCost`) and convert current value via `balance × currentFxRate` to compute **Unrealized FX Gain/Loss** and **Realized FX Gain/Loss** on currency conversion.

### 3.11 `OTHER` (Custom Assets)
* **Current Calculation:** Generic `STOCK` FIFO.
* **Recommended Improvement:** Require a `valuationMode` field inside `detailsJson` (`UNIT_FIFO`, `BALANCE_LEDGER`, `MANUAL_VALUATION`, `FIXED_INCOME`, `DEPRECIATING`) so users adding bespoke assets (e.g., Angel equity, Cooperative society deposit, Rare collectibles) inherit the right math automatically.

---

## 4. Recommendations for New Asset Classes & Liabilities

To support comprehensive personal wealth tracking (especially for Indian and global portfolios), OpenFolio should introduce the following asset and liability classes, grouped by implementation priority.

### Tier 1 — Essential Missing Classes (High Net Worth Impact)

#### 4.1 Liabilities (`LIABILITY` — Mortgages, Auto/Personal/Education Loans, Credit Cards, Margin/LAS)
* **Why Needed:** [`GetDashboardDataUseCase`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/domain/usecase/GetDashboardDataUseCase.kt#L62) already displays `Assets`, `Liabilities`, and `Net Worth = totalAssets - totalLiabilities`, but currently substitutes transaction fees/taxes (`FEE`, `TAX`, `CHARGE`) for liabilities.
* **Calculation Models:**
  1. **Amortizing Term Loan (`MORTGAGE`, `AUTO_LOAN`, `PERSONAL_LOAN`, `EDUCATION_LOAN`):**
     - Metadata: `sanctionedPrincipal`, `annualRatePct`, `tenureMonths`, `emiAmount`, `startDate`, `repaymentDay`, `linkedAssetId` (optional link to `HOUSE` or `VEHICLE`).
     - Monthly amortization recurrence for month $m$:
       $$I_m = B_{m-1} \cdot \frac{r}{12}, \quad P_m = \min(B_{m-1}, \text{EMI} - I_m + \text{Prepayment}_m), \quad B_m = B_{m-1} - P_m$$
     - `currentLiabilityValue` = current outstanding principal $B_m$ (adjusted by actual recorded `REPAYMENT` / `PREPAYMENT` transactions when present, or schedule-projected as of today).
  2. **Revolving Credit (`CREDIT_CARD`, `OVERDRAFT`, `LOAN_AGAINST_SECURITIES`):**
     - Balance ledger: $\text{Outstanding} = \sum \text{Charges/Draws} + \sum \text{Interest/Fees} - \sum \text{Payments}$.
* **Dashboard Integration:** Sum of active liability balances feeds `totalLiabilities`; `FEE`/`TAX`/`CHARGE` move to a separate `Expenses & Charges` metric.

#### 4.2 Retirement & Provident Accounts (`PPF`, `EPF`, `NPS` — or `RETIREMENT` with `subType`)
* **Why Needed:** PPF, EPF/VPF, Sukanya Samriddhi, and NPS represent the core long-term debt/retirement allocation for Indian households (and 401k/IRA globally), and none can be accurately modeled with stock FIFO.
* **Calculation Models:**
  1. **PPF / EPF / VPF / Sukanya Samriddhi (`GOVT_PROVIDENT`):**
     - **Indian Monthly Minimum-Balance Rule (Critical domain rule):** Interest for each calendar month is calculated on the **lowest balance between the close of the 5th day and the end of that month**:
       $$I_{\text{month}} = \text{MinBalance}_{[5..\text{end}]} \times \frac{r_{\text{annual}}}{12}$$
     - Monthly accrued interest sums across the fiscal year (Apr 1 – Mar 31) and **compounds/capitalizes annually on March 31** (plus explicit `INTEREST` credit override from EPFO/bank passbook imports).
     - Track `employeeContribution` vs `employerContribution` vs `accruedInterest` (to support EPF ₹2.5L/yr taxable interest threshold tracking).
  2. **NPS / 401(k) / IRA (`UNITIZED_RETIREMENT`):**
     - Multi-tier / multi-scheme unitized holdings (e.g., Tier I E/C/G/A allocations) using unitized NAV lots like `MUTUAL_FUND`, with `CONTRIBUTION` (employee + employer), `REBALANCE`/`SWITCH`, and `VESTING`/`LOCK_IN` metadata.

#### 4.3 Recurring Deposits (`RD`)
* **Why Needed:** Monthly fixed installments differ mathematically from lump-sum `FD`s.
* **Calculation Model:**
  - Each monthly installment $P_k$ deposited on date $d_k$ accrues compound interest until $\text{asOf} = \min(\text{today}, \text{maturityDate})$:
    $$V(\text{asOf}) = \sum_{k=1}^{m} P_k \left(1 + \frac{r}{n}\right)^{n \cdot t_k}, \quad t_k = \frac{\text{daysBetween}(d_k, \text{asOf})}{365}$$
  - Supports skipped/delayed installments accurately because actual `BUY`/`DEPOSIT` transaction dates $d_k$ are summed individually rather than relying on an idealized formula alone.

### Tier 2 — Common Investment Extensions

#### 4.4 `REIT_INVIT` (REITs & InvITs)
* **Calculation Differences from `STOCK`:** Exchange-traded unit lots like `STOCK`, **except** quarterly distributions split into `DIVIDEND`, `INTEREST`, and **`AMORTIZATION_OF_DEBT` (Return of Capital)**.
* **Math Rule:** Return of Capital **reduces the cost basis of open lots** (`lot.costPerUnit -= rocPerUnit`, floored at 0 with excess treated as capital gain) instead of inflating dividend income!

#### 4.5 `INSURANCE` (ULIPs & Endowment / Money-Back Policies)
* **Calculation Models:**
  1. **ULIP:** Unitized NAV tracking like `MUTUAL_FUND`, PLUS periodic **Unit Cancellation Charges** (`UNIT_DEDUCTION` transaction type: reduces `lot.remainingQuantity` FIFO without generating sale proceeds or realized P&L — effectively increasing effective cost per remaining unit).
  2. **Traditional Endowment / Whole Life:** Tracks cumulative premiums paid (`BUY`/`CONTRIBUTION`), declared vested bonuses, and user-entered Surrender Value / Projected Maturity Value, computing **XIRR** so users see real post-charge annualized yield.

#### 4.6 `ESOP_RSU` & `UNLISTED_EQUITY` (Employer Stock Grants & Startup Equity)
* **Calculation Model:**
  - Lifecycle: `GRANTED` (unvested, ₹0 Net Worth value, tracked in `detailsJson` schedule) → `VESTED` (creates lot at FMV on vest date = tax cost basis after perquisite tax) → `EXERCISED` (for ESOPs, cost basis = `exercisePrice + perquisiteFMVDelta` depending on jurisdiction; preserves vest/exercise date for LTCG).
  - Supports multi-currency (`USD` vest converted to `INR` via `fxRate` on vest date) and `illiquidityDiscountPct` or latest funding round valuation (`VALUATION`).

### Tier 3 — Specialized Instruments

#### 4.7 `COMMODITY` (Silver, Platinum, Precious Metals)
* Unified with `GOLD` under a shared `PreciousMetalStrategy` (`weightUnit`, `purityFraction`, `makingCharges`, `gstPaid`, `spotPrice`).

#### 4.8 `P2P_LENDING` / `INVOICE_DISCOUNTING`
* Tracks Principal lent, periodic repayments split into `PRINCIPAL_RETURN` (reduces open principal cost basis) and `INTEREST` (income), plus `DEFAULT_WRITEOFF` (realized loss & asset closure).

#### 4.9 `DERIVATIVES` (Futures & Options — Segregated P&L Bucket)
* Requires `contractMultiplier` (`lotSize`), `expiryDate`, `strikePrice`, `optionType` (`CE`/`PE`/`FUT`), and support for **short-first positions** (`SELL` before `BUY`). Keep segregated from long-term asset holdings unless open MTM margin/value exists.

---

## 5. Implementation Suggestions & Target Architecture

### 5.1 Strategy Pattern Engine (`ValuationEngine`)

Instead of calling `FifoCostBasisCalculator.calculate(...)` directly inside repositories, introduce a domain calculation router:

```kotlin
sealed interface AssetValuationResult {
    val assetId: String
    val totalQuantity: BigDecimal
    val totalInvested: BigDecimal       // Remaining cost basis of active holding
    val averageCost: BigDecimal
    val currentValue: BigDecimal        // Market, accrued, appraised, depreciated, or ledger balance
    val unrealizedPnL: BigDecimal       // currentValue - totalInvested
    val realizedPnL: BigDecimal         // True realized capital P&L (excluding transfers & uncosted proceeds)
    val totalIncome: BigDecimal         // Dividends + realized/paid interest + rent
    val totalCharges: BigDecimal        // Standalone fees, taxes, maintenance
    val status: AssetStatus
    val lots: List<LotEntity>
    val hasUnknownCostBasis: Boolean
    val unmatchedSellQuantity: BigDecimal
    val warnings: List<String>
}

interface AssetCalculationStrategy {
    fun calculate(
        asset: AssetEntity,
        transactions: List<TransactionEntity>,
        valuations: List<AssetValuationEntity>,
        asOfDate: LocalDate = LocalDate.now(),
        fxRateToBase: BigDecimal = BigDecimal.ONE,
    ): AssetValuationResult
}
```

**Strategy Mapping by `AssetClass`:**

| Strategy | Assigned Asset Classes | Core Valuation Source (`currentValue`) |
| :--- | :--- | :--- |
| `LotBasedMarketStrategy` | `STOCK`, `MUTUAL_FUND`, `SGB`, `CRYPTO`, `REIT_INVIT`, `ESOP_RSU`, `ULIP` | `latestValuationPrice ?: currentPrice` × `totalQuantity` (fallback `totalInvested`) |
| `FixedIncomeAccrualStrategy` | `FD`, `RD`, `BOND`, `PPF`, `EPF` | `principal + compoundedAccruedInterest(asOfDate) - tds` (or market quote for traded `BOND`) |
| `BalanceLedgerStrategy` | `CASH`, `CREDIT_CARD` | Running ledger balance × `fxRateToBase` |
| `AppraisalAndMetalStrategy` | `HOUSE`, `LAND`, `GOLD`, `COMMODITY`, `UNLISTED_EQUITY` | `(latestValuation ?: (fineWeight * spotPrice) ?: adjustedCostBasis) * ownershipPct` |
| `DepreciatingAssetStrategy` | `VEHICLE` | `latestValuation ?: max(salvageValue, purchasePrice * (1 - rate)^years)` |
| `LiabilityAmortizationStrategy` | `LOAN`, `MORTGAGE` | Remaining amortized principal as of `asOfDate` (subtracted from Net Worth) |

### 5.2 Fixes to Portfolio Math & Formulas

#### A. Fix `FifoCostBasisCalculator` (and `LotBasedMarketStrategy`)
1. **Precision:** Use `MathContext(18, RoundingMode.HALF_UP)` / scale `12` (`18` for `CRYPTO`) for `costPerUnit` and split adjustments; round only at display or final 2-decimal currency aggregation (`totalInvested`, `realizedPnL`).
2. **Account-Safe Transfers:** Add `isSelfTransfer: Boolean` (or `relatedTransferId` / `accountId` check). A self-transfer `TRANSFER_OUT` moves open FIFO lots (preserving `acquiredDate` and `costPerUnit`) without adding to `realizedPnL`.
3. **Unmatched Sells:** When `remainingToSell > 0`, compute `matchedProceeds = proceeds * (matchedQty / sellQty)` for `realizedPnL`, and surface `unmatchedProceeds` separately with `hasUnknownCostBasis = true` so missing buy statements never fabricate fake profits.
4. **Reinvestment & Corporate Actions:**
   - Add `TransactionType.REINVESTMENT` (for MF `IDCW_REINVESTMENT` and stock DRIP), `RETURN_OF_CAPITAL` (REITs), and `UNIT_DEDUCTION` (ULIP charges).
   - Implement `MERGER` / `DEMERGER` cost-basis reallocation and reverse splits (`splitRatio < 1` updating both `remainingQuantity` and `originalQuantity`).
   - Deduct standalone asset `FEE`/`TAX`/`CHARGE` into `totalCharges` (displayed alongside `realizedPnL` and `totalIncome` for **Net Total Return**).

#### B. Fix `GetDashboardDataUseCase` & `TransactionDao`
1. **Separate Net Worth from Cumulative Historical Realized P&L:**
   ```text
   totalAssets      = sum over ACTIVE (non-liability) assets of asset.currentValueInBaseCurrency
   totalLiabilities = sum over ACTIVE liabilities of liability.outstandingPrincipalInBaseCurrency
   netWorth         = totalAssets - totalLiabilities
   totalCharges     = sum of standalone FEE / TAX / CHARGE (reported as Expenses, NOT Liabilities)
   ```
   > **Note on Cash Continuity:** When a user sells an asset and has not yet imported their bank account statement, optionally show an **"Unreconciled Sale Proceeds / Realized Gain"** informational pill or prompt them to link/credit a `CASH` account, rather than silently double-counting `realizedPnL` on top of reinvested holdings.
2. **Fix Allocation Breakdown:** Compute allocation weights directly from each active asset's current `currentValueInBaseCurrency` grouped by `assetClass`, keep top 5 segments (merging smaller classes into `"Other"`), and apply **Largest-Remainder (Hamilton) Rounding** so segment percentages always sum to exactly `100%`.
3. **Fix Trajectory Calculation ([`TrajectoryCalculator.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/home/TrajectoryCalculator.kt)):**
   - Replace the signed-gross-delta query (`getDailyDeltaEntriesFlow`) with a **Daily Portfolio Valuation Snapshots** builder:
     - Replay lots & balances chronologically per day (or at the 20 chart sample dates):
       `PortfolioValue(d) = Sum_assets(CostBasisOrInterpolatedValuation(d)) + AccruedInterest(d) - Depreciation(d) - Liabilities(d)`
     - At `d = today`, `PortfolioValue(today)` **must equal** `DashboardData.netWorth`.
     - Compute `changePercent` from `(V(today) - V(periodStart))` or **Money-Weighted Return / XIRR** for the selected period rather than raw capital-inflow growth (with a toggle between *Portfolio Value* and *Net Gain*).

#### C. Add Portfolio Return & Tax Engine (`ReturnAnalyticsCalculator`)
1. **XIRR (Extended Internal Rate of Return):**
   - Cashflows: `BUY`/`TRANSFER_IN`/`CONTRIBUTION`/`FEE`/`TAX` as negative (`-netAmount`) on `tradeDate`; `SELL`/`DIVIDEND`/`INTEREST`/`RENT` as positive (`+netAmount`) on `tradeDate`; and `currentValue` as positive (`+currentValue`) on `LocalDate.now()`.
   - Solve $\sum_{i} \frac{CF_i}{(1 + r)^{(d_i - d_0)/365}} = 0$ using Newton-Raphson with bounded Brent/bisection fallback (`[-0.9999, 100.0]`), returning `null` if cashflows lack both positive and negative signs or span `< 1` day.
2. **CAGR:** For single-purchase / fixed-horizon assets (`FD`, `BOND`, `SGB`, `HOUSE`):
   $$\text{CAGR} = \left(\frac{V_{\text{end}}}{V_{\text{start}}}\right)^{365 / \text{days}} - 1$$
3. **STCG / LTCG Tax Classification:** Tag each consumed lot slice during FIFO simulation with `(holdingDays = ChronoUnit.DAYS.between(lot.acquiredDate, sell.tradeDate))` and classify against `AssetClass`-specific thresholds (`STOCK`/`EQUITY_MF`: 365d; `GOLD`/`HOUSE`/`LAND`: 730d; `CRYPTO`: flat VDA bucket; `SGB`: exempt if `MATURED`).

### 5.3 Multi-Currency & FX Support
1. Populate `currency` (ISO-4217), `fxRate`, and `baseCurrencyAmount` on `TransactionEntity` and `AssetEntity` during manual entry, CSV mapping, and AI extraction.
2. Add `baseCurrency` preference in `SettingsRepository` (default `"INR"`).
3. Add a local `fx_rate` Room table (`pair`, `date`, `rate`, `source`) so users can enter or import historical & current exchange rates.
4. Update [`MoneyText.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/ui/components/MoneyText.kt) to format by `currencyCode` (`INR` → Indian grouping `₹ 1,00,000.00`; `USD`/`EUR`/`GBP` → international grouping `$100,000.00`), keeping tabular figures (`tnum`).

### 5.4 Room Schema Evolution (`OpenFolioDatabase` Version 2 → 3)

Keep all migrations strictly non-destructive in [`OpenFolioDatabase.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/local/OpenFolioDatabase.kt#L64-L67) with exported Room schema JSONs and `OpenFolioDatabaseMigrationTest` coverage:

1. **Restore/Enhance `asset_valuation` table:**
   - `id`, `assetId` (FK CASCADE), `valuationDate` (`LocalDate`), `unitPrice` (`BigDecimal?`), `totalValue` (`BigDecimal`), `currency`, `source` (`MANUAL`, `STATEMENT`, `DEPRECIATION_MODEL`, `API`), `notes`, `createdAt`.
   - Updating an asset's valuation inserts an `asset_valuation` row **and** updates cached `AssetEntity.currentPrice` (or `currentValue` cache).
2. **Add `liability` table (or `isLiability` + `LiabilityEntity`):**
   - `id`, `name`, `liabilityType` (`MORTGAGE`, `AUTO_LOAN`, `PERSONAL_LOAN`, `EDUCATION_LOAN`, `CREDIT_CARD`, `MARGIN`, `OTHER`), `linkedAssetId` (nullable FK SET_NULL to `asset`), `principalAmount`, `outstandingPrincipal`, `interestRatePct`, `compoundingFrequency`, `tenureMonths`, `emiAmount`, `startDate`, `currency`, `status`.
3. **Add `fx_rate` table:**
   - `id`, `fromCurrency`, `toCurrency`, `rateDate`, `rate` (`BigDecimal`), `source`.
4. **Extend `asset` & `lot` columns:**
   - `asset`: add `currentValue` (`BigDecimal?` — for non-unitized assets like `FD`, `HOUSE`, `CASH` where `qty × price` is awkward) and `lastValuationDate` (`Long?`), `accruedIncome` (`BigDecimal`), `totalCharges` (`BigDecimal`).
   - `lot`: add `accountId` (`String`), `lockedUntilDate` (`LocalDate?`), `originalAcquiredDate` (`LocalDate` — preserved across broker transfers).
5. **Typed `detailsJson` contracts (using existing `org.json:json`):**
   - Author Kotlin helper serializers/parsers (e.g., `AssetDetailsCodec`) per `AssetClass` so `FD`, `RD`, `BOND`, `SGB`, `HOUSE`, `LAND`, `VEHICLE`, `GOLD`, `MUTUAL_FUND`, `PPF/EPF` store validated metadata cleanly without adding Gson/Moshi/Kotlinx-Serialization dependencies.

### 5.5 Class-Aware UI, AI Prompt & Validation Updates
* **Dynamic `ManualEntryBottomSheet` ([`ManualTransactionDialog.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/ui/components/ManualTransactionDialog.kt)):**
  - Switch fields dynamically based on `selectedClass`:
    - `FD`/`RD`/`BOND`: Principal, Interest Rate %, Tenure / Maturity Date, Compounding, Payout Type.
    - `HOUSE`/`LAND`: Purchase Value, Stamp Duty/Reg, Area + Unit, Ownership %, Current Market Estimate.
    - `VEHICLE`: Purchase Price, Purchase Date, Depreciation Preset/Rate.
    - `GOLD`: Weight, Unit (`g`/`oz`/`tola`), Purity (`24K`/`22K`/`18K`), Making Charges + GST.
    - `CASH`: Deposit / Withdrawal / Interest Credit / Balance Reconciliation.
  - Add **"Update Valuation"** CTA on [`AssetDetailScreen.kt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/AssetDetailScreen.kt#L663-L723) replacing the static `"Live price soon"` placeholder with an actionable price/appraisal editor + calculated XIRR/Yield card.
* **Fix Review & Mapping Validation:**
  - Update [`ReviewViewModel.SUPPORTED_TRANSACTION_TYPES`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/review/ReviewViewModel.kt#L787) and [`ReviewScreen.ManualDraftForm`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/feature/screens/ReviewScreen.kt#L1516) to support all `TransactionType` entries and waive `quantity > 0` for cash/valuation/interest/dividend/fee entries.
  - Make `hasMathMismatch` class-aware (e.g., skip `qty * price == netAmount` on `FD`, `CASH`, `HOUSE`, `LAND`, `VEHICLE`, and allow making-charge/stamp-duty variance metadata on `GOLD` and `MUTUAL_FUND`).
  - Expand [`GeminiAiProvider.buildSystemPrompt`](file:///c:/Users/KESHAV/Desktop/Work/openfolio/app/src/main/java/com/openfolio/core/data/remote/ai/GeminiAiProvider.kt#L694-L735) to extract `fees`, `taxes`, `currency`, `fxRate`, `VALUATION`, `MERGER`, `REINVESTMENT`, and class-specific hints (`interestRate`, `maturityDate`, `purity`) into drafts.

---

## 6. Phased Implementation Plan & Required Test Matrix

| Phase | Scope | Key Files Touched | Mandatory Unit Tests (`AGENTS.md`) |
| :--- | :--- | :--- | :--- |
| **Phase A: Core Math Bug Fixes** | Fix `TRANSFER_OUT` P&L, unmatched-sell gain inflation, `IDCW_REINVESTMENT`, `CRYPTO` scale 18, `GetDashboardDataUseCase` Net Worth / Allocation / `TrajectoryCalculator` consistency, `ReviewViewModel`/`ManualDraftForm` type validation. | `FifoCostBasisCalculator.kt`, `Enums.kt`, `GetDashboardDataUseCase.kt`, `TransactionDao.kt`, `TrajectoryCalculator.kt`, `ReviewViewModel.kt`, `ReviewScreen.kt`, `CsvReportExporter.kt` | `FifoCostBasisCalculatorTest`, `GetDashboardDataUseCaseTest`, `TrajectoryCalculatorTest`, `ReviewViewModelTest` (transfer preservation, partial-cost sell, 1e-8 crypto precision, allocation sum = 100%, trajectory end == netWorth). |
| **Phase B: Strategy Engine & Schema v3** | Implement `ValuationEngine` strategies (`LotBased`, `FixedIncomeAccrual`, `BalanceLedger`, `AppraisalAndMetal`, `Depreciating`), DB Migration 2→3 (`asset_valuation`, `fx_rate`, `liability`, extended `asset`/`lot` columns), `AssetDetailsCodec`, multi-currency `MoneyText`. | `OpenFolioDatabase.kt`, `AssetEntity.kt`, `LotEntity.kt`, `AssetRepositoryImpl.kt`, `MoneyText.kt`, new `core/domain/calculator/*` classes | `OpenFolioDatabaseMigrationTest` (v2→v3), strategy tests for FD compounding/maturity, RD installments, Vehicle WDV/IDV depreciation, Gold 22K→24K & making charges, Cash balance+FX, MoneyText multi-currency formatting. |
| **Phase C: Class-Aware UI & AI Extraction** | Dynamic `ManualEntryBottomSheet` per class, `"Update Valuation"` flow in `AssetDetailScreen`, `SellAssetDialog` FIFO preview + ELSS lock-in guard, full class filters in `ActivityScreen` & `AssetTypeSelectionBottomSheet`, enhanced `GeminiAiProvider` prompt & class-aware `hasMathMismatch`. | `ManualTransactionDialog.kt`, `AssetDetailScreen.kt`, `AssetDetailViewModel.kt`, `SellAssetDialog.kt`, `ActivityScreen.kt`, `AssetTypeSelectionBottomSheet.kt`, `GeminiAiProvider.kt`, `DocumentRepositoryImpl.kt` | `AssetDetailViewModelTest`, `AssetsViewModelTest`, `GeminiAiProviderTest`, `DocumentRepositoryImplTest` (class-specific extraction & valuation updates). |
| **Phase D: Return Analytics, Liabilities & New Classes** | Add `XIRR`/`CAGR` calculator, STCG/LTCG tax-lot breakdown, `LIABILITY` (Loans/Mortgages/Credit Cards) linked to Net Worth & property equity, `PPF`/`EPF`/`NPS`, `REIT_INVIT` (Return of Capital), `INSURANCE` (`ULIP`/`ENDOWMENT`), `ESOP_RSU`. | `ReturnAnalyticsCalculator.kt`, `TaxLotCalculator.kt`, `Enums.kt`, `LiabilityEntity.kt`, `HomeViewModel.kt`, `CsvReportExporter.kt` | `XirrCalculatorTest` (SIP, irregular cashflows, zero/negative returns), `LoanAmortizationTest`, `PpfEpfInterestTest` (5th-of-month rule + Mar 31 compounding), `ReitReturnOfCapitalTest`, `TaxLotClassifierTest`. |
