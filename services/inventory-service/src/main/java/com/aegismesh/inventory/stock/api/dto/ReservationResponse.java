package com.aegismesh.inventory.stock.api.dto;

import com.aegismesh.inventory.stock.domain.ReservationStatus;

import java.math.BigDecimal;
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
        BigDecimal totalAmount,     // null on rejected reservations
        Instant createdAt,
        Instant updatedAt
) {
}
