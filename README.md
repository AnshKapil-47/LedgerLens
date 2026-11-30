# LedgerLens

AI-powered Invoice Intelligence and Decision Automation platform.

> **Current Stage:** Phase 1 (Revised) — Project Foundation, Java Spring Boot Backend Architecture, and React UI Skeleton.

## Purpose

LedgerLens automates the accounts payable invoice processing workflow:
1. Accept vendor invoices in PDF format.
2. Extract structured invoice information.
3. Match invoices against purchase orders.
4. Validate vendors, amounts, taxes, and line items.
5. Detect duplicate invoices and financial anomalies.
6. Generate explainable decisions (`APPROVED`, `PENDING_REVIEW`, `REJECTED`).
7. Provide human review and approval workflows.
8. Maintain processing history and audit trails.

## Technology Stack

- **Frontend:** React, TypeScript, Vite, Tailwind CSS, React Router, Lucide React
- **Backend:** Java 25, Spring Boot 4.2.0, Maven, Spring Data JPA, Hibernate, Spring Boot Actuator, PostgreSQL JDBC Driver
- **Database:** PostgreSQL 18.3 (via Docker Compose)

## Project Structure

```text
ledgerlens/
├── frontend/                 # React + TypeScript + Vite SaaS UI
│   ├── public/
│   ├── src/
│   │   ├── assets/
│   │   ├── components/       # common, layout, dashboard, invoices
│   │   ├── layouts/          # Application shell layout
│   │   ├── pages/            # Route page components
│   │   ├── routes/           # React Router configuration
│   │   ├── services/         # API client & health service
│   │   ├── hooks/            # Custom React hooks
│   │   ├── types/            # Shared TypeScript interfaces
│   │   ├── utils/            # Formatting & helper utilities
│   │   ├── styles/           # Global & Tailwind styles
│   │   ├── App.tsx
│   │   └── main.tsx
│   ├── .env.example
│   ├── package.json
│   ├── tsconfig.json
│   └── vite.config.ts
├── backend/                  # Java 25 + Spring Boot 4.2.0 Maven project
│   ├── .mvn/
│   ├── mvnw / mvnw.cmd
│   ├── pom.xml
│   ├── .env.example
│   └── src/
│       ├── main/
│       │   ├── java/com/ledgerlens/
│       │   │   ├── LedgerLensApplication.java
│       │   │   ├── config/       # AppProperties, CorsConfig
│       │   │   ├── controller/   # RootController, HealthController
│       │   │   ├── dto/          # AppInfoResponse, HealthResponse, ReadinessResponse, ErrorResponse
│       │   │   ├── entity/       # Reserved for Phase 2+
│       │   │   ├── exception/    # ApplicationException, GlobalExceptionHandler
│       │   │   ├── health/       # DatabaseHealthService
│       │   │   ├── repository/   # Reserved for Phase 2+
│       │   │   └── service/      # Reserved for Phase 2+
│       │   └── resources/
│       │       └── application.yml
│       └── test/java/com/ledgerlens/
│           ├── LedgerLensApplicationTests.java
│           ├── controller/
│           ├── health/
│           └── integration/
├── docs/
│   ├── architecture/         # Architecture notes
│   └── phase-reports/        # Phase audit reports & template
├── docker-compose.yml        # PostgreSQL 18.3 local service
├── .gitignore
├── .env.example
└── README.md
```

## Environment Setup

Copy the example environment files and adjust values if needed (never commit `.env` files):

```bash
cp .env.example .env
cp backend/.env.example backend/.env
cp frontend/.env.example frontend/.env
```

For the Spring Boot backend, supply variables from `backend/.env` (or export them in your shell/IDE):
`APP_NAME`, `APP_VERSION`, `SERVER_PORT`, `SPRING_PROFILES_ACTIVE` (`dev` or `prod`), `CORS_ALLOWED_ORIGINS`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`.

### AI extraction configuration (Spring AI Google GenAI)

Invoice extraction uses Spring AI's `ChatClient` backed by Google's native Gemini Developer API (`spring-ai-starter-model-google-genai`). Export these in your shell (never commit real values):

| Variable | Purpose |
|---|---|
| `GEMINI_API_KEY` | Google AI Studio API key. Absent: the app still starts and an extraction fails with `AI_CREDENTIALS_MISSING`. |
| `GEMINI_MODEL` | Gemini model ID (default: `gemini-3.8-flash`). Supports structured JSON and multimodal page images. |
| `AI_TIMEOUT` | Request timeout for Gemini calls (default: `45s`). |
| `AI_MAX_ATTEMPTS` | Bounded total HTTP attempts per extraction (default: `2`: 1 initial + 1 retry). |

Scanned PDFs go through Gemini's native multimodal vision input by default (`AI_VISION_ENABLED=true`). Tesseract is optional (`OCR_ENABLED=true`, `TESSERACT_PATH`, `TESSDATA_PATH`, `OCR_LANGUAGE`) and is used only to corroborate vision evidence; without it, evidence on scanned pages stays unverified and goes to human review. See [gemini-provider-migration.md](docs/gemini-provider-migration.md).

### Validation rules worth knowing for a demo

- **Duplicates** are detected against earlier invoices only, and earlier invoices whose processing `FAILED` are ignored, so re-uploading a file after a failed attempt is not a duplicate. A genuine earlier invoice with the same file hash (or the same vendor, number, currency and total) still makes the new one `REJECTED`.
- **Line items** are verified: an invoice with no extracted line items, or a line missing quantity, unit price or an amount, fails `LINE_ITEMS_COMPLETE` and goes to human review instead of being auto-approved (the other line checks cannot silently skip it).
- The AI never decides: matching, validation and the approve/review/reject decision are deterministic. See `docs/phase-reports/FINAL_SUBMISSION_REPORT.md` for the exact demo workflow, test results and limitations.

## Running the Project

### 1. Start PostgreSQL

```bash
docker compose up -d
docker compose ps
```

### 2. Start the Backend (Java 25 + Spring Boot)

```bash
cd backend
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
cd backend
$env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL = "gemini-3.8-flash"
.\mvnw.cmd spring-boot:run
```

Or build and run the executable JAR:

```bash
cd backend
./mvnw clean package
java -jar target/ledgerlens-backend-0.1.0-SNAPSHOT.jar
```

### 3. Start the Frontend

```bash
cd frontend
npm install
npm run dev
```

Frontend will be available at `http://localhost:5173` and backend at `http://localhost:8000`.

## Running Backend Tests

```bash
cd backend
./mvnw clean verify
```

## Initial API Endpoints (Phase 1)

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/` | Basic application metadata |
| `GET` | `/api/v1/health` | Backend liveness & application status |
| `GET` | `/api/v1/health/ready` | Database readiness check (returns `503` if PostgreSQL is unreachable) |
| `GET` | `/actuator/health` | Spring Boot Actuator health endpoint |
