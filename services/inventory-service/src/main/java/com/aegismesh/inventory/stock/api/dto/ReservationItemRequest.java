package com.aegismesh.inventory.stock.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record ReservationItemRequest(

        @NotBlank(message = "Medicine code is required")
        String medicineCode,

        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be greater than zero")
        Integer quantity,

        /*
         * Optional: the price the patient was shown. Not used as the
         * price; if it differs from the current price the reservation
         * is rejected, so the patient never pays a price they did not see.
         */
        @DecimalMin(value = "0.01", message = "Expected unit price must be greater than zero")
        BigDecimal expectedUnitPrice

) {
}
