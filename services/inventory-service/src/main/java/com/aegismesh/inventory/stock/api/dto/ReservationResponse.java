package com.aegismesh.inventory.stock.api.dto;


import com.aegismesh.inventory.stock.domain.ReservationStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReservationResponse(

        UUID id,
        String reservationNumber,
        UUID requestId,
        String pharmacyCode,
        ReservationStatus status,
        String rejectionReason,
        List<ReservationItemResponse> items,
        Instant createdAt,
        Instant updatedAt

) {
}