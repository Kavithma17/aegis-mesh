package com.aegismesh.inventory.catalogue.api.dto;

import com.aegismesh.inventory.catalogue.domain.MedicineForm;

import java.math.BigDecimal;
import java.util.UUID;

public record MedicineResponse(

        UUID id,

        String code,

        String name,

        String genericName,

        String strength,

        MedicineForm form,

        String categorySlug,

        String categoryName,

        // Null when the medicine has no maximum retail price.
        BigDecimal maxRetailPrice,

        boolean prescriptionRequired,

        boolean active

) {
}
