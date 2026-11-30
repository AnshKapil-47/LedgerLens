# Phase 9A — Migration of the AI integration to Spring AI ChatClient

**Verdict: offline migration COMPLETE and verified. Live provider extraction and real Tesseract OCR remain BLOCKED.** Nothing here claims a real provider call or a real OCR read happened.

## 1. Executive summary

- Invoice extraction now goes only through Spring AI's `ChatClient`. The hand-written HTTP client and its `AI_*` settings are deleted.
- Digital PDFs send PDFBox page text. Scanned or image-only pages are rendered to PNG/JPEG (bounded) and attached as `Media` to the same ChatClient request.
- Tesseract is optional and off by default. A scanned PDF no longer needs it.
- Evidence on a scanned page is verified only against independent OCR text. Without that text it is saved but marked unverified, so it goes to human review.
- Existing error codes are preserved. There is one retry policy and no nested retries.
- Full `./mvnw.cmd clean verify` against the dedicated `ledgerlens_test` database passes: 101 tests, 0 failures, 5 skipped (section 13).
- No paid API call was made, and no secret is in any tracked file.

## 2. Architecture before and after

| | Before | After |
|---|---|---|
| Provider call | `OpenAiCompatibleExtractionClient`: manual `RestClient` to `/chat/completions`, manual Bearer header, own retry loop | `SpringAiInvoiceExtractionClient` using `ChatClient.prompt().system().user(...media...).call().content()` |
| Config | `AI_API_KEY`, `AI_API_BASE_URL`, `AI_MODEL`, `AI_PROVIDER`, `AI_REQUEST_TIMEOUT_SECONDS`, `AI_MAX_RETRIES` under `app.ai.*` | Spring AI's `spring.ai.openai.*` (env `SPRING_AI_OPENAI_*`); `app.ai.*` keeps only prompt and vision limits |
| Scanned PDF | Tesseract was mandatory; its text was sent to the LLM | Rendered pages go to a vision model; Tesseract is optional corroboration only |
| Retries | Manual loop (1 retry) | One policy: `spring.ai.openai.max-retries=1` (SDK level); the client has no loop |
| Evidence | Checked against PDF or OCR text | Same for digital pages. Image pages: verified only if independent OCR text contains the quote |

Kept as they were: `InvoiceExtractionClient`, `AiClientException` and its codes, `ExtractionResultValidator` (JSON parsing and normalisation), the prompt-injection wording, async orchestration, storage and persistence, PO matching, validation and decision engine.

Existing AI-related classes found by the audit: `InvoiceExtractionClient`, `OpenAiCompatibleExtractionClient` (removed), `AiClientException`, `AiExtractionRequest`/`Response`, `AiProperties`, `ExtractionResultValidator`, `InvoiceExtractionOrchestrator`/`Service`, `PdfDocumentService`, `PdfTextExtractionService`, `TesseractOcrService`, `OcrService`, and tests.

## 3. Spring AI version and dependencies

- BOM `org.springframework.ai:spring-ai-bom:2.1.0` in `dependencyManagement`; starter `spring-ai-starter-model-openai` (managed version 2.1.0). Resolved from Maven Central, no snapshots. Spring Boot remains 4.2.0, Java 25.
- Spring AI 2.1.0's OpenAI module uses the official `openai-java` SDK (4.101.0 with OkHttp). Property names were taken from the 2.1.0 jar metadata, not from memory:
  - `spring.ai.openai.api-key`
  - `spring.ai.openai.base-url`
  - `spring.ai.openai.chat.model` (the older `chat.options.model` is deprecated)
  - `spring.ai.openai.timeout`
  - `spring.ai.openai.max-retries` (SDK default is 3)
- The base URL is `.../v1`. The test confirms the request goes to `/v1/chat/completions` with no manual suffix.

## 4. ChatClient configuration

`config/InvoiceExtractionChatClientConfig` builds the single internal ChatClient bean from the auto-configured `ChatClient.Builder`. It is not exposed over HTTP.

- Temperature 0.
- `response_format: json_object` when `AI_JSON_MODE=true` (the default; turn it off for providers that reject it).
- `NoOpTemplateRenderer`. Spring AI's default renderer treats `{...}` as placeholders, which would break the schema in the system prompt and let braces in an untrusted invoice act as template variables. A test covers this.
- Startup makes no provider call, and the application starts with no credentials.

## 5. Digital PDF flow

PDFBox page text with `--- PAGE n ---` markers, then the ChatClient, then raw JSON, then the existing Jackson parsing and validation, then evidence verified against the page text, then persistence. Verified by a unit test, and end to end by `Phase9ASpringAiWorkflowTest` (digital upload leads to persisted, verified fields).

## 6. Scanned PDF vision flow

- `PdfDocumentService` marks pages without a usable text layer `IMAGE_ONLY`, with extraction method `AI_INTERPRETED`. This value already exists in the V8 check constraint, so no migration was needed.
- `PageImageRenderer` renders only those pages at `AI_VISION_RENDER_DPI` (default 150).
- The ChatClient request carries `Media` objects with MIME `image/png` or `image/jpeg`, in ascending page order. The text carries `--- PAGE n (IMAGE) ---` markers and the system prompt explains the order.
- Only rendered bytes leave the server, never the file or its path (asserted by a test).
- Limits, all failing loudly with a clear `DocumentProcessingException` (no silent truncation):
  - `AI_VISION_MAX_PAGES` (default 10): `VISION_PAGE_LIMIT_EXCEEDED`.
  - `AI_VISION_MAX_PIXELS_PER_PAGE` (default 20M), computed from the page box before any bitmap is allocated: `VISION_IMAGE_TOO_LARGE`.
  - `AI_VISION_MAX_BYTES_PER_IMAGE` (default 4 MB) and `AI_VISION_MAX_TOTAL_BYTES` (default 12 MB): `VISION_IMAGE_TOO_LARGE`.
  - Render or IO failure: `VISION_RENDER_FAILED`.
  - Rendered images are `flush()`ed and the PDF is closed immediately.
- The existing upload page cap and the PDFBox glyph limit still apply.

## 7. Optional Tesseract behaviour

| `AI_VISION_ENABLED` | `OCR_ENABLED` | Scanned page handling |
|---|---|---|
| true (default) | false (default) | Image only. Tesseract is never invoked. |
| true | true | Image to the model, plus best-effort OCR for corroboration. An OCR failure (missing binary, no language data) never fails the document. OCR text is not sent to the model. |
| false | true | Explicit text fallback: Tesseract text goes to the LLM (the legacy path; OCR errors fail the run). |
| false | false | `SCANNED_DOCUMENT_UNSUPPORTED` |

There is no automatic Tesseract retry when the provider is down.

**Process-output fix.** `TesseractOcrService` used to call `waitFor` before reading stdout/stderr, so a full pipe could block it until the timeout. It now drains both streams concurrently on virtual threads (capture capped at 4 MB stdout / 64 KB stderr, the excess read and discarded). On timeout it kills the process and its descendants. Verified with a fake executable that emits about 3 MB on stdout and 1 MB on stderr, and with a hanging one that times out. This is the real behaviour of the fix, not real OCR.

## 8. Evidence verification strategy

- Digital page: unchanged (strict, whitespace and case insensitive, against the PDF text layer).
- Image page, OCR text available: the quote must be found in the OCR text of the cited page. Normalisation is NFKC, typographic quotes and dashes, whitespace, case, and spaces around punctuation. It never alters digits or letters.
- Image page, no OCR text: the model's quote and page are stored, evidence is unverified.
- Invalid page, no quote, or unsupported quote: unverified.
- Verification is never granted just because the model returned a quote. Tests assert that a fabricated quote, a non-existent page, and the no-OCR case all stay unverified, while an OCR-corroborated quote with OCR noise is verified.
- Line-item evidence quotes are stored but were never verified by the existing validator, and that is unchanged.
- Decision rules are untouched.

## 9. Error and retry mapping

| Condition | Code | Retryable | Notes |
|---|---|---|---|
| No API key | `AI_CREDENTIALS_MISSING` | no | App starts; raised on extraction |
| No model | `AI_MODEL_MISSING` | no | New |
| HTTP 401 / 403 | `AI_CLIENT_ERROR` | no | 1 request, not retried |
| HTTP 429 | `AI_RATE_LIMITED` | yes | Retried exactly once (2 requests) |
| HTTP 5xx | `AI_PROVIDER_ERROR` | yes | Retried exactly once |
| Connection refused | `AI_UNAVAILABLE` | yes | |
| Read/connect timeout | `AI_TIMEOUT` | yes | Bounded by `spring.ai.openai.timeout` |
| Image rejected (400/415/422 with images) | `AI_VISION_UNSUPPORTED` | no | Names the model-capability requirement |
| Empty content / unparsable envelope | `AI_INVALID_RESPONSE` | no | |
| Oversized text | `AI_INPUT_TOO_LARGE` | no | |
| Model output that is not valid JSON | `AI_INVALID_JSON` | no | Kept from the existing validator (a test asserts it); not renamed |

Messages contain only static text and a status code. Provider bodies and headers are never included, and the SDK exception is deliberately not attached as a cause (its text can echo a masked key). Tests assert the key never appears in an error message.

## 10. Removed obsolete code

- Deleted `OpenAiCompatibleExtractionClient`.
- Removed `AiProperties` fields `provider`, `apiBaseUrl`, `apiKey`, `model`, `requestTimeoutSeconds`, `maxRetries`, and the env vars `AI_API_KEY`, `AI_API_BASE_URL`, `AI_MODEL`, `AI_PROVIDER`, `AI_REQUEST_TIMEOUT_SECONDS`, `AI_MAX_RETRIES`.
- Replaced the tests that only exercised the removed client (the mock-server and old-client parts of `AiExtractionClientAndValidatorTest`) with equivalent coverage in `SpringAiInvoiceExtractionClientTest`. Its validator tests are unchanged.
- No other `RestClient` use existed in `src/main`. `AiClientException`, the validator and the interface were kept.

## 11. Files

- **Created (main):** `ai/SpringAiInvoiceExtractionClient`, `config/InvoiceExtractionChatClientConfig`, `document/PageImageRenderer`, `document/RenderedPageImage`.
- **Created (tests):** `ai/SpringAiInvoiceExtractionClientTest`, `ai/MockOpenAiServer`, `document/Phase9AResourceLimitsTest`, `integration/Phase9ASpringAiWorkflowTest`.
- **Modified (main):** `pom.xml`, `application.yml`, `.env.example`, `AiProperties`, `OcrProperties`, `AiExtractionRequest`, `ExtractedPage`, `ExtractedDocument`, `PdfDocumentService`, `TesseractOcrService`, `ExtractionResultValidator`, `InvoiceExtractionOrchestrator`.
- **Modified (tests):** `AiExtractionClientAndValidatorTest` (old-client parts removed), `Phase9ALiveExtractionTest` (rewritten for Spring AI).
- **Modified (docs and other):** `README.md`, `.claude/CLAUDE.md`, `e2e/README.md` (env var names only), and `PHASE_09A_LIVE_EXTRACTION_REPORT.md` (marked superseded).
- **Deleted:** `OpenAiCompatibleExtractionClient.java`.

## 12. Database migration status

No migration. The V8 check constraint already allows `AI_INTERPRETED`, and `evidence_verified` already exists. V1–V11 are untouched.

## 13. Test results

Command: `./mvnw.cmd clean verify` (dedicated `ledgerlens_test` database). Result: **BUILD SUCCESS, 101 run, 0 failures, 0 errors, 5 skipped.**

1. **Digital PDF:** `SpringAiInvoiceExtractionClientTest` (text reaches the model, JSON mode, auth header, response parsed, evidence verified, no images, OCR never called).
2. **Scanned PDF:** the same class (pages rendered, `image/png` Media in correct page order, bytes match the rendered pages, no file path sent, Tesseract never called).
3. **Optional OCR:**
   - Missing Tesseract does not fail the document.
   - OCR corroborates a quote despite noise.
   - Uncorroborated, bad-page and no-quote cases stay unverified.
   - OCR text stays out of the prompt.
   - The vision-off fallback works.
   - Neither strategy on: `SCANNED_DOCUMENT_UNSUPPORTED`.
4. **AI failures:** missing key, missing model, 401/403 (1 request), 429/5xx (exactly 2 requests), 5xx then success, timeout (bounded), connection refused, empty content, vision rejection.
5. **Resource handling:** `Phase9AResourceLimitsTest` (page cap, pixel guard on a 14400pt page, per-image and total byte caps, corrupt PDF, JPEG, Tesseract large-output no-deadlock, hang timeout, non-zero exit, missing binary).
6. **Workflow:** `Phase9ASpringAiWorkflowTest` with the real ChatClient stack, the real async orchestrator and the test database:
   - digital upload persists verified evidence;
   - scanned upload sends an image and persists values with nothing verified;
   - a 401 gives a FAILED run with `AI_CLIENT_ERROR`, a FAILED extraction row, no fabricated fields and no key leak.
   - The unchanged Phase 3, 5, 5a, 6, 7 and 8 suites also pass.

Skipped (5):
- 4 live tests, because `PHASE9_LIVE` is not set.
- 1 real-Tesseract test, because the installed binary has no usable language data (section 15).

## 14. Security and secret handling

- `backend/.env` is ignored (`git check-ignore` confirms). The only env-like tracked files are `*.example`, with empty placeholders.
- No key is hardcoded. The test keys are obviously fake strings and appear only in tests.
- Keys never appear in error messages (asserted), and the client logs only model, invoice id, sizes and status codes.
- No external call at startup. The full application context starts without credentials.
- No paid or real provider call was made.

## 15. Outstanding live prerequisites

- **Real provider:** `SPRING_AI_OPENAI_API_KEY`, `_BASE_URL` and `_CHAT_MODEL` are not set here. The model must accept images through its OpenAI-compatible Chat Completions API. Run `PHASE9_LIVE=true ./mvnw.cmd test -Dtest=Phase9ALiveExtractionTest` (at most 3 extraction calls plus 1 invalid-key call), then upload the two fixtures through a running backend to check database persistence live.
- **Tesseract:** the binary is installed (v5.5.3) but `eng.traineddata` and `osd.traineddata` in `C:\Program Files\Tesseract-OCR\tessdata` are **0 bytes**, so it cannot OCR (`Failed loading language 'eng'`). I tried the official `tesseract-ocr/tessdata_fast` GitHub repo and the connection was reset, so nothing was downloaded and nothing was changed. Reinstall or repair the language data, or set `TESSDATA_PATH` to a valid directory. Real OCR and OCR corroboration are therefore unverified. The vision path does not need it.
- Not verified live: the real provider's handling of `response_format: json_object` together with images. If a provider rejects it, set `AI_JSON_MODE=false`.
- The prebuilt `e2e/runtime/ledgerlens-backend.jar` is stale and must be rebuilt before the browser suite is re-run. I did not run the browser suite.

## 16. Acceptance

| # | Criterion | Status |
|---|---|---|
| 1 | Spring AI 2.1.0 with Spring Boot 4.2.0 | PASS (context starts, tests run) |
| 2 | ChatClient is the only AI client abstraction | PASS |
| 3 | Old raw HTTP implementation removed | PASS |
| 4 | Digital PDF through ChatClient | PASS (mock provider) / live BLOCKED |
| 5 | Scanned PDF sends image media via ChatClient | PASS (mock provider, wire format inspected) / live BLOCKED |
| 6 | Tesseract optional | PASS |
| 7 | Evidence verification truthful | PASS |
| 8 | Error codes and bounded retry preserved | PASS (mock provider) |
| 9 | PDF/image resource limits enforced | PASS |
| 10 | Tests cover the six scenarios | PASS |
| 11 | Full Maven suite passes on the dedicated DB | PASS (101 run, 0 failures, 5 skipped) |
| 12 | Phase 8 intact | PASS (unchanged Phase 8 tests pass) |
| 13 | No credentials leaked | PASS |
| 14 | Report created | PASS |
| — | Live provider extraction | **BLOCKED** (no credentials) |
| — | Real Tesseract OCR / corroboration | **BLOCKED** (empty language data) |

**Final verdict:** the migration and its offline verification are complete. Live verification stays BLOCKED until credentials and Tesseract language data exist. Stopped for independent review; Phase 9B was not started.
