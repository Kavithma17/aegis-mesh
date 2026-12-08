package com.aegismesh.request.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/*
 * The patient sends only what they want. The name and price
 * come from the Inventory Service.
 */
public record MedicineRequestItemDto(

        @NotBlank(message = "Medicine code is required")
        String medicineCode,

        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be greater than zero")
        Integer quantity,

        /*
         * Optional: the price the storefront showed. Only checked; if
         * the pharmacy's price changed, the request is rejected with
         * the new price instead of charging a price the patient did
         * not see.
         */
        @DecimalMin(value = "0.01", message = "Expected unit price must be greater than zero")
        BigDecimal expectedUnitPrice

) {
}
