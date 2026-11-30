# LedgerLens — Phase 7 Operational Dashboard & Execution Monitoring Report

> **Date:** 2026-11-29
> **Status:** Complete. Backend `clean verify`: 55/55 tests pass on PostgreSQL 16 (`BUILD SUCCESS`). Frontend `npm run build` passes. The dashboard API was also run live against the development database and cross-checked against direct SQL. The React dashboard was build-verified only (not viewed in a browser). Live OCR/LLM extraction remain unverified.

---

## 1. IMPLEMENTATION SUMMARY

- Package `com.ledgerlens.dashboard`: `DashboardController`, `DashboardService`, `DashboardQueryRepository`, `DashboardDtos`, `DashboardFilter`, `ExceptionCatalog`.
- Seven read-only GET endpoints; every figure is computed by PostgreSQL aggregate queries (no entity loading, no per-invoice queries, no analytics tables).
- Upgraded `DashboardPage`: filters, KPI cards, currency totals, four charts, exceptions, recent failures, a searchable/sortable/paginated recent-invoice table, 30 s polling.
- One additive migration (`V10`, a single index). No change to invoice, validation or review behaviour.

## 2. EXISTING ARCHITECTURE INSPECTED

- Tables: `invoices` (decision/processing status, `total_amount`, `currency_code`, `created_at`, `vendor_id`), `processing_runs` (status, `started_at`, `completed_at`, `error_code`), `validation_checks` (one row per run + check code, updated in place by Phase 5), `vendors`.
- Enums: `ProcessingRunStatus` {QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED}; `InvoiceProcessingStatus` {NOT_STARTED, QUEUED, IN_PROGRESS, COMPLETED, FAILED}; `InvoiceDecisionStatus` {PENDING, APPROVED, PENDING_REVIEW, REJECTED}. The DB also CHECK-constrains `currency_code`.
- Indexes present (V6/V4): `invoices` on vendor, processing status, decision status, number; `processing_runs(invoice_id)`, unique `(invoice_id, run_number)`, `created_at`; `validation_checks(processing_run_id)`. **Missing: `invoices(created_at)`.**
- Frontend: `recharts` had been removed earlier as unused and no other chart library is installed, so charts are small hand-written SVG/CSS components. Existing `Card`, `MetricCard`, `StatusBadge`, `EmptyState`, `PageHeader` are reused. Auth (Phase 6) already covers `/api/v1/dashboard/**` through `anyRequest().authenticated()`.

## 3. KPI DEFINITIONS AND DATA SOURCES

All figures use one **filtered invoice set**: invoices whose upload time (`invoices.created_at`) falls on a selected day (inclusive, in the application timezone), optionally restricted to one vendor and one decision status. Processing runs and validation checks are reached through that set.

| KPI | Definition |
|---|---|
| Total invoices | `count(*)` of the set (one row per invoice; runs are never joined) |
| Approved / Pending review / Rejected | invoices by current `decision_status` |
| Not yet decided | `decision_status = PENDING` (uploaded, not yet evaluated); included in the total, shown separately |
| Processing failures | invoices with `processing_status = FAILED` (distinct invoices, not failed runs) |
| Invoices without amount | `total_amount IS NULL`; excluded from all money totals and reported, not guessed |

Filters: `from`, `to` (`yyyy-MM-dd`), `vendorId`, `decisionStatus`. Defaults: `to` = today and `from` = 30 days ending at `to`. `from > to`, ranges over 366 days, a non-positive vendor id, an unknown status or a malformed date return 400 (`INVALID_DATE_RANGE` / `VALIDATION_ERROR`). The timezone is `app.dashboard.timezone` (`DASHBOARD_TIMEZONE`, default `UTC`, validated at startup) and is used for both the date filters and the daily buckets. Every response echoes the resolved filters. The decision filter is applied to every section for consistency (so with it set, the other decision counts are naturally zero); the UI offers a one-click reset.

## 4. FINANCIAL AGGREGATION STRATEGY

`GROUP BY` upper-cased `currency_code` → one entry per currency: `invoiceCount`, `totalAmount`, `approvedAmount` (`sum ... FILTER (WHERE decision_status = 'APPROVED')`, zero when none). Currencies are never summed together; invoices with no currency form a separate `UNKNOWN` group; `BigDecimal` end to end. The UI formats each group with its own currency.

## 5. DECISION ANALYTICS

Counts and distribution (with percent of total) for all four statuses. `approvalPercentage = approved / (approved + pending review + rejected)` to one decimal; invoices still `PENDING` are excluded from the base; the value is `null` (shown as "—") when the base is 0, so there is no division by zero and no invented 0%. The definition string is returned in the response.

## 6. INVOICE TREND IMPLEMENTATION

One query: `generate_series` of days in the range LEFT JOINed to invoices bucketed by `(created_at AT TIME ZONE zone)::date`; per day `uploaded`, `approved`, `rejected`, `pendingReview` using the invoice's **current** decision. Result is chronological, days with no invoices are zero rows, and `processing_runs` is not part of the query, so multiple runs cannot double count.

## 7. PROCESSING PERFORMANCE CALCULATIONS

Runs of the filtered invoices: total, succeeded, failed, cancelled, queued, running, invoices with runs. **Average duration** = `avg(completed_at - started_at)` only over SUCCEEDED/FAILED runs with both timestamps and `completed_at >= started_at` (queued, running, null-timestamp, cancelled and negative-duration runs are excluded); the number of runs used is returned. Success/failure rates = succeeded (failed) / (succeeded + failed), `null` when there are no finished runs. Run counts and invoice counts are separate fields.

## 8. EXCEPTION MONITORING LOGIC

"Latest applicable evaluation" = the checks stored on each invoice's most recent processing run that has any validation checks (`DISTINCT ON (invoice_id) ... ORDER BY run_number DESC`); older runs' checks are superseded and ignored. Exceptions are `FAILED`, `WARNING`, and `SKIPPED` checks of ERROR/CRITICAL severity ("missing data"; routine SKIPPED/INFO "not applicable" checks are not exceptions). Returned: invoices evaluated, **invoices affected** (distinct) vs **check counts** (failed, warning, missing data), top 10 codes with per-code counts, affected invoices and a plain-language explanation (`ExceptionCatalog`), and the 10 most recent failed processing runs (error code + explanation). The raw `error_message` is deliberately never selected because it can contain server paths. Nothing is written by any dashboard endpoint.

## 9. REST APIS

All `GET`, authenticated (ADMIN or REVIEWER), DTO responses:
`/api/v1/dashboard/summary`, `/decision-analytics`, `/invoice-trends`, `/processing-analytics`, `/exceptions`, `/recent-invoices` (`+ search, sort=asc|desc, page, size` with size 1–100, default 10), and `/vendors` (read-only option list for the vendor filter; the only addition beyond the six requested, because the UI needs vendor names and no vendor API existed).

## 10. QUERY AND DATABASE PERFORMANCE DECISIONS

- `NamedParameterJdbcTemplate` with PostgreSQL SQL (`FILTER`, `DISTINCT ON`, `generate_series`, `AT TIME ZONE`, `ILIKE`): purpose documented in the repository class. Each endpoint is one to three statements regardless of data size.
- Injection safety: all user values are bound parameters; the only spliced text is fixed code-chosen fragments (filter clauses, `ASC`/`DESC` from a whitelist). Search text has `\`, `%`, `_` escaped so it is literal; a test sends `'; DROP TABLE invoices; --` and `%`.
- **V10:** `CREATE INDEX idx_invoices_created_at ON invoices (created_at)` — the only genuine gap (every endpoint filters on it and recent invoices sorts by it). No duplicate or speculative indexes; no data changes.
- Measured on the dev database (≈ 37 invoices in range): 14–50 ms per endpoint. This is a functional check on a small data set, **not a load test**; behaviour at large volume (and whether the planner uses the new index) was not benchmarked.

## 11. FRONTEND IMPLEMENTATION

`DashboardPage` (rewritten), `components/dashboard/Charts.tsx` (`TrendChart` multi-line SVG, `DonutChart`, `HBarList`), `hooks/useDashboardData.ts`, `services/dashboardService.ts`, new types.

- KPI cards (total, approved, pending review, rejected, processing failures), invoice value by currency, invoice volume over time, decision donut, processing outcomes (+ success/failure rate, average duration), validation exception categories with explanations, recent processing failures, recent invoice table (search, upload-date sort toggle, pagination, links to `/invoices/:id` and `/reviews/:id`).
- Filters: from/to date, vendor, decision, **Reset filters**; client-side warning when from > to (no request is sent). The applied range and timezone from the server are shown.
- Loading, empty and error states per section; previous data stays visible if a refresh fails.
- Polling every 30 s: one refresh in flight at a time, ticks skipped while the tab is hidden, responses for superseded filters are discarded, timer cleared on unmount. No WebSockets or new infrastructure.

## 12. SIX TEST SCENARIO RESULTS (`Phase7DashboardTest`, PostgreSQL 16, rolled back)

`Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`. Each scenario creates its own vendor and filters on it, because the database also holds other tests' data.

1. **Summary** — 5 invoices × 2 runs each; narrow range returns 4 distinct invoices with correct approved/pending/rejected/not-decided/failure counts; full range 5; decision and vendor filters; an unrelated vendor gives zeros and no currency groups; invalid ranges, over-long range, bad date/status/vendor id → 400.
2. **Currencies** — USD (3 invoices, 160.35, approved 50.25), EUR 80, INR 1000, `UNKNOWN` 5, one invoice without amount reported separately; exactly four groups, never combined; approval % (28.6) and `null` percentage on empty data.
3. **Trends** — 4 invoices with 3 runs each yield `totalUploaded = 4` (not 12); a 5-day range returns 5 chronological points with empty days as zeros and an invoice at 23:30 UTC on its own day; single-day range; decision filter applied.
4. **Processing** — 7 runs: succeeded 3, failed 1, cancelled 1, queued 1, running 1; average over the three valid durations (10 s, 20 s, 30 s) = 20.0 s, excluding the negative-duration, queued and running runs; success 75.0 % / failure 25.0 %; invoice count separate; empty set gives `null` average and rates.
5. **Exceptions** — an invoice with a superseded evaluation (3 old failures) and a current one: only current checks counted (2 failed, 1 warning, 1 missing-data), 2 of 3 evaluated invoices affected, old codes absent, passed/not-applicable checks absent, top code INVOICE_TOTAL with 2 invoices; a failed run is listed with its error code and explanation while its raw message (containing a fake path) is absent from the response.
6. **Recent invoices** — pagination across 3 pages (+ empty page), default newest-first and ascending sort, row shape, case-insensitive search by number and vendor name, literal `%` search matches only the invoice containing `%`, injection text inert, decision filter, size/page/sort validation, anonymous → 401, vendor option list.

Problems found while writing the tests (test-side only, fixed): a lowercase currency fixture violated the DB `chk_invoices_currency_code` constraint (good integrity; fixture corrected); URL-template double-encoding of `%20`; JsonPath filters returning arrays.

## 13. EXISTING REGRESSION RESULTS

All 49 earlier tests pass; none deleted or disabled. One existing assertion was changed again: `Phase3EndToEndScenariosTest` hard-coded the exact number of applied migrations (8, raised to 9 in Phase 6, now 10 would be needed). It now asserts "at least the 8 original migrations applied and zero failed migrations", which keeps the original intent and stops breaking on every additive migration.

## 14. MAVEN BUILD RESULT

`.\mvnw.cmd clean verify`:

```
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.ai.AiExtractionClientAndValidatorTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.controller.HealthControllerTest
Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.controller.RootControllerTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.document.DocumentValidationAndStorageTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.document.PdfBoxAndOcrServiceTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.health.DatabaseHealthServiceTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.CorsAndExceptionHandlingTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.DatabasePersistenceAndIntegrityTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.FlywaySchemaVerificationTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.Phase3EndToEndScenariosTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.Phase5aReliabilityTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.Phase5ValidationDecisionTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.Phase6ReviewWorkflowTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.Phase7DashboardTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.PurchaseOrderMatchingIntegrationTest
Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.LedgerLensApplicationTests
Tests run: 55, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

(The first full run after adding V10 failed on the hard-coded migration count above; that is why the assertion was changed, then the full run was repeated and passed.)

**Live check against the development database** (real backend, real HTTP, temporary admin account deleted afterwards): unauthenticated `summary` → 401; all seven endpoints → 200 in 14–50 ms. Dashboard figures equal direct SQL for the same range: invoices total/approved/pending/rejected/processing-failed `37 / 9 / 7 / 0 / 11` (SQL: `37|9|7|0|11`); processing runs `37 total, 11 failed` (SQL: `37|11`); exceptions reported 16 evaluated invoices, 7 affected, all `PO_REMAINING_AMOUNT`; recent failures list `AI_UNAVAILABLE` runs without raw messages. V9 and V10 are recorded as successful in `flyway_schema_history`.

## 15. FRONTEND BUILD RESULT

`npm run build` (`tsc -b && vite build`): `✓ 1619 modules transformed`, `✓ built in 3.41s`, no TypeScript errors. (JS bundle 267 kB, 77 kB gzipped.)

## 16. FILES CREATED AND MODIFIED

**Created (backend):** `dashboard/{DashboardController, DashboardService, DashboardQueryRepository, DashboardDtos, DashboardFilter, ExceptionCatalog}`, `config/DashboardProperties`, `db/migration/V10__add_invoice_created_at_index.sql`, test `integration/Phase7DashboardTest`.
**Modified (backend):** `application.yml`, `.env.example` (dashboard settings), `integration/Phase3EndToEndScenariosTest` (migration-count assertion).
**Created (frontend):** `components/dashboard/Charts.tsx`, `hooks/useDashboardData.ts`, `services/dashboardService.ts`.
**Modified (frontend):** `pages/DashboardPage.tsx` (rewritten), `types/index.ts`.
Earlier phase reports are untouched.

## 17. DATABASE CHANGES

`V10`: one index, `idx_invoices_created_at`. No tables, no analytics copies, no data changes.

## 18. KNOWN ISSUES

- **The dashboard UI has not been viewed in a browser**: charts and layout were compiled but not visually checked; there are no frontend tests. The polling and stale-response logic was reviewed but is not covered by an automated test.
- Not load-tested: only a small dataset was measured; large-volume performance and index usage are unverified. The exception query uses `DISTINCT ON` over `processing_runs`; if runs grow very large a composite index could be worthwhile.
- Trends bucket by **upload day** and the invoice's **current** decision (not the day it was decided); processing figures are scoped to invoices uploaded in the period, not to runs that happened in it. Both are documented in the API responses.
- Date filters use one configured timezone for everyone (default `UTC`); there is no per-user timezone. Set `DASHBOARD_TIMEZONE` (e.g. `Asia/Kolkata`) to change it.
- The decision filter applies to all sections, so the decision donut/cards show only the selected status when it is set.
- "Processing failures" counts invoices whose latest processing state is FAILED; a failed run on an invoice that later succeeded still appears in the failed-run counts and recent-failures list but not in that KPI.
- Dashboard data is only as good as what earlier phases stored: in the dev database most invoices came from tests or failed uploads (Tesseract and an AI key were never configured), so real-world exception and duration figures are untested. Live OCR/LLM extraction is still unverified.
- Any authenticated user sees all vendors' aggregates (no per-vendor access control, as in earlier phases).

## 19. PHASE 8 READINESS

The monitoring layer is complete and cross-checked against SQL. Before further work: view the dashboard in a browser with realistic data, configure Tesseract and an AI provider so real extraction runs populate the processing and exception panels, decide on a timezone, and (if volumes grow) benchmark the queries. Awaiting external review; Phase 8 has not been started.
