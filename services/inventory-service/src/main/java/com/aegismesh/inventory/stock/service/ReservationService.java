package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.stock.api.dto.CreateReservationRequest;
import com.aegismesh.inventory.stock.api.dto.ReservationItemRequest;
import com.aegismesh.inventory.stock.api.dto.ReservationItemResponse;
import com.aegismesh.inventory.stock.api.dto.ReservationResponse;
import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.domain.ReservationItem;
import com.aegismesh.inventory.stock.domain.ReservationStatus;
import com.aegismesh.inventory.stock.domain.StockReservation;
import com.aegismesh.inventory.stock.repository.PharmacyProductRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import com.aegismesh.inventory.stock.repository.StockReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/*
 * Holding stock for a patient's request, and giving it back.
 *
 * This is the concurrency-critical part of the service:
 * stock rows are locked (SELECT ... FOR UPDATE) in a fixed
 * order, so two reservations can never oversell or deadlock.
 */
@Service
@RequiredArgsConstructor
public class ReservationService {

    private final PharmacyRepository pharmacyRepository;
    private final PharmacyProductRepository productRepository;
    private final StockReservationRepository reservationRepository;


    // =========================================================
    // CREATE STOCK RESERVATION
    // =========================================================

    @Transactional
    public ReservationResponse createReservation(
            CreateReservationRequest request
    ) {

        /*
         * Make reservation idempotent.
         *
         * Kafka delivers at least once, so the same request
         * event can arrive twice. Return the existing
         * reservation instead of reserving stock again.
         */
        Optional<StockReservation> existingReservation =
                reservationRepository.findByRequestId(
                        request.requestId()
                );

        if (existingReservation.isPresent()) {

            return toReservationResponse(
                    existingReservation.get()
            );
        }


        /*
         * Prevent requests like:
         *
         * PARACETAMOL x 5
         * PARACETAMOL x 7
         *
         * being sent in the same reservation.
         */
        validateNoDuplicateMedicines(request.items());

        Pharmacy pharmacy =
                pharmacyRepository
                        .findByCode(request.pharmacyCode())
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Pharmacy not found: "
                                                + request.pharmacyCode()
                                )
                        );

        if (!pharmacy.isActive()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Pharmacy is inactive: "
                            + pharmacy.getCode()
            );
        }

        /*
         * Sort by medicine code before locking.
         *
         * This helps multiple transactions acquire locks
         * in a consistent order and reduces deadlock risk.
         */
        List<ReservationItemRequest> sortedItems =
                request.items()
                        .stream()
                        .sorted(
                                Comparator.comparing(
                                        ReservationItemRequest::medicineCode
                                )
                        )
                        .toList();


        /*
         * Stores the stock rows that we successfully lock.
         *
         * Example:
         *
         * PARACETAMOL -> PharmacyProduct
         * AMOXICILLIN -> PharmacyProduct
         */
        Map<String, PharmacyProduct> lockedStocks =
                new LinkedHashMap<>();

        String rejectionReason = null;


        // -----------------------------------------------------
        // CHECK AND LOCK ALL REQUIRED STOCK
        // -----------------------------------------------------

        for (ReservationItemRequest item : sortedItems) {

            Optional<PharmacyProduct> stockOptional =
                    productRepository.findForUpdate(
                            pharmacy.getCode(),
                            item.medicineCode()
                    );

            /*
             * Medicine does not exist at this pharmacy.
             */
            if (stockOptional.isEmpty()) {

                rejectionReason =
                        "Medicine "
                                + item.medicineCode()
                                + " does not exist at pharmacy "
                                + pharmacy.getCode();

                break;
            }


            PharmacyProduct stock =
                    stockOptional.get();

            /*
             * The pharmacy has the product but patients cannot
             * reserve it: not listed, no price, or the medicine
             * was deactivated in the catalogue.
             */
            if (!stock.isAvailableToPatients()) {

                rejectionReason =
                        "Medicine "
                                + item.medicineCode()
                                + " is not available at pharmacy "
                                + pharmacy.getCode();

                break;
            }

            /*
             * The price changed since the patient saw it. Reject so
             * the storefront can show the new price and ask again;
             * the patient never pays a price they did not see.
             */
            if (item.expectedUnitPrice() != null
                    && item.expectedUnitPrice().compareTo(stock.getPrice()) != 0) {

                rejectionReason =
                        "Price of " + item.medicineCode()
                                + " changed from " + item.expectedUnitPrice()
                                + " to " + stock.getPrice();

                break;
            }

            lockedStocks.put(
                    item.medicineCode(),
                    stock
            );


            /*
             * Medicine exists, but there isn't enough
             * available stock.
             */
            if (!stock.canReserve(item.quantity())) {

                rejectionReason =
                        "Insufficient stock for medicine "
                                + item.medicineCode()
                                + " at pharmacy "
                                + pharmacy.getCode()
                                + ". Requested="
                                + item.quantity()
                                + ", Available="
                                + stock.getAvailableQuantity();

                break;
            }
        }


        // -----------------------------------------------------
        // CREATE RESERVATION RECORD
        // -----------------------------------------------------

        StockReservation reservation =
                StockReservation.builder()
                        .reservationNumber(
                                generateReservationNumber()
                        )
                        .requestId(request.requestId())
                        .pharmacy(pharmacy)
                        .build();


        /*
         * Copy requested medicines into reservation items.
         */
        for (ReservationItemRequest item : request.items()) {

            ReservationItem reservationItem =
                    ReservationItem.builder()
                            .medicineCode(item.medicineCode())
                            .quantity(item.quantity())
                            .build();

            reservation.addItem(reservationItem);
        }


        // -----------------------------------------------------
        // RESERVATION FAILED
        // -----------------------------------------------------

        if (rejectionReason != null) {

            reservation.setStatus(
                    ReservationStatus.REJECTED
            );

            reservation.setRejectionReason(
                    rejectionReason
            );

            StockReservation savedReservation =
                    reservationRepository.save(reservation);

            return toReservationResponse(
                    savedReservation
            );
        }


        // -----------------------------------------------------
        // RESERVATION SUCCESSFUL
        // -----------------------------------------------------

        for (ReservationItemRequest item : sortedItems) {

            PharmacyProduct stock =
                    lockedStocks.get(item.medicineCode());

            stock.reserve(
                    item.quantity()
            );
        }

        /*
         * Copy today's name and price into the reservation (pricing
         * rule 4): a later price change does not affect it.
         */
        for (ReservationItem item : reservation.getItems()) {
            PharmacyProduct product = lockedStocks.get(item.getMedicineCode());
            item.setMedicineName(product.getMedicine().getName());
            item.setUnitPrice(product.getPrice());
        }


        reservation.setStatus(
                ReservationStatus.RESERVED
        );

        reservation.setRejectionReason(null);

        StockReservation savedReservation =
                reservationRepository.save(reservation);

        return toReservationResponse(
                savedReservation
        );
    }


    // =========================================================
    // RELEASE RESERVATION FOR A CANCELLED REQUEST (SAGA)
    // =========================================================

    /*
     * Saga compensation, safe to run more than once.
     *
     * - No reservation yet: the cancel arrived before the
     *   created event was handled. Nothing to release; the
     *   Request Service compensates again if a late
     *   reservation succeeds.
     * - REJECTED: nothing was ever reserved.
     * - RELEASED: releaseReservation returns early.
     */
    @Transactional
    public void releaseReservationForRequest(
            UUID requestId
    ) {

        Optional<StockReservation> reservation =
                reservationRepository.findByRequestId(
                        requestId
                );

        if (reservation.isEmpty()
                || reservation.get().getStatus()
                == ReservationStatus.REJECTED) {

            return;
        }

        releaseReservation(
                reservation.get().getId()
        );
    }


    // =========================================================
    // RELEASE RESERVATION
    // =========================================================

    @Transactional
    public ReservationResponse releaseReservation(
            UUID reservationId
    ) {

        StockReservation reservation =
                reservationRepository
                        .findById(reservationId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Reservation not found: "
                                                + reservationId
                                )
                        );


        /*
         * Make release idempotent.
         *
         * Calling release twice will not subtract the
         * reserved quantity twice.
         */
        if (reservation.getStatus()
                == ReservationStatus.RELEASED) {

            return toReservationResponse(
                    reservation
            );
        }


        /*
         * REJECTED reservations never reserved anything,
         * therefore there is nothing to release.
         */
        if (reservation.getStatus()
                == ReservationStatus.REJECTED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Rejected reservation cannot be released"
            );
        }


        /*
         * Lock stock rows in a consistent order.
         */
        List<ReservationItem> sortedItems =
                reservation.getItems()
                        .stream()
                        .sorted(
                                Comparator.comparing(
                                        ReservationItem::getMedicineCode
                                )
                        )
                        .toList();


        for (ReservationItem item : sortedItems) {

            PharmacyProduct stock =
                    productRepository
                            .findForUpdate(
                                    reservation
                                            .getPharmacy()
                                            .getCode(),
                                    item.getMedicineCode()
                            )
                            .orElseThrow(() ->
                                    new ResponseStatusException(
                                            HttpStatus.CONFLICT,
                                            "Stock not found for medicine "
                                                    + item.getMedicineCode()
                                    )
                            );


            stock.release(
                    item.getQuantity()
            );
        }


        reservation.setStatus(
                ReservationStatus.RELEASED
        );

        StockReservation savedReservation =
                reservationRepository.save(reservation);

        return toReservationResponse(
                savedReservation
        );
    }


    // =========================================================
    // GET RESERVATION
    // =========================================================

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(
            String reservationNumber
    ) {

        StockReservation reservation =
                reservationRepository
                        .findByReservationNumber(
                                reservationNumber
                        )
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Reservation not found: "
                                                + reservationNumber
                                )
                        );

        return toReservationResponse(
                reservation
        );
    }


    // =========================================================
    // HELPERS
    // =========================================================

    private void validateNoDuplicateMedicines(
            List<ReservationItemRequest> items
    ) {

        Set<String> seenMedicines =
                new HashSet<>();

        for (ReservationItemRequest item : items) {

            if (!seenMedicines.add(item.medicineCode())) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Duplicate medicine in reservation request: "
                                + item.medicineCode()
                );
            }
        }
    }


    private String generateReservationNumber() {

        return "RES-"
                + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 8)
                .toUpperCase();
    }


    private ReservationResponse toReservationResponse(
            StockReservation reservation
    ) {

        List<ReservationItemResponse> items =
                reservation.getItems()
                        .stream()
                        .map(item ->
                                new ReservationItemResponse(
                                        item.getId(),
                                        item.getMedicineCode(),
                                        item.getMedicineName(),
                                        item.getQuantity(),
                                        item.getUnitPrice(),
                                        item.getLineTotal()
                                )
                        )
                        .toList();

        // Only reserved items carry a price.
        BigDecimal totalAmount = reservation.getStatus() == ReservationStatus.RESERVED
                ? reservation.getItems().stream()
                        .map(ReservationItem::getLineTotal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                : null;

        return new ReservationResponse(
                reservation.getId(),
                reservation.getReservationNumber(),
                reservation.getRequestId(),
                reservation.getPharmacy().getCode(),
                reservation.getStatus(),
                reservation.getRejectionReason(),
                items,
                totalAmount,
                reservation.getCreatedAt(),
                reservation.getUpdatedAt()
        );
    }
}
