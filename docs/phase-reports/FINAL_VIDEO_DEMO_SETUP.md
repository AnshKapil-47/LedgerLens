# LedgerLens — Final Clean Video Demo Setup Report

> **Date:** 2026-11-30
> **Target Database:** `ledgerlens_video_demo`
> **Status:** Complete & Verified (118 Backend Tests Passed, Frontend Typecheck & Production Build Passed, Live Demo DB & Security Verified)

---

## 1. NEW DATABASE & BACKUP

- **New clean demo database:** `ledgerlens_video_demo` (owner `ledgerlens`, PostgreSQL 16 on `localhost:5999`).
- **Backup of `ledgerlens_demo`:** `f:\zampaAi\backups\ledgerlens_demo_backup.sql` (`294,696` bytes via `pg_dump`).
- **Untouched databases:** `ledgerlens`, `ledgerlens_demo`, `ledgerlens_e2e`, `ledgerlens_perf`, and `ledgerlens_test` were NOT modified or deleted.
- **Fresh upload storage directory:** `f:\zampaAi\backend\data\video-demo-uploads` (empty).

---

## 2. TABLES & ENTITIES RESET (ZERO BUSINESS DATA)

All 12 Flyway migrations (`V1`–`V12`) were applied to `ledgerlens_video_demo`, including all foreign keys, unique/check constraints, indexes, and append-only triggers (`audit_events`, `review_actions`, `invoice_field_corrections`, `processing_runs`).

Verified `0` rows in `ledgerlens_video_demo` for:
- `vendors` (0), `purchase_orders` (0), `purchase_order_items` (0)
- `invoices` (0), `invoice_items` (0)
- `invoice_po_matches` (0), `invoice_item_po_item_matches` (0)
- `processing_runs` (0), `validation_checks` (0), `invoice_extractions` (0)
- `review_actions` (0), `audit_events` (0)

---

## 3. CREDENTIALS PRESERVED & DEMO ACCOUNT

- **Administrator account preserved:** Copied `admin` (`Ansh`, `admin@ledgerlens.local`, `ROLE_ADMIN`, `active = true`) with its existing `password_hash` from `ledgerlens_demo` into `ledgerlens_video_demo`.
- **Restricted demo account:** Added `ROLE_DEMO` (`UserRole.ROLE_DEMO` + Flyway `V12__add_demo_user_role.sql`) and `DemoUserBootstrap`, creating `demo_evaluator` (`ROLE_DEMO`) from `DEMO_LOGIN_USERNAME` / `DEMO_LOGIN_PASSWORD`.
- **API keys / JWT secrets:** Preserved externally via environment variables; never exposed to `frontend/dist` (`0` secret matches in `frontend/dist/assets/*.js`).

---

## 4. ENVIRONMENT VARIABLES REQUIRED

- **Backend:**
  - `SPRING_PROFILES_ACTIVE=demo`
  - `DEMO_MODE=true`
  - `DEMO_LOGIN_USERNAME=<demo-username>` (verified with `demo_evaluator`)
  - `DEMO_LOGIN_PASSWORD=<demo-password-min-10-chars>`
  - `DB_URL=jdbc:postgresql://localhost:5999/ledgerlens_video_demo`
  - `DB_USERNAME=ledgerlens`
  - `DB_PASSWORD=<db-password>`
  - `LEDGERLENS_STORAGE_DIR=./data/video-demo-uploads`
  - `JWT_SECRET=<32+-byte-secret>`
  - `CORS_ALLOWED_ORIGINS=http://localhost:5173,http://127.0.0.1:5173` (or your Replit frontend origin)
  - `SPRING_AI_OPENAI_API_KEY=<your-openrouter-or-openai-key>`
  - `SPRING_AI_OPENAI_BASE_URL=<provider-base-url>`
  - `SPRING_AI_OPENAI_CHAT_MODEL=<vision-capable-model>`
- **Frontend:**
  - `VITE_API_BASE_URL=http://localhost:8000` (or your deployed backend URL)
  - `VITE_DEMO_MODE=true`

---

## 5. LOGIN-SCREEN & FRONTEND CHANGES

- Authentication remains enabled (`RequireAuth` redirects unauthenticated users to `/login`).
- `LoginPage.tsx` displays a **"Need access to the demo?"** card below the login form **only when `DEMO_MODE=true`** (`isDemoMode`).
- Clicking **[ Show Demo Login Credentials ]** calls `GET /api/v1/auth/demo-credentials` (returns `404` when `DEMO_MODE=false`) and reveals the demo username, demo password, and **Copy** buttons. No credentials are hardcoded in React source code.
- `AuthContext.tsx` adds `canCreatePurchaseOrder` (`ROLE_ADMIN` or `ROLE_DEMO`), enabling `PurchaseOrdersPage.tsx` and `PurchaseOrderFormPage.tsx` for `ROLE_DEMO` while keeping `isAdmin` false (blocking vendor creation, review override, and admin user management).
- `Topbar.tsx` displays a `DEMO` badge for `ROLE_DEMO` users and keeps Sign out active.

---

## 6. SECURITY VERIFICATION

- `SecurityConfig.java` enforces JWT authentication on all protected routes, allows `POST /api/v1/purchase-orders` for `ROLE_ADMIN` and `ROLE_DEMO`, and restricts `/api/v1/admin/**`, `POST /api/v1/vendors`, and `POST /api/v1/reviews/*/override` to `ROLE_ADMIN`.
- `SecurityConfig.validateDemoModeProfile` refuses startup if `DEMO_MODE=true` is combined with the `prod` profile.
- `DemoRateLimitFilter` enforces per-IP limits on uploads and mutating AI/validation/review endpoints in demo mode.
- Verified live against `ledgerlens_video_demo`: `demo_evaluator` (`ROLE_DEMO`) logged in via `POST /api/v1/auth/login`, accessed `GET /api/v1/vendors` (`200`), and received `403 Forbidden` on `GET /api/v1/admin/users`.

---

## 7. BACKEND & FRONTEND TEST RESULTS

- **Backend (`.\mvnw.cmd test`):** **`Tests run: 118, Failures: 0, Errors: 0, Skipped: 5`** (`BUILD SUCCESS` in `01:32 min`, including `PublicDemoModeSecurityTest` 3/3 and `PublicDemoModeUnitTest` 2/2; 5 skipped are existing optional live-AI/OCR smoke tests).
- **Frontend (`npm run typecheck` & `npm run build`):** **`tsc --noEmit` 0 errors; `vite build` `✓ built in 5.03s`**.
- **Secret scan (`frontend/dist/assets/*.js`):** **`0` matches** for keys/passwords/JWT secrets.

---

## 8. EXACT COMMANDS TO LAUNCH THE CLEAN DEMO

```powershell
# 1. Start PostgreSQL (if not already running)
docker compose up -d

# 2. Start Backend against ledgerlens_video_demo
cd f:\zampaAi\backend
$env:SPRING_PROFILES_ACTIVE="demo"
$env:DEMO_MODE="true"
$env:DEMO_LOGIN_USERNAME="demo_evaluator"
$env:DEMO_LOGIN_PASSWORD="<your-demo-password>"
$env:DB_URL="jdbc:postgresql://localhost:5999/ledgerlens_video_demo"
$env:DB_USERNAME="ledgerlens"
$env:DB_PASSWORD="<your-db-password>"
$env:LEDGERLENS_STORAGE_DIR="./data/video-demo-uploads"
$env:JWT_SECRET="<your-32+-byte-jwt-secret>"
$env:SPRING_AI_OPENAI_API_KEY="<your-api-key>"
$env:SPRING_AI_OPENAI_BASE_URL="<your-base-url>"
$env:SPRING_AI_OPENAI_CHAT_MODEL="<your-model>"
.\mvnw.cmd spring-boot:run

# 3. Start Frontend (in a separate terminal)
cd f:\zampaAi\frontend
$env:VITE_DEMO_MODE="true"
npm run dev
```
