# Smart Parking Lot — Project Context

The full low-level design and reference code is the source of truth: @DESIGN.md
Follow it exactly. If something here conflicts with a casual prompt, this file wins.

## Stack
- Backend: Java 17, Spring Boot 3.x, Spring Data JPA, Maven (use the wrapper `./mvnw`).
- Database: PostgreSQL 16 (Docker container `parking-db`, db `parking`). No H2.
- Frontend: Vite + React + Tailwind in `frontend/`, talks to backend over REST.
- Money is always `BigDecimal`. Times are always `Instant` / `OffsetDateTime`. Never `double` for money.

## Architecture rules
- Layering is strict: Controller → Service → Repository. Controllers hold no business logic.
- Package root: `com.example.parking` with subpackages domain, repository, service, fee,
  controller, dto, config, exception (see DESIGN.md §8).
- DTOs are Java records. Entities never leak out of the service layer — map to DTOs.
- All write operations (entry, exit) are `@Transactional`.

## Non-negotiables (the graded parts)
- Spot allocation uses the smallest compatible spot first (DESIGN.md §3) via the
  `PESSIMISTIC_WRITE` + `SKIP LOCKED` repository query. Do not replace this with an
  in-memory map or a plain `findFirst` — concurrency correctness depends on it.
- `ParkingSpot` keeps an `@Version` field. Keep the two partial unique indexes
  (`ux_active_spot`, `ux_active_vehicle`) in the schema.
- Fee logic is a `FeeStrategy` interface with `HourlyCappedFeeStrategy` (grace period →
  hourly rounded up → daily cap). Rates come from the `rate_card` table, not hardcoded.
- Keep the concurrency integration test from DESIGN.md §10 (50 check-ins, 1 spot, 1 wins).

## Commands
- Run backend:   `cd backend && ./mvnw spring-boot:run`   (port 8083 — 8080/8081/8082 are taken by unrelated containers on this machine)
- Run tests:     `cd backend && ./mvnw test`
- Run frontend:  `cd frontend && npm install && npm run dev`   (port 5173)
- DB is already running in Docker; do not switch the project to H2.

## Workflow expectations
- Build and test the backend layer-by-layer (domain → repo → service → controller) and
  confirm it compiles/runs before starting the frontend.
- After adding an endpoint, add or update its test. Don't batch a dozen untested files.
- Enable CORS for http://localhost:5173 (config package).
