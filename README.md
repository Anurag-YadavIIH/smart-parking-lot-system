# Smart Parking Lot System

A full-stack parking management system that handles vehicle entry/exit, allocates spots
by vehicle size, tracks duration, and computes fees — designed so **concurrent
check-ins never double-book a spot**, even under heavy load from multiple app instances.

The database (PostgreSQL), not an in-memory map, is the single source of truth for spot
availability. See [DESIGN.md](DESIGN.md) for the full low-level design.

---

## Highlights

- **Smallest-compatible-spot-first allocation** — a CAR takes a COMPACT spot before a
  LARGE one, so LARGE spots stay free for BUSes.
- **Non-blocking concurrency** via `PESSIMISTIC_WRITE` + `SKIP LOCKED` — simultaneous
  check-ins grab *different* rows instead of queuing behind each other.
- **Defense in depth** — `@Transactional` services, pessimistic row locks, an `@Version`
  optimistic-lock column, and two Postgres partial unique indexes all independently
  guarantee "no double-booking."
- **Data-driven fees** — grace period → hourly (rounded up) → daily cap, with rates
  loaded from a `rate_card` table via a swappable `FeeStrategy`.
- **Live dashboard** — auto-refreshing availability, check-in/out, and an active-vehicles
  table, built with React + Vite + Tailwind.

---

## Tech Stack

| Layer    | Technology |
|----------|------------|
| Backend  | Java 17, Spring Boot 3.x, Spring Data JPA, Maven (`./mvnw`) |
| Database | PostgreSQL 16 (Docker container `parking-db`, db `parking`) |
| Frontend | Vite + React + Tailwind CSS v4 |
| Testing  | JUnit 5, AssertJ, `@DataJpaTest` / `@SpringBootTest` against the real Postgres instance |

---

## System Architecture

```mermaid
flowchart TB
    subgraph Client["Browser"]
        FE["React + Vite + Tailwind<br/>Dashboard · Check-In · Check-Out · Active Vehicles<br/>(auto-refresh every 5s)"]
    end

    subgraph Backend["Spring Boot Backend — :8083"]
        direction TB
        CTRL["Controller layer<br/>ParkingController<br/>(validation, DTO mapping — no business logic)"]
        SVC["Service layer<br/>ParkingService · AllocationService · FeeService<br/>@Transactional entry / exit"]
        REPO["Repository layer (Spring Data JPA)<br/>PESSIMISTIC_WRITE + SKIP LOCKED spot query"]
        CTRL --> SVC --> REPO
    end

    subgraph DB["PostgreSQL 16 — db: parking"]
        TABLES["parking_lot · parking_floor · parking_spot (+@Version)<br/>vehicle · rate_card · parking_ticket<br/>ux_active_spot · ux_active_vehicle (partial unique indexes)"]
    end

    FE -- "REST / JSON" --> CTRL
    REPO --> TABLES
```

**Why the database is the source of truth:** every read (`/availability`, `/active`)
and write (`/entry`, `/exit`) goes through the same `parking_spot` / `parking_ticket`
rows, so availability counts are always consistent — and the design holds even if you
scale the backend horizontally, because locking happens in Postgres, not in app memory.

### Four independent concurrency safeguards

| # | Mechanism | Guards against |
|---|-----------|----------------|
| 1 | `@Transactional` service methods | Partial writes — entry/exit are atomic |
| 2 | `PESSIMISTIC_WRITE` + `SKIP LOCKED` on spot selection | Two transactions claiming the same spot, *and* blocking each other |
| 3 | `@Version` optimistic lock on `ParkingSpot` | Lost updates if a row is somehow modified outside the locked query |
| 4 | `ux_active_spot`, `ux_active_vehicle` partial unique indexes | Double-booked spot or double check-in, even on an app-logic bug |

---

## Data Model

```mermaid
erDiagram
    PARKING_LOT ||--o{ PARKING_FLOOR : "has"
    PARKING_FLOOR ||--o{ PARKING_SPOT : "has"
    PARKING_SPOT ||--o{ PARKING_TICKET : "assigned via"
    VEHICLE ||--o{ PARKING_TICKET : "owns"

    PARKING_LOT {
        bigserial id PK
        varchar name
    }
    PARKING_FLOOR {
        bigserial id PK
        bigint lot_id FK
        int floor_number "UNIQUE (lot_id, floor_number)"
    }
    PARKING_SPOT {
        bigserial id PK
        bigint floor_id FK
        varchar spot_number "UNIQUE (floor_id, spot_number)"
        varchar spot_type "MOTORCYCLE | COMPACT | LARGE"
        varchar status "AVAILABLE | OCCUPIED | OUT_OF_SERVICE"
        bigint version "@Version optimistic lock"
    }
    VEHICLE {
        bigserial id PK
        varchar license_plate "UNIQUE"
        varchar vehicle_type "MOTORCYCLE | CAR | BUS"
    }
    PARKING_TICKET {
        bigserial id PK
        bigint vehicle_id FK
        bigint spot_id FK
        timestamptz entry_time
        timestamptz exit_time
        varchar status "ACTIVE | COMPLETED | LOST"
        numeric fee
    }
    RATE_CARD {
        bigserial id PK
        varchar vehicle_type "UNIQUE — joined to ticket's vehicle_type"
        int grace_minutes
        numeric hourly_rate
        numeric daily_max
    }
```

```sql
-- A spot can have at most ONE active ticket
CREATE UNIQUE INDEX ux_active_spot    ON parking_ticket (spot_id)    WHERE status = 'ACTIVE';
-- A vehicle can have at most ONE active ticket (no double check-in)
CREATE UNIQUE INDEX ux_active_vehicle ON parking_ticket (vehicle_id) WHERE status = 'ACTIVE';
```

---

## Core Algorithms

### 1. Spot Allocation — smallest compatible spot first

```java
public List<SpotType> compatibleSpotTypes() {
    return switch (this) {
        case MOTORCYCLE -> List.of(SpotType.MOTORCYCLE, SpotType.COMPACT, SpotType.LARGE);
        case CAR        -> List.of(SpotType.COMPACT, SpotType.LARGE);
        case BUS        -> List.of(SpotType.LARGE);
    };
}
```

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")) // SKIP LOCKED
@Query("""
       SELECT s FROM ParkingSpot s
       WHERE s.status = AVAILABLE AND s.spotType IN :types
       ORDER BY s.spotType ASC, s.id ASC
       """)
List<ParkingSpot> findAllocatableSpots(@Param("types") List<SpotType> types, Pageable pageable);
```

When two cars check in at the same instant and only one COMPACT spot is free:

```mermaid
sequenceDiagram
    participant A as Request A (CAR)
    participant B as Request B (CAR)
    participant DB as PostgreSQL<br/>(1 AVAILABLE COMPACT spot, id=42)

    par Two concurrent transactions
        A->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        DB-->>A: row 42 (locked for A)
    and
        B->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        DB-->>B: empty — row 42 is locked, so it's skipped
    end

    A->>DB: UPDATE spot 42 SET status='OCCUPIED'<br/>INSERT ticket → COMMIT
    Note over B: AllocationService finds no candidates<br/>→ throws LotFullException → HTTP 409
```

Neither request blocks waiting on the other — they either win immediately or fail
immediately with `LotFullException`.

### 2. Fee Calculation — `FeeStrategy` (Strategy pattern)

`HourlyCappedFeeStrategy`: free within a grace period → hourly rate rounded **up** to
the next hour → capped at a daily maximum, multiplied by the number of days. Rates
are data (`rate_card` table), not code.

| Vehicle    | Grace | Hourly | Daily max |
|------------|-------|--------|-----------|
| MOTORCYCLE | 15 min | ₹20  | ₹150 |
| CAR        | 15 min | ₹40  | ₹300 |
| BUS        | 15 min | ₹100 | ₹800 |

```java
long hours = (long) Math.ceil(minutes / 60.0);
BigDecimal fee = rate.getHourlyRate().multiply(BigDecimal.valueOf(hours));
long days = (long) Math.ceil(hours / 24.0);
BigDecimal cap = rate.getDailyMax().multiply(BigDecimal.valueOf(days));
return fee.min(cap).setScale(2, RoundingMode.HALF_UP);
```

All money is `BigDecimal`; all timestamps are `Instant`/`OffsetDateTime` — never
`double` or wall-clock-naive types.

---

## REST API

Base URL: `http://localhost:8083`

| Method | Path | Body | Success | Errors |
|--------|------|------|---------|--------|
| `POST` | `/api/parking/entry` | `{ "licensePlate": "KA01AB1234", "vehicleType": "CAR" }` | `201` ticket + assigned spot | `409` vehicle already parked / lot full, `400` validation |
| `POST` | `/api/parking/exit` | `{ "licensePlate": "KA01AB1234" }` | `200` duration + fee | `404` no active ticket |
| `GET`  | `/api/parking/availability` | — | `200` counts by floor, spot type & status | — |
| `GET`  | `/api/parking/active` | — | `200` all currently parked vehicles | — |
| `GET`  | `/api/parking/tickets/{id}` | — | `200` ticket detail | `404` not found |

Errors share a consistent JSON shape via `@RestControllerAdvice`:

```json
{
  "timestamp": "2026-06-14T08:58:15.77Z",
  "status": 409,
  "error": "Conflict",
  "message": "Vehicle UITEST01 already has an active parking ticket",
  "path": "/api/parking/entry"
}
```

Sample entry response:

```json
{
  "ticketId": 94,
  "licensePlate": "UITEST01",
  "vehicleType": "CAR",
  "spot": { "floor": 1, "spotNumber": "C-101", "spotType": "COMPACT" },
  "entryTime": "2026-06-14T08:58:12.76Z",
  "exitTime": null,
  "status": "ACTIVE",
  "fee": null
}
```

---

## Project Structure

```
smart-parking-lot/
├── backend/
│   └── src/main/java/com/example/parking/
│       ├── domain/        # entities + enums (VehicleType, SpotType, SpotStatus, ...)
│       ├── repository/     # JPA repos, incl. SKIP LOCKED allocation query
│       ├── service/        # ParkingService, AllocationService, FeeService
│       ├── fee/             # FeeStrategy + HourlyCappedFeeStrategy
│       ├── controller/     # ParkingController, HealthController
│       ├── dto/             # request/response records
│       ├── config/         # CORS config
│       └── exception/       # custom exceptions + @RestControllerAdvice
├── frontend/
│   └── src/
│       ├── api/client.js                  # fetch wrapper
│       ├── components/
│       │   ├── AvailabilityGrid.jsx       # Dashboard
│       │   ├── CheckInForm.jsx
│       │   ├── CheckOutForm.jsx
│       │   └── ActiveVehiclesTable.jsx
│       └── App.jsx                        # tabbed layout
├── DESIGN.md                # full low-level design (source of truth)
└── CLAUDE.md                # project conventions
```

---

## Getting Started

### Prerequisites

- Java 17, the Maven wrapper (included)
- Docker (for PostgreSQL)
- Node.js + npm

### 1. Database

PostgreSQL 16 runs in Docker as `parking-db` with database `parking`. Seed data
(3 floors × [2 MOTORCYCLE, 6 COMPACT, 2 LARGE] spots, plus the rate card) loads
automatically via `data.sql` on startup.

### 2. Backend

```powershell
cd backend
.\mvnw spring-boot:run
```

Starts on **`:8083`** (8080–8082 are used by unrelated containers on this machine).

### 3. Frontend

```powershell
cd frontend
npm install
npm run dev
```

Starts on **`:5173`** and talks to the backend at `http://localhost:8083` (CORS
enabled for this origin).

---

## Testing

```powershell
cd backend
.\mvnw test
```

**26/26 tests pass** across four layers:

| Suite | Focus |
|-------|-------|
| `HourlyCappedFeeStrategyTest` | Grace period, hourly rounding, daily cap math |
| `ParkingSpotRepositoryTest` | Smallest-compatible-first allocation query |
| `ParkingServiceTest` | Check-in/out flows, error cases (already parked, ticket not found) |
| `ParkingControllerTest` | REST endpoints, validation, error response shape |
| `ConcurrencyTest` | **The concurrency claim** |

### The headline test

With exactly **one** compatible spot available, **50 simultaneous check-ins** for CARs
are fired at once:

```java
ExecutorService pool = Executors.newFixedThreadPool(10);
List<Future<TicketResponse>> results = IntStream.range(0, 50)
    .mapToObj(i -> pool.submit(() -> parkingService.checkIn(new EntryRequest(plate(i), VehicleType.CAR))))
    .toList();
```

**Result: exactly 1 succeeds, 49 throw `LotFullException`** — direct proof that
`PESSIMISTIC_WRITE` + `SKIP LOCKED` prevents double-booking under real contention, with
no deadlocks and no blocking between transactions.
