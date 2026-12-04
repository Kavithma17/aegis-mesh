package com.aegismesh.inventory.catalogue.api.dto;

import com.aegismesh.inventory.catalogue.domain.MedicineForm;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/*
 * Replaces every editable field (PUT semantics).
 * The code is in the URL and never changes.
 *
 * Sending maxRetailPrice as null removes the MRP.
 */
public record UpdateMedicineRequest(

        @NotBlank(message = "Medicine name is required")
        String name,

        @NotBlank(message = "Generic name is required")
        String genericName,

        @NotBlank(message = "Strength is required")
        @Size(max = 50, message = "Strength must be at most 50 characters")
        String strength,

        @NotNull(message = "Form is required")
        MedicineForm form,

        @NotBlank(message = "Category slug is required")
        String categorySlug,

        @DecimalMin(
                value = "0.01",
                message = "Maximum retail price must be greater than zero"
        )
        BigDecimal maxRetailPrice,

        @NotNull(message = "prescriptionRequired is required")
        Boolean prescriptionRequired,

        @NotNull(message = "active is required")
        Boolean active

) {
}
