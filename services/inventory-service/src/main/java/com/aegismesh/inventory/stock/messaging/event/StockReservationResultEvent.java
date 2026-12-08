package com.aegismesh.inventory.stock.messaging.event;

import com.aegismesh.inventory.stock.domain.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/*
 * Published after the Inventory Service has tried to reserve
 * stock for a medicine request.
 *
 * reservationNumber is null when no reservation could be
 * created at all (for example, unknown pharmacy).
 *
 * items and totalAmount carry the server's prices when RESERVED;
 * items is empty and totalAmount null when REJECTED.
 */
public record StockReservationResultEvent(
        UUID eventId,
        UUID requestId,
        String reservationNumber,
        ReservationStatus status,
        String reason,
        List<ReservedItemEvent> items,
        BigDecimal totalAmount,
        Instant occurredAt
) {
}
