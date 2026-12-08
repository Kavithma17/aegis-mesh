package com.aegismesh.inventory.stock.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

//Upsert  = Update if it exists OR Insert if it doesn't

public record UpsertStockRequest(

        @NotBlank(message = "Pharmacy code is required")
        String pharmacyCode,

        @NotBlank(message = "Medicine code is required")
        String medicineCode,

        @NotBlank(message = "Medicine name is required")
        String medicineName,

        @NotNull(message = "On-hand quantity is required")
        @PositiveOrZero(
                message = "On-hand quantity cannot be negative"
        )
        Integer onHandQuantity,

        // Optional: when omitted, the existing price is kept.
        @DecimalMin(
                value = "0.01",
                message = "Unit price must be greater than zero"
        )
        BigDecimal unitPrice

) {
}