# LedgerLens — Phase 5A Reliability Hardening Report

> **Date:** 2026-11-29
> **Status:** Complete. Backend 43/43 tests pass on PostgreSQL 16 (`BUILD SUCCESS`); frontend `npm run build` passes. Live OCR and LLM extraction remain unverified.

---

## 1. ISSUES IDENTIFIED

| # | Issue | Root cause |
|---|---|---|
| 1 | Duplicate invoice numbers missed for older invoices | Duplicate lookup matched only on the stored `normalized_invoice_number`. Rows with `invoice_number` but a NULL normalized value could never match. The normalization rule was also written out in two places (extraction mapper and detector), and nothing populated the column for invoices created or updated by other code paths. |
| 2 | Two invoices validated at the same time could both be APPROVED against one PO balance | The cumulative-limit check reads "prior APPROVED invoices" and then writes its own decision, with nothing serializing validations of the same PO. Under READ COMMITTED both transactions read the PO balance before either decision was committed, so each saw the full balance. |

## 2. IMPLEMENTATION DETAILS

### Issue 1 — one normalization rule, legacy fallback
- `MatchingNormalizationUtils.normalizeInvoiceNumber(String)` is now the single rule: keep ASCII letters and digits only (this drops whitespace, dashes and slashes, so no separate trim step is needed) and upper-case with `Locale.ROOT`. This is the rule the extraction mapper already used, so existing stored values are unchanged.
- `InvoiceExtractionMapper` and `DuplicateInvoiceDetector` both call it.
- `Invoice` has `@PrePersist/@PreUpdate syncNormalizedInvoiceNumber()`, so any invoice inserted or updated with an `invoice_number` gets `normalized_invoice_number` populated (truncated to the column length, 128).
- Legacy fallback: `InvoiceRepository.findEarlierByVendorAndNormalizedNumber` (native PostgreSQL query) matches either the stored normalized value, or, only where `normalized_invoice_number IS NULL`, `upper(regexp_replace(invoice_number, '[^a-zA-Z0-9]', '', 'g'))`. It is read-only; historical rows are not rewritten. It replaced the earlier derived query `findByVendorIdAndNormalizedInvoiceNumberAndIdLessThan`, which had no other users.
- The duplicate rules are unchanged: same vendor + normalized number + currency + total is a confirmed duplicate (CRITICAL, REJECTED); same vendor + number with a different total or currency is a potential duplicate (ERROR, PENDING_REVIEW); earlier invoices (lower id) only; no unique constraints added.

### Issue 2 — pessimistic PO locking
- `PurchaseOrderRepository.lockByIdsOrderedById(ids)`: JPQL `select p ... where p.id in :ids order by p.id asc` with `@Lock(PESSIMISTIC_WRITE)` (PostgreSQL `SELECT ... FOR UPDATE`) and a 10-second lock timeout hint.
- `InvoiceValidationService.executeValidation` determines the invoice's non-rejected matched POs, then locks them (ids sorted ascending, which fixes the acquisition order across concurrent multi-PO validations) **before** any validator reads consumption. The locks are held until the existing single transaction commits (checks + decision + audit event). A waiting transaction then runs its consumption queries after the first has committed and, under READ COMMITTED, sees that committed APPROVED decision. The remaining-amount and remaining-quantity logic and the evidence are unchanged.
- `GlobalExceptionHandler` maps `PessimisticLockingFailureException` (lock timeout) to HTTP 409 `PO_LOCK_UNAVAILABLE` rather than a generic 500. This is a small addition not in the brief, needed so a lock timeout is reported as a retryable condition; no other behaviour changed.
- PO totals, quantities and status are never modified.

## 3. FILES MODIFIED / CREATED

Modified: `matching/MatchingNormalizationUtils`, `extraction/InvoiceExtractionMapper`, `entity/Invoice`, `repository/InvoiceRepository`, `repository/PurchaseOrderRepository`, `validation/DuplicateInvoiceDetector`, `validation/InvoiceValidationService`, `exception/GlobalExceptionHandler`, `docs/phase-reports/PHASE_05_VALIDATION_DECISION_REPORT.md` (correction, §6 below).

Created: `src/test/java/com/ledgerlens/integration/Phase5aReliabilityTest.java`, this report.

No migrations, no dependencies, no frontend changes, no decision-policy changes.

## 4. TWO FOCUSED TEST RESULTS (`Phase5aReliabilityTest`, PostgreSQL 16)

`Tests run: 2, Failures: 0, Errors: 0`.

1. **`legacyInvoiceWithNullNormalizedNumberIsDetectedAsDuplicate`** — an earlier invoice `INV-7001` has its `normalized_invoice_number` set to NULL directly in SQL (and the persistence context cleared). A later invoice with the same vendor, number `inv 7001`, currency and total is validated and comes back REJECTED with `DUPLICATE_INVOICE_NUMBER` FAILED/CRITICAL, with the legacy invoice's id in the evidence. The legacy row's normalized value is still NULL afterwards. The test also asserts that a newly saved invoice gets `INV7001` automatically.
2. **`concurrentValidationsAgainstOnePoCannotBothBeApproved`** — PO total 1500.00, two 1080.00 invoices (committed fixtures). Transaction A runs the validation (takes the lock, sets APPROVED) and is held open. Transaction B is started in another thread and must **not** complete within 2 seconds, and `pg_stat_activity` must show a backend waiting on a `Lock`, before A is committed. After A commits: A is APPROVED, B is PENDING_REVIEW with `PO_REMAINING_AMOUNT` failed and remaining 420 in the message; committed `invoices.decision_status` values are APPROVED / PENDING_REVIEW; the PO total is unchanged.
   - **Negative control:** with the lock call temporarily disabled, this test failed (`B finished while A was uncommitted: the PO was not locked`); the lock call was then restored. This shows the test depends on the lock.

## 5. EXISTING REGRESSION RESULTS

All 41 previously existing tests (35 pre-Phase-5 + 6 Phase 5) still pass unchanged; none were deleted or disabled.

## 6. DOCUMENTATION CORRECTION

`PHASE_05_VALIDATION_DECISION_REPORT.md` §14 and §18 contradicted each other about the frontend build. Both now state: `npm install` completed; `npm run build` passed (`tsc -b` and `vite build` both succeeded); an earlier failure was against a partial `node_modules`; live OCR and LLM processing remain unverified and no real extraction was tested. The two known issues fixed here are marked as resolved in §15.

## 7. BUILD RESULTS

- `.\mvnw.cmd clean verify` → **Tests run: 43, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS** (local `postgres:16-alpine`).
- Frontend: `npm run build` → `tsc -b` passed, `vite build` passed (1609 modules). No frontend code changed in Phase 5A; this was re-run to confirm.

## 8. REMAINING LIMITATIONS

- The concurrency test commits its fixtures (a separate transaction per thread is required). Because audit events and processing runs are append-only/delete-protected, these rows stay in the development database. They use unique vendors, POs and hashes and do not affect other tests.
- Locks cover validations that share a PO. Two validations of the same invoice are serialized only if it has a matched PO; an invoice with no matched PO takes no lock (nothing to consume).
- The matching step (Phase 4) is not locked; only validation, which reads and writes the consumption decision, is.
- The legacy fallback query uses PostgreSQL-specific SQL (`regexp_replace`); the project is PostgreSQL-only. It scans the vendor's earlier invoices where the normalized column is NULL, which is acceptable at current scale.
- A lock wait over 10 seconds returns 409 `PO_LOCK_UNAVAILABLE`; the client must retry. This path has no dedicated test.
- Duplicate matching still depends on the vendor being resolved; invoices with an unresolved vendor are routed to review, not duplicate-checked.
- Live OCR (Tesseract) and live LLM extraction are still unverified; Phase 5A did not touch them.
- No authentication (unchanged).

## 9. PHASE 6 READINESS

The two reliability gaps recorded in the Phase 5 report are closed and covered by tests. Decisions are deterministic, explained and persisted, and approval of a PO balance is now race-safe. Reasonable to proceed to Phase 6 (review workflow) after external review. Still open from earlier phases: authentication, list/CRUD APIs, and verification of live OCR/LLM extraction.
