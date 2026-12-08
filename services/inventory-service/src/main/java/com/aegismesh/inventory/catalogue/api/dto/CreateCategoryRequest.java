package com.aegismesh.inventory.catalogue.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(

        // Lowercase words joined by hyphens, e.g. "pain-relief".
        @NotBlank(message = "Category slug is required")
        @Size(max = 60, message = "Category slug must be at most 60 characters")
        @Pattern(
                regexp = "^[a-z0-9]+(-[a-z0-9]+)*$",
                message = "Category slug must be lowercase letters, digits and hyphens, e.g. pain-relief"
        )
        String slug,

        @NotBlank(message = "Category name is required")
        @Size(max = 100, message = "Category name must be at most 100 characters")
        String name

) {
}
