# LedgerLens — Native Google Gemini Provider Migration Guide

This document describes the migration of LedgerLens's AI invoice extraction stack from the OpenAI-compatible / OpenRouter integration (`spring-ai-starter-model-openai`) to Google's native Gemini Developer API integration (`spring-ai-starter-model-google-genai`).

---

## 1. Old vs. New Provider Architecture

| Aspect | Previous (`OpenAI / OpenRouter`) | Current (`Native Google Gemini`) |
|---|---|---|
| **Maven Starter** | `org.springframework.ai:spring-ai-starter-model-openai` | `org.springframework.ai:spring-ai-starter-model-google-genai` (Spring AI BOM `2.1.0`) |
| **Underlying SDK** | OpenAI Java SDK (`com.openai.errors.*`) | Google GenAI Java SDK (`com.google.genai.Client`, `ApiException`, `GenAiIOException`) |
| **Spring AI Auto-Config** | `OpenAiChatAutoConfiguration` | `GoogleGenAiChatAutoConfiguration` (`spring.ai.model.chat=google-genai`) |
| **Chat Options** | `OpenAiChatOptions` (`ResponseFormat.Type.JSON_OBJECT`) | `GoogleGenAiChatOptions` (`responseMimeType="application/json"`, `temperature=0.0`) |
| **Authentication Mode** | Bearer token (`Authorization: Bearer ...`) + OpenAI base URL | Google AI Studio Gemini Developer API key (`x-goog-api-key`) via `GEMINI_API_KEY` |
| **Multimodal Media** | Data URI / `ByteArrayResource` | Raw `byte[]` via `Media` -> Gemini `inlineData` (`image/png` / `image/jpeg`) |
| **Retry Policy** | OpenAI SDK `max-retries` | Google SDK `HttpRetryOptions` bounded to `app.ai.max-attempts` (default `2`), with `spring.ai.retry.max-attempts=1` |
| **Provider Decisions** | Extraction only; Java engine decides | Unchanged — Gemini only returns extraction JSON; deterministic Java matching/validation decides |

---

## 2. Modified & Created Files

### Backend Production Code
- `backend/pom.xml` — replaced `spring-ai-starter-model-openai` with `spring-ai-starter-model-google-genai` (aligned with `spring-ai-bom` `2.1.0`).
- `backend/src/main/java/com/ledgerlens/config/AiProperties.java` — added bounded `timeout` (`45s`), `maxAttempts` (`2`), and test-only `baseUrlOverride`.
- `backend/src/main/java/com/ledgerlens/config/InvoiceExtractionChatClientConfig.java` — configures `com.google.genai.Client` cleanly (without crashing startup when `GEMINI_API_KEY` is blank) and builds `invoiceExtractionChatClient` from Spring AI's auto-configured `ChatClient.Builder` using `GoogleGenAiChatOptions` (`responseMimeType="application/json"`, `temperature=0.0`) and `NoOpTemplateRenderer`.
- `backend/src/main/java/com/ledgerlens/ai/SpringAiInvoiceExtractionClient.java` — binds `spring.ai.google.genai.api-key` and `spring.ai.google.genai.chat.model`, converts rendered page images cleanly as `byte[]` `Media`, and maps Google GenAI SDK `ApiException` / `GenAiIOException` / timeout exceptions to LedgerLens error codes (`AI_CREDENTIALS_MISSING`, `AI_MODEL_MISSING`, `AI_MODEL_UNAVAILABLE`, `AI_CLIENT_ERROR`, `AI_VISION_UNSUPPORTED`, `AI_RATE_LIMITED`, `AI_PROVIDER_ERROR`, `AI_TIMEOUT`, `AI_UNAVAILABLE`, `AI_INVALID_RESPONSE`).
- `backend/src/main/java/com/ledgerlens/ai/GeminiDiagnosticsService.java` — on-demand diagnostic check (never run on startup) sending a minimal prompt (`"Reply with the single word: OK"`) to verify Gemini availability without exposing `GEMINI_API_KEY` or modifying invoice state.
- `backend/src/main/resources/application.yml` — configured `spring.ai.model.chat=google-genai`, `spring.ai.retry.max-attempts=1`, `spring.ai.google.genai.api-key=${GEMINI_API_KEY:}`, and `spring.ai.google.genai.chat.model=${GEMINI_MODEL:gemini-3.8-flash}`.

### Tests & Deployment Docs
- `backend/src/test/java/com/ledgerlens/ai/MockGeminiServer.java` (replaced `MockOpenAiServer.java`)
- `backend/src/test/java/com/ledgerlens/ai/SpringAiInvoiceExtractionClientTest.java`
- `backend/src/test/java/com/ledgerlens/ai/ScannedInvoiceRequestTest.java`
- `backend/src/test/java/com/ledgerlens/integration/Phase9ASpringAiWorkflowTest.java`
- `backend/src/test/java/com/ledgerlens/live/Phase9ALiveExtractionTest.java`
- `backend/.env.example`, `render.yaml`, `README.md`, `docs/render-free-showcase-deployment.md`, `docs/gemini-provider-migration.md`

---

## 3. Environment Variables & `application.yml` Configuration

### Required / Supported Variables
| Variable | Default | Description |
|---|---|---|
| `GEMINI_API_KEY` | *(empty)* | Gemini Developer API key from Google AI Studio. Never put in `frontend/` or `VITE_*`. |
| `GEMINI_MODEL` | `gemini-3.8-flash` | Gemini model ID configured for your AI Studio account/free tier. |
| `AI_TIMEOUT` | `45s` | HTTP call timeout passed to `HttpOptions`. |
| `AI_MAX_ATTEMPTS` | `2` | Total HTTP attempts (clamped `1..3`) so retries stay strictly bounded. |
| `AI_JSON_MODE` | `true` | Enables native Gemini `responseMimeType=application/json`. |
| `AI_VISION_ENABLED` | `true` (`false` in `render` profile) | Renders image-only scanned PDF pages and attaches PNG/JPEG bytes natively via `Media`. |
| `OCR_ENABLED` | `false` | Optional Tesseract corroboration for scanned PDFs; off by default. |

*(Obsolete OpenAI variables `SPRING_AI_OPENAI_API_KEY`, `SPRING_AI_OPENAI_BASE_URL`, `SPRING_AI_OPENAI_CHAT_MODEL`, `SPRING_AI_OPENAI_TIMEOUT`, and `SPRING_AI_OPENAI_MAX_RETRIES` are completely removed.)*

---

## 4. Local Setup (Windows PowerShell)

1. Ensure PostgreSQL is running on `localhost:5999` (`docker compose up -d`).
2. Start the backend with your Google AI Studio key:
   ```powershell
   cd backend
   $env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
   $env:GEMINI_MODEL = "gemini-3.8-flash"
   $env:DEMO_SEED_ENABLED = "true"
   .\mvnw.cmd spring-boot:run
   ```
3. Start the frontend:
   ```powershell
   cd frontend
   npm run dev
   ```
4. Open `http://localhost:5173/` directly to the Dashboard.

---

## 5. Render Deployment Setup

In Render Dashboard for **`ledgerlens-api`** (`render.yaml` Blueprint):
- Set **`GEMINI_API_KEY`** (`sync: false`, secret) to your Google AI Studio key.
- `GEMINI_MODEL` defaults to `gemini-3.8-flash` in `render.yaml` (override if your key/quota targets another free-tier Gemini Flash model such as `gemini-2.5-flash` or `gemini-3.6-flash`).
- Keep `AI_VISION_ENABLED=false` and `OCR_ENABLED=false` in the `render` profile (`512 MB` RAM free tier).

---

## 6. Running the Opt-In Live Gemini Integration Test

Ordinary `./mvnw.cmd test` runs exclusively against PostgreSQL and `MockGeminiServer` (no external API calls or costs). To run real Gemini verification tests against Google AI Studio:

```powershell
cd backend
$env:GEMINI_LIVE_TEST = "true"
$env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL = "gemini-3.8-flash"
.\mvnw.cmd test "-Dtest=Phase9ALiveExtractionTest"
```

---

## 7. Free-Tier Limitations & Troubleshooting

Google AI Studio free-tier limits apply per project across RPM (requests/minute), TPM (tokens/minute), and RPD (requests/day). No paid fallback provider exists; errors map deterministically without approving invoices:

| HTTP Status | LedgerLens Code | Likely Cause & Action |
|---|---|---|
| `400` | `AI_CLIENT_ERROR` or `AI_VISION_UNSUPPORTED` | Invalid request payload/model option, malformed image input, or invalid API key format (`API key not valid`). Check `GEMINI_MODEL` and `AI_JSON_MODE`. |
| `401` / `403` | `AI_CLIENT_ERROR` | Rejected or unauthorized `GEMINI_API_KEY`, or Gemini Developer API disabled on the Google project. Regenerate key in Google AI Studio. |
| `404` | `AI_MODEL_UNAVAILABLE` | `GEMINI_MODEL` is deprecated, misspelled, or unavailable for your key/tier. Switch `GEMINI_MODEL` to an available Flash model (`gemini-3.8-flash`, `gemini-2.5-flash`, `gemini-3.6-flash`). |
| `429` | `AI_RATE_LIMITED` | Gemini free-tier RPM/TPM/RPD quota exhausted. Wait for quota window reset or reduce upload frequency. |
| `500` / `503` | `AI_PROVIDER_ERROR` | Transient Gemini backend overload or service unavailability. Retry shortly. |
| Timeout / Network | `AI_TIMEOUT` / `AI_UNAVAILABLE` | Upstream request exceeded `AI_TIMEOUT` or DNS/network failure reaching `generativelanguage.googleapis.com`. |
