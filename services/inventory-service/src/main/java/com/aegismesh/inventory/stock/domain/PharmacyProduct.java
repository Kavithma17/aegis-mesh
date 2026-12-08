package com.aegismesh.inventory.stock.domain;

import com.aegismesh.inventory.catalogue.domain.Medicine;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

/*
 * One pharmacy's shelf entry for one catalogue medicine:
 * its price, how many it has and how many are held.
 *
 * Patients only see a product when it is listed, which
 * requires a price.
 */
@Entity
@Table(name = "pharmacy_products", uniqueConstraints = @UniqueConstraint(name = "uk_product_pharmacy_medicine", columnNames = {
        "pharmacy_id", "medicine_id" }))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PharmacyProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pharmacy_id", nullable = false)
    private Pharmacy pharmacy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medicine_id", nullable = false)
    private Medicine medicine;

    // Null until the pharmacy sets a price; never above the medicine's MRP.
    @Column(precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    @Builder.Default
    private Integer onHandQuantity = 0;

    @Column(nullable = false)
    @Builder.Default
    private Integer reservedQuantity = 0;

    @Column(nullable = false)
    @Builder.Default
    private boolean listed = false;

    @Version
    private Long version;

    public int getAvailableQuantity() {
        return onHandQuantity - reservedQuantity;
    }

    // Patients can reserve it: listed, priced and the medicine is active.
    public boolean isAvailableToPatients() {
        return listed && price != null && medicine.isActive();
    }

    public boolean canReserve(int quantity) {
        return getAvailableQuantity() >= quantity;
    }

    public void reserve(int quantity) {
        if (!canReserve(quantity)) {
            throw new IllegalStateException("Insufficient available stock");
        }
        reservedQuantity += quantity;
    }

    public void release(int quantity) {
        if (reservedQuantity < quantity) {
            throw new IllegalStateException("Cannot release more stock than reserved");
        }
        reservedQuantity -= quantity;
    }
}
