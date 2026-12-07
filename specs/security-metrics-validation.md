# Spec: Security Metrics Validation, Merge & Import Rules

## Scope
Validating incoming `SecurityMetrics` from automated `mfmarketdata` imports (`securitymetricsupdated`) and manual UI edits (`validateSecurityMetricsRequest`), applying date and currency rules, calculating derived metrics, and emitting `securityMetricsApproved`.

> **Service Boundary:** `mfmarketdata` performs raw data extraction (see `../mfmarketdata/specs/security-metrics-import.md`). `mfsecuritymetrics` owns all comparison against persisted `SecurityMetrics` in `securitymetrics-db`.

## Contracts
- **Inbound (RabbitMQ):**
  - `validateImportedSecurityMetricsRequestProcessor-in-0` ← `securitymetricsupdated` → calls `SecurityMetricsService.validateSecurityMetrics(metrics, true)`
  - `validateSecurityMetricsRequestProcessor-in-0` ← `validateSecurityMetricsRequest` (manual UI save) → calls `SecurityMetricsService.validateSecurityMetrics(metrics)` (`isImport = false`)
  - `saveSecurityMetricsProcessor-in-0` ← `securityMetricsApproved` → persists `SecurityMetricsEntity` in MongoDB
- **Outbound (RabbitMQ):**
  - `securityMetricsApproved-out-0` → `securityMetricsApproved` (`Event(CREATE, businesskey, SecurityMetrics)`)

## Requirements

### REQ-VAL-01: Instrument & Required Fields Validation
- **Given** any incoming `SecurityMetrics` (imported or manual)
- **When** validated
- **Then** the instrument must exist in `instruments` and have `InstrumentType.EQUITY` (otherwise `UNKNOWN_INSTRUMENT_EXCEPTION` / `WRONG_INSTRUMENTTYPE_EXCEPTION`), `fiscalEndDate` must be non-null, and `currencyKey` must be non-null and non-empty (otherwise `ILLEGAL_ARGUMENTS`).

### REQ-VAL-02: Imported Metrics — Skip Equal or Older Report
- **Given** an existing `SecurityMetrics` in `securitymetrics-db` with `existing.fiscalEndDate`
- **When** an **imported** `SecurityMetrics` arrives with `new.fiscalEndDate <= existing.fiscalEndDate` (equal or older)
- **Then** the import is **skipped**: no database update occurs and **no** `securityMetricsApproved` event is emitted.

### REQ-VAL-03: Imported Metrics — Newer Report (Same or Different Currency)
- **Given** an existing `SecurityMetrics` in `securitymetrics-db`
- **When** an **imported** `SecurityMetrics` arrives with `new.fiscalEndDate > existing.fiscalEndDate` (whether `currencyKey` matches or differs)
- **Then** it behaves identically to a manual newer-date update: old period-specific financial fields are cleared via `initSecurityMetrics(existingMetrics)`, manual/static config fields (`comment`, scores, growth assumptions, overrides, `defaultPortfolio`) are preserved, `fiscalEndDate` and `currencyKey` are updated to the new report's values, non-null values from the new report are applied, derived metrics are recalculated, and `securityMetricsApproved` is emitted.

### REQ-VAL-04: Imported Metrics — First-Time Instrument
- **Given** no existing `SecurityMetrics` in `securitymetrics-db` for an `EQUITY`
- **When** a valid imported `SecurityMetrics` arrives
- **Then** it is accepted as a fresh dataset, derived metrics are calculated, and `securityMetricsApproved` is emitted.

### REQ-VAL-05: Manual UI Save (`validateSecurityMetrics`)
- **Given** a manual UI save via `validateSecurityMetricsRequest`
- **When** `new.fiscalEndDate < existing.fiscalEndDate`
- **Then** validation fails with `MFMsgKey.ILLEGAL_ARGUMENTS`.
- **When** `new.fiscalEndDate == existing.fiscalEndDate`
- **Then** equal dates are allowed and non-null fields are merged onto the existing record.
- **When** `new.fiscalEndDate > existing.fiscalEndDate`
- **Then** old period financial fields are reset via `initSecurityMetrics(existingMetrics)` (preserving manual/static config fields), `fiscalEndDate` and `currencyKey` are updated, and new values are applied.

### REQ-VAL-06: Historical Maps & `lastManualReviewTs`
- **Given** `historicalFreeCashflow`, `historicalRevenue`, and `historicalNetIncome`
- **When** an **imported** `SecurityMetrics` has a newer `fiscalEndDate` and the **same currency**
- **Then** existing historical years are preserved and merged with the new report's years (`putAll`).
- **When** an **imported** `SecurityMetrics` has a **different currency**
- **Then** old historical years are discarded and replaced with only the new report's historical maps.
- **When** a **manual UI save** provides historical maps (non-null, including empty maps)
- **Then** the stored historical maps are **replaced** with the exact content of the new maps so users can delete years from history.
- **Given** `lastManualReviewTs`
- **When** an update arrives with `lastManualReviewTs == null` (e.g., automated import)
- **Then** any existing `lastManualReviewTs` is preserved (only overwritten when non-null).

### REQ-VAL-07: `netIncome` & `eps` Derivation Order
- **Given** `sharesOutstanding != null && sharesOutstanding != 0.0` during `calcSecurityMetrics`
- **When** `netIncome` is provided without `eps` (e.g., automated import from `mfmarketdata`)
- **Then** `eps` is calculated as `netIncome / sharesOutstanding` before downstream ratio calculations (`pe`, `evPerEarnings`, `lynchScore`, `roa`, `roe`).
- **When** `eps` is provided without `netIncome` (e.g., manual UI edit in `mffrontend`)
- **Then** `netIncome` is calculated as `eps * sharesOutstanding` before downstream ratio calculations (`roa`, `roe`).
- **When** `sharesOutstanding` is `null` or `0.0`
- **Then** no division by zero occurs (`eps` remains `null` and `pe` is skipped).

## Verification
- `SecurityMetricsServiceTest`:
  - `validateImportedSecurityMetrics_equalFiscalEndDate_isSkipped` (`REQ-VAL-02`)
  - `validateImportedSecurityMetrics_olderFiscalEndDate_isSkipped` (`REQ-VAL-02`)
  - `validateImportedSecurityMetrics_newerDateSameCurrency_resetsFinancialsAndPreservesStaticFields` (`REQ-VAL-03`, `REQ-VAL-06`)
  - `validateImportedSecurityMetrics_newerDateDifferentCurrency_resetsFinancialsAndPreservesStaticFields` (`REQ-VAL-03`, `REQ-VAL-06`)
  - `validateImportedSecurityMetrics_noExistingRecord_createsFresh` (`REQ-VAL-04`)
  - `validateSecurityMetrics_manualSave_replacesHistoricalMapsToAllowDeletingYears` (`REQ-VAL-05`, `REQ-VAL-06`)
  - `validateImportedSecurityMetrics_withNetIncomeAndShares_calculatesEpsAndDownstreamRatios` (`REQ-VAL-07`)
  - `validateSecurityMetrics_manualEpsUpdate_recalculatesNetIncome` (`REQ-VAL-07`)
  - `validateImportedSecurityMetrics_zeroSharesOutstanding_doesNotDivideByZero` (`REQ-VAL-07`)
  - `convertCurrencyToEur`, `testConvertCurrency_EURToUSD_returnsConvertedValue` (currency conversion)
  - `testRecalcSecurityMetrics_*` (avg FCF, FCF growth, intrinsic value)
