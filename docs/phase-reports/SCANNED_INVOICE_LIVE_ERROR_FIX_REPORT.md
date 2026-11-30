# Scanned invoice live error (`AI_UNKNOWN_ERROR` / `IllegalArgumentException`) — report

**Status: exact root cause NOT yet identified. Diagnostics added so the next scanned upload names it. No speculative fix was applied.**

I could not reproduce the failure offline, and I did not call the live provider. Guessing a cause and "fixing" it would only hide the real defect, and I was told not to blanket-map `IllegalArgumentException`. This report states what I ruled out, what I changed, and the single step needed to finish.

## 1. What the log proves

```
Calling AI extraction (Spring AI ChatClient) model=deepseek/deepseek-v4.1-flash invoiceId=1 textChars=141 images=1
Unclassified AI client failure (IllegalArgumentException)
```

- The request was well-formed enough to reach `SpringAiInvoiceExtractionClient` with one rendered page image, so `PageImageRenderer`, `RenderedPageImage`, `AiExtractionRequest` and the orchestrator all did their job.
- The exception was thrown **inside** the `chatClient.prompt()…call().content()` chain, or in `toMedia`.
- `mapException` found no provider status exception, no timeout and no I/O error anywhere in its cause chain. So it is not an HTTP-status error, a timeout, a connection error or a Spring AI/SDK data-parsing error.
- The old code logged only the class name and discarded the message and stack, so the log cannot say where it was thrown.

## 2. What I inspected (and found no difference)

- `SpringAiInvoiceExtractionClient`: the full exception mapping, and how media and the prompt are built.
- `PageImageRenderer`, `RenderedPageImage`, `AiExtractionRequest`, `InvoiceExtractionOrchestrator`.
- Configuration: `application.yml` is the only config file (there is no `application-dev.yml`; the profile only changes `SPRING_PROFILES_ACTIVE`). The app and the passing live test use the same client, the same ChatClient config and the same defaults. Differences are only the retry count (app 1, live test 0) and timeout (app 45s, live test 60s), both of which my mock tests also exercise.

## 3. What I ruled out by experiment (local mock provider, no paid calls)

I drove the real Spring AI 2.1.0 auto-configuration, ChatClient, OpenAI SDK and our client against a local OpenAI-compatible server and tried to provoke an `IllegalArgumentException`:

| Probe | Result |
|---|---|
| 200 response with an error body, empty `choices`, null content with `reasoning`, `finish_reason` null / "error" | mapped to `AI_INVALID_RESPONSE` / OK, no `IllegalArgumentException` |
| `usage` with nulls, negatives, OpenRouter-style `cost` and `prompt_tokens_details.image_tokens`, strings | no `IllegalArgumentException` |
| DeepSeek/OpenRouter message extras: `reasoning`, `reasoning_content`, `reasoning_details`, `annotations`, `images`, `tool_calls: null` | OK |
| API key with trailing space / newline / quotes; base URL trailing slash or space; model with `/` (as `deepseek/deepseek-v4.1-flash`) or trailing space | OK |
| Images: tiny, empty, one at the 4 MB cap, three at the cap (JPEG and PNG) | OK |
| Realistic **A4 scan**: noisy photo-like page embedded as a JPEG in the PDF, rendered to a 2.3 MB PNG, OCR disabled | one correct request (see section 5) |
| Full application context (actuator and observation on), scanned upload | passes (`Phase9ASpringAiWorkflowTest`) |

So the failure depends on something in your live environment or the provider's real response that I can't recreate: the exact scanned file, or what OpenRouter actually returned for that model.

## 4. The fix I made: make the failure self-identifying

In `SpringAiInvoiceExtractionClient`:
- Media construction was previously **outside** the guarded block. An exception there would have escaped as a generic `EXTRACTION_UNEXPECTED_ERROR`. It is now inside the block.
- Each step is stage-tagged: `media-construction`, `prompt-construction`, `call-setup`, `provider-call-and-response-conversion`.
- For failures that match no known provider/transport error (the `AI_UNKNOWN_ERROR` path) it now always logs `Unclassified AI client failure stage=… exception=<full class name>`.
- With **`AI_DIAGNOSTICS=true`** (new, default `false`, development only) it also logs one `AI_DIAGNOSTIC` line with:
  - the cause chain (class and a sanitised message: API key masked, long base64-like runs removed, 240 chars max);
  - the throw site (10 relevant frames, `Class.method:line`);
  - a request profile (model, text length, JSON mode, and per image `page:mime:byteCount`).
- It never logs the API key, any header, image bytes, prompt text or invoice content.
- The mapped error code is unchanged. `IllegalArgumentException` is still `AI_UNKNOWN_ERROR`, and nothing reaches the frontend.

## 5. Tests (`ScannedInvoiceRequestTest`, 4 new, local mock only)

1. A realistic scanned A4 PDF, PDFBox → render → ChatClient with `OCR_ENABLED=false` (the OCR service is verified untouched). Asserts the exact request:
   - path `/v1/chat/completions`, bearer header present;
   - model `deepseek/deepseek-v4.1-flash`, temperature 0, `response_format: json_object`;
   - one system message, then one user message with one text part (`PAGE 1 (IMAGE)`) and exactly one `image_url` part (`data:image/png;base64,…`) whose bytes equal the rendered page.
   - Evidence stays unverified, as designed.
2. The digital text request still works and sends no image.
3. An induced `IllegalArgumentException` (null image bytes) logs the stage, class, cause chain and throw site (`ByteArrayResource.<init>` → `SpringAiInvoiceExtractionClient.toMedia`), contains no API key, invoice text or `Authorization`, and stays `AI_UNKNOWN_ERROR`.
4. With diagnostics off, only the stage and class are logged.

## 6. Upload page copy

Updated `UploadInvoicePage.tsx`: digital PDFs use PDFBox text; scanned PDFs are rendered and read by the vision-capable model; Tesseract OCR is optional independent corroboration (without it, scanned-page evidence stays unverified and goes to human review); the AI never decides.

## 7. Regression

`./mvnw.cmd clean verify`: **110 tests, 0 failures, 0 errors, 5 skipped** (4 opt-in live tests and the real-Tesseract test), `BUILD SUCCESS`. Frontend `npm run build` passes. No decision-engine, migration or database change was made, and no data was reset.

## 8. To finish: one re-run with diagnostics on

1. Restart the backend with `AI_DIAGNOSTICS=true` added to your environment.
2. Upload the same scanned invoice again.
3. In the backend log find the `AI_DIAGNOSTIC` line. Its `stage`, cause chain and first frames tell us exactly which layer threw (for example `OpenAiChatModel…` means request or response conversion, `okhttp3…` means transport).
4. Send me that line (it contains no secrets) and I'll apply the targeted fix.

If it is a response-conversion exception for this model, the most likely quick checks are: try `AI_JSON_MODE=false` (some OpenRouter routes reject `response_format` with images), and confirm the model supports image input on OpenRouter (`deepseek-v4.1-flash` may be text-only, in which case the provider can return an unusual body).

## 9. Remaining limitations

- The root cause is not yet proven (sections 1–3).
- I have no access to your key or scan, so there is no live confirmation of the fix.
- Diagnostics are logging only. They do not change behaviour or the error shown to users.
