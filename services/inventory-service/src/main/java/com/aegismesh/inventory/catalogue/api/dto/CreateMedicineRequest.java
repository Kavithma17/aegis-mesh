package com.aegismesh.inventory.catalogue.api.dto;

import com.aegismesh.inventory.catalogue.domain.MedicineForm;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateMedicineRequest(

        // Uppercase letters, digits and hyphens, e.g. "PCM500".
        @NotBlank(message = "Medicine code is required")
        @Size(max = 30, message = "Medicine code must be at most 30 characters")
        @Pattern(
                regexp = "^[A-Z0-9]+(-[A-Z0-9]+)*$",
                message = "Medicine code must be uppercase letters, digits and hyphens, e.g. PCM500"
        )
        String code,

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

        // Optional: null means no maximum retail price.
        @DecimalMin(
                value = "0.01",
                message = "Maximum retail price must be greater than zero"
        )
        BigDecimal maxRetailPrice,

        // Optional: defaults to false.
        Boolean prescriptionRequired

) {
}
