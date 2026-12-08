package com.aegismesh.inventory.catalogue.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

/*
 * What a medicine is: one row for the whole system,
 * owned by the super admin (the master catalogue).
 *
 * How much a pharmacy has and what it charges is not
 * here; that belongs to the stock module.
 */
@Entity
@Table(
        name = "medicines",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_medicine_code",
                        columnNames = "code"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Medicine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // e.g. PCM500. Never changes once created.
    @Column(nullable = false, length = 30)
    private String code;

    // Brand or display name, e.g. "Panadol 500mg".
    @Column(nullable = false)
    private String name;

    // Active ingredient, e.g. "Paracetamol".
    @Column(nullable = false)
    private String genericName;

    // e.g. "500mg", "125mg/5ml".
    @Column(nullable = false, length = 50)
    private String strength;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MedicineForm form;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    /*
     * Maximum retail price set by the regulator, if any.
     * Null means pharmacies may set any price.
     */
    @Column(precision = 10, scale = 2)
    private BigDecimal maxRetailPrice;

    @Column(nullable = false)
    @Builder.Default
    private boolean prescriptionRequired = false;

    // Inactive medicines stay in the catalogue but are hidden from patients.
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;
}
