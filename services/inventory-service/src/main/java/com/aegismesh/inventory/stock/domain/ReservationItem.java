package com.aegismesh.inventory.stock.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "reservation_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReservationItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String medicineCode;

    @Column(nullable = false)
    private Integer quantity;

    /*
     * Copied from the pharmacy product when stock is reserved, so a
     * later price change does not affect this reservation (pricing
     * rule 4). Null on rejected reservations.
     */
    private String medicineName;

    @Column(precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private StockReservation reservation;

    // Null when there is no price (rejected reservation).
    public BigDecimal getLineTotal() {
        return unitPrice == null ? null : unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
