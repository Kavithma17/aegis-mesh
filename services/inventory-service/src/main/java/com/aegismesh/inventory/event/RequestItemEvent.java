package com.aegismesh.inventory.event;

public record RequestItemEvent(
        String medicineCode,
        Integer quantity
) {
}
