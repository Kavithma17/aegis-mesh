package com.aegismesh.inventory.stock.api.dto;


import java.util.UUID;

public record ReservationItemResponse(

        UUID id,
        String medicineCode,
        Integer quantity

) {
}