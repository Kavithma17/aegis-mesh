package com.aegismesh.request.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "medicine_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MedicineRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 30)
    private String requestNumber;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String pharmacyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private RequestStatus status;

    // Set by the Inventory Service's reservation result; null until then.
    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount;

    /*
     * Filled in by the reservation saga.
     *
     * reservationNumber: the Inventory Service reservation that
     * holds stock for this request.
     * statusReason: why stock was rejected, if it was.
     */
    @Column(length = 50)
    private String reservationNumber;

    @Column(length = 500)
    private String statusReason;

    @OneToMany(
            mappedBy = "request",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    @Builder.Default
    private List<MedicineRequestItem> items = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;

        if (status == null) {
            status = RequestStatus.CREATED;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public void addItem(MedicineRequestItem item) {
        items.add(item);
        item.setRequest(this);
    }

    public void removeItem(MedicineRequestItem item) {
        items.remove(item);
        item.setRequest(null);
    }
}
