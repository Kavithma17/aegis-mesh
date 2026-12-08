package com.aegismesh.inventory.stock.repository;

import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/*
 * List queries fetch the pharmacy, medicine and category in
 * one query, so building responses runs no extra queries.
 */
public interface PharmacyProductRepository
        extends JpaRepository<PharmacyProduct, UUID> {

    @EntityGraph(attributePaths = {"pharmacy", "medicine", "medicine.category"})
    Optional<PharmacyProduct> findByPharmacy_CodeAndMedicine_Code(
            String pharmacyCode,
            String medicineCode
    );

    // Admin: every product of one pharmacy, listed or not.
    @EntityGraph(attributePaths = {"pharmacy", "medicine", "medicine.category"})
    List<PharmacyProduct> findByPharmacy_CodeOrderByMedicine_NameAsc(
            String pharmacyCode
    );

    // Public: what patients can see in one pharmacy, optionally one category.
    @Query("""
            select product
            from PharmacyProduct product
            join fetch product.pharmacy pharmacy
            join fetch product.medicine medicine
            join fetch medicine.category category
            where pharmacy.code = :pharmacyCode
              and pharmacy.active = true
              and product.listed = true
              and medicine.active = true
              and (:categorySlug = '' or category.slug = :categorySlug)
            order by medicine.name
            """)
    List<PharmacyProduct> findVisibleInPharmacy(
            @Param("pharmacyCode") String pharmacyCode,
            @Param("categorySlug") String categorySlug
    );

    /*
     * Patient search across pharmacies: part of the brand name,
     * generic name or code, ignoring case. Most available first.
     *
     * The caller escapes '%', '_' and '\' in the search term.
     */
    @Query("""
            select product
            from PharmacyProduct product
            join fetch product.pharmacy pharmacy
            join fetch product.medicine medicine
            join fetch medicine.category
            where pharmacy.active = true
              and product.listed = true
              and medicine.active = true
              and (lower(medicine.name) like lower(:pattern) escape '\\'
                or lower(medicine.genericName) like lower(:pattern) escape '\\'
                or lower(medicine.code) like lower(:pattern) escape '\\')
            order by (product.onHandQuantity - product.reservedQuantity) desc,
                     product.price,
                     pharmacy.name
            """)
    List<PharmacyProduct> search(
            @Param("pattern") String pattern,
            Pageable pageable
    );

    // Products priced above a new, lower MRP.
    List<PharmacyProduct> findByMedicine_IdAndPriceGreaterThan(
            UUID medicineId,
            BigDecimal maxRetailPrice
    );

    // Locks the row (SELECT ... FOR UPDATE) while stock is reserved or released.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select product
            from PharmacyProduct product
            join product.pharmacy pharmacy
            join product.medicine medicine
            where pharmacy.code = :pharmacyCode
              and medicine.code = :medicineCode
            """)
    Optional<PharmacyProduct> findForUpdate(
            @Param("pharmacyCode") String pharmacyCode,
            @Param("medicineCode") String medicineCode
    );
}
