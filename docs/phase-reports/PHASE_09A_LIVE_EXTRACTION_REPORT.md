# Phase 9A — Live OCR & Real LLM Extraction Verification

> **SUPERSEDED (architecture).** This report describes the first attempt, which used the hand-written
> `OpenAiCompatibleExtractionClient`. That class and its `AI_*` configuration have since been removed in favour of
> Spring AI `ChatClient` with vision-first scanned-PDF handling. See `PHASE_09A_SPRING_AI_CHATCLIENT_REPORT.md`.
> The facts below (environment, blocked live checks) are kept as the historical record. The `RestClientException`
> defect it describes disappeared with the removed class; the equivalent timeout/connection cases are now covered
> by `SpringAiInvoiceExtractionClientTest`.

**Verdict: NOT COMPLETE — BLOCKED.** Preparation is finished and one real defect was fixed, but the live checks were not run. This machine has no Tesseract, no AI credentials and no running Postgres. No live result is claimed anywhere below.

## 1. Executive summary

| Item | Result |
|---|---|
| Live OCR, live LLM, DB persistence | **Not executed.** Prerequisites missing (sections 3, 4, 10). |
| Live harness | Built (`Phase9ALiveExtractionTest`). Skips with an explicit `BLOCKED` reason when a prerequisite is absent. It never stubs or falls back to a mock. |
| Defect found and fixed | The AI client misclassified read timeouts and dropped connections (section 12). |
| Offline checks that did run | Unit-level error handling passed against mock servers, plus a hung-server timeout check. These are not live evidence. |

## 2. Existing architecture inspected

- `InvoiceExtractionOrchestrator` runs this sequence:
  1. `PdfDocumentService.extractDocument` (PDFBox first, `TesseractOcrService` per page when a page has fewer than `PDF_MIN_TEXT_CHARS_PER_PAGE` characters).
  2. `InvoiceExtractionClient.extractInvoice`.
  3. `ExtractionResultValidator.validateAndParse`, which does evidence verification.
  4. `persistSuccess`.
  - `DocumentProcessingException` and `AiClientException` go to `persistFailure(code, message)`. Anything else becomes `EXTRACTION_UNEXPECTED_ERROR`.
- `OpenAiCompatibleExtractionClient` posts to `{AI_API_BASE_URL}/chat/completions` with a Bearer key, `temperature` 0 and `response_format` `json_object`.
  - The system prompt treats document text as untrusted and tells the model to ignore embedded instructions.
  - A blank key throws `AI_CREDENTIALS_MISSING` before any HTTP call. There is no mock fallback in main code.
  - The client only extracts. The decision and validation engines are untouched.
- `TesseractOcrService` shells out to `TESSERACT_PATH`, using `--tessdata-dir` when `TESSDATA_PATH` is set and `-l OCR_LANGUAGE`, with a timeout of `OCR_TIMEOUT_SECONDS`. An externally supplied executable path is already supported, so no OCR change was needed.
- `.gitignore` ignores `backend/.env`, confirmed with `git check-ignore -v backend/.env`. `backend/.env.example` holds placeholders only, with `AI_API_KEY=` empty. No change was needed there.

## 3. Tesseract installation and configuration evidence

- `Get-Command tesseract` returned nothing.
- `C:\Program Files\Tesseract-OCR\tesseract.exe` does not exist, and neither does the `(x86)` path.
- `TESSERACT_PATH` is unset.
- **Status: BLOCKED.** English language data and tessdata were not checked because there is no executable.
- The existing unit test confirms a missing binary is reported as `OCR_UNAVAILABLE` rather than a crash.

To install, use the official Tesseract documentation. It points Windows users to the UB Mannheim installer, so check the current link at https://tesseract-ocr.github.io/tessdoc/Installation.html. Then:

1. Install it and tick the English language data.
2. Set `TESSERACT_PATH=C:\Program Files\Tesseract-OCR\tesseract.exe` and `TESSDATA_PATH=C:\Program Files\Tesseract-OCR\tessdata`.
3. Check with `& $env:TESSERACT_PATH --version`, then `--list-langs`, which must include `eng`.

I did not install anything, because the task allowed official sources only and an install changes the machine.

## 4. LLM provider configuration status

`AI_API_KEY`, `AI_API_BASE_URL` and `AI_MODEL` are all unset in the environment, and there is no `backend/.env`. **Status: BLOCKED.** No key was seen, printed or stored, and no paid API call was made.

## 5–8. Digital PDF, scanned PDF, extracted vs expected, evidence

**Not executed. BLOCKED** (the digital PDF needs only the AI key; the scanned PDF needs both Tesseract and the key).

The harness is ready. Both fixtures are generated in code from these known values:

| Field | Expected |
|---|---|
| Vendor | Verifyco Phase9 Supplies Ltd |
| Invoice number | INV-P9A-70421 |
| Invoice date | 2026-11-20 |
| Currency | USD |
| Subtotal | 500.00 |
| Tax | 40.00 |
| Total | 540.00 |
| Line 1 | Widget Alpha, 10 × 25.00 = 250.00 |
| Line 2 | Gadget Beta, 4 × 62.50 = 250.00 |

- The digital fixture is a PDFBox text PDF.
- The scanned fixture is an image-only PDF with a bitmap rendered by Java2D.
- Both tests assert:
  - the extraction method (`PDF_TEXT` vs `OCR`, so OCR output is proven to be used);
  - every expected value;
  - at least 2 line items;
  - at least 6 evidence-verified fields;
  - that every field marked `evidenceVerified` has a quote that really appears on the cited page.
- Evidence output, with the OCR text, goes to `backend/target/phase9a-live-results.txt`. It contains no credentials.

To run (PowerShell, from `backend/`):

```
$env:PHASE9_LIVE="true"; $env:AI_API_KEY="..."; $env:AI_API_BASE_URL="..."; $env:AI_MODEL="..."
$env:TESSERACT_PATH="C:\Program Files\Tesseract-OCR\tesseract.exe"
./mvnw.cmd test -Dtest=Phase9ALiveExtractionTest
```

This makes 2 paid calls, plus 1 deliberately invalid-key call to the real provider, which should return 401.

**Not covered by the harness:** database persistence. The harness stops after evidence verification. Persistence needs Postgres, and `Phase3EndToEndScenariosTest` covers it with a mock AI. A full upload-through-API run against `ledgerlens_phase9` is still to do.

## 9. Error handling results (what actually ran, offline)

Command: `./mvnw.cmd test -Dtest=Phase9ALiveExtractionTest,AiExtractionClientAndValidatorTest,PdfBoxAndOcrServiceTest,DocumentValidationAndStorageTest`. Result: 15 run, 0 failures, 3 skipped.

| Check | Result |
|---|---|
| Missing credentials | PASS. `AI_CREDENTIALS_MISSING`. |
| Unreadable PDF | PASS at extraction level. `PDF_EXTRACTION_FAILED` was thrown and the file was retained. The "no fabricated extraction persisted" part is **not verified**, because it needs the DB. |
| Unsupported evidence | PASS. A fabricated quote is not marked verified. |
| Provider unreachable | PASS against a closed local port. `AI_UNAVAILABLE`. |
| Timeout | PASS against a hung local server. `AI_TIMEOUT` after 1008 ms with a 1 s limit (after the fix). |
| 429, 5xx, missing key, oversized input | PASS (pre-existing mock-server test). |
| Invalid key to the real provider (HTTP 401 → `AI_CLIENT_ERROR`) | **SKIPPED / BLOCKED.** |
| Missing Tesseract binary | PASS (pre-existing test). `OCR_UNAVAILABLE`. |
| Tesseract timeout, glyph limit | Not exercised here. The glyph limit is covered by Phase 8 tests that need the DB. |

## 10. Maven regression results

`./mvnw.cmd test` ran 72 tests with 0 failures, 55 errors and 3 skipped. **Every error is `PSQLException: Connection to localhost:5999 refused`.** Docker Desktop's engine is not running, so there is no database. The 14 tests that don't need Postgres passed. The result is inconclusive for the DB-backed tests (Phase 5–8 and the integration suites). I did not weaken or delete any assertion. **Status: BLOCKED**, not PASS.

## 11. Files created and modified

- Created `backend/src/test/java/com/ledgerlens/live/Phase9ALiveExtractionTest.java`.
- Created `docs/phase-reports/PHASE_09A_LIVE_EXTRACTION_REPORT.md`, which this is.
- Modified `backend/src/main/java/com/ledgerlens/ai/OpenAiCompatibleExtractionClient.java` (section 12).
- No Flyway, validation or decision code was touched.

## 12. Defects found and fixed

`RestClientException` was not caught, so it was not classified as an AI error. With Spring 7, a read timeout or dropped connection while reading the response body arrives as a plain `RestClientException`, not `ResourceAccessException`.

- **Effect before the fix:** the exception escaped `AiClientException` handling, the retry logic was skipped, and the run was recorded as the generic `EXTRACTION_UNEXPECTED_ERROR` with a logged stack trace.
- **Effect after the fix:** it is classified `AI_TIMEOUT` when the cause chain holds a `SocketTimeoutException`, otherwise `AI_UNAVAILABLE`. Both are retryable. Verified by the hung-server test (`AI_TIMEOUT` at 1008 ms).

## 13. Outstanding limitations

- The live OCR, LLM, evidence and persistence results all need running.
- **Possible OCR deadlock (not changed).** `TesseractOcrService` calls `waitFor` before reading stdout. If a page's OCR output exceeds the OS pipe buffer, Tesseract could block until the timeout. Typical invoice pages are far below that, and I can't confirm it without Tesseract, so it is untouched. Worth verifying once Tesseract is installed.
- `JsonNode.asText()` deprecation warnings are pre-existing.

## 14. Acceptance criteria

| # | Criterion | Status |
|---|---|---|
| 1 | Tesseract installed and verified | **BLOCKED** |
| 2 | Scanned PDF through real OCR | **BLOCKED** |
| 3 | Digital PDF through PDFBox | PASS for the PDFBox step only (offline unit tests, PDFBox only). Not yet with the real LLM. |
| 4 | Both PDFs through real LLM | **BLOCKED** |
| 5 | Fields compared to expected values | **BLOCKED** (harness ready) |
| 6 | Evidence and source pages inspected | **BLOCKED**. The offline "fabricated evidence is never verified" check passes. |
| 7 | Existing error handling works | PARTIAL. Offline cases pass and one defect was fixed. The real-provider 401 is blocked. |
| 8 | Full Maven suite passes | **BLOCKED** (Postgres down). Non-DB tests pass. |
| 9 | No secrets in logs or Git changes | PASS for what was done. No secret exists, the harness prints none, and `.env` is ignored. Not meaningful for live runs. |
| 10 | Phase 8 functionality intact | **Unverified** (its tests need the DB). No Phase 8 code was changed. |

## 15. Final Phase 9A verdict

**BLOCKED — do not mark complete.** To unblock:

1. Install Tesseract and set `TESSERACT_PATH` and `TESSDATA_PATH`.
2. Set `AI_API_KEY`, `AI_API_BASE_URL` and `AI_MODEL` in your shell, or in an ignored `backend/.env`.
3. Start Docker and Postgres (`docker compose up -d`), and make sure `ledgerlens_test` exists.
4. Run `./mvnw.cmd clean verify`, then the live test command in section 5–8.

I'll then fill in sections 3–10 with real output.
