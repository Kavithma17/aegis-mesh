package com.aegismesh.inventory.catalogue.api.dto;

import java.util.UUID;

public record CategoryResponse(

        UUID id,
        String slug,
        String name

) {
}
