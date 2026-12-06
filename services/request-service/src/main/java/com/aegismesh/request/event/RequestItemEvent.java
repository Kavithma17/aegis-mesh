package com.aegismesh.request.event;

import java.math.BigDecimal;

/*
 * expectedUnitPrice is the price the patient was shown, or null.
 * The Inventory Service only checks it; it is never the price.
 */
public record RequestItemEvent(
        String medicineCode,
        Integer quantity,
        BigDecimal expectedUnitPrice
) {
}
