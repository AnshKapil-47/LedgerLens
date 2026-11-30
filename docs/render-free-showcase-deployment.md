# LedgerLens — Free Render Showcase Deployment Guide (₹0/month)

This guide explains how to deploy **LedgerLens** for a public company/college evaluation showcase at **₹0/month** using only free-tier services:

- **Frontend:** Render Free Static Site (React + TypeScript + Vite)
- **Backend:** Render Free Web Service (Docker, Java 25, Spring Boot 4.2.0)
- **Database:** Neon Free PostgreSQL (no 30-day expiry)
- **AI Inference:** Google Gemini Developer API free tier (`gemini-3.8-flash` via Google AI Studio, $0)

---

## A. Accounts Needed

1. **GitHub** account hosting your LedgerLens repository.
2. **Render** free account (<https://render.com>) — no paid services or paid disks.
3. **Neon** free account (<https://neon.tech>) — persistent free PostgreSQL.
4. **Google AI Studio** account (<https://aistudio.google.com>) with a Gemini Developer API key (`GEMINI_API_KEY`).

---

## B. Creating a Free Neon PostgreSQL Project

1. Sign in to Neon and click **New Project**.
2. Name: `ledgerlens-showcase`, PostgreSQL version: **16**, region closest to your Render region (e.g., `US East (Ohio)` or `Frankfurt`).
3. Create a database named `ledgerlens` (or use the default `neondb`).

---

## C. Obtaining PostgreSQL Connection Information

From the Neon Dashboard → **Connection Details**:
- Host: e.g. `ep-cool-leaf-123456.us-east-2.aws.neon.tech`
- Database: `ledgerlens` (or `neondb`)
- Username: `<neon_user>`
- Password: `<neon_password>`

Construct the JDBC URL with SSL enabled:

```text
jdbc:postgresql://<neon-host>:5432/<db-name>?sslmode=require
```

---

## D. Connecting GitHub to Render

1. Sign in to Render → **New +** → **Blueprint**.
2. Connect your GitHub account and select the LedgerLens repository.
3. Render automatically detects `render.yaml` at the repository root.

---

## E. Deploying Using `render.yaml` (Blueprint)

`render.yaml` provisions two free services:
1. `ledgerlens-api` (`runtime: docker`, `plan: free`, `rootDir: backend`, `dockerfilePath: Dockerfile`, `healthCheckPath: /api/v1/health`)
2. `ledgerlens-web` (`runtime: static`, `rootDir: frontend`, `buildCommand: npm ci && npm run build`, `staticPublishPath: dist`, SPA rewrite `/* -> /index.html`)

---

## F. Exact Environment Variables to Set on Render

### Backend (`ledgerlens-api`)
Pre-configured in `render.yaml`:
- `SPRING_PROFILES_ACTIVE=render`
- `DEMO_SEED_ENABLED=true` (idempotently seeds showcase vendor and purchase orders on startup)
- `LEDGERLENS_STORAGE_MODE=database` (stores small PDFs in PostgreSQL `stored_documents` so Render's ephemeral disk never loses uploads)
- `LEDGERLENS_MAX_FILE_SIZE_BYTES=5242880` (5 MB)
- `MAX_UPLOAD_FILE_SIZE=5MB`
- `MAX_UPLOAD_REQUEST_SIZE=6MB`
- `OCR_ENABLED=false`
- `AI_VISION_ENABLED=false`
- `GEMINI_MODEL=gemini-3.8-flash`

Set manually in Render Dashboard (`sync: false`):
- `SPRING_DATASOURCE_URL` = `jdbc:postgresql://<neon-host>:5432/<db-name>?sslmode=require`
- `SPRING_DATASOURCE_USERNAME` = `<neon_user>`
- `SPRING_DATASOURCE_PASSWORD` = `<neon_password>`
- `CORS_ALLOWED_ORIGINS` = `https://<your-render-static-site>.onrender.com`
- `GEMINI_API_KEY` = `<your-google-ai-studio-gemini-api-key>`

Optional rate-limit overrides (enabled by default in `application.yml`):
- `RATE_LIMIT_ENABLED=true`
- `DEMO_MAX_UPLOADS_PER_HOUR=15`
- `DEMO_MAX_EXPENSIVE_OPS_PER_HOUR=60`
- `DEMO_RATE_WINDOW_SECONDS=3600`

### Frontend (`ledgerlens-web`)
- `VITE_API_BASE_URL` = `https://<your-render-backend>.onrender.com`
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

## H. Configuring Frontend API URL & CORS

1. After Render creates `ledgerlens-api`, copy its `https://...onrender.com` URL.
2. Set `VITE_API_BASE_URL` on `ledgerlens-web` to that exact URL (no trailing slash) and trigger a rebuild.
3. Set `CORS_ALLOWED_ORIGINS` on `ledgerlens-api` to `https://<your-ledgerlens-web>.onrender.com`.

---

## I. Deploying & Verifying

1. Wait for `ledgerlens-api` health check (`GET /api/v1/health`) to turn green.
2. Verify `GET https://<backend>/api/v1/health/ready` returns `{"status":"ready","database":"connected",...}`.
3. Open `https://<frontend>/` — it opens straight to the Dashboard without a login prompt — and walk through Dashboard → Vendors → Purchase Orders → Upload Invoice → Matching → Financial Validation → Duplicate Upload → Human Review → Audit History.

---

## J. Expected Free-Tier Limitations

- **Render Free Web Service** sleeps after 15 minutes of inactivity; the first request takes **30–60 seconds** to wake up.
- **Neon Free PostgreSQL** suspends compute when idle; `HikariCP` (`connection-timeout: 15000`) and Flyway (`connect-retries: 3`) handle wake-up automatically.
- **512 MB RAM:** `backend/Dockerfile` configures `-XX:+UseSerialGC -Xms128m -Xmx320m -XX:MaxMetaspaceSize=128m` to stay within Render's free memory limit.
- **Google Gemini free tier (`GEMINI_MODEL`):** Subject to per-project RPM/TPM/RPD free-tier caps; transient `429`/`503` errors fail the processing run cleanly with `AI_RATE_LIMITED` or `AI_PROVIDER_ERROR` without auto-approving the invoice or falling back to paid providers.

---

## K. Troubleshooting

- **CORS error in browser:** Ensure `CORS_ALLOWED_ORIGINS` on `ledgerlens-api` matches `https://<frontend>.onrender.com` with no trailing slash.
- **502 / Network Error on first visit:** Backend is waking from free-tier sleep; wait 30–60s and refresh.
- **Flyway / DB connection timeout:** Verify `?sslmode=require` is in `SPRING_DATASOURCE_URL` and Neon credentials are correct.
- **AI extraction `AI_RATE_LIMITED` / `AI_PROVIDER_ERROR`:** Gemini free-tier quota or transient server issue (`429`/`503`); retry after a brief pause.
- **AI extraction `AI_MODEL_UNAVAILABLE` (`404`):** Set `GEMINI_MODEL` to a Gemini model available on your AI Studio key (e.g., `gemini-3.8-flash` or `gemini-2.5-flash`).
- **Upload rejected (`413`):** Demo upload limit is `5 MB` (`LEDGERLENS_MAX_FILE_SIZE_BYTES=5242880`).
