# Target Architecture (v1)

This is the design Aegis-Mesh is moving towards. For how the system works **today**, see [ARCHITECTURE.md](ARCHITECTURE.md).

- [1. What changes and why](#1-what-changes-and-why)
- [2. Scope of v1](#2-scope-of-v1)
- [3. Roles](#3-roles)
- [4. System overview](#4-system-overview)
- [5. Multi-tenancy: one service, data separated by pharmacy](#5-multi-tenancy-one-service-data-separated-by-pharmacy)
- [6. Domain model](#6-domain-model)
- [7. Pricing rules](#7-pricing-rules)
- [8. Reservation lifecycle](#8-reservation-lifecycle)
- [9. API overview](#9-api-overview)
- [10. Flows](#10-flows)
- [11. Kafka events](#11-kafka-events)
- [12. Security](#12-security)
- [13. Decisions](#13-decisions)
- [14. Build order](#14-build-order)
- [15. Future (after v1)](#15-future-after-v1)

---

## 1. What changes and why

| Today | Problem | v1 |
|---|---|---|
| The patient sends the `unitPrice` in the request | Anyone can send Rs. 0.01 | The price comes from the server; the patient sends only medicine code and quantity |
| Anyone can create stock with any medicine name | The same medicine appears as "Panadol", "panadol 500", "Paracetamol"; pharmacies cannot be compared | A **master catalogue** of medicines, owned by the super admin |
| No users or roles | Any client can change any pharmacy's stock | **Super admin**, **pharmacy admin** and **patient** roles |
| No categories, search by exact code only | Patients cannot browse | Browse a pharmacy **by category**, or search across pharmacies |
| Reserved stock is held until the patient cancels | Stock can be held forever | A reservation is held for **24 hours**, then released automatically |

---

## 2. Scope of v1

| In v1 | Not in v1 |
|---|---|
| Master catalogue with categories and MRP | Online payment (see [Future](#15-future-after-v1)) |
| Per-pharmacy price and stock | Prescription upload and approval |
| Browse by pharmacy and category, search across pharmacies, filter by city | Map and distance sorting |
| Reserve, 24-hour hold, pharmacist marks "Collected" | Notifications (email or SMS) |
| Login with three roles (Keycloak) | |

**Payment:** the patient pays at the pharmacy counter when collecting.
**Prescription medicines:** can be reserved; they are labelled *"Prescription required, bring it when you collect"*, and the pharmacist checks it at the counter.

---

## 3. Roles

| Action | Super admin | Pharmacy admin | Patient |
|---|:-:|:-:|:-:|
| Create, activate, deactivate pharmacies | ✅ | – | – |
| Create pharmacy admin accounts | ✅ | – | – |
| Manage categories and the master catalogue, set MRP | ✅ | – | – |
| List a catalogue medicine, set its price and stock | ✅ any | ✅ own pharmacy | – |
| See reservations, mark them collected | ✅ any | ✅ own pharmacy | – |
| Browse, search | ✅ | ✅ | ✅ |
| Reserve, view and cancel **own** requests | – | – | ✅ |

---

## 4. System overview

```mermaid
flowchart LR
    patient([Patient])
    padmin([Pharmacy admin])
    sadmin([Super admin])

    store[Storefront UI]
    admin[Admin Portal UI]
    kc[Keycloak<br/>login · roles · pharmacy claim]

    subgraph inv [Inventory Service]
        direction TB
        cat[catalogue module<br/>categories · medicines · MRP]
        stk[stock module<br/>pharmacies · price · stock · reservations]
        cat --> stk
    end
    idb[(inventory_db)]

    subgraph req [Request Service]
        rq[patient requests<br/>status]
    end
    rdb[(request_db)]

    kafka{{Kafka}}

    patient --> store
    padmin --> admin
    sadmin --> admin
    store -. login .-> kc
    admin -. login .-> kc
    store --> inv
    store --> req
    admin --> inv
    inv --- idb
    req --- rdb
    req <--> kafka
    inv <--> kafka
```

| Part | What it does | Status |
|---|---|---|
| **Inventory Service** | Catalogue, pharmacies, prices, stock, reservations. Renamed from *Stock Service* | Extend existing |
| **Request Service** | The patient's request and its status | Extend existing |
| **Keycloak** | Login, users, roles, tokens. Off the shelf, configured not coded | New |
| **Storefront UI** | Patient app | Extend existing |
| **Admin Portal UI** | Super admin and pharmacy admin app | Extend `admin-dashboard-ui` |

### Inside the Inventory Service

```text
com.aegismesh.inventory/
├── catalogue/     categories, medicines, MRP          (written by super admin, read by everyone)
└── stock/         pharmacies, pharmacy products,       (written per pharmacy)
                   reservations
```

Each module has the same inside:

```text
<module>/
├── api/           REST controllers, and api/dto/ for request and response bodies
├── domain/        JPA entities and enums
├── repository/    Spring Data repositories
├── service/       business logic, one class per responsibility
└── messaging/     Kafka listeners, publisher, and messaging/event/ for event records
```

The two modules have separate packages, entities and controllers. `stock` may **read** `catalogue` (to check a medicine exists and its MRP); `catalogue` never depends on `stock`. This keeps the code split cleanly, so the catalogue could later become its own service without rewriting it.

The module is called `stock` rather than `inventory`, so the package is `com.aegismesh.inventory.stock` and not `com.aegismesh.inventory.inventory`.

---

## 5. Multi-tenancy: one service, data separated by pharmacy

Every pharmacy is a **tenant**. Tenants are separated **inside the data**, not by running a service per pharmacy.

```text
pharmacy_product
┌──────────┬──────────┬────────┬───────┐
│ pharmacy │ medicine │ price  │ stock │
├──────────┼──────────┼────────┼───────┤
│ PH001    │ PCM500   │  5.50  │  12   │ ◄─ only PH001's admins can see or change
│ PH001    │ AMX250   │ 18.00  │  40   │
│ PH002    │ PCM500   │  6.00  │   2   │ ◄─ only PH002's admins can see or change
└──────────┴──────────┴────────┴───────┘
```

Why not a service (or database) per pharmacy:

- Adding a pharmacy would mean deploying a new service.
- Searching "Panadol" would have to call every pharmacy's service.
- A bug fix would have to be deployed once per pharmacy.

This is how multi-tenant platforms such as food-delivery and e-commerce marketplaces work: thousands of shops, one set of services, every row tagged with its shop.

**Microservices are split by business capability** (catalogue and inventory, patient requests). **Tenants are separated by data** (`pharmacy` column + the pharmacy in the login token).

---

## 6. Domain model

```mermaid
erDiagram
    CATEGORY ||--o{ MEDICINE : groups
    MEDICINE ||--o{ PHARMACY_PRODUCT : "listed as"
    PHARMACY ||--o{ PHARMACY_PRODUCT : sells
    PHARMACY ||--o{ RESERVATION : holds
    RESERVATION ||--|{ RESERVATION_ITEM : contains

    CATEGORY {
        string slug PK "pain-relief"
        string name "Pain relief"
    }
    MEDICINE {
        string code PK "PCM500"
        string name "Panadol 500mg"
        string genericName "Paracetamol"
        string strength "500mg"
        string form "TABLET"
        decimal maxRetailPrice "nullable"
        boolean prescriptionRequired
        boolean active
    }
    PHARMACY {
        string code PK "PH001"
        string name
        string address
        string city "Colombo"
        boolean active
    }
    PHARMACY_PRODUCT {
        string pharmacyCode FK
        string medicineCode FK
        decimal price
        int onHand
        int reserved
        boolean listed
    }
    RESERVATION {
        uuid requestId UK
        string status
        timestamp expiresAt "reserved + 24h"
    }
    RESERVATION_ITEM {
        string medicineCode
        int quantity
        decimal unitPrice "price snapshot"
    }
```

- **Medicine**: *what* a medicine is. One row for the whole system (the "dictionary").
- **PharmacyProduct**: *one pharmacy's shelf*: its price and stock. Replaces today's `MedicineStock`.
- `available = onHand − reserved`, unchanged from today.

---

## 7. Pricing rules

1. A pharmacy admin sets the price of each product in their pharmacy.
2. If the medicine has an MRP, the price must be **≤ MRP**, otherwise `400`. *(In Sri Lanka the NMRA publishes maximum retail prices for many essential medicines.)*
3. A product without a price cannot be listed, so patients never see an unpriced product.
4. The price is **copied into the reservation** when stock is reserved; later price changes do not affect it. The patient pays that price at the counter.
5. If the super admin **lowers** an MRP below a pharmacy's price, that price is lowered to the new MRP in the same transaction.

---

## 8. Reservation lifecycle

```mermaid
stateDiagram-v2
    [*] --> RESERVED: stock available
    [*] --> REJECTED: not enough stock
    RESERVED --> COLLECTED: pharmacist marks collected<br/>(onHand − qty, reserved − qty)
    RESERVED --> RELEASED: patient cancels<br/>(reserved − qty)
    RESERVED --> EXPIRED: 24 h passed<br/>(reserved − qty)
    COLLECTED --> [*]
    RELEASED --> [*]
    EXPIRED --> [*]
    REJECTED --> [*]
```

- **Collected**: the medicine physically left the shelf, so both `onHand` and `reserved` go down.
- **Released / Expired**: the medicine stays on the shelf, so only `reserved` goes down.

The patient's request in the Request Service follows the same outcome:

```text
CREATED ─► STOCK_RESERVED ─► COLLECTED
   │             ├─────────► EXPIRED
   │             └─────────► CANCELLED
   └─► STOCK_REJECTED
```

---

## 9. API overview

**Public and patient**

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/inventory/pharmacies?city=Colombo` | Active pharmacies, optionally in one city |
| GET | `/api/inventory/categories` | Categories |
| GET | `/api/inventory/pharmacies/{code}/products?category=pain-relief` | One pharmacy's listed products |
| GET | `/api/inventory/search?q=panadol&city=Colombo` | Compare a medicine across pharmacies |
| POST | `/api/requests` | Reserve `{pharmacyCode, items: [{medicineCode, quantity}]}`, **no price** |
| GET | `/api/requests/mine` | The patient's own requests |
| PATCH | `/api/requests/{id}/cancel` | Cancel own request |

**Pharmacy admin** (only the pharmacy in their token)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/inventory/admin/pharmacies/{code}/products` | All products, including unlisted |
| PUT | `/api/inventory/admin/pharmacies/{code}/products/{medicineCode}` | List a medicine; set price, stock, listed |
| GET | `/api/inventory/admin/pharmacies/{code}/reservations?status=RESERVED` | Reservations to prepare |
| POST | `/api/inventory/admin/reservations/{number}/collect` | Mark collected |

**Super admin**

| Method | Path | Purpose |
|---|---|---|
| POST, PATCH | `/api/inventory/admin/pharmacies` | Create, activate, deactivate pharmacies |
| POST, PUT | `/api/inventory/admin/categories` | Manage categories |
| POST, PUT | `/api/inventory/admin/medicines` | Manage the catalogue and MRP |
| – | Keycloak admin | Create a pharmacy admin with attribute `pharmacy` |

---

## 10. Flows

### 10.1 Super admin onboards a pharmacy

```mermaid
sequenceDiagram
    autonumber
    actor SA as Super admin
    participant AP as Admin Portal
    participant IS as Inventory Service
    participant KC as Keycloak

    SA->>AP: New pharmacy "City Pharmacy", Colombo
    AP->>IS: POST /admin/pharmacies {PH001, ...}
    IS-->>AP: 201 Created
    SA->>AP: Add admin for PH001
    AP->>KC: create user, role PHARMACY_ADMIN, attribute pharmacy=PH001
    KC-->>AP: created, invite email sent
```

### 10.2 Super admin adds a medicine to the catalogue

```mermaid
sequenceDiagram
    autonumber
    actor SA as Super admin
    participant AP as Admin Portal
    participant IS as Inventory Service (catalogue)

    SA->>AP: Panadol 500mg · Paracetamol · TABLET · Pain relief · MRP 6.00
    AP->>IS: POST /admin/medicines
    IS->>IS: code unique? category exists?
    IS-->>AP: 201 Created
    Note over IS: No pharmacy sells it yet;<br/>pharmacy admins can now list it.
```

### 10.3 Pharmacy admin lists a medicine and sets the price

```mermaid
sequenceDiagram
    autonumber
    actor PA as Pharmacy admin (PH001)
    participant AP as Admin Portal
    participant IS as Inventory Service

    PA->>AP: List PCM500 at Rs. 5.50, 100 in stock
    AP->>IS: PUT /admin/pharmacies/PH001/products/PCM500 + token
    alt token pharmacy ≠ PH001
        IS-->>AP: 403 Forbidden
    else medicine not in catalogue or inactive
        IS-->>AP: 404 Not Found
    else price > MRP
        IS-->>AP: 400 "Price exceeds MRP 6.00"
    else onHand < reserved
        IS-->>AP: 409 Conflict
    else valid
        IS->>IS: upsert product (5.50, onHand 100, listed)
        IS-->>AP: 200 OK
    end
```

### 10.4 Patient browses a pharmacy by category

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant UI as Storefront
    participant IS as Inventory Service

    P->>UI: City: Colombo
    UI->>IS: GET /pharmacies?city=Colombo
    P->>UI: Open City Pharmacy → Pain relief
    UI->>IS: GET /pharmacies/PH001/products?category=pain-relief
    IS-->>UI: [Panadol 500mg · Rs. 5.50 · 12 left, ...]
    Note over IS: Only listed products of active medicines<br/>in active pharmacies
```

### 10.5 Patient compares pharmacies

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant UI as Storefront
    participant IS as Inventory Service

    P->>UI: search "panadol"
    UI->>IS: GET /search?q=panadol&city=Colombo
    IS->>IS: match name, generic name or code;<br/>join listed products in active pharmacies
    IS-->>UI: City Pharmacy Rs. 5.50 (12) · Lanka Health Rs. 6.00 (2)
```

### 10.6 Patient reserves; the price comes from the server

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant K as Kafka
    participant IS as Inventory Service

    P->>RS: POST /api/requests {PH001, [PCM500 × 2]} + token
    RS->>RS: patientId from token, status CREATED
    RS-)K: medicine-request.created
    RS-->>P: 201 {status: CREATED}

    K-)IS: created
    IS->>IS: lock row, check available, reserve 2,<br/>copy price 5.50, expiresAt = now + 24 h
    IS-)K: reservation-result {RESERVED, items with prices, total 11.00, expiresAt}

    K-)RS: reservation-result
    RS->>RS: STOCK_RESERVED, total 11.00
    P->>RS: GET /api/requests/mine
    RS-->>P: "Reserved · pay Rs. 11.00 at the counter · collect before 10:30 tomorrow"
```

### 10.7 Pharmacist marks a reservation collected

```mermaid
sequenceDiagram
    autonumber
    actor PA as Pharmacy admin (PH001)
    participant IS as Inventory Service
    participant K as Kafka
    participant RS as Request Service

    PA->>IS: POST /admin/reservations/RES-7BF1/collect + token
    IS->>IS: reservation belongs to PH001? status RESERVED?
    IS->>IS: onHand −2, reserved −2, status COLLECTED
    IS-)K: reservation-closed {COLLECTED}
    K-)RS: reservation-closed
    RS->>RS: status COLLECTED
```

### 10.8 Reservation expires after 24 hours

```mermaid
sequenceDiagram
    autonumber
    participant J as Expiry job (every minute)
    participant IS as Inventory Service
    participant K as Kafka
    participant RS as Request Service

    J->>IS: find RESERVED where expiresAt < now
    loop each expired reservation
        IS->>IS: lock rows, reserved −qty, status EXPIRED
        IS-)K: reservation-closed {EXPIRED}
    end
    K-)RS: reservation-closed
    RS->>RS: status EXPIRED
```

Race with the pharmacist: if "collect" and the expiry job hit the same reservation at the same moment, both lock the reservation row first and re-check its status, so only one of them wins.

---

## 11. Kafka events

| Topic | Producer | Consumer | Change in v1 |
|---|---|---|---|
| `aegis.medicine-request.created` | Request | Inventory | None (items already carry code and quantity only) |
| `aegis.medicine-request.cancelled` | Request | Inventory | None |
| `aegis.stock.reservation-result` | Inventory | Request | **Adds** priced items, `totalAmount`, `expiresAt` |
| `aegis.stock.reservation-closed` | Inventory | Request | **New**: `COLLECTED` or `EXPIRED` |

Topic names keep the `stock` prefix to avoid a migration; only the service is renamed.

```json
{
  "requestId": "…",
  "reservationNumber": "RES-7BF15444",
  "status": "RESERVED",
  "items": [
    { "medicineCode": "PCM500", "medicineName": "Panadol 500mg", "quantity": 2, "unitPrice": 5.50 }
  ],
  "totalAmount": 11.00,
  "expiresAt": "2026-11-21T10:30:00Z"
}
```

Fields are only added, never removed, so an older consumer can still read new events.

---

## 12. Security

**Rule: who you are and which pharmacy you manage come from the login token, never from the request body.**

```mermaid
sequenceDiagram
    autonumber
    actor A as Pharmacy admin of PH001
    participant IS as Inventory Service

    A->>IS: PUT /admin/pharmacies/PH002/products/PCM500 {price: 1.00}
    IS->>IS: verify token signature (Keycloak public key)
    IS->>IS: role PHARMACY_ADMIN, pharmacy claim PH001
    IS-->>A: 403 Forbidden (PH002 ≠ PH001)
```

- Keycloak is the only place that stores passwords. Services only verify tokens.
- A **super admin** may act on any pharmacy.
- A **patient's** id is the token's subject; `/api/requests/mine` filters by it, and someone else's request returns `404`.
- The pharmacy check lives in one Spring Security guard, not repeated in every endpoint.

---

## 13. Decisions

| # | Decision | Alternatives | Why |
|---|---|---|---|
| 1 | One master catalogue owned by the super admin | Each pharmacy creates its own medicines | Pharmacies can be compared; no duplicate spellings |
| 2 | Price per pharmacy, capped by an optional MRP | One national price; free pricing | Matches reality and NMRA price control |
| 3 | Catalogue and inventory as **two modules in one service** | A separate Catalogue Service | Reserving needs price and stock in one transaction; no event sync or eventual consistency. Clean module boundary keeps a later split possible |
| 4 | Tenants separated **in the data**, not one service per pharmacy | Service or database per pharmacy | Adding a pharmacy is a row, not a deployment; search is one query |
| 5 | Price copied into the reservation | Read the price at pickup | The patient pays what they saw |
| 6 | 24-hour hold with automatic expiry | Hold until cancelled | Stock cannot be held forever |
| 7 | Keycloak for identity | A hand-written auth service | Proven login, password reset and user admin; less security risk |
| 8 | Pharmacy taken from the token claim | From the request body | Body values can be forged; tokens are signed |
| 9 | Pay at the counter in v1 | Online payment | Keeps v1 focused; payment is planned as its own service |

---

## 14. Build order

Each step leaves the system working.

1. **Catalogue**: rename to Inventory Service; categories, medicines, `PharmacyProduct` with price and MRP; seed data.
2. **Priced reservations**: no price from the patient; the result carries prices and total.
3. **Reservation lifecycle**: 24-hour expiry job, "collect", `reservation-closed` event.
4. **Storefront**: city filter, browse by category, search, reserve, "My requests".
5. **Admin Portal**: super admin and pharmacy admin screens, with a pharmacy picker instead of login.
6. **Keycloak**: login for all roles; tenant checks enforced; picker replaced by the token's pharmacy.
7. **Quality and delivery**: transactional outbox, Testcontainers and concurrency tests, CI, Docker images, deployment.

---

## 15. Future (after v1)

### Online payment: Payment Service (v2)

Payment is a good reason for a **separate service**: it owns its own data (transactions, refunds), talks to an external gateway, and holds secret keys.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant RS as Request Service
    participant PG as PayHere (sandbox)
    participant PS as Payment Service
    participant K as Kafka
    participant IS as Inventory Service

    Note over RS,IS: Stock is RESERVED with a short hold (15 min)
    P->>PG: pay on the PayHere checkout page
    PG->>PS: server-to-server notification
    PS->>PS: verify signature and amount, store once (idempotent)
    PS-)K: payment.completed
    K-)RS: status PAID
    K-)IS: extend hold to 24 h for pickup
    Note over PS: Not paid in 15 min → hold expires, stock released.<br/>Cancelled after paying → refund + release.
```

- PayHere is a Sri Lankan gateway with a sandbox for test payments.
- The browser redirect is never trusted; only the verified server notification marks a payment as paid.
- A fake gateway behind the same interface is used for local development and tests.

### Other ideas

- **Notification Service**: email or SMS on reserved, expiring soon, collected. Subscribes to existing events without changing other services.
- **Prescription upload** for prescription-only medicines, approved by the pharmacist.
- **Map and distance** sorting.
- **PostgreSQL row-level security** as a second guard for tenant isolation.
- **AI Advisor**: suggest same-ingredient medicines or nearby pharmacies when out of stock.
