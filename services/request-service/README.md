# AegisMesh Medicine Request Service

The service where patients request medicines for pickup at a pharmacy.

## Responsibilities

- Create medicine requests
- Retrieve one request (by ID or request number)
- Retrieve all requests
- Cancel a request
- Persist requests in PostgreSQL (`request_db`)
- Publish a `MedicineRequestCreatedEvent` to Kafka when a request is created
- Apply the Inventory Service's reservation result, including the reserved prices and total

## Endpoints

### Create request

`POST /api/requests`

```json
{
  "patientId": "PAT-001",
  "pharmacyCode": "PH001",
  "items": [
    {
      "medicineCode": "PCM500",
      "quantity": 2,
      "expectedUnitPrice": 6.00
    }
  ]
}
```

The patient sends **only the medicine code and quantity**. The name and price come from the Inventory Service, so nobody can set their own price.

`expectedUnitPrice` is optional: the price the storefront showed the patient. It is only checked, never used as the price. If the pharmacy's price changed in the meantime, the request becomes `STOCK_REJECTED` with a reason such as `Price of PCM500 changed from 6.00 to 6.50`, and the storefront can ask the patient to confirm the new price.

The response contains a generated request number such as `MED-1A2B3C4D` and the status `CREATED`. `medicineName`, `unitPrice`, `lineTotal` and `totalAmount` are `null` until the reservation result arrives.

Once the stock is reserved, the request shows the price the Inventory Service reserved at:

```json
{
  "requestNumber": "MED-1A2B3C4D",
  "status": "STOCK_RESERVED",
  "totalAmount": 12.00,
  "items": [
    { "medicineCode": "PCM500", "medicineName": "Panadol 500mg", "quantity": 2, "unitPrice": 6.00, "lineTotal": 12.00 }
  ]
}
```

That price is fixed: a later price change at the pharmacy does not affect the request.

### Get one request

`GET /api/requests/{id}`

### Get a request by number

`GET /api/requests/number/{requestNumber}`

### Get all requests

`GET /api/requests`

### Cancel a request

`PATCH /api/requests/{id}/cancel`

Cancelling a request publishes `aegis.medicine-request.cancelled`, and the Inventory Service releases any stock it reserved. Cancelling twice is safe.

## Request Status

```text
CREATED
STOCK_PENDING
STOCK_RESERVED
STOCK_REJECTED
CANCELLED
```

## Events

| Topic | Direction | Content |
|---|---|---|
| `aegis.medicine-request.created` | published | request ID, number, patient, pharmacy, items (`medicineCode`, `quantity`, `expectedUnitPrice`) |
| `aegis.medicine-request.cancelled` | published | request ID and number; the Inventory Service releases the stock |
| `aegis.stock.reservation-result` | consumed | `RESERVED` or `REJECTED`, reason, reserved items (`medicineCode`, `medicineName`, `quantity`, `unitPrice`) and `totalAmount` |

The message key is the request ID, so all events for one request stay in order.

## Upgrading an existing database

Since prices come from the Inventory Service, `total_amount`, `medicine_name` and `unit_price` are empty until a request is reserved. Hibernate's `ddl-auto: update` adds columns but never removes a `NOT NULL` constraint, so a `request_db` created before this change needs:

```sql
ALTER TABLE medicine_requests      ALTER COLUMN total_amount  DROP NOT NULL;
ALTER TABLE medicine_request_items ALTER COLUMN medicine_name DROP NOT NULL;
ALTER TABLE medicine_request_items ALTER COLUMN unit_price    DROP NOT NULL;
```

```bash
docker exec -it aegismesh-postgres psql -U aegismesh -d request_db
```

A fresh database needs nothing.

## Run locally

Start PostgreSQL and Kafka from the AegisMesh root Docker Compose file, then run:

```bash
mvn spring-boot:run
```

The service starts at:

`http://localhost:8080`

Health endpoint:

`GET /actuator/health`
