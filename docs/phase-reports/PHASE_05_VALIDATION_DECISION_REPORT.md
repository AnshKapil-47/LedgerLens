# LedgerLens — Phase 5 Financial Validation, Duplicate Detection & Decision Engine Report

> **Date:** 2026-11-29
> **Status:** Backend and frontend complete and verified (41/41 backend tests on PostgreSQL 16, `BUILD SUCCESS`; `npm run build` succeeds). The Validation card was not exercised end-to-end in a browser with real extracted data (no Tesseract or AI key locally).

---

## 1. IMPLEMENTATION SUMMARY

- New package `com.ledgerlens.validation` with independent, deterministic Java rules and a central `InvoiceDecisionEngine`.
- `POST/GET /api/v1/invoices/{invoiceId}/validation`.
- 14 checks persisted in the existing `validation_checks` table (update-or-insert per run + code), decision written to `invoices.decision_status`, one `AuditEvent` per evaluation, all in one transaction.
- Externalized tolerances (`app.validation.*`).
- Invoice Details page: new "Financial Validation & Decision" card replacing the two Phase 5 placeholder cards.
- No database migration was needed. No new dependencies.

## 2. EXISTING ARCHITECTURE INSPECTED

- Enums read before coding: `VendorStatus` {ACTIVE, INACTIVE, BLOCKED, PENDING}, `PurchaseOrderStatus` {DRAFT, ISSUED, PARTIALLY_INVOICED, FULLY_INVOICED, CLOSED, CANCELLED}, `ValidationResult` {PASSED, FAILED, WARNING, SKIPPED}, `ValidationSeverity` {INFO, WARNING, ERROR, CRITICAL}, `InvoiceDecisionStatus` {PENDING, APPROVED, PENDING_REVIEW, REJECTED}, `ExtractionFieldStatus` {EXTRACTED, MISSING, UNCERTAIN, INVALID}.
- `validation_checks` already has `UNIQUE (processing_run_id, check_code)` (V4) — used for the upsert, no schema change.
- `tax_rate` columns are percentages (0–100) per V1/V2 constraints.
- `InvoicePoMatch.matchedAmount` is the whole invoice total (Phase 4); `InvoiceItemPoItemMatch` carries per-line `matched_quantity`/`matched_amount`.
- Audit trigger (V7) makes `audit_events` append-only; Phase 5 only inserts.
- Phase 4 match statuses are only read.

## 3. DUPLICATE DETECTION RULES (`DuplicateInvoiceDetector`)

| Check | Condition | Result |
|---|---|---|
| `DUPLICATE_FILE` | Same SHA-256 as an earlier invoice | FAILED / CRITICAL → REJECTED |
| `DUPLICATE_INVOICE_NUMBER` | Same resolved vendor + normalized number + currency + total (`compareTo`) | FAILED / CRITICAL → REJECTED |
| `DUPLICATE_INVOICE_NUMBER` | Same vendor + number, different total or currency | FAILED / ERROR → PENDING_REVIEW |
| `DUPLICATE_INVOICE_NUMBER` | Vendor unresolved or number missing | SKIPPED / ERROR (no false positive; blocks approval) |

- Only **earlier invoices (lower id)** are compared. This excludes the current invoice and makes the outcome order-independent: re-evaluating the original never flags it as a duplicate of a later copy. Documented design choice, not in the spec.
- Matching invoice IDs are stored in `evidence.duplicateInvoiceIds`. Nothing is deleted or modified; no unique DB constraints added.

## 4. VENDOR AND PO VALIDATION RULES (`VendorAndPurchaseOrderValidator`)

| Check | Rule |
|---|---|
| `VENDOR_STATUS` | ACTIVE → PASSED; **BLOCKED → FAILED/CRITICAL (REJECTED)**; INACTIVE/PENDING → FAILED/ERROR (review); unresolved/ambiguous → SKIPPED/ERROR (review) |
| `PO_MATCH` | At least one non-REJECTED match; every matched PO belongs to the invoice vendor; number of matched POs ≥ number of PO references on the invoice. Otherwise review |
| `PO_STATUS` | ISSUED / PARTIALLY_INVOICED pass; **CANCELLED → FAILED/CRITICAL (REJECTED)**; DRAFT, FULLY_INVOICED, CLOSED → FAILED/ERROR (review) |
| `CRITICAL_FIELDS` | vendor name, invoice number, currency, subtotal, tax, total must be present and, where an extraction field exists, `EXTRACTED` (UNCERTAIN/INVALID/MISSING → review) |

Policy: only blocked vendors, cancelled POs and confirmed duplicates are hard rejections. Everything unknown, inactive or ambiguous goes to human review.

## 5. FINANCIAL CALCULATION RULES

All `BigDecimal`, HALF_UP rounding at `monetary-scale`, comparison `|expected − actual| ≤ tolerance`.

| Check | Rule |
|---|---|
| `NEGATIVE_VALUES` | Any negative header or line amount/quantity → FAILED/ERROR |
| `INVOICE_TOTAL` | `subtotal + tax + shipping − discount` vs total. Missing subtotal/tax/total → SKIPPED/ERROR (never inferred). Missing shipping/discount counts as 0 (optional charges) |
| `LINE_SUBTOTAL_SUM` | Invoice subtotal vs sum of line subtotals (only if every line has one; else SKIPPED/INFO) |
| `LINE_QTY_PRICE` | quantity × unit price vs line subtotal, per line where all values exist |
| `LINE_ITEM_TOTAL` | line subtotal + line tax vs line total, per line where all values exist |
| `TAX_CALCULATION` | Invoice tax vs sum of line tax (if all lines have tax); line subtotal × rate/100 vs line tax. Missing invoice tax → SKIPPED/ERROR; no line tax data → SKIPPED/INFO |

## 6. TOLERANCE CONFIGURATION

`application.yml` / env vars (also in `backend/.env.example`), bound by `ValidationProperties`:

| Property | Env var | Default | Effect |
|---|---|---|---|
| `app.validation.amount-tolerance` | `VALIDATION_AMOUNT_TOLERANCE` | 0.01 | Invoice total, line subtotal/total, qty×price. Outside → FAILED → PENDING_REVIEW |
| `app.validation.po-amount-tolerance` | `VALIDATION_PO_AMOUNT_TOLERANCE` | 0.01 | Slack when comparing allocation to remaining PO amount |
| `app.validation.tax-tolerance` | `VALIDATION_TAX_TOLERANCE` | 0.02 | Tax sum and line rate × subtotal comparisons |
| `app.validation.monetary-scale` | `VALIDATION_MONETARY_SCALE` | 2 | Decimal places for computed expected values |

No threshold is hardcoded in validator logic.

## 7. CUMULATIVE PO AMOUNT AND QUANTITY VALIDATION (`PurchaseOrderFinancialValidator`)

- **Amount (`PO_REMAINING_AMOUNT`)**: remaining = original PO total − consumption by **other invoices whose decision is APPROVED** and whose match to the PO is not REJECTED. Current allocation = invoice total for a single PO. Mismatched invoice/PO currency fails.
- Prior consumption: header `matched_amount` when that invoice matched one PO; otherwise the sum of its persisted line `matched_amount` for that PO.
- **Multi-PO invoices** need a reliable allocation: every line must have a line total and exactly one non-rejected line match. Otherwise the check is SKIPPED/ERROR → review (the whole amount is never assumed to belong to one PO).
- **Quantity (`PO_REMAINING_QUANTITY`)**: per PO line, prior approved matched quantities + current matched quantity must be ≤ PO line quantity. An invoice line with no line match, or no matched quantity, fails (cannot be verified). Invoice with no lines → SKIPPED/INFO.
- Rejected, pending and review invoices never consume a PO. PO amounts/quantities/status are never modified.

## 8. DECISION PRECEDENCE (`InvoiceDecisionEngine`)

1. **REJECTED** — any check FAILED with CRITICAL severity (confirmed duplicate file/number, blocked vendor, cancelled PO). Successful checks cannot override it.
2. **PENDING_REVIEW** — otherwise, any FAILED check, any SKIPPED check with ERROR/CRITICAL severity, or any mandatory check not PASSED.
3. **APPROVED** — every mandatory check PASSED: `DUPLICATE_FILE`, `DUPLICATE_INVOICE_NUMBER`, `VENDOR_STATUS`, `PO_MATCH`, `PO_STATUS`, `CRITICAL_FIELDS`, `INVOICE_TOTAL`, `PO_REMAINING_AMOUNT`, and nothing else blocks (non-mandatory checks may be PASSED or SKIPPED/INFO).

APPROVED means only that automated checks passed; no payment is initiated. Decisions are pure functions of the check outcomes.

## 9. VALIDATION PERSISTENCE

- Checks attach to the invoice's latest processing run; rows are updated in place by `(processing_run_id, check_code)`. All 14 codes are emitted on every evaluation, so no stale rows remain.
- `invoices.decision_status` updated; `VALIDATION_DECISION_EVALUATED` audit event stores decision, reasons, run id, counts and failed codes. The GET API reads the latest event for `evaluatedAt` and reasons.
- `@Transactional` on the service: any unexpected error rolls back checks, decision and audit event together.
- Preconditions (409): processing run and COMPLETED/PARTIAL extraction exist (`EXTRACTION_REQUIRED`, `EXTRACTION_NOT_READY`); PO matching has been executed (`MATCHING_REQUIRED`). Unknown invoice → 404; GET before any evaluation → 404 `VALIDATION_NOT_FOUND`.

## 10. APIS IMPLEMENTED

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/invoices/{invoiceId}/validation` | Runs all validators, persists checks and decision, returns `ValidationResponse` |
| GET | `/api/v1/invoices/{invoiceId}/validation` | Returns the saved evaluation |

`ValidationResponse`: `decisionStatus`, `decisionReasons`, `evaluatedAt`, `summary` (counts), `passedChecks`, `failedChecks`, `warningChecks`, `skippedChecks` (each check: code, name, result, severity, expected/actual value, message, evidence). DTOs only; errors use the existing `{error:{code,message}}` shape.

## 11. FILES CREATED AND MODIFIED

Created (backend): `config/ValidationProperties`, `controller/InvoiceValidationController`, `dto/response/ValidationResponse`, `validation/{CheckOutcome, MoneyUtils, ValidationContext, DuplicateInvoiceDetector, VendorAndPurchaseOrderValidator, FinancialCalculationValidator, TaxValidationService, PurchaseOrderFinancialValidator, InvoiceDecisionEngine, InvoiceValidationService}`, test `integration/Phase5ValidationDecisionTest`.

Modified (backend): `repository/InvoiceRepository`, `ProcessingRunRepository`, `InvoicePoMatchRepository`, `InvoiceItemPoItemMatchRepository` (new query methods only), `application.yml`, `backend/.env.example`.

Created (frontend): `components/invoices/ValidationDecisionPanel.tsx`.
Modified (frontend): `pages/InvoiceDetailsPage.tsx`, `services/invoiceService.ts`, `types/index.ts`.

Not touched: migrations V1–V8, Phase 1–4 services, earlier reports. Earlier in this session (pre-Phase 5) unused dependency `recharts` was removed, `apiClient.ts` request code deduplicated and `vite-env.d.ts` added.

## 12. SIX TEST SCENARIO RESULTS (`Phase5ValidationDecisionTest`, PostgreSQL 16)

All 6 passed (`Tests run: 6, Failures: 0, Errors: 0`):

1. Duplicates — original APPROVED; same vendor/number/total → REJECTED (evidence holds original id); same file hash → REJECTED; same number different amount → PENDING_REVIEW (ERROR, not CRITICAL); unresolved vendor → duplicate-number check SKIPPED, not failed.
2. Totals and tax — consistent invoice APPROVED with all calc checks passed; 0.01 difference passes; 20.00 difference → PENDING_REVIEW; inconsistent line tax → PENDING_REVIEW.
3. Vendor and PO — ACTIVE+ISSUED APPROVED; BLOCKED vendor REJECTED; INACTIVE vendor REVIEW; CANCELLED PO REJECTED; CLOSED PO REVIEW.
4. PO limits — second invoice over remaining amount (message shows 920) → PENDING_REVIEW; quantity over remaining → PENDING_REVIEW; a review invoice does not consume the PO (later smaller invoice APPROVED); PO total unchanged.
5. Missing/ambiguous — no vendor, ambiguous vendor, unknown PO, missing total, UNCERTAIN critical field → all PENDING_REVIEW; validation before matching → 409; unknown invoice → 404.
6. Persistence — 14 checks stored; re-run leaves 14 rows; changed data updates the same row (FAILED); GET returns saved result; 3 evaluation audit events and the earlier matching event retained.

## 13. EXISTING REGRESSION RESULTS

All 35 pre-existing tests pass unchanged (none deleted or disabled).

## 14. BUILD RESULTS

- `.\mvnw.cmd clean verify` → **Tests run: 41, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS**, against the local `postgres:16-alpine` container. (Phase 5A later raised this to 43 tests; see `PHASE_05A_RELIABILITY_HARDENING_REPORT.md`.)
- **Frontend `npm run build` (re-run after `npm install` completed): `tsc -b` and `vite build` succeeded (1609 modules, `dist/` produced).** An earlier attempt on a partial install had failed; that was an incomplete install, not a code error. `npm install` completed and `tsc -b` and `vite build` both passed. Live OCR and LLM processing remain unverified.

## 15. KNOWN ISSUES

- No frontend tests exist; the validation card was only build-verified, not exercised in a browser with real data.
- Duplicate lookup by number relies on `normalized_invoice_number` being stored; invoices with only a raw number match themselves but not stored peers. **Resolved in Phase 5A** (legacy fallback + shared normalizer).
- Strictness choices to review: an invoice with lines that have no line-level PO match always goes to review; missing tax amount blocks approval (tax-free invoices must carry an explicit 0).
- `evaluatedAt` comes from the audit event; the validation checks table has no update timestamp.
- Concurrency: two simultaneous validations of different invoices on one PO could both pass the remaining-amount check. No locking was added in this phase. **Resolved in Phase 5A** (pessimistic PO row locks).
- Live OCR/LLM paths remain unexercised (unchanged from Phase 3).

## 16. SECURITY AND DATA INTEGRITY

- No authentication exists (unchanged); the new endpoints are as open as the Phase 3/4 ones and must not be exposed publicly.
- Decisions come only from deterministic Java rules; no LLM in the decision path.
- Single transaction for checks + decision + audit; append-only audit trail; no previous invoices, matches or PO values modified.

## 17. PHASE 6 READINESS

Backend ready for a review workflow: decision statuses, persisted explainable checks and audit events exist. Before Phase 6: verify the frontend build, decide whether to add row-level locking for PO consumption, and add list/CRUD APIs and authentication.

## 18. ACTUAL EXECUTION EVIDENCE

- `.\mvnw.cmd clean verify` output: `Tests run: 41, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS` (per-class: `Phase5ValidationDecisionTest` 6, `PurchaseOrderMatchingIntegrationTest` 5, `Phase3EndToEndScenariosTest` 4, `DatabasePersistenceAndIntegrityTest` 6, others unchanged).
- First run of `Phase5ValidationDecisionTest` had 1 error caused by a bug in the test itself (JsonPath filter returns an array); fixed in the test, no production change.
- Frontend build: `npm install` completed; `npm run build` passed, with both `tsc -b` and `vite build` succeeding (1609 modules). An earlier failed attempt was run against a partial `node_modules` and was an incomplete install, not a code error.
- Live OCR (Tesseract) and live LLM extraction remain unverified: neither a Tesseract binary nor an AI API key was available, and no real extraction was tested. A live upload of a blank PDF failed with `OCR_UNAVAILABLE`, as expected.
