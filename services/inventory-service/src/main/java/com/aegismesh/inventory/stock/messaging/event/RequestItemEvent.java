package com.aegismesh.inventory.stock.messaging.event;

public record RequestItemEvent(
        String medicineCode,
        Integer quantity
) {
}
