package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.event.MrpLoweredEvent;
import com.aegismesh.inventory.catalogue.service.MedicineService;
import com.aegismesh.inventory.stock.api.dto.ProductResponse;
import com.aegismesh.inventory.stock.api.dto.UpsertProductRequest;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import com.aegismesh.inventory.stock.repository.PharmacyProductRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

/*
 * Each pharmacy's products: which catalogue medicines it sells,
 * at what price, and how many it has.
 *
 * Pricing rules (TARGET_ARCHITECTURE.md, section 7):
 * - the price is never above the medicine's MRP;
 * - a product without a price cannot be listed;
 * - lowering an MRP lowers any price above it.
 *
 * Reserving and releasing stock is in ReservationService.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private static final int MIN_SEARCH_LENGTH = 2;
    private static final int MAX_SEARCH_RESULTS = 50;

    private final PharmacyRepository pharmacyRepository;
    private final PharmacyProductRepository productRepository;
    private final MedicineService medicineService;


    @Transactional
    public ProductResponse upsertProduct(
            String pharmacyCode,
            String medicineCode,
            UpsertProductRequest request
    ) {
        Pharmacy pharmacy = getPharmacy(pharmacyCode);
        Medicine medicine = medicineService.getMedicineEntity(medicineCode);

        PharmacyProduct product = productRepository
                .findByPharmacy_CodeAndMedicine_Code(pharmacyCode, medicineCode)
                .orElseGet(() -> PharmacyProduct.builder()
                        .pharmacy(pharmacy)
                        .medicine(medicine)
                        .build());

        BigDecimal price = request.price() != null ? request.price() : product.getPrice();
        BigDecimal mrp = medicine.getMaxRetailPrice();

        if (price != null && mrp != null && price.compareTo(mrp) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Price " + price + " exceeds MRP " + mrp + " for " + medicineCode);
        }

        if (request.listed() && price == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Set a price before listing " + medicineCode);
        }

        if (request.listed() && !medicine.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Medicine is inactive in the catalogue: " + medicineCode);
        }

        // On-hand must cover what is already held for patients.
        if (request.onHandQuantity() < product.getReservedQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "On-hand quantity cannot be lower than reserved quantity ("
                            + product.getReservedQuantity() + ")");
        }

        product.setPrice(price);
        product.setOnHandQuantity(request.onHandQuantity());
        product.setListed(request.listed());

        return toResponse(productRepository.save(product));
    }


    // Admin: every product of a pharmacy, including unlisted ones.
    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts(String pharmacyCode) {
        getPharmacy(pharmacyCode);
        return productRepository.findByPharmacy_CodeOrderByMedicine_NameAsc(pharmacyCode)
                .stream().map(this::toResponse).toList();
    }


    // Public: listed products of active medicines in an active pharmacy.
    @Transactional(readOnly = true)
    public List<ProductResponse> getVisibleProducts(String pharmacyCode, String categorySlug) {
        getPharmacy(pharmacyCode);
        String category = categorySlug == null ? "" : categorySlug.trim();
        return productRepository.findVisibleInPharmacy(pharmacyCode, category)
                .stream().map(this::toResponse).toList();
    }


    /*
     * Patient search across pharmacies by brand name, generic name
     * or code. Terms shorter than two characters return nothing.
     */
    @Transactional(readOnly = true)
    public List<ProductResponse> search(String query) {
        String term = query == null ? "" : query.trim();
        if (term.length() < MIN_SEARCH_LENGTH) {
            return List.of();
        }

        // Escape LIKE wildcards so "%" or "_" are matched literally.
        String escaped = term
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");

        return productRepository
                .search("%" + escaped + "%", PageRequest.of(0, MAX_SEARCH_RESULTS))
                .stream().map(this::toResponse).toList();
    }


    /*
     * Pricing rule 5: runs inside the transaction that changed
     * the MRP, so the catalogue and prices change together.
     */
    @EventListener
    public void onMrpLowered(MrpLoweredEvent event) {
        List<PharmacyProduct> overpriced = productRepository
                .findByMedicine_IdAndPriceGreaterThan(event.medicineId(), event.newMaxRetailPrice());

        overpriced.forEach(product -> product.setPrice(event.newMaxRetailPrice()));

        if (!overpriced.isEmpty()) {
            log.info("MRP of {} lowered to {}; capped the price at {} pharmacies",
                    event.medicineCode(), event.newMaxRetailPrice(), overpriced.size());
        }
    }


    private Pharmacy getPharmacy(String pharmacyCode) {
        return pharmacyRepository.findByCode(pharmacyCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Pharmacy not found: " + pharmacyCode));
    }


    private ProductResponse toResponse(PharmacyProduct product) {
        Pharmacy pharmacy = product.getPharmacy();
        Medicine medicine = product.getMedicine();
        return new ProductResponse(
                product.getId(),
                pharmacy.getCode(),
                pharmacy.getName(),
                pharmacy.getLocation(),
                medicine.getCode(),
                medicine.getName(),
                medicine.getGenericName(),
                medicine.getStrength(),
                medicine.getForm(),
                medicine.getCategory().getSlug(),
                medicine.isPrescriptionRequired(),
                product.getPrice(),
                medicine.getMaxRetailPrice(),
                product.getOnHandQuantity(),
                product.getReservedQuantity(),
                product.getAvailableQuantity(),
                product.isListed()
        );
    }
}
