package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.stock.api.dto.StockResponse;
import com.aegismesh.inventory.stock.api.dto.UpsertStockRequest;
import com.aegismesh.inventory.stock.domain.MedicineStock;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.repository.MedicineStockRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/*
 * The medicines on each pharmacy's shelf:
 * adding and updating stock, and finding it.
 *
 * Reserving and releasing stock is in ReservationService.
 */
@Service
@RequiredArgsConstructor
public class StockService {

    private static final int MIN_SEARCH_LENGTH = 2;
    private static final int MAX_SEARCH_RESULTS = 50;

    private final PharmacyRepository pharmacyRepository;
    private final MedicineStockRepository stockRepository;


    @Transactional
    public StockResponse upsertStock(
            UpsertStockRequest request
    ) {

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

        MedicineStock stock =
                stockRepository
                        .findByPharmacy_CodeAndMedicineCode(
                                request.pharmacyCode(),
                                request.medicineCode()
                        )
                        .orElseGet(() ->
                                MedicineStock.builder()
                                        .pharmacy(pharmacy)
                                        .medicineCode(request.medicineCode())
                                        .reservedQuantity(0)
                                        .build()
                        );

        /*
         * Example:
         *
         * onHand = 10
         * reserved = 7
         *
         * We must not allow:
         *
         * onHand = 5
         *
         * because then available would become -2.
         */
        if (request.onHandQuantity()
                < stock.getReservedQuantity()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "On-hand quantity cannot be lower "
                            + "than reserved quantity"
            );
        }

        stock.setMedicineName(
                request.medicineName()
        );

        stock.setOnHandQuantity(
                request.onHandQuantity()
        );

        // A missing price keeps the current one.
        if (request.unitPrice() != null) {
            stock.setUnitPrice(request.unitPrice());
        }

        MedicineStock savedStock =
                stockRepository.save(stock);

        return toStockResponse(savedStock);
    }


    /*
     * Patient search by part of a medicine name or code.
     * Terms shorter than two characters return nothing,
     * so a single letter does not list the whole catalogue.
     */
    @Transactional(readOnly = true)
    public List<StockResponse> searchStock(
            String query
    ) {

        String term = query == null ? "" : query.trim();

        if (term.length() < MIN_SEARCH_LENGTH) {
            return List.of();
        }

        // Escape LIKE wildcards so "%" or "_" are matched literally.
        String escaped = term
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");

        return stockRepository
                .search(
                        "%" + escaped + "%",
                        PageRequest.of(0, MAX_SEARCH_RESULTS)
                )
                .stream()
                .map(this::toStockResponse)
                .toList();
    }


    @Transactional(readOnly = true)
    public List<StockResponse> getStockByMedicine(
            String medicineCode
    ) {

        return stockRepository
                .findByMedicineCodeOrderByPharmacy_Code(medicineCode)
                .stream()
                .map(this::toStockResponse)
                .toList();
    }


    @Transactional(readOnly = true)
    public List<StockResponse> getPharmacyStock(
            String pharmacyCode
    ) {

        if (!pharmacyRepository.existsByCode(
                pharmacyCode
        )) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Pharmacy not found: "
                            + pharmacyCode
            );
        }

        return stockRepository
                .findByPharmacy_Code(pharmacyCode)
                .stream()
                .map(this::toStockResponse)
                .toList();
    }


    private StockResponse toStockResponse(
            MedicineStock stock
    ) {

        return new StockResponse(
                stock.getId(),
                stock.getPharmacy().getCode(),
                stock.getPharmacy().getName(),
                stock.getPharmacy().getLocation(),
                stock.getMedicineCode(),
                stock.getMedicineName(),
                stock.getOnHandQuantity(),
                stock.getReservedQuantity(),
                stock.getAvailableQuantity(),
                stock.getUnitPrice()
        );
    }
}
