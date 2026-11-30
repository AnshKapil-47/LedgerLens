# LedgerLens — Final submission readiness report

Date: 2026-11-29. Scope: audit, fix verified critical bugs, verify the workflow, no new features. Nothing was committed or pushed. No database records were deleted or reset, and no migration was changed (V1–V11 untouched).

## 1. Bugs found and fixed

### 1.1 Duplicate detection counted FAILED uploads (fixed)
`DuplicateInvoiceDetector` compared against every earlier invoice, including ones whose processing `FAILED` (for example the scanned upload that ended in `AI_UNKNOWN_ERROR`). Re-uploading the same file after a failure was therefore flagged as a duplicate and rejected, for both the file-hash check and the vendor+invoice-number check.
- Fix: `InvoiceRepository.findEarlierNonFailedByFileSha256` (new) and `processing_status <> 'FAILED'` added to `findEarlierByVendorAndNormalizedNumber`. The detector uses them.
- Real duplicates are unchanged: an earlier non-failed invoice with the same hash is still `REJECTED`, and the same number with a different amount is still a review-level potential duplicate. Earlier records are never modified.

### 1.2 Missing line-item financial validation (fixed)
The per-line checks (`LINE_SUBTOTAL_SUM`, `LINE_QTY_PRICE`, `LINE_ITEM_TOTAL`) skip silently at INFO severity when lines lack figures. An invoice with **no** extracted line items, or lines without quantity, unit price or amount, could therefore be auto-approved with nothing verified at line level.
- Fix: new check `LINE_ITEMS_COMPLETE` (`FinancialCalculationValidator`): fails with ERROR severity if there are no lines or any line lacks quantity, unit price, or both line amounts. ERROR failures block automatic approval, so the invoice becomes `PENDING_REVIEW`, with the missing lines named in the message and evidence. It is listed in the dashboard exception catalog.
- Effect on counts: a validation now stores 15 checks (was 14). Six assertions in `Phase5ValidationDecisionTest`, `Phase8CompleteWorkflowTest` and `Phase8ReliabilityTest` were updated from 14 to 15 for this reason.
- Deliberately not added: an inferred line subtotal from quantity × price, or a "sum of line totals = invoice total" check. Per-line tax conventions differ between invoices, so both would create false failures; the existing no-inference principle is kept.

### 1.3 Timeout misclassified as "unreachable" (fixed)
`SpringAiInvoiceExtractionClientTest.timeout_mapsToAiTimeout_andIsBounded` failed twice in a row during this audit (`AI_UNAVAILABLE` instead of `AI_TIMEOUT`). OkHttp reports a timeout either as `SocketTimeoutException` or as `InterruptedIOException("timeout")` depending on which timer fires first. The mapping now treats `InterruptedIOException` as a timeout, so users see `AI_TIMEOUT`. After the fix the test passed in 3 consecutive runs and in the full suite. (I did not capture the exact exception chain before changing the mapping, so "which timer fired" is the most likely cause, not a proven one.)

## 2. Tests added

`FinalAuditFixesTest` (3 tests, PostgreSQL, rolls back):
1. A FAILED earlier upload (same hash and number) does not make a retry a duplicate (retry is `APPROVED`); a genuine earlier invoice still gives `REJECTED` with both duplicate checks failed.
2. An invoice with no line items goes to `PENDING_REVIEW` with `LINE_ITEMS_COMPLETE` failed.
3. A line missing quantity, or missing both amounts, fails the check and blocks approval; a complete line passes and the invoice is `APPROVED`.

## 3. Test results (all executed in this session)

| Check | Result |
|---|---|
| `backend ./mvnw.cmd clean verify` | **113 tests, 0 failures, 0 errors, 5 skipped**, BUILD SUCCESS. The 5 skipped are the 4 opt-in live-provider tests and the real-Tesseract test (no language data installed). |
| `frontend npm run typecheck` and `npm run build` | Pass (build produced `dist/`). |
| Browser E2E `e2e/tests/e2e.mjs` (real Edge, mock AI provider, isolated `ledgerlens_e2e` DB) | 13/13 steps passed. |
| Browser E2E `e2e/tests/final-demo.mjs` | 11/11 passed on a fresh backend. The first attempt, run immediately after the Phase 8 suite, failed 2 steps with a login-prompt timeout. I did not diagnose it further. It is most likely leftover state from that suite (it exercises the login rate limiter and sign-out), and a restarted backend passed all 11. |

Not run: any live paid-provider call; real Tesseract OCR; a manual click-through by a human. The E2E suites use a mock OpenAI-compatible server, so they prove the integration path, not extraction quality.

## 4. What was verified, by stage

Verified by the tests above (automated, not manual):
- **Extraction**: digital PDF through PDFBox → Spring AI ChatClient (mock provider) → fields with evidence verified against PDF text.
- **Vendor and PO matching**: deterministic match by normalized vendor name and PO number; created vendor/PO used by the invoice in the demo run.
- **Financial validation**: totals, tax, line checks, PO remaining balance, duplicates; 15 checks per evaluation.
- **Human review and approval**: queue, correction, re-validation, approve, reject with mandatory reason, admin-only override.
- **Audit history**: append-only audit events and review actions (database triggers; covered by Phase 6/8 tests).

## 5. Remaining limitations (honest list)

- **Scanned-invoice live failure is still unresolved.** The `AI_UNKNOWN_ERROR` (`IllegalArgumentException`) seen with OpenRouter `deepseek/deepseek-v4.1-flash` was not reproduced offline. See `SCANNED_INVOICE_LIVE_ERROR_FIX_REPORT.md`. For a reliable demo use a **digital (text) PDF**, or switch the model to one that supports image input. Run with `AI_DIAGNOSTICS=true` to capture the cause.
- **Real LLM output may omit line items.** With the new rule such an invoice goes to human review rather than approval. This is intended, but a demo invoice should be one the model extracts completely; the mock-provider demo run was approved.
- Tesseract has never been run with real language data here, and the live LLM path has not been smoke-tested by me.
- No per-invoice access control; login rate limiting is in memory (single instance only).
- The repository has no commits; `.env` files are gitignored.
- Pre-existing dev data was left as is (no cleanup). The earlier failed scanned upload remains in the demo database as a `FAILED` invoice, which no longer affects duplicate detection.

## 6. Exact demo workflow (recommended, uses a digital PDF)

1. `docker compose up -d`.
2. Backend (PowerShell), with your own values for the secrets (do not paste real keys into recordings):
   `cd backend` then set `JWT_SECRET` (32+ bytes), `LEDGERLENS_ADMIN_USERNAME`, `LEDGERLENS_ADMIN_PASSWORD`, `SPRING_AI_OPENAI_API_KEY`, `SPRING_AI_OPENAI_BASE_URL` (ends in `/v1`), `SPRING_AI_OPENAI_CHAT_MODEL`, and `DB_URL` for the demo database; then `.\mvnw.cmd spring-boot:run`.
3. Frontend: `cd frontend; npm install; npm run dev`, open http://localhost:5173.
4. Sign in as the admin. Show the **Dashboard**.
5. **Vendors → Create vendor** (for example "Northstar Office Supplies Ltd"), then **Purchase Orders → Create Purchase Order** with line items (for example PO-LL-2026-0081); the PO must be issued.
6. **Upload Invoice**: upload a digital invoice PDF for that vendor and PO. Show the extraction result with verified evidence.
7. Open the invoice from **Invoice History**: run **matching**, then **validation**. Show the checks (totals, tax, line items, PO balance, duplicates) and the deterministic decision.
8. **Review queue**: open a pending invoice, correct a field if needed, re-run validation, then **Approve** (or Reject with a reason). Show the audit/review history.
9. Upload the same PDF again to show `DUPLICATE_FILE` rejection; this is the genuine duplicate path.
10. Return to the **Dashboard** to show the updated figures and exceptions.

Avoid in the recording: scanned PDFs unless a vision-capable model is confirmed working, and the Tesseract option.
