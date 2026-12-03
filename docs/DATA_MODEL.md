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
        decimal total_amount
        varchar reservation_number "set by reservation-result event"
        varchar status_reason "why stock was rejected"
        timestamp created_at
        timestamp updated_at
    }
    MEDICINE_REQUEST_ITEMS {
        uuid id PK
        uuid request_id FK
        varchar medicine_code
        varchar medicine_name
        int quantity
        decimal unit_price
    }
```

### `inventory_db` (Inventory Service)

```mermaid
erDiagram
    PHARMACIES ||--o{ MEDICINE_STOCK : stocks
    PHARMACIES ||--o{ STOCK_RESERVATIONS : holds
    STOCK_RESERVATIONS ||--|{ RESERVATION_ITEMS : contains

    PHARMACIES {
        uuid id PK
        varchar code UK
        varchar name
        varchar location
        boolean active
    }
    MEDICINE_STOCK {
        uuid id PK
        uuid pharmacy_id FK
        varchar medicine_code "unique with pharmacy_id"
        varchar medicine_name
        int on_hand_quantity
        int reserved_quantity
        decimal unit_price "nullable"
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
    }
```

### Links between services

These are not enforced by any database.

| From (`request_db`) | To (`inventory_db`) | Kept in step by |
|---|---|---|
| `medicine_requests.id` | `stock_reservations.request_id` (0..1) | `aegis.medicine-request.created` event. `request_id` is unique, so a redelivered event can't create a second reservation. |
| `medicine_requests.reservation_number` | `stock_reservations.reservation_number` | `aegis.stock.reservation-result` event |
| `medicine_requests.pharmacy_code` | `pharmacies.code` | Code sent in the event |
| `medicine_request_items.medicine_code` | `medicine_stock.medicine_code` (within the pharmacy) | Code sent in the event |

Available stock is `on_hand_quantity − reserved_quantity`.

## Planned v1 schema (Inventory Service)

From [TARGET_ARCHITECTURE.md](TARGET_ARCHITECTURE.md), section 6. `PHARMACY_PRODUCT` replaces `MEDICINE_STOCK`, and the Request Service schema stays the same.

```mermaid
erDiagram
    CATEGORY ||--o{ MEDICINE : groups
    MEDICINE ||--o{ PHARMACY_PRODUCT : "listed as"
    PHARMACY ||--o{ PHARMACY_PRODUCT : sells
    PHARMACY ||--o{ RESERVATION : holds
    RESERVATION ||--|{ RESERVATION_ITEM : contains

    CATEGORY {
        varchar slug PK
        varchar name
    }
    MEDICINE {
        varchar code PK
        varchar category_slug FK
        varchar name
        varchar generic_name
        varchar strength
        enum form
        decimal max_retail_price "nullable"
        boolean prescription_required
        boolean active
    }
    PHARMACY {
        varchar code PK
        varchar name
        varchar address
        varchar city
        boolean active
    }
    PHARMACY_PRODUCT {
        varchar pharmacy_code FK
        varchar medicine_code FK
        decimal price "must be <= MRP"
        int on_hand
        int reserved
        boolean listed
    }
    RESERVATION {
        uuid id PK
        uuid request_id UK
        varchar pharmacy_code FK
        enum status "RESERVED, REJECTED, COLLECTED, RELEASED, EXPIRED"
        timestamp expires_at "reserved + 24h"
    }
    RESERVATION_ITEM {
        uuid id PK
        uuid reservation_id FK
        varchar medicine_code
        int quantity
        decimal unit_price "price snapshot"
    }
```

`(pharmacy_code, medicine_code)` is unique in `PHARMACY_PRODUCT`.
