package com.aegismesh.request.event;

import java.math.BigDecimal;

// One reserved item with the price the Inventory Service copied when reserving.
public record ReservedItemEvent(
        String medicineCode,
        String medicineName,
        Integer quantity,
        BigDecimal unitPrice
) {
}
