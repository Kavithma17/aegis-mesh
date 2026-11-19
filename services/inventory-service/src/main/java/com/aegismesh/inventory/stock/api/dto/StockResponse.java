package com.aegismesh.inventory.stock.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record StockResponse(

        UUID id,

        String pharmacyCode,

        String pharmacyName,

        String pharmacyLocation,

        String medicineCode,

        String medicineName,

        Integer onHandQuantity,

        Integer reservedQuantity,

        Integer availableQuantity,

        // Null when the pharmacy has not set a price yet.
        BigDecimal unitPrice

) {
}
