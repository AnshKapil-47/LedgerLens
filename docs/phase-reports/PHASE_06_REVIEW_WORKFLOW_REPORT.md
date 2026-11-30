# LedgerLens — Phase 6 Human Review, Approval Workflow & Authentication Report

> **Date:** 2026-11-29
> **Status:** Complete. Backend `clean verify`: 49/49 tests pass on PostgreSQL 16 (`BUILD SUCCESS`). Frontend `npm run build` passes. The React UI was build-verified only (not exercised in a browser); the API was exercised live over HTTP. Live OCR and LLM extraction remain unverified.

---

## 1. IMPLEMENTATION SUMMARY

- JWT authentication (Spring Security + BCrypt), two roles (`ROLE_ADMIN`, `ROLE_REVIEWER`), admin-only user management, environment-based admin bootstrap.
- Every API except `GET /`, `GET /api/v1/health`, `GET /api/v1/health/ready` and `POST /api/v1/auth/login` now requires a valid token.
- Review workflow: queue, combined review view, allowlisted field correction, approve, reject, admin override, history.
- Frontend: login page, protected routes, review queue, review page (PDF, fields, corrections, matching, validation, history, decision controls), sign-out.
- One additive migration (`V9`). No new business rules, matching, validation or extraction logic.

## 2. AUTHENTICATION ARCHITECTURE

- `JwtService`: HS256 tokens via Nimbus (`spring-security-oauth2-jose`, version managed by the Boot BOM), claims `iss`, `sub` (user id), `iat`, `exp`, `username`, `role`. Startup fails if `JWT_SECRET` is missing or shorter than 32 bytes. Lifetime is configurable (`JWT_EXPIRATION_MINUTES`, default 60). No refresh tokens.
- `JwtAuthenticationFilter`: validates the bearer token, then loads the user from the database on each request and requires `active = true`, so deactivating an account invalidates its existing tokens immediately.
- `SecurityConfig`: stateless sessions, CSRF disabled (header-token API, no cookies), form/basic login disabled, CORS delegated to the existing `CorsConfig` (explicit origins, no wildcard).
- `JsonSecurityErrorHandlers`: 401 `UNAUTHORIZED` and 403 `FORBIDDEN` in the same `{error:{code,message,details}}` shape as the rest of the API.
- Login (`AuthService.login`): lower-cased username lookup, BCrypt match (against a dummy hash for unknown users to flatten timing), one generic 401 `INVALID_CREDENTIALS` for unknown user, wrong password and deactivated account. Passwords and tokens are never logged.
- Frontend keeps the token **in memory only** (`authStore.ts`); nothing is written to `localStorage`/`sessionStorage`/cookies. A page reload therefore signs the user out.

## 3. USER AND ROLE MODEL

- Table `app_users` (V9): `id, username (unique, lower-case check), email (unique, nullable), display_name, password_hash, role (STRING, CHECK in ROLE_ADMIN/ROLE_REVIEWER), active, created_at, updated_at, version` (optimistic locking via `@Version`).
- `username` and `role` are `updatable = false` in the entity; there is no endpoint that changes a role, so nobody can promote themselves.
- Bootstrap (`AdminBootstrap`): creates the first ADMIN from `LEDGERLENS_ADMIN_USERNAME` / `LEDGERLENS_ADMIN_PASSWORD` (+ optional email, display name) only if that username does not exist. Password ≥ 10 characters. No defaults exist. An existing account is never modified.
- `POST /api/v1/admin/users`, `GET /api/v1/admin/users`, `PATCH /api/v1/admin/users/{id}/status` (ADMIN only). An admin cannot deactivate their own account (409). Creating/deactivating a user writes an audit event.

## 4. API SECURITY CHANGES

| Rule | Paths |
|---|---|
| Public | `GET /`, `GET /api/v1/health`, `GET /api/v1/health/ready`, `POST /api/v1/auth/login` |
| ADMIN | `/api/v1/admin/**`, `POST /api/v1/reviews/*/override` (also re-checked in the service) |
| Authenticated (ADMIN or REVIEWER) | everything else: upload, invoice details, extraction, document download, matching, validation, `/api/v1/reviews/**`, `/api/v1/auth/me`, `/actuator/**` |

Other changes: unreadable or mistyped request input now returns 400 `VALIDATION_ERROR` (previously a bad enum query parameter produced a 500); a PO/invoice lock timeout returns 409. The invoice PDF is only reachable with a token; responses expose no storage paths (the review response carries only `/api/v1/invoices/{id}/document`).

## 5. REVIEW QUEUE

`GET /api/v1/reviews/queue?decision=&search=&page=&size=&sort=asc|desc` — JPA `Specification`: optional decision filter, case-insensitive search over invoice number, extracted vendor name, vendor legal and display name (LIKE wildcards escaped), pagination (size capped at 100), sort by upload date (tie-break id). Returns invoice id, number, vendor, amount, currency, processing and decision status, upload date, plus `pendingReviewCount`.

`GET /api/v1/reviews/{id}` — DTO combining invoice with current (possibly corrected) values and line items, vendor, original extraction (fields, confidence, evidence, items), document URL, PO matching, validation, current and latest automated decision, `requiresRevalidation`, corrections and history. `GET /api/v1/reviews/{id}/history` returns review actions.

## 6. FIELD CORRECTION

`PATCH /api/v1/reviews/{id}/fields` with `{fieldName, invoiceItemId?, correctedValue, reason}`.

- **Allowlist** (`FieldCorrectionApplier`, the only code that touches invoice data from reviewer input): header `vendorId, invoiceNumber, invoiceDate, dueDate, currencyCode, purchaseOrderReference, subtotalAmount, taxAmount, shippingAmount, discountAmount, totalAmount`; line `description, itemCode, quantity, unitPrice, taxRate, taxAmount, lineSubtotal, lineTotal`. Everything else → 400 `FIELD_NOT_ALLOWED`. No generic property mapping.
- Typed parsing: `BigDecimal` (≤ 4 decimals, bounded), ISO `LocalDate`, 3-letter currency, length limits, tax rate 0–100, vendor must exist. A no-op correction is rejected (`NO_CHANGE`). Reason is mandatory.
- The line item must belong to the invoice (else 404 `INVOICE_ITEM_NOT_FOUND`).
- **Original extraction snapshot is never written**: `invoice_extraction_fields/items` are untouched. Current values change on `invoices`/`invoice_items`; original and corrected values are recorded in the new `invoice_field_corrections` table with reason, acting user id and timestamp, linked to a `FIELD_CORRECTED` row in `review_actions` plus an audit event.
- Allowed only while the invoice is `PENDING_REVIEW`; the decision stays `PENDING_REVIEW`.
- **Re-validation mechanism (documented, derived, no stored flag):** validation is stale when the latest `FIELD_CORRECTED` action is not older than the latest `VALIDATION_DECISION_EVALUATED` audit event. `requiresRevalidation` is returned by the API; approve is refused (409 `REVALIDATION_REQUIRED`) until validation is re-run. After a vendor or PO reference change the reviewer also re-runs matching (UI buttons provided).

## 7. APPROVAL / REJECTION

- `POST /reviews/{id}/approve` (optional comment) and `/reject` (mandatory non-blank reason). Both lock the invoice row (`SELECT … FOR UPDATE`), require `PENDING_REVIEW`, a completed (COMPLETED/PARTIAL) extraction and an existing validation evaluation; approve additionally requires no stale validation.
- Invalid transitions return 409 `INVALID_STATE_TRANSITION` (already approved/rejected, never validated, automatically REJECTED — only an admin override can change those). Repeating an action is refused.
- One transaction: state check → `decision_status` update → `review_actions` row (reviewer user id, name, username, comment, previous/new/automated decision) → audit event (`REVIEW_APPROVED`/`REVIEW_REJECTED`, actor type REVIEWER or ADMIN). No payment is initiated.
- Re-running validation on an invoice that already has a human APPROVED/REJECTED/OVERRIDDEN action is refused (409 `REVIEW_FINALIZED`), so a human decision is never silently replaced. This is the one change to Phase 5 behaviour.

## 8. ADMIN OVERRIDE

`POST /reviews/{id}/override` — ADMIN only (reviewer gets 403 from the filter chain, and the service re-checks). Mandatory reason; target `APPROVED` or `REJECTED`; the invoice must already have a decision (not `PENDING`) and the target must differ from the current decision. Writes an `OVERRIDDEN` review action whose details hold previous decision, new decision and the original **automated** decision, plus a `DECISION_OVERRIDDEN` audit event (actor type ADMIN). Earlier history rows and the original validation evaluation are untouched.

## 9. AUDIT HISTORY

Review history comes from `review_actions` (with `reviewer_user_id`, corrections joined via `review_action_id`); every action also has an `audit_events` row. `review_actions` and `invoice_field_corrections` are now append-only (triggers block UPDATE/DELETE, like `audit_events`). Pre-existing review rows without a user reference are preserved and shown with their stored reviewer name.

## 10. DATABASE MIGRATIONS

`V9__create_users_and_review_workflow.sql` (additive; V1–V8 untouched): `app_users`; `review_actions.reviewer_user_id` (nullable FK); `invoice_field_corrections`; append-only triggers for `review_actions` and `invoice_field_corrections`. (An index on `review_actions(invoice_id)` already existed from V6, so V9 does not recreate it — my first draft did and failed; PostgreSQL's transactional DDL left nothing half-applied and V9 was corrected before it ever succeeded.)

## 11. FRONTEND IMPLEMENTATION

New: `LoginPage`, `RequireAuth` (redirect to `/login`), `AuthContext`, `authStore` (in-memory token, expiry timer, cleared on any 401), `ReviewQueuePage` (pending count, decision filter, search, sort, paging), `ReviewPage`, `reviewService`. The API client now sends `Authorization: Bearer …`, and adds PATCH, JSON bodies and an authenticated blob download. The PDF is shown in an iframe from a blob URL (a plain link cannot carry the token); the old "View Original PDF" links on the Upload and Invoice Details pages were changed to authenticated opens. Sidebar has a "Review Queue" entry; the top bar shows the signed-in user, role and Sign out.

Role handling in the UI: the override panel is shown only to admins; approve/reject/correct are disabled unless the invoice is `PENDING_REVIEW`; approve is disabled while re-validation is required. All of this is also enforced by the backend.

## 12. SIX TEST RESULTS (`Phase6ReviewWorkflowTest`, PostgreSQL 16, real JWT logins, rolled back)

`Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`.

1. **Authentication** — valid login returns a three-part JWT, `Bearer`, 300 s expiry (test config), user id, username, display name, role, no password hash; `/auth/me` works; wrong password, unknown user → 401; blank fields → 400; a deactivated account cannot log in and its already-issued token stops working.
2. **Authorization** — `/`, `/health`, `/health/ready` public; invoices, document, extraction, matches, validation, review, history, `auth/me`, admin, upload → 401 with `UNAUTHORIZED` envelope; garbage token → 401; reviewer on admin endpoints → 403 `FORBIDDEN`; admin creates a user who can log in, deactivation blocks login, admin cannot deactivate self (409).
3. **Review queue** — filter by decision, search by invoice number and vendor name, pending count, details with vendor/extraction/matching/validation/document URL, no storage path in the response, bad enum → 400, unknown id → 404.
4. **Field correction** — header and line correction; current value changes; AI snapshot (`normalized_value 1100.00`, raw `1,100.00`) unchanged; correction row has original, corrected, reason, reviewer id; `FIELD_CORRECTED` action and audit event exist; other invoice's item → 404 and unchanged; missing reason, non-allowlisted fields (`decisionStatus`, `fileSha256`), bad number and bad date → 400; decision stays `PENDING_REVIEW`; approve before re-validation → 409 `REVALIDATION_REQUIRED`.
5. **Approve / reject** — approval persists decision, action (reviewer id, comment) and audit event; repeated approve/reject → 409 with no extra rows; re-validating a finalized invoice → 409; blank/missing reject reason → 400 and nothing changes; reject persists reason; automatically REJECTED invoice cannot be approved (409); never-validated invoice → 409; unknown → 404.
6. **Admin override** — reviewer → 403 and nothing changes; admin with blank/missing reason, invalid target → 400, same-decision → 409; admin override REJECTED→APPROVED succeeds; history shows previous REJECTED, new APPROVED, automated REJECTED, reason, admin username and id; the original validation event and the override audit event both exist; a second override adds a row (2 total).

Failures seen while developing these tests (all fixed, none hidden): `NOT_A_STATUS` query value returned 500 (added 400 handlers); a `Long` inside the `review_actions` JSON details came back as `Integer`, making Hibernate try to UPDATE an append-only row (store the id as text); my decimal helper dropped `.00` scale; my own V9 index duplicated an existing index.

## 13. EXISTING REGRESSION RESULTS

All 43 earlier tests pass. Two kinds of edits were needed to existing test files, and nothing was deleted or disabled: (a) four classes that call secured endpoints through MockMvc (`CorsAndExceptionHandlingTest`, `Phase3EndToEndScenariosTest`, `Phase5ValidationDecisionTest`, `PurchaseOrderMatchingIntegrationTest`) now run as an authenticated mock reviewer (`@WithMockUser(roles = "REVIEWER")`); (b) `Phase3EndToEndScenariosTest` asserted exactly 8 successful Flyway migrations; it now asserts 9 because V9 was added. A test `application.properties` supplies a test-only `JWT_SECRET`.

## 14. MAVEN BUILD RESULT

`.\mvnw.cmd clean verify` (output from the final full run):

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
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.integration.PurchaseOrderMatchingIntegrationTest
Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.ledgerlens.LedgerLensApplicationTests
Tests run: 49, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## 15. FRONTEND BUILD RESULT

`npm run build` (`tsc -b && vite build`): `✓ 1616 modules transformed. ✓ built in 3.08s`, no TypeScript errors.

## 16. SECURITY ASSESSMENT

**Live verification** (real backend started with environment variables, real HTTP; test accounts were deleted afterwards): the bootstrap admin was created from `LEDGERLENS_ADMIN_*`; public endpoints returned 200; invoices, document, review queue and admin endpoints returned 401 without a token; a wrong password and a garbage token returned 401; admin login returned a token (expiry 3600 s); a reviewer got 200 on the queue and 403 on admin users and on override; an admin override of a never-validated invoice returned 409; CORS preflight from `http://localhost:5173` was allowed and from `http://evil.example` returned 403; the backend log contained no password, token or hash. After a restart with a *different* bootstrap password the existing admin was left unchanged (original password still logged in, the new one got 401, one row).

Controls: BCrypt hashes; HS256 secret from the environment with a minimum length and no default; no hardcoded credentials; no public registration or role-change endpoint; role checks server-side; allowlisted correction fields; no entity binding from request bodies; append-only review history and audit tables; token kept in memory in the browser; explicit CORS origins.

## 17. KNOWN ISSUES AND SECURITY LIMITATIONS

- **Frontend not browser-tested.** It compiles and the endpoints it uses were exercised through MockMvc and live curl, but the UI itself (iframe PDF, editor, buttons) was not clicked through. There is no frontend test suite.
- No user-management UI (admin users are managed through the API only). Vendor correction takes a numeric vendor id because there is no vendor list/search API.
- No login rate limiting or account lockout. No refresh tokens, no token revocation list: a stolen token works until it expires (mitigated only by the per-request active-user check and the default 60 min lifetime). Single shared HS256 secret; rotating it invalidates all sessions.
- Any authenticated user can read any invoice and document (no per-invoice ownership/tenant model). A signed-out/reloaded page loses the session because the token is deliberately not persisted.
- `/actuator/**` now needs authentication; only `health` and `info` are exposed, and the unauthenticated health endpoints remain `/api/v1/health*`.
- Corrections are only accepted while `PENDING_REVIEW`; invoices the engine already APPROVED/REJECTED can only be changed by an admin override. Corrected values are not shown against the AI value for individual *line items* in the UI (the AI line items are in the API response and the corrections list shows original vs corrected).
- A correction whose value is numerically equal but formatted differently (e.g. `1080` vs `1080.00`) is recorded as a change.
- The two Phase 5A concurrent-test fixtures and earlier test data remain in the development database, as before.
- Live OCR (Tesseract) and live LLM extraction are still unverified; no real extracted invoice was reviewed end-to-end in the UI.
- Phase 6 does not add HTTPS, CSRF protection (not needed for bearer tokens held in memory), or password reset/change.

## 18. FILES CREATED AND MODIFIED

**Created (backend):** `config/SecurityProperties`, `security/{AuthenticatedUser, JwtService, JwtAuthenticationFilter, JsonSecurityErrorHandlers, SecurityConfig, AdminBootstrap}`, `auth/{AuthDtos, AuthService, AuthController, UserAdminController}`, `review/{ReviewDtos, FieldCorrectionApplier, ReviewQueryService, ReviewWorkflowService, ReviewController}`, `entity/{AppUser, InvoiceFieldCorrection}`, `enums/UserRole`, `repository/{AppUserRepository, InvoiceFieldCorrectionRepository}`, `db/migration/V9__create_users_and_review_workflow.sql`, test `integration/Phase6ReviewWorkflowTest`, `src/test/resources/application.properties`.

**Modified (backend):** `pom.xml` (`spring-boot-starter-security`, `spring-security-oauth2-jose`, test `spring-boot-starter-security-test`), `application.yml`, `.env.example`, `entity/ReviewAction` (`reviewer_user_id`), `repository/{InvoiceRepository, ReviewActionRepository}`, `validation/InvoiceValidationService` (finalized-review guard), `exception/GlobalExceptionHandler` (400 handlers), four existing test classes (mock user) and one assertion (9 migrations).

**Created (frontend):** `context/AuthContext.tsx`, `services/{authStore, reviewService}.ts`, `routes/RequireAuth.tsx`, `pages/{LoginPage, ReviewQueuePage, ReviewPage}.tsx`.
**Modified (frontend):** `services/{apiClient, invoiceService}.ts`, `types/index.ts`, `App.tsx`, `routes/AppRoutes.tsx`, `components/layout/{Sidebar, Topbar}.tsx`, `pages/{InvoiceDetailsPage, UploadInvoicePage}.tsx`.

Earlier phase reports are untouched.

## 19. PHASE 7 READINESS

The backend gives a secured, auditable review loop with persisted decisions and history. Before building analytics on top: browser-test the review UI with real extracted invoices (requires Tesseract and an AI key), decide whether to add rate limiting/lockout and token revocation, add vendor and invoice list/search APIs, and consider per-invoice access rules if multiple teams will share the system. Awaiting external review; Phase 7 has not been started.
