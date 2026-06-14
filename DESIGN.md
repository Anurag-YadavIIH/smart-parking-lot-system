# Smart Parking Lot System — Low-Level Design

A backend system that manages vehicle entry/exit, allocates parking spots by vehicle
size, tracks duration, and calculates fees on exit — built to handle many vehicles
entering and leaving **concurrently** without double-booking a spot.

- **Backend:** Java 17, Spring Boot 3.x, Spring Data JPA, Maven
- **Database:** H2 for local dev (zero install) → PostgreSQL for "real" concurrency (`SKIP LOCKED`)
- **Frontend:** Vite + React + Tailwind (live availability dashboard + check-in/out)

---

## 1. Architecture Overview

```
                ┌──────────────────────────────┐
   Browser ───► │  React + Vite Frontend       │
                │  (dashboard, check-in/out)   │
                └───────────────┬──────────────┘
                                │ REST / JSON
                ┌───────────────▼──────────────┐
                │   Controller layer (REST)    │   validation, DTO mapping
                ├──────────────────────────────┤
                │   Service layer              │   business logic, @Transactional,
                │   (Parking, Fee, Allocation) │   locking, fee strategy
                ├──────────────────────────────┤
                │   Repository layer (JPA)     │   queries, pessimistic locks
                ├──────────────────────────────┤
                │   Database (H2 / PostgreSQL) │   rows + constraints = source of truth
                └──────────────────────────────┘
```

**Design principle:** the *database* is the source of truth for spot availability, not an
in-memory map. This is what makes concurrency correct even with multiple app instances.

---

## 2. Data Model

### 2.1 Entities & relationships

```
ParkingLot 1───* ParkingFloor 1───* ParkingSpot 1───* ParkingTicket *───1 Vehicle
                                                              │
                                                       *───1 RateCard (per VehicleType)
```

### 2.2 Enums

```java
public enum VehicleType {
    MOTORCYCLE, CAR, BUS;

    /** Compatible spot types, smallest-first (so we never waste a big spot). */
    public List<SpotType> compatibleSpotTypes() {
        return switch (this) {
            case MOTORCYCLE -> List.of(SpotType.MOTORCYCLE, SpotType.COMPACT, SpotType.LARGE);
            case CAR        -> List.of(SpotType.COMPACT, SpotType.LARGE);
            case BUS        -> List.of(SpotType.LARGE);
        };
    }
}

public enum SpotType   { MOTORCYCLE, COMPACT, LARGE }
public enum SpotStatus { AVAILABLE, OCCUPIED, OUT_OF_SERVICE }
public enum TicketStatus { ACTIVE, COMPLETED, LOST }
```

The "smallest compatible first" rule is the heart of efficient allocation: a CAR takes a
COMPACT spot before a LARGE one, keeping LARGE spots free for BUSes.

### 2.3 Schema (PostgreSQL dialect)

```sql
CREATE TABLE parking_lot (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(120) NOT NULL
);

CREATE TABLE parking_floor (
    id           BIGSERIAL PRIMARY KEY,
    lot_id       BIGINT NOT NULL REFERENCES parking_lot(id),
    floor_number INT NOT NULL,
    UNIQUE (lot_id, floor_number)
);

CREATE TABLE parking_spot (
    id          BIGSERIAL PRIMARY KEY,
    floor_id    BIGINT NOT NULL REFERENCES parking_floor(id),
    spot_number VARCHAR(20) NOT NULL,
    spot_type   VARCHAR(20) NOT NULL,             -- MOTORCYCLE | COMPACT | LARGE
    status      VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    version     BIGINT NOT NULL DEFAULT 0,         -- optimistic-lock guard
    UNIQUE (floor_id, spot_number)
);
CREATE INDEX idx_spot_alloc ON parking_spot (status, spot_type);

CREATE TABLE vehicle (
    id            BIGSERIAL PRIMARY KEY,
    license_plate VARCHAR(20) NOT NULL UNIQUE,
    vehicle_type  VARCHAR(20) NOT NULL
);

CREATE TABLE rate_card (
    id            BIGSERIAL PRIMARY KEY,
    vehicle_type  VARCHAR(20) NOT NULL UNIQUE,
    grace_minutes INT NOT NULL DEFAULT 15,
    hourly_rate   NUMERIC(10,2) NOT NULL,
    daily_max     NUMERIC(10,2) NOT NULL
);

CREATE TABLE parking_ticket (
    id          BIGSERIAL PRIMARY KEY,
    vehicle_id  BIGINT NOT NULL REFERENCES vehicle(id),
    spot_id     BIGINT NOT NULL REFERENCES parking_spot(id),
    entry_time  TIMESTAMPTZ NOT NULL,
    exit_time   TIMESTAMPTZ,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | COMPLETED | LOST
    fee         NUMERIC(10,2)
);

-- SAFETY NET 1: a spot can have at most ONE active ticket (Postgres partial index)
CREATE UNIQUE INDEX ux_active_spot   ON parking_ticket (spot_id)    WHERE status = 'ACTIVE';
-- SAFETY NET 2: a vehicle can have at most ONE active ticket (no double check-in)
CREATE UNIQUE INDEX ux_active_vehicle ON parking_ticket (vehicle_id) WHERE status = 'ACTIVE';
```

> These two partial unique indexes mean even if the application logic had a bug, the
> database would *refuse* to double-book a spot or check a vehicle in twice. Defense in depth.
> (H2 doesn't support partial indexes; rely on the locking + status checks there, and add
> these when you point at PostgreSQL.)

### 2.4 JPA entity (the one that matters — `ParkingSpot`)

```java
@Entity
@Table(name = "parking_spot",
       uniqueConstraints = @UniqueConstraint(columnNames = {"floor_id", "spot_number"}))
public class ParkingSpot {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY) private ParkingFloor floor;
    private String spotNumber;

    @Enumerated(EnumType.STRING) private SpotType spotType;
    @Enumerated(EnumType.STRING) private SpotStatus status = SpotStatus.AVAILABLE;

    @Version private Long version;   // optimistic-lock guard
    // getters/setters...
}
```

`ParkingTicket` uses `Instant`/`OffsetDateTime` for times and `BigDecimal` for `fee`
(never use `double` for money).

---

## 3. Spot Allocation Algorithm

**Goal:** when a vehicle enters, atomically claim the *smallest compatible available spot*.

### 3.1 Logic

```
1. Resolve/create Vehicle by license plate.
2. Reject if vehicle already has an ACTIVE ticket (idempotent entry).
3. compatibleTypes = vehicleType.compatibleSpotTypes()   // smallest-first
4. Atomically find-and-lock the first AVAILABLE spot in those types
   (ordered by spot_type ascending, then id).
5. Mark spot OCCUPIED, create ACTIVE ticket with entry_time = now.
6. Commit. If no spot found -> throw LotFullException.
```

Complexity is `O(log n)` per allocation thanks to the `(status, spot_type)` index — the DB
jumps straight to the first matching available row instead of scanning.

### 3.2 The locking query (this is the concurrency-safe core)

```java
public interface ParkingSpotRepository extends JpaRepository<ParkingSpot, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")) // SKIP LOCKED
    @Query("""
           SELECT s FROM ParkingSpot s
           WHERE s.status = com.example.parking.domain.SpotStatus.AVAILABLE
             AND s.spotType IN :types
           ORDER BY s.spotType ASC, s.id ASC
           """)
    List<ParkingSpot> findAllocatableSpots(@Param("types") List<SpotType> types, Pageable pageable);
}
```

```java
// In the service:
List<ParkingSpot> candidates =
        spotRepo.findAllocatableSpots(vehicleType.compatibleSpotTypes(), PageRequest.of(0, 1));
ParkingSpot spot = candidates.stream().findFirst()
        .orElseThrow(() -> new LotFullException(vehicleType));
spot.setStatus(SpotStatus.OCCUPIED);
// save spot + create ticket, all inside one @Transactional method
```

- `PESSIMISTIC_WRITE` + `SKIP LOCKED` (the `-2` hint) means two simultaneous entries grab
  **different** rows instead of fighting over the same one — no deadlocks, no blocking.
- On H2 (dev) `SKIP LOCKED` degrades gracefully to ordinary row locking; correctness holds,
  you just get brief blocking under contention. PostgreSQL gives you the full non-blocking behavior.

---

## 4. Fee Calculation

**Goal:** fee based on duration of stay and vehicle type. Built as a **Strategy** so you can
swap pricing models without touching the rest of the system.

### 4.1 Rules implemented

- Free if within a configurable **grace period** (e.g. 15 min).
- Otherwise charge per **hour, rounded up** (a 61-minute stay = 2 hours).
- Capped at a **daily maximum** per vehicle type.
- Rates come from the `rate_card` table, so pricing is data, not code.

Example rate card:

| Vehicle    | Grace | Hourly | Daily max |
|------------|-------|--------|-----------|
| MOTORCYCLE | 15m   | ₹20    | ₹150      |
| CAR        | 15m   | ₹40    | ₹300      |
| BUS        | 15m   | ₹100   | ₹800      |

### 4.2 Code

```java
public interface FeeStrategy {
    BigDecimal calculate(Instant entry, Instant exit, RateCard rate);
}

@Component
public class HourlyCappedFeeStrategy implements FeeStrategy {
    @Override
    public BigDecimal calculate(Instant entry, Instant exit, RateCard rate) {
        long minutes = Duration.between(entry, exit).toMinutes();
        if (minutes <= rate.getGraceMinutes()) return BigDecimal.ZERO;

        long hours = (long) Math.ceil(minutes / 60.0);
        BigDecimal fee = rate.getHourlyRate().multiply(BigDecimal.valueOf(hours));

        long days = (long) Math.ceil(hours / 24.0);
        BigDecimal cap = rate.getDailyMax().multiply(BigDecimal.valueOf(days));
        return fee.min(cap).setScale(2, RoundingMode.HALF_UP);
    }
}
```

### 4.3 Check-out flow

```
1. Find ACTIVE ticket by license plate (or ticket id).
2. Set exit_time = now.
3. fee = strategy.calculate(entry, exit, rateCard[vehicleType]).
4. Ticket -> COMPLETED with fee.
5. Spot -> AVAILABLE.  (frees it for the next vehicle, real-time)
```

---

## 5. Concurrency Handling (summary)

Four independent layers — any one would mostly work; together they're bulletproof:

1. **`@Transactional` service methods** — entry and exit each run in one atomic transaction.
2. **Pessimistic row lock + `SKIP LOCKED`** on spot selection — simultaneous entries never
   claim the same spot and never block each other.
3. **`@Version` optimistic lock** on `ParkingSpot` — secondary guard against lost updates.
4. **Partial unique indexes** (`ux_active_spot`, `ux_active_vehicle`) — the database itself
   forbids a double-booked spot or a double check-in, even under a logic bug.

**Real-time availability** is just a `GROUP BY` over `parking_spot.status` — always consistent
because every entry/exit updates the same rows the count reads from.

---

## 6. REST API

| Method | Path                          | Body / Params                         | Returns |
|--------|-------------------------------|----------------------------------------|---------|
| POST   | `/api/parking/entry`          | `{ licensePlate, vehicleType }`        | ticket + assigned spot |
| POST   | `/api/parking/exit`           | `{ licensePlate }` or `{ ticketId }`   | fee + duration |
| GET    | `/api/parking/availability`   | —                                      | counts by floor & spot type |
| GET    | `/api/parking/tickets/{id}`   | —                                      | ticket detail |
| GET    | `/api/parking/active`         | —                                      | all currently parked vehicles |

Error handling via `@RestControllerAdvice`: `LotFullException` → 409, validation → 400,
not-found → 404, with a consistent JSON error body.

Sample entry response:

```json
{
  "ticketId": 1042,
  "licensePlate": "KA01AB1234",
  "vehicleType": "CAR",
  "spot": { "floor": 2, "spotNumber": "C-214", "spotType": "COMPACT" },
  "entryTime": "2025-06-14T09:31:00Z",
  "status": "ACTIVE"
}
```

---

## 7. Frontend (Vite + React + Tailwind)

A clean operator dashboard — practical, not flashy.

**Screens**
- **Dashboard** — availability cards per floor and spot type, auto-refreshing every ~5s;
  big green/red occupancy bars.
- **Check-In** — license plate + vehicle type → shows assigned spot and ticket.
- **Check-Out** — license plate → shows duration and fee, with a confirm button.
- **Active Vehicles** — live table of parked vehicles, time-in-lot, and a quick check-out action.

**Structure**
```
frontend/src/
├── api/client.js          # fetch wrapper -> backend base URL
├── components/
│   ├── AvailabilityGrid.jsx
│   ├── CheckInForm.jsx
│   ├── CheckOutForm.jsx
│   └── ActiveVehiclesTable.jsx
├── App.jsx                # tabbed layout
└── main.jsx
```

API client sketch:

```js
const BASE = import.meta.env.VITE_API_URL ?? "http://localhost:8083";

export const api = {
  availability: () => fetch(`${BASE}/api/parking/availability`).then(r => r.json()),
  checkIn: (licensePlate, vehicleType) =>
    fetch(`${BASE}/api/parking/entry`, {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ licensePlate, vehicleType }),
    }).then(r => r.json()),
  checkOut: (licensePlate) =>
    fetch(`${BASE}/api/parking/exit`, {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ licensePlate }),
    }).then(r => r.json()),
  active: () => fetch(`${BASE}/api/parking/active`).then(r => r.json()),
};
```

Enable CORS on the backend for `http://localhost:5173` (Vite's default port).

---

## 8. Project Structure

```
smart-parking-lot/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/parking/
│       │   ├── ParkingApplication.java
│       │   ├── domain/        # entities + enums
│       │   ├── repository/    # JPA repos (incl. locking query)
│       │   ├── service/       # ParkingService, AllocationService, FeeService
│       │   ├── fee/           # FeeStrategy + HourlyCappedFeeStrategy
│       │   ├── controller/    # ParkingController
│       │   ├── dto/           # request/response records
│       │   ├── config/        # CORS, data seeding
│       │   └── exception/     # custom exceptions + @RestControllerAdvice
│       └── resources/
│           ├── application.yml
│           └── data.sql       # seed floors/spots/rate cards
├── frontend/                  # Vite + React + Tailwind
├── DESIGN.md                  # this file
└── README.md
```

---

## 9. Running it (Windows / VS Code)

**Backend**
```powershell
cd backend
.\mvnw spring-boot:run        # starts on :8083 (8080/8081/8082 are taken by other containers on this machine)
# H2 console at http://localhost:8083/h2-console
```

**Frontend**
```powershell
cd frontend
npm install
npm run dev                   # Vite on :5173
```

**Switch to PostgreSQL** (for full SKIP LOCKED): run Postgres (Docker is easiest), then in
`application.yml` set the datasource URL/username/password and
`spring.jpa.hibernate.ddl-auto: validate`, and add the partial indexes from §2.3.

---

## 10. Testing the concurrency claim

A short integration test proves no double-booking. Seed exactly **1** COMPACT spot, fire
**50** simultaneous check-ins for CARs, assert exactly **1** succeeds and **49** get
`LotFull`. This is the test most worth showing off in the README — it's direct evidence the
concurrency design works.

```java
ExecutorService pool = Executors.newFixedThreadPool(50);
List<Future<Boolean>> results = IntStream.range(0, 50)
    .mapToObj(i -> pool.submit(() -> tryCheckIn("CAR-" + i, VehicleType.CAR)))
    .toList();
long successes = results.stream().filter(this::succeeded).count();
assertThat(successes).isEqualTo(1);
```

---

## 11. Optional: OpenAI key (not required for grading)

If you want one tasteful extra, add a `POST /api/parking/ask` endpoint that turns a plain
question ("how many bus spots are free on floor 3?") into a read-only query summary. Keep it
isolated from core flows so it never affects allocation or fees. Skip entirely if you're tight
on time — it earns no required marks.
