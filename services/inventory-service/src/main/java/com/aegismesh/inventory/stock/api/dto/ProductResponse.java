package com.aegismesh.inventory.stock.api.dto;

import com.aegismesh.inventory.catalogue.domain.MedicineForm;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        String pharmacyCode,
        String pharmacyName,
        String pharmacyLocation,
        String medicineCode,
        String medicineName,
        String genericName,
        String strength,
        MedicineForm form,
        String categorySlug,
        boolean prescriptionRequired,
        BigDecimal price,           // null until the pharmacy sets one
        BigDecimal maxRetailPrice,  // null when the medicine has no MRP
        int onHandQuantity,
        int reservedQuantity,
        int availableQuantity,
        boolean listed
) {
}
