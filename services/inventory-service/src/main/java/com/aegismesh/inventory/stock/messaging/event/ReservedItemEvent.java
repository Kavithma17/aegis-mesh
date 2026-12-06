package com.aegismesh.inventory.stock.messaging.event;

import java.math.BigDecimal;

// One reserved item with the price copied when stock was reserved.
public record ReservedItemEvent(
        String medicineCode,
        String medicineName,
        Integer quantity,
        BigDecimal unitPrice
) {
}
