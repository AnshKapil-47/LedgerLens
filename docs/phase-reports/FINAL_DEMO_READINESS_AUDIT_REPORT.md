# Final Demo Readiness Audit Report

**Verdict: READY for a manual demo on the clean `ledgerlens_demo` database, with two caveats (section 15).** Invoice History, Purchase Orders and Vendors now work against the real backend. The checks that need your OpenRouter key and your admin password were not run: I had neither, and I made no paid calls.

## 1. Executive summary

- The dashboard showed 38 invoices and the history showed none because the history, purchase-order, vendor and processing-history pages were Phase 1 stubs. Each had a hardcoded `rows = []`, made no API call, and the backend had no list endpoint for them.
- I added the missing APIs (invoice and processing-run listing, vendor and purchase-order create/list/detail) and connected real pages to them. I removed the obsolete Phase 1 text.
- Physical deletion of old invoices is blocked by the append-only protections, so I did not touch the old data. I created an isolated `ledgerlens_demo` database with an identical admin account. `ledgerlens` is the untouched rollback copy.
- Backend `clean verify`: 106 tests, 0 failures, 5 skipped. Frontend `npm run build`: passes. Browser suites on the isolated E2E database: Phase 8 13/13 and the new final-demo suite 11/11.

## 2. Root cause of the dashboard/history inconsistency

| Component | Finding |
|---|---|
| Dashboard | Reads real data through `/api/v1/dashboard/*`, which runs SQL over `invoices`. |
| `InvoicesPage.tsx` | `const rows = [] as InvoiceRecordPlaceholder[]`, with no API call and "Phases 2 and 3" text. |
| `PurchaseOrdersPage.tsx`, `VendorsPage.tsx`, `ProcessingHistoryPage.tsx` | The same hardcoded empty stubs. |
| Backend | `GET /api/v1/invoices`, `/vendors`, `/purchase-orders` and `/processing-runs` did not exist (only `/{id}`, `/upload` and dashboard routes). There was no PO or vendor controller at all. |

It was not a wrong API base, a pagination or date filter, or an error converted into an empty list. The data existed and nothing in the UI or API listed it. I checked the dev database: 38 invoices, 38 processing runs, 8 vendors and 8 POs.

## 3. Invoice-history API fix

- `GET /api/v1/invoices?q&processingStatus&decisionStatus&vendorId&sort&direction&page&size` returns `{items, page, size, totalElements, totalPages}`.
  - Each row carries invoice number, vendor, date, amount and currency, processing and decision status, file name, upload time, and a stable `failureCode` for failed runs (never the raw error message).
  - Failed invoices are listed. Page size is capped at 100.
  - The vendor is join-fetched, so there is no N+1.
- `GET /api/v1/processing-runs` feeds the Processing History page, which also used to be an empty stub.
- The UI has search, filters, pagination and a row link to the real details page. A failed request shows an error with a Retry button and never "No invoices". The empty state appears only for a real zero-row response, and filtered-empty differs from "nothing uploaded yet".
- The history count and the dashboard count read the same table. A test checks they reconcile, and the browser suite checks the history total equals the dashboard total (and failed = processing failures).

## 4. Purchase order backend audit

Before: the entities (`PurchaseOrder`, `PurchaseOrderItem`, `Vendor`), repositories, the matching service and the `V1` tables existed. There were no PO or vendor endpoints, DTOs or services.

Added (package `com.ledgerlens.masterdata`, existing conventions, no new tables):
- `GET/POST /api/v1/vendors` and `GET /api/v1/vendors/{id}`.
- `GET/POST /api/v1/purchase-orders` and `GET /api/v1/purchase-orders/{id}`.
- Rules:
  - The vendor must exist (404) and must not be BLOCKED.
  - A new PO can only be DRAFT or ISSUED, and delivery cannot precede the order date.
  - The PO number must be unique per vendor after normalisation. This is the same normaliser the matching engine uses, so `po-x` and ` PO-X ` collide (409 `DUPLICATE_PO_NUMBER`). A DB-level race is mapped to 409 too.
  - Vendor names are unique case-insensitively (`VENDOR_ALREADY_EXISTS`), and vendor codes are unique.
  - Bean validation covers quantity > 0, price >= 0, tax 0–100, 3-letter currency, 1–200 lines and 4-decimal precision.
  - **Money is computed server-side.** `expectedTotal` is only a cross-check (400 `PO_TOTAL_MISMATCH`).
  - Creation is audited (`PURCHASE_ORDER_CREATED`, `VENDOR_CREATED`).
- Security: **creating vendors and POs is ADMIN-only**, because they drive automatic-approval policy. Reads need any authenticated user (the existing rule).
- The matching, validation and decision code was not modified.

## 5. Purchase order UI

- Purchase Orders: list (PO number, vendor, order date, lines, total, currency, status, View details), search, status filter and pagination. A **Create Purchase Order** button is shown to admins.
- Create form, with the fields you listed: vendor selector, PO number, order date, currency, status, expected total (plus optional delivery date, shipping, discount and notes) and line items (description, optional SKU, quantity, unit price, optional tax %, calculated line total).
  - Lines can be added and removed, and totals update live.
  - Client-side validation lists every problem, and server errors (duplicate and so on) are shown.
- PO details page with the full line table.
- **PO document upload was not built.** There is no PO source-document storage in the architecture. I did not send PDFs to the invoice endpoint or imply that attaching a file creates a PO, and no AI PO-extraction pipeline was added. Structured entry is the working feature.

## 6. Vendor creation

The Vendors page lists vendors and has a **Create Vendor** form (legal name, code, status, email, phone, tax ID, country) with validation and duplicate errors. The vendor legal name is what invoice matching compares against, so the form says it must match the name on the invoices.

## 7. Database reset strategy and backup evidence

- Identity confirmed: database `ledgerlens`, PostgreSQL 16.16, container port 5432 (host 5999), Flyway 11 successful migrations.
- Backup: `C:\Users\eulo_\ledgerlens-backups\ledgerlens_pre_demo_reset_20261129.dump` (91 KB, outside the repo, SHA-256 prefix `ea4f132e386e4ebe`).
- **Verified by restoring** into a scratch database, comparing counts, then dropping the scratch database:

| Table | Source | Restored |
|---|---|---|
| invoices | 38 | 38 |
| processing_runs | 38 | 38 |
| audit_events | 88 | 88 |
| vendors | 8 | 8 |
| purchase_orders | 8 | 8 |
| app_users | 1 | 1 |

- **Physical deletion is not possible without bypassing protections.** `processing_runs` has a BEFORE DELETE trigger and an `ON DELETE RESTRICT` foreign key to `invoices`. `audit_events`, `review_actions` and `invoice_field_corrections` are immutable by trigger. Invoices are also referenced RESTRICT by matches, runs, reviews and corrections.
- So I took the "fresh database" route: created `ledgerlens_demo`, let the application's Flyway apply V1–V11 (11 successful), then copied the admin row. No trigger was disabled, no `session_replication_role` was used, no Docker volume was touched, and no migration was edited.

## 8. Admin account preservation evidence

The `app_users` row (id 64, `admin`, `ROLE_ADMIN`, active, token_version 0) was copied inside the Postgres container, so the hash was never printed. A hash over username, password hash, role, active, token version, email and display name is **identical in both databases** (`749c6f8c…`). The original is untouched. JWT settings were not modified. I could not log in as admin because I don't have the password.

## 9. Tables deleted, archived or preserved

- **Deleted:** nothing, anywhere.
- **Preserved untouched (rollback copy):** the whole `ledgerlens` database, including 38 invoices, 88 audit events, and 8 vendors and 8 POs. Those 16 rows are leftovers of an automated test ("Phase5A Vendor …") that once ran against the dev database, not real master data.
- **New `ledgerlens_demo`:** schema V1–V11 and the single admin user. 0 invoices, vendors, POs and audit events, so it is a clean slate for manual testing.
- Northstar Office Supplies Ltd and `PO-LL-2026-0081` were created and verified in the isolated E2E database, not in the demo database, so your manual run starts from zero.

## 10. Backend test results

`./mvnw.cmd clean verify` against `ledgerlens_test`: **106 run, 0 failures, 0 errors, 5 skipped**. The skips are the 4 opt-in live tests and the real-Tesseract test (empty language data). All earlier suites pass unchanged, including the Phase 8 workflow regression.

New `Phase10MasterDataAndHistoryTest` (5 scenarios):
1. History lists real rows, paginates, and reconciles with the dashboard (counts, approved, pending review and failures); failures stay visible with their code.
2. Empty only for zero rows; a bad filter returns 400, not an empty list; unauthenticated returns 401; size is capped.
3. Admin creates a vendor and a PO with two lines; totals are computed on the server and the rows and audit event are stored.
4. Duplicate (case and spacing variants), unknown vendor, empty lines, bad quantity, price, currency and status, total mismatch, reviewer 403.
5. A PO created through the API is listed and found by the unchanged matching engine.

Scenario 6 (upload, extraction, matching, validation, review) is the existing `Phase8CompleteWorkflowTest` plus `Phase9ASpringAiWorkflowTest`, which pass unchanged.

## 11. Frontend build

`npm run build` (`tsc -b` and `vite build`): passes, 1,626+ modules, no errors.

## 12. Browser verification (isolated E2E database, real Edge, real backend, local mock AI provider)

- Phase 8 suite re-run: **13/13** (after the two fixes below).
- New `e2e/tests/final-demo.mjs`: **11/11**:
  - No stale placeholder text on any of the four pages.
  - Vendor created from the UI, with validation and duplicate errors.
  - Northstar Office Supplies Ltd and PO-LL-2026-0081 created with two lines, with a client-side total mismatch caught.
  - Total 1,330.00 (the form calculated line total 1,080.00).
  - PO stored in PostgreSQL (2 lines) and shown in the list and details.
  - Duplicate PO rejected, and reviewers see no create buttons.
  - Digital invoice uploaded through the UI, real Spring AI ChatClient to the mock provider, evidence verified against PDFBox text.
  - Invoice appears in History with all required columns and opens its details.
  - Matched to the UI-created PO, validated (14 checks, **APPROVED** by the unchanged engine) and audited.
  - History total equals the dashboard total; failed filter equals dashboard failures; pagination and search work.
  - With the backend stopped, History shows "Could not load invoices" plus Retry, not "No invoices".
- Screenshots are in `docs/phase-reports/final-demo-screenshots/`.
- **Not run in the browser:** the scanned-invoice scenario (covered offline by `Phase9ASpringAiWorkflowTest`, and you reported a live scanned test) and a live-key extraction.

## 13. Files

- **Created (backend):** `masterdata/` (DTOs, `VendorService`, `PurchaseOrderService`, controllers), `history/` (DTOs, `HistoryService`, `HistoryController`), `dto/response/PageResponse.java`, `Phase10MasterDataAndHistoryTest.java`.
- **Modified (backend):** `SecurityConfig` (admin-only creation), `VendorRepository`, `PurchaseOrderRepository`, `PurchaseOrderItemRepository`, `ProcessingRunRepository`.
- **Created (frontend):** `PurchaseOrderFormPage`, `PurchaseOrderDetailsPage`, `Pager`, `ErrorAlert`, `usePagedQuery`, `historyService`, `masterDataService`.
- **Rewritten (frontend):** `InvoicesPage`, `PurchaseOrdersPage`, `VendorsPage`, `ProcessingHistoryPage`.
- **Modified (frontend):** `types/index.ts` (placeholder types removed), `utils/format.ts`, `AppRoutes.tsx`, `InvoiceDetailsPage.tsx` ("Layout Placeholder" label), `ReviewPage.tsx` (grid fix).
- **E2E:** new `tests/final-demo.mjs`; `tests/e2e.mjs` (screenshot dir overridable, pagination regex fixed).
- **Deleted:** nothing.

Two fixes to existing assets worth knowing about:
- The Phase 8 mobile-width check failed with a 14–27px overflow on the review page. The cause was a grid track sized to its content; fixed with a `minmax(0,1fr)` track (CSS only).
- The E2E pagination regex `page 1 of [2-9]` stopped matching once the accumulating E2E database passed 10 pages. It now accepts any page count of 2 or more.

## 14. Remaining limitations

- No PO document attachment or AI PO extraction (out of scope, no storage exists).
- No PO or vendor edit and delete. Creation and read only.
- Vendor and PO creation is ADMIN-only. A reviewer cannot create master data.
- The vendor selector loads the first 100 vendors.
- The live OpenRouter and scanned-vision flows in the demo database depend on your environment variables, and Tesseract still has empty language data (only matters for optional OCR corroboration).

## 15. Final verdict and how to start the demo

**Demo-ready on `ledgerlens_demo`.** Two caveats: I did not log in with your admin password (hash identity is verified instead), and live provider calls were not made by me.

Run the backend against the clean database by changing only the DB URL (your existing key, admin and `JWT_SECRET` environment settings stay as they are):

```
DB_URL=jdbc:postgresql://localhost:5999/ledgerlens_demo
```

Do not set `LEDGERLENS_ADMIN_USERNAME` and `LEDGERLENS_ADMIN_PASSWORD` for this database, because the admin row already exists. Suggested demo order: Vendors, create "Northstar Office Supplies Ltd", Purchase Orders, create `PO-LL-2026-0081` with two lines, Upload (digital then scanned), Invoices, details, matching, validation, review, dashboard. To roll back, point `DB_URL` back to `ledgerlens`.
