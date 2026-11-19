package com.aegismesh.inventory.dto;


import java.util.UUID;

public record ReservationItemResponse(

        UUID id,
        String medicineCode,
        Integer quantity

) {
}