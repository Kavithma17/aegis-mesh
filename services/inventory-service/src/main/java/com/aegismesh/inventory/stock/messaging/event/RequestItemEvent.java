package com.aegismesh.inventory.stock.messaging.event;

import java.math.BigDecimal;

/*
 * expectedUnitPrice is the price the patient was shown, or null.
 * It is only checked, never used as the price.
 */
public record RequestItemEvent(
        String medicineCode,
        Integer quantity,
        BigDecimal expectedUnitPrice
) {
}
