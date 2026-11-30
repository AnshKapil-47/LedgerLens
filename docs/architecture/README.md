# LedgerLens Architecture Overview (Phase 1 — Java Revision)

## High-Level Layers

1. **Frontend (`frontend/`)**: Single-page React + TypeScript application served by Vite. Communicates with the backend over REST (`/api/v1/*`) using `fetch` wrapped in `src/services/apiClient.ts`.
2. **Backend (`backend/`)**: Java 25 + Spring Boot 4.2.0 monolith built with Maven, structured into `config` (`AppProperties`, `CorsConfig`), `controller` (`RootController`, `HealthController`), `dto` (immutable Java records), `health` (`DatabaseHealthService`), and `exception` (`GlobalExceptionHandler` via `@RestControllerAdvice`). Domain packages (`entity`, `repository`, `service`) are scaffolded for Phase 2+.
3. **Database (`docker-compose.yml`)**: PostgreSQL 18.3 running in Docker with a named persistent volume (`ledgerlens_pgdata`) and `pg_isready` health check. Spring Boot connects via HikariCP and Spring Data JPA (`hibernate.ddl-auto=none`).

## Phase 1 Scope Boundary

Phase 1 establishes only the application skeleton, health/readiness endpoints, CORS, logging, and UI shell. No business entities, OCR, LLM, PO matching, or approval workflows are implemented yet.
