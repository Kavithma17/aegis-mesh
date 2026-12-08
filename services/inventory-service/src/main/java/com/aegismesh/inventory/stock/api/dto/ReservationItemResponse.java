package com.aegismesh.inventory.stock.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

// medicineName, unitPrice and lineTotal are null on rejected reservations.
public record ReservationItemResponse(
        UUID id,
        String medicineCode,
        String medicineName,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
