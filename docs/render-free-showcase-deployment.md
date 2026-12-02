# LedgerLens — Free Render Showcase Deployment Guide (₹0/month)

This guide explains how to deploy **LedgerLens** for a public company/college evaluation showcase at **₹0/month** using only free-tier services:

- **Frontend:** Render Free Static Site (`ledgerlens-web`, React + TypeScript + Vite)
- **Backend:** Render Free Web Service (`ledgerlens-api`, Docker, Java 25, Spring Boot 4.2.0, `region: singapore`)
- **Database:** Render Free PostgreSQL (`ledgerlens-db`, PostgreSQL 16, `region: singapore`, 1 GB storage, 30-day free lifespan)
- **AI Inference:** Google Gemini Developer API free tier (`gemini-3.8-flash` via Google AI Studio, $0)

---

## A. Accounts Needed

1. **GitHub** account hosting your LedgerLens repository.
2. **Render** free account (<https://render.com>) — no paid services or paid disks.
3. **Google AI Studio** account (<https://aistudio.google.com>) with a Gemini Developer API key (`GEMINI_API_KEY`).

---

## B. Connecting GitHub to Render & Applying `render.yaml` (Blueprint)

1. Sign in to Render → **New +** → **Blueprint**.
2. Connect your GitHub account and select the LedgerLens repository.
3. Render automatically detects `render.yaml` at the repository root and provisions:
   - `ledgerlens-db` (Render PostgreSQL 16, `plan: free`, `region: singapore`)
   - `ledgerlens-api` (`runtime: docker`, `plan: free`, `region: singapore`, `rootDir: backend`, `dockerfilePath: Dockerfile`, `healthCheckPath: /api/v1/health`)
   - `ledgerlens-web` (`runtime: static`, `rootDir: frontend`, `buildCommand: npm ci && npm run build`, `staticPublishPath: dist`, SPA rewrite `/* -> /index.html`)

*(Note: Render Free PostgreSQL instances expire 30 days after creation and are limited to 1 GB storage and 1 active free database per workspace. If you want a database without 30-day expiry later, replace the `fromDatabase` env vars with `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` pointing to an external free PostgreSQL host.)*

---

## F. Exact Environment Variables to Set on Render

### Backend (`ledgerlens-api`)
Pre-configured and automatically wired in `render.yaml`:
- `SPRING_PROFILES_ACTIVE=render`
- `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` (injected automatically from `ledgerlens-db` via `fromDatabase`)
- `DB_SSL_MODE=require`
- `DEMO_SEED_ENABLED=true` (idempotently seeds showcase vendor and purchase orders on startup)
- `LEDGERLENS_STORAGE_MODE=database` (stores small PDFs in PostgreSQL `stored_documents` so Render's ephemeral disk never loses uploads)
- `LEDGERLENS_MAX_FILE_SIZE_BYTES=5242880` (5 MB)
- `MAX_UPLOAD_FILE_SIZE=5MB`
- `MAX_UPLOAD_REQUEST_SIZE=6MB`
- `OCR_ENABLED=false`
- `AI_VISION_ENABLED=false`
- `GEMINI_MODEL=gemini-3.8-flash`

Set manually in Render Dashboard (`sync: false`):
- `GEMINI_API_KEY` = `<your-google-ai-studio-gemini-api-key>`

Configured with sensible defaults in `render.yaml` (can be tightened in the Render Dashboard after provisioning):
- `CORS_ALLOWED_ORIGINS` = `https://ledgerlens-web.onrender.com,https://*.onrender.com,http://localhost:5173,http://127.0.0.1:5173`

Optional rate-limit overrides (enabled by default in `application.yml`):
- `RATE_LIMIT_ENABLED=true`
- `DEMO_MAX_UPLOADS_PER_HOUR=15`
- `DEMO_MAX_EXPENSIVE_OPS_PER_HOUR=60`
- `DEMO_RATE_WINDOW_SECONDS=3600`

### Frontend (`ledgerlens-web`)
- `VITE_API_BASE_URL` — wired automatically in `render.yaml` from `ledgerlens-api`'s `RENDER_EXTERNAL_URL` via `fromService`.
- `VITE_APP_NAME` = `LedgerLens` *(optional)*

No `JWT_SECRET`, login credentials, or authentication secrets exist in either the backend or frontend configuration.

---

## G. Public Showcase Behavior & Seed Data

- **Immediate public access (no login):** Opening the root URL `/` loads the Dashboard directly with no login screen, no JWT tokens, and no user account setup.
- **Audit actor attribution:** All visitor actions (review approvals, rejections, overrides, field corrections, vendor creation, and purchase order creation) are persisted to `review_actions`, `invoice_field_corrections`, and `audit_events` under the shared showcase identity **`Public Demo Visitor`** (`public-demo`).
- **Idempotent seed data (`DEMO_SEED_ENABLED=true`):** `DemoDataSeeder` idempotently seeds **Northstar Office Supplies Ltd.** and two issued POs (`PO-LL-2026-0081`, `PO-LL-2026-0082`), each with:
  - `Ergonomic Keyboard` (qty 10 × $45.00 = $450.00)
  - `Wireless Mouse` (qty 5 × $20.00 = $100.00)
  - Subtotal `$550.00`, Tax `$44.00`, Total `$594.00`.
- **Public safety safeguards:**
  - `DemoRateLimitFilter` enforces per-client-IP sliding-window limits on uploads (15/hour) and expensive mutating operations (60/hour) and returns HTTP `429 Too Many Requests` with `Retry-After`.
  - PDF uploads are capped at 5 MB and validated for `.pdf` extension, `application/pdf` MIME type, PDF magic bytes, encryption, and glyph count.

---

## H. CORS Configuration & Custom Domains

`VITE_API_BASE_URL` on `ledgerlens-web` is automatically wired from `ledgerlens-api`'s `RENDER_EXTERNAL_URL`. Out of the box, the `render` profile and `render.yaml` allow `https://ledgerlens-web.onrender.com` and `https://*.onrender.com` (using Spring `allowedOriginPatterns`) without causing a circular Blueprint dependency.
1. For stricter single-origin CORS after `ledgerlens-web` is provisioned, replace `CORS_ALLOWED_ORIGINS` on `ledgerlens-api` with the exact assigned URL (e.g., `https://ledgerlens-web.onrender.com`, no trailing slash).
2. If you attach a custom domain to `ledgerlens-web`, append it (comma-separated, no trailing slash) to `CORS_ALLOWED_ORIGINS` on `ledgerlens-api`.

---

## I. Deploying & Verifying

1. Wait for `ledgerlens-api` health check (`GET /api/v1/health`) to turn green.
2. Verify `GET https://<backend>/api/v1/health/ready` returns `{"status":"ready","database":"connected",...}`.
3. Open `https://<frontend>/` — it opens straight to the Dashboard without a login prompt — and walk through Dashboard → Vendors → Purchase Orders → Upload Invoice → Matching → Financial Validation → Duplicate Upload → Human Review → Audit History.

---

## J. Expected Free-Tier Limitations

- **Render Free Web Service** sleeps after 15 minutes of inactivity; the first request takes **30–60 seconds** to wake up.
- **Render Free PostgreSQL** is capped at **1 GB** storage, 256 MB RAM, no automated backups/HA, **only 1 free database per workspace**, and **expires 30 days after creation**.
- **512 MB RAM:** `backend/Dockerfile` configures `-XX:+UseSerialGC -Xms64m -Xmx192m -XX:MetaspaceSize=128m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=32m -Xss512k -Djava.security.egd=file:/dev/./urandom` to accommodate Spring Boot/JPA/Spring AI class metadata within Render's free memory limit (`EXPOSE 10000`, `PORT:10000`).
- **No persistent disk / no worker service:** PDFs are stored in PostgreSQL (`LEDGERLENS_STORAGE_MODE=database`) and extraction runs asynchronously in-process (`@Async`), so PDF uploads survive service sleep/restart, though an instance restart mid-extraction leaves that single run `RUNNING`/`FAILED`.
- **Google Gemini free tier (`GEMINI_MODEL`):** Subject to per-project RPM/TPM/RPD free-tier caps; transient `429`/`503` errors fail the processing run cleanly with `AI_RATE_LIMITED` or `AI_PROVIDER_ERROR` without auto-approving the invoice or falling back to paid providers.

---

## K. Troubleshooting

- **CORS error in browser:** Ensure `CORS_ALLOWED_ORIGINS` on `ledgerlens-api` matches `https://<frontend>.onrender.com` with no trailing slash.
- **502 / Network Error on first visit:** Backend is waking from free-tier sleep; wait 30–60s and refresh.
- **Flyway / DB connection timeout:** Verify `ledgerlens-db` is in the same `singapore` region as `ledgerlens-api` and `DB_SSL_MODE=require` is set.
- **AI extraction `AI_RATE_LIMITED` / `AI_PROVIDER_ERROR`:** Gemini free-tier quota or transient server issue (`429`/`503`); retry after a brief pause.
- **AI extraction `AI_MODEL_UNAVAILABLE` (`404`):** Set `GEMINI_MODEL` to a Gemini model available on your AI Studio key (e.g., `gemini-3.8-flash` or `gemini-2.5-flash`).
- **Upload rejected (`413`):** Demo upload limit is `5 MB` (`LEDGERLENS_MAX_FILE_SIZE_BYTES=5242880`).
