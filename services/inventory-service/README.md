# Aegis-Mesh Inventory Service

The **Inventory Service** manages the medicine catalogue, pharmacies, their products (price and stock), and stock reservations inside the Aegis-Mesh platform.

Its main responsibility is to answer:

> **Does this pharmacy have enough of the requested medicines, and can we safely hold them for the patient?**

The service owns its own PostgreSQL database and does not directly access data owned by other microservices.

---

## Responsibilities

The Inventory Service currently handles:

- The master medicine catalogue: categories, medicines and their MRP
- Pharmacy management
- Pharmacy products: which catalogue medicines a pharmacy sells, at what price, and how many it has
- Pricing rules (price never above MRP, no listing without a price)
- Browsing a pharmacy by category, and searching across pharmacies
- Stock reservations, with the price copied into the reservation
- Reservation rejection when stock is unavailable or the price changed
- Reservation release
- Concurrency-safe stock reservation
- Reacting to Kafka request events and publishing the reservation result

The service does **not** handle creating medicine requests, notifications, or AI suggestions.

Those responsibilities belong to other Aegis-Mesh services.

---

## Architecture

```text
                  Inventory Service
                     :8081
                       │
                       ▼
                  PostgreSQL
                   inventory_db
                     :5434
```

The service has two modules. `stock` may read `catalogue`; `catalogue` never depends on `stock`.

```text
com.aegismesh.inventory
│
├── catalogue/     Category, Medicine (+ MRP)          written by the super admin
└── stock/         Pharmacy, PharmacyProduct,          written per pharmacy
                   StockReservation, ReservationItem
```

The tables and their relationships are drawn in [docs/DATA_MODEL.md](../../docs/DATA_MODEL.md).

---

## Pharmacy

A pharmacy represents a physical location where medicines are stocked.

Example:

```text
Code:     PH001
Name:     City Pharmacy
Location: Colombo
Active:   true
```

The same medicine can exist in multiple pharmacies.

```text
Medicine code: PCM500

PH001 → 10 units
PH002 → 4 units
PH003 → 7 units
```

This lets Aegis-Mesh show a patient other pharmacies when one pharmacy cannot satisfy a request.

---

## Catalogue

The catalogue says **what** a medicine is. There is one row per medicine for the whole system, owned by the super admin, so every pharmacy sells the same `PCM500` and pharmacies can be compared.

```text
Category:  pain-relief  (Pain relief)
Medicine:  PCM500 · Panadol 500mg · Paracetamol · 500mg · TABLET · MRP 6.00
```

- `maxRetailPrice` (MRP) is optional. When set, no pharmacy may charge more.
- Inactive medicines stay in the catalogue but are hidden from patients.

---

## Pharmacy Products

`PharmacyProduct` is **one pharmacy's shelf entry for one catalogue medicine**: its price and stock.

```text
Pharmacy:  PH001
Medicine:  PCM500

price             = 5.80
onHandQuantity    = 10
reservedQuantity  = 3
availableQuantity = 7
listed            = true
```

Pricing rules:

| Rule | Result if broken |
|---|---|
| Price must not exceed the medicine's MRP | `400` |
| A product needs a price to be listed | `400` |
| An inactive catalogue medicine cannot be listed | `409` |
| On-hand cannot drop below reserved | `409` |
| Lowering an MRP lowers any pharmacy price above it, in the same transaction | automatic |

Patients only see (and can reserve) products that are **listed, priced, and whose medicine is active**.

Available stock is calculated as:

```text
availableQuantity =
onHandQuantity - reservedQuantity
```

### Quantity Meaning

| Field | Meaning |
|---|---|
| `onHandQuantity` | Physical quantity on the pharmacy's shelves |
| `reservedQuantity` | Quantity temporarily held for active requests |
| `availableQuantity` | Quantity that can still be reserved |

`availableQuantity` is calculated rather than stored separately.

---

## Stock Reservations

When a patient requests medicines, the Inventory Service attempts to reserve the required stock.

```text
Patient requests

Paracetamol × 1
Amoxicillin × 2

      ↓

Inventory Service

      ↓

Check pharmacy stock

      ↓

Enough stock?

   ┌───────┴───────┐
   │               │
  YES              NO
   │               │
   ▼               ▼
RESERVED         REJECTED
```

A reservation contains:

```text
StockReservation
│
├── reservationNumber
├── requestId
├── pharmacy
├── status
├── rejectionReason
├── createdAt
├── updatedAt
│
└── items
    ├── medicineCode
    ├── quantity
    ├── medicineName   ┐ copied from the pharmacy product
    └── unitPrice      ┘ when stock is reserved
```

The price is **copied** at the moment of reserving. If the pharmacy changes its price later, the reservation keeps the old one, so the patient pays the price they saw.

### Price check

The request may carry `expectedUnitPrice`: the price the storefront showed the patient. It is **only checked, never used as the price**. If it differs from the current price, the reservation is rejected:

```text
Price of PCM500 changed from 5.00 to 5.70
```

The storefront can then show the new price and ask the patient to confirm again.

---

## Reservation Status

The current reservation states are:

```text
RESERVED
REJECTED
RELEASED
```

### `RESERVED`

The requested medicines were successfully reserved.

### `REJECTED`

The reservation could not be completed.

Example:

```text
Requested = 20
Available = 4
```

The reservation stores a failure reason, for example:

```text
Insufficient stock for medicine PCM500 at pharmacy PH001. Requested=20, Available=4
Medicine GLC80 is not available at pharmacy PH001
Price of PCM500 changed from 5.00 to 5.70
```

### `RELEASED`

Previously reserved stock was returned to the available stock pool.

---

## Reservation Example

Suppose the pharmacy contains:

```text
Paracetamol

onHand   = 10
reserved = 2
available = 8
```

A patient requests:

```text
Paracetamol × 3
```

The Inventory Service checks:

```text
requested = 3
available = 8

3 <= 8
```

The reservation succeeds.

After reservation:

```text
onHand   = 10
reserved = 5
available = 5
```

`onHandQuantity` remains unchanged because the medicines have not physically left the pharmacy yet.

They have only been reserved for the patient's request.

---

## Releasing a Reservation

Reserved stock can be released if the request cannot continue.

For example:

```text
Stock reserved
       ↓
Patient cancels or does not pick up
       ↓
Release reservation
       ↓
Stock becomes available again
```

Before release:

```text
onHand   = 10
reserved = 5
available = 5
```

After releasing three units:

```text
onHand   = 10
reserved = 2
available = 8
```

This operation will later be triggered automatically when a request is cancelled or a pickup hold expires.

---

## Concurrency Protection

Stock reservation must safely handle multiple requests arriving at the same time.

Imagine that only one pack of a medicine is available:

```text
Available packs = 1
```

Two requests arrive simultaneously.

Without concurrency protection:

```text
Request A reads available = 1
Request B reads available = 1

Request A reserves 1
Request B reserves 1
```

That would create two reservations when only one pack exists.

This problem is known as **overselling**.

The Inventory Service prevents this using a pessimistic database lock:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
```

Conceptually:

```text
Request A
   ↓
Lock stock row
   ↓
Check availability
   ↓
Reserve
   ↓
Commit
   ↓
Unlock

Request B
   ↓
Wait for lock
   ↓
Read updated availability
   ↓
Reserve or reject
```

This ensures two concurrent requests cannot reserve the same stock incorrectly.

---

## Lock Ordering

Reservation items are sorted by medicine code before database rows are locked.

Example:

```text
AMOX-250
PCM500
```

This helps transactions acquire locks in a consistent order and reduces the risk of database deadlocks.

Without consistent lock ordering:

```text
Transaction A

locks Paracetamol
waits for Amoxicillin


Transaction B

locks Amoxicillin
waits for Paracetamol
```

Both transactions could end up waiting for each other.

---

## Microservice Boundary

The Inventory Service does not import or persist the Request Service's `MedicineRequest` entity.

Instead, a reservation stores only the request identifier:

```java
private UUID requestId;
```

The relationship between the two services is therefore logical rather than a JPA relationship.

```text
Request Service
     │
     │ requestId
     ▼
Inventory Service
```

Each service owns its own data.

```text
Request Service
     ↓
request_db


Inventory Service
     ↓
inventory_db
```

This keeps the microservices independently deployable and prevents database-level coupling.

---

# API Endpoints

## Create Pharmacy

```http
POST /api/inventory/pharmacies
```

Example request:

```json
{
  "code": "PH001",
  "name": "City Pharmacy",
  "location": "Colombo 07"
}
```

---

## Get Pharmacies

```http
GET /api/inventory/pharmacies
```

---

## Catalogue (public)

```http
GET /api/inventory/categories
GET /api/inventory/catalogue/medicines?category=pain-relief
GET /api/inventory/catalogue/medicines/{code}
```

Only active medicines are returned.

---

## Catalogue (super admin)

```http
POST /api/inventory/admin/categories            {"slug": "pain-relief", "name": "Pain relief"}
PUT  /api/inventory/admin/categories/{slug}     {"name": "Pain relief"}
GET  /api/inventory/admin/medicines             (includes inactive)
POST /api/inventory/admin/medicines
PUT  /api/inventory/admin/medicines/{code}
```

Create a medicine:

```json
{
  "code": "PCM500",
  "name": "Panadol 500mg",
  "genericName": "Paracetamol",
  "strength": "500mg",
  "form": "TABLET",
  "categorySlug": "pain-relief",
  "maxRetailPrice": 6.00,
  "prescriptionRequired": false
}
```

`PUT` replaces every field and also takes `active`. Sending `maxRetailPrice: null` removes the MRP.

---

## Pharmacy Products (public)

```http
GET /api/inventory/pharmacies/{pharmacyCode}/products?category=pain-relief
GET /api/inventory/search?q=paracetamol
```

Search matches the brand name, generic name or code (at least 2 characters) across all active pharmacies, most available first.

---

## Pharmacy Products (pharmacy admin)

```http
GET /api/inventory/admin/pharmacies/{pharmacyCode}/products    (includes unlisted)
PUT /api/inventory/admin/pharmacies/{pharmacyCode}/products/{medicineCode}
```

List a catalogue medicine, or update its price and stock:

```json
{
  "price": 5.80,
  "onHandQuantity": 100,
  "listed": true
}
```

`price` is optional; when omitted the current price is kept.

> The admin endpoints are not secured yet. Keycloak (build step 6) will restrict them by role and pharmacy.

---

## Reservations

Reservations are not exposed over REST. They are created and released through Kafka events from the Request Service (see [Workflow](#workflow)).

---

# Local Configuration

The Inventory Service runs on:

```text
http://localhost:8081
```

PostgreSQL is exposed locally on:

```text
localhost:5434
```

Database:

```text
inventory_db
```

Example `application.properties`:

```properties
spring.application.name=inventory-service

server.port=8081

spring.datasource.url=jdbc:postgresql://localhost:5434/inventory_db
spring.datasource.username=aegismesh
spring.datasource.password=aegismesh

spring.jpa.hibernate.ddl-auto=update
spring.jpa.open-in-view=false

management.endpoints.web.exposure.include=health,info
management.endpoint.health.show-details=always

# Sample data for development (off in production)
aegis.catalogue.seed=true
aegis.stock.seed=true
```

With seeding on, an empty database gets 8 categories and 18 medicines, then every active pharmacy gets all of them as products. Seeding never touches a database that already has data. MRP values in the seed are samples, not official NMRA prices.

---

# Running the Service

Start the PostgreSQL databases from the Aegis-Mesh project root:

```bash
docker compose up -d
```

Check the running containers:

```bash
docker compose ps
```

Move into the Inventory Service:

```bash
cd services/inventory-service
```

Run the tests:

```bash
mvn clean test
```

Start the service:

```bash
mvn spring-boot:run
```

The application should start on:

```text
http://localhost:8081
```

---

## Health Check

```http
GET http://localhost:8081/actuator/health
```

Expected response:

```json
{
  "status": "UP"
}
```

---

# Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 | Application language |
| Spring Boot 4 | Application framework |
| Spring Web | REST API |
| Spring Data JPA | Persistence layer |
| Bean Validation | API request validation |
| PostgreSQL | Stock database |
| Docker Compose | Local infrastructure |
| Maven | Build and dependency management |
| Lombok | Boilerplate reduction |

---

# Workflow

Reservations are driven by Kafka events from the Request Service:

```text
Patient sees Panadol at Rs. 5.70 (GET /pharmacies/{code}/products or /search)
        ↓
Request Service           POST /api/requests {medicineCode, quantity, expectedUnitPrice}
        ↓  aegis.medicine-request.created
Inventory Service         lock products → check available, listed, price unchanged
        ↓                 copy name + price into the reservation
   ┌────┴────┐
   ▼         ▼
RESERVED   REJECTED (+ reason)
        ↓  aegis.stock.reservation-result  {items with unitPrice, totalAmount}
Request Service           saves the prices and total → STOCK_RESERVED / STOCK_REJECTED
```

Cancelling a request publishes `aegis.medicine-request.cancelled`, and the Inventory Service releases the reserved stock.

---

# Future Role in Aegis-Mesh

The planned workflow is:

```text
Request Service
      ↓
Kafka
      ↓
Inventory Service
      ↓
Stock reserved → pickup hold with an expiry time
Stock rejected → AI Advisor
```

When a request cannot be met:

```text
Stock Rejected
       ↓
AI Advisor
       ↓
Check other pharmacies (read only)
       ↓
Suggest medicines with the same active ingredient
       ↓
Pharmacist confirms
       ↓
Patient makes a new request
```

The Inventory Service remains the **source of truth for stock and reservations**.

The AI Advisor will never modify stock directly. It only suggests options, and every change still goes through the normal request and reservation flow.
