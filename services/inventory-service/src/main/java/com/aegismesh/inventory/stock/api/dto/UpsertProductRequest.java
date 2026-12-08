package com.aegismesh.inventory.stock.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/*
 * A pharmacy lists a catalogue medicine, or updates it.
 * The pharmacy and medicine codes are in the URL.
 */
public record UpsertProductRequest(

        // Optional: when omitted, the current price is kept. Must be <= MRP.
        @DecimalMin(value = "0.01", message = "Price must be greater than zero")
        BigDecimal price,

        @NotNull(message = "On-hand quantity is required")
        @PositiveOrZero(message = "On-hand quantity cannot be negative")
        Integer onHandQuantity,

        // Shown to patients. A product needs a price to be listed.
        @NotNull(message = "listed is required")
        Boolean listed

) {
}
