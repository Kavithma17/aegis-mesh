# Architecture (current system)

This document describes how Aegis-Mesh works **today**, as built in the code. Every diagram below matches a real code path; the class and method names are given so each step can be traced.

For the design the project is moving towards (catalogue, per-pharmacy prices, roles), see [TARGET_ARCHITECTURE.md](TARGET_ARCHITECTURE.md).

The diagrams use [Mermaid](https://mermaid.js.org/) and render on GitHub and in VS Code (with a Mermaid preview extension).

- [1. Components](#1-components)
- [2. Request lifecycle](#2-request-lifecycle)
- [3. Happy path: request is reserved](#3-happy-path-request-is-reserved)
- [4. Not enough stock: request is rejected](#4-not-enough-stock-request-is-rejected)
- [5. Cancel: compensation releases stock](#5-cancel-compensation-releases-stock)
- [6. Race: cancel arrives before the reservation](#6-race-cancel-arrives-before-the-reservation)
- [7. Concurrency: two patients, one box left](#7-concurrency-two-patients-one-box-left)
- [8. Failures: retries and dead-letter topic](#8-failures-retries-and-dead-letter-topic)
- [9. Known gap: dual write](#9-known-gap-dual-write)

---

## 1. Components

```mermaid
flowchart LR
    patient([Patient])
    ui[Storefront UI<br/>React · :5173]

    subgraph request [Request Service · :8080]
        rapi[REST API]
        rdb[(request_db)]
    end

    subgraph stock [Inventory Service · :8081]
        sapi[REST API]
        sdb[(inventory_db)]
    end

    kafka{{Apache Kafka}}

    patient --> ui
    ui -- REST --> rapi
    ui -- REST --> sapi
    rapi --- rdb
    sapi --- sdb
    rapi -- "medicine-request.created<br/>medicine-request.cancelled" --> kafka
    kafka -- "stock.reservation-result" --> rapi
    kafka -- "created / cancelled" --> sapi
    sapi -- "stock.reservation-result" --> kafka
```

| Rule | Why |
|---|---|
| Each service owns its database; no service reads another's tables | Services can change their schema and deploy independently |
| Services talk to each other only through Kafka events | A slow or stopped Inventory Service does not block a patient from creating a request |
| Every event uses the `requestId` as its Kafka key | All events for one request go to the same partition and arrive in order |
| Each service keeps its own copy of the event records (no shared library) | The JSON shape is the contract, not a Java class |

---

## 2. Request lifecycle

The status of a request in `request_db` (`RequestStatus`):

```mermaid
stateDiagram-v2
    [*] --> CREATED: POST /api/requests
    CREATED --> STOCK_RESERVED: result RESERVED
    CREATED --> STOCK_REJECTED: result REJECTED
    CREATED --> CANCELLED: PATCH /cancel
    STOCK_RESERVED --> CANCELLED: PATCH /cancel (stock released)
    STOCK_REJECTED --> CANCELLED: PATCH /cancel (nothing to release)
    CANCELLED --> [*]
```

`STOCK_PENDING` exists in the enum but nothing sets it yet.

---

## 3. Happy path: request is reserved

The patient asks for 2 × Paracetamol at pharmacy `PH001`, which has 10 available.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant RDB as request_db
    participant K as Kafka
    participant SS as Inventory Service
    participant SDB as inventory_db

    P->>RS: POST /api/requests {pharmacy PH001, PCM500 × 2}
    RS->>RDB: INSERT request (status CREATED)
    RS-)K: medicine-request.created (key = requestId)
    RS-->>P: 201 Created {status: CREATED}
    Note over P,RS: The patient gets an answer immediately.<br/>Reserving happens in the background.

    K-)SS: medicine-request.created
    Note over SS: MedicineRequestEventListener.onRequestCreated
    SS->>SDB: reservation for this requestId already exists?
    SDB-->>SS: no
    SS->>SDB: SELECT stock ... FOR UPDATE (row lock)
    SS->>SS: available 10 ≥ 2 → reserve
    SS->>SDB: reserved += 2, INSERT reservation RESERVED
    Note over SS,SDB: COMMIT (lock released)
    SS-)K: stock.reservation-result {RESERVED, RES-…}

    K-)RS: stock.reservation-result
    Note over RS: ReservationResultListener → applyReservationResult
    RS->>RDB: status CREATED → STOCK_RESERVED
    P->>RS: GET /api/requests/{id}
    RS-->>P: {status: STOCK_RESERVED, reservationNumber}
```

**Why "available" and not just a stock count:** stock is stored as `onHand` and `reserved`, with `available = onHand − reserved`. A reservation holds stock without removing it, so a cancel can give it back exactly.

---

## 4. Not enough stock: request is rejected

Same flow, but the patient asks for 50 when only 10 are available.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant K as Kafka
    participant SS as Inventory Service
    participant SDB as inventory_db

    P->>RS: POST /api/requests {PCM500 × 50}
    RS-)K: medicine-request.created
    RS-->>P: 201 {status: CREATED}

    K-)SS: medicine-request.created
    SS->>SDB: SELECT stock ... FOR UPDATE
    SS->>SS: available 10 < 50 → reject
    SS->>SDB: INSERT reservation REJECTED (reason), stock unchanged
    SS-)K: reservation-result {REJECTED, "Insufficient stock … Requested=50, Available=10"}

    K-)RS: reservation-result
    RS->>RS: status → STOCK_REJECTED, statusReason = reason
```

A business failure (not enough stock, unknown or inactive pharmacy) is **not an error to retry**. Retrying will never make it succeed, so it becomes a normal `REJECTED` answer with a reason the patient can read.

---

## 5. Cancel: compensation releases stock

There is no transaction across the two databases. Instead, each step is a local transaction and **cancelling is the compensating action** that undoes the reservation. This is a *choreography saga*: no central coordinator, each service reacts to events.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant K as Kafka
    participant SS as Inventory Service
    participant SDB as inventory_db

    Note over RS: Request is STOCK_RESERVED (2 held)
    P->>RS: PATCH /api/requests/{id}/cancel
    RS->>RS: status → CANCELLED
    RS-)K: medicine-request.cancelled
    RS-->>P: 200 {status: CANCELLED}

    K-)SS: medicine-request.cancelled
    Note over SS: MedicineRequestCancelledListener<br/>→ releaseReservationForRequest
    SS->>SDB: find reservation by requestId
    alt RESERVED
        SS->>SDB: lock stock rows, reserved −= 2, status RELEASED
    else REJECTED, RELEASED or not found
        SS->>SS: nothing to do (safe to receive twice)
    end
```

A request that was `STOCK_REJECTED` never held stock, so cancelling it does not publish an event at all.

---

## 6. Race: cancel arrives before the reservation

`created` and `cancelled` are on **different topics**, so Kafka does not guarantee their order. If the patient cancels very quickly, the Inventory Service can see the cancel first.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant K as Kafka
    participant SS as Inventory Service

    P->>RS: POST /api/requests
    RS-)K: created
    P->>RS: PATCH /cancel (a moment later)
    RS->>RS: status → CANCELLED
    RS-)K: cancelled

    K-)SS: cancelled (arrives first)
    SS->>SS: no reservation yet → nothing to release
    K-)SS: created (arrives second)
    SS->>SS: reserve stock → RESERVED ⚠ held for a cancelled request
    SS-)K: reservation-result {RESERVED}

    K-)RS: reservation-result
    RS->>RS: request is CANCELLED but result is RESERVED
    RS-)K: cancelled (published again)
    K-)SS: cancelled
    SS->>SS: release stock ✔
```

The fix lives in `MedicineRequestService.applyReservationResult`: a `RESERVED` result for a cancelled request triggers the compensation again. Release is idempotent, so sending `cancelled` twice is harmless.

---

## 7. Concurrency: two patients, one box left

Two Inventory Service consumers (or a REST call and a consumer) try to reserve the last unit at the same moment.

```mermaid
sequenceDiagram
    autonumber
    participant A as Reservation A
    participant DB as inventory_db (PCM500 row)
    participant B as Reservation B

    Note over DB: onHand 10, reserved 9 → available 1
    A->>DB: SELECT … FOR UPDATE
    DB-->>A: row locked by A (available 1)
    B->>DB: SELECT … FOR UPDATE
    Note over B,DB: B waits — row is locked
    A->>DB: reserved = 10, COMMIT
    Note over DB: lock released
    DB-->>B: row (available 0)
    B->>B: 0 < 1 → REJECTED
    B->>DB: COMMIT (no stock change)
```

Without the lock both would read `available 1` and both would reserve, leaving `available −1` (**overselling**).

When one reservation contains several medicines, the rows are always locked **sorted by medicine code**. If A locked `X` then `Y` while B locked `Y` then `X`, each would wait for the other forever (deadlock). A fixed order prevents that.

---

## 8. Failures: retries and dead-letter topic

Configured in `KafkaErrorHandlingConfig` (both services).

```mermaid
sequenceDiagram
    autonumber
    participant K as Kafka
    participant L as Listener
    participant DB as Database
    participant DLT as <topic>-dlt

    K-)L: event
    L->>DB: process
    DB--xL: error (e.g. database restarting)
    Note over L: retry after 1 s
    L->>DB: process
    DB--xL: error
    Note over L: retry after 2 s
    L->>DB: process
    DB--xL: error
    Note over L: retry after 4 s
    L->>DB: process
    DB--xL: error
    L-)DLT: original message + exception in headers
    Note over L: moves on to the next message
```

- Temporary problems usually fix themselves within the retries.
- A message that still fails is **parked, not lost**: it can be inspected in Kafka UI and replayed.
- A message that is not valid JSON goes **straight** to the DLT, because retrying cannot fix it.
- Idempotent handlers make retries safe: re-running a reserve returns the existing reservation.

---

## 9. Known gap: dual write

`MedicineRequestService.createRequest` saves the request **and** sends the Kafka event inside the same method. These are two different systems, and they cannot be committed together.

```mermaid
sequenceDiagram
    autonumber
    participant RS as Request Service
    participant RDB as request_db
    participant K as Kafka
    participant SS as Inventory Service

    RS->>RDB: INSERT request (transaction still open)
    RS-)K: created (sent before COMMIT)
    alt Problem 1: commit fails
        RDB--xRS: COMMIT fails → request rolled back
        K-)SS: created
        SS->>SS: reserves stock for a request that does not exist ⚠
    else Problem 2: Kafka is down
        RS--xK: send fails
        RDB-->>RS: COMMIT ok
        Note over RS: request stays CREATED forever ⚠
    else Problem 3: result is faster than the commit
        K-)SS: created
        SS-)RS: reservation-result
        RS->>RDB: find request → not committed yet → ignored ⚠
        RDB-->>RS: COMMIT
        Note over RS: request stays CREATED forever
    end
```

**Planned fix: transactional outbox.** The request and an `outbox` row are written in the **same** database transaction; a separate relay reads the outbox and publishes to Kafka. Either both happen or neither does, and the event is never visible before the request exists.

The Inventory Service does not have problem 3: it commits the reservation first, then publishes the result. If that publish fails, the listener is retried and the idempotent reserve returns the same reservation, so the result is sent again.
