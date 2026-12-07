# Data Model

Each service owns its own database. There are **no foreign keys between services**: the Request Service and the Inventory Service stay in step through shared codes and Kafka events.

## Current schema

### `request_db` (Request Service)

```mermaid
erDiagram
    MEDICINE_REQUESTS ||--|{ MEDICINE_REQUEST_ITEMS : contains

    MEDICINE_REQUESTS {
        uuid id PK
        varchar request_number UK
        varchar patient_id
        varchar pharmacy_code "matches pharmacies.code"
        enum status "CREATED, STOCK_PENDING, STOCK_RESERVED, STOCK_REJECTED, CANCELLED"
        decimal total_amount "from reservation result"
        varchar reservation_number "set by reservation-result event"
        varchar status_reason "why stock was rejected"
        timestamp created_at
        timestamp updated_at
    }
    MEDICINE_REQUEST_ITEMS {
        uuid id PK
        uuid request_id FK
        varchar medicine_code
        int quantity
        varchar medicine_name "from reservation result"
        decimal unit_price "from reservation result"
    }
```

### `inventory_db` (Inventory Service)

```mermaid
erDiagram
    CATEGORIES ||--o{ MEDICINES : groups
    MEDICINES ||--o{ PHARMACY_PRODUCTS : "listed as"
    PHARMACIES ||--o{ PHARMACY_PRODUCTS : sells
    PHARMACIES ||--o{ STOCK_RESERVATIONS : holds
    STOCK_RESERVATIONS ||--|{ RESERVATION_ITEMS : contains

    CATEGORIES {
        uuid id PK
        varchar slug UK "pain-relief"
        varchar name
    }
    MEDICINES {
        uuid id PK
        varchar code UK "PCM500"
        uuid category_id FK
        varchar name
        varchar generic_name
        varchar strength
        enum form
        decimal max_retail_price "nullable"
        boolean prescription_required
        boolean active
    }
    PHARMACIES {
        uuid id PK
        varchar code UK
        varchar name
        varchar location
        boolean active
    }
    PHARMACY_PRODUCTS {
        uuid id PK
        uuid pharmacy_id FK "unique with medicine_id"
        uuid medicine_id FK
        decimal price "nullable, <= MRP"
        int on_hand_quantity
        int reserved_quantity
        boolean listed
        bigint version "optimistic lock"
    }
    STOCK_RESERVATIONS {
        uuid id PK
        varchar reservation_number UK
        uuid request_id UK "one reservation per request"
        uuid pharmacy_id FK
        enum status "RESERVED, REJECTED, RELEASED"
        varchar rejection_reason
        timestamp created_at
        timestamp updated_at
    }
    RESERVATION_ITEMS {
        uuid id PK
        uuid reservation_id FK
        varchar medicine_code
        int quantity
        varchar medicine_name "copied when reserved"
        decimal unit_price "price snapshot"
    }
```

### Links between services

These are not enforced by any database.

| From (`request_db`) | To (`inventory_db`) | Kept in step by |
|---|---|---|
| `medicine_requests.id` | `stock_reservations.request_id` (0..1) | `aegis.medicine-request.created` event. `request_id` is unique, so a redelivered event can't create a second reservation. |
| `medicine_requests.reservation_number` | `stock_reservations.reservation_number` | `aegis.stock.reservation-result` event |
| `medicine_requests.pharmacy_code` | `pharmacies.code` | Code sent in the event |
| `medicine_request_items.medicine_code` | `medicines.code` via `pharmacy_products` | Code sent in the event |
| `medicine_request_items.unit_price`, `medicine_name` | `reservation_items.unit_price`, `medicine_name` | Copied from the `reservation-result` event |

Available stock is `on_hand_quantity − reserved_quantity`. Patients send no prices: the Inventory Service copies each product's price into the reservation, and the Request Service copies it from the result event.

## Still planned for v1

From [TARGET_ARCHITECTURE.md](TARGET_ARCHITECTURE.md): the catalogue, pharmacy products and price snapshots above are built. Still to come:

- `stock_reservations.expires_at` and the statuses `COLLECTED` and `EXPIRED` (24-hour pickup hold)
- `pharmacies.location` split into `address` and `city` for the city filter
