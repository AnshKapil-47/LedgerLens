# LedgerLens — Phase 8 End-to-End Testing, Security Hardening & Reliability Report

> **Date:** 2026-11-29
> **Status:** Complete, with one explicit gap: **live OCR and live LLM extraction could not be verified** (no Tesseract, no AI credentials). Everything else listed below was executed; the five different kinds of evidence are kept apart in this report.

| Kind of verification | Result |
|---|---|
| Automated tests (Maven, PostgreSQL 16) | **65 / 65 pass** (55 earlier + 10 new in 5 Phase 8 scenarios) |
| Frontend production build | passes (1619 modules) |
| Browser verification (real Edge, real app + backend + DB) | **13 / 13 steps pass**, 14 real screenshots |
| Live API verification (real server over HTTP) | performed; results in §23 |
| Live OCR / LLM verification | **blocked** — not configured; nothing fabricated |
| Performance measurements | small controlled dataset only (5 000 invoices); **not a load test** |

---

## 1. EXECUTIVE SUMMARY

- The complete workflow (upload → extraction → matching → validation → automated decision → review → correction → re-validation → approval → dashboard → audit trail) works end to end, both as an automated Java test and in a real browser against a real server and database. The AI provider is a deterministic stand-in in both; no decision is ever inserted by a test.
- **Hardening added:** login rate limiting (429 + `Retry-After`), token revocation with `POST /auth/logout` (migration V11), a bounded PDF-extraction memory guard, JSON error responses for 405/415/413/missing-parameter cases, and exposure of `Retry-After` to the browser.
- **Defects found and fixed (all reproduced or measured first):**
  1. PDF memory amplification — a 12 MB PDF (within every upload limit) drove the JVM from 91 MB to **3.3 GB** (its maximum); now refused in ~1 s with a peak of ~198 MB.
  2. N+1 queries in the review queue — **18 SQL statements for 15 rows → 3**.
  3. A legitimate PDF with a very long filename was rejected because truncation removed the `.pdf` extension before the extension check.
  4. Several framework HTTP errors (wrong verb, wrong media type, multipart problems, missing parameter) fell through to the generic 500 handler (by code inspection; now 405/415/413/400 with the standard error body).
  5. Missing `<link rel="icon">` caused a 404 for `/favicon.ico` on every page load (found by the browser run).
  6. The sidebar scrolled away on long pages, leaving an empty dark column (found by viewing the screenshots).
- **Test data safety:** all automated and browser tests now run against dedicated databases (`ledgerlens_test`, `ledgerlens_e2e`, `ledgerlens_perf`). The development database was verified untouched (37 invoices, 0 users, still at V10).
- **Not verified:** live Tesseract OCR, live LLM extraction, Firefox/Safari, behaviour under real load, multi-instance deployment.

## 2. EXISTING ARCHITECTURE INSPECTED

Read: all previous phase reports; `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `AuthService`; `InvoiceUploadController`, `DocumentValidationService`, `LocalDocumentStorageService`, `InvoiceDocumentController`; `PdfTextExtractionService`, `InvoiceExtractionOrchestrator`, `OpenAiCompatibleExtractionClient`; `AsyncConfig`; `GlobalExceptionHandler`; Flyway V1–V10; `InvoiceValidationService`, `PurchaseOrderRepository` (locks), `ReviewWorkflowService`, `ReviewQueryService`, `DashboardQueryRepository`; the existing tests; `application.yml`.

Observed facts that shaped the work: uploads are stored under `./data/uploads/<yyyy>/<mm>/<uuid>.pdf` (outside the frontend tree, gitignored); extraction runs on a 2–4 thread executor with a 25-slot queue (rejections become an "executor queue full" failure); HikariCP pool 10; OCR timeout 30 s; AI timeout 45 s with 1 retry; multipart limits 20 MB / 22 MB.

## 3. COMPLETE WORKFLOW VERIFICATION

**Automated (Scenario 1, `Phase8CompleteWorkflowTest`, PostgreSQL 16).** Real HTTP layer, JWT, async extraction thread, PDFBox, evidence verification, persistence; only the external AI call is stubbed (`@MockitoBean InvoiceExtractionClient`). Database state is asserted at each stage:

| # | Step | Verified in the database / response |
|---|---|---|
| 1 | Admin logs in | JWT issued |
| 2–4 | Upload real PDF, validate, store, create records | `file_sha256` = SHA-256 of the bytes; `storage_key` matches `yyyy/mm/<uuid>.pdf`; stored file byte-identical; invoice + processing run exist |
| 5–7 | PDFBox text → AI JSON → persistence | run `SUCCEEDED`, invoice `COMPLETED`, number + normalized number, 1 line item, 8 extraction fields with `evidence_verified`, AI total kept as `1100.0000` |
| 8 | Matching | vendor resolved, 1 `invoice_po_matches` row |
| 9–10 | Validation + automated decision | `PENDING_REVIEW` (wrong total, onboarding-pending vendor); 14 `validation_checks` rows |
| 11–12 | Reviewer queue, detail, PDF | invoice in queue; AI evidence in detail; downloaded PDF bytes equal the upload |
| 13–14 | Correction, then re-validation | approve blocked (409) until re-validation; AI extraction row unchanged |
| 15 | Approval | decision `APPROVED` |
| 16 | Dashboard | summary 1 approved / 0 pending; recent list, trends and processing analytics agree |
| 17 | History + audit | review actions `[APPROVED, FIELD_CORRECTED]`; audit events in exact order `INVOICE_UPLOADED, INVOICE_EXTRACTION_COMPLETED, PO_MATCHING_EXECUTED, VALIDATION_DECISION_EVALUATED, FIELD_CORRECTED, VALIDATION_DECISION_EVALUATED, REVIEW_APPROVED`; 1 correction row |

**Browser (Scenario 6, §4):** the same journey through the UI with 17 real PDFs uploaded through the real pipeline; the extraction provider is `e2e/mock-ai-server.mjs`, an OpenAI-compatible HTTP stub, so the real `OpenAiCompatibleExtractionClient` (HTTP, prompt, response parsing, evidence check) is exercised. A deliberately failing provider response produces a genuine `AI_PROVIDER_ERROR` failed run.

## 4. BROWSER VERIFICATION (actual browser, separate from Maven)

- **Browser:** Microsoft Edge 158.0.4370.45 (system-installed), headless, via a **zero-dependency Chrome DevTools Protocol driver** (`e2e/lib/browser.mjs`).
- **Why not Playwright:** `npm install` of `@playwright/test` failed repeatedly; `registry.npmjs.org` refuses the TLS handshake from this machine (`curl: (35) schannel: failed to receive handshake`) while Maven Central, example.com and an npm mirror respond. I did **not** switch to an unofficial third-party mirror without approval. Playwright files that could not be executed were deleted rather than shipped. Consequence: a custom driver is less battle-tested than Playwright (clicks are `element.click()` rather than synthesized mouse events; Chromium family only).
- **Stack:** isolated E2E database `ledgerlens_e2e`, backend on :8100 (its own jar, own upload directory, test-only credentials), mock AI on :8199, Vite dev server on :5180.
- **Result (final run, after all backend changes):** `13/13 steps passed (browser: Edg/158.0.4370.45)`.

| Checked | How |
|---|---|
| Login page loads; invalid login shows "Invalid username or password"; stays on /login | DOM + exactly one deliberate 401 |
| Protected routes redirect (6 routes); valid login returns to the requested page | URL assertions |
| Dashboard loads real API data, KPI numbers equal the API; USD currency card; trend chart (4 SVG series) and decision donut render; processing/exception panels; forced AI failure shows `AI_PROVIDER_ERROR` | DOM + API cross-check |
| Dashboard filters: decision, vendor, reset; invalid range blocked client-side with a message; pagination (10/page, page 2 differs), search, link to details | DOM |
| Upload page: stage file, **Upload & Extract**, status → SUCCEEDED/COMPLETED, extracted invoice number shown, PDF opens from an authenticated `blob:` URL | DOM + request headers |
| Review queue lists real PENDING_REVIEW rows; review page loads | DOM |
| **PDF preview with authentication:** the document `GET` carried `Authorization: Bearer …`, returned 200 `application/pdf`, iframe `src` is a `blob:` URL, and the PDF visibly renders (screenshot 07) | network log + screenshot |
| Extracted fields, AI original value, confidence, "verified" evidence | DOM |
| Correction form: reason mandatory (save disabled), banner "Fields were corrected after the last validation", approve disabled until Run validation, then approve → APPROVED; correction list shows ~~1100.0000~~ → 1080.00; history shows APPROVED + FIELD_CORRECTED | DOM + API |
| Reject needs a reason; override control hidden from reviewers, visible to admin; override needs a reason; reviewer gets 403 on override/admin API | DOM + API |
| Dashboard reflects the final decisions (incl. reviewer-rejected then admin-overridden invoice) | DOM + API |
| Sign out calls `POST /auth/logout` (204), returns to /login, **an API-obtained token of the same user is also revoked** (401); route guard re-redirects | network log + API |
| Login rate limit: 6 wrong attempts → message "Too many failed attempts. Please try again in 158 seconds." | DOM + screenshot |
| **No uncaught page errors, no console errors, no unexpected failed HTTP responses** in any step (a check applied to every step) | CDP events |
| **No horizontal overflow** on login, dashboard, review queue, review page and upload at **1280, 1024, 768 and 390 px** | `scrollWidth − clientWidth ≤ 1` |

**Screenshots (real, captured by the run)** in `docs/phase-reports/phase8-screenshots/`: `01-login`, `02-login-invalid`, `03-dashboard`, `04-dashboard-filtered`, `05-upload-result`, `06-review-queue`, `07-review-page` (PDF rendered), `08-correction-saved`, `09-approved`, `10-admin-override`, `11-dashboard-final`, `12-mobile-dashboard`, `13-mobile-review`, `14-rate-limited`. I viewed `03`, `07`, `09`, `13`, `14`; these revealed defects 5 and 6 above and an early-capture artefact (the PDF viewer had not drawn yet), fixed by a short wait.

**Browser findings fixed:** missing favicon link (404 on every page); sidebar not sticky.
**Observed, by design, not changed:** a full page reload signs the user out (the JWT is deliberately kept in memory only). The script therefore navigates client-side after login.

## 5. AUTHENTICATION SECURITY ASSESSMENT

| Control | Status |
|---|---|
| Passwords | BCrypt; timing equalised for unknown usernames; one generic 401 for unknown user / wrong password / deactivated account |
| JWT | HS256, secret from environment (≥ 32 bytes enforced at startup), issuer checked, expiry enforced, **version claim `tv` required** |
| Rejected tokens (tested, all 401) | empty, malformed, truncated, extra suffix, tampered payload, `alg: none`, wrong secret, expired, wrong issuer, missing `tv`, `tv` mismatch, unknown user id, deactivated user, `Basic` scheme |
| Error bodies | uniform envelope; do not say *why* a token failed |
| Logging | no passwords, tokens or hashes in any server log (grep of E2E, perf and mock logs: 0 matches) |
| Remaining gaps | no refresh tokens; fixed 60 min lifetime; no password change/reset; no MFA; HS256 shared secret |

## 6. AUTHORIZATION ASSESSMENT

Verified by tests (Scenario 3) and live HTTP:
- **401** without a token on 14 GET and 7 POST protected routes (invoices, document, extraction, matches, validation, reviews, dashboard, admin, `/actuator/*`, upload, logout); **public** only `/`, `/api/v1/health`, `/health/ready`.
- **REVIEWER** → 403 on every `/admin/**` call and on `override`; 200 on queue, dashboard, invoices. **ADMIN** → 200 on admin; override passes authorization (409/404 on business state, not 403).
- Documents: 401 without/with an invalid token; unknown id → 404; no storage path in any JSON.
- **Mass assignment:** extra JSON properties (`decisionStatus`, `id`, `fileSha256`, `storageKey`, `role`, `active`, `tokenVersion`, `passwordHash`) are ignored; DB values unchanged; reviewer corrections go only through the field allowlist.
- **SQL injection:** all dashboard/queue values are bound parameters; hostile search text (`'; DROP TABLE invoices; --`, `%`, `_`) is inert (Phase 7 + Phase 8 tests).
- **CORS:** configured origin echoed exactly (never `*`); `http://evil.example`, another port, `null`, and the https variant → 403 without CORS headers (tests + live preflight).
- **Input validation / errors:** bad enum, type, date, malformed JSON → 400; wrong verb → 405; wrong media type → 415; oversize upload → 413; no stack trace, class name, SQL or file path in any error body (asserted on five error bodies; the server log, not the client, holds stack traces).
- **IDOR / tenancy:** the application is a **single-company workspace**. Any authenticated user can read any invoice, document or vendor aggregate. **Cross-tenant isolation is not implemented** and was not added (out of scope, per the brief).

## 7. LOGIN RATE LIMITING

`LoginRateLimiter` (in-memory, bounded): failed attempts are counted per normalized **username** (default 5) and per **client IP** (default 30) in a fixed window (default 300 s); configuration `LOGIN_MAX_FAILED_PER_USERNAME`, `LOGIN_MAX_FAILED_PER_IP`, `LOGIN_RATE_WINDOW_SECONDS`.
- Over the limit → **HTTP 429**, `Retry-After: <seconds>`, body `RATE_LIMITED` (identical for existing and non-existing usernames — tested by comparing the bodies); checked **before** the password is verified, so a correct password cannot be confirmed while limited.
- **No permanent lockout:** the window expires (tested: after 2.3 s the correct password logs in); a successful login clears the username counter; no account state is written.
- Memory bounded (10 000 keys, LRU eviction).
- UI shows "Too many failed attempts. Please try again in N seconds." (`Retry-After` is exposed through CORS).
- **Limitations:** state is per JVM — with several instances each keeps its own counters (use a shared store or gateway limit). The IP is the TCP peer address; `X-Forwarded-For` is deliberately not trusted, so behind a reverse proxy all users share one IP until the proxy setup is designed. An attacker flooding many distinct keys can evict counters. Key eviction and the IP limit have no dedicated test.

## 8. TOKEN REVOCATION

Migration **V11**: `app_users.token_version INTEGER NOT NULL DEFAULT 0`. New JWTs carry `tv`; the filter requires `tv == app_users.token_version` and `active`. `POST /api/v1/auth/logout` runs an atomic `UPDATE … token_version = token_version + 1` and writes a `USER_LOGGED_OUT` audit event; the frontend sign-out calls it first, then clears the in-memory token (even if the call fails).
Tested: after logout the used token and every earlier token of that user are 401; other users unaffected; a new login works; version counts 1, 2 after two logouts; each logout audited; deactivation immediately invalidates tokens. Verified in the browser and live.
**Upgrade note:** tokens issued before this version have no `tv` claim and are rejected, so existing sessions end and users sign in again. Logout revokes **all** sessions of that user, not just the current device.

## 9. DOCUMENT UPLOAD SECURITY

| Check | Result |
|---|---|
| Extension, declared MIME type | `.txt`, `.pdf.exe`, `text/html` → 400 (`INVALID_FILE_EXTENSION`, `INVALID_CONTENT_TYPE`) |
| Magic bytes | text posing as PDF → `INVALID_PDF_SIGNATURE` |
| Structure | `%PDF-` header with junk body → `CORRUPT_PDF`; empty → `EMPTY_FILE` |
| Encrypted PDF | `PDF_ENCRYPTED` |
| Page limit | 4 pages vs limit 3 → `PAGE_LIMIT_EXCEEDED` |
| Size | over the configured limit → 413 `FILE_TOO_LARGE`; **live**: a 21 MB upload to the real server → 413 JSON (multipart limit) |
| Filenames | `../../evil.pdf`, `..\..\evil.pdf`, `/etc/passwd.pdf`, `C:\Windows\…`, `a b<c>\|d?.pdf`, NUL byte, RTL-override Unicode, `.pdf`, 300-char name → all neutralised to `[A-Za-z0-9._-]{1,200}`; no file created outside the storage root |
| **Defect fixed** | a 300-character name lost its `.pdf` suffix when truncated and was wrongly rejected; truncation now preserves the extension |
| Storage | UUID-based key `yyyy/mm/<uuid>.pdf`, path-traversal guard, atomic write, outside the frontend tree and gitignored; no storage path in any response |
| Integrity | SHA-256 stored and equals the hash of the uploaded bytes; stored bytes identical |
| Authenticated download | 401 without/invalid token; 200 returns the exact bytes; `application/pdf`; `Content-Disposition: inline; filename=<sanitized>`; `X-Content-Type-Options: nosniff`; `Cache-Control` contains `no-store` |
| Failure keeps the original | with the AI provider failing, run `FAILED` (`AI_UNAVAILABLE`), invoice row, stored file and download all intact |
| **Defect fixed — memory guard** | see §12 (`PDF_TOO_COMPLEX`) |

## 10. DATABASE AND TRANSACTION INTEGRITY

All below are automated (Scenario 5 plus earlier phases) on committed data:
- **Concurrent validation:** 5 rounds, two invoices validated at the same time over HTTP against a PO that fits one → exactly one `APPROVED` and one `PENDING_REVIEW` every round; PO totals unchanged. (The deterministic lock-held-open proof from Phase 5A also still passes.)
- **Repeated matching:** 3 runs → still 1 header match and 1 line match.
- **Repeated validation:** 3 runs → the same 14 `validation_checks` ids (updated in place).
- **Human decisions cannot be silently changed:** after approval, re-validation → 409, reject → 409, approve → 409, correction → 409; matching leaves the decision alone; only an admin override changes it, and history only grows (`OVERRIDDEN, APPROVED, FIELD_CORRECTED`).
- **Corrections preserve the AI extraction** (same row count and values).
- **Append-only:** `UPDATE`/`DELETE` on `audit_events`, `review_actions`, `invoice_field_corrections` and `DELETE` on `processing_runs` are all rejected by the database (7 statements, each throws).
- **Rollback on unexpected failure:** a real database-level failure (a temporary trigger on `audit_events`, removed in `finally`) during approval → HTTP 500 with a generic body, decision still `PENDING_REVIEW`, no `APPROVED` review action, no audit row — the whole action rolled back.
- **Migrations:** V1–V10 untouched; V11 added; all three isolated databases migrated V1→V11 from scratch with 0 failed migrations.
- Indexes (inspected): the only gap found for the dashboard (`invoices.created_at`) was already closed by V10; EXPLAIN shows the exceptions query uses hash joins on in-memory data and a narrow date filter uses `idx_invoices_created_at` (index-only scan).

## 11. OCR AND LIVE AI VERIFICATION STATUS — **BLOCKED**

Configuration check (presence only; secrets are never printed):

| Setting | State |
|---|---|
| `TESSERACT_PATH`, `TESSDATA_PATH`, `OCR_LANGUAGE` | not set; **no Tesseract binary found** (`where tesseract` finds nothing; `C:\Program Files\Tesseract-OCR` absent) |
| `AI_API_KEY`, `AI_API_BASE_URL`, `AI_MODEL` | not set; no `.env` file |

Therefore the requested live tests were **not run**: digital invoice through PDFBox + real LLM, scanned PDF through Tesseract + real LLM, inspection of real extracted fields/line items/evidence/source pages. **No result for them is claimed.**
What *was* verified instead: PDFBox text extraction on real generated PDFs; the real HTTP AI client against a local OpenAI-compatible stub (success, provider 500 → `AI_PROVIDER_ERROR`, outage → `AI_UNAVAILABLE`); evidence verification against PDF text; the existing mock-based OCR/AI integration tests; `OCR_UNAVAILABLE` / `AI_CREDENTIALS_MISSING` failure paths (earlier phases). Extraction **quality** on real invoices remains unknown.

## 12. PERFORMANCE OBSERVATIONS (small controlled dataset; not a load test)

Dataset (`ledgerlens_perf`, synthetic, deterministic): 5 000 invoices, 40 vendors, 6 500 processing runs, 63 000 validation checks. Real HTTP, authenticated, 1 warm-up + 5 timed requests, one client, backend with `-Xmx512m`:

| Endpoint | min | median | max |
|---|---|---|---|
| dashboard/summary (default 30 days) | 16 ms | 19 ms | 40 ms |
| dashboard/summary (full year) | 16 | 18 | 38 |
| dashboard/decision-analytics | 11 | 13 | 34 |
| dashboard/invoice-trends | 13 | 16 | 34 |
| dashboard/processing-analytics | 15 | 17 | 18 |
| dashboard/exceptions | 63 | 64 | 84 |
| dashboard/recent-invoices (size 10 / search / page 200) | 13 / 19 / 14 | 14 / 22 / 15 | 23 / 26 / 23 |
| dashboard/summary (vendor + decision) | 11 | 12 | 31 |
| reviews/queue (PENDING_REVIEW, size 20) | 18 | 19 | 23 |
| reviews/queue (search) | 19 | 21 | 40 |
| reviews/{id} (detail) | 23 | 27 | 45 |

`EXPLAIN ANALYZE` of the exceptions query: execution 26.6 ms, ~1 165 shared buffer hits, all in memory.

**N+1 check (Hibernate statistics, 15 rows with 15 different vendors):** review queue used **18 statements before** the fix (vendor loaded lazily per row) and **3 after** (vendor fetch-joined in the page query; the paging COUNT query uses a plain join). Dashboard recent-invoices uses plain SQL: its only JPA statement is the authentication user lookup.

**Upload memory (measured):** a single valid PDF of 12.1 MB containing ~10 million glyphs (within the 20 MB / 25-page limits) raised JVM heap use from 91 MB to **3.3 GB** (maximum 4 GB) during PDFBox extraction — PDFBox allocates an object per glyph. A few such uploads could exhaust the heap. **Fixed:** extraction counts glyphs and aborts past `app.pdf.max-glyphs-per-document` (default 400 000, env `PDF_MAX_GLYPHS_PER_DOCUMENT`). Same file after the fix: HTTP 202 in 0.38 s, run `FAILED` in ~1 s with `PDF_TOO_COMPLEX`, sampled peak heap **198 MB**, original file kept (download 200). Covered by an automated test (limit lowered to 2 000, a dense 6 000-glyph PDF). The default 400 000 is not tuned on a real invoice corpus. The upload itself still buffers the whole file (`file.getBytes()`, ≤ 20 MB) and PDFBox loads it again, so worst-case upload memory is a small multiple of 20 MB per concurrent request.

**Limits inspected (no change):** extraction executor 2–4 threads / queue 25 / abort-on-full → clean `EXECUTOR_QUEUE_FULL` failure; Hikari max 10, connection timeout 5 s; OCR timeout 30 s; AI timeout 45 s, 1 retry; PO/invoice row-lock wait 10 s → 409. Not measured: concurrent upload throughput, OCR cost, real AI latency, anything at production volume.

## 13. SIX TEST SCENARIO RESULTS

| # | Scenario | Where | Result |
|---|---|---|---|
| 1 | Complete workflow | `Phase8CompleteWorkflowTest` (Maven) | 1 test pass |
| 2 | Authentication security | `Phase8AuthSecurityTest` (Maven) | 3 tests pass: rate limit/no enumeration/recovery; logout + deactivation; 16 rejected token variants |
| 3 | Role authorization | `Phase8AuthorizationTest` (Maven) | 2 tests pass: role matrix, documents, mass assignment; CORS, validation, error hygiene |
| 4 | Document security | `Phase8DocumentSecurityTest` (Maven) | 1 test pass (9 rejection cases, 9 hostile filenames, authenticated retrieval, failure keeps original, memory guard) |
| 5 | Financial and review reliability | `Phase8ReliabilityTest` (Maven) | 3 tests pass: idempotency + human-decision protection + append-only + rollback; 5-round concurrency; N+1 |
| 6 | Dashboard and browser | `e2e/tests/e2e.mjs` (**separate run**) | 13 / 13 steps pass |

Problems met while building these tests (not hidden): the extension-truncation defect and the N+1 were found by scenarios 4 and 5; a first run of scenario 1 failed because I expected `1100.00` while the application stores `1100.0000`; my browser script initially failed 10 of 13 steps because full page loads drop the in-memory token, labels are CSS-uppercased, and preflight requests matched my lookups — all script issues, fixed; none required weakening an assertion.

## 14. EXISTING REGRESSION RESULTS

All 55 earlier tests pass; none deleted or disabled. One configuration change affects them: they now run against the dedicated `ledgerlens_test` database and `target/test-uploads` instead of the development database (see `src/test/resources/application.properties`).

## 15. MAVEN BUILD RESULT

`.\mvnw.cmd clean verify` (final run, after all code changes):

```
Tests run: 3, Failures: 0 -- AiExtractionClientAndValidatorTest
Tests run: 3, Failures: 0 -- HealthControllerTest
Tests run: 1, Failures: 0 -- RootControllerTest
Tests run: 2, Failures: 0 -- DocumentValidationAndStorageTest
Tests run: 3, Failures: 0 -- PdfBoxAndOcrServiceTest
Tests run: 2, Failures: 0 -- DatabaseHealthServiceTest
Tests run: 2, Failures: 0 -- CorsAndExceptionHandlingTest
Tests run: 6, Failures: 0 -- DatabasePersistenceAndIntegrityTest
Tests run: 3, Failures: 0 -- FlywaySchemaVerificationTest
Tests run: 4, Failures: 0 -- Phase3EndToEndScenariosTest
Tests run: 2, Failures: 0 -- Phase5aReliabilityTest
Tests run: 6, Failures: 0 -- Phase5ValidationDecisionTest
Tests run: 6, Failures: 0 -- Phase6ReviewWorkflowTest
Tests run: 6, Failures: 0 -- Phase7DashboardTest
Tests run: 2, Failures: 0 -- Phase8AuthorizationTest
Tests run: 3, Failures: 0 -- Phase8AuthSecurityTest
Tests run: 1, Failures: 0 -- Phase8CompleteWorkflowTest
Tests run: 1, Failures: 0 -- Phase8DocumentSecurityTest
Tests run: 3, Failures: 0 -- Phase8ReliabilityTest
Tests run: 5, Failures: 0 -- PurchaseOrderMatchingIntegrationTest
Tests run: 1, Failures: 0 -- LedgerLensApplicationTests
Tests run: 65, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## 16. FRONTEND BUILD RESULT

`npm run build` (`tsc -b && vite build`): `✓ 1619 modules transformed.` `✓ built in 3.76s`, no TypeScript errors.

## 17. BROWSER TEST RESULT (separate run)

```
browser: Edg/158.0.4370.45
 1. Login, invalid login, route protection           PASS
 2. Dashboard with real data (3 steps)               PASS PASS PASS
 3. Upload                                           PASS
 4. Review workflow (3 steps)                        PASS PASS PASS
 5. Responsive layout 1280 / 1024 / 768 / 390 px     PASS PASS PASS PASS
 6. Sign out and rate limiting                       PASS
13/13 steps passed  (browser: Edg/158.0.4370.45)
```
(The first two runs of this suite passed 0 of 13 and then 3 of 13 steps — script problems and the two application defects described in §4 — before it reached 13 of 13. The table above is the final run, on the final build.)

## 18. FILES CREATED AND MODIFIED

**Backend created:** `exception/TooManyRequestsException`, `security/LoginRateLimiter`, `db/migration/V11__add_user_token_version.sql`, tests `Phase8TestBase`, `Phase8CompleteWorkflowTest`, `Phase8AuthSecurityTest`, `Phase8AuthorizationTest`, `Phase8DocumentSecurityTest`, `Phase8ReliabilityTest`.
**Backend modified:** `entity/AppUser`, `repository/{AppUserRepository, …}`, `security/{JwtService, JwtAuthenticationFilter}`, `auth/{AuthService, AuthController}`, `config/{SecurityProperties, CorsConfig, PdfProperties}`, `exception/GlobalExceptionHandler`, `document/{DocumentValidationService, PdfTextExtractionService}`, `review/ReviewQueryService`, `controller/InvoiceDocumentController` (stale comment), `dashboard/ExceptionCatalog`, `application.yml`, `.env.example`, `src/test/resources/application.properties` (dedicated test DB).
**Frontend modified:** `services/apiClient.ts` (Retry-After), `context/AuthContext.tsx` (logout API), `pages/LoginPage.tsx` (429 message), `components/layout/{Topbar, Sidebar}.tsx`, `index.html` (favicon).
**Created outside backend/frontend:** `e2e/` (README, `lib/browser.mjs`, `tests/e2e.mjs`, `mock-ai-server.mjs`, `make-pdf.mjs`, `seed.sql`, `perf-seed.sql`, `package.json`), `docs/phase-reports/phase8-screenshots/` (14 PNG), this report, `.claude/CLAUDE.md` update.

## 19. FLYWAY MIGRATIONS ADDED

`V11__add_user_token_version.sql` — one additive column. V1–V10 untouched. **V11 has not yet been applied to the development database** (it applies on the next start of the application against it); it has been applied to the three isolated databases.

## 20. KNOWN ISSUES AND LIMITATIONS

- **Live OCR/LLM unverified** (§11). Real extraction quality, real provider error behaviour and OCR memory/time are unknown.
- **Browser coverage:** one browser (Edge/Chromium, headless), custom driver, synthetic clicks, no keyboard-navigation or accessibility audit, no visual-regression baseline, no mobile *device* emulation beyond viewport size. The PDF viewer rendering was confirmed visually in screenshots 07 and 13.
- A full page reload signs the user out (in-memory token by design).
- Rate limiter is single-instance and proxy-unaware (§7); logout revokes all of a user's sessions.
- Glyph limit default (400 000) not tuned on real invoices; a legitimate very dense document would fail as `PDF_TOO_COMPLEX` (configurable).
- Numbers in the review table show JSON number formatting for current values (`1000`) next to the stored AI string (`1000.0000`) — cosmetic.
- `processing-runs` responses include the stored error message; the OCR message names the configured executable path (low sensitivity, authenticated users only).
- Review-queue and dashboard search use `LIKE '%…%'` without a trigram index — fine at the tested size, not at very large volume.
- Test databases accumulate data across runs (`ledgerlens_test` 146 invoices, `ledgerlens_e2e` 70 at the end of this session) because audit/processing tables are delete-protected by design; they were not dropped.
- Performance numbers are single-client and from a synthetic dataset; no concurrency/load test, no production-scale claim.
- Maven fixtures use unique names/hashes; the non-transactional tests commit data.

## 21. SECURITY RISKS REMAINING

1. **No multi-tenant isolation** — any signed-in user sees all invoices/documents/aggregates.
2. **Rate-limit weaknesses** under multi-instance deployment or reverse proxies; eviction flooding.
3. **No refresh tokens / MFA / password change**; shared symmetric JWT secret (rotation signs everyone out).
4. **No CSP or HSTS/HTTPS enforcement** configured by the application (Spring Security default headers are present: `X-Content-Type-Options`, `X-Frame-Options`, `Cache-Control`); TLS termination is out of scope.
5. **Real LLM/OCR trust boundary untested:** prompt-injection resistance of the real model is untested (the prompt instructs the model to ignore embedded instructions; decisions never depend on LLM output, only on deterministic rules).
6. Uploaded PDFs are parsed by PDFBox/Tesseract — a parser vulnerability would be exploitable by any authenticated user; mitigated by size/page/glyph limits, not by sandboxing.
7. Dependencies were not scanned for known vulnerabilities in this phase.

## 22. PHASE 9 READINESS

The application is functionally complete and, within the verified scope, hardened and consistent. Before a real deployment: obtain Tesseract and an AI key and run the blocked live verification on a representative invoice set (and tune the glyph limit); decide tenant model and reverse-proxy/IP handling; add TLS/CSP; run a real load test; scan dependencies; decide on token lifetime/refresh. Awaiting external review; **Phase 9 has not been started.**

## 23. ACTUAL EVIDENCE AND COMMAND OUTPUTS

### 23.1 Automated tests — see §15 (`BUILD SUCCESS`, 65 tests).

### 23.2 Live API verification (real server, isolated E2E stack, real HTTP)
```
me: 200
21 MB (limit 20 MB): {"error":{"code":"FILE_TOO_LARGE",...}} [413]
3 MB zero bytes:     {"error":{"code":"INVALID_PDF_SIGNATURE",...}} [400]
DELETE /invoices/1 -> 405   POST /auth/login text/plain -> 415   /reviews/queue?decision=BOGUS -> 400
CORS preflight Origin http://127.0.0.1:5180 -> 200, Access-Control-Allow-Origin: http://127.0.0.1:5180,
   Access-Control-Expose-Headers: Retry-After, Access-Control-Allow-Credentials: true
CORS preflight Origin http://evil.example -> 403 (no Access-Control-Allow-Origin)
logout: 204   me-after-logout: 401
rate limit: attempts 1-5 -> 401, attempt 6 -> 429, Retry-After: 300,
   body {"error":{"code":"RATE_LIMITED","message":"Too many failed login attempts. Try again later.","details":null}}
secrets in backend log (passwords / JWTs / hashes): 0
```

### 23.3 Memory guard, measured on the real server (same 12 139 476-byte PDF)
```
BEFORE: upload HTTP 202; run FAILED(AI_INPUT_TOO_LARGE) after 17 s; heap used 91 MB -> 3 348 MB (max heap 4 130 MB)
AFTER : upload HTTP 202 in 0.38 s; run FAILED(PDF_TOO_COMPLEX) after ~1 s; peak sampled heap 198 MB; document download 200
```

### 23.4 Data safety (checked after all runs)
```
ledgerlens      (development): invoices=37 app_users=0 review_actions=0 audit_events=84 latest_migration=V10   <- untouched
ledgerlens_test : invoices=146 latest_migration=V11 failed_migrations=0
ledgerlens_e2e  : invoices=70  latest_migration=V11 failed_migrations=0
ledgerlens_perf : invoices=5000 latest_migration=V11 failed_migrations=0
```
Test credentials (`e2e-admin`, `e2e-reviewer`, `perf-admin`) exist only in the isolated databases. No persistent Docker volume was touched; no database was dropped; no truncate/delete was run on audit or review tables.

### 23.5 Performance — see §12 (measured values).

### 23.6 npm registry block (why no Playwright)
```
curl https://registry.npmjs.org/vite -> curl: (35) schannel: failed to receive handshake, SSL/TLS connection failed
curl https://repo.maven.apache.org/maven2/ -> HTTP 200   curl https://example.com -> HTTP 200
npm install @playwright/test -> ECONNRESET on every retry
```
